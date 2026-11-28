package com.richardforjoe.oware.board

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.game.BoardPicture
import com.richardforjoe.oware.ui.TestTags
import com.richardforjoe.oware.ui.Theme
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** South's ring and store are gold, north's are red: the colours the iOS board gives each side. */
fun sideColor(player: Player): Color = if (player == Player.South) Theme.gold else Theme.kenteRed

/**
 * The board: wood, twelve pits with their seeds, and a store at each end. Drawn in code for now;
 * the carved wood, pits and seeds of the iOS app arrive with the shared art (docs/ANDROID.md step 4).
 *
 * Each house is also a control of its own on top of the drawing, at least 48 dp across, with the
 * same identifier, name and value as on iOS ("House A1", "4 seeds"), so TalkBack and the tests
 * read the board the same way.
 */
@Composable
fun BoardView(
    picture: BoardPicture,
    /** The houses that can be sown from now; empty while a move is being shown or the game is over. */
    playable: Set<Int>,
    busy: Boolean,
    onHouse: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(
        modifier
            .testTag(TestTags.BOARD)
            .semantics { stateDescription = if (busy) "Sowing" else "Still" },
    ) {
        val density = LocalDensity.current
        val layout = remember(constraints.maxWidth, constraints.maxHeight) {
            BoardLayout(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        }
        val countStyle = TextStyle(
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, color = Theme.ivory,
            fontSize = with(density) { (layout.cell * 0.2f).toSp() }.let { if (it.value < 13f) 13.sp else it },
        )
        Canvas(Modifier.fillMaxSize()) { drawBoard(layout, picture, playable, measurer, countStyle) }

        for (player in Player.entries) {
            val rect = layout.storeRect(player)
            Box(
                Modifier
                    .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                    .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                    .testTag(TestTags.store(player.label))
                    .semantics {
                        contentDescription = "Store ${player.label}"
                        stateDescription = "${picture.stores[player.rawValue]} seeds"
                    },
            )
        }
        // A touch target is the pit, and never less than 48 dp.
        val target = max(layout.ringRadius * 2, with(density) { 48.dp.toPx() })
        for (house in 0 until 12) {
            val center = layout.houseCenter(house)
            val notation = "${if (house < 6) "A" else "B"}${house % 6 + 1}"
            val owner = picture.territory[house]
            val name = if (owner.owns(house)) "House $notation" else "House $notation, ${owner.label}'s this round"
            Box(
                Modifier
                    .offset { IntOffset((center.x - target / 2).roundToInt(), (center.y - target / 2).roundToInt()) }
                    .size(with(density) { target.toDp() })
                    .testTag(TestTags.house(house))
                    .semantics {
                        contentDescription = name
                        stateDescription = "${picture.houses[house]} seeds"
                    }
                    // No ripple: the lit ring is the answer to a touch.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !busy,
                        onClickLabel = "Sow",
                        role = Role.Button,
                    ) { onHouse(house) },
            )
        }
    }
}

private fun DrawScope.drawBoard(
    layout: BoardLayout, picture: BoardPicture, playable: Set<Int>, measurer: TextMeasurer, countStyle: TextStyle,
) {
    // The slab: the whole area is wood, darker towards the edges.
    drawRect(Brush.radialGradient(listOf(Theme.wood, Theme.woodDark), radius = max(size.width, size.height) * 0.75f))

    for (player in Player.entries) {
        val rect = layout.storeRect(player)
        val corner = CornerRadius(minOf(rect.width, rect.height) / 2)
        drawRoundRect(Theme.night.copy(alpha = 0.75f), Offset(rect.left, rect.top), Size(rect.width, rect.height), corner)
        drawRoundRect(
            sideColor(player).copy(alpha = 0.7f), Offset(rect.left, rect.top), Size(rect.width, rect.height), corner,
            style = Stroke(layout.cell * 0.035f),
        )
        val count = picture.stores[player.rawValue]
        drawSeedsInStore(layout, rect, count)
        val text = measurer.measure(count.toString(), countStyle.copy(color = Theme.goldLight))
        // The number sits at the inner end of the bowl, towards the houses.
        val at = if (layout.orientation == BoardLayout.Orientation.Vertical) {
            Offset(rect.right + layout.cell * 0.12f, rect.centerY - text.size.height / 2f)
        } else {
            Offset(rect.centerX - text.size.width / 2f, if (player == Player.South) rect.top - text.size.height - layout.cell * 0.06f else rect.bottom + layout.cell * 0.06f)
        }
        drawText(text, topLeft = Offset(at.x.coerceIn(0f, size.width - text.size.width), at.y.coerceIn(0f, size.height - text.size.height)))
    }

    for (house in 0 until 12) {
        val c = layout.houseCenter(house).let { Offset(it.x, it.y) }
        val owner = picture.territory[house]
        val lit = house == picture.active
        // The ring, in the colour of whoever holds the house; brighter where a move can start.
        val ringAlpha = if (lit) 1f else if (house in playable) 0.85f else 0.4f
        drawCircle(sideColor(owner).copy(alpha = ringAlpha), layout.ringRadius, c, style = Stroke(layout.cell * (if (lit) 0.06f else 0.035f)))
        // The pit: a hollow, lighter at the lower rim where light catches it.
        drawCircle(Brush.radialGradient(listOf(Theme.night, Theme.woodDark), c, layout.houseRadius * 1.1f), layout.houseRadius, c)
        drawCircle(Theme.emberLight.copy(alpha = 0.9f), layout.houseRadius, c, style = Stroke(layout.cell * 0.02f))
        drawSeeds(c, picture.houses[house], layout.seedRadius, layout.houseRadius)

        val label = layout.labelCenter(house)
        val text = measurer.measure(picture.houses[house].toString(), countStyle)
        // Kept on the board: on a short, wide board the outer counts would otherwise run under the strips.
        drawText(text, topLeft = Offset(
            (label.x - text.size.width / 2f).coerceIn(0f, size.width - text.size.width),
            (label.y - text.size.height / 2f).coerceIn(0f, size.height - text.size.height),
        ))
    }
}

/** Seeds in a pit, on a sunflower spiral so any number sits neatly; they shrink a little when crowded. */
private fun DrawScope.drawSeeds(center: Offset, count: Int, seedRadius: Float, pitRadius: Float) {
    if (count <= 0) return
    val shown = minOf(count, 24)
    val radius = if (shown > 12) seedRadius * 0.82f else seedRadius
    val spread = pitRadius - radius * 1.3f
    for (i in 0 until shown) {
        val r = if (shown == 1) 0f else spread * sqrt((i + 0.5f) / shown)
        val angle = i * 2.39996f   // the golden angle
        drawSeed(Offset(center.x + r * cos(angle), center.y + r * sin(angle)), radius)
    }
}

private fun DrawScope.drawSeedsInStore(layout: BoardLayout, rect: BoardLayout.Rect, count: Int) {
    if (count <= 0) return
    val radius = layout.seedRadius * 0.8f
    val vertical = layout.orientation == BoardLayout.Orientation.Vertical
    val long = (if (vertical) rect.width else rect.height) - radius * 4
    val short = (if (vertical) rect.height else rect.width) - radius * 3
    val rows = max(1, (short / (radius * 2.2f)).toInt())
    val perRow = max(1, (count + rows - 1) / rows)
    val step = minOf(radius * 2.3f, long / max(1, perRow - 1).toFloat())
    for (i in 0 until minOf(count, 48)) {
        val row = i % rows
        val col = i / rows
        val a = (col - (perRow - 1) / 2f) * step
        val b = (row - (rows - 1) / 2f) * radius * 2.2f
        drawSeed(if (vertical) Offset(rect.centerX + a, rect.centerY + b) else Offset(rect.centerX + b, rect.centerY + a), radius)
    }
}

private fun DrawScope.drawSeed(at: Offset, radius: Float) {
    drawCircle(Color.Black.copy(alpha = 0.35f), radius, at + Offset(radius * 0.18f, radius * 0.25f))
    drawCircle(Brush.radialGradient(listOf(Theme.seed, Theme.seedShade), at - Offset(radius * 0.3f, radius * 0.35f), radius * 1.5f), radius, at)
}

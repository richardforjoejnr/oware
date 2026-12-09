package com.richardforjoe.oware.board

import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.game.BoardPicture
import com.richardforjoe.oware.ui.TestTags
import com.richardforjoe.oware.ui.Theme
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** South's ring, rail and plaque are gold, north's are red: the colours the iOS board gives each side. */
fun sideColor(player: Player): Color = if (player == Player.South) Theme.sideSouth else Theme.sideNorth

/** What the plaques say when nobody says otherwise: the names iOS gives the two sides of a shared board. */
private val passAndPlayNames = listOf("Player A", "Player B")

/**
 * The board: the carved slab, twelve pits with their seeds and a trough at each end, drawn with
 * the same sprites as the iOS `BoardScene` and laid out by the same [BoardLayout]. Round every
 * house is a carved ring in its holder's colour; on an upright phone a carved rail runs along
 * each home row with a name plaque halfway (iOS #82), so it is plain whose side is whose.
 *
 * Each house is also a control of its own on top of the drawing, at least 48 dp across, with the
 * same identifier, name and value as on iOS ("House A1", "4 seeds"), so TalkBack and the tests
 * read the board the same way.
 *
 * @param playable the houses that can be sown from now; empty while a move is shown or the game is over.
 * @param sideNames what the plaques say, South's then North's ("You", "Computer").
 * @param countsHouses Nam-Nam: the plaques also say how many houses each side holds.
 * @param bottomSide the player nearest you: South unless you play North on your own phone (a game on two phones).
 * @param showCounts the number of seeds is written by each house: in the lesson and the riddles, and in
 *   games when Settings asks (`AppSettings.labelsHouses`). The stores always show the score.
 * @param showHouseNames each house's name (A1…B6) is written by it: in the lesson, and when Settings asks.
 * @param motion what the move being shown is doing in this picture, for the seeds to act out; none at rest.
 * @param onPreview TalkBack's "Preview this move" for a house: says where its last seed would land.
 * @param highlight the house to tap (a lesson step's, or a hint's): a gold ring round it that
 *   breathes, as iOS draws it (`BoardScene.highlight`). Still when animations are off.
 */
@Composable
fun BoardView(
    picture: BoardPicture,
    playable: Set<Int>,
    busy: Boolean,
    onHouse: (Int) -> Unit,
    modifier: Modifier = Modifier,
    sideNames: List<String> = passAndPlayNames,
    countsHouses: Boolean = false,
    bottomSide: Player = Player.South,
    showCounts: Boolean = false,
    showHouseNames: Boolean = false,
    onPreview: ((Int) -> Unit)? = null,
    motion: BoardMotion? = null,
    highlight: Int? = null,
) {
    val measurer = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    // The side to move is drawn at full strength, the other dimmed, and as on iOS the mover stays
    // lit until their move has been shown. What is playable changes the moment a house is touched,
    // before the board has shown anything, so the lit side follows the picture: it changes only
    // when the board comes to rest on a new one.
    val shown = remember { Shown() }
    val nowToMove = playable.firstOrNull()?.let { picture.territory[it] }
    val toMove = if (!busy && picture != shown.picture) nowToMove else shown.toMove
    if (!busy) shown.picture = picture
    shown.toMove = toMove

    // A touched house lifts 3 % and settles, like a real board answering the hand; nothing coloured.
    val lift = remember { List(12) { Animatable(1f) } }
    suspend fun press(house: Int) {
        lift[house].animateTo(Theme.PRESS_SCALE, tween(Theme.PRESS_UP_MS))
        lift[house].animateTo(1f, tween(Theme.PRESS_DOWN_MS))
    }
    // The house a seed was lifted from or dropped into answers the same way.
    // Started apart from this effect, so the next picture does not stop a house half-lifted.
    LaunchedEffect(picture) { picture.active?.let { scope.launch { press(it) } } }

    BoxWithConstraints(
        modifier
            .testTag(TestTags.BOARD)
            .semantics { stateDescription = if (busy) "Sowing" else "Still" }
            .clipToBounds(),
    ) {
        val density = LocalDensity.current
        val resources = LocalResources.current
        val context = LocalContext.current
        val layout = remember(constraints.maxWidth, constraints.maxHeight, bottomSide) {
            BoardLayout(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), bottomSide)
        }
        // Scaled and baked once for this size of board, as iOS bakes its slab.
        val sprites = remember(layout, resources) { BoardSprites.cached(resources, layout, density.density) }
        val labels = remember(layout, density) { BoardLabels(layout, density) }
        // The seeds, each a thing of its own, acting out the move. They are brought up to date
        // wherever they are next needed, to move or to be drawn (a step is acted out once).
        val calm = remember(context) { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
        val field = remember(calm) { SeedField(calm) }
        // 0 → 1 → 0: the ring grows 6 % and fades to 55 % over 0.9 s, and back.
        val breath = if (highlight != null && !calm) {
            rememberInfiniteTransition(label = "highlight").animateFloat(
                0f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
            )
        } else {
            null
        }
        var frame by remember { mutableLongStateOf(0L) }
        LaunchedEffect(picture, motion, layout) {
            field.show(picture, motion, layout)
            try {
                while (field.isMoving) withFrameNanos { field.advance(it); frame = it }
            } finally {
                field.pause()
            }
        }
        // Each in a layer of its own, so the ring breathing does not draw the whole board again.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            frame   // read, so each frame of a move is drawn
            field.show(picture, motion, layout)
            drawBoard(layout, sprites, labels, measurer, picture, field, toMove, sideNames, countsHouses, showCounts, showHouseNames) { lift[it].value }
        }
        if (highlight != null) {
            Canvas(Modifier.fillMaxSize().graphicsLayer()) { drawHighlight(layout, highlight, breath?.value ?: 0f, labels.point) }
        }

        for (player in Player.entries) {
            val rect = layout.storeRect(player)
            Box(
                Modifier
                    .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                    .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                    .testTag(TestTags.store(player.label))
                    .semantics {
                        // The seeds are part of the name, not a separate state: TalkBack reads them together
                        // either way, and the end-to-end tests (Appium, Maestro) can only read a name.
                        contentDescription = "Store ${player.label}, ${picture.stores[player.rawValue]} seeds"
                    },
            )
        }
        // The plaques on the rails: whose row is whose, read out as well as drawn.
        for (player in Player.entries) {
            val rect = layout.plaqueRect(player) ?: continue
            val held = picture.territory.count { it == player }
            val name = sideNames[player.rawValue]
            Box(
                Modifier
                    .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                    .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                    .testTag("plaque-${player.label}")
                    .semantics {
                        contentDescription = if (countsHouses) "$name: $held ${if (held == 1) "house" else "houses"}" else "$name: row ${player.label}"
                    },
            )
        }
        // A touch target is the pit, and never less than 48 dp.
        val target = max(layout.ringRadius * 2, with(density) { Theme.MIN_TOUCH_DP.dp.toPx() })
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
                        contentDescription = "$name, ${picture.houses[house]} seeds"
                        if (onPreview != null && house in playable) {
                            customActions = listOf(CustomAccessibilityAction("Preview this move") { onPreview(house); true })
                        }
                    }
                    // No ripple: the lift is the answer to a touch.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !busy,
                        onClickLabel = "Sow",
                        role = Role.Button,
                    ) {
                        scope.launch { press(house) }
                        onHouse(house)
                    },
            )
        }
    }
}

/** The picture the board last came to rest on, and whose turn it showed. */
private class Shown {
    var picture: BoardPicture? = null
    var toMove: Player? = null
}

/** The type on the board, sized from the board as iOS sizes it (`BoardScene.relayout`, `drawSides`). */
private class BoardLabels(layout: BoardLayout, private val density: Density) {
    private fun size(pixels: Float, smallest: TextUnit = Theme.SMALLEST_SIZE.sp): TextUnit =
        with(density) { pixels.toSp() }.let { if (it.value < smallest.value) smallest else it }

    /** iOS draws the counts in Georgia; here the same serif the titles use, in its text cut. */
    val count = TextStyle(fontFamily = Theme.serifText, fontWeight = FontWeight.Medium, fontSize = size(layout.cell * 0.2f), color = Color(0xE6F5E6C7))
    val countShadow = count.copy(color = Color(0xD9140A05))

    /** A house's name: iOS draws it in bold Georgia, in brass. */
    val name = TextStyle(fontFamily = Theme.serifText, fontWeight = FontWeight.Bold, fontSize = size(layout.cell * 0.18f), color = Color(0xFFF2BD38))
    val store = count.copy(fontSize = size(layout.cell * 0.3f), color = Color(0xE6EDE3D1))

    // The plaques are carved pieces, lettered to fit them: their type follows the plaque, not the reader's setting.
    private val condensed = FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
    fun plaqueName(pixels: Float) = TextStyle(fontFamily = condensed, fontWeight = FontWeight.SemiBold, fontSize = with(density) { pixels.toSp() })
    fun plaqueCount(pixels: Float) = TextStyle(fontFamily = Theme.serifTitle, fontWeight = FontWeight.Bold, fontSize = with(density) { pixels.toSp() })
    fun plaqueWord(pixels: Float) = TextStyle(fontFamily = Theme.serifText, fontWeight = FontWeight.Normal, fontSize = with(density) { pixels.toSp() })

    val plaqueInk = Color(0xFFF5E6C7)
    /** One iOS point, for the counts' shadow. */
    val point = density.density
}

/**
 * One frame of the board, back to front in the order of the iOS scene's layers: slab, rails,
 * pits and troughs, rings, plaques, seeds (every shadow under every seed), then the counts.
 */
private fun DrawScope.drawBoard(
    layout: BoardLayout, sprites: BoardSprites, labels: BoardLabels, measurer: TextMeasurer,
    picture: BoardPicture, field: SeedField, toMove: Player?, sideNames: List<String>, countsHouses: Boolean,
    showCounts: Boolean, showHouseNames: Boolean, lift: (Int) -> Float,
) {
    drawImage(sprites.slab)

    for (player in Player.entries) {
        val rect = layout.railRect(player) ?: continue
        val rail = sprites.rails[player.rawValue] ?: continue
        drawImage(rail, Offset(rect.left, rect.top), alpha = if (player == toMove) 1f else 0.7f)
    }

    for (player in Player.entries) {
        val rect = layout.storeRect(player)
        val center = Offset(rect.centerX, rect.centerY)
        // The trough lies along the bowl's long side: across the board upright, up its ends when it lies wide.
        rotate(if (layout.orientation == BoardLayout.Orientation.Horizontal) -90f else 0f, center) {
            drawCentered(sprites.trough, center)
        }
    }
    for (house in 0 until 12) {
        val center = layout.houseCenter(house).let { Offset(it.x, it.y) }
        scale(lift(house), center) { drawCentered(sprites.pit, center) }
    }

    for (house in 0 until 12) {
        val owner = picture.territory[house]
        val center = layout.houseCenter(house).let { Offset(it.x, it.y) }
        drawCentered(sprites.rings[owner.rawValue], center, alpha = if (owner == toMove) 1f else 0.6f)
    }
    for (player in Player.entries) {
        val rect = layout.plaqueRect(player) ?: continue
        val plaque = sprites.plaques[player.rawValue] ?: continue
        val active = player == toMove
        drawImage(plaque, Offset(rect.left, rect.top), alpha = if (active) 1f else 0.8f)
        // The plaque's panel runs from 23 % to 77 % of its height, divided by two brass bars at
        // 41 % and 67 %: the name above the bars and the count of houses between them (Nam-Nam),
        // or the name alone between the bars.
        val ink = labels.plaqueInk.copy(alpha = if (active) 1f else 0.75f)
        fun label(text: String, style: TextStyle, at: Float) {
            var measured = measurer.measure(text, style.copy(color = ink), maxLines = 1, softWrap = false)
            val room = rect.width * 0.72f
            if (measured.size.width > room) {
                measured = measurer.measure(text, style.copy(color = ink, fontSize = style.fontSize * (room / measured.size.width)), maxLines = 1, softWrap = false)
            }
            drawText(measured, topLeft = Offset(rect.centerX - measured.size.width / 2f, rect.top + rect.height * at - measured.size.height / 2f))
        }
        val name = sideNames[player.rawValue]
        if (countsHouses) {
            val held = picture.territory.count { it == player }
            label(name, labels.plaqueName(rect.width * 0.22f), 0.32f)
            label(held.toString(), labels.plaqueCount(rect.width * 0.4f), 0.54f)
            label(if (held == 1) "house" else "houses", labels.plaqueWord(rect.width * 0.17f), 0.715f)
        } else {
            label(name, labels.plaqueName(rect.width * 0.26f), 0.54f)
        }
    }

    // Seeds, as the iOS scene layers them: rings of light under the seeds at rest (every shadow
    // under every seed), and over them all the seeds in the hand or in the air.
    val r = layout.seedRadius
    for (ring in field.rings) {
        val center = Offset(ring.x, ring.y)
        if (ring.isPuff) {
            drawCircle(Color.White.copy(alpha = ring.alpha), r * 0.9f * ring.spread, center, style = Stroke(labels.point))
        } else {
            val radius = layout.houseRadius
            drawOval(
                Color(0x99190D05).copy(alpha = 0.6f * ring.alpha), Offset(center.x - radius, center.y - radius * 0.86f),
                Size(radius * 2, radius * 1.72f), style = Stroke(2 * labels.point),
            )
        }
    }
    fun shadow(seed: SeedField.Seed) {
        // Lifted, the shadow slides away and fades: that is what reads as height.
        val dx = r * (0.18f + 0.72f * seed.lift)
        val dy = r * (0.22f + 0.88f * seed.lift)
        drawOval(Color.Black.copy(alpha = 0.42f * (1f - 0.78f * seed.lift)), Offset(seed.x - r + dx, seed.y - r * 0.85f + dy), Size(r * 2.0f, r * 1.7f))
    }
    fun body(seed: SeedField.Seed) {
        val center = Offset(seed.x, seed.y)
        val size = seed.scale * (1f + 0.18f * seed.lift)
        withTransform({
            scale(size, size * seed.squash, center)
            rotate(seed.turn, center)
        }) { drawCentered(sprites.seeds[seed.sprite], center) }
    }
    val resting = field.resting
    for (seed in resting) shadow(seed)
    for (seed in resting) body(seed)
    for (seed in field.flying) {
        shadow(seed)
        body(seed)
    }

    // Kept on the board: on a short, wide board the outer labels would otherwise run off it.
    fun onBoard(at: BoardLayout.Point, width: Int, height: Int) = Offset(
        (at.x - width / 2f).coerceIn(0f, max(0f, size.width - width)),
        (at.y - height / 2f).coerceIn(0f, max(0f, size.height - height)),
    )
    // Names (A1…B6) beside their houses, when asked for: the lesson, or the player's setting.
    if (showHouseNames) {
        for (house in 0 until 12) {
            val text = measurer.measure("${if (house < 6) "A" else "B"}${house % 6 + 1}", labels.name)
            drawText(text, topLeft = onBoard(layout.nameLabelPoint(house), text.size.width, text.size.height))
        }
    }
    // Counts beside their houses, when asked for: the lesson, the riddles, or the player's setting.
    // Nothing is written for none.
    if (showCounts) {
        for (house in 0 until 12) {
            if (picture.houses[house] <= 0) continue
            val text = measurer.measure(picture.houses[house].toString(), labels.count)
            val topLeft = onBoard(layout.countLabelPoint(house, withName = showHouseNames), text.size.width, text.size.height)
            drawText(measurer.measure(picture.houses[house].toString(), labels.countShadow), topLeft = topLeft + Offset(0.7f, 0.9f) * labels.point)
            drawText(text, topLeft = topLeft)
        }
    }
    // The score, at the outer end of each trough: always.
    for (player in Player.entries) {
        val count = picture.stores[player.rawValue]
        if (count <= 0) continue
        val at = layout.storeLabelPoint(player)
        val text = measurer.measure(count.toString(), labels.store)
        drawText(text, topLeft = Offset(at.x - text.size.width / 2f, at.y - text.size.height / 2f))
    }
}

/**
 * The house to tap: a gold ring just outside its carved one, softly glowing. [breath] runs
 * 0 → 1 → 0: the ring grows 6 % and fades to 55 %, as iOS's pulses. Round, as the carved rings are.
 */
private fun DrawScope.drawHighlight(layout: BoardLayout, house: Int, breath: Float, point: Float) {
    val center = layout.houseCenter(house).let { Offset(it.x, it.y) }
    val radius = (layout.ringDiameter / 2 + 3 * point) * (1f + 0.06f * breath)
    val alpha = 1f - 0.45f * breath
    drawCircle(HIGHLIGHT.copy(alpha = 0.18f * alpha), radius + 3 * point, center, style = Stroke(10 * point))
    drawCircle(HIGHLIGHT.copy(alpha = 0.35f * alpha), radius, center, style = Stroke(6 * point))
    drawCircle(Color(0xFFF2C94C).copy(alpha = alpha), radius, center, style = Stroke(2.5f * point))
}

/** The lesson's and the hint's gold: iOS's (0.85, 0.65, 0.13). */
private val HIGHLIGHT = Color(0xFFD9A621)

private fun DrawScope.drawCentered(image: ImageBitmap, center: Offset, alpha: Float = 1f) {
    drawImage(image, Offset(center.x - image.width / 2f, center.y - image.height / 2f), alpha = alpha)
}

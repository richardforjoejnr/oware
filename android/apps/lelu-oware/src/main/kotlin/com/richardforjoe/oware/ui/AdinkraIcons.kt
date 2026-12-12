package com.richardforjoe.oware.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.max

/**
 * The Adinkra glyphs used as icons, each only where its meaning fits: Sankofa for Undo, Nyansapo
 * for Hint (docs/DESIGN_PRINCIPLES.md). The same curves and the same numbers as the iOS
 * `AdinkraIcons.swift`, drawn in a unit square and stroked, so they read cleanly at button size.
 * Meanings and sources are logged in `ios/apps/lelu-oware/docs/CULTURE_SOURCES.md`.
 */
enum class Adinkra(private val outline: (Size) -> Path) {
    /**
     * Sankofa, the bird that turns its head to fetch the egg from its back: "go back and take
     * it", learning from the past. Used for Undo.
     */
    Sankofa({ size ->
        Path().apply {
            fun pt(x: Float, y: Float) = Offset(x * size.width, y * size.height)
            fun move(p: Offset) = moveTo(p.x, p.y)
            fun line(p: Offset) = lineTo(p.x, p.y)
            fun curve(to: Offset, c1: Offset, c2: Offset) = cubicTo(c1.x, c1.y, c2.x, c2.y, to.x, to.y)
            // Body: a slender lens with the tail lifted, then belly, breast and back.
            move(pt(0.04f, 0.48f))
            curve(to = pt(0.58f, 0.84f), c1 = pt(0.08f, 0.80f), c2 = pt(0.40f, 0.90f))
            curve(to = pt(0.78f, 0.60f), c1 = pt(0.74f, 0.82f), c2 = pt(0.82f, 0.72f))
            curve(to = pt(0.04f, 0.48f), c1 = pt(0.70f, 0.50f), c2 = pt(0.36f, 0.58f))
            close()
            // Neck rising from the breast, head curling back over the body, beak towards the egg.
            move(pt(0.74f, 0.58f))
            curve(to = pt(0.66f, 0.16f), c1 = pt(0.90f, 0.46f), c2 = pt(0.86f, 0.16f))
            curve(to = pt(0.50f, 0.31f), c1 = pt(0.54f, 0.16f), c2 = pt(0.46f, 0.22f))
            // The egg on its back.
            val egg = pt(0.47f, 0.42f)
            addOval(Rect(egg.x - 0.045f * size.width, egg.y - 0.045f * size.height, egg.x + 0.045f * size.width, egg.y + 0.045f * size.height))
            // Legs.
            move(pt(0.38f, 0.86f)); line(pt(0.35f, 0.97f))
            move(pt(0.52f, 0.87f)); line(pt(0.55f, 0.97f))
        }
    }),

    /**
     * Nyansapo, the wisdom knot: a strand looping out at each corner of a small square.
     * Wisdom, ingenuity, patience. Used for Hint.
     */
    Nyansapo({ size ->
        Path().apply {
            fun pt(x: Float, y: Float) = Offset(x * size.width, y * size.height)
            fun unit(v: Offset): Offset = v / max(hypot(v.x, v.y), 0.0001f)
            fun add(a: Offset, v: Offset, k: Float) = Offset(a.x + v.x * k * size.width, a.y + v.y * k * size.height)
            fun curve(to: Offset, c1: Offset, c2: Offset) = cubicTo(c1.x, c1.y, c2.x, c2.y, to.x, to.y)
            val s = 0.11f       // half side of the inner square
            val reach = 0.36f   // how far each loop reaches past its corner
            val pull = 0.24f    // control-point distance
            val corners = listOf(pt(0.5f - s, 0.5f + s), pt(0.5f - s, 0.5f - s), pt(0.5f + s, 0.5f - s), pt(0.5f + s, 0.5f + s))
            moveTo(corners[0].x, corners[0].y)
            for (i in 0 until 4) {
                val a = corners[i]
                val b = corners[(i + 1) % 4]
                val c = corners[(i + 2) % 4]
                val d1 = unit(b - a)   // arriving direction
                val d2 = unit(c - b)   // leaving direction
                val diag = unit(d1 - d2)
                val apexTangent = unit(-(d1 + d2))
                val apex = add(b, diag, reach)
                lineTo(b.x, b.y)
                curve(to = apex, c1 = add(b, d1, pull), c2 = add(apex, apexTangent, -pull))
                curve(to = b, c1 = add(apex, apexTangent, pull), c2 = add(b, d2, -pull))
            }
            close()
        }
    });

    /** The glyph's outline in a box of [size]; stroke it, do not fill it. */
    fun path(size: Size): Path = outline(size)
}

/**
 * A stroked Adinkra glyph the size of an icon, as the iOS `AdinkraGlyph`: 20 across, a 1.6 line
 * with round ends. Decoration beside a button's word, so screen readers pass over it.
 */
@Composable
fun AdinkraGlyph(icon: Adinkra, modifier: Modifier = Modifier, size: Dp = 20.dp, lineWidth: Dp = 1.6.dp, color: Color = Theme.ivoryDim) {
    Canvas(modifier.size(size)) {
        drawPath(icon.path(this.size), color, style = Stroke(lineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

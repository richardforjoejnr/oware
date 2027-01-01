package com.richardforjoe.oware.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The icons on Undo and Hint: an arrow turning back and a light bulb. The same curves and the same
 * numbers as the iOS `ActionIcons.swift`, drawn in a unit square and stroked. Plain signs on purpose:
 * Adinkra designs are protected in Ghana and need permission (docs/DESIGN_PRINCIPLES.md).
 */
enum class ActionIcon(private val outline: (Size) -> Path) {
    /** An arrow turning back. Used for Undo. */
    Back({ size ->
        Path().apply {
            fun pt(x: Float, y: Float) = Offset(x * size.width, y * size.height)
            fun move(p: Offset) = moveTo(p.x, p.y)
            fun line(p: Offset) = lineTo(p.x, p.y)
            fun curve(to: Offset, c1: Offset, c2: Offset) = cubicTo(c1.x, c1.y, c2.x, c2.y, to.x, to.y)
            move(pt(0.34f, 0.12f)); line(pt(0.10f, 0.36f)); line(pt(0.34f, 0.60f))
            move(pt(0.10f, 0.36f)); line(pt(0.62f, 0.36f))
            curve(to = pt(0.62f, 0.88f), c1 = pt(0.98f, 0.36f), c2 = pt(0.98f, 0.88f))
            line(pt(0.36f, 0.88f))
        }
    }),

    /** A light bulb. Used for Hint. */
    Bulb({ size ->
        Path().apply {
            fun pt(x: Float, y: Float) = Offset(x * size.width, y * size.height)
            fun move(p: Offset) = moveTo(p.x, p.y)
            fun line(p: Offset) = lineTo(p.x, p.y)
            fun curve(to: Offset, c1: Offset, c2: Offset) = cubicTo(c1.x, c1.y, c2.x, c2.y, to.x, to.y)
            move(pt(0.36f, 0.72f))
            curve(to = pt(0.20f, 0.36f), c1 = pt(0.36f, 0.58f), c2 = pt(0.20f, 0.52f))
            curve(to = pt(0.50f, 0.06f), c1 = pt(0.20f, 0.18f), c2 = pt(0.34f, 0.06f))
            curve(to = pt(0.80f, 0.36f), c1 = pt(0.66f, 0.06f), c2 = pt(0.80f, 0.18f))
            curve(to = pt(0.64f, 0.72f), c1 = pt(0.80f, 0.52f), c2 = pt(0.64f, 0.58f))
            close()
            move(pt(0.38f, 0.83f)); line(pt(0.62f, 0.83f))
            move(pt(0.43f, 0.94f)); line(pt(0.57f, 0.94f))
        }
    });

    /** The icon's outline in a box of [size]; stroke it, do not fill it. */
    fun path(size: Size): Path = outline(size)
}

/**
 * A stroked icon, as the iOS `ActionGlyph`: 20 across, a 1.6 line with round ends. Decoration beside a
 * button's word, so screen readers pass over it.
 */
@Composable
fun ActionGlyph(icon: ActionIcon, modifier: Modifier = Modifier, size: Dp = 20.dp, lineWidth: Dp = 1.6.dp, color: Color = Theme.ivoryDim) {
    Canvas(modifier.size(size)) {
        drawPath(icon.path(this.size), color, style = Stroke(lineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

package com.richardforjoe.oware

import androidx.compose.ui.graphics.Color
import com.richardforjoe.oware.ui.Theme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Text colours on the app's own backgrounds meet WCAG AA (4.5:1 for body text). The twin of the
 * iOS `ThemeContrastTests`: this checks the colours themselves.
 */
class ThemeContrastTest {
    private fun luminance(r: Float, g: Float, b: Float): Double {
        fun lin(v: Float): Double = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }

    /** Contrast of `text` (with its opacity blended over `background`) against `background`. */
    private fun contrast(text: Color, background: Color): Double {
        val a = text.alpha
        val l1 = luminance(text.red * a + background.red * (1 - a), text.green * a + background.green * (1 - a), text.blue * a + background.blue * (1 - a))
        val l2 = luminance(background.red, background.green, background.blue)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun `text colours meet AA on every background`() {
        val texts = listOf("ivory" to Theme.ivory, "ivoryDim" to Theme.ivoryDim, "gold" to Theme.gold)
        val backgrounds = listOf("night" to Theme.night, "ember" to Theme.ember, "emberLight" to Theme.emberLight)
        for ((textName, text) in texts) {
            for ((backgroundName, background) in backgrounds) {
                val ratio = contrast(text, background)
                assertTrue(ratio >= 4.5, "$textName on $backgroundName is ${"%.1f".format(ratio)}:1")
            }
        }
    }
}

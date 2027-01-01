package com.richardforjoe.oware

import android.content.Intent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.ui.ActionIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The icons are drawn inside the box they are given, at any size. The twin of the iOS
 * `ActionIconsTests`. Run by Robolectric with Android's own drawing code, which measures the path.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ActionIconsTest {
    private val box = Size(100f, 100f)
    private fun Rect.isInside(outer: Rect) = left >= outer.left && top >= outer.top && right <= outer.right && bottom <= outer.bottom

    /**
     * The box round what is drawn. (Android's own `getBounds` is the box round the curves'
     * control points, which lie outside the line; the path is followed in short straight pieces
     * instead, as SwiftUI's `boundingRect` measures it.)
     */
    private fun Path.drawnBounds(): Rect {
        val points = asAndroidPath().approximate(0.05f)
        val xs = points.filterIndexed { index, _ -> index % 3 == 1 }
        val ys = points.filterIndexed { index, _ -> index % 3 == 2 }
        return Rect(xs.min(), ys.min(), xs.max(), ys.max())
    }

    @Test
    fun `both icons fill their box without leaving it`() {
        for (icon in ActionIcon.entries) {
            val bounds = icon.path(box).drawnBounds()
            assertTrue("$icon $bounds", bounds.isInside(Rect(0f, 0f, 100f, 100f)))
            assertTrue("$icon $bounds", bounds.height > 70)
        }
    }

    @Test
    fun `the bulb is symmetric`() {
        assertEquals(50f, ActionIcon.Bulb.path(box).drawnBounds().center.x, 0.5f)
    }

    /** iOS draws into a rectangle anywhere; here an icon is drawn from the corner of its own canvas, so only the size varies. */
    @Test
    fun `icons scale with their box`() {
        val small = ActionIcon.Back.path(Size(20f, 20f)).drawnBounds()
        assertTrue("$small", small.isInside(Rect(0f, 0f, 20f, 20f)))
        assertTrue("$small", small.width > 14 && small.height > 14)
    }
}

/**
 * The switches a test passes when it starts the app. The twin of the iOS `OwareAppTests` test
 * that a switch is read in each form test tools pass it: Maestro and Appium pass true/false as
 * text or as a real true/false. (Its other two tests are about analytics, Game Center and the tip
 * jar, which Android does not have.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LaunchOptionsTest {
    @Test
    fun `a switch is read in each form test tools pass it`() {
        assertTrue(LaunchOptions(Intent().putExtra("fastAnimations", true)).fastAnimations)
        assertTrue(LaunchOptions(Intent().putExtra("fastAnimations", "true")).fastAnimations)
        assertTrue(LaunchOptions(Intent().putExtra("rules", "abapa").putExtra("fastAnimations", "YES")).fastAnimations)
        assertTrue(LaunchOptions(Intent().putExtra("resetState", "1")).resetState)
        assertFalse(LaunchOptions(Intent().putExtra("fastAnimations", "false")).fastAnimations)
        assertFalse(LaunchOptions(Intent().putExtra("fastAnimations", false)).fastAnimations)
        assertFalse(LaunchOptions(Intent().putExtra("fastAnimation", true)).fastAnimations)
        assertFalse(LaunchOptions(Intent()).fastAnimations)
        assertFalse(LaunchOptions(null).resetState)
    }

    @Test
    fun `a test can ask for its rules, and anything else is the player's own`() {
        assertEquals(RuleSet.Variant.Abapa, LaunchOptions(Intent().putExtra("rules", "abapa")).variant)
        assertEquals(RuleSet.Variant.NamNam, LaunchOptions(Intent().putExtra("rules", "namnam")).variant)
        assertEquals(RuleSet.Variant.NamNam, LaunchOptions(Intent().putExtra("rules", "Nam-Nam")).variant)
        assertNull(LaunchOptions(Intent().putExtra("rules", "chess")).variant)
        assertNull(LaunchOptions(Intent()).variant)
    }
}

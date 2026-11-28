package com.richardforjoe.oware

import androidx.compose.ui.graphics.toArgb
import com.richardforjoe.oware.ui.Theme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `ui/Theme.kt` against `shared/tokens/tokens.json`, the one written list of the colours, type
 * sizes and timings both apps use (docs/ANDROID.md §5.3). A value changed in one and not the
 * other fails here.
 */
class ThemeTokensTest {
    private val tokens: JsonObject = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "shared/tokens/tokens.json") }.first { it.isFile }
        .let { Json.parseToJsonElement(it.readText()).jsonObject }

    private fun group(name: String) = tokens.getValue(name).jsonObject

    @Test
    fun `every colour in the file is the colour in the theme, and the theme has no others`() {
        val written = group("color").mapValues { it.value.jsonPrimitive.content.uppercase() }
        val drawn = Theme.palette.mapValues { "#%06X".format(it.value.toArgb() and 0xFFFFFF) }
        assertTrue(written.size >= 19, "the palette was read from the file: $written")
        assertEquals(written, drawn)
        assertTrue(Theme.palette.values.all { it.alpha == 1f }, "the palette's colours are solid; opacity is its own token")
    }

    @Test
    fun `the dimmed inks are ivory at the opacities in the file`() {
        val opacity = group("opacity")
        assertEquals(setOf("ivoryDim", "onPhoto"), opacity.keys)
        assertEquals(opacity.getValue("ivoryDim").jsonPrimitive.float, Theme.IVORY_DIM_OPACITY)
        assertEquals(opacity.getValue("onPhoto").jsonPrimitive.float, Theme.ON_PHOTO_OPACITY)
        assertEquals(Theme.ivory.copy(alpha = Theme.IVORY_DIM_OPACITY), Theme.ivoryDim)
        assertEquals(Theme.ivory.copy(alpha = Theme.ON_PHOTO_OPACITY), Theme.onPhoto)
    }

    @Test
    fun `type sizes are the ones in the file and nothing is set smaller than the smallest`() {
        val type = group("type").mapValues { it.value.jsonPrimitive.int }
        assertEquals(mapOf("title" to Theme.TITLE_SIZE, "body" to Theme.BODY_SIZE, "caption" to Theme.CAPTION_SIZE, "smallest" to Theme.SMALLEST_SIZE), type)
        assertEquals(Theme.TITLE_SIZE.toFloat(), Theme.title().fontSize.value)
        assertEquals(Theme.BODY_SIZE.toFloat(), Theme.body().fontSize.value)
        assertEquals(Theme.CAPTION_SIZE.toFloat(), Theme.caption().fontSize.value)
        assertTrue(Theme.caption().fontSize.value >= Theme.SMALLEST_SIZE)
    }

    @Test
    fun `timings and the touch size are the ones in the file, and a sow step is inside its range`() {
        val motion = group("motion")
        assertEquals(setOf("sowStepMinMs", "sowStepMaxMs", "pressScale", "pressUpMs", "pressDownMs"), motion.keys)
        assertEquals(motion.getValue("sowStepMinMs").jsonPrimitive.int, Theme.SOW_STEP_MIN_MS)
        assertEquals(motion.getValue("sowStepMaxMs").jsonPrimitive.int, Theme.SOW_STEP_MAX_MS)
        assertEquals(motion.getValue("pressScale").jsonPrimitive.float, Theme.PRESS_SCALE)
        assertEquals(motion.getValue("pressUpMs").jsonPrimitive.int, Theme.PRESS_UP_MS)
        assertEquals(motion.getValue("pressDownMs").jsonPrimitive.int, Theme.PRESS_DOWN_MS)
        // The board paces a move from these (BoardSteps.pauses): the hand takes 120–160 ms between houses.
        assertEquals(120 to 160, Theme.SOW_STEP_MIN_MS to Theme.SOW_STEP_MAX_MS)
        assertEquals(mapOf("minTouchDp" to Theme.MIN_TOUCH_DP), group("control").mapValues { it.value.jsonPrimitive.int })
    }

    @Test
    fun `the file has no group this test does not read`() {
        assertEquals(setOf("about", "color", "opacity", "type", "motion", "control"), tokens.keys)
    }
}

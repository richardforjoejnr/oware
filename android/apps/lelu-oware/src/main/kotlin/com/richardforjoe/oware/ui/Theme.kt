package com.richardforjoe.oware.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.richardforjoe.oware.R

/**
 * Colours and type, the same values as the iOS `Theme.swift` (docs/DESIGN_PRINCIPLES.md: wood
 * browns, bone text, brass and olive accents). One fixed dark look; nothing follows the
 * wallpaper. The values are also written down in `shared/tokens/tokens.json`, and
 * `ThemeTokensTest` fails when this file and that one differ.
 */
object Theme {
    val night = Color(0xFF0F0A08)
    val ember = Color(0xFF291709)
    val wood = Color(0xFF3B2417)
    val woodDark = Color(0xFF1F120A)
    val ivory = Color(0xFFEBD9B8)

    /** Secondary text. 0.78 keeps at least 4.5:1 contrast on the dark screens and the wood tiles. */
    const val IVORY_DIM_OPACITY = 0.78f
    val ivoryDim = ivory.copy(alpha = IVORY_DIM_OPACITY)

    /** Secondary text over photos and wood grain, where the lightest grain sets the contrast. */
    const val ON_PHOTO_OPACITY = 0.92f
    val onPhoto = ivory.copy(alpha = ON_PHOTO_OPACITY)
    val gold = Color(0xFFD9A621)
    val goldLight = Color(0xFFF5D16B)
    val amber = Color(0xFFB37A1A)
    val emberLight = Color(0xFF3D2617)
    val kenteRed = Color(0xFFB3261F)
    val kenteGreen = Color(0xFF1F704A)
    val kenteGreenDeep = Color(0xFF124D30)
    val bark = Color(0xFF4A2C2A)
    val barkLight = Color(0xFF5A3E36)
    val bone = Color(0xFFEDE3D2)
    val brass = Color(0xFFC49627)
    val olive = Color(0xFF708238)

    /** The colour each side is marked in, as on its rail and rings: gold for South (A), red for North (B). */
    val sideSouth = Color(0xFFD9A621)
    val sideNorth = Color(0xFFC74029)

    /** Every colour by its name in `shared/tokens/tokens.json`. */
    val palette: Map<String, Color> = mapOf(
        "night" to night, "ember" to ember, "wood" to wood, "woodDark" to woodDark, "ivory" to ivory,
        "gold" to gold, "goldLight" to goldLight, "amber" to amber, "emberLight" to emberLight,
        "kenteRed" to kenteRed, "kenteGreen" to kenteGreen, "kenteGreenDeep" to kenteGreenDeep,
        "bark" to bark, "barkLight" to barkLight, "bone" to bone, "brass" to brass, "olive" to olive,
        "sideSouth" to sideSouth, "sideNorth" to sideNorth,
    )

    // Type. Sizes in sp, so they follow the reader's text size; nothing is set smaller than SMALLEST.
    const val TITLE_SIZE = 44
    const val BODY_SIZE = 17
    const val CAPTION_SIZE = 13
    const val SMALLEST_SIZE = 13

    // Motion (BoardScene.swift): a seed takes 120–160 ms to drop; a touched house lifts 3 % and settles.
    const val SOW_STEP_MIN_MS = 120
    const val SOW_STEP_MAX_MS = 160
    const val PRESS_SCALE = 1.03f
    const val PRESS_UP_MS = 60
    const val PRESS_DOWN_MS = 120

    /** The smallest thing a finger is asked to hit, in dp. */
    const val MIN_TOUCH_DP = 48

    /**
     * Source Serif 4, the titles' typeface (docs/ANDROID.md §9): one variable font file,
     * `res/font/source_serif_4.ttf`, under the SIL Open Font License
     * (`assets/licences/source-serif-4-OFL.txt`). [opticalSize] picks the cut drawn for that size
     * of text: finer for large titles, sturdier for small labels.
     */
    private fun sourceSerif(opticalSize: Float) = FontFamily(
        listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
            Font(
                R.font.source_serif_4, weight,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.Setting("opsz", opticalSize)),
            )
        },
    )

    /** Titles: the display cut. */
    val serifTitle: FontFamily = sourceSerif(opticalSize = 40f)

    /** Small serif text on the board (the seed counts): the text cut. */
    val serifText: FontFamily = sourceSerif(opticalSize = 14f)

    /** Titles in Source Serif 4; body and controls in the system sans (docs/ANDROID.md §7.4). */
    fun title(size: Int = TITLE_SIZE) = TextStyle(fontFamily = serifTitle, fontWeight = FontWeight.Medium, fontSize = size.sp, color = ivory)
    fun body(size: Int = BODY_SIZE) = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = size.sp, color = ivory)
    fun caption(size: Int = CAPTION_SIZE) = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = size.sp, color = ivoryDim)
}

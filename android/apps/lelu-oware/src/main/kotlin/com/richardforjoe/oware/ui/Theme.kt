package com.richardforjoe.oware.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Colours and type, the same values as the iOS `Theme.swift` (docs/DESIGN_PRINCIPLES.md: wood
 * browns, bone text, brass and olive accents). One fixed dark look; nothing follows the
 * wallpaper. These move to `shared/tokens/tokens.json` in step 4 of docs/ANDROID.md.
 */
object Theme {
    val night = Color(0xFF0F0A08)
    val ember = Color(0xFF291709)
    val wood = Color(0xFF3B2417)
    val woodDark = Color(0xFF1F120A)
    val ivory = Color(0xFFEBD9B8)
    val ivoryDim = ivory.copy(alpha = 0.78f)
    val gold = Color(0xFFD9A621)
    val goldLight = Color(0xFFF5D16B)
    val emberLight = Color(0xFF3D2617)
    val kenteRed = Color(0xFFB3261F)
    val kenteGreen = Color(0xFF1F704A)
    val bark = Color(0xFF4A2C2A)
    val barkLight = Color(0xFF5A3E36)
    val bone = Color(0xFFEDE3D2)
    val brass = Color(0xFFC49627)
    val olive = Color(0xFF708238)

    /** The seeds: the grey-green of nickernuts. */
    val seed = Color(0xFFB9BEA6)
    val seedShade = Color(0xFF7E8470)

    // Titles in the system serif until Source Serif 4 is bundled (step 4). Sizes in sp, so they
    // follow the reader's text size.
    fun title(size: Int = 44) = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = size.sp, color = ivory)
    fun body(size: Int = 17) = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = size.sp, color = ivory)
    fun caption(size: Int = 13) = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = size.sp, color = ivoryDim)
}

/**
 * The identifiers the end-to-end tests find things by: the same as the iOS app's accessibility
 * identifiers (apps/lelu-oware/e2e/helpers/board.ts). `TestTagsTest` holds this list to that file.
 */
object TestTags {
    const val HOME_TITLE = "home-title"
    const val CONTINUE = "btn-continue"
    const val PASS_PLAY = "btn-pass-play"
    const val MORE = "btn-more"
    const val RULES_ABAPA = "rules-abapa"
    const val RULES_NAM_NAM = "rules-namnam"
    const val BOARD = "board"
    const val TURN_INDICATOR = "turn-indicator"
    const val HINT = "hint"
    const val UNDO = "btn-undo"
    const val HOME = "btn-home"
    const val GAME_OVER_TITLE = "game-over-title"
    const val GAME_OVER_SCORE = "game-over-score"
    const val PLAY_AGAIN = "btn-play-again"
    const val HOME_OVERLAY = "btn-home-overlay"

    /** house-A1 … house-A6, house-B1 … house-B6. */
    fun house(index: Int) = "house-${if (index < 6) "A" else "B"}${index % 6 + 1}"

    /** store-A, store-B. */
    fun store(label: String) = "store-$label"

    /** Every identifier this build has, for the test that compares it with the iOS list. */
    val all: Set<String> = setOf(
        HOME_TITLE, CONTINUE, PASS_PLAY, MORE, RULES_ABAPA, RULES_NAM_NAM, BOARD, TURN_INDICATOR, HINT, UNDO, HOME,
        GAME_OVER_TITLE, GAME_OVER_SCORE, PLAY_AGAIN, HOME_OVERLAY, store("A"), store("B"),
    ) + (0 until 12).map { house(it) }
}

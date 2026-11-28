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

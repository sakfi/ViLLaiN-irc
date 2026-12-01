package com.villain.mirc.core.formatting

import androidx.compose.ui.graphics.Color

/**
 * Full 99-color mIRC palette (0-15 standard from mirc.ini [palettes] + 16-98 extended IRC colors).
 * Index 99 is reserved by the mIRC specification for "default foreground/background".
 */
object MircPalettes {
    private val Base16: List<Color> = listOf(
        Color(0xFFFFFFFF), // 00 White
        Color(0xFF000000), // 01 Black
        Color(0xFF00007F), // 02 Navy
        Color(0xFF009300), // 03 Green
        Color(0xFFFF0000), // 04 Red
        Color(0xFF7F0000), // 05 Maroon
        Color(0xFF9C009C), // 06 Purple
        Color(0xFFFC7F00), // 07 Orange
        Color(0xFFFFFF00), // 08 Yellow
        Color(0xFF00FC00), // 09 Light Green
        Color(0xFF009393), // 10 Teal
        Color(0xFF00FFFF), // 11 Cyan
        Color(0xFF0000FC), // 12 Royal Blue
        Color(0xFFFF00FF), // 13 Pink
        Color(0xFF7F7F7F), // 14 Gray
        Color(0xFFD2D2D2), // 15 Light Gray
    )

    private val Extended16To98: List<Color> = listOf(
        Color(0xFF470000), Color(0xFF472100), Color(0xFF474700), Color(0xFF324700),
        Color(0xFF004700), Color(0xFF00472C), Color(0xFF004747), Color(0xFF002747),
        Color(0xFF000047), Color(0xFF2E0047), Color(0xFF470047), Color(0xFF47002A),
        Color(0xFF740000), Color(0xFF743A00), Color(0xFF747400), Color(0xFF517400),
        Color(0xFF007400), Color(0xFF007449), Color(0xFF007474), Color(0xFF004074),
        Color(0xFF000074), Color(0xFF4B0074), Color(0xFF740074), Color(0xFF740045),
        Color(0xFFB50000), Color(0xFFB56300), Color(0xFFB5B500), Color(0xFF7DB500),
        Color(0xFF00B500), Color(0xFF00B571), Color(0xFF00B5B5), Color(0xFF0063B5),
        Color(0xFF0000B5), Color(0xFF7500B5), Color(0xFFB500B5), Color(0xFFB5006B),
        Color(0xFFFF0000), Color(0xFFFF8C00), Color(0xFFFFFF00), Color(0xFFB2FF00),
        Color(0xFF00FF00), Color(0xFF00FFA0), Color(0xFF00FFFF), Color(0xFF008CFF),
        Color(0xFF0000FF), Color(0xFFA500FF), Color(0xFFFF00FF), Color(0xFFFF0098),
        Color(0xFFFF5959), Color(0xFFFFB459), Color(0xFFFFFF71), Color(0xFFCFFF60),
        Color(0xFF6FFF6F), Color(0xFF65FFC9), Color(0xFF6DFFFF), Color(0xFF59B4FF),
        Color(0xFF5959FF), Color(0xFFC459FF), Color(0xFFFF66FF), Color(0xFFFF59BC),
        Color(0xFFFF9C9C), Color(0xFFFFD39C), Color(0xFFFFFF9C), Color(0xFFE2FF9C),
        Color(0xFF9CFF9C), Color(0xFF9CFFDB), Color(0xFF9CFFFF), Color(0xFF9CD3FF),
        Color(0xFF9C9CFF), Color(0xFFDC9CFF), Color(0xFFFF9CFF), Color(0xFFFF94D3),
        Color(0xFF000000), Color(0xFF131313), Color(0xFF282828), Color(0xFF363636),
        Color(0xFF4D4D4D), Color(0xFF656565), Color(0xFF818181), Color(0xFF9F9F9F),
        Color(0xFFBCBCBC), Color(0xFFE2E2E2), Color(0xFFFFFFFF),
    )

    val Full99: List<Color> = Base16 + Extended16To98

    fun colorForCode(code: Int): Color? =
        if (code in 0..98) Full99.getOrNull(code) else null
}

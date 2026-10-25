package com.nikhil.sentinelx.desktop.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp

// ── Obsidian Court type ──────────────────────────────────────────────────────
//
// Same files as the phone (resources/font, OFL): Cinzel for titles, labels and
// numbers; Cormorant Garamond for what is read. Cinzel carries a grafted ₹ at its
// digit height, so money never falls back to another face mid-number.

/** Display: titles, section names, counts, money. */
val CinzelFamily = FontFamily(
    Font("font/cinzel_semibold.ttf", FontWeight.SemiBold),
    Font("font/cinzel_bold.ttf", FontWeight.Bold),
    Font("font/cinzel_extrabold.ttf", FontWeight.ExtraBold),
    Font("font/cinzel_extrabold.ttf", FontWeight.Black),
)

/** Text: body copy, descriptions, form values. */
val CormorantFamily = FontFamily(
    Font("font/cormorant_medium.ttf", FontWeight.Normal),
    Font("font/cormorant_medium.ttf", FontWeight.Medium),
    Font("font/cormorant_semibold.ttf", FontWeight.SemiBold),
    Font("font/cormorant_bold.ttf", FontWeight.Bold),
    Font("font/cormorant_bold.ttf", FontWeight.Black),
    Font("font/cormorant_italic.ttf", FontWeight.Medium, FontStyle.Italic),
)

/**
 * Material's defaults with Cormorant as the running text. Desktop sizes run small
 * (density 1), and Cormorant's x-height is low, so the default text is SemiBold to
 * hold up at 11–13 sp.
 */
val ObsidianTypography = Typography().let { t ->
    fun TextStyle.court() = copy(fontFamily = CormorantFamily, fontWeight = FontWeight.SemiBold)
    t.copy(
        bodyLarge = t.bodyLarge.court(), bodyMedium = t.bodyMedium.court(), bodySmall = t.bodySmall.court(),
        labelLarge = t.labelLarge.court(), labelMedium = t.labelMedium.court(), labelSmall = t.labelSmall.court(),
        titleLarge = t.titleLarge.copy(fontFamily = CinzelFamily, fontWeight = FontWeight.Bold),
        titleMedium = t.titleMedium.court(), titleSmall = t.titleSmall.court(),
        headlineLarge = t.headlineLarge.copy(fontFamily = CinzelFamily, fontWeight = FontWeight.ExtraBold),
        displayLarge = t.displayLarge.copy(fontFamily = CinzelFamily, fontWeight = FontWeight.ExtraBold),
    )
}

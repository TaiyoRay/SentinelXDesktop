package com.nikhil.sentinelx.desktop.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Three-layer drifting nebula, the phone's `SentinelBackground` at desktop strength.
 *
 * The drift is slower here (26s vs 18s) and the alphas are lower. What reads as
 * atmospheric on a 6-inch screen becomes a distraction across a 27-inch monitor
 * where it fills your peripheral vision — the effect should register when you look
 * for it and disappear when you are working.
 *
 * Driven by the shared clock ([rememberClockPhase]) rather than a transition owned
 * here, so the gate and the curtain that splits it open draw the same sky at the
 * same instant and the hand-off between them cannot jump.
 */
@Composable
fun SentinelBackground(content: @Composable () -> Unit) {
    val drift = rememberClockPhase(ObsidianMotion.NEBULA_PERIOD_MS, swing = true)
    Box(
        Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .drawBehind {
                val phase = drift.value
                drawRect(Brush.radialGradient(
                    colors = listOf(GoldDim.copy(alpha = 0.10f + phase * 0.03f), Color.Transparent),
                    center = Offset(size.width * (0.12f + phase * 0.10f), size.height * (0.18f + phase * 0.12f)),
                    radius = size.width * 0.95f
                ))
                drawRect(Brush.radialGradient(
                    colors = listOf(CyanGlowDim.copy(alpha = 0.06f + phase * 0.025f), Color.Transparent),
                    center = Offset(size.width * (0.88f - phase * 0.14f), size.height * (0.80f - phase * 0.09f)),
                    radius = size.width * 0.8f
                ))
                drawRect(Brush.radialGradient(
                    colors = listOf(Color(0xFF12121A).copy(alpha = 0.5f), Color.Transparent),
                    center = Offset(size.width * 0.45f, size.height * 0.4f),
                    radius = size.minDimension * 0.9f
                ))
            }
    ) {
        content()
    }
}

/**
 * A rune watermark for a pane corner — the phone's signature flourish.
 *
 * Drawn at very low alpha so it reads as texture rather than content. Anything
 * bolder competes with the data, which is what you actually came to look at.
 */
@Composable
fun RuneWatermark(glyph: String, modifier: Modifier = Modifier) {
    androidx.compose.material3.Text(
        text = glyph,
        color = GoldDark.copy(alpha = 0.055f),
        fontSize = androidx.compose.ui.unit.TextUnit(148f, androidx.compose.ui.unit.TextUnitType.Sp),
        modifier = modifier
    )
}

package com.bykite.mortisespace.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.bykite.mortisespace.mortisecore.WoodSpecies
import com.pico.spatial.ui.design.SliderColors
import com.pico.spatial.ui.design.SliderDefaults
import com.pico.spatial.ui.design.SwitchColors
import com.pico.spatial.ui.design.SwitchDefaults

/**
 * Eastern woodcraft palette (宣纸暖底 + 黑胡桃墨字 + 朱砂印章 + 拉丝黄铜).
 * Designed for high readability and authentic craft warmth on PICO OS 6 Spatial windows.
 */
object MortisePalette {
    val ParchmentBg = Color(0xFFF6EFE4)
    val ParchmentCard = Color(0xFFECE2D2)
    val ParchmentElevated = Color(0xFFFCF8F2)
    val ParchmentInset = Color(0xFFE3D5BF)

    val WalnutInk = Color(0xFF2A1C13)
    val WalnutSecondary = Color(0xFF5D4637)
    val WalnutMuted = Color(0xFF836B59)

    val CinnabarSeal = Color(0xFFB73A2A)
    val CinnabarSoft = Color(0x22B73A2A)
    val BrassAccent = Color(0xFFB38332)
    val BrassSoft = Color(0x28B38332)
    val JadeOk = Color(0xFF2C6E58)
    val JadeSoft = Color(0x222C6E58)

    val BorderWarm = Color(0x365A4030)
    val BorderStrong = Color(0x665A4030)
    val TrackRecessed = Color(0xFFCBBBA2)

    val DockSurface = Color(0xE8241912)
    val DockChip = Color(0x30F6EFE4)
    val DockText = Color(0xFFF6EFE4)
    val DockMuted = Color(0xFFBFA994)

    @Composable
    fun sliderColors(): SliderColors = SliderDefaults.sliderColors(
        trackColor = TrackRecessed,
        progressColor = CinnabarSeal,
        progressHighColor = CinnabarSeal,
        thumbColor = WalnutInk,
        thumbHighColor = CinnabarSeal,
        segmentDotColor = BrassAccent,
    )

    @Composable
    fun switchColors(): SwitchColors = SwitchDefaults.switchColors(
        checkedThumbColor = ParchmentElevated,
        checkedTrackColor = CinnabarSeal,
        uncheckedThumbColor = ParchmentElevated,
        uncheckedTrackColor = TrackRecessed,
    )

    fun swatchFor(species: WoodSpecies): Color = when (species) {
        WoodSpecies.BLACK_WALNUT -> Color(0xFF4A3122)
        WoodSpecies.ROSEWOOD -> Color(0xFFA14B2A)
        WoodSpecies.MAPLE -> Color(0xFFD8BA8F)
        WoodSpecies.BRUSHED_BRASS -> Color(0xFFD3AD58)
    }
}

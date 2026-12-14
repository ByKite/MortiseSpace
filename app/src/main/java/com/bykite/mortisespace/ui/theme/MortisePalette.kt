package com.bykite.mortisespace.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.bykite.mortisespace.mortisecore.WoodSpecies
import com.pico.spatial.ui.design.SliderColors
import com.pico.spatial.ui.design.SliderDefaults
import com.pico.spatial.ui.design.SwitchColors
import com.pico.spatial.ui.design.SwitchDefaults

/**
 * Eastern museum woodcraft palette (温润半透宣纸 + 黑胡桃墨字 + 朱砂印章 + 拉丝黄铜 + 青玉松绿).
 * Balanced translucency lets the central PBR 2.0 timber sculpture command visual hierarchy
 * while maintaining crisp high-contrast typography across PICO OS 6 Spatial windows.
 */
object MortisePalette {
    val ParchmentBg = Color(0xEAF5EEE2)
    val ParchmentCard = Color(0xE8EBE0CE)
    val ParchmentElevated = Color(0xF5FCF8F2)
    val ParchmentInset = Color(0xDDE2D4BE)

    val WalnutInk = Color(0xFF1D130C)
    val WalnutSecondary = Color(0xFF3E2C20)
    val WalnutMuted = Color(0xFF5D4739)

    val CinnabarSeal = Color(0xFFB33222)
    val CinnabarSoft = Color(0x28B33222)
    val BrassAccent = Color(0xFFA67524)
    val BrassSoft = Color(0x2EA67524)
    val AmberWarn = Color(0xFFC87416)
    val AmberSoft = Color(0x2AC87416)
    val JadeOk = Color(0xFF1E634D)
    val JadeSoft = Color(0x261E634D)

    val BorderWarm = Color(0x3D5A4030)
    val BorderStrong = Color(0x706B4F35)
    val TrackRecessed = Color(0xFFCBBBA2)

    val DockSurface = Color(0xF01C140F)
    val DockElevated = Color(0xF2271C15)
    val DockChip = Color(0x2BF6EFE4)
    val DockText = Color(0xFFF6EFE4)
    val DockMuted = Color(0xFFC6B19A)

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

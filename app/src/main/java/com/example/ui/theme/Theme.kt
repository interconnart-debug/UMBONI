package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.example.data.model.ColorPaletteOption
import com.example.data.model.ThemeModeOption
import com.example.data.model.ThemePreset

val UmboniShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

fun parseHexColor(hex: String?, fallback: Color): Color {
    if (hex.isNullOrBlank()) return fallback
    return try {
        val cleaned = hex.trim().removePrefix("#")
        if (cleaned.length == 6) {
            Color(android.graphics.Color.parseColor("#$cleaned"))
        } else fallback
    } catch (_: IllegalArgumentException) {
        fallback
    }
}

private fun contrastingOn(color: Color): Color =
    if (color.luminance() > 0.45f) Color(0xFF131A16) else Color(0xFFFFFFFF)

private fun blend(a: Color, b: Color, ratio: Float): Color {
    val r = ratio.coerceIn(0f, 1f)
    return Color(
        red = a.red * (1f - r) + b.red * r,
        green = a.green * (1f - r) + b.green * r,
        blue = a.blue * (1f - r) + b.blue * r,
        alpha = 1f
    )
}

fun buildUmboniColorScheme(
    preset: ThemePreset,
    palette: ColorPaletteOption,
    darkTheme: Boolean,
    customAccentHex: String? = null,
    customBgHex: String? = null
): ColorScheme {
    val primarySeed = when (palette) {
        ColorPaletteOption.FOREST_GREEN -> ForestDeep
        ColorPaletteOption.BLUE -> PaletteBlue
        ColorPaletteOption.PURPLE -> PalettePurple
        ColorPaletteOption.ROSE -> PaletteRose
        ColorPaletteOption.TEAL -> PaletteTeal
        ColorPaletteOption.CHARCOAL -> PaletteCharcoal
        ColorPaletteOption.IVORY -> PaletteIvory
        ColorPaletteOption.GOLD -> PaletteGold
        ColorPaletteOption.CUSTOM -> parseHexColor(customAccentHex, ForestDeep)
    }

    val presetAdjustedPrimary = when {
        palette != ColorPaletteOption.FOREST_GREEN -> primarySeed
        preset == ThemePreset.MASCULINE -> Color(0xFF1B3A4B)
        preset == ThemePreset.FEMININE -> Color(0xFF5D3A4E)
        preset == ThemePreset.CUSTOM -> parseHexColor(customAccentHex, ForestDeep)
        else -> ForestDeep
    }

    val secondarySeed = when (palette) {
        ColorPaletteOption.FOREST_GREEN -> GoldAntique
        ColorPaletteOption.GOLD -> ForestPrimary
        ColorPaletteOption.ROSE -> GoldAntique
        ColorPaletteOption.IVORY -> ForestPrimary
        else -> GoldAntique
    }

    return if (darkTheme) {
        val primary = blend(presetAdjustedPrimary, Color.White, 0.42f)
        val baseBg = if (palette == ColorPaletteOption.CUSTOM || preset == ThemePreset.CUSTOM) {
            parseHexColor(customBgHex, ObsidianCanvas).let {
                if (it.luminance() > 0.3f) ObsidianCanvas else it
            }
        } else {
            blend(ObsidianCanvas, presetAdjustedPrimary, 0.08f)
        }
        val surface = blend(baseBg, Color.White, 0.06f)
        val surfaceHigh = blend(baseBg, Color.White, 0.12f)
        val primaryContainer = blend(presetAdjustedPrimary, Color.Black, 0.25f)
        darkColorScheme(
            primary = primary,
            onPrimary = contrastingOn(primary),
            primaryContainer = primaryContainer,
            onPrimaryContainer = blend(primary, Color.White, 0.65f),
            secondary = GoldLight,
            onSecondary = Color(0xFF211B09),
            secondaryContainer = blend(GoldAntique, Color.Black, 0.58f),
            onSecondaryContainer = GoldMist,
            tertiary = blend(secondarySeed, Color.White, 0.35f),
            background = baseBg,
            onBackground = MistText,
            surface = surface,
            onSurface = MistText,
            surfaceVariant = surfaceHigh,
            onSurfaceVariant = MistSecondary,
            outline = blend(ObsidianOutline, presetAdjustedPrimary, 0.18f),
            outlineVariant = blend(baseBg, Color.White, 0.16f),
            error = Color(0xFFF28B82),
            onError = Color(0xFF3E0A06)
        )
    } else {
        val baseBg = if (palette == ColorPaletteOption.CUSTOM || preset == ThemePreset.CUSTOM) {
            parseHexColor(customBgHex, IvoryCanvas).let {
                if (it.luminance() < 0.55f) IvoryCanvas else it
            }
        } else if (palette == ColorPaletteOption.IVORY) {
            Color(0xFFFDFCF9)
        } else {
            IvoryCanvas
        }
        val primaryContainer = blend(presetAdjustedPrimary, Color.White, 0.84f)
        val cardSurface = blend(baseBg, presetAdjustedPrimary, 0.045f)
        lightColorScheme(
            primary = presetAdjustedPrimary,
            onPrimary = contrastingOn(presetAdjustedPrimary),
            primaryContainer = primaryContainer,
            onPrimaryContainer = blend(presetAdjustedPrimary, Color.Black, 0.35f),
            secondary = secondarySeed,
            onSecondary = contrastingOn(secondarySeed),
            secondaryContainer = GoldMist,
            onSecondaryContainer = Color(0xFF3D2E08),
            tertiary = blend(presetAdjustedPrimary, secondarySeed, 0.45f),
            background = baseBg,
            onBackground = Color(0xFF1A221E),
            surface = IvorySurface,
            onSurface = Color(0xFF1A221E),
            surfaceVariant = cardSurface,
            onSurfaceVariant = StoneNeutral,
            outline = StoneOutline,
            outlineVariant = Color(0xFFE6E2D8),
            error = StatusDeclinedRed,
            onError = Color.White
        )
    }
}

@Composable
fun UmboniTheme(
    themePreset: ThemePreset = ThemePreset.NEUTRAL,
    colorPalette: ColorPaletteOption = ColorPaletteOption.FOREST_GREEN,
    themeMode: ThemeModeOption = ThemeModeOption.SYSTEM,
    customAccentHex: String? = null,
    customBgHex: String? = null,
    fontScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeModeOption.SYSTEM -> isSystemInDarkTheme()
        ThemeModeOption.LIGHT -> false
        ThemeModeOption.DARK -> true
    }
    val scheme = buildUmboniColorScheme(
        preset = themePreset,
        palette = colorPalette,
        darkTheme = isDark,
        customAccentHex = customAccentHex,
        customBgHex = customBgHex
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = buildUmboniTypography(fontScale),
        shapes = UmboniShapes,
        content = content
    )
}

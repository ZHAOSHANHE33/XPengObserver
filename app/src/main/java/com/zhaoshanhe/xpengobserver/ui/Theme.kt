package com.zhaoshanhe.xpengobserver.ui

import android.app.WallpaperManager
import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.LocalCouiDarkTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme

/**
 * 主题：随壁纸取色（Material You）为默认；关闭后回落 COUI 凝光蓝白预设色板。
 * 深浅色支持跟随系统或强制指定。
 *
 * 取色风格四档（与 md3Music 的 DynamicSchemeVariant 同一套理念）：
 *  0 跟随系统 = Android 原生 dynamicColorScheme（tonalSpot，最克制、ColorOS 同款观感）；
 *  1 表现 / 2 鲜艳 / 3 保真 = 以壁纸主色为种子走 material-color-utilities 的
 *    Expressive / Vibrant / Fidelity 调色板，显色度依次更贴壁纸原色。
 * 原生档取不到「种子」之外的调法（系统按壁纸整体派生），所以三档自取种子走本地派生。
 *
 * COUI 组件经 `CouiMaterial3Style` 适配跟随此 MaterialTheme 自动更新。
 */

private val CouiBlue = Color(0xFF0080FF)
private val CouiBlueNight = Color(0xFF1A8CFF)

/** 取色风格档位标签（下标与 SettingsStore.colorStyle 一一对应）。 */
val ColorStyleLabels = listOf("跟随系统", "表现", "鲜艳", "保真")

fun paletteStyleOf(index: Int): PaletteStyle = when (index) {
    1 -> PaletteStyle.Expressive
    2 -> PaletteStyle.Vibrant
    3 -> PaletteStyle.Fidelity
    else -> PaletteStyle.TonalSpot
}

/** 壁纸主色作为取色种子；读不到（无壁纸/ROM 不支持）时回落 COUI 凝光蓝。 */
fun wallpaperSeed(context: Context): Color = runCatching {
    WallpaperManager.getInstance(context)
        .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        ?.primaryColor
}.getOrNull()?.let { Color(it.toArgb()) } ?: CouiBlue

private val LightScheme = lightColorScheme(
    primary = CouiBlue,
    background = Color(0xFFF0F1F2),
    surface = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
)

private val DarkScheme = darkColorScheme(
    primary = CouiBlueNight,
    background = Color(0xFF101113),
    surface = Color(0xFF1E1E1E),
    surfaceContainer = Color(0xFF1E1E1E),
)

@Composable
fun MyAppTheme(
    dark: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    colorStyle: Int = 0,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme: ColorScheme = when {
        !dynamicColor -> if (dark) DarkScheme else LightScheme
        // 档 0：Android 原生派生（系统按壁纸整体调 tonalSpot，最稳）
        colorStyle <= 0 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        // 档 1-3：壁纸主色种子 + PaletteStyle 本地派生
        else -> {
            val seed = remember(colorStyle, dark) { wallpaperSeed(context) }
            rememberDynamicColorScheme(
                seedColor = seed,
                isDark = dark,
                isAmoled = false,
                style = paletteStyleOf(colorStyle),
                // 保真档启用扩展色集，更贴近壁纸原色相
                isExtendedFidelity = colorStyle == 3,
            )
        }
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalCouiDarkTheme provides dark) {
            content()
        }
    }
}

object ThemeDefaults {
    val couiStyle = CouiMaterial3Style()
}

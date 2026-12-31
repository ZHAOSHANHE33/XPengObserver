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
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeExpressive
import com.materialkolor.scheme.SchemeFidelity
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.SchemeVibrant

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

/** 档位 → material-color-utilities 的 DynamicScheme（默认对比度 0，与原生一致）。 */
private fun styledScheme(seedArgb: Int, dark: Boolean, style: Int): DynamicScheme {
    val hct = Hct.fromInt(seedArgb)
    return when (style) {
        1 -> SchemeExpressive(hct, dark, 0.0)
        2 -> SchemeVibrant(hct, dark, 0.0)
        3 -> SchemeFidelity(hct, dark, 0.0)
        else -> SchemeTonalSpot(hct, dark, 0.0)
    }
}

/**
 * M3 官方 tone 表：DynamicScheme 六个调色板 → ColorScheme。
 * 与 material3 `dynamicLight/DarkColorScheme` 内部映射一致（默认对比度）。
 * 不用 material-kolor 组合 ColorScheme：它按 JetBrains Compose M3 1.7.3 编译，
 * ColorScheme 构造签名与 androidx M3 1.5.0 不一致会运行时闪退，故只取其纯数学调色板，
 * 映射由本文件手写，编译期锁死 1.5.0 签名。
 */
private fun androidxScheme(s: DynamicScheme): ColorScheme {
    fun t(palette: TonalPalette, tone: Int) = Color(palette.tone(tone))
    val p = s.primaryPalette
    val sec = s.secondaryPalette
    val ter = s.tertiaryPalette
    val n = s.neutralPalette
    val nv = s.neutralVariantPalette
    val e = s.errorPalette
    return if (s.isDark) {
        darkColorScheme(
            primary = t(p, 80), onPrimary = t(p, 20),
            primaryContainer = t(p, 30), onPrimaryContainer = t(p, 90),
            inversePrimary = t(p, 40),
            secondary = t(sec, 80), onSecondary = t(sec, 20),
            secondaryContainer = t(sec, 30), onSecondaryContainer = t(sec, 90),
            tertiary = t(ter, 80), onTertiary = t(ter, 20),
            tertiaryContainer = t(ter, 30), onTertiaryContainer = t(ter, 90),
            background = t(n, 6), onBackground = t(n, 90),
            surface = t(n, 6), onSurface = t(n, 90),
            surfaceVariant = t(nv, 30), onSurfaceVariant = t(nv, 80),
            outline = t(nv, 60), outlineVariant = t(nv, 30),
            scrim = t(n, 0),
            inverseSurface = t(n, 90), inverseOnSurface = t(n, 20),
            error = t(e, 80), onError = t(e, 20),
            errorContainer = t(e, 30), onErrorContainer = t(e, 90),
            surfaceDim = t(n, 6), surfaceBright = t(n, 24),
            surfaceContainerLowest = t(n, 4), surfaceContainerLow = t(n, 10),
            surfaceContainer = t(n, 12), surfaceContainerHigh = t(n, 17),
            surfaceContainerHighest = t(n, 22),
        )
    } else {
        lightColorScheme(
            primary = t(p, 40), onPrimary = t(p, 100),
            primaryContainer = t(p, 90), onPrimaryContainer = t(p, 10),
            inversePrimary = t(p, 80),
            secondary = t(sec, 40), onSecondary = t(sec, 100),
            secondaryContainer = t(sec, 90), onSecondaryContainer = t(sec, 10),
            tertiary = t(ter, 40), onTertiary = t(ter, 100),
            tertiaryContainer = t(ter, 90), onTertiaryContainer = t(ter, 10),
            background = t(n, 98), onBackground = t(n, 10),
            surface = t(n, 98), onSurface = t(n, 10),
            surfaceVariant = t(nv, 90), onSurfaceVariant = t(nv, 30),
            outline = t(nv, 50), outlineVariant = t(nv, 80),
            scrim = t(n, 0),
            inverseSurface = t(n, 20), inverseOnSurface = t(n, 95),
            error = t(e, 40), onError = t(e, 100),
            errorContainer = t(e, 90), onErrorContainer = t(e, 10),
            surfaceDim = t(n, 87), surfaceBright = t(n, 98),
            surfaceContainerLowest = t(n, 100), surfaceContainerLow = t(n, 96),
            surfaceContainer = t(n, 94), surfaceContainerHigh = t(n, 92),
            surfaceContainerHighest = t(n, 90),
        )
    }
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
        // 档 1-3：壁纸主色种子 + PaletteStyle 本地派生。
        // 兜底：派生过程任何异常都回落默认色板——切档位永远不可能崩（v1.1.1 教训）。
        else -> {
            val seed = remember(colorStyle, dark) { wallpaperSeed(context).toArgb() }
            remember(colorStyle, dark, seed) {
                runCatching { androidxScheme(styledScheme(seed, dark, colorStyle)) }
                    .getOrElse { if (dark) DarkScheme else LightScheme }
            }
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

package com.zhaoshanhe.xpengobserver.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.itos.coui.material3.CouiMaterial3Style
import com.itos.coui.theme.LocalCouiDarkTheme

/**
 * 主题：随壁纸取色（Material You dynamicColorScheme，API 31+）为默认；
 * 关闭后回落 COUI 凝光蓝白预设色板。深浅色支持跟随系统或强制指定。
 *
 * 取色风格档位（表现/鲜艳/保真）已在 v1.1.3 回退：算法与 md3Music 同源
 * （material-color-utilities 四变体），但 COUI 白底设计语言吃不下高饱和派生色，
 * 实测观感不佳；且原生 tonalSpot 是 ColorOS 官方调过的最稳观感。
 *
 * COUI 组件经 `CouiMaterial3Style` 适配跟随此 MaterialTheme 自动更新。
 */

private val CouiBlue = Color(0xFF0080FF)
private val CouiBlueNight = Color(0xFF1A8CFF)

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

fun dynamicScheme(context: Context, dark: Boolean, dynamic: Boolean) = when {
    dynamic -> if (dark) {
        androidx.compose.material3.dynamicDarkColorScheme(context)
    } else {
        androidx.compose.material3.dynamicLightColorScheme(context)
    }
    dark -> DarkScheme
    else -> LightScheme
}

@Composable
fun MyAppTheme(
    dark: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    MaterialTheme(colorScheme = dynamicScheme(context, dark, dynamicColor)) {
        CompositionLocalProvider(LocalCouiDarkTheme provides dark) {
            content()
        }
    }
}

object ThemeDefaults {
    val couiStyle = CouiMaterial3Style()
}

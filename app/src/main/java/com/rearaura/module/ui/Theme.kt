package com.rearaura.module.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.rearaura.module.core.AppSettings
import com.rearaura.module.core.ThemeMode
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

private val LightPrimary = Color(0xFF3482FF)
private val DarkPrimary = Color(0xFF63CDFF)

/**
 * 全局主题：系统 / 浅色 / 深色，可叠加 Monet 动态取色与强调色。
 * 非 Monet 时沿用灵光青蓝；Monet 时交给 Miuix ThemeController。
 */
@Composable
fun RearAuraTheme(content: @Composable () -> Unit) {
    val mode = AppSettings.themeMode
    val monet = AppSettings.monetEnabled
    val key = AppSettings.keyColor.takeIf { it != 0 }?.let(::Color)
    val controller = remember(mode, monet, key) {
        val colorMode = when (mode) {
            ThemeMode.SYSTEM -> if (monet) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
            ThemeMode.LIGHT -> if (monet) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
            ThemeMode.DARK -> if (monet) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
        }
        ThemeController(
            colorSchemeMode = colorMode,
            keyColor = key,
            lightColors = lightColorScheme(
                primary = LightPrimary,
                primaryVariant = LightPrimary,
                background = Color(0xFFF7F7F7),
                onBackground = Color(0xFF16181D),
                surface = Color(0xFFFFFFFF),
                surfaceVariant = Color(0xFFF2F2F7),
            ),
            darkColors = darkColorScheme(
                primary = DarkPrimary,
                onPrimary = Color(0xFF00131D),
                primaryVariant = DarkPrimary,
                onPrimaryVariant = Color(0xFFBDEBFF),
                background = Color(0xFF000000),
                onBackground = Color(0xFFF2F5FA),
                surface = Color(0xFF1C1C1E),
                surfaceVariant = Color(0xFF2C2C2E),
            ),
        )
    }
    MiuixTheme(controller = controller, content = content)
}

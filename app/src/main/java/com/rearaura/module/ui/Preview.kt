package com.rearaura.module.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.rearaura.module.core.AppSettings
import com.rearaura.module.core.BackscreenGeometry

/**
 * Android Studio Compose 预览入口。
 * 预览环境没有 MainActivity 的初始化，这里补上无害的两项（读取偏好、缓存背屏几何），
 * LSPosed 服务保持默认「未连接」即可。
 */
@Composable
private fun PreviewTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    runCatching { AppSettings.init(context) }
    runCatching { BackscreenGeometry.init(context) }
    RearAuraTheme(content = content)
}

@Preview(name = "首页", showBackground = true, widthDp = 400, heightDp = 866)
@Composable
fun HomePreview() {
    PreviewTheme { HomeScreen() }
}

@Preview(name = "灯效", showBackground = true, widthDp = 400, heightDp = 866)
@Composable
fun EffectPreview() {
    PreviewTheme { EffectScreen() }
}

@Preview(name = "设置", showBackground = true, widthDp = 400, heightDp = 866)
@Composable
fun SettingsPreview() {
    PreviewTheme { SettingsScreen() }
}

@Preview(name = "整页（含底栏）", showBackground = true, widthDp = 400, heightDp = 866)
@Composable
fun MainShellPreview() {
    PreviewTheme { MainShell() }
}

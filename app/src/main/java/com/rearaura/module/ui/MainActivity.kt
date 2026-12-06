package com.rearaura.module.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.rearaura.module.XposedState
import com.rearaura.module.core.AppSettings
import com.rearaura.module.core.BackscreenGeometry
import com.rearaura.module.core.BottomBarStyle
import com.rearaura.module.core.ThemeMode
import com.rearaura.module.core.TriggerProtocol
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

class MainActivity : ComponentActivity() {

    override fun onResume() {
        super.onResume()
        // 每次回到前台同步一次配置，覆盖背屏进程重启/开机时广播先于接收器注册的竞态。
        TriggerProtocol.syncConfig(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppSettings.init(this)
        XposedState.init()
        BackscreenGeometry.init(this)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false

        setContent {
            RearAuraTheme {
                val systemDark = isSystemInDarkTheme()
                val dark = when (AppSettings.themeMode) {
                    ThemeMode.SYSTEM -> systemDark
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                }
                val view = LocalView.current
                SideEffect {
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                MainShell()
            }
        }
    }
}

private data class NavTab(val label: String, val icon: ImageVector)

private val NavTabs = listOf(
    NavTab("首页", Icons.Filled.Home),
    NavTab("灯效", Icons.Filled.Star),
    NavTab("设置", Icons.Filled.Settings),
)

@Composable
internal fun MainShell() {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val style = AppSettings.bottomBarStyle

    LaunchedEffect(Unit) { XposedState.refreshScope() }

    // 液态玻璃采样层：录制页面内容，供底栏做背景模糊 / 折射。
    val backdrop = rememberLayerBackdrop()

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            Scaffold(
                containerColor = MiuixTheme.colorScheme.background,
                bottomBar = {
                    if (style == BottomBarStyle.NORMAL) {
                        NavigationBar(
                            color = MiuixTheme.colorScheme.surface,
                            showDivider = true,
                        ) {
                            AuraNavItems(page) { page = it }
                        }
                    }
                },
            ) { innerPadding ->
                Crossfade(targetState = page, label = "page") { current ->
                    val bottomInset = if (style != BottomBarStyle.NORMAL) 84.dp else 0.dp
                    when (current) {
                        0 -> HomeScreen(Modifier.padding(innerPadding), bottomInset = bottomInset)
                        1 -> EffectScreen(Modifier.padding(innerPadding), bottomInset = bottomInset)
                        else -> SettingsScreen(Modifier.padding(innerPadding), bottomInset = bottomInset)
                    }
                }
            }
        }

        when (style) {
            BottomBarStyle.FLOATING -> {
                val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                Box(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(bottom = navInset + 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LiquidGlassBottomBar(
                        selectedIndex = page,
                        onSelected = { page = it },
                        backdrop = backdrop,
                        tabsCount = NavTabs.size,
                    ) { activateTab ->
                        NavTabs.forEachIndexed { index, tab ->
                            FloatingBottomBarItem(
                                selected = page == index,
                                onClick = { activateTab(index) },
                                modifier = Modifier.defaultMinSize(minWidth = 104.dp),
                            ) {
                                val tint = LocalContentColor.current
                                Image(
                                    painter = rememberVectorPainter(tab.icon),
                                    contentDescription = tab.label,
                                    modifier = Modifier.size(22.dp),
                                    colorFilter = ColorFilter.tint(tint),
                                )
                                Text(tab.label, fontSize = 10.sp, color = tint, maxLines = 1)
                            }
                        }
                    }
                }
            }

            BottomBarStyle.MIUIX -> {
                // MiBackscreen 同款：图标 + 文字的实色悬浮胶囊，浮在手势条上方 4dp。
                val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(bottom = navInset + 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        MiuixFloatingBar(page) { page = it }
                    }
            }

            else -> {}
        }
    }
}

@Composable
private fun RowScope.AuraNavItems(page: Int, onSelect: (Int) -> Unit) {
    val colors = NavigationBarDefaults.navigationBarItemColors(
        unselectedContentColor = MiuixTheme.colorScheme.onSurface,
        selectedContentColor = MiuixTheme.colorScheme.primary,
    )
    NavTabs.forEachIndexed { index, tab ->
        NavigationBarItem(
            selected = page == index,
            onClick = { onSelect(index) },
            icon = tab.icon,
            label = tab.label,
            colors = colors,
        )
    }
}

/** MiBackscreen 同款 Miuix 底栏：图标 + 文字的实色胶囊，高 72dp、圆角 32dp。 */
@Composable
private fun MiuixFloatingBar(page: Int, onSelect: (Int) -> Unit) {
    val scheme = MiuixTheme.colorScheme
    val pillWidth = (104 * NavTabs.size + 8).dp
    Row(
        Modifier
            .width(pillWidth)
            .height(72.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(scheme.surfaceContainer.copy(alpha = 0.8f))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavTabs.forEachIndexed { index, tab ->
            val selected = page == index
            val color = if (selected) scheme.primary else scheme.onSurface.copy(alpha = 0.4f)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Image(
                    painter = rememberVectorPainter(tab.icon),
                    contentDescription = null,
                    modifier = Modifier.size(30.dp),
                    colorFilter = ColorFilter.tint(color),
                )
                Spacer(Modifier.height(3.dp))
                Text(tab.label, fontSize = 13.sp, color = color, maxLines = 1)
            }
        }
    }
}

package com.rearaura.module.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

enum class BottomBarStyle(val label: String) {
    NORMAL("普通底栏"),
    FLOATING("液态玻璃底栏"),
    MIUIX("Miuix 底栏"),
}

/** 全局设置（主题、底栏、调试、最近触发的展示数据）。 */
object AppSettings {

    private var prefs: android.content.SharedPreferences? = null

    var themeMode by mutableStateOf(ThemeMode.SYSTEM)
        private set

    var monetEnabled by mutableStateOf(false)
        private set

    /** 0 = 跟随壁纸/系统动态色。 */
    var keyColor by mutableIntStateOf(0)
        private set

    var bottomBarStyle by mutableStateOf(BottomBarStyle.NORMAL)
        private set

    var debugLog by mutableStateOf(false)
        private set

    var lastTriggerAt by mutableLongStateOf(0L)
        private set

    var lastTriggerPkg by mutableStateOf("")
        private set

    val keyColorOptions: List<Int> = listOf(
        0,
        0xFF3482FF.toInt(),
        0xFF22D3EE.toInt(),
        0xFF9B7BFF.toInt(),
        0xFF3CE07A.toInt(),
        0xFFFFA43D.toInt(),
        0xFFFF6BD6.toInt(),
    )

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = Prefs.open(ctx)
        prefs = p
        themeMode = runCatching {
            ThemeMode.valueOf(p.getString(Prefs.K_THEME, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
        monetEnabled = p.getBoolean(Prefs.K_MONET, false)
        keyColor = p.getInt(Prefs.K_KEY_COLOR, 0)
        bottomBarStyle = runCatching {
            BottomBarStyle.valueOf(
                p.getString(Prefs.K_BOTTOM_BAR, BottomBarStyle.NORMAL.name) ?: BottomBarStyle.NORMAL.name,
            )
        }.getOrDefault(BottomBarStyle.NORMAL)
        debugLog = p.getBoolean(Prefs.K_DEBUG_LOG, false)
        Logx.setDebug(debugLog)
        lastTriggerAt = p.getLong(Prefs.K_LAST_TRIGGER, 0L)
        lastTriggerPkg = p.getString(Prefs.K_LAST_PKG, "") ?: ""
    }

    fun updateThemeMode(mode: ThemeMode) {
        themeMode = mode
        prefs?.edit()?.putString(Prefs.K_THEME, mode.name)?.apply()
    }

    fun updateMonet(enabled: Boolean) {
        monetEnabled = enabled
        prefs?.edit()?.putBoolean(Prefs.K_MONET, enabled)?.apply()
    }

    fun updateKeyColor(color: Int) {
        keyColor = color
        prefs?.edit()?.putInt(Prefs.K_KEY_COLOR, color)?.apply()
    }

    fun updateBottomBarStyle(style: BottomBarStyle) {
        bottomBarStyle = style
        prefs?.edit()?.putString(Prefs.K_BOTTOM_BAR, style.name)?.apply()
    }

    fun updateDebugLog(enabled: Boolean) {
        debugLog = enabled
        Logx.setDebug(enabled)
        prefs?.edit()?.putBoolean(Prefs.K_DEBUG_LOG, enabled)?.apply()
    }

    fun noteTrigger(pkg: String, ts: Long = System.currentTimeMillis()) {
        lastTriggerAt = ts
        lastTriggerPkg = pkg
        prefs?.edit()?.putLong(Prefs.K_LAST_TRIGGER, ts)?.putString(Prefs.K_LAST_PKG, pkg)?.apply()
    }
}

package com.rearaura.module.core

import android.content.Context
import com.rearaura.module.BuildConfig
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 数据备份：把灯效配置、白名单和界面偏好打包成一个 JSON 文件。
 * 恢复时整体覆盖当前设置，并同步给背屏进程（[TriggerProtocol.syncConfig]）。
 *
 * 格式带 [SCHEMA]，以后字段变化时可以拒绝更新版本写出的文件，而不是静默丢字段。
 * 同时兼容「裸配置」（[ConfigCodec.encode] 的输出），方便手动粘贴。
 */
object Backup {

    const val SCHEMA = 1
    private const val KIND = "rearaura-backup"

    data class Payload(
        val remote: RemoteConfig,
        val appearance: JSONObject?,
    )

    /** 建议文件名：RearAura-backup-20261206-153000.json。 */
    fun fileName(now: Long = System.currentTimeMillis()): String =
        "RearAura-backup-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))}.json"

    fun encode(ctx: Context): String {
        val prefs = Prefs.open(ctx)
        return JSONObject()
            .put("kind", KIND)
            .put("schema", SCHEMA)
            .put("version", BuildConfig.VERSION_NAME)
            .put("exportedAt", System.currentTimeMillis())
            .put("config", ConfigCodec.encode(Prefs.readConfig(ctx)))
            .put("appearance", JSONObject()
                .put("themeMode", prefs.getString(Prefs.K_THEME, ThemeMode.SYSTEM.name))
                .put("monet", prefs.getBoolean(Prefs.K_MONET, false))
                .put("keyColor", prefs.getInt(Prefs.K_KEY_COLOR, 0))
                .put("bottomBar", prefs.getString(Prefs.K_BOTTOM_BAR, BottomBarStyle.NORMAL.name))
                .put("debugLog", prefs.getBoolean(Prefs.K_DEBUG_LOG, false)),
            )
            .toString(2)
    }

    fun decode(text: String): Payload {
        val root = runCatching { JSONObject(text) }
            .getOrElse { throw IllegalArgumentException("不是有效的备份文件") }
        val schema = root.optInt("schema", SCHEMA)
        require(schema <= SCHEMA) { "备份来自更新的应用版本（schema $schema）" }
        // 兼容直接粘贴的裸配置：顶层就带 params。
        val configObj = root.optJSONObject("config")
            ?: root.takeIf { it.has("params") }
            ?: throw IllegalArgumentException("文件里没有配置数据")
        val remote = ConfigCodec.decode(configObj.toString())
            ?: throw IllegalArgumentException("配置内容无法解析")
        return Payload(remote, root.optJSONObject("appearance"))
    }

    /** 应用备份，返回给用户看的一行摘要。 */
    fun restore(ctx: Context, payload: Payload): String {
        LightConfig.get(ctx).restore(payload.remote)
        payload.appearance?.let(::applyAppearance)
        TriggerProtocol.syncConfig(ctx)
        val shape = payload.remote.params.shape.label
        val apps = if (payload.remote.whitelist.isEmpty()) {
            "全部应用"
        } else {
            "${payload.remote.whitelist.size} 个应用"
        }
        return "已恢复：$shape · $apps"
    }

    fun describe(payload: Payload): String {
        val apps = if (payload.remote.whitelist.isEmpty()) {
            "全部应用"
        } else {
            "白名单 ${payload.remote.whitelist.size} 个应用"
        }
        return "灯形 ${payload.remote.params.shape.label} · $apps"
    }

    private fun applyAppearance(o: JSONObject) {
        runCatching { ThemeMode.valueOf(o.optString("themeMode")) }
            .getOrNull()?.let(AppSettings::updateThemeMode)
        if (o.has("monet")) AppSettings.updateMonet(o.optBoolean("monet"))
        if (o.has("keyColor")) {
            val color = o.optInt("keyColor", 0)
            // 强调色下拉只认预设值；外来文件里的未知颜色回落到「跟随壁纸」。
            AppSettings.updateKeyColor(if (color in AppSettings.keyColorOptions) color else 0)
        }
        runCatching { BottomBarStyle.valueOf(o.optString("bottomBar")) }
            .getOrNull()?.let(AppSettings::updateBottomBarStyle)
        if (o.has("debugLog")) AppSettings.updateDebugLog(o.optBoolean("debugLog"))
    }
}

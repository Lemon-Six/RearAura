package com.rearaura.module.core

import android.content.Context
import android.content.Intent

/**
 * App → Hook 的触发协议。
 *
 * App 侧 NotificationListenerService 收到消息后发一条**显式广播**给背屏中心进程；
 * Hook 侧在 subscreencenter 内注册接收器，收到后按需读取 [ConfigProvider] 的配置并点亮。
 * 不轮询、不依赖 LSPosed 远程偏好。
 */
object TriggerProtocol {

    const val TARGET_PACKAGE = "com.xiaomi.subscreencenter"

    const val ACTION_TRIGGER = "com.rearaura.module.action.TRIGGER"
    const val ACTION_STOP = "com.rearaura.module.action.STOP"

    /** App 启动时把当前配置同步给背屏进程，供系统侧兜底使用。 */
    const val ACTION_SYNC = "com.rearaura.module.action.SYNC"

    /** systemui 侧兜底：直接转发通知事件（不依赖 MIUI 的背屏投递）。 */
    const val ACTION_FEED = "com.rearaura.module.action.FEED"

    /** 从 systemui 进程发往背屏进程：某条通知到了。 */
    fun sendFeed(ctx: Context, pkg: String, id: Int) {
        val intent = Intent(ACTION_FEED)
            .setPackage(TARGET_PACKAGE)
            .putExtra(EXTRA_PKG, pkg)
            .putExtra(EXTRA_ID, id)
        runCatching { ctx.sendBroadcast(intent) }
    }

    const val EXTRA_PKG = "pkg"
    const val EXTRA_TS = "ts"
    const val EXTRA_TEST = "test"
    const val EXTRA_CONFIG = "config"
    const val EXTRA_ID = "id"

    /** 约定包名：停止信号。 */
    const val STOP_PKG = "__stop__"

    fun sendTrigger(ctx: Context, pkg: String, test: Boolean = false) {
        // 配置随广播一起下发：Hook 不需要再启动模块 App 进程查 Provider。
        val configJson = runCatching {
            ConfigCodec.encode(Prefs.readConfig(ctx)).toString()
        }.getOrNull()
        val intent = Intent(ACTION_TRIGGER)
            .setPackage(TARGET_PACKAGE)
            .putExtra(EXTRA_PKG, pkg)
            .putExtra(EXTRA_TS, System.currentTimeMillis())
            .putExtra(EXTRA_TEST, test)
        if (configJson != null) intent.putExtra(EXTRA_CONFIG, configJson)
        Logx.i("send trigger: $pkg (test=$test)")
        runCatching { ctx.sendBroadcast(intent) }
    }

    fun sendStop(ctx: Context) {
        val intent = Intent(ACTION_STOP).setPackage(TARGET_PACKAGE)
        runCatching { ctx.sendBroadcast(intent) }
    }

    /** App 启动/改配置后同步一次，冻结后系统侧兜底也能用最新配置。 */
    fun syncConfig(ctx: Context) {
        val configJson = runCatching {
            ConfigCodec.encode(Prefs.readConfig(ctx)).toString()
        }.getOrNull() ?: return
        val intent = Intent(ACTION_SYNC)
            .setPackage(TARGET_PACKAGE)
            .putExtra(EXTRA_CONFIG, configJson)
        runCatching { ctx.sendBroadcast(intent) }
    }

    /** 测试入口：绕过白名单直接点亮一次。 */
    fun test(ctx: Context) = sendTrigger(ctx, "rearaura.test", test = true)

    /** Hook 侧读取配置；失败返回 null。 */
    fun queryConfig(ctx: Context): RemoteConfig? = runCatching {
        ctx.contentResolver.query(ConfigProvider.URI, null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val index = c.getColumnIndex(ConfigProvider.COLUMN)
            if (index < 0) return@use null
            ConfigCodec.decode(c.getString(index))
        }
    }.getOrNull()
}

package com.rearaura.module.service

import android.app.Notification
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.rearaura.module.core.AppSettings
import com.rearaura.module.core.CallGate
import com.rearaura.module.core.Logx
import com.rearaura.module.core.Prefs
import com.rearaura.module.core.TriggerProtocol

/**
 * 来消息监听：任意应用发出普通通知时，通知背屏中心进程点亮呼吸灯。
 *
 * 过滤规则：跳过常驻通知、分组摘要；同一条通知 3 秒去抖；应用白名单为空表示全部应用。
 */
class NotificationTrigger : NotificationListenerService() {

    private var lastKey: String? = null
    private var lastAt = 0L
    private val launchableCache = HashMap<String, Boolean>()

    /** 没有启动入口的包通常是后台服务 / 系统服务，不作为“来消息”触发。 */
    private fun isLaunchable(pkg: String): Boolean = synchronized(launchableCache) {
        launchableCache.getOrPut(pkg) {
            runCatching { packageManager.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        }
    }

    override fun onListenerConnected() {
        Logx.i("notification listener connected")
    }

    override fun onListenerDisconnected() {
        Logx.w("notification listener disconnected")
        runCatching { requestRebind(android.content.ComponentName(this, NotificationTrigger::class.java)) }
    }

    /** 诊断日志只在设置页打开「调试日志」时输出，避免刷屏。 */
    private fun debugEnabled(): Boolean =
        runCatching { Prefs.open(this).getBoolean(Prefs.K_DEBUG_LOG, false) }.getOrDefault(false)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn?.notification ?: return
        if (debugEnabled()) {
            Logx.i(
                "notif seen: ${sbn.packageName} ongoing=${sbn.isOngoing} " +
                    "grp=${n.flags and Notification.FLAG_GROUP_SUMMARY != 0}",
            )
        }
        if (sbn.isOngoing) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // 通话相关通知（来电 / 通话中状态更新）不亮背屏：通话本身有系统 UI，
        // 且亮背屏会连带唤醒正面屏。
        if (n.category == Notification.CATEGORY_CALL || n.fullScreenIntent != null) {
            if (debugEnabled()) Logx.i("skip (call notification): ${sbn.packageName}")
            return
        }
        if (CallGate.isInCall(this)) {
            if (debugEnabled()) Logx.i("skip (in call): ${sbn.packageName}")
            return
        }

        val config = Prefs.readConfig(this)
        if (!config.enabled) return
        val pkg = sbn.packageName
        if (config.whitelist.isNotEmpty()) {
            if (pkg !in config.whitelist) return
        } else {
            if (pkg == packageName || pkg == "com.android.systemui" || pkg == "com.xiaomi.subscreencenter") return
            if (!isLaunchable(pkg)) {
                Logx.i("skip (no launcher): $pkg")
                return
            }
        }
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)
        if (title.isNullOrBlank() && text.isNullOrBlank()) return

        val now = SystemClock.elapsedRealtime()
        if (sbn.key == lastKey && now - lastAt < 3_000L) return
        lastKey = sbn.key
        lastAt = now

        Logx.i("notification from ${sbn.packageName}, trigger rear light")
        AppSettings.noteTrigger(sbn.packageName)
        TriggerProtocol.sendTrigger(this, sbn.packageName)
    }
}

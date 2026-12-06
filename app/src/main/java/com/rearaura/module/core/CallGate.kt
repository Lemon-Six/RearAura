package com.rearaura.module.core

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock

/**
 * 通话门控：通话 / 录音通讯 / 响铃期间不点亮背屏。
 *
 * 微信语音、运营商通话期间会持续刷新通话通知，每次都会命中白名单触发呼吸灯；
 * 而点亮背屏需要唤醒设备（PowerManager.wakeUp 会唤醒所有显示组），
 * 结果是通话中正面屏被反复点亮（用户反馈）。
 */
object CallGate {

    /**
     * 音频模式可能被异常退出的通话应用残留（进程死亡后 AudioManager.mode 仍为
     * MODE_IN_COMMUNICATION），若一直采信会永久拦截所有提醒。这里给持续时长兜底：
     * 连续通话超过 6 小时按残留处理，直到模式恢复正常后重新计时。
     */
    private const val MAX_CALL_MS = 6 * 60 * 60 * 1000L

    @Volatile
    private var callSince = 0L

    @Volatile
    private var staleLogged = false

    fun isInCall(ctx: Context?): Boolean {
        val am = ctx?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val inCall = when (am.mode) {
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_IN_COMMUNICATION,
            AudioManager.MODE_RINGTONE,
            -> true

            else -> false
        }
        if (!inCall) {
            callSince = 0L
            staleLogged = false
            return false
        }
        val now = SystemClock.elapsedRealtime()
        if (callSince == 0L) {
            callSince = now
            return true
        }
        if (now - callSince > MAX_CALL_MS) {
            if (!staleLogged) {
                staleLogged = true
                Logx.w("call mode > 6h, treat as stale audio state")
            }
            return false
        }
        return true
    }
}

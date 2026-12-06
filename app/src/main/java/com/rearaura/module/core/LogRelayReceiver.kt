package com.rearaura.module.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * 接收 Hook 进程转发的日志，写入模块 App 自己的 [Logx] 缓冲。
 *
 * 只接受显式组件广播；日志只进内存环形缓冲，不再二次转发。
 */
class LogRelayReceiver : BroadcastReceiver() {

    private val seen = java.util.concurrent.atomic.AtomicInteger()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Logx.ACTION_DUMP) {
            Logx.dump().lineSequence().forEach { Log.d(Logx.TAG, "dump| $it") }
            return
        }
        if (intent.action != Logx.ACTION_RELAY) return
        val source = intent.getStringExtra(Logx.EXTRA_SOURCE) ?: "hook"
        val text = intent.getStringExtra(Logx.EXTRA_TEXT) ?: return
        Logx.relayIn(source, text)
        // 前几条在 logcat 留面包屑，方便 adb 侧确认转发链路，不刷屏。
        if (seen.incrementAndGet() <= 5) Log.d(Logx.TAG, "relay <- $source")
    }
}

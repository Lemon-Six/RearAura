package com.rearaura.module.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Hook 进程 → 模块 App 的日志转发。
 *
 * 只做单向显式广播：主机进程把 [Logx] 每一行发到 App 的 [LogRelayReceiver]，
 * App 汇总进同一份缓冲，设置页「复制诊断信息」即可看到 Hook 侧的安装与触发过程。
 */
object LogRelay {

    /** 模块 App 包名，与 applicationId 保持一致。 */
    const val APP_PACKAGE = "com.rearaura.module"

    /** 由 Hook 侧在拿到宿主 Context 后调用。 */
    fun install(ctx: Context, source: String) {
        Logx.setRelay { text -> send(ctx, source, text) }
    }

    private fun send(ctx: Context, source: String, text: String) {
        val intent = Intent(Logx.ACTION_RELAY)
            .setComponent(ComponentName(APP_PACKAGE, Logx.RELAY_RECEIVER))
            .putExtra(Logx.EXTRA_SOURCE, source)
            .putExtra(Logx.EXTRA_TEXT, text)
        runCatching { ctx.sendBroadcast(intent) }
    }
}

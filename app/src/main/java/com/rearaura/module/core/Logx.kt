package com.rearaura.module.core

import android.util.Log

/** 统一日志：logcat + 内存环形缓冲，供设置页导出。 */
object Logx {

    const val TAG = "RearAura"
    private const val LIMIT = 300

    private val lines = ArrayDeque<String>()

    fun i(msg: String) = write(Log.INFO, msg, null)
    fun w(msg: String, t: Throwable? = null) = write(Log.WARN, msg, t)
    fun e(msg: String, t: Throwable? = null) = write(Log.ERROR, msg, t)

    private fun write(priority: Int, msg: String, t: Throwable?) {
        Log.println(priority, TAG, msg)
        t?.let { Log.println(priority, TAG, Log.getStackTraceString(it)) }
        synchronized(lines) {
            lines.addLast("${System.currentTimeMillis()} $msg")
            while (lines.size > LIMIT) lines.removeFirst()
        }
    }

    fun dump(): String = synchronized(lines) { lines.joinToString("\n") }

    fun clear() = synchronized(lines) { lines.clear() }
}

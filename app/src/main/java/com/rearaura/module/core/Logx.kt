package com.rearaura.module.core

import android.util.Log

/**
 * 统一日志：logcat + 内存环形缓冲，供设置页导出。
 *
 * Hook 进程还会通过 [relay] 把每一行转发给模块 App，汇总后一起导出；
 * 错误堆栈只保留前 12 行，避免一条异常把缓冲区刷掉。
 */
object Logx {

    const val TAG = "RearAura"

    /** Hook 进程 → App 的日志转发广播。 */
    const val ACTION_RELAY = "com.rearaura.module.action.LOG"

    /** adb 诊断：把当前缓冲整份打到 logcat。 */
    const val ACTION_DUMP = "com.rearaura.module.action.DUMP"
    const val RELAY_RECEIVER = "com.rearaura.module.core.LogRelayReceiver"
    const val EXTRA_SOURCE = "source"
    const val EXTRA_TEXT = "text"

    private const val LIMIT = 500
    private const val MAX_STACK = 12
    private const val MAX_REMOTE_LINE = 400

    private const val MAX_PENDING = 60

    private val lines = ArrayDeque<String>()

    /** 转发通道建立前的日志，建好后补发，避免漏掉 Hook 安装阶段。 */
    private val pending = ArrayDeque<String>()

    /** 「调试日志」开关：只控制 [d] 明细，跨进程汇总与错误始终记录。 */
    @Volatile
    var debug: Boolean = false
        private set

    /** 仅 Hook 进程使用：把本进程日志转发给模块 App。 */
    @Volatile
    private var relay: ((String) -> Unit)? = null

    fun i(msg: String) = write(Log.INFO, 'I', msg, null)
    fun w(msg: String, t: Throwable? = null) = write(Log.WARN, 'W', msg, t)
    fun e(msg: String, t: Throwable? = null) = write(Log.ERROR, 'E', msg, t)

    /** 逐条通知等调试明细：只在「调试日志」打开时记录。 */
    fun d(msg: String) {
        if (debug) i(msg)
    }

    fun setDebug(on: Boolean) {
        debug = on
    }

    fun setRelay(sink: ((String) -> Unit)?) {
        val backlog = synchronized(pending) {
            val copy = pending.toList()
            pending.clear()
            copy
        }
        relay = sink
        if (sink != null) backlog.forEach { line -> runCatching { sink(line) } }
    }

    /** App 侧接收 Hook 进程转发的日志，带来源前缀写入同一份缓冲区。 */
    fun relayIn(source: String, text: String) {
        val stamp = System.currentTimeMillis()
        synchronized(lines) {
            for (line in text.lineSequence()) {
                add("$stamp [$source] ${line.take(MAX_REMOTE_LINE)}")
            }
        }
    }

    private fun write(priority: Int, level: Char, msg: String, t: Throwable?) {
        Log.println(priority, TAG, msg)
        val stack = t?.let {
            val full = Log.getStackTraceString(it)
            Log.println(priority, TAG, full)
            full.lineSequence().take(MAX_STACK).joinToString("\n")
        }
        val stamp = System.currentTimeMillis()
        synchronized(lines) {
            add("$stamp $level $msg")
            stack?.lineSequence()?.forEach { add("$stamp $level   $it") }
        }
        val text = if (stack.isNullOrBlank()) "$level $msg" else "$level $msg\n$stack"
        val sink = relay
        if (sink != null) {
            sink(text)
        } else {
            synchronized(pending) {
                pending.addLast(text)
                while (pending.size > MAX_PENDING) pending.removeFirst()
            }
        }
    }

    /** 调用方已持有 [lines] 锁。 */
    private fun add(line: String) {
        lines.addLast(line)
        while (lines.size > LIMIT) lines.removeFirst()
    }

    fun dump(): String = synchronized(lines) { lines.joinToString("\n") }

    fun clear() = synchronized(lines) { lines.clear() }
}

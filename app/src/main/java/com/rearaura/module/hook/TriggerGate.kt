package com.rearaura.module.hook

/**
 * 同一包 2.5 秒内只触发一次。
 *
 * App 侧广播与系统侧 binder 两条路径会收到同一条通知，用同一把闸去重，
 * 避免重复触发、重复拿唤醒锁。
 */
object TriggerGate {

    private val lock = Any()
    private var lastPkg: String? = null
    private var lastAt = 0L

    fun accept(pkg: String, now: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        if (pkg == lastPkg && now - lastAt < 2_500L) return false
        lastPkg = pkg
        lastAt = now
        true
    }
}

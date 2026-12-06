package com.rearaura.module.hook

import android.os.Bundle
import com.rearaura.module.core.Logx
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Constructor

/**
 * Hook 目标定位。
 *
 * 宿主里只有通知转发的 Runnable 是混淆名（当前是 `k2.l`），其余类名稳定。
 * 策略：先用已知名字 + 构造签名校验，命中就零成本返回；
 * 名字或签名随系统更新漂移时，再用 DexKit 在宿主 dex 里按结构查：
 * 构造参数为 `(?, int, String, String, Bundle)`。
 */
object HookTargets {

    /** 当前 HyperOS 的通知 Runnable 类名。 */
    private const val FALLBACK_NOTIF_RUNNABLE = "k2.l"

    /** 构造参数类型：第 0 个是宿主管理器（混淆/可变），其余固定。 */
    private val NOTIF_CTOR_PARAMS = listOf<String?>(
        null,
        "int",
        "java.lang.String",
        "java.lang.String",
        "android.os.Bundle",
    )

    @Volatile
    private var dexKitState = DexKitState.NOT_LOADED

    private enum class DexKitState { NOT_LOADED, READY, UNAVAILABLE }

    /**
     * 解析通知 Runnable 类。
     *
     * @param classLoader 宿主 ClassLoader
     * @param apkPath 宿主 APK 路径；为空时只能走已知名字
     */
    fun resolveNotifRunnable(classLoader: ClassLoader, apkPath: String?): Class<*>? {
        fallbackNotifRunnable(classLoader)?.let { cls ->
            Logx.i("notif runnable target: ${cls.name} (fallback)")
            return cls
        }
        Logx.w("$FALLBACK_NOTIF_RUNNABLE 不可用，改用 DexKit 按结构定位")
        if (apkPath == null) {
            Logx.w("dexkit 定位跳过：拿不到宿主 APK 路径")
            return null
        }
        val started = System.currentTimeMillis()
        val names = runCatching { findNotifRunnableCandidates(apkPath) }
            .onFailure { Logx.w("dexkit 查询失败: ${it.javaClass.simpleName}: ${it.message}") }
            .getOrNull()
            .orEmpty()
        Logx.i("dexkit 找到 ${names.size} 个候选 ${names.take(5)}，用时 ${System.currentTimeMillis() - started}ms")
        for (name in names) {
            val cls = runCatching { Class.forName(name, false, classLoader) }.getOrNull() ?: continue
            if (cls.declaredConstructors.any(::isNotifCtor)) {
                Logx.i("dexkit 命中通知 Runnable: $name")
                return cls
            }
        }
        return null
    }

    /** 调试构建里跑一次纯 DexKit 解析，验证结构查询在当前宿主上可用。 */
    fun probeDexKit(apkPath: String?) {
        if (apkPath == null) {
            Logx.w("dexkit probe skipped: no apk path")
            return
        }
        val started = System.currentTimeMillis()
        runCatching { findNotifRunnableCandidates(apkPath) }
            .onSuccess { names ->
                Logx.i(
                    "dexkit probe: ${names.size} 个候选 ${names.take(4)}，" +
                        "fallback=${FALLBACK_NOTIF_RUNNABLE in names}，" +
                        "用时 ${System.currentTimeMillis() - started}ms",
                )
            }
            .onFailure {
                Logx.w(
                    "dexkit probe failed (${System.currentTimeMillis() - started}ms): " +
                        "${it.javaClass.simpleName}: ${it.message}",
                )
            }
    }

    /** 通知 Runnable 的构造：5 参，第 1 个 int、后两个 String、最后 Bundle。 */
    fun isNotifCtor(ctor: Constructor<*>): Boolean {
        val types = ctor.parameterTypes
        return types.size == 5 &&
            types[1] == Int::class.javaPrimitiveType &&
            types[2] == String::class.java &&
            types[3] == String::class.java &&
            types[4] == Bundle::class.java
    }

    private fun fallbackNotifRunnable(classLoader: ClassLoader): Class<*>? = runCatching {
        Class.forName(FALLBACK_NOTIF_RUNNABLE, false, classLoader)
            .takeIf { cls -> cls.declaredConstructors.any(::isNotifCtor) }
    }.getOrNull()

    /** DexKit 结构查询，返回可能的类名（按 dex 顺序）。 */
    private fun findNotifRunnableCandidates(apkPath: String): List<String> {
        ensureDexKitLoaded()
        DexKitBridge.create(apkPath).use { bridge ->
            val ctors = bridge.findMethod(
                FindMethod().apply {
                    matcher(init = {
                        name("<init>")
                        paramTypes(NOTIF_CTOR_PARAMS)
                    })
                },
            )
            return ctors.map { it.className }.distinct()
        }
    }

    /** DexKit 的 native 库必须显式加载；加载失败后不再反复尝试。 */
    private fun ensureDexKitLoaded() {
        if (dexKitState == DexKitState.READY) return
        synchronized(this) {
            when (dexKitState) {
                DexKitState.READY -> return
                DexKitState.UNAVAILABLE -> error("dexkit native library unavailable")
                DexKitState.NOT_LOADED -> {
                    dexKitState = runCatching {
                        System.loadLibrary("dexkit")
                        DexKitState.READY
                    }.getOrElse {
                        Logx.w("load dexkit native failed: ${it.javaClass.simpleName}: ${it.message}")
                        DexKitState.UNAVAILABLE
                    }
                }
            }
        }
        check(dexKitState == DexKitState.READY) { "dexkit native library unavailable" }
    }
}

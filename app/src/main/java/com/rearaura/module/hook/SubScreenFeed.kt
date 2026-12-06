package com.rearaura.module.hook

import android.app.Application
import android.content.Context
import android.os.Parcel
import com.rearaura.module.core.CallGate
import com.rearaura.module.core.ConfigCodec
import com.rearaura.module.core.Logx
import com.rearaura.module.core.RemoteConfig
import com.rearaura.module.core.TriggerProtocol

/**
 * 系统侧通知兜底（运行在 com.xiaomi.subscreencenter 进程内）。
 *
 * 系统 UI 通过 com.xiaomi.subscreencenter.service.ISubScreen 这条 binder 把背屏提醒
 * 投递给背屏进程，事务 3 = postNotification(int id, String pkg, String key, int, Bundle)。
 *
 * 为什么需要它：MIUI PowerKeeper 会在 App 切后台后冻结模块 App（冻结日志
 * `freezeUid SUCCESS ... com.rearaura.module`），App 侧的 NotificationListener 收不到回调，
 * 表现为「划掉后台后消息不亮」。这条 binder 事务由背屏进程接收，不受 App 冻结影响，
 * 在这里取到包名即可按缓存的配置直接点亮。
 *
 * 配置来源：App 每次触发/启动时把配置 JSON 随广播下发，这里缓存到背屏进程自己的
 * SharedPreferences，App 被冻结也可以继续工作。
 */
object SubScreenFeed {

    /** ISubScreen 事务码：postNotification。随 MIUI 版本变化，校验失败会记日志。 */
    const val TX_POST_NOTIFICATION = 3

    private const val PREFS = "rearaura_feed"
    private const val KEY_CONFIG = "config_json"
    private const val DESCRIPTOR = "com.xiaomi.subscreencenter.service.ISubScreen"

    private val PACKAGE_PATTERN = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")

    @Volatile
    private var app: Application? = null

    @Volatile
    private var cached: RemoteConfig? = null

    private val launchable = HashMap<String, Boolean>()

    /** Hook 侧拿到背屏进程的 Application 后调用：恢复上次缓存的配置。 */
    fun attach(app: Application) {
        this.app = app
        val json = runCatching {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CONFIG, null)
        }.getOrNull()
        if (json != null) {
            cached = ConfigCodec.decode(json)
            cached?.let { Logx.setDebug(it.debug) }
        }
        Logx.i("feed attached (cached config=${cached != null})")
    }

    /** 广播里带的配置：内存生效，并持久化到背屏进程，App 被冻结后依然可用。 */
    fun cache(json: String?) {
        if (json.isNullOrBlank()) return
        val cfg = ConfigCodec.decode(json) ?: return
        cached = cfg
        Logx.setDebug(cfg.debug)
        val ctx = app ?: return
        runCatching {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_CONFIG, json).apply()
        }
    }

    /**
     * 在 onTransact 入口解析事务数据。
     *
     * 注意数据布局：Binder 事务的 Parcel 在 Java 侧最前面有 12 字节固定头
     * （`04 00 00 c2 ff ff ff ff 54 53 59 53`），接口 token 字符串从 offset 12 开始。
     * 旧布局（无头）回退到 0。
     *
     * 直接读原始 Parcel 而不是 marshall 副本：postNotification 的 extras 常含
     * PendingIntent 等 binder 对象，marshall() 会直接抛异常。读取前后保存并恢复位置，
     * 不影响原 onTransact 的解析。
     */
    fun inspect(data: Parcel) {
        if (cached?.enabled != true) return

        val save = runCatching { data.dataPosition() }.getOrDefault(0)
        var pkg: String? = null
        var notifId = 0
        try {
            val head12 = runCatching {
                data.setDataPosition(12)
                data.readString()
            }.getOrNull()
            if (head12 == DESCRIPTOR) {
                data.setDataPosition(12)
            } else {
                Logx.i("feed header not at 12 (got=${head12?.take(40)}), try 0")
                val head0 = runCatching {
                    data.setDataPosition(0)
                    data.readString()
                }.getOrNull()
                if (head0 != DESCRIPTOR) {
                    Logx.w("feed parse: descriptor mismatch (${head0?.take(40)})")
                    return
                }
                data.setDataPosition(0)
            }
            data.readString() // 接口 token
            notifId = data.readInt()
            pkg = data.readString()
        } catch (t: Throwable) {
            Logx.w("feed parse failed: ${t.javaClass.simpleName}: ${t.message}")
            return
        } finally {
            runCatching { data.setDataPosition(save) }
        }

        val name = pkg ?: return
        if (!PACKAGE_PATTERN.matches(name)) return
        onPosted(name, notifId, "binder")
    }

    /**
     * 统一入口：来自 binder 解析或 k2.l 构造（Runnable 投递）两条路径。
     * 同一包 2.5 秒内只亮一次（TriggerGate），两条路径同时命中也不会重复。
     */
    fun onPosted(name: String, notifId: Int, source: String) {
        val cfg = cached ?: return
        Logx.setDebug(cfg.debug)
        if (!cfg.enabled) return
        if (!PACKAGE_PATTERN.matches(name)) return
        Logx.d("feed post: $name (id=$notifId, via=$source)")
        if (cfg.whitelist.isNotEmpty()) {
            if (name !in cfg.whitelist) return
        } else {
            if (name == "com.android.systemui" || name == "com.xiaomi.subscreencenter") return
            if (!isLaunchable(name)) return
        }
        // 通话 / 响铃期间不亮：通话通知会反复到达，点亮会唤醒正面屏。
        if (CallGate.isInCall(app)) {
            Logx.d("skip (in call): $name")
            return
        }
        if (!TriggerGate.accept(name)) return
        val ctx = app ?: return
        Logx.i("feed trigger: $name (id=$notifId, app listener may be frozen)")
        RearEffect.trigger(ctx, cfg, name)
    }

    /** 启动兜底：后台线程从 App 的只读 Provider 拉一次配置，失败忽略（App 冻结/未装时跳过）。 */
    fun refreshFromProvider(ctx: Context) {
        Thread {
            runCatching {
                val cfg = TriggerProtocol.queryConfig(ctx) ?: return@runCatching
                cached = cfg
                Logx.setDebug(cfg.debug)
                val json = ConfigCodec.encode(cfg).toString()
                ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_CONFIG, json).apply()
                Logx.i("feed config pulled (enabled=${cfg.enabled}, whitelist=${cfg.whitelist.size})")
            }
        }.apply { isDaemon = true }.start()
    }

    private fun isLaunchable(pkg: String): Boolean = synchronized(launchable) {
        launchable.getOrPut(pkg) {
            val ctx = app ?: return false
            runCatching { ctx.packageManager.getLaunchIntentForPackage(pkg) != null }
                .getOrDefault(false)
        }
    }
}

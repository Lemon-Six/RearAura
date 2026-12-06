package com.rearaura.module.hook

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import com.rearaura.module.BuildConfig
import com.rearaura.module.core.BackscreenGeometry
import com.rearaura.module.core.LogRelay
import com.rearaura.module.core.Logx
import com.rearaura.module.core.TriggerProtocol
import io.github.libxposed.api.XposedInterface.ExceptionMode
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 模块入口（类名与 META-INF/xposed/java_init.list 一致）。
 *
 * 作用域只有一个：com.xiaomi.subscreencenter（官方背屏桌面 / 通知渲染进程）。
 * 在这里：
 *   1. 捕获 Application / Launcher Activity；
 *   2. Hook SubScreenLauncher 生命周期，把呼吸灯 View 注入它的 decorView；
 *   3. 注册 App 发来的显式广播，收到消息通知后唤醒背屏并点亮。
 */
class RearAuraModule : XposedModule() {

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        Logx.i("module loaded in ${param.processName} (api=$apiVersion)")
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (param.packageName == SYSTEMUI_PACKAGE) {
            Logx.i("package ready: $SYSTEMUI_PACKAGE")
            installSystemUiFeed(param.classLoader)
            return
        }
        if (param.packageName != TARGET_PACKAGE) return
        val cl = param.classLoader
        Logx.i("package ready: $TARGET_PACKAGE")
        try {
            installAppHook(cl)
            installLauncherHooks(cl)
            installFeedHook(cl)
            captureApplicationDelayed(cl)
            // 通知 Runnable 的目标解析需要宿主 APK 路径，放到 attachApp 后再装（见下）。
        } catch (t: Throwable) {
            Logx.e("install hooks failed", t)
        }
    }

    /** 捕获 Application，注册触发广播；同时初始化背屏几何。 */
    private fun installAppHook(cl: ClassLoader) {
        runCatching {
            val appClass = Class.forName(APP_CLASS, false, cl)
            val onCreate = appClass.getDeclaredMethod("onCreate")
            hook(onCreate)
                .setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    val app = chain.getThisObject() as? Application
                    if (app != null) attachApp(app)
                    result
                }
            Logx.i("hooked $APP_CLASS#onCreate")
        }.onFailure {
            Logx.w("hook app onCreate failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /** 兜底：App hook 失效时，等主线程空闲再从 ActivityThread 取 Application。 */
    private fun captureApplicationDelayed(cl: ClassLoader) {
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching {
                val activityThread = Class.forName("android.app.ActivityThread")
                val app = activityThread.getMethod("currentApplication").invoke(null) as? Application
                if (app != null) attachApp(app)
            }
        }, 2_500L)
    }

    private val attached = AtomicBoolean(false)

    private fun attachApp(app: Application) {
        if (!attached.compareAndSet(false, true)) return
        // 先接上日志转发，后续安装/触发日志都会汇总到模块 App。
        LogRelay.install(app, "subscreen")
        BackscreenGeometry.init(app)
        SubScreenFeed.attach(app)
        registerTriggerReceiver(app)
        // 启动竞态兜底：主动向 App 的只读 Provider 拉一次配置（后台线程，失败忽略）。
        SubScreenFeed.refreshFromProvider(app)
        Logx.i("subscreen app context captured")

        // 目标解析可能要扫宿主 dex（几百毫秒），不能压在主线程上。
        val hostLoader = app.classLoader
        val apkPath = runCatching { app.applicationInfo.sourceDir }.getOrNull()
        Thread({
            installNotifRunnableHook(hostLoader, apkPath)
            if (BuildConfig.DEBUG) HookTargets.probeDexKit(apkPath)
        }, "rearaura-targets").start()
    }

    private fun registerTriggerReceiver(app: Application) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                try {
                    when (intent.action) {
                        TriggerProtocol.ACTION_TRIGGER -> handleTrigger(context, intent)
                        TriggerProtocol.ACTION_SYNC -> {
                            SubScreenFeed.cache(intent.getStringExtra(TriggerProtocol.EXTRA_CONFIG))
                            Logx.i("config synced to subscreen process")
                        }
                        TriggerProtocol.ACTION_STOP -> {
                            Logx.i("stop signal received")
                            RearEffect.stop()
                        }
                        TriggerProtocol.ACTION_FEED -> {
                            val pkg = intent.getStringExtra(TriggerProtocol.EXTRA_PKG) ?: return
                            val id = intent.getIntExtra(TriggerProtocol.EXTRA_ID, 0)
                            SubScreenFeed.onPosted(pkg, id, "systemui")
                        }
                    }
                } catch (t: Throwable) {
                    Logx.e("trigger receiver failed", t)
                }
            }
        }
        runCatching {
            val filter = IntentFilter().apply {
                addAction(TriggerProtocol.ACTION_TRIGGER)
                addAction(TriggerProtocol.ACTION_SYNC)
                addAction(TriggerProtocol.ACTION_STOP)
                addAction(TriggerProtocol.ACTION_FEED)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                app.registerReceiver(receiver, filter)
            }
            Logx.i("trigger receiver registered")
        }.onFailure { Logx.w("register trigger receiver failed: ${it.message}") }
    }

    private fun handleTrigger(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(TriggerProtocol.EXTRA_PKG) ?: return
        val ts = intent.getLongExtra(TriggerProtocol.EXTRA_TS, 0L)
        val test = intent.getBooleanExtra(TriggerProtocol.EXTRA_TEST, false)
        if (!pkg.matches(PACKAGE_PATTERN)) {
            Logx.w("reject trigger: bad package $pkg")
            return
        }
        if (ts > 0 && kotlin.math.abs(System.currentTimeMillis() - ts) > 60_000L) {
            Logx.w("reject trigger: stale signal from $pkg")
            return
        }

        val inline = intent.getStringExtra(TriggerProtocol.EXTRA_CONFIG)
        // 顺带把配置缓存到背屏进程：App 被 MIUI 冻结后，系统侧 binder 兜底仍能拿到配置。
        SubScreenFeed.cache(inline)
        val config = com.rearaura.module.core.ConfigCodec.decode(inline)
            ?: TriggerProtocol.queryConfig(context)
            ?: run {
                Logx.w("config unavailable, skip $pkg")
                return
            }
        Logx.setDebug(config.debug)
        if (!config.enabled) {
            Logx.i("module disabled, skip $pkg")
            return
        }
        if (!test && config.whitelist.isNotEmpty() && pkg !in config.whitelist) {
            Logx.i("skip (not in whitelist): $pkg")
            return
        }
        if (!test && com.rearaura.module.core.CallGate.isInCall(context)) {
            Logx.i("skip (in call): $pkg")
            return
        }
        // 与系统侧 binder 兜底共用去重闸：同一条通知只会亮一次。
        if (!test && !TriggerGate.accept(pkg)) return
        RearEffect.trigger(context, config, pkg)
        Logx.i("trigger accepted: $pkg (test=$test)")
    }

    /** Hook 背屏桌面生命周期：resume 挂灯，pause/destroy 移除。 */
    private fun installLauncherHooks(cl: ClassLoader) {
        runCatching {
            val launcher = Class.forName(LAUNCHER_CLASS, false, cl)

            val onResume = launcher.getDeclaredMethod("onResume")
            hook(onResume)
                .setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    (chain.getThisObject() as? android.app.Activity)?.let(RearEffect::onResume)
                    result
                }

            val onPause = launcher.getDeclaredMethod("onPause")
            hook(onPause)
                .setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    (chain.getThisObject() as? android.app.Activity)?.let(RearEffect::onPause)
                    result
                }

            val onDestroy = runCatching { launcher.getDeclaredMethod("onDestroy") }.getOrNull()
            if (onDestroy != null) {
                hook(onDestroy)
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val result = chain.proceed()
                        (chain.getThisObject() as? android.app.Activity)?.let(RearEffect::onDestroy)
                        result
                    }
            }
            Logx.i("launcher lifecycle hooked: $LAUNCHER_CLASS")
        }.onFailure {
            Logx.e("hook launcher failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /**
     * 系统侧通知兜底：hook SubScreenService.onBind 拿到 ISubScreen 的 binder，
     * 再 hook 它的 onTransact，在 postNotification 事务上取包名触发。
     * 这样 App 被 MIUI 冻结/划掉后台时，背屏灯依然能亮。
     */
    private fun installFeedHook(cl: ClassLoader) {
        runCatching {
            val svc = Class.forName(SERVICE_CLASS, false, cl)
            val onBind = svc.getDeclaredMethod("onBind", Intent::class.java)
            hook(onBind)
                .setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    (result as? IBinder)?.let(::hookFeedBinder)
                    result
                }
            Logx.i("hooked $SERVICE_CLASS#onBind (feed)")
        }.onFailure {
            Logx.w("hook feed onBind failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private val feedHooked = AtomicBoolean(false)
    private val seenCodes = java.util.Collections.synchronizedSet(HashSet<Int>())

    /** 仅用于本地诊断（临时加回探针时向它发合成事务），不对外暴露。 */
    @Volatile
    private var feedBinder: IBinder? = null

    private fun hookFeedBinder(binder: IBinder) {
        feedBinder = binder
        if (!feedHooked.compareAndSet(false, true)) return
        runCatching {
            val onTransact = binder.javaClass.getDeclaredMethod(
                "onTransact",
                Int::class.javaPrimitiveType,
                Parcel::class.java,
                Parcel::class.java,
                Int::class.javaPrimitiveType,
            )
            hook(onTransact)
                .setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    runCatching {
                        val code = chain.getArg(0) as Int
                        if (seenCodes.add(code)) Logx.i("feed tx code $code observed (onTransact)")
                        if (code == SubScreenFeed.TX_POST_NOTIFICATION) {
                            SubScreenFeed.inspect(chain.getArg(1) as Parcel)
                        }
                    }.onFailure { Logx.w("feed tx parse failed: ${it.javaClass.simpleName}: ${it.message}") }
                    chain.proceed()
                }
            // 远程 binder 调用会在 Binder.execTransact / execTransactInternal 里内联 onTransact，
            // 实测只 hook onTransact 时真实事务完全收不到（只有同进程直接 transact 能触发）。
            // 这里把 execTransact* 全部反优化，并直接在 execTransactInternal 上挂钩解析。
            runCatching {
                Class.forName("android.os.Binder").declaredMethods
                    .filter { it.name.startsWith("execTransact") }
                    .forEach { m ->
                        val ok = runCatching { deoptimize(m) }.getOrDefault(false)
                        Logx.i(
                            "deoptimize Binder#${m.name}(" +
                                m.parameterTypes.joinToString { it.simpleName } + ") -> $ok",
                        )
                    }
                val internal = Class.forName("android.os.Binder").getDeclaredMethod(
                    "execTransactInternal",
                    Int::class.javaPrimitiveType,
                    Parcel::class.java,
                    Parcel::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                )
                val feedClass = onTransact.declaringClass
                hook(internal)
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        runCatching {
                            val self = chain.getThisObject()
                            if (self != null && feedClass.isInstance(self)) {
                                val code = chain.getArg(0) as Int
                                if (seenCodes.add(2_000 + code)) {
                                    Logx.i("feed binder tx code=$code (execTransactInternal)")
                                }
                                if (code == SubScreenFeed.TX_POST_NOTIFICATION) {
                                    SubScreenFeed.inspect(chain.getArg(1) as Parcel)
                                }
                            }
                        }.onFailure { Logx.w("internal hook failed: ${it.message}") }
                        chain.proceed()
                    }
                Logx.i("hooked Binder#execTransactInternal")
            }.onFailure { Logx.w("hook execTransact failed: ${it.javaClass.simpleName}: ${it.message}") }
            Logx.i("feed binder hooked: ${onTransact.declaringClass.name}#${onTransact.name}")
        }.onFailure {
            Logx.w("hook feed binder failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    /** 通话通知（来电 / 通话中状态）不转发给背屏进程。 */
    private fun isCallNotification(sbn: android.service.notification.StatusBarNotification?): Boolean {
        val n = sbn?.notification ?: return false
        return n.category == android.app.Notification.CATEGORY_CALL || n.fullScreenIntent != null
    }

    /**
     * 与 App 侧 NotificationTrigger 的过滤保持一致：常驻通知、分组摘要不点亮。
     * 通话中的“通话状态”通知是 ONGOING 并会反复刷新，不过滤会在通话期间反复点亮
     * 背屏并连带唤醒正面屏（用户反馈的 bug）。
     */
    private fun isSilentNotification(sbn: android.service.notification.StatusBarNotification?): Boolean {
        val n = sbn?.notification ?: return true
        return sbn.isOngoing || n.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0
    }

    @Volatile
    private var systemUiApp: Application? = null

    private val systemUiRelay = AtomicBoolean(false)

    private fun noteSystemUiApp(app: Application) {
        systemUiApp = app
        if (systemUiRelay.compareAndSet(false, true)) LogRelay.install(app, "systemui")
    }

    private val systemuiHits = java.util.concurrent.atomic.AtomicInteger()

    /**
     * systemui 侧兜底：MIUI 在熄屏时不会把通知投给背屏进程，但 systemui 的通知监听
     * 无论亮屏/熄屏都会收到所有通知。这里拿到 systemui 的 Application 上下文，
     * hook NotificationListenerService 的内部回调，把事件转发给背屏进程去点亮。
     */
    private fun installSystemUiFeed(cl: ClassLoader) {
        // 监听回调同样会被内联：反优化 binder 分发和 AIDL stub，保证 wrapper/service 的 hook 能进。
        runCatching {
            Class.forName("android.os.Binder").declaredMethods
                .filter { it.name.startsWith("execTransact") }
                .forEach { m ->
                    Logx.i("deoptimize systemui Binder#${m.name} -> ${runCatching { deoptimize(m) }.getOrDefault(false)}")
                }
            listOf(
                "android.service.notification.INotificationListener\$Stub",
                "android.service.notification.INotificationListener\$Stub\$Proxy",
            ).forEach { cn ->
                runCatching {
                    val c = Class.forName(cn, false, cl)
                    c.declaredMethods.filter { it.name == "onTransact" }.forEach { m ->
                        Logx.i("deoptimize $cn#onTransact -> ${runCatching { deoptimize(m) }.getOrDefault(false)}")
                    }
                }
            }
        }.onFailure { Logx.w("systemui deopt failed: ${it.message}") }

        runCatching {
            val appClass = Class.forName("android.app.Application", false, cl)
            hook(appClass.getDeclaredMethod("onCreate"))
                .setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    (chain.getThisObject() as? Application)?.let { noteSystemUiApp(it) }
                    result
                }
            Handler(Looper.getMainLooper()).postDelayed({
                if (systemUiApp == null) {
                    runCatching {
                        val at = Class.forName("android.app.ActivityThread")
                        (at.getMethod("currentApplication").invoke(null) as? Application)
                            ?.let { noteSystemUiApp(it) }
                    }
                }
            }, 1_500L)
            Logx.i("hooked Application#onCreate (systemui context)")
        }.onFailure { Logx.w("systemui app hook failed: ${it.message}") }

        // 框架 wrapper 负责把 NMS 的通知转给监听服务；它会内联 onNotificationPosted，
        // 只挂服务方法收不到。两个类加载器都试一遍（模块 loader / 目标 app loader）。
        runCatching {
            val wrapper = runCatching {
                Class.forName("android.service.notification.NotificationListenerService\$NotificationListenerWrapper")
            }.recoverCatching {
                Class.forName(
                    "android.service.notification.NotificationListenerService\$NotificationListenerWrapper",
                    false,
                    cl,
                )
            }.getOrNull()
            if (wrapper == null) {
                Logx.w("NLS wrapper class not found")
            } else {
                val ms = wrapper.declaredMethods.filter {
                    it.name == "onNotificationPosted" && it.parameterTypes.size >= 2
                }
                Logx.i("NLS wrapper ${wrapper.name} methods=${ms.size}")
                ms.forEach { m ->
                    Logx.i("deoptimize wrapper#onNotificationPosted -> ${deoptimize(m)}")
                    hook(m)
                        .setExceptionMode(ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            runCatching {
                                val sbn = chain.getArg(0) as? android.service.notification.StatusBarNotification
                                val ctx = systemUiApp
                                    ?: (chain.getThisObject() as? Context)?.applicationContext
                                        ?.also { noteSystemUiApp(it as Application) }
                                val p = sbn?.packageName
                                val n = systemuiHits.incrementAndGet()
                                if (n <= 10) Logx.d("wrapper notif #$n: pkg=$p ctx=${ctx != null}")
                                if (p != null && ctx != null && p != ctx.packageName &&
                                    !isSilentNotification(sbn) &&
                                    !isCallNotification(sbn) &&
                                    !com.rearaura.module.core.CallGate.isInCall(ctx)
                                ) {
                                    TriggerProtocol.sendFeed(ctx, p, sbn.id)
                                    if (n <= 10) Logx.d("wrapper feed sent: $p id=${sbn.id}")
                                }
                            }.onFailure { Logx.w("wrapper feed failed: ${it.message}") }
                            chain.proceed()
                        }
                }
            }
        }.onFailure { Logx.w("wrapper hook failed: ${it.javaClass.simpleName}: ${it.message}") }

        // 直接挂 systemui 自己的监听实现（兜底，wrapper 不可用时仍有机会）。
        var hooked = 0
        SYSTEMUI_LISTENERS.forEach { clsName ->
            runCatching {
                val cls = Class.forName(clsName, false, cl)
                val methods = cls.declaredMethods.filter {
                    it.name == "onNotificationPosted" && it.parameterTypes.size >= 2
                }
                if (methods.isEmpty()) return@runCatching
                methods.forEach { m ->
                    Logx.i(
                        "deoptimize $clsName#onNotificationPosted(" +
                            m.parameterTypes.joinToString { it.simpleName } + ") -> " + deoptimize(m),
                    )
                    hook(m)
                        .setExceptionMode(ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            runCatching {
                                val sbn = chain.getArg(0) as? android.service.notification.StatusBarNotification
                                // 监听器本身是 Service（Context），拿不到 Application 时直接用它。
                                val ctx = systemUiApp
                                    ?: (chain.getThisObject() as? Context)?.applicationContext
                                        ?.also { noteSystemUiApp(it as Application) }
                                val p = sbn?.packageName
                                val n = systemuiHits.incrementAndGet()
                                if (n <= 10) Logx.d("systemui notif #$n: pkg=$p ctx=${ctx != null}")
                                if (p != null && ctx != null && p != ctx.packageName &&
                                    !isSilentNotification(sbn) &&
                                    !isCallNotification(sbn) &&
                                    !com.rearaura.module.core.CallGate.isInCall(ctx)
                                ) {
                                    TriggerProtocol.sendFeed(ctx, p, sbn.id)
                                    if (n <= 10) Logx.d("systemui feed sent: $p id=${sbn.id}")
                                }
                            }.onFailure { Logx.w("systemui feed failed: ${it.message}") }
                            chain.proceed()
                        }
                    hooked++
                }
                Logx.i("hooked $clsName#onNotificationPosted (${methods.size})")
            }.onFailure {
                Logx.w("hook $clsName failed: ${it.javaClass.simpleName}: ${it.message}")
            }
        }
        if (hooked == 0) Logx.w("no systemui onNotificationPosted found")
    }

    private val notifCtorSeen = java.util.concurrent.atomic.AtomicInteger()

    /**
     * 通知投递兜底（不依赖 binder hook）：SubScreenService 收到 postNotification 后
     * 会 new 一个混淆 Runnable（当前 `k2.l`）投到主线程，构造参数是 (manager, id, pkg, key, Bundle)。
     * 类名由 [HookTargets] 定位：已知名字优先，失效时 DexKit 按结构找。
     */
    private fun installNotifRunnableHook(cl: ClassLoader, apkPath: String?) {
        runCatching {
            val cls = HookTargets.resolveNotifRunnable(cl, apkPath) ?: run {
                Logx.w("notif runnable not resolved, skip fallback channel")
                return
            }
            val ctor = cls.declaredConstructors.firstOrNull { HookTargets.isNotifCtor(it) } ?: run {
                Logx.w("notif runnable ctor not found in ${cls.name}")
                return
            }
            Logx.i("deoptimize ${cls.name}#<init>(post) -> ${deoptimize(ctor)}")
            hook(ctor)
                .setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    runCatching {
                        val n = notifCtorSeen.incrementAndGet()
                        if (n <= 8) {
                            Logx.i(
                                "notif ctor #$n args=" + chain.getArgs().joinToString(",") { v ->
                                    if (v == null) "null" else "${v.javaClass.simpleName}:${v.toString().take(40)}"
                                },
                            )
                        }
                        var pkg: String? = null
                        var id = 0
                        for (i in 0 until chain.getArgs().size) {
                            when (val a = chain.getArg(i)) {
                                is String -> if (pkg == null && PACKAGE_PATTERN.matches(a)) pkg = a
                                is Int -> if (id == 0) id = a
                            }
                        }
                        val name = pkg ?: return@runCatching
                        SubScreenFeed.onPosted(name, id, "runnable")
                    }
                    result
                }
            Logx.i("hooked ${cls.name}#<init> (notification post)")
        }.onFailure {
            Logx.w("hook notif runnable failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    companion object {
        const val TARGET_PACKAGE = "com.xiaomi.subscreencenter"
        private const val SYSTEMUI_PACKAGE = "com.android.systemui"
        private const val APP_CLASS = "com.xiaomi.subscreencenter.SubScreenCenterApp"
        private const val LAUNCHER_CLASS = "com.xiaomi.subscreencenter.SubScreenLauncher"
        private const val SERVICE_CLASS = "com.xiaomi.subscreencenter.service.SubScreenService"

        /** systemui 的通知监听实现（MIUI 版 + AOSP 版，哪个存在挂哪个）。 */
        private val SYSTEMUI_LISTENERS = listOf(
            "com.android.systemui.statusbar.phone.NotificationListenerWithPlugins",
            "com.android.systemui.statusbar.notification.MiuiNotificationListener",
            "com.android.systemui.statusbar.NotificationListener",
        )

        private val PACKAGE_PATTERN = Regex("[A-Za-z0-9_.$]+")
    }
}

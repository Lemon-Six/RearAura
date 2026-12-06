package com.rearaura.module

import android.app.Application
import android.os.Handler
import android.os.Looper
import com.rearaura.module.core.AppSettings
import com.rearaura.module.core.BackscreenGeometry
import com.rearaura.module.core.LightConfig
import com.rearaura.module.core.TriggerProtocol

class RearAuraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
        BackscreenGeometry.init(this)
        XposedState.init()
        // 提前实例化：完成白名单默认勾选的一次性初始化，并让下面的 syncConfig 带上它。
        LightConfig.get(this)
        // 配置同步到背屏进程：App 被 MIUI 冻结后，系统侧 binder 兜底仍能按最新配置点亮。
        TriggerProtocol.syncConfig(this)
        // 进程重启时背屏模块可能还没注册接收器，延迟再同步一次。
        Handler(Looper.getMainLooper()).postDelayed({ TriggerProtocol.syncConfig(this) }, 4_000L)
    }
}

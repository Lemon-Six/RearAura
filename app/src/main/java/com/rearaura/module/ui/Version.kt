package com.rearaura.module.ui

import com.rearaura.module.BuildConfig

/** 版本号直接取 Gradle 的 versionName，避免更新时两处不同步。 */
object BuildConfigHolder {
    val VERSION: String = BuildConfig.VERSION_NAME
}

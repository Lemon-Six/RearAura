package com.rearaura.module.core

import android.os.Build

/** 设备友好名：popsicle 是小米 17 Pro / 17 Pro Max 的代号。 */
object DeviceInfo {
    fun displayName(): String = when (Build.DEVICE) {
        "popsicle" -> "小米 17 Pro Max"
        else -> "${Build.MANUFACTURER} ${Build.MODEL}"
    }

    fun modelLine(): String = "${Build.MANUFACTURER} ${Build.MODEL}"

    fun isTargetDevice(): Boolean = Build.DEVICE == "popsicle"
}

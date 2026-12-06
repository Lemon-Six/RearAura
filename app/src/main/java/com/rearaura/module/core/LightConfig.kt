package com.rearaura.module.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 灯效配置：Compose 状态 + SharedPreferences 双写。
 * UI 读状态自动刷新；Hook 侧通过 [ConfigProvider] 读取同一份偏好。
 */
class LightConfig private constructor(private val prefs: SharedPreferences) {

    var enabled by mutableStateOf(prefs.getBoolean(Prefs.K_ENABLED, true))
        private set

    var duration by mutableStateOf(prefs.getFloat(Prefs.K_DURATION, 8f))
        private set

    var shape by mutableStateOf(Prefs.shapeOf(prefs))
        private set
    var colorMode by mutableStateOf(enumOr(prefs.getString(Prefs.K_COLOR_MODE, null), ColorMode.RAINBOW))
        private set
    var breathStyle by mutableStateOf(enumOr(prefs.getString(Prefs.K_BREATH, null), LightParams().breathStyle))
        private set
    var singleColor by mutableStateOf(prefs.getInt(Prefs.K_SINGLE_COLOR, Prefs.DEFAULT_COLOR))
        private set

    var speed by mutableStateOf(prefs.getFloat(Prefs.K_SPEED, 1f))
        private set
    var flowSpeed by mutableStateOf(prefs.getFloat(Prefs.K_FLOW_SPEED, 1f))
        private set
    var ringScale by mutableStateOf(prefs.getFloat(Prefs.K_RING_SCALE, 1f))
        private set
    var ringThickness by mutableStateOf(prefs.getFloat(Prefs.K_RING_T, 0.015f))
        private set
    var ringOffsetX by mutableStateOf(prefs.getFloat(Prefs.K_RING_OX, 0f))
        private set
    var ringOffsetY by mutableStateOf(prefs.getFloat(Prefs.K_RING_OY, 0f))
        private set
    var glow by mutableStateOf(prefs.getFloat(Prefs.K_GLOW, 1f))
        private set
    /** 线条 / 轮廓线共用一组几何参数。 */
    var bar by mutableStateOf(Prefs.barOf(prefs))
        private set

    /** 触发白名单；空集合 = 所有应用。 */
    var whitelist by mutableStateOf(prefs.getStringSet(Prefs.K_WHITELIST, emptySet())?.toSet() ?: emptySet())
        private set

    init {
        // 首次运行或升级到本版本时补上默认勾选（微信/QQ/短信），只做一次。
        if (!prefs.getBoolean(Prefs.K_WHITELIST_BOOTSTRAPPED, false)) {
            val merged = whitelist + Prefs.DEFAULT_WHITELIST
            whitelist = merged
            prefs.edit()
                .putStringSet(Prefs.K_WHITELIST, merged)
                .putBoolean(Prefs.K_WHITELIST_BOOTSTRAPPED, true)
                .apply()
        }
        // 旧版竖线 / 横线就地写回为线条，避免下次启动再迁移一遍。
        val rawShape = prefs.getString(Prefs.K_SHAPE, null)
        val hasLegacyBar = prefs.contains(Prefs.K_BAR_T) || prefs.contains(Prefs.K_HBAR_T)
        if (LightShapes.isLegacy(rawShape) || (hasLegacyBar && !prefs.contains(Prefs.K_LINE_T))) {
            prefs.edit().apply {
                putString(Prefs.K_SHAPE, shape.name)
                putFloat(Prefs.K_LINE_T, bar.thickness)
                putFloat(Prefs.K_LINE_L, bar.length)
                putFloat(Prefs.K_LINE_X, bar.x)
                putFloat(Prefs.K_LINE_Y, bar.y)
                putFloat(Prefs.K_LINE_ROT, bar.rotation)
                putFloat(Prefs.K_LINE_CORNER, bar.corner)
                putFloat(Prefs.K_LINE_SCALE, bar.scale)
                putFloat(Prefs.K_RIPPLE_X, bar.rippleX)
                putFloat(Prefs.K_RIPPLE_Y, bar.rippleY)
                putInt(Prefs.K_LINE_RIPPLE, bar.rippleCount)
                putInt(Prefs.K_LINE_DOT, bar.dotCount)
                putFloat(Prefs.K_LINE_MOTION, bar.motion)
            }.apply()
        }
    }

    fun snapshot() = LightParams(
        shape = shape,
        colorMode = colorMode,
        singleColor = singleColor,
        breathStyle = breathStyle,
        speed = speed,
        flowSpeed = flowSpeed,
        ringScale = ringScale,
        ringThickness = ringThickness,
        ringOffsetX = ringOffsetX,
        ringOffsetY = ringOffsetY,
        glow = glow,
        bar = bar,
    )

    fun toRemote() = RemoteConfig(
        enabled = enabled,
        duration = duration,
        whitelist = whitelist,
        debug = prefs.getBoolean(Prefs.K_DEBUG_LOG, false),
        params = snapshot(),
    )

    fun updateEnabled(v: Boolean) { enabled = v; save { it.putBoolean(Prefs.K_ENABLED, v) } }
    fun updateDuration(v: Float) { duration = v; save { it.putFloat(Prefs.K_DURATION, v) } }
    fun updateShape(v: LightShape) {
        val prevThickness = BarParams.defaultThickness(shape)
        val prevMotion = BarParams.defaultMotion(shape)
        val prevCorner = BarParams.defaultCorner(shape)
        val prevScale = BarParams.defaultScale(shape)
        shape = v
        save { it.putString(Prefs.K_SHAPE, v.name) }
        // 缩放上限只有深渊镜是 2×：切回轮廓线时收回 1×，避免外框跑到屏幕外看不见。
        if (v == LightShape.EDGE && bar.scale > 1f) {
            updateBar { it.copy(scale = 1f) }
        }
        // 粗细 / 动效 / 圆角仍是上一个灯形的默认值时，跟着换成新灯形的默认值
        // （点阵粗细 2%，深渊镜粗细 1.5% / 动效 0 / 圆角 10%）；用户手动调过的值保持不动。
        if (bar.thickness == prevThickness || bar.motion == prevMotion ||
            bar.corner == prevCorner || bar.scale == prevScale
        ) {
            updateBar {
                it.copy(
                    thickness = if (it.thickness == prevThickness) {
                        BarParams.defaultThickness(v)
                    } else {
                        it.thickness
                    },
                    motion = if (it.motion == prevMotion) BarParams.defaultMotion(v) else it.motion,
                    corner = if (it.corner == prevCorner) BarParams.defaultCorner(v) else it.corner,
                    scale = if (it.scale == prevScale) BarParams.defaultScale(v) else it.scale,
                )
            }
        }
    }
    fun updateColorMode(v: ColorMode) { colorMode = v; save { it.putString(Prefs.K_COLOR_MODE, v.name) } }
    fun updateBreathStyle(v: BreathStyle) { breathStyle = v; save { it.putString(Prefs.K_BREATH, v.name) } }
    fun updateSingleColor(v: Int) { singleColor = v; save { it.putInt(Prefs.K_SINGLE_COLOR, v) } }
    fun updateSpeed(v: Float) { speed = v; save { it.putFloat(Prefs.K_SPEED, v) } }
    fun updateFlowSpeed(v: Float) { flowSpeed = v; save { it.putFloat(Prefs.K_FLOW_SPEED, v) } }
    fun updateRingScale(v: Float) { ringScale = v; save { it.putFloat(Prefs.K_RING_SCALE, v) } }
    fun updateRingThickness(v: Float) { ringThickness = v; save { it.putFloat(Prefs.K_RING_T, v) } }
    fun updateRingOffsetX(v: Float) { ringOffsetX = v; save { it.putFloat(Prefs.K_RING_OX, v) } }
    fun updateRingOffsetY(v: Float) { ringOffsetY = v; save { it.putFloat(Prefs.K_RING_OY, v) } }
    fun updateGlow(v: Float) { glow = v; save { it.putFloat(Prefs.K_GLOW, v) } }

    /** 更新线条 / 轮廓线参数。 */
    fun updateBar(transform: (BarParams) -> BarParams) {
        val next = transform(bar).let { it.copy(rotation = it.rotation.coerceIn(0f, 180f)) }
        bar = next
        save {
            it.putFloat(Prefs.K_LINE_T, next.thickness)
            it.putFloat(Prefs.K_LINE_L, next.length)
            it.putFloat(Prefs.K_LINE_X, next.x)
            it.putFloat(Prefs.K_LINE_Y, next.y)
            it.putFloat(Prefs.K_LINE_ROT, next.rotation)
            it.putFloat(Prefs.K_LINE_CORNER, next.corner)
            it.putFloat(Prefs.K_LINE_SCALE, next.scale)
            it.putFloat(Prefs.K_RIPPLE_X, next.rippleX)
            it.putFloat(Prefs.K_RIPPLE_Y, next.rippleY)
            it.putInt(Prefs.K_LINE_RIPPLE, next.rippleCount)
            it.putInt(Prefs.K_LINE_DOT, next.dotCount)
            it.putFloat(Prefs.K_LINE_MOTION, next.motion)
            it.putInt(Prefs.K_DEPTH_LAYERS, next.depthLayers)
            it.putFloat(Prefs.K_DEPTH_STEP, next.depthStep)
            it.putFloat(Prefs.K_DEPTH_X, next.depthX)
            it.putFloat(Prefs.K_DEPTH_Y, next.depthY)
        }
    }

    fun addWhitelist(pkg: String) {
        val p = pkg.trim()
        if (p.isEmpty()) return
        whitelist = whitelist + p
        save { it.putStringSet(Prefs.K_WHITELIST, whitelist) }
    }

    fun removeWhitelist(pkg: String) {
        whitelist = whitelist - pkg
        save { it.putStringSet(Prefs.K_WHITELIST, whitelist) }
    }

    /** 恢复默认灯效，保留白名单与触发开关。 */
    fun resetToDefaults() {
        val d = LightParams()
        updateShape(d.shape)
        updateColorMode(d.colorMode)
        updateSingleColor(d.singleColor)
        updateBreathStyle(d.breathStyle)
        updateSpeed(d.speed)
        updateFlowSpeed(d.flowSpeed)
        updateRingScale(d.ringScale)
        updateRingThickness(d.ringThickness)
        updateRingOffsetX(d.ringOffsetX)
        updateRingOffsetY(d.ringOffsetY)
        updateGlow(d.glow)
        updateBar { BarParams() }
        updateDuration(8f)
    }

    /**
     * 从备份整体覆盖灯效。prefs 一次性写入、再同步 Compose 状态，
     * 避免逐项调用 update 时 UI 与背屏看到中间的半套配置。
     */
    fun restore(remote: RemoteConfig) {
        val p = remote.params
        prefs.edit()
            .putBoolean(Prefs.K_ENABLED, remote.enabled)
            .putFloat(Prefs.K_DURATION, remote.duration)
            .putStringSet(Prefs.K_WHITELIST, remote.whitelist)
            .putBoolean(Prefs.K_WHITELIST_BOOTSTRAPPED, true)
            .putString(Prefs.K_SHAPE, p.shape.name)
            .putString(Prefs.K_COLOR_MODE, p.colorMode.name)
            .putInt(Prefs.K_SINGLE_COLOR, p.singleColor)
            .putString(Prefs.K_BREATH, p.breathStyle.name)
            .putFloat(Prefs.K_SPEED, p.speed)
            .putFloat(Prefs.K_FLOW_SPEED, p.flowSpeed)
            .putFloat(Prefs.K_RING_SCALE, p.ringScale)
            .putFloat(Prefs.K_RING_T, p.ringThickness)
            .putFloat(Prefs.K_RING_OX, p.ringOffsetX)
            .putFloat(Prefs.K_RING_OY, p.ringOffsetY)
            .putFloat(Prefs.K_GLOW, p.glow)
            .putFloat(Prefs.K_LINE_T, p.bar.thickness)
            .putFloat(Prefs.K_LINE_L, p.bar.length)
            .putFloat(Prefs.K_LINE_X, p.bar.x)
            .putFloat(Prefs.K_LINE_Y, p.bar.y)
            .putFloat(Prefs.K_LINE_ROT, p.bar.rotation)
            .putFloat(Prefs.K_LINE_CORNER, p.bar.corner)
            .putFloat(Prefs.K_LINE_SCALE, p.bar.scale)
            .putFloat(Prefs.K_RIPPLE_X, p.bar.rippleX)
            .putFloat(Prefs.K_RIPPLE_Y, p.bar.rippleY)
            .putInt(Prefs.K_LINE_RIPPLE, p.bar.rippleCount)
            .putInt(Prefs.K_LINE_DOT, p.bar.dotCount)
            .putFloat(Prefs.K_LINE_MOTION, p.bar.motion)
            .putInt(Prefs.K_DEPTH_LAYERS, p.bar.depthLayers)
            .putFloat(Prefs.K_DEPTH_STEP, p.bar.depthStep)
            .putFloat(Prefs.K_DEPTH_X, p.bar.depthX)
            .putFloat(Prefs.K_DEPTH_Y, p.bar.depthY)
            .apply()

        enabled = remote.enabled
        duration = remote.duration
        whitelist = remote.whitelist
        shape = p.shape
        colorMode = p.colorMode
        singleColor = p.singleColor
        breathStyle = p.breathStyle
        speed = p.speed
        flowSpeed = p.flowSpeed
        ringScale = p.ringScale
        ringThickness = p.ringThickness
        ringOffsetX = p.ringOffsetX
        ringOffsetY = p.ringOffsetY
        glow = p.glow
        bar = p.bar
    }

    private inline fun save(crossinline edit: (SharedPreferences.Editor) -> Unit) {
        val e = prefs.edit()
        edit(e)
        e.apply()
    }

    companion object {
        @Volatile
        private var instance: LightConfig? = null

        fun get(context: Context): LightConfig =
            instance ?: synchronized(this) {
                instance ?: LightConfig(Prefs.open(context)).also { instance = it }
            }

        private inline fun <reified T : Enum<T>> enumOr(raw: String?, fallback: T): T =
            runCatching { enumValueOf<T>(raw ?: "") }.getOrDefault(fallback)
    }
}

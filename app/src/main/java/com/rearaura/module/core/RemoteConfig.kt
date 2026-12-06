package com.rearaura.module.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Hook 侧需要的完整运行配置。 */
data class RemoteConfig(
    val enabled: Boolean = true,
    val duration: Float = 8f,
    val whitelist: Set<String> = emptySet(),
    /** 「调试日志」开关：随配置下发，Hook 侧据此决定是否记录逐条明细。 */
    val debug: Boolean = false,
    val params: LightParams = LightParams(),
)

/** 配置在 App 与 Hook 之间的 JSON 编解码。 */
object ConfigCodec {

    fun encode(config: RemoteConfig): JSONObject {
        val o = JSONObject()
        o.put("enabled", config.enabled)
        o.put("duration", config.duration.clean())
        o.put("whitelist", JSONArray(config.whitelist.toList()))
        o.put("debug", config.debug)
        val p = config.params
        val jp = JSONObject()
        jp.put("shape", p.shape.name)
        jp.put("colorMode", p.colorMode.name)
        jp.put("singleColor", p.singleColor)
        jp.put("breathStyle", p.breathStyle.name)
        jp.put("speed", p.speed.clean())
        jp.put("flowSpeed", p.flowSpeed.clean())
        jp.put("ringScale", p.ringScale.clean())
        jp.put("ringThickness", p.ringThickness.clean())
        jp.put("ringOffsetX", p.ringOffsetX.clean())
        jp.put("ringOffsetY", p.ringOffsetY.clean())
        jp.put("glow", p.glow.clean())
        jp.put("lineThickness", p.bar.thickness.clean())
        jp.put("lineLength", p.bar.length.clean())
        jp.put("lineX", p.bar.x.clean())
        jp.put("lineY", p.bar.y.clean())
        jp.put("lineRotation", p.bar.rotation.clean())
        jp.put("lineCorner", p.bar.corner.clean())
        jp.put("lineScale", p.bar.scale.clean())
        jp.put("rippleX", p.bar.rippleX.clean())
        jp.put("rippleY", p.bar.rippleY.clean())
        jp.put("rippleCount", p.bar.rippleCount)
        jp.put("dotCount", p.bar.dotCount)
        jp.put("lineMotion", p.bar.motion.clean())
        jp.put("depthLayers", p.bar.depthLayers)
        jp.put("depthStep", p.bar.depthStep.clean())
        jp.put("depthX", p.bar.depthX.clean())
        jp.put("depthY", p.bar.depthY.clean())
        o.put("params", jp)
        return o
    }

    /**
     * Float 直接转 Double 会带出 0.014999999664723873 这种尾巴；
     * 保留 5 位小数，备份文件保持可读，精度对渲染没有影响。
     */
    private fun Float.clean(): Double = String.format(Locale.US, "%.5f", this).toDouble()

    fun decode(json: String?): RemoteConfig? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(json)
            val p = o.optJSONObject("params") ?: JSONObject()
            val rawShape = p.optString("shape")
            RemoteConfig(
                enabled = o.optBoolean("enabled", true),
                duration = o.optDouble("duration", 8.0).toFloat().coerceIn(1f, 120f),
                whitelist = o.optJSONArray("whitelist")?.let { arr ->
                    buildSet {
                        for (i in 0 until arr.length()) {
                            arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                } ?: emptySet(),
                debug = o.optBoolean("debug", false),
                params = LightParams(
                    shape = LightShapes.parse(rawShape),
                    colorMode = enumOf(p.optString("colorMode"), ColorMode.RAINBOW),
                    singleColor = p.optInt("singleColor", 0xFF38D9FF.toInt()),
                    breathStyle = enumOf(p.optString("breathStyle"), LightParams().breathStyle),
                    speed = p.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 3f),
                    flowSpeed = p.optDouble("flowSpeed", 1.0).toFloat().coerceIn(0.25f, 3f),
                    ringScale = p.optDouble("ringScale", 1.0).toFloat().coerceIn(0.6f, 1.4f),
                    ringThickness = p.optDouble("ringThickness", 0.015).toFloat().coerceIn(0.004f, 0.14f),
                    ringOffsetX = p.optDouble("ringOffsetX", 0.0).toFloat().coerceIn(-0.3f, 0.3f),
                    ringOffsetY = p.optDouble("ringOffsetY", 0.0).toFloat().coerceIn(-0.3f, 0.3f),
                    glow = p.optDouble("glow", 1.0).toFloat().coerceIn(0f, 1.6f),
                    bar = barFromJson(p, rawShape),
                ),
            )
        }.getOrNull()
    }

    /** 线条参数：优先新键 `line*`，缺省时从旧版 `bar*` / `hBar*` 迁移。 */
    private fun barFromJson(p: JSONObject, rawShape: String): BarParams {
        val d = BarParams()
        val shape = LightShapes.parse(rawShape)
        val legacyVertical = rawShape == LightShapes.LEGACY_VERTICAL
        val legacyBar = if (legacyVertical) "bar" else "hBar"

        fun legacyDouble(key: String, fallback: Double): Double = p.optDouble(
            legacyBar + key,
            p.optDouble("bar" + key, fallback),
        )

        val rawLength = p.optDouble("lineLength", Double.NaN)
        val length = if (rawLength.isNaN()) {
            val l = legacyDouble("Length", d.length.toDouble()).toFloat()
            // 旧竖线长度按高度计算，改成以宽度为基准后按 596/976 折算。
            if (legacyVertical) l * LightShapes.HEIGHT_TO_WIDTH else l
        } else {
            rawLength.toFloat()
        }

        return BarParams(
            thickness = p.optDouble(
                "lineThickness",
                legacyDouble("Thickness", BarParams.defaultThickness(shape).toDouble()),
            ).toFloat().coerceIn(0.004f, 0.2f),
            length = length.coerceIn(0.05f, 1f),
            x = p.optDouble("lineX", legacyDouble("X", d.x.toDouble())).toFloat().coerceIn(0f, 1f),
            y = p.optDouble("lineY", legacyDouble("Y", d.y.toDouble())).toFloat().coerceIn(0f, 1f),
            rotation = p.optDouble(
                "lineRotation",
                if (legacyVertical) 90.0 else 0.0,
            ).toFloat().normalizeDegrees().coerceIn(0f, 180f),
            corner = p.optDouble("lineCorner", BarParams.defaultCorner(shape).toDouble())
                .toFloat().coerceIn(0f, 0.5f),
            scale = p.optDouble("lineScale", BarParams.defaultScale(shape).toDouble()).toFloat()
                .coerceIn(0.6f, if (shape == LightShape.EDGE) 1f else 2f),
            rippleCount = p.optInt("rippleCount", d.rippleCount).coerceIn(1, 8),
            rippleX = p.optDouble("rippleX", 0.0).toFloat().coerceIn(-1f, 1f),
            rippleY = p.optDouble("rippleY", 0.0).toFloat().coerceIn(-1f, 1f),
            dotCount = p.optInt("dotCount", d.dotCount).coerceIn(3, 32),
            motion = p.optDouble("lineMotion", BarParams.defaultMotion(shape).toDouble())
                .toFloat().coerceIn(0f, 3f),
            depthLayers = p.optInt("depthLayers", d.depthLayers).coerceIn(6, 24),
            depthStep = p.optDouble("depthStep", d.depthStep.toDouble()).toFloat().coerceIn(0.70f, 0.95f),
            depthX = p.optDouble("depthX", d.depthX.toDouble()).toFloat().coerceIn(0f, 1f),
            depthY = p.optDouble("depthY", d.depthY.toDouble()).toFloat().coerceIn(0f, 1f),
        )
    }

    private inline fun <reified T : Enum<T>> enumOf(raw: String?, fallback: T): T =
        runCatching { enumValueOf<T>(raw ?: "") }.getOrDefault(fallback)
}

/** 旧版竖线 / 横线灯形与新「线条」灯形之间的兼容规则。 */
internal object LightShapes {

    const val LEGACY_VERTICAL = "VERTICAL"
    const val LEGACY_HORIZONTAL = "HORIZONTAL"

    /** 旧版「竖线」的长度按高度计算，新线条按宽度计算。 */
    const val HEIGHT_TO_WIDTH = 596f / 976f

    fun parse(raw: String?): LightShape = when (raw) {
        LEGACY_VERTICAL, LEGACY_HORIZONTAL -> LightShape.LINE
        else -> runCatching { enumValueOf<LightShape>(raw ?: "") }.getOrDefault(LightShape.CONTOUR)
    }

    fun rotationOf(raw: String?): Float = if (raw == LEGACY_VERTICAL) 90f else 0f

    fun isLegacy(raw: String?): Boolean = raw == LEGACY_VERTICAL || raw == LEGACY_HORIZONTAL
}

internal fun Float.normalizeDegrees(): Float = ((this % 360f) + 360f) % 360f

/**
 * SharedPreferences 的键与读写，UI 与 Provider 共用同一份定义。
 * 默认值与 [LightParams] / [RemoteConfig] 保持一致。
 */
object Prefs {
    const val NAME = "rearaura"

    const val K_ENABLED = "enabled"
    const val K_DURATION = "duration"
    const val K_WHITELIST = "whitelist"

    /** 首次（含升级到本版本）补齐默认勾选，之后完全尊重用户选择。 */
    const val K_WHITELIST_BOOTSTRAPPED = "whitelist_bootstrapped"

    /** 默认勾选：微信、QQ、短信。 */
    val DEFAULT_WHITELIST = setOf(
        "com.tencent.mm",
        "com.tencent.mobileqq",
        "com.android.mms",
    )

    const val K_SHAPE = "shape"
    const val K_COLOR_MODE = "color_mode"
    const val K_SINGLE_COLOR = "single_color"
    const val K_BREATH = "breath_style"
    const val K_SPEED = "speed"
    const val K_FLOW_SPEED = "flow_speed"
    const val K_RING_SCALE = "ring_scale"
    const val K_RING_T = "ring_thickness"
    const val K_RING_OX = "ring_offset_x"
    const val K_RING_OY = "ring_offset_y"
    const val K_GLOW = "glow"

    // 旧版横竖线参数，仅用于升级迁移。
    const val K_BAR_T = "bar_thickness"
    const val K_BAR_L = "bar_length"
    const val K_BAR_X = "bar_x"
    const val K_BAR_Y = "bar_y"
    const val K_HBAR_T = "hbar_thickness"
    const val K_HBAR_L = "hbar_length"
    const val K_HBAR_X = "hbar_x"
    const val K_HBAR_Y = "hbar_y"

    // 合并后的线条 / 轮廓线参数。
    const val K_LINE_T = "line_thickness"
    const val K_LINE_L = "line_length"
    const val K_LINE_X = "line_x"
    const val K_LINE_Y = "line_y"
    const val K_LINE_ROT = "line_rotation"
    const val K_LINE_CORNER = "line_corner"
    const val K_LINE_SCALE = "line_scale"
    const val K_RIPPLE_X = "ripple_x"
    const val K_RIPPLE_Y = "ripple_y"
    const val K_LINE_RIPPLE = "line_ripple_count"
    const val K_LINE_DOT = "line_dot_count"
    const val K_LINE_MOTION = "line_motion"
    const val K_DEPTH_LAYERS = "depth_layers"
    const val K_DEPTH_STEP = "depth_step"
    const val K_DEPTH_X = "depth_x"
    const val K_DEPTH_Y = "depth_y"

    const val K_THEME = "theme_mode"
    const val K_MONET = "monet_enabled"
    const val K_KEY_COLOR = "key_color"
    const val K_BOTTOM_BAR = "bottom_bar_style"
    const val K_LAST_TRIGGER = "last_trigger_at"
    const val K_LAST_PKG = "last_trigger_pkg"
    const val K_DEBUG_LOG = "debug_log"

    const val DEFAULT_COLOR = 0xFF38D9FF.toInt()

    fun open(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    /** 读取灯形，自动把旧版竖线 / 横线映射为线条。 */
    fun shapeOf(prefs: SharedPreferences): LightShape =
        LightShapes.parse(prefs.getString(K_SHAPE, null))

    /** 读取线条参数，旧版横竖线偏好按当时的灯形迁移。 */
    fun barOf(prefs: SharedPreferences): BarParams {
        val d = BarParams()
        val shape = shapeOf(prefs)
        if (prefs.contains(K_LINE_T)) {
            return BarParams(
                thickness = prefs.getFloat(K_LINE_T, BarParams.defaultThickness(shape)),
                length = prefs.getFloat(K_LINE_L, d.length),
                x = prefs.getFloat(K_LINE_X, d.x),
                y = prefs.getFloat(K_LINE_Y, d.y),
                rotation = prefs.getFloat(K_LINE_ROT, d.rotation).normalizeDegrees().coerceIn(0f, 180f),
                corner = prefs.getFloat(K_LINE_CORNER, BarParams.defaultCorner(shape)).coerceIn(0f, 0.5f),
                scale = prefs.getFloat(K_LINE_SCALE, BarParams.defaultScale(shape))
                .coerceIn(0.6f, if (shape == LightShape.EDGE) 1f else 2f),
                rippleCount = prefs.getInt(K_LINE_RIPPLE, d.rippleCount).coerceIn(1, 8),
                rippleX = prefs.getFloat(K_RIPPLE_X, d.rippleX).coerceIn(-1f, 1f),
                rippleY = prefs.getFloat(K_RIPPLE_Y, d.rippleY).coerceIn(-1f, 1f),
                dotCount = prefs.getInt(K_LINE_DOT, d.dotCount).coerceIn(3, 32),
                motion = prefs.getFloat(K_LINE_MOTION, BarParams.defaultMotion(shape)).coerceIn(0f, 3f),
                depthLayers = prefs.getInt(K_DEPTH_LAYERS, d.depthLayers).coerceIn(6, 24),
                depthStep = prefs.getFloat(K_DEPTH_STEP, d.depthStep).coerceIn(0.70f, 0.95f),
                depthX = prefs.getFloat(K_DEPTH_X, d.depthX).coerceIn(0f, 1f),
                depthY = prefs.getFloat(K_DEPTH_Y, d.depthY).coerceIn(0f, 1f),
            )
        }
        val rawShape = prefs.getString(K_SHAPE, null)
        val legacyVertical = rawShape == LightShapes.LEGACY_VERTICAL
        // 旧版竖线用 bar_*，横线用 hbar_*（缺省回落到 bar_*）。
        fun legacy(verticalKey: String, horizontalKey: String, fallback: Float): Float =
            if (legacyVertical) {
                prefs.getFloat(verticalKey, fallback)
            } else {
                prefs.getFloat(horizontalKey, prefs.getFloat(verticalKey, fallback))
            }
        val length = legacy(K_BAR_L, K_HBAR_L, d.length).let {
            if (legacyVertical) it * LightShapes.HEIGHT_TO_WIDTH else it
        }
        return BarParams(
            thickness = legacy(K_BAR_T, K_HBAR_T, d.thickness),
            length = length,
            x = legacy(K_BAR_X, K_HBAR_X, d.x),
            y = legacy(K_BAR_Y, K_HBAR_Y, d.y),
            rotation = LightShapes.rotationOf(rawShape).coerceIn(0f, 180f),
        )
    }

    /** Hook / Provider 用的纯读取，不依赖 Compose。 */
    fun readConfig(ctx: Context): RemoteConfig {
        val prefs = open(ctx)
        val defaults = LightParams()
        return RemoteConfig(
            enabled = prefs.getBoolean(K_ENABLED, true),
            duration = prefs.getFloat(K_DURATION, 8f).coerceIn(1f, 120f),
            whitelist = prefs.getStringSet(K_WHITELIST, emptySet())?.toSet() ?: emptySet(),
            debug = prefs.getBoolean(K_DEBUG_LOG, false),
            params = LightParams(
                shape = shapeOf(prefs),
                colorMode = enumOr(prefs.getString(K_COLOR_MODE, null), defaults.colorMode),
                singleColor = prefs.getInt(K_SINGLE_COLOR, DEFAULT_COLOR),
                breathStyle = enumOr(prefs.getString(K_BREATH, null), defaults.breathStyle),
                speed = prefs.getFloat(K_SPEED, defaults.speed),
                flowSpeed = prefs.getFloat(K_FLOW_SPEED, defaults.flowSpeed),
                ringScale = prefs.getFloat(K_RING_SCALE, defaults.ringScale),
                ringThickness = prefs.getFloat(K_RING_T, defaults.ringThickness),
                ringOffsetX = prefs.getFloat(K_RING_OX, defaults.ringOffsetX),
                ringOffsetY = prefs.getFloat(K_RING_OY, defaults.ringOffsetY),
                glow = prefs.getFloat(K_GLOW, defaults.glow),
                bar = barOf(prefs),
            ),
        )
    }

    private inline fun <reified T : Enum<T>> enumOr(raw: String?, fallback: T): T =
        runCatching { enumValueOf<T>(raw ?: "") }.getOrDefault(fallback)
}

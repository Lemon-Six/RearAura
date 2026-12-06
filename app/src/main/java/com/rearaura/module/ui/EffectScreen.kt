package com.rearaura.module.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rearaura.module.core.AppSettings
import com.rearaura.module.core.BarParams
import com.rearaura.module.core.BreathStyle
import com.rearaura.module.core.ColorMode
import com.rearaura.module.core.LightConfig
import com.rearaura.module.core.LightParams
import com.rearaura.module.core.LightShape
import com.rearaura.module.core.TriggerProtocol
import kotlin.math.abs
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ColorPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PresetColors = listOf(
    0xFF38D9FF.toInt(),
    0xFF3482FF.toInt(),
    0xFF9B7BFF.toInt(),
    0xFFFF6BD6.toInt(),
    0xFFFF4D5E.toInt(),
    0xFFFFA43D.toInt(),
    0xFF3CE07A.toInt(),
    0xFFF4F6FF.toInt(),
)

@Composable
fun EffectScreen(modifier: Modifier = Modifier, bottomInset: Dp = 0.dp) {
    val context = LocalContext.current
    val config = remember { LightConfig.get(context) }
    var editing by remember { mutableStateOf<ParamSpec?>(null) }
    val listState = remember { LazyListState() }

    val defaults = LightParams()
    val isLine = config.shape == LightShape.LINE
    val isEdge = config.shape == LightShape.EDGE
    val isRipple = config.shape == LightShape.RIPPLE
    val isMatrix = config.shape == LightShape.MATRIX
    val isDepth = config.shape == LightShape.DEPTH
    val isBar = isLine || isEdge || isRipple || isMatrix || isDepth
    // 线条类灯形共用一组参数：线条 / 点阵用长度·位置·旋转，轮廓线用圆角，波纹用圈数。
    val bar = config.bar
    val barDefaults = defaults.bar
    val thicknessDefault = BarParams.defaultThickness(config.shape)

    val ringSpecs = listOf(
        ParamSpec("大小", config.ringScale, 0.70f..1.30f, 0.01f, "×", 2, defaults.ringScale) {
            config.updateRingScale(it)
        },
        ParamSpec("粗细", config.ringThickness * 100f, 0.6f..12f, 0.1f, "%", 1, defaults.ringThickness * 100f) {
            config.updateRingThickness(it / 100f)
        },
        ParamSpec("水平位置", config.ringOffsetX * 100f, -20f..20f, 0.5f, "%", 0, 0f) {
            config.updateRingOffsetX(it / 100f)
        },
        ParamSpec("垂直位置", config.ringOffsetY * 100f, -20f..20f, 0.5f, "%", 0, 0f) {
            config.updateRingOffsetY(it / 100f)
        },
        ParamSpec("辉光", config.glow, 0f..1.6f, 0.05f, "", 1, defaults.glow) {
            config.updateGlow(it)
        },
    )

    val barSpecs = buildList {
        // 轮廓线 / 深渊镜的缩放排在粗细前面；深渊镜可放大到 2×，轮廓线最大贴边。
        if (isEdge || isDepth) {
            add(
                ParamSpec(
                    "缩放",
                    bar.scale,
                    if (isDepth) 0.60f..2.00f else 0.60f..1.00f,
                    0.01f,
                    "×",
                    2,
                    BarParams.defaultScale(config.shape),
                ) {
                    config.updateBar { p -> p.copy(scale = it) }
                },
            )
        }
        add(
            ParamSpec("粗细", bar.thickness * 100f, 0.4f..10f, 0.1f, "%", 1, thicknessDefault * 100f) {
                config.updateBar { p -> p.copy(thickness = it / 100f) }
            },
        )
        when {
            isEdge -> {
                add(
                    ParamSpec("圆角", bar.corner * 100f, 0f..30f, 0.5f, "%", 1, BarParams.defaultCorner(config.shape) * 100f) {
                        config.updateBar { p -> p.copy(corner = it / 100f) }
                    },
                )
            }

            isDepth -> {
                add(
                    ParamSpec("圆角", bar.corner * 100f, 0f..30f, 0.5f, "%", 1, BarParams.defaultCorner(config.shape) * 100f) {
                        config.updateBar { p -> p.copy(corner = it / 100f) }
                    },
                )
                add(
                    ParamSpec("层数", bar.depthLayers.toFloat(), 6f..24f, 1f, " 层", 0, barDefaults.depthLayers.toFloat()) {
                        config.updateBar { p -> p.copy(depthLayers = it.roundToInt()) }
                    },
                )
                add(
                    ParamSpec("层距", bar.depthStep, 0.70f..0.95f, 0.01f, "×", 2, barDefaults.depthStep) {
                        config.updateBar { p -> p.copy(depthStep = it) }
                    },
                )
                add(
                    ParamSpec("消失点水平", bar.depthX * 100f, 0f..100f, 0.5f, "%", 0, barDefaults.depthX * 100f) {
                        config.updateBar { p -> p.copy(depthX = it / 100f) }
                    },
                )
                add(
                    ParamSpec("消失点垂直", bar.depthY * 100f, 0f..100f, 0.5f, "%", 0, barDefaults.depthY * 100f) {
                        config.updateBar { p -> p.copy(depthY = it / 100f) }
                    },
                )
            }

            isRipple -> {
                add(
                    ParamSpec("水平位置", bar.rippleX * 100f, -100f..100f, 0.5f, "%", 0, barDefaults.rippleX * 100f) {
                        config.updateBar { p -> p.copy(rippleX = it / 100f) }
                    },
                )
                add(
                    ParamSpec("垂直位置", bar.rippleY * 100f, -100f..100f, 0.5f, "%", 0, barDefaults.rippleY * 100f) {
                        config.updateBar { p -> p.copy(rippleY = it / 100f) }
                    },
                )
                add(
                    ParamSpec("圈数", bar.rippleCount.toFloat(), 1f..8f, 1f, " 圈", 0, barDefaults.rippleCount.toFloat()) {
                        config.updateBar { p -> p.copy(rippleCount = it.roundToInt()) }
                    },
                )
            }

            // LINE 与 MATRIX 共用线条几何。
            else -> {
                add(
                    ParamSpec("长度", bar.length * 100f, 5f..100f, 1f, "%", 0, barDefaults.length * 100f) {
                        config.updateBar { p -> p.copy(length = it / 100f) }
                    },
                )
                add(
                    ParamSpec("水平位置", bar.x * 100f, 0f..100f, 0.5f, "%", 0, barDefaults.x * 100f) {
                        config.updateBar { p -> p.copy(x = it / 100f) }
                    },
                )
                add(
                    ParamSpec("垂直位置", bar.y * 100f, 0f..100f, 0.5f, "%", 0, barDefaults.y * 100f) {
                        config.updateBar { p -> p.copy(y = it / 100f) }
                    },
                )
                // 0° = 横线，90° = 竖线，180° = 反向横线；靠近 0/90/180 时有吸附，方便停在正角度。
                add(
                    ParamSpec(
                        "旋转",
                        bar.rotation,
                        0f..180f,
                        1f,
                        "°",
                        0,
                        barDefaults.rotation,
                        // 直角吸附区是 ±4°，1° 微调会在 0/90/180 附近被吸回去，按 5° 走。
                        nudgeStep = 5f,
                    ) {
                        config.updateBar { p -> p.copy(rotation = snapRightAngle(it)) }
                    },
                )
                if (isMatrix) {
                    add(
                        ParamSpec("点数", bar.dotCount.toFloat(), 3f..32f, 1f, " 点", 0, barDefaults.dotCount.toFloat()) {
                            config.updateBar { p -> p.copy(dotCount = it.roundToInt()) }
                        },
                    )
                }
            }
        }
        if (isRipple || isMatrix || isDepth) {
            add(
                ParamSpec(
                    "动效",
                    bar.motion,
                    0f..3f,
                    0.05f,
                    "×",
                    2,
                    BarParams.defaultMotion(config.shape),
                ) {
                    config.updateBar { p -> p.copy(motion = it) }
                },
            )
        }
        add(
            ParamSpec("辉光", config.glow, 0f..1.6f, 0.05f, "", 1, defaults.glow) {
                config.updateGlow(it)
            },
        )
    }

    Column(modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 12.dp)) {
            ScreenHeader(
                title = "灯效",
                subtitle = "实时预览 · 976 × 596",
                actions = {
                    Text("LIVE", fontSize = 11.sp, color = MiuixTheme.colorScheme.primary)
                },
            )
        }
        // 预览与测试键固定在顶部，不随下方参数滚动。
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 4.dp),
            insideMargin = PaddingValues(6.dp),
            cornerRadius = 20.dp,
        ) {
            LightPreview(params = config.snapshot(), modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                TriggerProtocol.test(context)
                AppSettings.noteTrigger("手动测试")
                Toast.makeText(context, "已发送点亮信号", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .height(50.dp),
            colors = ButtonDefaults.buttonColorsPrimary(),
            cornerRadius = 16.dp,
        ) {
            Text("测试呼吸灯")
        }
        Spacer(Modifier.height(6.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp + bottomInset),
        ) {
            item {
                SectionHeader("灯形") { config.updateShape(defaults.shape) }
                CardBlock {
                    WindowDropdownPreference(
                        items = LightShape.entries.map { it.label },
                        selectedIndex = config.shape.ordinal,
                        title = "灯形",
                        onSelectedIndexChange = { config.updateShape(LightShape.entries[it]) },
                    )
                }
            }

            item {
                SectionHeader(config.shape.label) {
                    if (isBar) {
                        config.updateBar {
                            defaults.bar.copy(
                                thickness = thicknessDefault,
                                motion = BarParams.defaultMotion(config.shape),
                                corner = BarParams.defaultCorner(config.shape),
                                scale = BarParams.defaultScale(config.shape),
                            )
                        }
                        config.updateGlow(defaults.glow)
                    } else {
                        config.updateRingScale(defaults.ringScale)
                        config.updateRingThickness(defaults.ringThickness)
                        config.updateRingOffsetX(defaults.ringOffsetX)
                        config.updateRingOffsetY(defaults.ringOffsetY)
                        config.updateGlow(defaults.glow)
                    }
                }
                CardBlock {
                    (if (isBar) barSpecs else ringSpecs).forEach { spec ->
                        ParamSlider(spec = spec, onEdit = { editing = it })
                    }
                }
            }

            item {
                SectionHeader("颜色") {
                    config.updateColorMode(defaults.colorMode)
                    config.updateSingleColor(defaults.singleColor)
                    config.updateFlowSpeed(defaults.flowSpeed)
                }
                CardBlock {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                        Segmented(
                            options = ColorMode.entries.map { it.label },
                            selectedIndex = config.colorMode.ordinal,
                            onSelect = { config.updateColorMode(ColorMode.entries[it]) },
                        )
                    }
                    when (config.colorMode) {
                        ColorMode.SINGLE -> {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PresetColors.forEach { color ->
                                        val selected = color == config.singleColor
                                        Box(
                                            Modifier
                                                .size(30.dp)
                                                .clip(CircleShape)
                                                .background(Color(color))
                                                .then(
                                                    if (selected) {
                                                        Modifier.border(2.dp, MiuixTheme.colorScheme.primary, CircleShape)
                                                    } else {
                                                        Modifier
                                                    },
                                                )
                                                .clickable { config.updateSingleColor(color) },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                ColorPicker(
                                    color = Color(config.singleColor),
                                    onColorChanged = { config.updateSingleColor(it.toArgb()) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        ColorMode.RAINBOW, ColorMode.GRADIENT -> {
                            ParamSlider(
                                spec = ParamSpec(
                                    "流速",
                                    config.flowSpeed,
                                    0.25f..3f,
                                    0.05f,
                                    "×",
                                    2,
                                    defaults.flowSpeed,
                                ) { config.updateFlowSpeed(it) },
                                onEdit = { editing = it },
                            )
                            Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                                Text(
                                    if (config.colorMode == ColorMode.RAINBOW) {
                                        "整条灯带的色相随时间循环。"
                                    } else {
                                        "彩虹渐变沿灯形流动；轮廓与圆环会绕摄像头旋转。"
                                    },
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader("节奏") {
                    config.updateBreathStyle(defaults.breathStyle)
                    config.updateSpeed(defaults.speed)
                    config.updateDuration(8f)
                }
                CardBlock {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                        Segmented(
                            options = BreathStyle.entries.map { it.label },
                            selectedIndex = config.breathStyle.ordinal,
                            onSelect = { config.updateBreathStyle(BreathStyle.entries[it]) },
                        )
                    }
                    ParamSlider(
                        spec = ParamSpec(
                            "速度",
                            config.speed,
                            0.25f..3f,
                            0.05f,
                            "×",
                            2,
                            defaults.speed,
                        ) { config.updateSpeed(it) },
                        enabled = config.breathStyle != BreathStyle.STEADY,
                        onEdit = { editing = it },
                    )
                    ParamSlider(
                        spec = ParamSpec(
                            "持续时长",
                            config.duration,
                            3f..30f,
                            1f,
                            " 秒",
                            0,
                            8f,
                        ) { config.updateDuration(it) },
                        onEdit = { editing = it },
                    )
                }
            }
        }
    }

    editing?.let { spec ->
        NumericParamDialog(spec = spec, onDismiss = { editing = null })
    }
}

/** 旋转角度的直角吸附：距离 0/90/180/270/360 不超过 4° 时对齐到正角度。 */
private fun snapRightAngle(value: Float): Float {
    val nearest = (value / 90f).roundToInt() * 90f
    return if (abs(value - nearest) <= 4f) nearest.toFloat() else value
}

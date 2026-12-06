package com.rearaura.module.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.SliderPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlin.math.roundToInt

private const val BOUND_EPS = 1e-4f

/** 一条可调参数的完整描述：显示值已经换算成用户看到的单位（%、×、秒）。 */
data class ParamSpec(
    val label: String,
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val step: Float,
    val unit: String,
    val decimals: Int,
    val default: Float,
    /** 点按 −/+ 时的步长；旋转要跨过 90° 的吸附区，单独放大。 */
    val nudgeStep: Float = step,
    val onChange: (Float) -> Unit,
) {
    /**
     * 行内数值：默认按参数精度显示；自定义输入产生更细的小数时显示真实值，
     * 避免 35.5% 被四舍五入成 36% 后看起来像没生效。
     */
    fun display(v: Float = value): String {
        val base = "%.${decimals}f".format(v)
        val precise = fieldText(v)
        return (if (precise.length > base.length) precise else base) + unit
    }

    /** 自定义输入框的初值：保留真实小数，避免打开弹窗就被四舍五入后回写。 */
    fun fieldText(v: Float = value): String =
        "%.4f".format(v).trimEnd('0').trimEnd('.')

    /** 按步长微调：先对齐到步长网格，再夹到范围内。 */
    fun nudge(delta: Float) {
        val target = value + delta
        val snapped = (target / step).roundToInt() * step
        onChange(snapped.coerceIn(range.start, range.endInclusive))
    }
}

/**
 * 用 Miuix 原生 [SliderPreference] 呈现一条可调参数：
 * 左侧标题，右侧当前值，末尾箭头点击进入数值弹窗；值与默认值不同时出现「复位」。
 */
@Composable
fun ParamSlider(
    spec: ParamSpec,
    enabled: Boolean = true,
    onEdit: (ParamSpec) -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val canReset = enabled && spec.value != spec.default
    val canDecrease = enabled && spec.value > spec.range.start + BOUND_EPS
    val canIncrease = enabled && spec.value < spec.range.endInclusive - BOUND_EPS
    SliderPreference(
        value = spec.value,
        onValueChange = { raw ->
            val snapped = (raw / spec.step).roundToInt() * spec.step
            spec.onChange(snapped.coerceIn(spec.range.start, spec.range.endInclusive))
        },
        title = spec.label,
        // 数值两侧各放一个微调按钮：减号在左、加号在右。
        valueText = null,
        onClick = if (enabled) {{ onEdit(spec) }} else null,
        endActions = {
            if (enabled) {
                NudgeButton("−", canDecrease) { spec.nudge(-spec.nudgeStep) }
            }
            Text(
                text = spec.display(),
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = if (enabled) scheme.onSurfaceVariantActions else scheme.disabledOnSecondaryVariant,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .padding(horizontal = 6.dp),
            )
            if (enabled) {
                NudgeButton("+", canIncrease) { spec.nudge(spec.nudgeStep) }
            }
            // 复位槽位始终占位：否则数值一改、文字出现，整行会左移，微调按钮从手指下面跑掉。
            Text(
                "复位",
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = if (canReset) scheme.onSurfaceVariantSummary else Color.Transparent,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .clickable { if (canReset) spec.onChange(spec.default) }
                    .padding(horizontal = 10.dp),
            )
        },
        valueRange = spec.range,
        enabled = enabled,
    )
}

/** 数值两侧的微调按钮：点一次走一个步长，到边界后置灰。 */
@Composable
private fun RowScope.NudgeButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .align(Alignment.CenterVertically)
            .padding(start = 6.dp)
            .size(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) scheme.tertiaryContainer else scheme.secondaryContainer)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 17.sp,
            color = if (enabled) scheme.onTertiaryContainer else scheme.disabledOnSurface,
        )
    }
}

/** 点击数值后的精确输入弹窗（Miuix WindowDialog）。 */
@Composable
fun NumericParamDialog(spec: ParamSpec, onDismiss: () -> Unit) {
    var text by remember(spec) {
        mutableStateOf(spec.fieldText())
    }
    var error by remember(spec) { mutableStateOf(false) }

    WindowDialog(
        show = true,
        title = "输入${spec.label}",
        summary = "范围 ${spec.display(spec.range.start)} ~ ${spec.display(spec.range.endInclusive)}",
        onDismissRequest = onDismiss,
    ) {
        Column {
            TextField(
                value = text,
                onValueChange = {
                    // 中文输入法会把小数点打成全角「。」，这里统一成半角，保证小数能解析。
                    text = it.replace('。', '.').replace('，', '.').replace(',', '.')
                    error = false
                },
                label = "数值",
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            if (error) {
                Spacer(Modifier.height(6.dp))
                Text("请输入范围内的数字", fontSize = 12.sp, color = MiuixTheme.colorScheme.error)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    text = "恢复默认",
                    onClick = {
                        spec.onChange(spec.default)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "确定",
                    onClick = {
                        val v = text.trim().toFloatOrNull()
                        if (v == null) {
                            error = true
                        } else {
                            spec.onChange(v.coerceIn(spec.range.start, spec.range.endInclusive))
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

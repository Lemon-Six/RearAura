// Adapted from Kyant0/AndroidLiquidGlass (Apache 2.0) via SuperLiquid / compose-miuix-ui.
package com.rearaura.module.ui.liquid

import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.colorControls

/** 液态玻璃的鲜亮感：提高背景饱和度，让透过玻璃的颜色更饱满。 */
fun BackdropEffectScope.vibrancy() {
    colorControls(
        brightness = 0f,
        contrast = 1f,
        saturation = 1.5f,
    )
}

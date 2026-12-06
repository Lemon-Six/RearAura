# 背屏灵光 · RearAura

小米 17 Pro / 17 Pro Max（`popsicle`）背屏呼吸灯 LSPosed 模块。

来消息时，背屏围绕摄像头亮起呼吸灯。灯形、大小、位置、颜色、节奏都能调；模块内预览与真机使用同一套几何和渲染引擎，所见即所得。

- 灯形：轮廓 / 双环 / 单环 / 线条（0°–180° 可旋转）/ 轮廓线（圆角可调）/ 波纹扩散 / 点阵跑马灯 / 深渊镜
- 颜色：单色（取色器 + 预设色板）/ 彩虹循环 / 流光渐变
- 节奏：呼吸 / 闪烁 / 常亮；速度、持续时长可调
- 大小、粗细、水平/垂直位置、辉光强度均可调
- 应用白名单：为空 = 所有应用触发
- 界面：三主题（跟随系统 / 浅色 / 深色）+ Monet 动态取色与强调色
- 首页：渐变激活状态卡（状态圆标 + 「全部就绪」标识），一眼看出缺哪条通道
- 灯效：预览置顶、测试键紧贴预览下沿；每个参数可单项复位，点数值可弹窗精确输入
- 底栏：普通 / 悬浮两种样式可切换
- 底部导航：首页 / 灯效 / 设置

## 预览

| 首页 | 灯效 | 设置 |
| :---: | :---: | :---: |
| ![首页](docs/screenshots/home.png) | ![灯效](docs/screenshots/effect.png) | ![设置](docs/screenshots/settings.png) |

<p align="center">
  <img src="docs/screenshots/rear-shell.jpg" width="45%" alt="背屏带壳截屏">
  <img src="docs/screenshots/rear-preview.gif" width="45%" alt="背屏呼吸灯动画">
</p>

<p align="center">
  <img src="docs/screenshots/rear-preview-depth.gif" width="45%" alt="深渊镜带壳动画">
</p>

## 技术链路

```
NotificationListenerService（模块 App）
        │ 显式广播（带完整配置 JSON）
        ▼
com.xiaomi.subscreencenter 进程（LSPosed 注入）
        │ 读取配置 → 白名单/去重
        ▼
RearWake：向 display 1 注入 KEYCODE_WAKEUP + 背屏专属 WakeLock
        ▼
SubScreenLauncher.onResume → 把 LightView 注入 decorView
        │ （拿不到桌面时，兜底向 display 1 加透明 overlay）
        ▼
LightRenderer：与 App 内预览完全相同的绘制代码
```

- 不做轮询：配置随触发广播一起下发，Hook 只在触发时读一次 Provider。
- 预览固定 976×596，几何按真机摄像头 cutout 自动校准，失败回退到 popsicle 标定值。
- 渲染只用 Canvas 图元 + 渐变，不依赖 `BlurMaskFilter`，硬件画布上也有稳定辉光。

## 构建

环境：JDK 21、Android SDK 37、Gradle 9.4.1（Wrapper 自动下载）。

```powershell
.\gradlew.bat :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

依赖组合：AGP 9.1.0 / Kotlin 2.4.20 / Xposed API 102 / Compose；完整依赖与版本见 `app/build.gradle.kts`。

## 安装与激活

1. 安装 debug APK。
2. 打开 LSPosed → 模块 → 启用「背屏灵光」。
3. 作用域勾选 **副屏中心（com.xiaomi.subscreencenter）**。
4. 重启手机，或强行停止「副屏中心」让 Hook 重新加载。
5. 打开「背屏灵光」→ 首页三盏状态灯应全部就绪：
   - 背屏渲染通道（LSPosed + 作用域）
   - 消息触发（通知使用权，点「去授权」）
   - 背屏（display 1 · 976 × 596）
6. 去「灯效」页调参数，点「测试呼吸灯」，背屏应亮起呼吸灯。

## 自测清单

| 场景 | 预期 |
|---|---|
| 背屏已点亮、停在背屏桌面 | 来消息后立刻出现呼吸灯 |
| 背屏熄灭、主屏亮着 | 注入唤醒后亮起（受 MIUI 背屏策略影响，见下） |
| 背屏熄灭、主屏熄灭 | 正常亮起 |
| 连续来多条消息 | 同一应用 2.5 秒内去重，不同应用重新计时 |
| 白名单为空 | 所有应用触发 |
| 白名单非空 | 仅白名单应用触发 |
| 点「停止」 | 立即移除呼吸灯并释放亮屏锁 |
| 调参数 | 预览实时变化，下次触发使用新参数 |
| 切换三主题 | 仅模块界面变化，不影响背屏灯效 |

日志：`adb logcat -s RearAura`

## 已知限制

- 当前只对 **popsicle（小米 17 Pro / 17 Pro Max）** 做了几何标定，其它机型靠 cutout 推导。
- 主屏亮着时，MIUI 的“背屏保护”策略可能压住背屏点亮。模块已经做 WAKEUP 注入重试 + 背屏专属 WakeLock；若个别系统版本仍不亮，需要结合 `RearAura` 日志继续定位。
- Hook 依赖 `com.xiaomi.subscreencenter.SubScreenLauncher` 与 `SubScreenCenterApp` 两个类名。系统大版本升级后若结构变化，需要重新核对（当前验证版本 HyperOS 4.0.6.0.XPBCNXM）。
- 唯一随版本漂移的混淆类（通知 Runnable，当前 `k2.l`）由 `HookTargets` 定位：先用已知名 + 构造签名校验，失效时按 `<init>(?, int, String, String, Bundle)` 在宿主 dex 里扫描；debug 构建会在进程启动时打一条自检日志。
- 背屏中心进程未运行时，广播无法送达（该进程通常常驻）。
- 竖屏/旋转场景未适配，背屏固定按 976×596 横向布局。

## 许可证

本项目以 **GPL-3.0** 发布，见 [LICENSE](LICENSE)。第三方组件、参考项目与各自许可证见 [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)。

本项目为独立第三方工具，与小米官方无关。

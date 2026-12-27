<div align="center">

# Sensu · 感知细微

**用大白话读手机传感器**
**Phone sensors, explained in plain language.**

车速 · 加速度 · 温度 · 海拔 · 光照 · 接近 · 方向
Speed · Acceleration · Temperature · Altitude · Light · Proximity · Direction

[![Build APK](https://github.com/caodax/Sensu/actions/workflows/build-apk.yml/badge.svg)](https://github.com/caodax/Sensu/actions/workflows/build-apk.yml)
[![Release](https://img.shields.io/badge/APK-v1.7-5865F2)](https://github.com/caodax/Sensu/releases/latest)
![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)

**⬇️ 下载安装包 · Download APK → [Releases · Latest](https://github.com/caodax/Sensu/releases/latest)**

*Kotlin + Jetpack Compose 单文件实现 · 无广告 · 无追踪 · 不联网*
*Single-file Kotlin + Jetpack Compose. No ads. No tracking. Works offline.*

</div>

---

**Sensu** 把手机传感器读出的原始数字换算成普通人能看懂的单位，实时显示在屏幕上。深色/浅色/跟随系统与 4 套主题色真正联动，无卡片、无阴影、无渐变、无发光、无装饰动效；数值直接跳变不补间。支持中文与英文（跟随系统语言）。

**Sensu** converts raw sensor readings into plain, human-friendly units and shows them live on screen. Dark / light / system theme with 4 accent colors, no cards, no shadows, no gradients, no decorative animation — values jump instantly, no tweening. Chinese & English out of the box.

## ✨ 功能特性 · Features

| 中文 | English |
| --- | --- |
| 🚗 车速（GPS `Location.speed × 3.6`，绝不用加速度积分冒充） | 🚗 Speed from GPS `Location.speed × 3.6` — never faked from accelerometer |
| 📈 加速度：合加速度 + 扣重力净加速度，注明「非真实车速」 | 📈 Acceleration: magnitude & gravity-removed net value, clearly labeled as an estimate |
| 🌡️ 温度：仅 `TYPE_AMBIENT_TEMPERATURE`，注明仅供参考 | 🌡️ Temperature: `TYPE_AMBIENT_TEMPERATURE` only, clearly marked as indicative |
| ⛰️ 海拔：气压 hPa 换算 + 一键归零（持久化） | ⛰️ Altitude from barometric pressure + one-tap zeroing (persisted) |
| ☀️ 光照 lx · 📱 接近 贴近/远离 + cm · 🧭 方向 汉字方位 + 偏角 | ☀️ Light (lx) · 📱 Proximity (Near/Far + cm) · 🧭 Direction (cardinal + bearing) |
| 🎨 深色/浅色/跟随系统 + 紫蓝/青绿/暖橙/石墨灰 4 套主题色（Android 12+ 动态取色叠加） | 🎨 Dark/light/system + 4 accent palettes (dynamic color on Android 12+) |
| ⏯️ 暂停/继续、单位切换 km/h↔m/s、°C↔°F、m↔ft | ⏯️ Pause/resume, unit switching km/h↔m/s, °C↔°F, m↔ft |
| 🔍 详情浮层：原始读数、换算公式、精度与限制说明 | 🔍 Detail sheet: raw readings, formulas, accuracy & limitations |
| 📈 入口选择 → 单页渲染：10 个传感器/参数入口（车速、加速度、温度、海拔、光照、接近、方向、磁力计、气压、GPS 原始），点哪项只组合该页的 1~4 张独立图；每图带 X 轴时间 (秒) 刻度与 Y 轴专属单位刻度、独立 min/max+12% 自适应、5×5 网格与 2.5dp 折线 | 📈 Pick a sensor → render only that page: 10 entries (speed, accel, temp, altitude, light, proximity, direction, magnetometer, pressure, GPS raw), each page composes only its own 1–4 charts with time (s) / own Y-unit ticks, independent min/max+12% auto-scale, 5×5 grid and 2.5dp line |
| ⏱ 10/30/60/120 s 时间窗口 + 实验计时 + 88dp 大圆暂停按钮：暂停冻结采样、恢复继续 | ⏱ 10/30/60/120 s time window + experiment timer + 88dp round pause button: pause freezes sampling, resume continues |
| 💾 会话保存与回看：CSV 写入应用私有 filesDir，「已保存记录」可打开回看或删除，无需额外权限 | 💾 Session save & replay: CSV into app-private filesDir, saved sessions can be reopened or deleted, no extra permissions |
| 🔢 右上角「已记录 N 点」与每图采样点数同源，等于真实采样数 | 🔢 Header recorded count and per-chart sample counts share the same source of truth |
| ⏱️ 实验计时、开始/暂停/重置、记录并导出 CSV | ⏱️ Session timer, start/pause/reset, record & export CSV |
| 🌐 中英双语 · 传感器缺失优雅降级「不支持」 | 🌐 Bilingual UI · graceful "Not supported" when hardware is missing |

## 🚀 快速开始 · Getting Started

1. 从 [Releases](https://github.com/caodax/Sensu/releases/latest) 下载 `Sensu-debug.apk`。
   Download `Sensu-debug.apk` from [Releases](https://github.com/caodax/Sensu/releases/latest).
2. 传到手机并点开安装（允许「安装未知来源应用」）。
   Copy it to your phone and tap to install (allow "install unknown apps").
3. 首次打开允许定位权限，即可显示 GPS 车速；拒绝也不影响其余 6 项。
   Grant location permission on first launch for GPS speed — the other 6 readouts work without it.

> 也可以在 **Actions** 页面手动运行 `Build APK` 工作流，云端自动编译出 APK。
> You can also run the **Build APK** workflow manually from the **Actions** tab to build in the cloud.

## 🧱 技术栈 · Tech

Kotlin 2.0 · Jetpack Compose（单文件 `MainActivity.kt`，含 `@Preview`）· Material 3 · minSdk 26 / targetSdk 35 · 仅 AndroidX 与 Compose 官方依赖，无第三方 SDK。

Kotlin 2.0 · Jetpack Compose (single-file `MainActivity.kt` with `@Preview`) · Material 3 · minSdk 26 / targetSdk 35 · AndroidX + Compose only, zero third-party SDKs.

## ⚠️ 已知限制 · Known Limitations

1. 加速度不能直接得到车速：只用 GPS 的 `Location.speed × 3.6`，绝不拿加速度积分冒充。
   Acceleration alone can't yield speed — GPS only, no dead-reckoning fake numbers.
2. 手机温度不等于室温：只用 `TYPE_AMBIENT_TEMPERATURE`，不用电池温度冒充，且注明仅供参考。
   Phone temperature ≠ room temperature: ambient sensor only, never battery temperature.
3. 气压海拔受天气影响：按标准海平面气压 1013.25 hPa 估算，误差可达数米。
   Barometric altitude is weather-sensitive: estimated against 1013.25 hPa, errors of several meters.
4. 部分机型缺某些传感器：缺失项显示「不支持」，不崩溃不留白。
   Some devices lack sensors: missing readouts show "Not supported" — no crashes, no blanks.
5. 后台不采集：暂停、锁屏或切到后台立即注销传感器与定位监听，不记录导出任何数据。
   No background collection: listeners are unregistered on pause/screen-off; nothing is stored or exported.
6. 动态取色需 Android 12+：API 31+ 在动态取色基础上应用所选主题色角色，低版本回退静态配色。
   Dynamic color needs Android 12+: below API 31 the app falls back to static palettes.
7. GPS 需要可见天空；方向读数受磁铁与金属干扰，需远离干扰或画「8」字校准。
   GPS needs a clear sky; the compass is disturbed by magnets/metal — calibrate with a figure-eight.

## 🛠️ 本地构建 · Build

```bash
./gradlew assembleDebug
# 产物 · Output: app/build/outputs/apk/debug/app-debug.apk
```

## 📄 许可 · License

仅供学习交流使用 · For learning and personal use.

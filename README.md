# Sensu · 感知细微

给好奇手机里那些传感器到底在测什么的人：打开就显示车速、加速度、海拔、光照和方向，全是大白话单位，不联网也不追踪。

<!-- 截图占位：如需展示，把主界面截图存为 screenshot.png 放仓库根目录，再取消下一行注释 -->
<!-- ![Sensu 主界面](screenshot.png) -->

## English

**Who it's for** — Anyone who wants to know what their phone's sensors actually measure, in units a human can read instead of raw numbers.

**Input → output** — Walk or drive with the app open: speed comes from GPS (km/h), acceleration shows the combined value plus the net value with gravity removed, altitude is converted from barometric pressure with a one-tap zero, and light (lx), proximity ("near/far" with cm) and compass direction fill the rest. Ten readings in all, each with its own chart, time window of 10/30/60/120 s, pause button, unit switching (km/h↔m/s, °C↔°F, m↔ft) and CSV export of a session.

**Install** — Download `Sensu-debug.apk` (Android 8.0+) from [Releases](https://github.com/caodax/Sensu/releases/latest), copy it to the phone and install; allow location only if you want GPS speed.

**Who it fits** — 1) Drivers and cyclists checking real speed and altitude; 2) Teachers and parents showing physics quantities as they happen; 3) People who refuse apps that quietly phone home.

## 中文说明

**给谁用** —— 好奇手机里那些传感器到底在测什么的人。Sensu 不摆原始读数，直接换算成能看懂的单位。

**输入 → 输出** —— 打开 App 走路或开车：车速来自 GPS（km/h），加速度给出合力值与扣掉重力后的净值，海拔由气压换算并可一键归零，再加光照 lx、接近「贴近/远离 + 厘米」和汉字方位。共 10 项读数，每项一张曲线图，可选 10/30/60/120 秒时间窗，能暂停、切换单位（km/h↔m/s、°C↔°F、m↔ft），一次观察可存成 CSV 导出回看。

**安装** —— 从 [Releases](https://github.com/caodax/Sensu/releases/latest) 下载 `Sensu-debug.apk`（Android 8.0 及以上）传到手机点开安装；只有想看 GPS 车速时才需要定位权限，拒绝也不影响其余读数。

**适合这几类人** —— ① 开车、骑车想核对车速和海拔的人；② 想让孩子直观看到物理量的老师与家长；③ 不愿意用会偷偷联网的 App 的人。

**几句实话** —— 车速只用 GPS 测速，绝不拿加速度积分冒充；温度只取环境温度传感器并注明仅供参考，不用电池温度顶替；气压换算的海拔受天气影响，误差可能达数米；手机缺某个传感器时该项显示「不支持」，不崩溃也不留白；暂停、锁屏或切后台立即停止采集，不记录导出任何数据。

**隐私** —— 无广告、无追踪、无第三方统计，应用不联网。

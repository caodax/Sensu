package com.sensu.app

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import kotlin.math.max
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.sqrt

/**
 * 顶层唯一主题状态持有者：持有 ThemeMode 与主题色 seed 索引，
 * 以 SharedPreferences 持久化（key 固定 theme_mode / theme_seed），修改立即触发 Compose 重组。
 */
private class ThemeStateHolder(context: Context) {
    private val prefs = context.getSharedPreferences("sensor_readout_static", Context.MODE_PRIVATE)

    var themeMode by mutableStateOf(
        when (prefs.getString("theme_mode", "DARK")) {
            "FOLLOW_SYSTEM" -> ThemeMode.FOLLOW_SYSTEM
            "LIGHT" -> ThemeMode.LIGHT
            else -> ThemeMode.DARK
        }
    )
        private set

    var seedIndex by mutableIntStateOf(prefs.getInt("theme_seed", 0))
        private set

    fun updateThemeMode(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString("theme_mode", mode.name).apply()
    }

    fun updateSeedIndex(index: Int) {
        seedIndex = index
        prefs.edit().putInt("theme_seed", index).apply()
    }
}

/** 单项静态读数 */
data class StaticMetric(
    val value: String,
    val unit: String,
    val label: String,
    val raw: String,
    val iconRes: Int
)

/** 整页静态读数快照：数值变化直接跳变，不补间 */
data class StaticReadout(
    val speed: StaticMetric = StaticMetric("0.0", "km/h", "车速", "原始 0.00 m/s", R.drawable.ic_speed),
    val speedCaption: String = "GPS 定位 · 精度 ±0.5 m/s · 量程 0–180 km/h",
    val speedProgress: Float = 0f,
    val complications: List<StaticMetric> = emptyList(),
    val compassAzimuth: Float = 0f,
    val rawChannels: Map<String, Float> = emptyMap()
)

/**
 * 应用入口：只做崩溃捕获，不初始化任何第三方库，onCreate 不抛异常。
 * 崩溃时把完整堆栈写入应用私有外部目录的 crash.txt；下次启动全屏显示。
 */
class SensorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val dir = getExternalFilesDir(null) ?: filesDir
                File(dir, "crash.txt").writeText(
                    "时间：${Date()}\n线程：${thread.name}\n\n${sw.toString()}"
                )
            } catch (_: Throwable) {
                // 捕获逻辑失败也不改变原有崩溃行为
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}

/**
 * 唯一 Activity：Kotlin + Jetpack Compose 单文件静态实现。
 * 无动画 API、无涟漪（interactionSource = null, indication = null）、无页面转场；
 * 完整保留 Compose 传递依赖，传感器照常采样，数值直接跳变。
 */
class MainActivity : ComponentActivity() {

    private lateinit var sensorManager: SensorManager
    private lateinit var locationManager: LocationManager

    private var accelSensor: Sensor? = null
    private var tempSensor: Sensor? = null
    private var pressureSensor: Sensor? = null
    private var lightSensor: Sensor? = null
    private var proximitySensor: Sensor? = null
    private var magneticSensor: Sensor? = null

    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)
    private var hasAccelSample = false
    private var hasMagSample = false

    private var accelMagnitude: Float? = null
    private var accelNet: Float? = null
    private var ambientTempC: Float? = null
    private var pressureHpa: Float? = null
    private var altitudeMeters: Float? = null
    private var lightLux: Float? = null
    private var proximityCm: Float? = null
    private var proximityMaxRange = 5f
    private var azimuthDeg: Float? = null
    private var speedMs: Float? = null

    // phyphox 式原始分量通道
    private var accelX: Float? = null
    private var accelY: Float? = null
    private var accelZ: Float? = null
    private var magX: Float? = null
    private var magY: Float? = null
    private var magZ: Float? = null

    private var isPaused by mutableStateOf(false)
    private var permissionGranted by mutableStateOf(false)
    private var permissionRequested = false
    private var isMetric by mutableStateOf(true)
    private var altitudeBase: Float? = null
    private var readout by mutableStateOf(StaticReadout())
    private var crashText by mutableStateOf<String?>(null)

    private var lastRenderMs = 0L

    private val prefs by lazy { getSharedPreferences("sensor_readout_static", MODE_PRIVATE) }

    private val requestLocationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (granted && !isPaused) startSampling()
        refreshReadout()
    }

    private var pendingCsv = ""

    private val exportCsvLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(pendingCsv.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, R.string.graph_exported, Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            Toast.makeText(this, "导出失败 / Export failed", Toast.LENGTH_SHORT).show()
        }
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (isPaused) return
            val v = event.values
            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    if (v.size < 3) return
                    System.arraycopy(v, 0, accelValues, 0, 3)
                    hasAccelSample = true
                    val mag = sqrt(
                        accelValues[0].toDouble() * accelValues[0] +
                            accelValues[1].toDouble() * accelValues[1] +
                            accelValues[2].toDouble() * accelValues[2]
                    ).toFloat()
                    accelMagnitude = mag
                    accelNet = abs(mag - 9.80665f)
                    accelX = accelValues[0]; accelY = accelValues[1]; accelZ = accelValues[2]
                }
                Sensor.TYPE_AMBIENT_TEMPERATURE -> ambientTempC = v.firstOrNull()
                Sensor.TYPE_PRESSURE -> {
                    val p = v.firstOrNull() ?: return
                    pressureHpa = p
                    altitudeMeters = SensorManager.getAltitude(1013.25f, p)
                }
                Sensor.TYPE_LIGHT -> lightLux = v.firstOrNull()
                Sensor.TYPE_PROXIMITY -> proximityCm = v.firstOrNull()
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    if (v.size < 3) return
                    System.arraycopy(v, 0, magValues, 0, 3)
                    hasMagSample = true
                    magX = magValues[0]; magY = magValues[1]; magZ = magValues[2]
                }
            }
            // 仅做事件节流省电；UI 状态直接替换、无补间动画
            val now = SystemClock.elapsedRealtime()
            if (now - lastRenderMs >= 120L) {
                lastRenderMs = now
                refreshReadout()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
            // 静态页面允许空实现
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (isPaused || !permissionGranted) return
            speedMs = if (location.hasSpeed()) location.speed.coerceAtLeast(0f) else null
            refreshReadout()
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

        override fun onProviderEnabled(provider: String) {}

        override fun onProviderDisabled(provider: String) {
            speedMs = null
            refreshReadout()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        crashText = readCrashText()
        isMetric = prefs.getBoolean("unit_metric", true)
        altitudeBase = if (prefs.contains("altitude_base_m")) prefs.getFloat("altitude_base_m", 0f) else null
        permissionGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        try {
            sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            tempSensor = sensorManager.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE)
            pressureSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
            lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
            proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
            magneticSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            proximityMaxRange = proximitySensor?.maximumRange?.takeIf { it > 0f } ?: 5f
        } catch (_: Throwable) {
            // 传感器框架不可用时不崩溃，全部读数显示「本机不支持」
        }

        refreshReadout()
        setContent {
            // 整棵树只包一层 MaterialTheme，颜色方案由顶层 ThemeStateHolder 实时驱动
            val themeHolder = remember { ThemeStateHolder(this@MainActivity) }
            val scheme = appColorScheme(themeHolder.themeMode, themeHolder.seedIndex)
            MaterialTheme(colorScheme = scheme, typography = Typography()) {
                val crash = crashText
                if (crash != null) {
                    CrashScreen(crash = crash, onClear = {
                        clearCrashText()
                        crashText = null
                    })
                } else {
                    SensorReadoutStaticScreen(
                        readout = readout,
                        isPaused = isPaused,
                        themeHolder = themeHolder,
                        onTogglePause = { togglePause() },
                        onToggleUnit = { toggleUnit() },
                        onToggleZero = { toggleAltitudeZero() },
                        onExportCsv = { csv ->
                            pendingCsv = csv
                            exportCsvLauncher.launch("sensu-records.csv")
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isPaused) startSampling()
        // 首次启动不在 onCreate 请求权限；在 onResume 安全发起
        if (!permissionGranted && !permissionRequested) {
            permissionRequested = true
            try {
                requestLocationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            } catch (_: Throwable) {
                permissionGranted = false
                refreshReadout()
            }
        }
    }

    override fun onPause() {
        stopSampling()
        super.onPause()
    }

    private fun startSampling() {
        if (!::sensorManager.isInitialized) return
        accelSensor?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        tempSensor?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        pressureSensor?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        lightSensor?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        proximitySensor?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        magneticSensor?.let { sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_UI) }
        if (!permissionGranted || !::locationManager.isInitialized) return
        try {
            if (locationManager.getProvider(LocationManager.GPS_PROVIDER) == null) return
            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.ACCESS_FINE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) return
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, 120L, 0f, locationListener
            )
        } catch (_: SecurityException) {
            permissionGranted = false
            refreshReadout()
        }
    }

    private fun stopSampling() {
        if (::sensorManager.isInitialized) {
            sensorManager.unregisterListener(sensorListener)
        }
        if (permissionGranted && ::locationManager.isInitialized) {
            try {
                locationManager.removeUpdates(locationListener)
            } catch (_: SecurityException) {
                // 忽略权限已撤销的情况
            }
        }
    }

    private fun togglePause() {
        isPaused = !isPaused
        if (isPaused) stopSampling() else startSampling()
    }

    private fun toggleUnit() {
        isMetric = !isMetric
        prefs.edit().putBoolean("unit_metric", isMetric).apply()
        refreshReadout()
    }

    private fun toggleAltitudeZero() {
        val base = altitudeBase
        if (base != null) {
            altitudeBase = null
            prefs.edit().remove("altitude_base_m").apply()
            Toast.makeText(this, "已取消海拔归零", Toast.LENGTH_SHORT).show()
        } else {
            val alt = altitudeMeters
            if (alt == null) {
                Toast.makeText(this, "当前没有气压读数，无法设置归零基准", Toast.LENGTH_SHORT).show()
                return
            }
            altitudeBase = alt
            prefs.edit().putFloat("altitude_base_m", alt).apply()
            Toast.makeText(this, "已把当前高度记为 0", Toast.LENGTH_SHORT).show()
        }
        refreshReadout()
    }

    /** 根据最新原始值一次性计算全部显示文本，直接替换 UI 状态 */
    private fun refreshReadout() {
        val metric = isMetric

        val speedValue: String
        val speedUnit: String
        val speedRaw: String
        var speedNumber = 0f
        when {
            !permissionGranted -> {
                speedValue = "需定位权限"; speedUnit = ""; speedRaw = "需定位权限"
            }
            speedMs == null -> {
                speedValue = if (::locationManager.isInitialized &&
                    locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                ) "等待 GPS" else "无 GPS 信号"
                speedUnit = ""; speedRaw = speedValue
            }
            else -> {
                val v = if (metric) speedMs!! * 3.6f else speedMs!!
                speedNumber = v
                speedValue = fmt(v, 1)
                speedUnit = if (metric) "km/h" else "m/s"
                speedRaw = fmt(speedMs!!, 2) + " m/s"
            }
        }
        val speedCaption = "GPS 定位 · 精度 ±0.5 m/s · 量程 " +
            if (metric) "0–180 km/h" else "0–50 m/s"

        val accel = if (accelSensor == null || accelMagnitude == null || accelNet == null) {
            StaticMetric("本机不支持", "", "加速度 · 由加速度估算，非真实车速", "本机不支持", R.drawable.ic_accel)
        } else {
            val mag = accelMagnitude!!
            val net = accelNet!!
            val delta = net * 3.6f
            StaticMetric(
                value = fmt(if (metric) delta else net, 2),
                unit = if (metric) "km/h/s" else "m/s²",
                label = "加速度 · 由加速度估算，非真实车速",
                raw = "合 ${fmt(mag, 2)} m/s² · 净 ${fmt(net, 2)} m/s² · 每秒速度变化约 ${fmt(delta, 1)} km/h/s",
                iconRes = R.drawable.ic_accel
            )
        }

        val temp = if (tempSensor == null || ambientTempC == null) {
            StaticMetric("本机不支持环境温度", "", "温度 · 手机附近温度，仅供参考", "本机不支持环境温度", R.drawable.ic_temperature)
        } else {
            val c = ambientTempC!!
            StaticMetric(
                value = fmt(if (metric) c else c * 9f / 5f + 32f, 1),
                unit = if (metric) "°C" else "°F",
                label = "温度 · 手机附近温度，仅供参考",
                raw = "原始 ${fmt(c, 1)} °C",
                iconRes = R.drawable.ic_temperature
            )
        }

        val altitude = if (pressureSensor == null || pressureHpa == null || altitudeMeters == null) {
            StaticMetric("本机不支持气压", "", "海拔 · 受天气影响，误差可达数米", "本机不支持气压", R.drawable.ic_altitude)
        } else {
            val base = altitudeBase
            val meters = altitudeMeters!! - (base ?: 0f)
            val shown = meters * if (metric) 1f else 3.28084f
            val sign = if (base != null && shown >= 0f) "+" else ""
            StaticMetric(
                value = sign + fmt(shown, 1),
                unit = if (metric) "m" else "ft",
                label = if (base != null) "相对高度 · 已归零" else "海拔 · 受天气影响，误差可达数米",
                raw = "相对海平面估算 · 原始气压 ${fmt(pressureHpa!!, 1)} hPa" +
                    if (base != null) " · 已归零" else "",
                iconRes = R.drawable.ic_altitude
            )
        }

        val light = if (lightSensor == null || lightLux == null) {
            StaticMetric("本机不支持光照", "", "光照", "本机不支持光照", R.drawable.ic_light)
        } else {
            StaticMetric(fmt(lightLux!!, 1), "lx", "光照", "原始 ${fmt(lightLux!!, 1)} lx", R.drawable.ic_light)
        }

        val proximity = if (proximitySensor == null || proximityCm == null) {
            StaticMetric("本机不支持接近", "", "接近", "本机不支持接近", R.drawable.ic_proximity)
        } else {
            val near = proximityCm!! < proximityMaxRange - 0.01f
            StaticMetric(
                value = if (near) "贴近" else "远离",
                unit = "",
                label = "接近",
                raw = "原始 ${fmt(proximityCm!!, 1)} cm",
                iconRes = R.drawable.ic_proximity
            )
        }

        computeAzimuth()
        val az = azimuthDeg
        val direction = if (magneticSensor == null || accelSensor == null || az == null) {
            StaticMetric("本机不支持方向", "", "方向 · 远离磁铁使用", "本机不支持方向", R.drawable.ic_compass)
        } else {
            StaticMetric(
                value = compassName(az),
                unit = bearingText(az),
                label = "方向 · 远离磁铁使用",
                raw = "原始方位角 ${fmt(az, 1)}°",
                iconRes = R.drawable.ic_compass
            )
        }

        readout = StaticReadout(
            speed = StaticMetric(speedValue, speedUnit, "车速", speedRaw, R.drawable.ic_speed),
            speedCaption = speedCaption,
            speedProgress = (speedNumber / if (metric) 180f else 50f).coerceIn(0f, 1f),
            complications = listOf(accel, temp, altitude, light, proximity, direction),
            compassAzimuth = az ?: 0f,
            rawChannels = buildMap {
                accelX?.let { put("accel_x", it) }
                accelY?.let { put("accel_y", it) }
                accelZ?.let { put("accel_z", it) }
                magX?.let { put("mag_x", it) }
                magY?.let { put("mag_y", it) }
                magZ?.let { put("mag_z", it) }
                pressureHpa?.let { put("pressure_hpa", it) }
                speedMs?.let { put("gps_ms", it) }
            }
        )
    }

    private fun computeAzimuth() {
        if (magneticSensor == null || accelSensor == null) return
        if (!hasAccelSample || !hasMagSample) return
        if (accelValues.size < 3 || magValues.size < 3 ||
            rotationMatrix.size < 9 || orientation.size < 3
        ) return
        if (!SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) return
        SensorManager.getOrientation(rotationMatrix, orientation)
        var deg = Math.toDegrees(orientation[0].toDouble())
        if (deg < 0) deg += 360.0
        azimuthDeg = (deg % 360.0).toFloat()
    }

    private fun compassName(deg: Float): String {
        val names = arrayOf("北", "东北", "东", "东南", "南", "西南", "西", "西北")
        return names[((deg + 22.5) / 45.0).toInt() % 8]
    }

    private fun bearingText(deg: Float): String {
        val d = ((deg % 360) + 360) % 360
        val angle = { v: Float -> round(v).toInt().toString() + "°" }
        return when {
            d < 45 -> "北偏东 " + angle(d)
            d < 90 -> "东偏北 " + angle(90 - d)
            d < 135 -> "东偏南 " + angle(d - 90)
            d < 180 -> "南偏东 " + angle(180 - d)
            d < 225 -> "南偏西 " + angle(d - 180)
            d < 270 -> "西偏南 " + angle(270 - d)
            d < 315 -> "西偏北 " + angle(d - 270)
            else -> "北偏西 " + angle(360 - d)
        }
    }

    private fun fmt(value: Float, decimals: Int): String =
        String.format(java.util.Locale.US, "%.${decimals}f", value)

    private fun readCrashText(): String? = try {
        val dir = getExternalFilesDir(null) ?: filesDir
        val file = File(dir, "crash.txt")
        if (file.exists()) file.readText() else null
    } catch (_: Throwable) {
        null
    }

    private fun clearCrashText() {
        try {
            val dir = getExternalFilesDir(null) ?: filesDir
            File(dir, "crash.txt").delete()
        } catch (_: Throwable) {
        }
    }
}

/** 主题模式与主题色预设 */
private enum class ThemeMode { FOLLOW_SYSTEM, LIGHT, DARK }

private data class ThemeSeed(val nameRes: Int, val lightScheme: ColorScheme, val darkScheme: ColorScheme)

/** 4 套彼此差异明显的 M3 双色配色：primary / primaryContainer / secondary / tertiary 全部随 seed 变化 */
private val THEME_SEEDS = listOf(
    // 0 紫蓝：M3 官方深色基准紫（与实时数值页参照稿一致）
    ThemeSeed(
        R.string.tint_violet_blue,
        lightColorScheme(
            primary = Color(0xFF6750A4), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF21005D),
            secondary = Color(0xFF625B71), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE8DEF8), onSecondaryContainer = Color(0xFF1D192B),
            tertiary = Color(0xFF7D5260), tertiaryContainer = Color(0xFFFFD8E4),
            background = Color(0xFFFFFBFE), onBackground = Color(0xFF1C1B1F),
            surface = Color(0xFFFFFBFE), onSurface = Color(0xFF1C1B1F),
            surfaceContainer = Color(0xFFF3EFF5), surfaceContainerLow = Color(0xFFF7F2FA),
            surfaceContainerHigh = Color(0xFFECE6F0), surfaceContainerHighest = Color(0xFFE6E0E9),
            onSurfaceVariant = Color(0xFF49454F), outline = Color(0xFF79747E),
            outlineVariant = Color(0xFFCAC4D0)
        ),
        darkColorScheme(
            primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72),
            primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
            secondary = Color(0xFFCCC2DC), onSecondary = Color(0xFF332D41),
            secondaryContainer = Color(0xFF4A4458), onSecondaryContainer = Color(0xFFE8DEF8),
            tertiary = Color(0xFFEFB8C8), onTertiary = Color(0xFF492532),
            tertiaryContainer = Color(0xFF633B48), onTertiaryContainer = Color(0xFFFFD8E4),
            background = Color(0xFF131318), onBackground = Color(0xFFE6E0E9),
            surface = Color(0xFF131318), onSurface = Color(0xFFE6E0E9),
            surfaceContainerLowest = Color(0xFF0E0E13),
            surfaceContainerLow = Color(0xFF1D1B20),
            surfaceContainer = Color(0xFF211F26),
            surfaceContainerHigh = Color(0xFF2B2930),
            surfaceContainerHighest = Color(0xFF36343B),
            onSurfaceVariant = Color(0xFFCAC4D0), outline = Color(0xFF938F99),
            outlineVariant = Color(0xFF49454F)
        )
    ),
    // 1 青绿
    ThemeSeed(
        R.string.tint_teal,
        lightColorScheme(
            primary = Color(0xFF00796B), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFB2DFDB), onPrimaryContainer = Color(0xFF00261F),
            secondary = Color(0xFF3F6560), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFC8E8E3), onSecondaryContainer = Color(0xFF06201C),
            tertiary = Color(0xFF35617D), tertiaryContainer = Color(0xFFD0E8FF),
            background = Color(0xFFFFFFFF), onBackground = Color(0xFF1A1C1C),
            surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1A1C1C),
            surfaceContainer = Color(0xFFF1F6F5), surfaceContainerHighest = Color(0xFFE1EAE8),
            onSurfaceVariant = Color(0xFF3F4A48), outline = Color(0xFF6F7978)
        ),
        darkColorScheme(
            primary = Color(0xFF4DB6AC), onPrimary = Color(0xFF00332B),
            primaryContainer = Color(0xFF005046), onPrimaryContainer = Color(0xFFB2DFDB),
            secondary = Color(0xFFAAD0CA), onSecondary = Color(0xFF153631),
            secondaryContainer = Color(0xFF284A45), onSecondaryContainer = Color(0xFFC8E8E3),
            tertiary = Color(0xFF9DC6E4), tertiaryContainer = Color(0xFF1C425C),
            background = Color(0xFF141919), onBackground = Color(0xFFE1E4E4),
            surface = Color(0xFF141919), onSurface = Color(0xFFE1E4E4),
            surfaceContainer = Color(0xFF1E2A28), surfaceContainerHighest = Color(0xFF2A3835),
            onSurfaceVariant = Color(0xFFB4C4C1), outline = Color(0xFF879593)
        )
    ),
    // 2 暖橙
    ThemeSeed(
        R.string.tint_orange,
        lightColorScheme(
            primary = Color(0xFFC45000), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFFFDCC3), onPrimaryContainer = Color(0xFF2E1200),
            secondary = Color(0xFF765847), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFFFDCC8), onSecondaryContainer = Color(0xFF2B170C),
            tertiary = Color(0xFF665E2E), tertiaryContainer = Color(0xFFF1E4B5),
            background = Color(0xFFFFFFFF), onBackground = Color(0xFF1D1A19),
            surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1D1A19),
            surfaceContainer = Color(0xFFF9F2EE), surfaceContainerHighest = Color(0xFFEDE4DF),
            onSurfaceVariant = Color(0xFF52443D), outline = Color(0xFF85736B)
        ),
        darkColorScheme(
            primary = Color(0xFFFF8A4C), onPrimary = Color(0xFF2E1200),
            primaryContainer = Color(0xFF7A2F00), onPrimaryContainer = Color(0xFFFFDCC3),
            secondary = Color(0xFFE5BFA8), onSecondary = Color(0xFF422A1C),
            secondaryContainer = Color(0xFF5B3E2D), onSecondaryContainer = Color(0xFFFFDCC8),
            tertiary = Color(0xFFD4C48B), tertiaryContainer = Color(0xFF4A401B),
            background = Color(0xFF1B1614), onBackground = Color(0xFFECE2DC),
            surface = Color(0xFF1B1614), onSurface = Color(0xFFECE2DC),
            surfaceContainer = Color(0xFF28211D), surfaceContainerHighest = Color(0xFF362D27),
            onSurfaceVariant = Color(0xFFCBBAB0), outline = Color(0xFFA39085)
        )
    ),
    // 3 石墨灰
    ThemeSeed(
        R.string.tint_graphite,
        lightColorScheme(
            primary = Color(0xFF454A52), onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE0E3E8), onPrimaryContainer = Color(0xFF16191D),
            secondary = Color(0xFF535B64), onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFDDE2E8), onSecondaryContainer = Color(0xFF161B22),
            tertiary = Color(0xFF3F5C58), tertiaryContainer = Color(0xFFD1E8E2),
            background = Color(0xFFFFFFFF), onBackground = Color(0xFF1B1B1D),
            surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1B1B1D),
            surfaceContainer = Color(0xFFF2F3F5), surfaceContainerHighest = Color(0xFFE3E5E8),
            onSurfaceVariant = Color(0xFF45474C), outline = Color(0xFF76777C)
        ),
        darkColorScheme(
            primary = Color(0xFFA8ACB4), onPrimary = Color(0xFF1B1D21),
            primaryContainer = Color(0xFF42464E), onPrimaryContainer = Color(0xFFE0E3E8),
            secondary = Color(0xFFBFC6CF), onSecondary = Color(0xFF2A3037),
            secondaryContainer = Color(0xFF3D444D), onSecondaryContainer = Color(0xFFDDE2E8),
            tertiary = Color(0xFFA7C9C1), tertiaryContainer = Color(0xFF2B463F),
            background = Color(0xFF171819), onBackground = Color(0xFFE3E3E6),
            surface = Color(0xFF171819), onSurface = Color(0xFFE3E3E6),
            surfaceContainer = Color(0xFF222326), surfaceContainerHighest = Color(0xFF2D2E33),
            onSurfaceVariant = Color(0xFFB8B9BE), outline = Color(0xFF8E9096)
        )
    )
)

private const val PREFS_FILE = "sensor_readout_static"
private const val KEY_UNIT_METRIC = "unit_metric"
private const val KEY_REFRESH_RATE = "refresh_rate"
private const val KEY_ALTITUDE_BASE = "altitude_base_m"
private const val KEY_VISIBLE_PREFIX = "visible_"

/** 按主题模式与主题色构建真实 M3 colorScheme：FOLLOW_SYSTEM 用 isSystemInDarkTheme() */
@Composable
private fun appColorScheme(mode: ThemeMode, seedIndex: Int): ColorScheme {
    val context = LocalContext.current
    val isDark = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.FOLLOW_SYSTEM -> isSystemInDarkTheme()
    }
    val seed = THEME_SEEDS[seedIndex.coerceIn(0, THEME_SEEDS.lastIndex)]
    val target = if (isDark) seed.darkScheme else seed.lightScheme
    // Android 12+ 以动态取色为底，再用所选 seed 角色覆盖；低版本直接使用各 seed 构建的双色方案
    val base = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        target
    }
    return base.copy(
        primary = target.primary, onPrimary = target.onPrimary,
        primaryContainer = target.primaryContainer, onPrimaryContainer = target.onPrimaryContainer,
        secondary = target.secondary, onSecondary = target.onSecondary,
        secondaryContainer = target.secondaryContainer, onSecondaryContainer = target.onSecondaryContainer,
        tertiary = target.tertiary, onTertiary = target.onTertiary,
        tertiaryContainer = target.tertiaryContainer, onTertiaryContainer = target.onTertiaryContainer,
        background = target.background, onBackground = target.onBackground,
        surface = target.surface, onSurface = target.onSurface,
        surfaceContainer = target.surfaceContainer,
        surfaceContainerLow = target.surfaceContainerLow,
        surfaceContainerHigh = target.surfaceContainerHigh,
        surfaceContainerHighest = target.surfaceContainerHighest,
        onSurfaceVariant = target.onSurfaceVariant,
        outline = target.outline, outlineVariant = target.outlineVariant
    )
}

/** 把 Activity 生成的中文状态词按当前系统语言映射为英文，不修改传感器代码 */
@Composable
private fun localizeValue(value: String): String {
    val english = LocalConfiguration.current.locale.language == "en"
    if (!english) return value
    return when {
        value == "等待 GPS" -> stringResource(R.string.dial_waiting_gps)
        value == "需定位权限" -> stringResource(R.string.dial_no_permission)
        value == "无 GPS 信号" -> stringResource(R.string.dial_gps_unavailable)
        value == "贴近" -> stringResource(R.string.status_near)
        value == "远离" -> stringResource(R.string.status_far)
        value.startsWith("本机不支持") -> stringResource(R.string.ui_not_supported)
        else -> when (value) {
            "北" -> "N"; "东北" -> "NE"; "东" -> "E"; "东南" -> "SE"
            "南" -> "S"; "西南" -> "SW"; "西" -> "W"; "西北" -> "NW"
            else -> value
        }
    }
}

/** 实时读数卡片数据：值、单位与详情浮层索引 */
private data class ValueCardData(
    val iconRes: Int,
    val labelRes: Int,
    val metric: StaticMetric,
    val entryIndex: Int
)

/** 静态文本：使用 MaterialTheme 的排版与配色，无动画、无涟漪 */
@Composable
private fun StaticText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight = FontWeight.Normal,
    tabular: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    modifier: Modifier = Modifier
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        style = TextStyle(
            color = color,
            fontSize = fontSize,
            fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
            fontWeight = fontWeight,
            fontFeatureSettings = if (tabular) "'tnum'" else null,
            letterSpacing = letterSpacing
        )
    )
}


/** 崩溃捕获页：仅在上次启动异常退出时出现，全屏静态显示堆栈 */
@Composable
private fun CrashScreen(crash: String, onClear: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        StaticText(stringResource(R.string.ui_crash_title), MaterialTheme.colorScheme.tertiary, 20.sp, FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(12.dp)
        ) {
            StaticText(crash, MaterialTheme.colorScheme.onSurface, 12.sp, tabular = true)
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(interactionSource = null, indication = null, onClick = onClear),
            contentAlignment = Alignment.Center
        ) {
            StaticText(stringResource(R.string.ui_crash_clear), MaterialTheme.colorScheme.onPrimary, 18.sp, FontWeight.Medium)
        }
    }
}

/** 静态页面：主题模式、主题色、设置浮层与详情浮层全部在此组合，修改即时生效 */
@Composable
private fun SensorReadoutStaticScreen(
    readout: StaticReadout,
    isPaused: Boolean,
    themeHolder: ThemeStateHolder,
    onTogglePause: () -> Unit,
    onToggleUnit: () -> Unit,
    onToggleZero: () -> Unit,
    onExportCsv: (String) -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val prefs = remember { context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE) }
    var settingsRev by remember { mutableIntStateOf(0) }
    var detailIndex by remember { mutableStateOf<Int?>(null) }
    var settingsOpen by remember { mutableStateOf(false) }
    var limitationsOpen by remember { mutableStateOf(false) }
    val detailEntries = stringArrayResource(R.array.metric_detail_texts)
    val limitationEntries = stringArrayResource(R.array.limitation_items)

    val themeMode = themeHolder.themeMode
    val seedIndex = themeHolder.seedIndex
    val isDarkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.FOLLOW_SYSTEM -> isSystemInDarkTheme()
    }

    // 背景与状态栏/导航栏全部跟随真实 colorScheme.background；浅色时状态栏图标变深
    DisposableEffect(scheme.background, isDarkTheme) {
        (context as? android.app.Activity)?.window?.let { w ->
            w.statusBarColor = scheme.background.toArgb()
            w.navigationBarColor = scheme.background.toArgb()
            WindowCompat.getInsetsController(w, w.decorView).apply {
                isAppearanceLightStatusBars = !isDarkTheme
                isAppearanceLightNavigationBars = !isDarkTheme
            }
        }
        onDispose { }
    }

    @Suppress("UNUSED_VARIABLE") val rev = settingsRev
    val metric = prefs.getBoolean(KEY_UNIT_METRIC, true)
    val refreshRate = prefs.getString(KEY_REFRESH_RATE, "standard") ?: "standard"
    val isZeroed = prefs.contains(KEY_ALTITUDE_BASE)
    val visibleFlags = (0..5).map { prefs.getBoolean(KEY_VISIBLE_PREFIX + it, true) }

    // 刷新速度档位：按设置节流 UI 显示，不改动 Activity 的传感器注册代码
    val interval = when (refreshRate) {
        "eco" -> 500L
        "fast" -> 80L
        else -> 120L
    }
    var shownReadout by remember { mutableStateOf(readout) }
    var lastShownMs by remember { mutableLongStateOf(0L) }
    if (readout !== shownReadout) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastShownMs >= interval) {
            shownReadout = readout
            lastShownMs = now
        }
    }

    val filtered = shownReadout.complications.mapIndexedNotNull { idx, item ->
        if (visibleFlags.getOrElse(idx) { true }) item else null
    }

    // 入口选择 → 单页渲染：只有当前选中传感器的页面进入组合树
    var viewMode by remember { mutableIntStateOf(0) } // 0=实时数值 1=实时曲线
    var selectedSensor by remember { mutableStateOf("speed") }
    var graphWindowMs by remember { mutableLongStateOf(60_000L) }
    val history = remember { mutableStateListOf<GraphPoint>() }
    var replay by remember { mutableStateOf<SavedSession?>(null) }
    var savedFiles by remember { mutableStateOf(emptyList<SavedSession>()) }
    var savedListOpen by remember { mutableStateOf(false) }
    var sessionStartMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var accumulatedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { savedFiles = loadSavedSessions(context) }
    LaunchedEffect(isPaused) {
        val now = System.currentTimeMillis()
        if (isPaused) accumulatedMs += max(0L, now - sessionStartMs)
        else sessionStartMs = now
    }
    // 单点统一追加与裁剪（无 delay、无循环刷新）；暂停读数不变即停采，恢复续采
    LaunchedEffect(shownReadout) {
        val now = System.currentTimeMillis()
        history.addAll(extractGraphPoints(now, shownReadout))
        history.removeAll { it.t < now - 120_000L }
    }
    val elapsedMs = accumulatedMs + if (isPaused) 0L else max(0L, System.currentTimeMillis() - sessionStartMs)
    val savedToast = stringResource(R.string.graph_saved_toast)
    val deletedToast = stringResource(R.string.graph_deleted_toast)
    val saveFailedToast = stringResource(R.string.graph_save_failed)

    // 六项实时读数：温度整项删除，气压补位（无气压硬件时用加速度 X 补位）
    val heroAccel = shownReadout.complications.getOrNull(0)
    val pressureHpa = shownReadout.rawChannels["pressure_hpa"]
    val accelX = shownReadout.rawChannels["accel_x"]
    val rawPressure = StaticMetric(
        value = if (pressureHpa != null) fmtGraph(pressureHpa) else fmtGraph(accelX),
        unit = if (pressureHpa != null) "hPa" else "m/s²",
        label = if (pressureHpa != null) "气压" else "加速度 X",
        raw = if (pressureHpa != null) "原始气压 ${fmtGraph(pressureHpa)} hPa" else "加速度 X ${fmtGraph(accelX)} m/s²",
        iconRes = if (pressureHpa != null) R.drawable.ic_altitude else R.drawable.ic_accel
    )
    val valueCards = listOf(
        ValueCardData(
            iconRes = R.drawable.ic_accel, labelRes = R.string.name_accel,
            metric = heroAccel ?: StaticMetric("--", "", "加速度", "--", R.drawable.ic_accel), entryIndex = 1
        ),
        ValueCardData(
            iconRes = rawPressure.iconRes,
            labelRes = if (pressureHpa != null) R.string.name_pressure else R.string.name_accel,
            metric = rawPressure, entryIndex = 2
        ),
        ValueCardData(
            iconRes = R.drawable.ic_altitude, labelRes = R.string.name_altitude,
            metric = shownReadout.complications.getOrNull(2)
                ?: StaticMetric("--", "", "海拔", "--", R.drawable.ic_altitude), entryIndex = 3
        ),
        ValueCardData(
            iconRes = R.drawable.ic_light, labelRes = R.string.name_light,
            metric = shownReadout.complications.getOrNull(3)
                ?: StaticMetric("--", "", "光照", "--", R.drawable.ic_light), entryIndex = 4
        ),
        ValueCardData(
            iconRes = R.drawable.ic_proximity, labelRes = R.string.name_proximity,
            metric = shownReadout.complications.getOrNull(4)
                ?: StaticMetric("--", "", "接近", "--", R.drawable.ic_proximity), entryIndex = 5
        ),
        ValueCardData(
            iconRes = R.drawable.ic_compass, labelRes = R.string.name_direction,
            metric = shownReadout.complications.getOrNull(5)
                ?: StaticMetric("--", "", "方向", "--", R.drawable.ic_compass), entryIndex = 6
        )
    )
    val shownCards = valueCards.filterIndexed { idx, _ -> visibleFlags.getOrElse(idx) { true } }
    val gpsFixed = shownReadout.speed.value.matches(Regex("^[+-]?\\d+(\\.\\d+)?$"))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // M3 Small Top App Bar 64dp：Sensu 22sp + 11sp 拉开字距副标题 + 40dp 设置 IconButton
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(start = 24.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                StaticText(stringResource(R.string.brand_name), scheme.onSurface, 22.sp, FontWeight.Normal)
                StaticText(
                    stringResource(R.string.brand_subtitle),
                    scheme.onSurfaceVariant, 11.sp,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = { settingsOpen = true },
                modifier = Modifier.size(40.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.action_settings),
                    modifier = Modifier.size(24.dp),
                    colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
                )
            }
        }

        // M3 Primary Tabs 48dp + 1dp outlineVariant 分隔线 + 3dp 上圆角指示器
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(48.dp)) {
            listOf(R.string.tab_values, R.string.tab_graph).forEachIndexed { idx, labelRes ->
                val active = viewMode == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(interactionSource = null, indication = null) { viewMode = idx },
                    contentAlignment = Alignment.BottomCenter
                ) {
                    StaticText(
                        stringResource(labelRes),
                        if (active) scheme.primary else scheme.onSurfaceVariant,
                        14.sp, FontWeight.Medium, maxLines = 1,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    if (active) {
                        Box(
                            modifier = Modifier
                                .width(52.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                                .background(scheme.primary)
                                .align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant))

        if (viewMode == 0) {
            // 主状态区 Filled Card：左右 16dp、16dp 圆角、surfaceContainerHigh 底
            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerHigh)
                    .clickable(interactionSource = null, indication = null) { detailIndex = 1 }
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.ic_accel),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        colorFilter = ColorFilter.tint(scheme.primary)
                    )
                    Spacer(Modifier.width(8.dp))
                    StaticText(
                        stringResource(R.string.hero_kicker),
                        scheme.onSurfaceVariant, 12.sp, FontWeight.Medium,
                        letterSpacing = 0.5.sp, maxLines = 1
                    )
                }
                Spacer(Modifier.height(6.dp))
                val heroValue = localizeValue(heroAccel?.value ?: "--")
                val heroUnit = heroAccel?.unit.orEmpty()
                Row(verticalAlignment = Alignment.Bottom) {
                    StaticText(
                        heroValue, scheme.onSurface, 40.sp, FontWeight.Normal,
                        tabular = true, maxLines = 1, letterSpacing = (-1).sp
                    )
                    Spacer(Modifier.width(8.dp))
                    StaticText(
                        heroUnit, scheme.primary, 14.sp, FontWeight.Medium,
                        maxLines = 1, modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StaticText(
                        stringResource(if (isPaused) R.string.hero_paused else R.string.hero_live),
                        scheme.onSurfaceVariant, 12.sp, maxLines = 1
                    )
                    Spacer(Modifier.weight(1f))
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, scheme.outline, RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_speed),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
                        )
                        Spacer(Modifier.width(6.dp))
                        StaticText(
                            stringResource(if (gpsFixed) R.string.chip_gps_fixed else R.string.chip_gps_unfixed),
                            scheme.onSurfaceVariant, 12.sp, FontWeight.Medium, maxLines = 1
                        )
                    }
                }
            }

            // 分区行：14sp/500「实时读数」+ 右两枚 40dp 标准 IconButton（单位、归零）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 16.dp, top = 20.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StaticText(
                    stringResource(R.string.section_readings),
                    scheme.onSurface, 14.sp, FontWeight.Medium, maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onToggleUnit, modifier = Modifier.size(40.dp)) {
                    Image(
                        painter = painterResource(R.drawable.ic_unit),
                        contentDescription = stringResource(R.string.action_unit),
                        modifier = Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
                    )
                }
                IconButton(onClick = onToggleZero, modifier = Modifier.size(40.dp)) {
                    Image(
                        painter = painterResource(R.drawable.ic_zero),
                        contentDescription = stringResource(R.string.action_reset_altitude),
                        modifier = Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
                    )
                }
            }

            // 六项 M3 Filled Card 网格：2 列、12dp gap、16dp 圆角、surfaceContainerLow、minHeight 96dp
            shownCards.chunked(2).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.forEach { card ->
                        Box(Modifier.weight(1f)) {
                            M3ValueCard(card, scheme) { detailIndex = card.entryIndex }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        } else {
            GraphScreen(
                history = history,
                isPaused = isPaused,
                elapsedMs = elapsedMs,
                windowMs = graphWindowMs,
                isMetric = metric,
                selectedSensor = selectedSensor,
                replay = replay,
                onSelectSensor = { selectedSensor = it },
                onWindowMs = { graphWindowMs = it },
                onSave = {
                    val saved = saveSession(context, history, graphWindowMs)
                    savedFiles = loadSavedSessions(context)
                    Toast.makeText(
                        context,
                        if (saved != null) savedToast.format(saved.points.size) else saveFailedToast,
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onOpenSavedList = { savedFiles = loadSavedSessions(context); savedListOpen = true },
                onExitReplay = { replay = null }
            )
        }

        // 底部 88dp 居中正圆 Large FAB：primaryContainer + onPrimaryContainer 30dp 图标 + elevation 3
        Spacer(Modifier.height(32.dp))
        Box(
            modifier = Modifier
                .size(88.dp)
                .shadow(
                    elevation = 3.dp, shape = CircleShape,
                    ambientColor = Color(0x38000000), spotColor = Color(0x40000000)
                )
                .clip(CircleShape)
                .background(if (isPaused) scheme.surfaceContainerHighest else scheme.primaryContainer)
                .clickable(interactionSource = null, indication = null, onClick = onTogglePause),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(if (isPaused) R.drawable.ic_play else R.drawable.ic_pause),
                contentDescription = stringResource(if (isPaused) R.string.action_resume else R.string.action_pause),
                modifier = Modifier.size(30.dp),
                colorFilter = ColorFilter.tint(
                    if (isPaused) scheme.onSurface else scheme.onPrimaryContainer
                )
            )
        }
        Spacer(Modifier.height(28.dp))
    }

    // 详情浮层：按新的六项读数索引映射（1=加速度 2=气压 3=海拔 4=光照 5=接近 6=方向）
    detailIndex?.let { index ->
        val card = valueCards.firstOrNull { it.entryIndex == index }
        DetailSheet(
            metric = card?.metric ?: shownReadout.speed,
            entry = detailEntries.getOrNull(index).orEmpty(),
            iconRes = card?.iconRes ?: R.drawable.ic_speed,
            labelRes = card?.labelRes ?: R.string.name_speed,
            onDismiss = { detailIndex = null }
        )
    }

    // 设置浮层
    if (settingsOpen) {
        SettingsSheet(
            prefs = prefs,
            themeMode = themeMode,
            seedIndex = seedIndex,
            isMetric = metric,
            refreshRate = refreshRate,
            isZeroed = isZeroed,
            visibleFlags = visibleFlags,
            onThemeMode = { mode ->
                themeHolder.updateThemeMode(mode)
            },
            onSeed = { index ->
                themeHolder.updateSeedIndex(index)
            },
            onVisibility = { idx, checked ->
                prefs.edit().putBoolean(KEY_VISIBLE_PREFIX + idx, checked).apply()
                settingsRev++
            },
            onMetric = {
                if (it != prefs.getBoolean(KEY_UNIT_METRIC, true)) onToggleUnit()
                settingsRev++
            },
            onRate = {
                prefs.edit().putString(KEY_REFRESH_RATE, it).apply()
                settingsRev++
            },
            onClearBase = {
                if (prefs.contains(KEY_ALTITUDE_BASE)) onToggleZero()
                settingsRev++
            },
            onOpenLimitations = { limitationsOpen = true },
            onDismiss = { settingsOpen = false }
        )
    }

    // 只读限制说明浮层
    if (limitationsOpen) {
        LimitationsSheet(entries = limitationEntries, onDismiss = { limitationsOpen = false })
    }
}

/** 复杂功能项：严格两行；方向只显示汉字方位与极小角度 */
@Composable
private fun ComplicationCell(
    metric: StaticMetric,
    azimuth: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val labelRes = R.string.name_accel
    val valueText = localizeValue(metric.value)
    val isPlaceholder = valueText == stringResource(R.string.ui_not_supported) ||
        valueText == stringResource(R.string.dial_no_permission) ||
        valueText == stringResource(R.string.dial_waiting_gps) ||
        valueText == stringResource(R.string.dial_gps_unavailable)
    val isDirection = metric.iconRes == R.drawable.ic_compass
    val shortUnit = if (isDirection) Regex("\\d+°").find(metric.unit)?.value.orEmpty() else metric.unit

    Column(
        modifier = modifier
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isDirection) {
                StaticCompassIcon(azimuth)
            } else {
                Image(
                    painter = painterResource(metric.iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
                )
            }
            Spacer(Modifier.width(8.dp))
            if (isPlaceholder) {
                StaticText(valueText, scheme.onSurfaceVariant, 14.sp, maxLines = 1)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    StaticText(valueText, scheme.onSurface, 22.sp, tabular = true, maxLines = 1)
                    if (shortUnit.isNotEmpty()) {
                        Spacer(Modifier.width(4.dp))
                        StaticText(shortUnit, scheme.onSurfaceVariant, 12.sp, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        // 标签与数值左缘对齐（图标 24dp + 间距 8dp = 32dp 缩进），同截图版式
        Row {
            Spacer(Modifier.width(32.dp))
            StaticText(stringResource(labelRes), scheme.onSurfaceVariant, 12.sp, maxLines = 1)
        }
    }
}

/** 方向罗盘：指针按当前方位角静态一次定位，无持续旋转动画 */
@Composable
private fun StaticCompassIcon(azimuth: Float) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(24.dp)) {
        val r = size.minDimension / 2f - 1.dp.toPx()
        val c = center
        drawCircle(color = color, radius = r, style = Stroke(width = 2.dp.toPx()))
        rotate(azimuth) {
            drawLine(
                color = color,
                start = Offset(c.x, c.y - r * 0.55f),
                end = Offset(c.x, c.y + r * 0.55f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(color = color, radius = 2.dp.toPx(), center = c)
        }
    }
}

/** 图标与文字标签整体可点，无涟漪 */
@Composable
private fun StaticIconButton(
    iconRes: Int,
    label: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .height(64.dp)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = label,
            modifier = Modifier.size(24.dp),
            colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
        )
        Spacer(Modifier.height(6.dp))
        StaticText(label, scheme.onSurfaceVariant, 12.sp, maxLines = 1)
    }
}

/** 半屏底部浮层容器：纯 Compose Dialog + Box，无新依赖、无动画 API */
@Composable
private fun BottomSheetFrame(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
                .clickable(interactionSource = null, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f)
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .clickable(interactionSource = null, indication = null) { }
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp)
            ) {
                content()
            }
        }
    }
}

/** 小号分组标题与细分割线 */
@Composable
private fun SheetGroupTitle(text: String) {
    StaticText(text, MaterialTheme.colorScheme.tertiary, 12.sp, FontWeight.Medium)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SheetDivider() {
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)))
    Spacer(Modifier.height(8.dp))
}

/** 分段按钮：选中项高亮填充 */
@Composable
private fun SegmentButton(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) scheme.primaryContainer else Color.Transparent,
            contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface
        )
    ) {
        StaticText(label, if (selected) scheme.onPrimaryContainer else scheme.onSurface, 12.sp)
    }
}

/** 设置浮层：外观 / 复杂功能 / 读数 / 关于，全部即时生效并写 SharedPreferences */
@Composable
private fun SettingsSheet(
    prefs: android.content.SharedPreferences,
    themeMode: ThemeMode,
    seedIndex: Int,
    isMetric: Boolean,
    refreshRate: String,
    isZeroed: Boolean,
    visibleFlags: List<Boolean>,
    onThemeMode: (ThemeMode) -> Unit,
    onSeed: (Int) -> Unit,
    onVisibility: (Int, Boolean) -> Unit,
    onMetric: (Boolean) -> Unit,
    onRate: (String) -> Unit,
    onClearBase: () -> Unit,
    onOpenLimitations: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isDarkNow = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.FOLLOW_SYSTEM -> isSystemInDarkTheme()
    }
    BottomSheetFrame(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            SheetGroupTitle(stringResource(R.string.group_appearance))

            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                StaticText(stringResource(R.string.setting_theme), scheme.onSurface, 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                SegmentButton(stringResource(R.string.setting_theme_system), themeMode == ThemeMode.FOLLOW_SYSTEM) { onThemeMode(ThemeMode.FOLLOW_SYSTEM) }
                Spacer(Modifier.width(4.dp))
                SegmentButton(stringResource(R.string.setting_theme_light), themeMode == ThemeMode.LIGHT) { onThemeMode(ThemeMode.LIGHT) }
                Spacer(Modifier.width(4.dp))
                SegmentButton(stringResource(R.string.setting_theme_dark), themeMode == ThemeMode.DARK) { onThemeMode(ThemeMode.DARK) }
            }

            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                StaticText(stringResource(R.string.setting_theme_color), scheme.onSurface, 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                THEME_SEEDS.forEachIndexed { idx, seed ->
                    val color = if (isDarkNow) seed.darkScheme.primary else seed.lightScheme.primary
                    val selected = idx == seedIndex
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(interactionSource = null, indication = null) { onSeed(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        // 外圈选中描边环，内圈主题色圆点
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .border(if (selected) 2.dp else 0.dp, if (selected) scheme.onSurface else Color.Transparent, CircleShape)
                                .padding(5.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                    }
                    if (idx < THEME_SEEDS.lastIndex) Spacer(Modifier.width(8.dp))
                }
            }

            SheetDivider()
            SheetGroupTitle(stringResource(R.string.group_complications))
            val labels = listOf(
                R.string.name_accel, R.string.name_pressure, R.string.name_altitude,
                R.string.name_light, R.string.name_proximity, R.string.name_direction
            )
            labels.forEachIndexed { idx, res ->
                Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    StaticText(stringResource(res), scheme.onSurface, 14.sp, modifier = Modifier.weight(1f))
                    Switch(
                        checked = visibleFlags.getOrElse(idx) { true },
                        onCheckedChange = { onVisibility(idx, it) }
                    )
                }
            }

            SheetDivider()
            SheetGroupTitle(stringResource(R.string.group_readout))

            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                StaticText(stringResource(R.string.setting_default_unit), scheme.onSurface, 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                SegmentButton(stringResource(R.string.setting_unit_metric), isMetric) { onMetric(true) }
                Spacer(Modifier.width(4.dp))
                SegmentButton(stringResource(R.string.setting_unit_imperial), !isMetric) { onMetric(false) }
            }

            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                StaticText(stringResource(R.string.setting_refresh_rate), scheme.onSurface, 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                SegmentButton(stringResource(R.string.setting_rate_eco), refreshRate == "eco") { onRate("eco") }
                Spacer(Modifier.width(4.dp))
                SegmentButton(stringResource(R.string.setting_rate_standard), refreshRate == "standard") { onRate("standard") }
                Spacer(Modifier.width(4.dp))
                SegmentButton(stringResource(R.string.setting_rate_fast), refreshRate == "fast") { onRate("fast") }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable(interactionSource = null, indication = null, onClick = onClearBase),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StaticText(stringResource(R.string.setting_clear_altitude_base), scheme.onSurface, 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                StaticText(
                    stringResource(if (isZeroed) R.string.setting_zeroed else R.string.setting_not_zeroed),
                    scheme.onSurfaceVariant, 12.sp, maxLines = 1
                )
            }

            SheetDivider()
            SheetGroupTitle(stringResource(R.string.group_about))

            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                StaticText(stringResource(R.string.about_brand), scheme.onSurfaceVariant, 13.sp)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clickable(interactionSource = null, indication = null, onClick = onOpenLimitations),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StaticText(stringResource(R.string.setting_limitations), scheme.onSurface, 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Image(
                    painter = painterResource(R.drawable.ic_arrow_right),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
                )
            }

            // 底部至少 96dp 留白，保证滚到底时最后一行完整可见
            Spacer(Modifier.height(96.dp))
        }

        // 「完成」按钮固定在底部，位于滚动区之外，绝不遮挡列表项
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.background)
                .padding(top = 8.dp, bottom = 4.dp)
        ) {
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = CircleShape
            ) {
                StaticText(stringResource(R.string.action_done), scheme.onPrimary, 16.sp, FontWeight.Medium)
            }
        }
    }
}

/** 只读数据说明与已知限制浮层 */
@Composable
private fun LimitationsSheet(entries: Array<String>, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    BottomSheetFrame(onDismiss = onDismiss) {
        StaticText(stringResource(R.string.setting_limitations), scheme.onSurface, 20.sp, FontWeight.Medium)
        StaticText(stringResource(R.string.about_brand), scheme.onSurfaceVariant, 12.sp)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            entries.forEach { text ->
                StaticText("•  $text", scheme.onSurfaceVariant, 13.sp)
                Spacer(Modifier.height(12.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(48.dp), shape = CircleShape) {
            StaticText(stringResource(R.string.action_got_it), scheme.onPrimary, 16.sp, FontWeight.Medium)
        }
    }
}

/** 详情浮层：名称、图标、超大数值、原始读数、公式/来源、精度限制 */
@Composable
private fun DetailSheet(
    metric: StaticMetric,
    entry: String,
    iconRes: Int,
    labelRes: Int,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val lines = entry.split("\n")
    val name = lines.getOrNull(0).orEmpty()
    val explain = lines.getOrNull(1).orEmpty()
    val raw = lines.getOrNull(2).orEmpty().replace("%1\$s", metric.raw)
    val formula = lines.getOrNull(3).orEmpty()
    val limit = lines.getOrNull(4).orEmpty()
    val valueText = localizeValue(metric.value)
    val isPlaceholder = valueText == stringResource(R.string.ui_not_supported) ||
        valueText == stringResource(R.string.dial_no_permission) ||
        valueText == stringResource(R.string.dial_waiting_gps) ||
        valueText == stringResource(R.string.dial_gps_unavailable)

    BottomSheetFrame(onDismiss = onDismiss) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
                )
                Spacer(Modifier.width(8.dp))
                StaticText(name, scheme.onSurface, 20.sp, FontWeight.Medium)
            }
            Spacer(Modifier.height(16.dp))
            if (isPlaceholder) {
                StaticText(valueText, scheme.onSurfaceVariant, 14.sp)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    StaticText(
                        valueText, scheme.onSurface, 56.sp, tabular = true, maxLines = 1,
                        modifier = Modifier.graphicsLayer { scaleX = 0.88f }
                    )
                    if (metric.unit.isNotEmpty()) {
                        Spacer(Modifier.width(4.dp))
                        StaticText(
                            metric.unit, scheme.onSurfaceVariant, 16.sp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            StaticText(explain, scheme.onSurface, 14.sp)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outline.copy(alpha = 0.4f)))
            Spacer(Modifier.height(12.dp))
            StaticText(localizeValue(raw), scheme.outline, 12.sp, tabular = true)
            Spacer(Modifier.height(8.dp))
            StaticText(formula, scheme.onSurfaceVariant, 12.sp)
            Spacer(Modifier.height(8.dp))
            StaticText(limit, scheme.tertiary, 12.sp)
            Spacer(Modifier.height(16.dp))
        }
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(48.dp), shape = CircleShape) {
            StaticText(stringResource(R.string.action_got_it), scheme.onPrimary, 16.sp, FontWeight.Medium)
        }
    }
}

@Composable
private fun M3ValueCard(
    card: ValueCardData,
    scheme: ColorScheme,
    onClick: () -> Unit
) {
    val value = localizeValue(card.metric.value)
    val isWord = !value.matches(Regex("^[+\\-]?\\d+(\\.\\d+)?$"))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surfaceContainerLow)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 15.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(card.iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                colorFilter = ColorFilter.tint(scheme.onSurfaceVariant)
            )
            Spacer(Modifier.width(7.dp))
            StaticText(
                stringResource(card.labelRes),
                scheme.onSurfaceVariant, 12.sp, FontWeight.Medium,
                letterSpacing = 0.5.sp, maxLines = 1
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            StaticText(
                value, scheme.onSurface, if (isWord) 22.sp else 24.sp,
                FontWeight.Normal, tabular = !isWord,
                letterSpacing = if (isWord) TextUnit.Unspecified else (-0.5).sp,
                maxLines = 1
            )
            if (card.metric.unit.isNotEmpty()) {
                Spacer(Modifier.width(5.dp))
                StaticText(
                    card.metric.unit, scheme.onSurfaceVariant, 12.sp,
                    maxLines = 1, modifier = Modifier.padding(bottom = 2.dp)
                )
            }
        }
    }
}

/**
 * 采样点：t 毫秒时间戳、metric/channel 通道键、v 数值。
 * 与主页读数同源，经 LaunchedEffect(shownReadout) 追加，裁剪 now-120_000。
 */
private data class GraphPoint(val t: Long, val metric: String, val v: Float)

/** 单次会话保存记录：写入应用私有 filesDir/sensu_sessions，不新增权限与 FileProvider */
private data class SavedSession(
    val id: String,
    val createdAt: Long,
    val points: List<GraphPoint>,
    val windowMs: Long
)

private const val GRAPH_HISTORY_MS = 120_000L
private const val SESSION_DIR = "sensu_sessions"

/** 单图通道规格：标题单位与 Y 轴单位统一取 unit(isMetric)，避免 km/h/s 与 m/s² 打架 */
private data class ChannelSpec(
    val key: String,
    val labelRes: Int,
    val unitMetric: String,
    val unitImperial: String,
    val axisSuffix: String = ""
) {
    fun unit(isMetric: Boolean): String = if (isMetric) unitMetric else unitImperial
}

/** 点击入口只组合该传感器页：每页最多 4 张图，数量受控 */
private data class SensorPage(
    val key: String,
    val labelRes: Int,
    val channels: List<ChannelSpec>
)

private val CH_SPEED = ChannelSpec("speed", R.string.name_speed, "km/h", "m/s")
private val CH_ACCEL = ChannelSpec("accel", R.string.name_accel, "km/h/s", "m/s²")
private val CH_ACCEL_X = ChannelSpec("accel_x", R.string.name_accel, "m/s²", "m/s²", " X")
private val CH_ACCEL_Y = ChannelSpec("accel_y", R.string.name_accel, "m/s²", "m/s²", " Y")
private val CH_ACCEL_Z = ChannelSpec("accel_z", R.string.name_accel, "m/s²", "m/s²", " Z")
private val CH_ALTITUDE = ChannelSpec("altitude", R.string.name_altitude, "m", "ft")
private val CH_LIGHT = ChannelSpec("light", R.string.name_light, "lx", "lx")
private val CH_PROXIMITY = ChannelSpec("proximity", R.string.name_proximity, "cm", "cm")
private val CH_DIRECTION = ChannelSpec("direction", R.string.name_direction, "°", "°")
private val CH_MAG_X = ChannelSpec("mag_x", R.string.graph_channel_mag, "B (µT)", "B (µT)", " X")
private val CH_MAG_Y = ChannelSpec("mag_y", R.string.graph_channel_mag, "B (µT)", "B (µT)", " Y")
private val CH_MAG_Z = ChannelSpec("mag_z", R.string.graph_channel_mag, "B (µT)", "B (µT)", " Z")
private val CH_PRESSURE = ChannelSpec("pressure_hpa", R.string.graph_channel_pressure, "hPa", "hPa")
private val CH_GPS = ChannelSpec("gps_ms", R.string.graph_channel_gps, "m/s", "m/s")

private val SENSOR_PAGES = listOf(
    SensorPage("speed", R.string.name_speed, listOf(CH_SPEED)),
    SensorPage("accel", R.string.name_accel, listOf(CH_ACCEL, CH_ACCEL_X, CH_ACCEL_Y, CH_ACCEL_Z)),
    SensorPage("altitude", R.string.name_altitude, listOf(CH_ALTITUDE)),
    SensorPage("light", R.string.name_light, listOf(CH_LIGHT)),
    SensorPage("proximity", R.string.name_proximity, listOf(CH_PROXIMITY)),
    SensorPage("direction", R.string.name_direction, listOf(CH_DIRECTION)),
    SensorPage("mag", R.string.graph_channel_mag, listOf(CH_MAG_X, CH_MAG_Y, CH_MAG_Z)),
    SensorPage("pressure", R.string.graph_channel_pressure, listOf(CH_PRESSURE)),
    SensorPage("gps", R.string.graph_channel_gps, listOf(CH_GPS))
)

private val FIRST_NUMBER = Regex("[+-]?\\d+(\\.\\d+)?")

/** 按原映射与 regex 从 StaticReadout 解析全部通道；缺硬件通道自然不产生采样 */
private fun extractGraphPoints(nowMs: Long, r: StaticReadout): List<GraphPoint> {
    val out = mutableListOf<GraphPoint>()
    fun add(key: String, text: String?) {
        if (text == null) return
        val m = FIRST_NUMBER.find(text) ?: return
        m.value.toFloatOrNull()?.let { out.add(GraphPoint(nowMs, key, it)) }
    }
    add("speed", r.speed.value)
    r.complications.getOrNull(0)?.let { add("accel", it.value) }
    r.complications.getOrNull(2)?.let { add("altitude", it.value) }
    r.complications.getOrNull(3)?.let { add("light", it.value) }
    r.complications.getOrNull(4)?.let { add("proximity", it.raw) }
    r.complications.getOrNull(5)?.let { item ->
        if (item.value.startsWith("不支持") || item.value.startsWith("Not supported")) return@let
        val m = Regex("(?:方位角|azimuth)\\s*([+-]?\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
            .find(item.raw)
        val az = m?.groupValues?.get(1)?.toFloatOrNull() ?: r.compassAzimuth
        out.add(GraphPoint(nowMs, "direction", az))
    }
    r.rawChannels.forEach { (k, v) -> out.add(GraphPoint(nowMs, k, v)) }
    return out
}

/** 保存会话到应用私有 filesDir（CSV），不新增权限 */
private fun saveSession(context: Context, points: List<GraphPoint>, windowMs: Long): SavedSession? {
    if (points.isEmpty()) return null
    return try {
        val dir = File(context.filesDir, SESSION_DIR)
        if (!dir.exists() && !dir.mkdirs()) return null
        val id = "sensu-${System.currentTimeMillis()}.csv"
        val file = File(dir, id)
        file.printWriter(Charsets.UTF_8).use { w ->
            w.println("# created=${System.currentTimeMillis()},window=$windowMs")
            w.println("timestamp_ms,channel,value")
            points.sortedBy { it.t }.forEach { p ->
                w.println("${p.t},${p.metric},${p.v}")
            }
        }
        SavedSession(id, System.currentTimeMillis(), points.sortedBy { it.t }, windowMs)
    } catch (_: Throwable) {
        null
    }
}

private fun loadSavedSessions(context: Context): List<SavedSession> {
    val dir = File(context.filesDir, SESSION_DIR)
    val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".csv") } ?: return emptyList()
    return files.sortedByDescending { it.name }.mapNotNull { f ->
        try {
            var created = 0L
            var window = 60_000L
            val pts = mutableListOf<GraphPoint>()
            f.forEachLine(Charsets.UTF_8) { line ->
                if (line.startsWith("#")) {
                    Regex("created=(\\d+)").find(line)?.let { created = it.groupValues[1].toLong() }
                    Regex("window=(\\d+)").find(line)?.let { window = it.groupValues[1].toLong() }
                } else if (line.startsWith("timestamp_ms,")) {
                    // 表头跳过
                } else {
                    val cols = line.split(",")
                    if (cols.size >= 3) {
                        val t = cols[0].toLongOrNull()
                        val v = cols[2].toFloatOrNull()
                        if (t != null && v != null) pts.add(GraphPoint(t, cols[1], v))
                    }
                }
            }
            if (pts.isEmpty()) null else SavedSession(f.name, created, pts, window)
        } catch (_: Throwable) {
            null
        }
    }
}

private fun deleteSavedSession(context: Context, session: SavedSession) {
    try {
        File(File(context.filesDir, SESSION_DIR), session.id).delete()
    } catch (_: Throwable) {
        // 忽略删除失败
    }
}

/**
 * 入口选择 → 单页渲染：
 * 顶部是传感器/参数入口列表，点击后只有当前选中页进入组合树；
 * 未选中页不组合、不绘制 Canvas、不跑该页的分组与排序。
 */
@Composable
private fun GraphScreen(
    history: List<GraphPoint>,
    isPaused: Boolean,
    elapsedMs: Long,
    windowMs: Long,
    isMetric: Boolean,
    selectedSensor: String,
    replay: SavedSession?,
    onSelectSensor: (String) -> Unit,
    onWindowMs: (Long) -> Unit,
    onSave: () -> Unit,
    onOpenSavedList: () -> Unit,
    onExitReplay: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val sec = elapsedMs / 1000L
    val elapsedText = "%02d:%02d".format(sec / 60L, sec % 60L)
    val source = replay?.points ?: history
    val totalCount = source.size
    val page = SENSOR_PAGES.firstOrNull { it.key == selectedSensor } ?: SENSOR_PAGES[0]
    val tEnd = if (replay != null) {
        (source.maxOfOrNull { it.t } ?: System.currentTimeMillis())
    } else {
        System.currentTimeMillis()
    }
    val tMin = tEnd - windowMs

    Column(Modifier.fillMaxWidth()) {
        // 实验状态行：总记录数（真实采样总数）与当前窗口点数分开表述
        Row(verticalAlignment = Alignment.CenterVertically) {
            StaticText(
                stringResource(R.string.graph_elapsed) + " " + elapsedText,
                scheme.onSurface, 14.sp, tabular = true, maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            StaticText(
                stringResource(R.string.graph_record_count, totalCount),
                scheme.onSurfaceVariant, 12.sp, tabular = true, maxLines = 1
            )
        }
        Spacer(Modifier.height(8.dp))

        // 传感器 / 参数入口列表（横向滚动，点击才进入对应页）
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            SENSOR_PAGES.forEachIndexed { idx, item ->
                val active = item.key == page.key
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) scheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                        .border(
                            1.dp,
                            if (active) scheme.primary else scheme.outline.copy(alpha = 0.5f),
                            CircleShape
                        )
                        .clickable(interactionSource = null, indication = null) { onSelectSensor(item.key) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    StaticText(
                        stringResource(item.labelRes),
                        if (active) scheme.primary else scheme.onSurfaceVariant,
                        12.sp, maxLines = 1
                    )
                }
                if (idx < SENSOR_PAGES.lastIndex) Spacer(Modifier.width(8.dp))
            }
        }
        Spacer(Modifier.height(10.dp))

        // 时间窗口档位单独一行（窗口跟随选中档位参与 x 映射）
        Row(verticalAlignment = Alignment.CenterVertically) {
            StaticText(stringResource(R.string.graph_window), scheme.onSurfaceVariant, 11.sp, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            listOf(10_000L, 30_000L, 60_000L, 120_000L).forEach { w ->
                val on = w == windowMs
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (on) scheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                        .border(1.dp, if (on) scheme.primary else scheme.outline.copy(alpha = 0.5f), CircleShape)
                        .clickable(interactionSource = null, indication = null) { onWindowMs(w) }
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    StaticText(
                        "${w / 1000L} ${stringResource(R.string.graph_units_s)}",
                        if (on) scheme.primary else scheme.onSurfaceVariant, 11.sp, maxLines = 1
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
        }
        Spacer(Modifier.height(8.dp))

        // 保存 / 已保存记录独占一行，不与窗口胶囊挤在一起
        Row(Modifier.fillMaxWidth()) {
            SmallAction(stringResource(R.string.graph_save), onSave)
            Spacer(Modifier.width(8.dp))
            SmallAction(stringResource(R.string.graph_saved_list), onOpenSavedList)
            if (replay != null) {
                Spacer(Modifier.weight(1f))
                SmallAction(stringResource(R.string.graph_back_live), onExitReplay)
            }
        }
        Spacer(Modifier.height(12.dp))

        // 只组合当前页：一次 filter + groupBy + sortedBy，最多 4 张图
        SensorPageContent(
            page = page,
            source = source,
            tMin = tMin,
            windowMs = windowMs,
            isMetric = isMetric,
            scheme = scheme,
            isReplay = replay != null
        )
    }
}

/** 当前传感器专属页：只对该页通道做分组与绘制，最多 4 张 Canvas */
@Composable
private fun SensorPageContent(
    page: SensorPage,
    source: List<GraphPoint>,
    tMin: Long,
    windowMs: Long,
    isMetric: Boolean,
    scheme: ColorScheme,
    isReplay: Boolean
) {
    val keys = page.channels.map { it.key }.toSet()
    val tEnd = tMin + windowMs
    // 全量缓冲只遍历一次，按当前页通道分组并排序，未选中通道完全不参与计算
    val grouped = source
        .filter { it.metric in keys && it.t in tMin..tEnd }
        .groupBy { it.metric }
        .mapValues { (_, list) -> list.sortedBy { it.t } }

    val visibleSpecs = page.channels.filter { grouped[it.key].orEmpty().isNotEmpty() }
    if (visibleSpecs.isEmpty()) {
        StaticText(
            stringResource(R.string.graph_hint_empty) +
                if (isReplay) "" else "",
            scheme.onSurfaceVariant, 13.sp,
            modifier = Modifier.padding(vertical = 48.dp)
        )
        return
    }
    visibleSpecs.forEach { spec ->
        ChannelChart(
            spec = spec,
            series = grouped[spec.key].orEmpty(),
            tMin = tMin,
            windowMs = windowMs,
            isMetric = isMetric,
            scheme = scheme
        )
        Spacer(Modifier.height(20.dp))
    }
}

/** 单通道独立图表：自带 X/Y 刻度与单位、独立 min/max+12% padding 自适应、5×5 网格、2.5dp 折线 */
@Composable
private fun ChannelChart(
    spec: ChannelSpec,
    series: List<GraphPoint>,
    tMin: Long,
    windowMs: Long,
    isMetric: Boolean,
    scheme: ColorScheme
) {
    val ys = series.map { it.v }
    var yMin = ys.minOrNull() ?: 0f
    var yMax = ys.maxOrNull() ?: 1f
    if (yMax - yMin < 1e-3f) { yMin -= 1f; yMax += 1f }
    val pad = (yMax - yMin) * 0.12f
    yMin -= pad
    yMax += pad
    // 标题单位与 Y 轴单位统一，避免单位打架
    val unit = spec.unit(isMetric)
    val label = stringResource(spec.labelRes) + spec.axisSuffix

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            StaticText(label, scheme.onSurface, 15.sp, FontWeight.Medium, maxLines = 1)
            Spacer(Modifier.width(6.dp))
            StaticText(unit, scheme.onSurfaceVariant, 11.sp, maxLines = 1)
            Spacer(Modifier.weight(1f))
            StaticText(fmtGraph(ys.lastOrNull()), scheme.onSurface, 20.sp, tabular = true, maxLines = 1)
            Spacer(Modifier.width(3.dp))
            StaticText(unit, scheme.onSurfaceVariant, 11.sp, maxLines = 1, modifier = Modifier.padding(bottom = 2.dp))
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Y 轴专属刻度（与 5 条横向网格对齐）
            Column(
                modifier = Modifier.width(52.dp).height(180.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                for (i in 0..4) {
                    val tick = yMax - (yMax - yMin) * i / 4f
                    StaticText(fmtGraph(tick), scheme.onSurfaceVariant, 9.sp, tabular = true, maxLines = 1)
                }
            }
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(180.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.surfaceContainer)
            ) {
                ChartCanvas(Modifier.matchParentSize(), series, tMin, windowMs, yMin, yMax, scheme)
            }
        }
        Spacer(Modifier.height(2.dp))
        // X 轴时间刻度（与 5 条纵向网格对齐）
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 58.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            for (i in 0..4) {
                StaticText("${windowMs * i / 4 / 1000}", scheme.onSurfaceVariant, 9.sp, tabular = true, maxLines = 1)
            }
        }
        Spacer(Modifier.height(2.dp))
        StaticText(
            stringResource(R.string.graph_time_axis) + " · " +
                stringResource(R.string.graph_window) + " " + (windowMs / 1000L) + " " +
                stringResource(R.string.graph_units_s) + " · " +
                series.size + " " + stringResource(R.string.graph_samples),
            scheme.onSurfaceVariant, 10.sp, tabular = true, maxLines = 1
        )
    }
}

/** 单图 Canvas：全程 Long/Double 时间运算；5×5 网格 + 2.5dp primary 折线，无渐变发光、无动画 */
@Composable
private fun ChartCanvas(
    modifier: Modifier,
    points: List<GraphPoint>,
    tMin: Long,
    windowMs: Long,
    yMin: Float,
    yMax: Float,
    scheme: ColorScheme
) {
    Canvas(modifier) {
        val ySpan = (yMax - yMin).toDouble()
        fun px(t: Long): Float =
            (((t - tMin).toDouble() / windowMs.toDouble()).coerceIn(0.0, 1.0)).toFloat() * size.width
        fun py(v: Float): Float =
            size.height - (((v.toDouble() - yMin.toDouble()) / ySpan).coerceIn(0.0, 1.0)).toFloat() * size.height

        val grid = scheme.outline.copy(alpha = 0.35f)
        for (i in 0..4) {
            val yy = size.height * i / 4f
            drawLine(grid, Offset(0f, yy), Offset(size.width, yy), strokeWidth = 1.dp.toPx())
            val xx = size.width * i / 4f
            drawLine(grid, Offset(xx, 0f), Offset(xx, size.height), strokeWidth = 1.dp.toPx())
        }
        if (points.size >= 2) {
            val path = Path()
            points.forEachIndexed { i, p ->
                val x = px(p.t)
                val y = py(p.v)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path,
                color = scheme.primary,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

/** 已保存记录列表：纯 Compose 半屏浮层，打开回看或删除私有目录 CSV */
@Composable
private fun SavedListSheet(
    sessions: List<SavedSession>,
    onOpen: (SavedSession) -> Unit,
    onDelete: (SavedSession) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x88000000))
                .clickable(interactionSource = null, indication = null) { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
                    .background(scheme.background)
                    .navigationBarsPadding()
                    .clickable(interactionSource = null, indication = null) { }
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                StaticText(
                    stringResource(R.string.graph_saved_list),
                    scheme.onSurface, 20.sp, FontWeight.Medium, maxLines = 1
                )
                Spacer(Modifier.height(12.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    if (sessions.isEmpty()) {
                        StaticText(stringResource(R.string.graph_saved_empty), scheme.onSurfaceVariant, 13.sp)
                    } else {
                        sessions.forEach { item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    StaticText(item.id, scheme.onSurface, 12.sp, maxLines = 1)
                                    StaticText(
                                        "${item.points.size} " + stringResource(R.string.graph_samples),
                                        scheme.onSurfaceVariant, 11.sp, maxLines = 1
                                    )
                                }
                                SmallAction(stringResource(R.string.graph_saved_open)) { onOpen(item) }
                                Spacer(Modifier.width(6.dp))
                                SmallAction(stringResource(R.string.graph_saved_delete)) { onDelete(item) }
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(scheme.outlineVariant)
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                    Spacer(Modifier.height(96.dp))
                }
                SmallAction(stringResource(R.string.action_done), onDismiss)
            }
        }
    }
}

private fun fmtGraph(v: Float?): String =
    if (v == null) "--" else String.format(java.util.Locale.US, "%.2f", v)

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
    ) {
        StaticText(label, MaterialTheme.colorScheme.onPrimary, 12.sp, maxLines = 1)
    }
}

/** 静态预览：显示 0.0 km/h，不依赖动画、不依赖真实传感器 */
@Preview(showBackground = true, backgroundColor = 0xFF121316, showSystemUi = true)
@Composable
private fun PreviewSensorReadoutStatic() {
    MaterialTheme(colorScheme = appColorScheme(ThemeMode.DARK, 0), typography = Typography()) {
        val previewContext = LocalContext.current
        SensorReadoutStaticScreen(
            themeHolder = remember { ThemeStateHolder(previewContext) },
            readout = StaticReadout(
                speed = StaticMetric("0.0", "km/h", "车速", "原始 0.00 m/s", R.drawable.ic_speed),
                speedCaption = "GPS 定位 · 精度 ±0.5 m/s",
                speedProgress = 0f,
                complications = listOf(
                    StaticMetric("0.00", "km/h/s", "加速度 · 由加速度估算，非真实车速", "合 9.81 m/s² · 净 0.00 m/s² · 每秒速度变化约 0.0 km/h/s", R.drawable.ic_accel),
                    StaticMetric("不支持", "", "温度 · 手机附近温度，仅供参考", "本机不支持环境温度", R.drawable.ic_temperature),
                    StaticMetric("12.3", "m", "海拔 · 受天气影响，误差可达数米", "相对海平面估算 · 原始气压 1012.1 hPa", R.drawable.ic_altitude),
                    StaticMetric("320.0", "lx", "光照", "原始 320.0 lx", R.drawable.ic_light),
                    StaticMetric("远离", "", "接近", "原始 5.0 cm", R.drawable.ic_proximity),
                    StaticMetric("西南", "24°", "方向 · 远离磁铁使用", "南偏西 24° · 原始方位角 204.0°", R.drawable.ic_compass)
                ),
                compassAzimuth = 204f
            ),
            isPaused = false,
            onTogglePause = {},
            onToggleUnit = {},
            onToggleZero = {},
            onExportCsv = {}
        )
    }
}

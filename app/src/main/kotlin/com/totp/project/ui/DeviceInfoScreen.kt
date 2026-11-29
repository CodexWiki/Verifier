package com.totp.project.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.util.DisplayMetrics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.totp.project.security.SettingsStore
import com.totp.project.ui.i18n.AppLanguage
import com.totp.project.ui.i18n.I18n
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private data class InfoRow(val label: String, val value: String)
private data class InfoSection(val title: String, val rows: List<InfoRow>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceInfoScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by SettingsStore.settings.collectAsState()
    val lang = AppLanguage.fromId(settings.language)
    fun t(key: String) = I18n.t(lang, key)

    // 以前这里在组合期直接 remember { collect(...) }：/proc、/sys、CameraManager、
    // 传感器枚举全在主线程跑，进这一页必卡。现在统一丢到 IO 线程，期间显示加载态。
    val sections by produceState<List<InfoSection>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { collect(context, lang) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(t("device.title"))
                        Text(
                            t("device.subtitle"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = t("common.close"))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        val list = sections
        if (list == null) {
            Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(list.size) { index ->
                val section = list[index]
                Card(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text(
                            section.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        section.rows.forEach { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp)
                            ) {
                                Text(
                                    row.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(0.42f)
                                )
                                Text(
                                    row.value,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(0.58f)
                                )
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    t("label.uptimeNote"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                )
            }
        }
    }
}

private fun collect(context: Context, lang: AppLanguage): List<InfoSection> {
    fun t(key: String) = I18n.t(lang, key)
    fun row(label: String, value: String) = InfoRow(label, value)

    val pm = context.packageManager
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val dm: DisplayMetrics = context.resources.displayMetrics
    val sections = mutableListOf<InfoSection>()

    // ---------------------------------------------------------------- device
    sections += InfoSection(
        t("sec.device"),
        listOf(
            row(t("label.brand"), Build.BRAND),
            row(t("label.manufacturer"), Build.MANUFACTURER),
            row(t("label.model"), Build.MODEL),
            row(t("label.device"), Build.DEVICE),
            row(t("label.product"), Build.PRODUCT),
            row(t("label.board"), Build.BOARD),
            row(t("label.hardware"), Build.HARDWARE),
            row(t("label.serial"), runCatching { Build.getSerial() }.getOrNull().orEmpty().ifBlank { t("unknown") })
        )
    )

    // ---------------------------------------------------------------- system
    val kernel = runCatching {
        File("/proc/version").readText().trim().split(" ").take(3).joinToString(" ")
    }.getOrDefault(t("unknown"))
    sections += InfoSection(
        t("sec.system"),
        listOf(
            row(t("label.android"), "Android ${Build.VERSION.RELEASE}"),
            row(t("label.api"), "${Build.VERSION.SDK_INT}"),
            row(t("label.patch"), Build.VERSION.SECURITY_PATCH.ifBlank { t("unknown") }),
            row(t("label.buildId"), Build.ID),
            row(t("label.buildType"), Build.TYPE),
            row(t("label.buildTags"), Build.TAGS.orEmpty()),
            row(t("label.bootloader"), Build.BOOTLOADER.orEmpty().ifBlank { t("unknown") }),
            row(t("label.radio"), runCatching { Build.getRadioVersion() }.getOrNull().orEmpty().ifBlank { t("unknown") }),
            row(t("label.kernel"), kernel),
            row(t("label.fingerprint"), Build.FINGERPRINT)
        )
    )

    // ---------------------------------------------------------------- cpu
    val cpuModel = runCatching {
        File("/proc/cpuinfo").readLines()
            .firstOrNull { it.startsWith("Hardware") || it.startsWith("model name") }
            ?.substringAfter(':')?.trim()
    }.getOrNull().orEmpty().ifBlank { Build.HARDWARE }
    val minFreq = readLong("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_min_freq")
    val maxFreq = readLong("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq")
    val cpuRows = mutableListOf(
        row(t("label.cpuModel"), cpuModel),
        row(t("label.cores"), "${Runtime.getRuntime().availableProcessors()} ${t("unit.cores")}"),
        row(t("label.abis"), Build.SUPPORTED_ABIS.joinToString(", "))
    )
    if (minFreq != null && maxFreq != null) {
        cpuRows += row(t("label.cpuFreq"), "${minFreq / 1000} – ${maxFreq / 1000} MHz")
    }
    cpuRows += row(t("label.gles"), runCatching { am.deviceConfigurationInfo.glEsVersion }.getOrDefault(t("unknown")))
    sections += InfoSection(t("sec.cpu"), cpuRows)

    // ---------------------------------------------------------------- memory
    val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    sections += InfoSection(
        t("sec.memory"),
        listOf(
            row(t("label.ram"), "%.2f GB".format(mi.totalMem.toDouble() / 1_073_741_824.0)),
            row(t("label.ramAvail"), "%.2f GB".format(mi.availMem.toDouble() / 1_073_741_824.0)),
            row(t("label.ramLow"), "%.0f MB".format(mi.threshold.toDouble() / 1_048_576.0)),
            row(t("label.heap"), "${am.memoryClass} MB / ${am.largeMemoryClass} MB")
        )
    )

    // ---------------------------------------------------------------- storage
    val stat = runCatching { StatFs(Environment.getDataDirectory().absolutePath) }.getOrNull()
    if (stat != null) {
        val total = stat.blockCountLong * stat.blockSizeLong
        val free = stat.availableBlocksLong * stat.blockSizeLong
        sections += InfoSection(
            t("sec.storage"),
            listOf(
                row(t("label.storageInternal"), formatSize(total)),
                row(t("label.storageFree"), formatSize(free))
            )
        )
    }

    // ---------------------------------------------------------------- display
    val displayRows = mutableListOf(
        row(t("label.resolution"), "${dm.widthPixels} × ${dm.heightPixels} px"),
        row(t("label.density"), "${dm.densityDpi} dpi (${"%.2f".format(dm.density)}x)"),
        row(t("label.size"), "%.2f″".format(
            Math.sqrt(
                Math.pow((dm.widthPixels / dm.xdpi).toDouble(), 2.0) +
                    Math.pow((dm.heightPixels / dm.ydpi).toDouble(), 2.0)
            )
        ))
    )
    runCatching {
        val display = if (Build.VERSION.SDK_INT >= 30) context.display else null
        display?.let { d ->
            displayRows += row(t("label.refresh"), "%.1f Hz".format(d.mode.refreshRate))
            val hdr = runCatching { d.hdrCapabilities.supportedHdrTypes.size }.getOrDefault(0)
            displayRows += row(
                t("label.hdr"),
                if (hdr > 0) "HDR × $hdr" else "SDR"
            )
        }
    }
    sections += InfoSection(t("sec.display"), displayRows)

    // ---------------------------------------------------------------- battery
    val batteryIntent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val batteryRows = mutableListOf<InfoRow>()
    if (batteryIntent != null) {
        val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        batteryRows += row(t("label.level"), if (pct >= 0) "$pct%" else t("unknown"))
        batteryRows += row(t("label.temp"), "%.1f °C".format(batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0))
        batteryRows += row(t("label.voltage"), "${batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)} mV")
        batteryRows += row(t("label.tech"), batteryIntent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { t("unknown") })
        batteryRows += row(t("label.health"), healthLabel(batteryIntent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1), lang))
        batteryRows += row(t("label.status"), statusLabel(batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1), lang))
    }
    if (bm != null) {
        batteryRows += row(t("label.capacity"), "${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) / 1000} mAh")
    }
    val design = runCatching { File("/sys/class/power_supply/battery/charge_full_design").readText().trim().toLong() }.getOrNull()
    if (design != null && design > 0) {
        batteryRows += row("design (sysfs)", "${design / 1000} mAh")
    }
    sections += InfoSection(t("sec.battery"), batteryRows)

    // ---------------------------------------------------------------- cameras
    val cameraRows = mutableListOf<InfoRow>()
    runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val ids = cm.cameraIdList
        cameraRows += row(t("label.camCount"), ids.size.toString())
        ids.forEach { id ->
            val ch = cm.getCameraCharacteristics(id)
            val facing = when (ch.get(CameraCharacteristics.LENS_FACING)) {
                CameraCharacteristics.LENS_FACING_FRONT -> "front"
                CameraCharacteristics.LENS_FACING_BACK -> "back"
                else -> "external"
            }
            val flash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            cameraRows += row("camera $id", "$facing${if (flash) ", flash" else ""}")
        }
    }
    sections += InfoSection(t("sec.camera"), cameraRows)

    // ---------------------------------------------------------------- network
    sections += InfoSection(
        t("sec.network"),
        listOf(
            row(t("label.netType"), t("unknown") + " · no ACCESS_NETWORK_STATE"),
            row(t("label.wifi"), t("unknown")),
            row(t("label.carrier"), t("unknown"))
        )
    )

    // ---------------------------------------------------------------- sensors
    val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    val sensors = sm?.getSensorList(Sensor.TYPE_ALL).orEmpty()
    val sensorRows = mutableListOf(row(t("sec.sensors"), sensors.size.toString()))
    sensors.take(14).forEach { sensor ->
        sensorRows += row(sensor.name, "${"%.0f".format(sensor.maximumRange)} / ${"%.1f".format(sensor.resolution)}")
    }
    if (sensors.size > 14) sensorRows += row("…", "+${sensors.size - 14}")
    sections += InfoSection(t("sec.sensors"), sensorRows)

    // ---------------------------------------------------------------- security
    val rootTraces = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su")
        .count { File(it).exists() }
    sections += InfoSection(
        t("sec.security"),
        listOf(
            row(t("label.root"), if (rootTraces > 0 || Build.TAGS?.contains("test-keys") == true) t("yes") else t("no")),
            row(t("label.selinux"), runCatching {
                File("/sys/fs/selinux/enforce").readText().trim().let { if (it == "1") "Enforcing" else "Permissive" }
            }.getOrDefault(t("unknown"))),
            row("debuggable", if ((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) t("yes") else t("no"))
        )
    )

    // ---------------------------------------------------------------- runtime
    val uptime = SystemClock.elapsedRealtime()
    val bootAt = System.currentTimeMillis() - uptime
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    sections += InfoSection(
        t("sec.runtime"),
        listOf(
            row(t("label.uptime"), "%dh %02dm".format(uptime / 3_600_000, (uptime / 60_000) % 60)),
            row(t("label.bootTime"), fmt.format(Date(bootAt))),
            row("process", "${android.os.Process.myPid()} · uid ${android.os.Process.myUid()}")
        )
    )

    // ---------------------------------------------------------------- features
    val featureRows = mutableListOf<InfoRow>()
    listOf(
        "android.hardware.camera.flash",
        "android.hardware.nfc",
        "android.hardware.bluetooth_le",
        "android.hardware.fingerprint",
        "android.hardware.usb.host",
        "android.hardware.location.gps",
        "android.hardware.sensor.accelerometer",
        "android.hardware.vulkan.version"
    ).forEach { feature ->
        featureRows += row(feature.substringAfterLast('.'), if (pm.hasSystemFeature(feature)) t("yes") else t("no"))
    }
    sections += InfoSection(t("sec.features"), featureRows)

    // ---------------------------------------------------------------- locale
    sections += InfoSection(
        t("sec.locale"),
        listOf(
            row(t("label.lang"), Locale.getDefault().toString()),
            row(t("label.timezone"), TimeZone.getDefault().id + " (" + TimeZone.getDefault().getDisplayName(false, TimeZone.SHORT) + ")")
        )
    )

    return sections
}

private fun readLong(path: String): Long? = runCatching { File(path).readText().trim().toLong() }.getOrNull()

private fun formatSize(bytes: Long): String {
    val gb = bytes.toDouble() / 1_073_741_824.0
    val mb = bytes.toDouble() / 1_048_576.0
    return if (gb >= 1.0) "%.1f GB".format(gb) else "%.0f MB".format(mb)
}

private fun healthLabel(code: Int, lang: AppLanguage): String = when (code) {
    BatteryManager.BATTERY_HEALTH_GOOD -> if (lang == AppLanguage.ZH_CN) "良好" else "Good"
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> if (lang == AppLanguage.ZH_CN) "过热" else "Overheat"
    BatteryManager.BATTERY_HEALTH_DEAD -> if (lang == AppLanguage.ZH_CN) "损坏" else "Dead"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
    BatteryManager.BATTERY_HEALTH_COLD -> if (lang == AppLanguage.ZH_CN) "过冷" else "Cold"
    else -> I18n.t(lang, "unknown")
}

private fun statusLabel(code: Int, lang: AppLanguage): String = when (code) {
    BatteryManager.BATTERY_STATUS_CHARGING -> if (lang == AppLanguage.ZH_CN) "充电中" else "Charging"
    BatteryManager.BATTERY_STATUS_DISCHARGING -> if (lang == AppLanguage.ZH_CN) "放电中" else "Discharging"
    BatteryManager.BATTERY_STATUS_FULL -> if (lang == AppLanguage.ZH_CN) "已充满" else "Full"
    BatteryManager.BATTERY_STATUS_NOT_CHARGING -> if (lang == AppLanguage.ZH_CN) "未充电" else "Not charging"
    else -> I18n.t(lang, "unknown")
}

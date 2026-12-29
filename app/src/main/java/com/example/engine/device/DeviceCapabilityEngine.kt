package com.example.engine.device

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.view.Display
import java.util.concurrent.CopyOnWriteArrayList

enum class HardwareTier(val label: String) {
  LOW("Entry / Low"),
  MID("Balanced / Mid"),
  HIGH("Flagship / High"),
}

enum class ThermalLevel(val label: String) {
  NONE("Normal"),
  LIGHT("Warm"),
  MODERATE("Moderate"),
  SEVERE("Hot"),
  CRITICAL("Critical"),
}

data class GpuRuntimeInfo(
  val renderer: String = "Pending GL context",
  val vendor: String = "Unknown",
  val version: String = "OpenGL ES 2.0",
  val maxTextureSize: Int = 2048,
  val supportsUintIndices: Boolean = false,
  val supportsEtc1: Boolean = false,
  val supportsAstc: Boolean = false,
  val supportsFloatTex: Boolean = false,
)

data class DeviceHardwareProfile(
  val manufacturer: String,
  val model: String,
  val androidRelease: String,
  val androidApi: Int,
  val cpuCores: Int,
  val supportedAbis: List<String>,
  val totalRamMb: Long,
  val availableRamMb: Long,
  val isLowRamDevice: Boolean,
  val availableStorageMb: Long,
  val displayWidthPx: Int,
  val displayHeightPx: Int,
  val smallestScreenWidthDp: Int,
  val densityDpi: Int,
  val refreshRateHz: Float,
  val isTabletOrFoldable: Boolean,
  val reqGlEsVersionHex: String,
  val supportsGlEs30: Boolean,
  val supportsVulkan: Boolean,
  val vulkanHardwareLevel: Int,
  val gpuInfo: GpuRuntimeInfo = GpuRuntimeInfo(),
  val thermalLevel: ThermalLevel = ThermalLevel.NONE,
  val hardwareTier: HardwareTier = HardwareTier.MID,
) {
  val gpuVendorFamily: String
    get() {
      val r = "${gpuInfo.vendor} ${gpuInfo.renderer}".lowercase()
      return when {
        "adreno" in r || "qualcomm" in r -> "Qualcomm Adreno"
        "mali" in r || "immortalis" in r || "arm" in r -> "ARM Mali / Immortalis"
        "powervr" in r || "imagination" in r -> "Imagination PowerVR"
        "xclipse" in r -> "Samsung Xclipse"
        "nvidia" in r || "tegra" in r -> "NVIDIA Tegra"
        "swiftshader" in r || "emulator" in r || "angle" in r -> "Software / Emulator"
        gpuInfo.renderer == "Pending GL context" -> "Detecting…"
        else -> gpuInfo.vendor.ifBlank { "OpenGL ES GPU" }
      }
    }
}

/**
 * Universal Android hardware, GPU, RAM, storage, display, graphics API, and thermal detector.
 * Classifies strictly by measured capabilities — never hardcodes manufacturer or phone model names.
 */
object DeviceCapabilityEngine {
  fun interface Listener {
    fun onProfileUpdated(profile: DeviceHardwareProfile)
  }

  private val listeners = CopyOnWriteArrayList<Listener>()
  @Volatile private var cachedGpuInfo: GpuRuntimeInfo = GpuRuntimeInfo()
  @Volatile private var cachedThermalLevel: ThermalLevel = ThermalLevel.NONE
  @Volatile private var lastProfile: DeviceHardwareProfile? = null
  private var thermalListenerRef: Any? = null
  private var powerManagerRef: PowerManager? = null

  fun registerListener(listener: Listener) {
    if (!listeners.contains(listener)) listeners.add(listener)
  }

  fun unregisterListener(listener: Listener) {
    listeners.remove(listener)
  }

  fun currentProfile(): DeviceHardwareProfile? = lastProfile
  fun currentGpuInfo(): GpuRuntimeInfo = cachedGpuInfo
  fun currentThermalLevel(): ThermalLevel = cachedThermalLevel

  fun detect(context: Context): DeviceHardwareProfile {
    val appCtx = context.applicationContext ?: context
    val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    runCatching { am?.getMemoryInfo(memInfo) }

    val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)
    val availRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)
    val isLowRam = runCatching { am?.isLowRamDevice ?: false }.getOrDefault(false)

    val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val abis = Build.SUPPORTED_ABIS?.toList() ?: emptyList()

    val availableStorageMb = runCatching {
      val stat = StatFs(appCtx.filesDir.absolutePath)
      (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
    }.getOrDefault(0L)

    val dm = appCtx.getSystemService(DisplayManager::class.java)
    val display = runCatching { dm?.getDisplay(Display.DEFAULT_DISPLAY) }.getOrNull()
    val metrics = appCtx.resources.displayMetrics
    val refreshRate = runCatching { display?.refreshRate ?: 60f }.getOrDefault(60f).coerceIn(30f, 240f)
    val smallestSwDp = appCtx.resources.configuration.smallestScreenWidthDp
    val isTabletOrFoldable = smallestSwDp >= 600

    val reqGlEs = runCatching { am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0x20000 }.getOrDefault(0x20000)
    val glEsHex = "0x${Integer.toHexString(reqGlEs)}"
    val supportsGlEs30 = reqGlEs >= 0x30000

    val pm = appCtx.packageManager
    val supportsVulkan = runCatching {
      pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
    }.getOrDefault(false)
    val vulkanLevel = if (supportsVulkan) {
      runCatching {
        when {
          pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL, 1) -> 1
          else -> 0
        }
      }.getOrDefault(0)
    } else {
      -1
    }

    val rawProfile = DeviceHardwareProfile(
      manufacturer = Build.MANUFACTURER ?: "Android",
      model = Build.MODEL ?: "Device",
      androidRelease = Build.VERSION.RELEASE ?: "?",
      androidApi = Build.VERSION.SDK_INT,
      cpuCores = cpuCores,
      supportedAbis = abis,
      totalRamMb = totalRamMb,
      availableRamMb = availRamMb,
      isLowRamDevice = isLowRam,
      availableStorageMb = availableStorageMb,
      displayWidthPx = metrics.widthPixels.coerceAtLeast(1),
      displayHeightPx = metrics.heightPixels.coerceAtLeast(1),
      smallestScreenWidthDp = smallestSwDp,
      densityDpi = metrics.densityDpi,
      refreshRateHz = refreshRate,
      isTabletOrFoldable = isTabletOrFoldable,
      reqGlEsVersionHex = glEsHex,
      supportsGlEs30 = supportsGlEs30,
      supportsVulkan = supportsVulkan,
      vulkanHardwareLevel = vulkanLevel,
      gpuInfo = cachedGpuInfo,
      thermalLevel = cachedThermalLevel,
    )
    val classified = rawProfile.copy(hardwareTier = classifyTier(rawProfile))
    lastProfile = classified
    notifyListeners(classified)
    return classified
  }

  /**
   * Pure capability-based classification across Android tiers without brand/model hardcoding.
   */
  fun classifyTier(profile: DeviceHardwareProfile): HardwareTier {
    if (profile.isLowRamDevice || (profile.totalRamMb in 1..3400) || profile.cpuCores <= 4) {
      return HardwareTier.LOW
    }
    val highRam = profile.totalRamMb >= 7500
    val goodCpu = profile.cpuCores >= 6
    val strongGpu = profile.gpuInfo.maxTextureSize >= 4096 || profile.supportsVulkan
    return if (highRam && goodCpu && (profile.supportsGlEs30 || strongGpu)) {
      HardwareTier.HIGH
    } else {
      HardwareTier.MID
    }
  }

  fun updateGpuInfo(
    renderer: String,
    vendor: String,
    version: String,
    maxTextureSize: Int,
    supportsUintIndices: Boolean,
    extensions: String,
  ) {
    val extLower = extensions.lowercase()
    val info = GpuRuntimeInfo(
      renderer = renderer.ifBlank { "OpenGL ES GPU" },
      vendor = vendor.ifBlank { "Unknown" },
      version = version.ifBlank { "OpenGL ES 2.0" },
      maxTextureSize = maxTextureSize.coerceAtLeast(1024),
      supportsUintIndices = supportsUintIndices,
      supportsEtc1 = "etc1" in extLower || "etc2" in extLower,
      supportsAstc = "astc" in extLower,
      supportsFloatTex = "oes_texture_float" in extLower || "oes_texture_half_float" in extLower,
    )
    cachedGpuInfo = info
    lastProfile?.let { cur ->
      val updated = cur.copy(gpuInfo = info).let { it.copy(hardwareTier = classifyTier(it)) }
      lastProfile = updated
      notifyListeners(updated)
    }
  }

  fun updateThermalLevel(level: ThermalLevel) {
    if (cachedThermalLevel == level) return
    cachedThermalLevel = level
    lastProfile?.let { cur ->
      val updated = cur.copy(thermalLevel = level)
      lastProfile = updated
      notifyListeners(updated)
    }
  }

  fun startThermalMonitoring(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
    if (thermalListenerRef != null) return
    val appCtx = context.applicationContext ?: context
    val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
    powerManagerRef = pm
    runCatching {
      cachedThermalLevel = mapAndroidThermalStatus(pm.currentThermalStatus)
      val listener = PowerManager.OnThermalStatusChangedListener { status ->
        updateThermalLevel(mapAndroidThermalStatus(status))
      }
      pm.addThermalStatusListener(listener)
      thermalListenerRef = listener
    }
  }

  fun stopThermalMonitoring() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
    val listener = thermalListenerRef as? PowerManager.OnThermalStatusChangedListener ?: return
    runCatching {
      powerManagerRef?.removeThermalStatusListener(listener)
    }
    thermalListenerRef = null
    powerManagerRef = null
  }

  private fun mapAndroidThermalStatus(status: Int): ThermalLevel {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ThermalLevel.NONE
    return when (status) {
      PowerManager.THERMAL_STATUS_NONE -> ThermalLevel.NONE
      PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.LIGHT
      PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
      PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.SEVERE
      PowerManager.THERMAL_STATUS_CRITICAL,
      PowerManager.THERMAL_STATUS_EMERGENCY,
      PowerManager.THERMAL_STATUS_SHUTDOWN,
      -> ThermalLevel.CRITICAL
      else -> ThermalLevel.NONE
    }
  }

  private fun notifyListeners(profile: DeviceHardwareProfile) {
    for (l in listeners) {
      runCatching { l.onProfileUpdated(profile) }
    }
  }
}

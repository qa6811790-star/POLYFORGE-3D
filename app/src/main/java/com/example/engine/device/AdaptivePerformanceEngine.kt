package com.example.engine.device

import com.example.engine.scene.ShadowQuality
import kotlin.math.roundToInt

enum class QualityPreset(val label: String, val shortLabel: String) {
  AUTO("Automatic", "Auto"),
  PERFORMANCE("Performance", "Perf"),
  BALANCED("Balanced", "Bal"),
  HIGH_QUALITY("High Quality", "High"),
}

data class AdaptivePerformanceProfile(
  val preset: QualityPreset = QualityPreset.AUTO,
  val effectiveTier: HardwareTier = HardwareTier.MID,
  val viewportRenderScale: Float = 0.88f,
  val targetFps: Int = 60,
  val shadowsAllowed: Boolean = true,
  val shadowCap: ShadowQuality = ShadowQuality.MEDIUM,
  val maxTextureResolution: Int = 2048,
  val aoAllowed: Boolean = true,
  val antiAliasingEnabled: Boolean = false,
  val lodDetailFactor: Float = 1.0f,
  val maxBackgroundWorkers: Int = 2,
  val thermalThrottled: Boolean = false,
  val memoryConstrained: Boolean = false,
  val reasonSummary: String = "Balanced adaptive profile",
) {
  val targetFrameNs: Long get() = (1_000_000_000L / targetFps.coerceIn(15, 120))
}

/**
 * Computes safe, dynamic rendering & processing budgets from real device capabilities,
 * thermal status, memory pressure, and measured FPS. Never deletes user geometry.
 */
object AdaptivePerformanceEngine {

  @Volatile private var memoryPressureActive = false

  fun onMemoryPressure(critical: Boolean) {
    memoryPressureActive = critical
  }

  fun isMemoryPressureActive(): Boolean = memoryPressureActive

  fun computeProfile(
    hardware: DeviceHardwareProfile?,
    preset: QualityPreset,
    thermalOverride: ThermalLevel? = null,
    memoryCritical: Boolean = memoryPressureActive,
    measuredFps: Int = 60,
  ): AdaptivePerformanceProfile {
    val tier = hardware?.hardwareTier ?: HardwareTier.MID
    val thermal = thermalOverride ?: hardware?.thermalLevel ?: ThermalLevel.NONE
    val gpuMaxTex = hardware?.gpuInfo?.maxTextureSize ?: 2048
    val cores = hardware?.cpuCores ?: 4
    val lowAvailRam = (hardware?.availableRamMb ?: 2048L) in 1L..700L
    val memTight = memoryCritical || lowAvailRam || (hardware?.isLowRamDevice == true)

    // Base profile from user preset or detected capability tier
    var scale: Float
    var fps: Int
    var shadowsAllowed = true
    var shadows: ShadowQuality
    var maxTex: Int
    var ao: Boolean
    var aa: Boolean
    var lod: Float
    val effectiveTier = when (preset) {
      QualityPreset.PERFORMANCE -> HardwareTier.LOW
      QualityPreset.BALANCED -> HardwareTier.MID
      QualityPreset.HIGH_QUALITY -> HardwareTier.HIGH
      QualityPreset.AUTO -> tier
    }

    when (effectiveTier) {
      HardwareTier.LOW -> {
        scale = 0.72f
        fps = 30
        shadows = ShadowQuality.LOW
        maxTex = minOf(1024, gpuMaxTex)
        ao = false
        aa = false
        lod = 0.65f
      }
      HardwareTier.MID -> {
        scale = 0.88f
        fps = 45
        shadows = ShadowQuality.MEDIUM
        maxTex = minOf(2048, gpuMaxTex)
        ao = true
        aa = false
        lod = 0.85f
      }
      HardwareTier.HIGH -> {
        scale = 1.0f
        fps = 60
        shadows = ShadowQuality.HIGH
        maxTex = minOf(4096, gpuMaxTex)
        ao = true
        aa = true
        lod = 1.0f
      }
    }

    val notes = mutableListOf<String>()
    notes += when (preset) {
      QualityPreset.AUTO -> "Auto (${tier.label})"
      else -> "${preset.label} preset"
    }

    // Dynamic FPS step-down strictly in AUTO mode when sustained FPS drops below budget
    if (preset == QualityPreset.AUTO && measuredFps in 1..20) {
      scale = minOf(scale, 0.75f)
      ao = false
      lod = minOf(lod, 0.7f)
      if (shadows == ShadowQuality.HIGH) shadows = ShadowQuality.MEDIUM
      notes += "FPS scaled"
    }

    // Thermal protection applies across all presets to prevent overheating & OS kills
    val thermallyThrottled = thermal == ThermalLevel.MODERATE ||
      thermal == ThermalLevel.SEVERE ||
      thermal == ThermalLevel.CRITICAL
    when (thermal) {
      ThermalLevel.MODERATE -> {
        scale = minOf(scale, 0.82f)
        fps = minOf(fps, 45)
        ao = false
        notes += "Thermal moderate"
      }
      ThermalLevel.SEVERE -> {
        scale = minOf(scale, 0.70f)
        fps = minOf(fps, 30)
        shadows = ShadowQuality.LOW
        ao = false
        aa = false
        lod = minOf(lod, 0.6f)
        notes += "Thermal hot"
      }
      ThermalLevel.CRITICAL -> {
        scale = minOf(scale, 0.58f)
        fps = minOf(fps, 24)
        shadowsAllowed = false
        shadows = ShadowQuality.LOW
        ao = false
        aa = false
        lod = minOf(lod, 0.45f)
        maxTex = minOf(maxTex, 1024)
        notes += "Thermal critical"
      }
      else -> Unit
    }

    // Memory protection keeps texture uploads & caches inside safe RAM bounds
    if (memTight) {
      maxTex = minOf(maxTex, if (memoryCritical) 512 else 1024)
      ao = false
      aa = false
      notes += "Memory guard"
    }

    val workers = (cores / 2).coerceIn(1, 4).let { base ->
      if (thermallyThrottled || memTight) minOf(base, 2) else base
    }

    return AdaptivePerformanceProfile(
      preset = preset,
      effectiveTier = effectiveTier,
      viewportRenderScale = scale.coerceIn(0.55f, 1.0f),
      targetFps = fps.coerceIn(24, 60),
      shadowsAllowed = shadowsAllowed,
      shadowCap = shadows,
      maxTextureResolution = maxTex.coerceAtLeast(512),
      aoAllowed = ao,
      antiAliasingEnabled = aa,
      lodDetailFactor = lod.coerceIn(0.4f, 1.0f),
      maxBackgroundWorkers = workers,
      thermalThrottled = thermallyThrottled,
      memoryConstrained = memTight,
      reasonSummary = notes.joinToString(" • "),
    )
  }

  /**
   * Computes a non-destructive stride for wireframe / overlay previews on very dense meshes.
   * Never modifies or deletes source vertices/indices in SceneData.
   */
  fun recommendedOverlayStride(elementCount: Int, lodFactor: Float): Int {
    if (elementCount <= 0) return 1
    val budget = (24_000f * lodFactor.coerceIn(0.4f, 1.0f)).roundToInt().coerceAtLeast(4_000)
    return if (elementCount <= budget) 1 else (elementCount / budget).coerceIn(1, 8)
  }
}

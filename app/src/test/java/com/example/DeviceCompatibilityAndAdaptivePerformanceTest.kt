package com.example

import com.example.engine.device.AdaptivePerformanceEngine
import com.example.engine.device.DeviceCapabilityEngine
import com.example.engine.device.DeviceHardwareProfile
import com.example.engine.device.GpuRuntimeInfo
import com.example.engine.device.HardwareTier
import com.example.engine.device.QualityPreset
import com.example.engine.device.ThermalLevel
import com.example.engine.scene.ShadowQuality
import com.example.ui.viewmodel.StudioViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeviceCompatibilityAndAdaptivePerformanceTest {

  private fun sampleHardware(
    ramMb: Long,
    availRamMb: Long,
    cores: Int,
    lowRam: Boolean = false,
    gles30: Boolean = true,
    vulkan: Boolean = true,
    maxTex: Int = 4096,
    renderer: String = "Adreno (TM) 740",
    vendor: String = "Qualcomm",
    thermal: ThermalLevel = ThermalLevel.NONE,
  ): DeviceHardwareProfile {
    val raw = DeviceHardwareProfile(
      manufacturer = "Generic",
      model = "TestDevice",
      androidRelease = "14",
      androidApi = 34,
      cpuCores = cores,
      supportedAbis = listOf("arm64-v8a"),
      totalRamMb = ramMb,
      availableRamMb = availRamMb,
      isLowRamDevice = lowRam,
      availableStorageMb = 8192,
      displayWidthPx = 1080,
      displayHeightPx = 2400,
      smallestScreenWidthDp = 392,
      densityDpi = 420,
      refreshRateHz = 60f,
      isTabletOrFoldable = false,
      reqGlEsVersionHex = if (gles30) "0x30002" else "0x20000",
      supportsGlEs30 = gles30,
      supportsVulkan = vulkan,
      vulkanHardwareLevel = if (vulkan) 1 else -1,
      gpuInfo = GpuRuntimeInfo(renderer = renderer, vendor = vendor, maxTextureSize = maxTex),
      thermalLevel = thermal,
    )
    return raw.copy(hardwareTier = DeviceCapabilityEngine.classifyTier(raw))
  }

  @Test
  fun capabilityClassifierSeparatesLowMidAndHighTiersStrictlyBySpecs() {
    val low = sampleHardware(ramMb = 3072, availRamMb = 900, cores = 4, lowRam = false, gles30 = false, vulkan = false, maxTex = 2048, renderer = "Mali-G52", vendor = "ARM")
    val lowRamFlag = sampleHardware(ramMb = 4096, availRamMb = 600, cores = 8, lowRam = true, gles30 = true, vulkan = false, maxTex = 2048)
    val mid = sampleHardware(ramMb = 6144, availRamMb = 2800, cores = 8, lowRam = false, gles30 = true, vulkan = true, maxTex = 4096, renderer = "PowerVR GE8320", vendor = "Imagination Technologies")
    val high = sampleHardware(ramMb = 12288, availRamMb = 7200, cores = 8, lowRam = false, gles30 = true, vulkan = true, maxTex = 8192, renderer = "Adreno (TM) 750", vendor = "Qualcomm")

    assertEquals(HardwareTier.LOW, low.hardwareTier)
    assertEquals(HardwareTier.LOW, lowRamFlag.hardwareTier)
    assertEquals(HardwareTier.MID, mid.hardwareTier)
    assertEquals(HardwareTier.HIGH, high.hardwareTier)

    assertEquals("ARM Mali / Immortalis", low.gpuVendorFamily)
    assertEquals("Imagination PowerVR", mid.gpuVendorFamily)
    assertEquals("Qualcomm Adreno", high.gpuVendorFamily)
  }

  @Test
  fun autoPresetScalesAppropriatelyAcrossHardwareTiers() {
    val lowHw = sampleHardware(ramMb = 2500, availRamMb = 800, cores = 4, lowRam = true, maxTex = 2048)
    val highHw = sampleHardware(ramMb = 12000, availRamMb = 6000, cores = 8, maxTex = 8192)

    val lowProf = AdaptivePerformanceEngine.computeProfile(lowHw, QualityPreset.AUTO, memoryCritical = false)
    val highProf = AdaptivePerformanceEngine.computeProfile(highHw, QualityPreset.AUTO, memoryCritical = false)

    assertTrue(lowProf.viewportRenderScale < highProf.viewportRenderScale)
    assertTrue(lowProf.targetFps < highProf.targetFps)
    assertTrue(lowProf.maxTextureResolution <= 1024)
    assertEquals(4096, highProf.maxTextureResolution)
    assertFalse(lowProf.aoAllowed)
    assertTrue(highProf.aoAllowed)
    assertEquals(ShadowQuality.HIGH, highProf.shadowCap)
  }

  @Test
  fun thermalThrottlingAndMemoryPressureProtectDevicesWithoutLosingGeometry() {
    val highHw = sampleHardware(ramMb = 12000, availRamMb = 6000, cores = 8, maxTex = 8192)

    val hot = AdaptivePerformanceEngine.computeProfile(highHw, QualityPreset.HIGH_QUALITY, thermalOverride = ThermalLevel.SEVERE, memoryCritical = false)
    assertTrue(hot.thermalThrottled)
    assertTrue(hot.targetFps <= 30)
    assertFalse(hot.aoAllowed)
    assertEquals(ShadowQuality.LOW, hot.shadowCap)

    val critical = AdaptivePerformanceEngine.computeProfile(highHw, QualityPreset.HIGH_QUALITY, thermalOverride = ThermalLevel.CRITICAL, memoryCritical = true)
    assertTrue(critical.thermalThrottled)
    assertTrue(critical.memoryConstrained)
    assertFalse(critical.shadowsAllowed)
    assertEquals(512, critical.maxTextureResolution)
    assertTrue(critical.viewportRenderScale <= 0.6f)
  }

  @Test
  fun manualPresetsAndFpsDropScalingWorkAsExpected() {
    val midHw = sampleHardware(ramMb = 6000, availRamMb = 3000, cores = 8, maxTex = 4096)

    val perf = AdaptivePerformanceEngine.computeProfile(midHw, QualityPreset.PERFORMANCE, memoryCritical = false)
    val bal = AdaptivePerformanceEngine.computeProfile(midHw, QualityPreset.BALANCED, memoryCritical = false)
    val high = AdaptivePerformanceEngine.computeProfile(midHw, QualityPreset.HIGH_QUALITY, memoryCritical = false)

    assertEquals(HardwareTier.LOW, perf.effectiveTier)
    assertEquals(HardwareTier.MID, bal.effectiveTier)
    assertEquals(HardwareTier.HIGH, high.effectiveTier)

    val droppedFps = AdaptivePerformanceEngine.computeProfile(midHw, QualityPreset.AUTO, memoryCritical = false, measuredFps = 14)
    assertTrue(droppedFps.viewportRenderScale <= 0.75f)
    assertFalse(droppedFps.aoAllowed)

    // Non-destructive LOD overlay stride stays bounded
    assertEquals(1, AdaptivePerformanceEngine.recommendedOverlayStride(500, 1.0f))
    assertTrue(AdaptivePerformanceEngine.recommendedOverlayStride(120_000, 0.5f) in 2..8)
  }

  @Test
  fun deviceCapabilityDetectAndViewModelQualityPresetWorkOnAndroidContext() {
    val ctx = RuntimeEnvironment.getApplication()
    val profile = DeviceCapabilityEngine.detect(ctx)
    assertNotNull(profile)
    assertTrue(profile.cpuCores >= 1)
    assertTrue(profile.displayWidthPx >= 1)
    assertTrue(profile.displayHeightPx >= 1)

    val vm = StudioViewModel()
    vm.setQualityPreset(QualityPreset.PERFORMANCE)
    assertEquals(QualityPreset.PERFORMANCE, vm.uiState.value.settings.qualityPreset)
    assertEquals(HardwareTier.LOW, vm.uiState.value.adaptivePerformanceProfile.effectiveTier)

    vm.setQualityPreset(QualityPreset.HIGH_QUALITY)
    assertEquals(QualityPreset.HIGH_QUALITY, vm.uiState.value.settings.qualityPreset)
    assertEquals(HardwareTier.HIGH, vm.uiState.value.adaptivePerformanceProfile.effectiveTier)

    vm.setAdaptivePerformanceEnabled(false)
    assertFalse(vm.uiState.value.settings.adaptivePerformanceEnabled)
  }
}

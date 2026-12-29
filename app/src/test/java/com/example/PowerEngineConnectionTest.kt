package com.example

import android.content.ComponentName
import android.content.Context
import android.os.Parcel
import androidx.test.core.app.ApplicationProvider
import com.example.engine.power.AidlPowerEngineBinderClientFactory
import com.example.engine.power.PowerEngineConnectionManager
import com.example.engine.power.PowerEngineConnectionState
import com.example.engine.power.PowerEngineEndpointConfig
import com.example.engine.power.PowerEngineSecurityValidator
import com.example.engine.power.PowerEngineServiceListener
import com.example.engine.power.PowerEngineVerificationResult
import com.example.engine.power.aidl.IPowerEngineCallback
import com.example.engine.power.aidl.IPowerEngineService
import com.example.engine.power.aidl.PowerEngineTelemetry
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PowerEngineConnectionTest {

  private val validDigest =
    "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

  @Test
  fun unconfiguredEndpointRemainsDisconnectedAndNeverFakesSuccess() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val manager = PowerEngineConnectionManager(
      context = context,
      initialConfig = PowerEngineEndpointConfig.UNCONFIGURED,
      ioDispatcher = Dispatchers.Unconfined,
    )
    try {
      manager.start()
      manager.connect(manual = true)
      val snap = manager.state.value
      assertEquals(PowerEngineConnectionState.DISCONNECTED, snap.connectionState)
      assertFalse(snap.isConfigured)
      assertFalse(snap.isPackageInstalled)
      assertFalse(snap.certificateVerified)
      assertNull(snap.telemetry)
      assertTrue(snap.supportedProfiles.isEmpty())

      var reqAccepted = true
      var reqMessage = ""
      manager.requestPerformanceProfile("balanced") { accepted, msg ->
        reqAccepted = accepted
        reqMessage = msg
      }
      assertFalse(reqAccepted)
      assertTrue(reqMessage.contains("not connected", ignoreCase = true))
    } finally {
      manager.dispose()
    }
  }

  @Test
  fun securityValidatorNormalizesAndChecksCertificatesExplicitly() {
    val colonDigest = validDigest.chunked(2).joinToString(":").uppercase()
    assertEquals(validDigest, PowerEngineSecurityValidator.normalizeSha256(colonDigest))
    assertEquals(
      validDigest,
      PowerEngineSecurityValidator.verifyCertificateMatch(
        installedCertDigests = listOf(validDigest),
        allowedCertDigestsRaw = listOf(colonDigest),
      ),
    )
    val wrongDigest = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
    assertNull(
      PowerEngineSecurityValidator.verifyCertificateMatch(
        installedCertDigests = listOf(wrongDigest),
        allowedCertDigestsRaw = listOf(colonDigest),
      ),
    )

    val component = ComponentName("org.example.companion", "org.example.companion.Service")
    val explicitIntent = PowerEngineSecurityValidator.buildExplicitBindIntent(component)
    assertEquals(component, explicitIntent.component)
    assertNull(explicitIntent.action)
  }

  @Test
  fun securityValidatorRejectsSelfBindingAndMalformedIdentifiers() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val selfCfg = PowerEngineEndpointConfig(
      packageName = context.packageName,
      serviceClassName = "${context.packageName}.FakeService",
      allowedSigningCertSha256 = setOf(validDigest),
    )
    val selfResult = PowerEngineSecurityValidator.verifyEndpoint(context, selfCfg)
    assertTrue(selfResult is PowerEngineVerificationResult.Rejected)

    val badPkgCfg = PowerEngineEndpointConfig(
      packageName = "not_a_package",
      serviceClassName = "org.example.companion.Service",
      allowedSigningCertSha256 = setOf(validDigest),
    )
    assertTrue(PowerEngineSecurityValidator.verifyEndpoint(context, badPkgCfg) is PowerEngineVerificationResult.Rejected)

    val badCertCfg = PowerEngineEndpointConfig(
      packageName = "org.example.uninstalled",
      serviceClassName = "org.example.uninstalled.Service",
      allowedSigningCertSha256 = setOf("short-cert"),
    )
    assertTrue(PowerEngineSecurityValidator.verifyEndpoint(context, badCertCfg) is PowerEngineVerificationResult.Rejected)
  }

  @Test
  fun missingCompanionPackageReportsNotInstalledAndStaysDisconnected() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cfg = PowerEngineEndpointConfig(
      packageName = "org.example.notinstalled",
      serviceClassName = "org.example.notinstalled.PowerService",
      allowedSigningCertSha256 = setOf(validDigest),
    )
    val result = PowerEngineSecurityValidator.verifyEndpoint(context, cfg)
    assertTrue(result is PowerEngineVerificationResult.NotInstalled)

    val manager = PowerEngineConnectionManager(
      context = context,
      initialConfig = cfg,
      ioDispatcher = Dispatchers.Unconfined,
    )
    try {
      manager.connect(manual = true)
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      val snap = manager.state.value
      assertEquals(PowerEngineConnectionState.DISCONNECTED, snap.connectionState)
      assertTrue(snap.isConfigured)
      assertFalse(snap.isPackageInstalled)
      assertFalse(snap.certificateVerified)
    } finally {
      manager.dispose()
    }
  }

  @Test
  fun telemetryParcelableRoundTripsAndSanitizesOutOfBoundsValues() {
    val raw = PowerEngineTelemetry(
      cpuUsagePercent = 185f, // invalid > 100
      cpuCoreCount = 8,
      ramTotalMb = 8192L,
      ramAvailableMb = 4096L,
      thermalStatusCode = 1,
      thermalHeadroom = Float.NaN, // invalid
      batteryPercent = 76,
      batteryCharging = true,
      batteryTemperatureC = 34.5f,
      timestampMs = 123456L,
      activeProfileId = "balanced",
      metricScopeNote = "Standard Android telemetry",
    )
    val parcel = Parcel.obtain()
    try {
      raw.writeToParcel(parcel, 0)
      parcel.setDataPosition(0)
      val restored = PowerEngineTelemetry.CREATOR.createFromParcel(parcel)
      assertEquals(PowerEngineTelemetry.UNAVAILABLE_FLOAT, restored.cpuUsagePercent)
      assertEquals(8, restored.cpuCoreCount)
      assertEquals(8192L, restored.ramTotalMb)
      assertEquals(4096L, restored.ramAvailableMb)
      assertEquals(1, restored.thermalStatusCode)
      assertEquals("Light", restored.thermalStatusLabel)
      assertEquals(PowerEngineTelemetry.UNAVAILABLE_FLOAT, restored.thermalHeadroom)
      assertEquals(76, restored.batteryPercent)
      assertTrue(restored.batteryCharging)
      assertEquals(34.5f, restored.batteryTemperatureC, 0.01f)
      assertEquals("balanced", restored.activeProfileId)
    } finally {
      parcel.recycle()
    }
  }

  @Test
  fun aidlBinderClientFactoryConnectsStubAndDispatchesCallbacksAndProfiles() {
    var registeredCb: IPowerEngineCallback? = null
    var lastRequestedProfile: String? = null
    val stub = object : IPowerEngineService.Stub() {
      override fun getProtocolVersion(): Int = 1
      override fun getSupportedProfileIds(): Array<String> = arrayOf("battery_saver", "balanced", "performance")
      override fun getCurrentTelemetry(): PowerEngineTelemetry = PowerEngineTelemetry(
        cpuUsagePercent = 42.5f,
        cpuCoreCount = 8,
        ramTotalMb = 12288L,
        ramAvailableMb = 5120L,
        thermalStatusCode = 0,
        batteryPercent = 88,
        batteryCharging = false,
        batteryTemperatureC = 31.2f,
        activeProfileId = "balanced",
      )
      override fun requestPerformanceProfile(profileId: String?): Boolean {
        lastRequestedProfile = profileId
        return profileId == "performance"
      }
      override fun registerCallback(callback: IPowerEngineCallback?) {
        registeredCb = callback
      }
      override fun unregisterCallback(callback: IPowerEngineCallback?) {
        if (registeredCb === callback) registeredCb = null
      }
    }

    val factory = AidlPowerEngineBinderClientFactory()
    val client = factory.create(stub)
    assertNotNull(client)
    client!!
    assertEquals(1, client.getProtocolVersion())
    assertEquals(listOf("battery_saver", "balanced", "performance"), client.getSupportedProfiles().map { it.id })
    assertEquals(42.5f, client.getCurrentTelemetry()?.cpuUsagePercent ?: -1f, 0.01f)
    assertTrue(client.requestPerformanceProfile("performance"))
    assertEquals("performance", lastRequestedProfile)
    assertFalse(client.requestPerformanceProfile("unsupported"))

    var receivedTelemetry: PowerEngineTelemetry? = null
    var receivedProfile: String? = null
    var receivedNotice: String? = null
    client.registerListener(object : PowerEngineServiceListener {
      override fun onTelemetry(telemetry: PowerEngineTelemetry) {
        receivedTelemetry = telemetry
      }
      override fun onActiveProfileChanged(profileId: String) {
        receivedProfile = profileId
      }
      override fun onServiceNotice(message: String) {
        receivedNotice = message
      }
    })
    assertNotNull(registeredCb)
    registeredCb?.onTelemetryUpdated(PowerEngineTelemetry(batteryPercent = 65))
    registeredCb?.onActiveProfileChanged("performance")
    registeredCb?.onServiceNotice("Thermal headroom normal")
    assertEquals(65, receivedTelemetry?.batteryPercent)
    assertEquals("performance", receivedProfile)
    assertEquals("Thermal headroom normal", receivedNotice)

    client.unregisterListener()
    assertNull(registeredCb)
  }
}

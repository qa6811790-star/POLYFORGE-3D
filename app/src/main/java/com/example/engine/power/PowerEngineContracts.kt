package com.example.engine.power

import android.os.IBinder
import android.os.RemoteException
import com.example.engine.power.aidl.IPowerEngineCallback
import com.example.engine.power.aidl.IPowerEngineService
import com.example.engine.power.aidl.PowerEngineTelemetry

/**
 * Explicit connection lifecycle states for the external POLYFORGE POWER ENGINE service.
 */
enum class PowerEngineConnectionState(val label: String) {
  DISCONNECTED("Disconnected"),
  CONNECTING("Connecting"),
  CONNECTED("Connected"),
  CONNECTION_ERROR("Connection Error"),
}

/**
 * Explicit endpoint configuration for the separate POLYFORGE POWER ENGINE APK.
 *
 * Intentionally defaults to empty values so POLYFORGE never invents a companion package
 * name, service class name, or signing certificate. Supply the verified values once the
 * real companion APK is built and signed.
 */
data class PowerEngineEndpointConfig(
  val packageName: String = "",
  val serviceClassName: String = "",
  val allowedSigningCertSha256: Set<String> = emptySet(),
  val minProtocolVersion: Int = 1,
) {
  val isConfigured: Boolean
    get() = packageName.isNotBlank() &&
      serviceClassName.isNotBlank() &&
      allowedSigningCertSha256.any { it.isNotBlank() }

  companion object {
    val UNCONFIGURED = PowerEngineEndpointConfig()
  }
}

/**
 * UI-friendly description of a performance profile advertised by the companion service.
 */
data class PowerEngineProfileOption(
  val id: String,
  val label: String,
)

/**
 * Read-only telemetry interface for consumers (ViewModel, adaptive policy, diagnostics)
 * covering CPU, RAM, thermal, and battery signals provided via standard Android APIs.
 */
interface PowerEngineTelemetryProvider {
  fun readCpuSummary(): PowerEngineCpuInfo?
  fun readRamSummary(): PowerEngineRamInfo?
  fun readThermalSummary(): PowerEngineThermalInfo?
  fun readBatterySummary(): PowerEngineBatteryInfo?
}

data class PowerEngineCpuInfo(
  val usagePercent: Float?,
  val coreCount: Int?,
)

data class PowerEngineRamInfo(
  val totalMb: Long?,
  val availableMb: Long?,
)

data class PowerEngineThermalInfo(
  val statusCode: Int?,
  val statusLabel: String,
  val headroom: Float?,
)

data class PowerEngineBatteryInfo(
  val percent: Int?,
  val charging: Boolean,
  val temperatureC: Float?,
)

/**
 * Immutable connection & telemetry snapshot observed by POLYFORGE Settings and ViewModel.
 */
data class PowerEngineSnapshot(
  val connectionState: PowerEngineConnectionState = PowerEngineConnectionState.DISCONNECTED,
  val statusMessage: String = "Power Engine endpoint not configured. POLYFORGE is running standalone.",
  val isConfigured: Boolean = false,
  val isPackageInstalled: Boolean = false,
  val certificateVerified: Boolean = false,
  val endpointPackageName: String = "",
  val endpointServiceClassName: String = "",
  val protocolVersion: Int? = null,
  val telemetry: PowerEngineTelemetry? = null,
  val supportedProfiles: List<PowerEngineProfileOption> = emptyList(),
  val activeProfileId: String? = null,
  val lastProfileRequestResult: String? = null,
  val reconnectAttempt: Int = 0,
  val lastError: String? = null,
  val lastUpdatedMs: Long = 0L,
) : PowerEngineTelemetryProvider {

  override fun readCpuSummary(): PowerEngineCpuInfo? {
    val t = telemetry ?: return null
    if (!t.hasCpuInfo) return null
    return PowerEngineCpuInfo(
      usagePercent = t.cpuUsagePercent.takeIf { it.isFinite() && it in 0f..100f },
      coreCount = t.cpuCoreCount.takeIf { it > 0 },
    )
  }

  override fun readRamSummary(): PowerEngineRamInfo? {
    val t = telemetry ?: return null
    if (!t.hasRamInfo) return null
    return PowerEngineRamInfo(
      totalMb = t.ramTotalMb.takeIf { it > 0L },
      availableMb = t.ramAvailableMb.takeIf { it >= 0L },
    )
  }

  override fun readThermalSummary(): PowerEngineThermalInfo? {
    val t = telemetry ?: return null
    if (!t.hasThermalInfo) return null
    return PowerEngineThermalInfo(
      statusCode = t.thermalStatusCode.takeIf { it in 0..6 },
      statusLabel = t.thermalStatusLabel,
      headroom = t.thermalHeadroom.takeIf { it.isFinite() && it >= 0f },
    )
  }

  override fun readBatterySummary(): PowerEngineBatteryInfo? {
    val t = telemetry ?: return null
    if (!t.hasBatteryInfo) return null
    return PowerEngineBatteryInfo(
      percent = t.batteryPercent.takeIf { it in 0..100 },
      charging = t.batteryCharging,
      temperatureC = t.batteryTemperatureC.takeIf { it.isFinite() && it > -30f },
    )
  }
}

/**
 * Callback surface invoked on Binder callbacks from the companion service.
 */
interface PowerEngineServiceListener {
  fun onTelemetry(telemetry: PowerEngineTelemetry)
  fun onActiveProfileChanged(profileId: String)
  fun onServiceNotice(message: String)
}

/**
 * Abstraction over the raw Binder/AIDL interface so the connection manager never depends on
 * a hardcoded external package name. Swap this single adapter when integrating the final
 * POLYFORGE POWER ENGINE companion APK contract.
 */
interface PowerEngineBinderClient {
  @Throws(RemoteException::class, SecurityException::class)
  fun getProtocolVersion(): Int

  @Throws(RemoteException::class, SecurityException::class)
  fun getSupportedProfiles(): List<PowerEngineProfileOption>

  @Throws(RemoteException::class, SecurityException::class)
  fun getCurrentTelemetry(): PowerEngineTelemetry?

  @Throws(RemoteException::class, SecurityException::class)
  fun requestPerformanceProfile(profileId: String): Boolean

  @Throws(RemoteException::class, SecurityException::class)
  fun registerListener(listener: PowerEngineServiceListener)

  fun unregisterListener()
}

fun interface PowerEngineBinderClientFactory {
  fun create(binder: IBinder): PowerEngineBinderClient?
}

/**
 * Default adapter backed by the client-side AIDL contract in com.example.engine.power.aidl.
 * Rejects any IBinder that does not implement the expected interface descriptor.
 */
class AidlPowerEngineBinderClientFactory : PowerEngineBinderClientFactory {
  override fun create(binder: IBinder): PowerEngineBinderClient? {
    val service = runCatching {
      val descriptor = binder.interfaceDescriptor
      if (descriptor != null && descriptor != IPowerEngineService.DESCRIPTOR) {
        return null
      }
      IPowerEngineService.Stub.asInterface(binder)
    }.getOrNull() ?: return null
    return AidlPowerEngineBinderClient(service)
  }
}

private class AidlPowerEngineBinderClient(
  private val service: IPowerEngineService,
) : PowerEngineBinderClient {
  private var registeredCallback: IPowerEngineCallback.Stub? = null

  override fun getProtocolVersion(): Int = service.protocolVersion

  override fun getSupportedProfiles(): List<PowerEngineProfileOption> {
    val ids = service.supportedProfileIds ?: return emptyList()
    return ids.mapNotNull { raw ->
      val clean = raw?.trim().orEmpty().take(64)
      if (clean.isEmpty()) null
      else PowerEngineProfileOption(
        id = clean,
        label = clean.replace('_', ' ').replace('-', ' ')
          .split(' ')
          .filter { it.isNotBlank() }
          .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
          .ifBlank { clean },
      )
    }.distinctBy { it.id }
  }

  override fun getCurrentTelemetry(): PowerEngineTelemetry? {
    return service.currentTelemetry?.sanitized()
  }

  override fun requestPerformanceProfile(profileId: String): Boolean {
    return service.requestPerformanceProfile(profileId)
  }

  override fun registerListener(listener: PowerEngineServiceListener) {
    unregisterListener()
    val stub = object : IPowerEngineCallback.Stub() {
      override fun onTelemetryUpdated(telemetry: PowerEngineTelemetry?) {
        if (telemetry != null) listener.onTelemetry(telemetry.sanitized())
      }

      override fun onActiveProfileChanged(profileId: String?) {
        if (!profileId.isNullOrBlank()) listener.onActiveProfileChanged(profileId.take(64))
      }

      override fun onServiceNotice(message: String?) {
        if (!message.isNullOrBlank()) listener.onServiceNotice(message.take(160))
      }
    }
    service.registerCallback(stub)
    registeredCallback = stub
  }

  override fun unregisterListener() {
    val existing = registeredCallback ?: return
    registeredCallback = null
    runCatching { service.unregisterCallback(existing) }
  }
}

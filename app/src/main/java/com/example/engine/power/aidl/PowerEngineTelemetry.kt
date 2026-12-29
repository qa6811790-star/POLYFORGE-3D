package com.example.engine.power.aidl

import android.os.Parcel
import android.os.Parcelable

/**
 * Parcelable telemetry snapshot transferred over Binder/AIDL from the separate
 * POLYFORGE POWER ENGINE companion service.
 *
 * Uses negative sentinel values (-1 / -1f / -1L) when a metric is unavailable on the
 * device or not permitted by standard Android APIs (no root or unrestricted hardware claims).
 */
data class PowerEngineTelemetry(
  val cpuUsagePercent: Float = UNAVAILABLE_FLOAT,
  val cpuCoreCount: Int = UNAVAILABLE_INT,
  val ramTotalMb: Long = UNAVAILABLE_LONG,
  val ramAvailableMb: Long = UNAVAILABLE_LONG,
  val thermalStatusCode: Int = UNAVAILABLE_INT,
  val thermalHeadroom: Float = UNAVAILABLE_FLOAT,
  val batteryPercent: Int = UNAVAILABLE_INT,
  val batteryCharging: Boolean = false,
  val batteryTemperatureC: Float = UNAVAILABLE_FLOAT,
  val timestampMs: Long = 0L,
  val activeProfileId: String = "",
  val metricScopeNote: String = "",
) : Parcelable {

  val hasCpuInfo: Boolean
    get() = cpuUsagePercent.isFinite() && cpuUsagePercent in 0f..100f || cpuCoreCount > 0

  val hasRamInfo: Boolean
    get() = ramTotalMb > 0L || ramAvailableMb >= 0L

  val hasThermalInfo: Boolean
    get() = thermalStatusCode >= 0 || (thermalHeadroom.isFinite() && thermalHeadroom >= 0f)

  val hasBatteryInfo: Boolean
    get() = batteryPercent in 0..100 || (batteryTemperatureC.isFinite() && batteryTemperatureC > -50f)

  val thermalStatusLabel: String
    get() = when (thermalStatusCode) {
      0 -> "Normal"
      1 -> "Light"
      2 -> "Moderate"
      3 -> "Severe"
      4 -> "Critical"
      5 -> "Emergency"
      6 -> "Shutdown"
      else -> "Unavailable"
    }

  override fun describeContents(): Int = 0

  override fun writeToParcel(dest: Parcel, flags: Int) {
    dest.writeFloat(cpuUsagePercent)
    dest.writeInt(cpuCoreCount)
    dest.writeLong(ramTotalMb)
    dest.writeLong(ramAvailableMb)
    dest.writeInt(thermalStatusCode)
    dest.writeFloat(thermalHeadroom)
    dest.writeInt(batteryPercent)
    dest.writeInt(if (batteryCharging) 1 else 0)
    dest.writeFloat(batteryTemperatureC)
    dest.writeLong(timestampMs)
    dest.writeString(activeProfileId)
    dest.writeString(metricScopeNote)
  }

  /**
   * Sanitizes values received across IPC boundaries before exposing them to UI or engine logic.
   */
  fun sanitized(): PowerEngineTelemetry = copy(
    cpuUsagePercent = if (cpuUsagePercent.isFinite() && cpuUsagePercent in 0f..100f) cpuUsagePercent else UNAVAILABLE_FLOAT,
    cpuCoreCount = if (cpuCoreCount in 1..256) cpuCoreCount else UNAVAILABLE_INT,
    ramTotalMb = if (ramTotalMb in 1L..1_048_576L) ramTotalMb else UNAVAILABLE_LONG,
    ramAvailableMb = if (ramAvailableMb in 0L..1_048_576L) ramAvailableMb else UNAVAILABLE_LONG,
    thermalStatusCode = if (thermalStatusCode in 0..6) thermalStatusCode else UNAVAILABLE_INT,
    thermalHeadroom = if (thermalHeadroom.isFinite() && thermalHeadroom in 0f..10f) thermalHeadroom else UNAVAILABLE_FLOAT,
    batteryPercent = if (batteryPercent in 0..100) batteryPercent else UNAVAILABLE_INT,
    batteryTemperatureC = if (batteryTemperatureC.isFinite() && batteryTemperatureC in -30f..120f) batteryTemperatureC else UNAVAILABLE_FLOAT,
    timestampMs = timestampMs.coerceAtLeast(0L),
    activeProfileId = activeProfileId.take(64),
    metricScopeNote = metricScopeNote.take(160),
  )

  companion object {
    const val UNAVAILABLE_INT = -1
    const val UNAVAILABLE_LONG = -1L
    const val UNAVAILABLE_FLOAT = -1f

    @JvmField
    val CREATOR: Parcelable.Creator<PowerEngineTelemetry> =
      object : Parcelable.Creator<PowerEngineTelemetry> {
        override fun createFromParcel(source: Parcel): PowerEngineTelemetry {
          return PowerEngineTelemetry(
            cpuUsagePercent = source.readFloat(),
            cpuCoreCount = source.readInt(),
            ramTotalMb = source.readLong(),
            ramAvailableMb = source.readLong(),
            thermalStatusCode = source.readInt(),
            thermalHeadroom = source.readFloat(),
            batteryPercent = source.readInt(),
            batteryCharging = source.readInt() != 0,
            batteryTemperatureC = source.readFloat(),
            timestampMs = source.readLong(),
            activeProfileId = source.readString().orEmpty(),
            metricScopeNote = source.readString().orEmpty(),
          ).sanitized()
        }

        override fun newArray(size: Int): Array<PowerEngineTelemetry?> = arrayOfNulls(size)
      }
  }
}

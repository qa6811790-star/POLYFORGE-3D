package com.example.engine.diagnostics

import android.app.ActivityManager
import android.content.Context
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

data class MemoryBudgetSnapshot(
  val totalRamMb: Long,
  val availableRamMb: Long,
  val heapMaxMb: Long,
  val heapUsedMb: Long,
  val heapFreeMb: Long,
  val isLowRamDevice: Boolean,
  val lowMemoryFlag: Boolean,
  val recommendedImportLimitBytes: Long,
) {
  val isConstrained: Boolean
    get() = isLowRamDevice || lowMemoryFlag || heapFreeMb in 0L..48L || (availableRamMb in 1L..512L)
}

/**
 * Central, leak-free memory management and pressure dispatcher wired to Activity.onTrimMemory / onLowMemory.
 * Holds only WeakReferences so views, renderers, and ViewModels are never retained.
 * Also enforces RAM-aware import budgets and prevents concurrent heavy imports from exhausting memory.
 */
object MemoryPressureMonitor {
  fun interface Listener {
    fun onMemoryPressure(critical: Boolean)
  }

  private const val MIN_IMPORT_LIMIT_BYTES = 8L * 1024L * 1024L    // 8 MB minimum floor
  private const val HARD_IMPORT_LIMIT_BYTES = 64L * 1024L * 1024L  // 64 MB mobile hard cap
  private const val MB = 1024L * 1024L

  private val listeners = CopyOnWriteArrayList<WeakReference<Listener>>()
  private val heavyImportActive = AtomicBoolean(false)
  @Volatile private var lastPressureCritical: Boolean = false

  fun register(listener: Listener) {
    pruneDead()
    if (listeners.none { it.get() === listener }) {
      listeners.add(WeakReference(listener))
    }
  }

  fun unregister(listener: Listener) {
    listeners.removeAll { it.get() == null || it.get() === listener }
  }

  fun dispatch(critical: Boolean) {
    lastPressureCritical = critical
    pruneDead()
    for (ref in listeners) {
      ref.get()?.let { listener ->
        runCatching { listener.onMemoryPressure(critical) }
      }
    }
  }

  fun isLastPressureCritical(): Boolean = lastPressureCritical

  /** Concurrency gate so two heavy model imports cannot exhaust memory simultaneously. */
  fun tryAcquireHeavyImport(): Boolean = heavyImportActive.compareAndSet(false, true)

  fun releaseHeavyImport() {
    heavyImportActive.set(false)
  }

  fun isHeavyImportActive(): Boolean = heavyImportActive.get()

  /** Measures real JVM heap + system RAM headroom safely across all Android API levels. */
  fun snapshot(context: Context? = null): MemoryBudgetSnapshot {
    val rt = Runtime.getRuntime()
    val heapMax = rt.maxMemory().coerceAtLeast(1L)
    val heapAllocated = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
    val heapFree = (heapMax - heapAllocated).coerceAtLeast(0L)

    var totalRamMb = 0L
    var availRamMb = 0L
    var isLowRam = false
    var lowMemFlag = false

    if (context != null) {
      runCatching {
        val appCtx = context.applicationContext ?: context
        val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
          val info = ActivityManager.MemoryInfo()
          am.getMemoryInfo(info)
          totalRamMb = (info.totalMem / MB).coerceAtLeast(0L)
          availRamMb = (info.availMem / MB).coerceAtLeast(0L)
          lowMemFlag = info.lowMemory
          isLowRam = runCatching { am.isLowRamDevice }.getOrDefault(false)
        }
      }
    }

    // Reserve headroom for decoding, mesh arrays, GPU uploads, and UI.
    // Raw import buffer should stay well below free heap (~25% of free heap).
    val heapBudget = (heapFree / 4L)
    val ramBudget = if (availRamMb > 0L) (availRamMb * MB) / 8L else HARD_IMPORT_LIMIT_BYTES
    val pressureDivisor = if (lastPressureCritical || lowMemFlag) 2L else 1L
    val computed = (minOf(heapBudget, ramBudget) / pressureDivisor)
      .coerceIn(MIN_IMPORT_LIMIT_BYTES, HARD_IMPORT_LIMIT_BYTES)

    return MemoryBudgetSnapshot(
      totalRamMb = totalRamMb,
      availableRamMb = availRamMb,
      heapMaxMb = heapMax / MB,
      heapUsedMb = heapAllocated / MB,
      heapFreeMb = heapFree / MB,
      isLowRamDevice = isLowRam,
      lowMemoryFlag = lowMemFlag,
      recommendedImportLimitBytes = computed,
    )
  }

  /** Returns the safe import byte cap bounded by both caller preference and device RAM headroom. */
  fun effectiveImportLimitBytes(context: Context?, requestedMaxBytes: Long): Long {
    if (requestedMaxBytes <= 0L) return MIN_IMPORT_LIMIT_BYTES
    val snap = snapshot(context)
    return minOf(requestedMaxBytes, snap.recommendedImportLimitBytes).coerceAtLeast(MIN_IMPORT_LIMIT_BYTES)
  }

  /** Checks whether allocating [requiredBytes] leaves a reasonable safety cushion in JVM heap. */
  fun canAllocateBytes(requiredBytes: Long, safetyFactor: Int = 2): Boolean {
    if (requiredBytes <= 0L) return true
    val rt = Runtime.getRuntime()
    val used = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
    val free = (rt.maxMemory() - used).coerceAtLeast(0L)
    val needed = requiredBytes.coerceAtMost(Long.MAX_VALUE / maxOf(1, safetyFactor)) * maxOf(1, safetyFactor)
    return free > needed
  }

  private fun pruneDead() {
    listeners.removeAll { it.get() == null }
  }
}

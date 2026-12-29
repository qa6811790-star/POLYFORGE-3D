package com.example.engine.diagnostics

import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Lightweight, leak-free memory pressure dispatcher wired to Activity.onTrimMemory / onLowMemory.
 * Holds only WeakReferences so views, renderers, and ViewModels are never retained.
 */
object MemoryPressureMonitor {
  fun interface Listener {
    fun onMemoryPressure(critical: Boolean)
  }

  private val listeners = CopyOnWriteArrayList<WeakReference<Listener>>()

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
    pruneDead()
    for (ref in listeners) {
      ref.get()?.let { listener ->
        runCatching { listener.onMemoryPressure(critical) }
      }
    }
  }

  private fun pruneDead() {
    listeners.removeAll { it.get() == null }
  }
}

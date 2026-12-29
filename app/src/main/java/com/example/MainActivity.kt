package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.engine.diagnostics.CrashLogger
import com.example.ui.StudioScreen
import com.example.ui.components.PolyforgeSplashOverlay
import com.example.ui.theme.AI3DStudioTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    CrashLogger.install(applicationContext)
    com.example.engine.device.DeviceCapabilityEngine.startThermalMonitoring(applicationContext)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
    )
    setContent {
      AI3DStudioTheme {
        var showSplash by rememberSaveable { mutableStateOf(true) }
        Box(modifier = Modifier.fillMaxSize()) {
          StudioScreen()
          if (showSplash) {
            PolyforgeSplashOverlay(
              onFinished = { showSplash = false },
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }
    }
  }

  override fun onDestroy() {
    com.example.engine.device.DeviceCapabilityEngine.stopThermalMonitoring()
    super.onDestroy()
  }

  @Suppress("DEPRECATION")
  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    // Android constants: RUNNING_MODERATE=5, RUNNING_LOW=10, RUNNING_CRITICAL=15,
    // UI_HIDDEN=20, BACKGROUND=40, MODERATE=60, COMPLETE=80.
    // Treating >= RUNNING_CRITICAL as critical wrongly wiped caches on every app minimize (UI_HIDDEN=20).
    val critical = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
      level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE
    com.example.engine.device.AdaptivePerformanceEngine.onMemoryPressure(critical)
    com.example.engine.diagnostics.MemoryPressureMonitor.dispatch(critical)
  }

  override fun onLowMemory() {
    super.onLowMemory()
    com.example.engine.device.AdaptivePerformanceEngine.onMemoryPressure(true)
    com.example.engine.diagnostics.MemoryPressureMonitor.dispatch(critical = true)
  }
}

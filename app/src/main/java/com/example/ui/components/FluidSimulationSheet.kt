package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.fluid.BakedFluidCache
import com.example.engine.fluid.FluidEmitterKind
import com.example.engine.fluid.FluidQuality
import com.example.engine.fluid.FluidSimMode
import com.example.engine.fluid.FluidSimSettings
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun FluidSimulationSheet(
  settings: FluidSimSettings,
  cache: BakedFluidCache?,
  isBaking: Boolean,
  bakeProgress: Float,
  scrubFrame: Int,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onUpdateSettings: ((FluidSimSettings) -> FluidSimSettings) -> Unit,
  onBake: (Int) -> Unit,
  onCancelBake: () -> Unit,
  onScrubCache: (Int) -> Unit,
  onExportObj: () -> Unit,
) {
  Box(modifier = Modifier.fillMaxSize().background(StudioBgDeep.copy(alpha = 0.88f)).padding(10.dp)) {
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = StudioPanel,
      border = BorderStroke(1.dp, StudioBorder),
      modifier = Modifier.fillMaxSize(),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          modifier = Modifier.fillMaxWidth().background(StudioSurface).padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.WaterDrop, contentDescription = "Fluid Simulation", tint = StudioBlue, modifier = Modifier.size(20.dp))
            Text("Fluid & Smoke Simulation", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          }
          Row {
            IconButton(onClick = onExportObj, enabled = cache != null, modifier = Modifier.testTag("fluid_export_btn")) {
              Icon(Icons.Rounded.Download, contentDescription = "Export fluid OBJ", tint = StudioTextPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("fluid_close_btn")) {
              Icon(Icons.Rounded.Close, contentDescription = "Close fluid panel", tint = StudioTextPrimary)
            }
          }
        }

        Column(
          modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Mode switcher (Liquid vs Smoke)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FluidSimMode.entries.forEach { m ->
              val sel = settings.mode == m
              Box(
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (sel) StudioCyan.copy(alpha = 0.22f) else StudioSurface)
                  .border(1.dp, if (sel) StudioCyan else StudioBorder, RoundedCornerShape(8.dp))
                  .clickable { onUpdateSettings { it.copy(mode = m) } }
                  .padding(vertical = 8.dp)
                  .testTag("fluid_mode_${m.name.lowercase()}"),
                contentAlignment = Alignment.Center,
              ) { Text(m.label, style = MaterialTheme.typography.labelMedium, color = if (sel) StudioCyan else StudioTextSecondary) }
            }
          }

          if (settings.mode == FluidSimMode.LIQUID) {
            Text("Emitter Type", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FluidEmitterKind.entries.forEach { e ->
                val sel = settings.emitter == e
                Box(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (sel) StudioOrangeDim else StudioSurface)
                    .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
                    .clickable { onUpdateSettings { it.copy(emitter = e) } }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                  contentAlignment = Alignment.Center,
                ) { Text(e.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
              }
            }
          }

          // Quality Tier
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Quality:", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
            FluidQuality.entries.forEach { q ->
              val sel = settings.quality == q
              Box(
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(7.dp))
                  .background(if (sel) StudioOrangeDim else StudioSurface)
                  .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                  .clickable { onUpdateSettings { it.copy(quality = q) } }
                  .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
              ) { Text(if (settings.mode == FluidSimMode.LIQUID) "${q.label} (${q.maxParticles})" else "${q.label} (${q.smokeRes}²)", style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextSecondary) }
            }
          }

          // Sliders
          Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              FluidSlider("Viscosity", settings.viscosity, 0.02f..0.95f) { v -> onUpdateSettings { it.copy(viscosity = v) } }
              FluidSlider("Flow Speed", settings.flowSpeed, 0.3f..3.0f) { v -> onUpdateSettings { it.copy(flowSpeed = v) } }
              FluidSlider("Density", settings.density, 0.4f..2.2f) { v -> onUpdateSettings { it.copy(density = v) } }
              FluidSlider("Gravity", settings.gravity, -18f..0f) { v -> onUpdateSettings { it.copy(gravity = v) } }
              FluidSlider("Wind", settings.windStrength, -2.5f..2.5f) { v -> onUpdateSettings { it.copy(windStrength = v) } }
              FluidSlider("Container", settings.containerSize, 1.4f..4.5f) { v -> onUpdateSettings { it.copy(containerSize = v) } }
              if (settings.mode == FluidSimMode.LIQUID) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                  Text("Foam & Splash Tracking", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                  Switch(checked = settings.enableFoam, onCheckedChange = { v -> onUpdateSettings { it.copy(enableFoam = v) } }, colors = SwitchDefaults.colors(checkedThumbColor = StudioCyan))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                  Text("Scene Object Collisions", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                  Switch(checked = settings.enableSceneCollision, onCheckedChange = { v -> onUpdateSettings { it.copy(enableSceneCollision = v) } }, colors = SwitchDefaults.colors(checkedThumbColor = StudioCyan))
                }
              }
            }
          }

          if (isBaking) {
            Button(
              onClick = onCancelBake,
              colors = ButtonDefaults.buttonColors(containerColor = StudioDanger.copy(alpha = 0.25f), contentColor = StudioDanger),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("Cancel Simulation Bake", style = MaterialTheme.typography.labelMedium)
            }
            LinearProgressIndicator(progress = { bakeProgress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = StudioBlue)
          } else {
            Button(
              onClick = { onBake(40) },
              colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
              modifier = Modifier.fillMaxWidth().testTag("fluid_bake_btn"),
            ) { Text("Bake ${settings.mode.label} (40 Frames)", style = MaterialTheme.typography.labelMedium) }
          }

          if (cache != null && cache.frames.isNotEmpty()) {
            val activeFrame = cache.frameAt(scrubFrame)
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  "Cached ${cache.frames.size}f • Active: ${activeFrame?.particleCount ?: 0} • Foam: ${activeFrame?.foamCount ?: 0}",
                  style = StudioMonoStyle,
                  color = StudioSuccess,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text("F$scrubFrame", style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(34.dp))
                  Slider(
                    value = scrubFrame.toFloat().coerceIn(0f, (cache.frames.size - 1).toFloat()),
                    onValueChange = { onScrubCache(it.toInt()) },
                    valueRange = 0f..(cache.frames.size - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = StudioBlue, activeTrackColor = StudioBlue),
                  )
                }
              }
            }
          }

          statusMessage?.let { Text(it, style = StudioMonoStyle, color = StudioGold) }
        }
      }
    }
  }
}

@Composable
private fun FluidSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, modifier = Modifier.width(68.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      modifier = Modifier.weight(1f),
      colors = SliderDefaults.colors(thumbColor = StudioBlue, activeTrackColor = StudioBlue),
    )
    Text(String.format("%.2f", value), style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(42.dp))
  }
}

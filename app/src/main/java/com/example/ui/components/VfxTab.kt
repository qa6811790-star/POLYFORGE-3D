package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.vfx.VfxPreset
import com.example.engine.vfx.VfxSettings
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun VfxTab(
  settings: VfxSettings,
  onUpdateSettings: ((VfxSettings) -> VfxSettings) -> Unit,
  onTriggerExplosion: () -> Unit,
  onResetVfx: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, if (settings.enabled) StudioOrange else StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text("GPU VFX & Fluids", style = MaterialTheme.typography.titleSmall, color = if (settings.enabled) StudioOrange else StudioTextPrimary)
            Text("Real-time GLSL soft point-sprites. Particle fluid approx — optional cloud URL below for VDB/volumetrics.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
          }
          Switch(
            checked = settings.enabled,
            onCheckedChange = { on -> onUpdateSettings { it.copy(enabled = on) } },
            colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange),
            modifier = Modifier.testTag("vfx_enable_switch"),
          )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Button(
            onClick = { onUpdateSettings { it.copy(enabled = true, playing = !it.playing) } },
            modifier = Modifier.weight(1f).height(36.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
          ) { Text(if (settings.playing) "Pause" else "Play", style = MaterialTheme.typography.labelMedium) }
          Button(
            onClick = onTriggerExplosion,
            modifier = Modifier.weight(1f).height(36.dp).testTag("vfx_explosion_button"),
            colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
          ) { Text("Explode!", style = MaterialTheme.typography.labelMedium) }
          Button(
            onClick = onResetVfx,
            modifier = Modifier.height(36.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
          ) { Text("Reset", style = MaterialTheme.typography.labelSmall) }
        }
      }
    }

    // Presets
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Effect Preset", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          VfxPreset.entries.forEach { preset ->
            val sel = settings.preset == preset
            Box(
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(7.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                .clickable { onUpdateSettings { it.copy(preset = preset, enabled = true) } }
                .padding(vertical = 8.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(preset.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
            }
          }
        }
      }
    }

    // Parameters
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        VfxSlider("Particle Count", settings.particleCount.toFloat(), 48f..640f) { v -> onUpdateSettings { it.copy(particleCount = v.toInt()) } }
        VfxSlider("Speed", settings.speed, 0.2f..2.5f) { v -> onUpdateSettings { it.copy(speed = v) } }
        VfxSlider("Particle Size", settings.particleSize, 0.4f..2.4f) { v -> onUpdateSettings { it.copy(particleSize = v) } }
        VfxSlider("Smoke Density", settings.smokeDensity, 0.1f..1.4f) { v -> onUpdateSettings { it.copy(smokeDensity = v) } }
        VfxSlider("Fire Intensity", settings.fireIntensity, 0.3f..1.8f) { v -> onUpdateSettings { it.copy(fireIntensity = v) } }
        VfxSlider("Wind Strength", settings.windStrength, 0f..5.0f) { v -> onUpdateSettings { it.copy(windStrength = v) } }
        VfxSlider("Wind Angle (°)", settings.windDirDeg, 0f..360f) { v -> onUpdateSettings { it.copy(windDirDeg = v) } }
      }
    }

    // Optional Cloud Volumetric hook
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Cloud Volumetric Solver (Optional)", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        OutlinedTextField(
          value = settings.cloudVolumeEndpointUrl,
          onValueChange = { url -> onUpdateSettings { it.copy(cloudVolumeEndpointUrl = url) } },
          label = { Text("OpenVDB / Fluid API URL", style = MaterialTheme.typography.labelSmall) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }
}

@Composable
private fun VfxSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      Text(String.format("%.2f", value), style = StudioMonoStyle, color = StudioTextPrimary)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange),
    )
  }
}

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
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Stop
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
import com.example.engine.cloth.BakedClothCache
import com.example.engine.cloth.ClothPinMode
import com.example.engine.cloth.ClothQuality
import com.example.engine.cloth.ClothSimSettings
import com.example.engine.cloth.FabricPreset
import com.example.engine.cloth.GarmentType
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
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun ClothSimulationSheet(
  settings: ClothSimSettings,
  cache: BakedClothCache?,
  isBaking: Boolean,
  bakeProgress: Float,
  scrubFrame: Int,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onUpdateSettings: ((ClothSimSettings) -> ClothSimSettings) -> Unit,
  onCreateGarment: () -> Unit,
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
            Icon(Icons.Rounded.Checkroom, contentDescription = "Cloth Simulation", tint = StudioCyan, modifier = Modifier.size(20.dp))
            Text("Cloth Physics & Garments", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          }
          Row {
            IconButton(onClick = onExportObj, enabled = cache != null, modifier = Modifier.testTag("cloth_export_btn")) {
              Icon(Icons.Rounded.Download, contentDescription = "Export cloth OBJ", tint = StudioTextPrimary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("cloth_close_btn")) {
              Icon(Icons.Rounded.Close, contentDescription = "Close cloth panel", tint = StudioTextPrimary)
            }
          }
        }

        Column(
          modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Garments
          Text("Garment", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GarmentType.entries.forEach { g ->
              val sel = settings.garment == g
              Box(
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (sel) StudioOrangeDim else StudioSurface)
                  .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
                  .clickable { onUpdateSettings { it.copy(garment = g, pinMode = g.defaultPin) } }
                  .padding(horizontal = 10.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
              ) { Text(g.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
            }
          }

          // Fabric Presets
          Text("Fabric Preset", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FabricPreset.entries.forEach { p ->
              val sel = settings.preset == p
              Box(
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(7.dp))
                  .background(if (sel) StudioCyan.copy(alpha = 0.2f) else StudioSurface)
                  .border(1.dp, if (sel) StudioCyan else StudioBorder, RoundedCornerShape(7.dp))
                  .clickable {
                    onUpdateSettings {
                      it.copy(
                        preset = p,
                        stiffness = p.stiffness,
                        bendStiffness = p.bendStiffness,
                        stretchResistance = p.stretchResistance,
                        damping = p.damping,
                      )
                    }
                  }
                  .padding(horizontal = 9.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
              ) { Text(p.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioCyan else StudioTextSecondary) }
            }
          }

          // Pinning & Quality
          Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ClothPinMode.entries.forEach { pin ->
              val sel = settings.pinMode == pin
              Box(
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(7.dp))
                  .background(if (sel) StudioSurfaceElevated else StudioSurface)
                  .border(1.dp, if (sel) StudioGold else StudioBorder, RoundedCornerShape(7.dp))
                  .clickable { onUpdateSettings { it.copy(pinMode = pin) } }
                  .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
              ) { Text(pin.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioGold else StudioTextSecondary) }
            }
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Quality:", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
            ClothQuality.entries.forEach { q ->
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
              ) { Text("${q.label} (${q.resolution})", style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextSecondary) }
            }
          }

          // Physics sliders
          Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              ClothSlider("Gravity", settings.gravity, -20f..0f) { v -> onUpdateSettings { it.copy(gravity = v) } }
              ClothSlider("Wind", settings.windStrength, 0f..14f) { v -> onUpdateSettings { it.copy(windStrength = v) } }
              ClothSlider("Stiffness", settings.stiffness, 0.1f..1.0f) { v -> onUpdateSettings { it.copy(stiffness = v) } }
              ClothSlider("Bending", settings.bendStiffness, 0.05f..0.85f) { v -> onUpdateSettings { it.copy(bendStiffness = v) } }
              ClothSlider("Stretch", settings.stretchResistance, 0.1f..1.0f) { v -> onUpdateSettings { it.copy(stretchResistance = v) } }
              ClothSlider("Pressure", settings.pressure, 0f..2.5f) { v -> onUpdateSettings { it.copy(pressure = v) } }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Scene Collisions", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                Switch(checked = settings.enableSceneCollision, onCheckedChange = { v -> onUpdateSettings { it.copy(enableSceneCollision = v) } }, colors = SwitchDefaults.colors(checkedThumbColor = StudioCyan))
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Self-Collision (Med/High)", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                Switch(checked = settings.enableSelfCollision, onCheckedChange = { v -> onUpdateSettings { it.copy(enableSelfCollision = v) } }, colors = SwitchDefaults.colors(checkedThumbColor = StudioCyan))
              }
            }
          }

          // Create & Bake Controls
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
              onClick = onCreateGarment,
              colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioBlue),
              modifier = Modifier.weight(1f).testTag("cloth_create_btn"),
            ) { Text("Add ${settings.garment.label}", style = MaterialTheme.typography.labelSmall) }
            if (isBaking) {
              Button(
                onClick = onCancelBake,
                colors = ButtonDefaults.buttonColors(containerColor = StudioDanger.copy(alpha = 0.25f), contentColor = StudioDanger),
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Cancel", style = MaterialTheme.typography.labelSmall)
              }
            } else {
              Button(
                onClick = { onBake(60) },
                colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
                modifier = Modifier.weight(1f).testTag("cloth_bake_btn"),
              ) { Text("Bake 60 Frames", style = MaterialTheme.typography.labelSmall) }
            }
          }

          if (isBaking) {
            LinearProgressIndicator(progress = { bakeProgress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = StudioCyan)
          }

          // Timeline scrub cache
          if (cache != null && cache.frames.isNotEmpty()) {
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Baked Cache: ${cache.frames.size}f • Collisions: ${cache.collidedSamples}", style = StudioMonoStyle, color = StudioSuccess)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text("F$scrubFrame", style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(34.dp))
                  Slider(
                    value = scrubFrame.toFloat().coerceIn(0f, (cache.frames.size - 1).toFloat()),
                    onValueChange = { onScrubCache(it.toInt()) },
                    valueRange = 0f..(cache.frames.size - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = StudioSuccess, activeTrackColor = StudioSuccess),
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
private fun ClothSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, modifier = Modifier.width(66.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      modifier = Modifier.weight(1f),
      colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
    )
    Text(String.format("%.2f", value), style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(42.dp))
  }
}

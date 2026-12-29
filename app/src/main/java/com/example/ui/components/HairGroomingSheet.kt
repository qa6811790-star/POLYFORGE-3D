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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.WindPower
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.hair.HairBrushTool
import com.example.engine.hair.HairLod
import com.example.engine.hair.HairSettings
import com.example.engine.hair.HairSystemData
import com.example.engine.hair.HairZone
import com.example.engine.math.Vec3
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun HairGroomingSheet(
  hairSystem: HairSystemData?,
  settings: HairSettings,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onUpdateSettings: ((HairSettings) -> HairSettings) -> Unit,
  onGenerateHair: () -> Unit,
  onApplyBrush: (HairBrushTool, Vec3, Float) -> Unit,
  onStepPhysics: () -> Unit,
  onSaveJson: () -> Unit,
  onLoadJson: () -> Unit,
) {
  var activeBrush by remember { mutableStateOf(HairBrushTool.COMB) }
  var brushStrength by remember { mutableFloatStateOf(0.55f) }

  val colorSwatches = remember {
    listOf(
      "Black" to floatArrayOf(0.08f, 0.07f, 0.08f),
      "Brown" to floatArrayOf(0.26f, 0.16f, 0.10f),
      "Auburn" to floatArrayOf(0.52f, 0.20f, 0.10f),
      "Blonde" to floatArrayOf(0.84f, 0.68f, 0.36f),
      "Silver" to floatArrayOf(0.76f, 0.78f, 0.82f),
      "Cyan" to floatArrayOf(0.18f, 0.72f, 0.82f),
    )
  }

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
            Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Hair System", tint = StudioGold, modifier = Modifier.size(20.dp))
            Text("3D Hair & Grooming", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          }
          Row {
            IconButton(onClick = onSaveJson, enabled = hairSystem != null, modifier = Modifier.testTag("hair_save_btn")) {
              Icon(Icons.Rounded.Save, contentDescription = "Save hair JSON", tint = if (hairSystem != null) StudioTextPrimary else StudioTextMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("hair_close_btn")) {
              Icon(Icons.Rounded.Close, contentDescription = "Close hair grooming", tint = StudioTextPrimary)
            }
          }
        }

        Column(
          modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Zone & LOD
          Text("Hair Zone", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HairZone.entries.forEach { z ->
              val sel = settings.zone == z
              Box(
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (sel) StudioOrangeDim else StudioSurface)
                  .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
                  .clickable { onUpdateSettings { it.copy(zone = z) } }
                  .padding(horizontal = 10.dp, vertical = 7.dp)
                  .testTag("hair_zone_${z.name.lowercase()}"),
                contentAlignment = Alignment.Center,
              ) { Text(z.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
            }
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("LOD:", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
            HairLod.entries.forEach { lod ->
              val sel = settings.lod == lod
              Box(
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(7.dp))
                  .background(if (sel) StudioCyan.copy(alpha = 0.2f) else StudioSurface)
                  .border(1.dp, if (sel) StudioCyan else StudioBorder, RoundedCornerShape(7.dp))
                  .clickable { onUpdateSettings { it.copy(lod = lod) } }
                  .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
              ) { Text("${lod.label} (${lod.maxStrands})", style = MaterialTheme.typography.labelSmall, color = if (sel) StudioCyan else StudioTextSecondary) }
            }
          }

          // Strand & Style Parameters
          Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
              HairSlider("Length", settings.length, 0.04f..1.4f) { v -> onUpdateSettings { it.copy(length = v) } }
              HairSlider("Density", settings.density, 0.1f..1.0f) { v -> onUpdateSettings { it.copy(density = v) } }
              HairSlider("Thickness", settings.thickness, 0.008f..0.055f) { v -> onUpdateSettings { it.copy(thickness = v) } }
              HairSlider("Curl", settings.curl, 0f..1.0f) { v -> onUpdateSettings { it.copy(curl = v) } }
              HairSlider("Frizz", settings.frizz, 0f..1.0f) { v -> onUpdateSettings { it.copy(frizz = v) } }
              HairSlider("Smooth", settings.smooth, 0f..1.0f) { v -> onUpdateSettings { it.copy(smooth = v) } }
              HairSlider("Wind", settings.windStrength, 0f..3.0f) { v -> onUpdateSettings { it.copy(windStrength = v) } }
              HairSlider("Stiffness", settings.stiffness, 0.05f..0.98f) { v -> onUpdateSettings { it.copy(stiffness = v) } }
            }
          }

          // Color Swatches
          Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            colorSwatches.forEach { (label, rgb) ->
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                  .minimumInteractiveComponentSize()
                  .clickable { onUpdateSettings { it.copy(colorRgb = rgb.copyOf()) } },
              ) {
                Box(
                  modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(rgb[0], rgb[1], rgb[2]))
                    .border(1.dp, StudioBorder, RoundedCornerShape(8.dp)),
                )
                Text(label, style = StudioMonoStyle, color = StudioTextMuted)
              }
            }
          }

          // Generate / Load actions
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
              onClick = onGenerateHair,
              colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
              modifier = Modifier.weight(1f).testTag("hair_generate_btn"),
            ) { Text("Generate 3D Strands", style = MaterialTheme.typography.labelSmall) }
            Button(
              onClick = onLoadJson,
              colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
              modifier = Modifier.testTag("hair_load_btn"),
            ) { Text("Load", style = MaterialTheme.typography.labelSmall) }
          }

          // Grooming brushes & physics preview
          if (hairSystem != null) {
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Icon(Icons.Rounded.Brush, contentDescription = null, tint = StudioBlue, modifier = Modifier.size(16.dp))
                  Text("Grooming Brushes (${hairSystem.strands.size} strands)", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
                }
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  HairBrushTool.entries.forEach { b ->
                    val sel = activeBrush == b
                    Box(
                      modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                        .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                        .clickable { activeBrush = b }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                      contentAlignment = Alignment.Center,
                    ) { Text(b.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
                  }
                }
                HairSlider("Strength", brushStrength, 0.1f..1.0f) { brushStrength = it }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Button(
                    onClick = { onApplyBrush(activeBrush, Vec3(1f, -0.2f, 0.3f), brushStrength) },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioBlue),
                    modifier = Modifier.weight(1f).testTag("hair_apply_brush_btn"),
                  ) { Text("Apply ${activeBrush.label}", style = MaterialTheme.typography.labelSmall) }
                  Button(
                    onClick = onStepPhysics,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioSuccess),
                    modifier = Modifier.weight(1f).testTag("hair_step_phys_btn"),
                  ) {
                    Icon(Icons.Rounded.WindPower, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Simulate Wind", style = MaterialTheme.typography.labelSmall)
                  }
                }
              }
            }
          }

          statusMessage?.let {
            Text(it, style = StudioMonoStyle, color = StudioGold)
          }
        }
      }
    }
  }
}

@Composable
private fun HairSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, modifier = Modifier.width(66.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      modifier = Modifier.weight(1f),
      colors = SliderDefaults.colors(thumbColor = StudioGold, activeTrackColor = StudioGold),
    )
    Text(String.format("%.2f", value), style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(40.dp))
  }
}

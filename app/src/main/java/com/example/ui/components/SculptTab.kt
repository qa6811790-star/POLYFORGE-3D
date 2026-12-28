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
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneObject
import com.example.engine.sculpt.SculptBrush
import com.example.engine.sculpt.SculptSettings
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
fun SculptTab(
  selectedObject: SceneObject?,
  settings: SculptSettings,
  onUpdateSettings: ((SculptSettings) -> SculptSettings) -> Unit,
  onSubdivide: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = BorderStroke(1.dp, if (settings.enabled) StudioOrange.copy(alpha = 0.6f) else StudioBorder),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Sculpt Mode", style = MaterialTheme.typography.titleSmall, color = if (settings.enabled) StudioOrange else StudioTextPrimary)
          Text(
            if (settings.enabled) "Drag on mesh to sculpt • 2-finger pan/zoom" else "Enable to sculpt selected mesh directly",
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextMuted,
          )
        }
        Switch(
          checked = settings.enabled,
          onCheckedChange = { on -> onUpdateSettings { it.copy(enabled = on) } },
          colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange),
          modifier = Modifier.testTag("sculpt_mode_switch"),
        )
      }
    }

    if (selectedObject == null || selectedObject.type != ObjectType.MESH) {
      Text("Select a mesh object in the viewport or Scene tab to sculpt.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
      return@Column
    }

    // Brush grid
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Brushes", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        val rows = SculptBrush.entries.chunked(4)
        rows.forEach { row ->
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { brush ->
              val sel = brush == settings.brush
              Box(
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                  .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
                  .clickable { onUpdateSettings { it.copy(brush = brush, enabled = true) } }
                  .padding(vertical = 8.dp)
                  .testTag("sculpt_brush_${brush.name.lowercase()}"),
                contentAlignment = Alignment.Center,
              ) {
                Text(brush.shortLabel, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
              }
            }
          }
        }
      }
    }

    // Brush parameters
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SculptSlider("Brush Size", settings.radius, 0.10f..2.20f, String.format("%.2fm", settings.radius)) { v ->
          onUpdateSettings { it.copy(radius = v) }
        }
        SculptSlider("Strength", settings.strength, 0.05f..1.00f, "${(settings.strength * 100).toInt()}%") { v ->
          onUpdateSettings { it.copy(strength = v) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Invert (Carve / Push)", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
          Switch(checked = settings.invert, onCheckedChange = { v -> onUpdateSettings { it.copy(invert = v) } }, colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Mirror X Symmetry", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
          Switch(checked = settings.symmetryX, onCheckedChange = { v -> onUpdateSettings { it.copy(symmetryX = v) } }, colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Dynamic Topology", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
            Text("Subdivides locally (capped at ${settings.dyntopoMaxVertices} verts)", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
          }
          Switch(checked = settings.dynamicTopology, onCheckedChange = { v -> onUpdateSettings { it.copy(dynamicTopology = v) } }, colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange))
        }
      }
    }

    // Mesh resolution controls
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Mesh Resolution", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Vertices", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
          Text("${selectedObject.vertexCount}  •  ${selectedObject.triangleCount} tris", style = StudioMonoStyle, color = StudioTextPrimary)
        }
        Button(
          onClick = onSubdivide,
          modifier = Modifier.fillMaxWidth().height(40.dp).testTag("sculpt_subdivide_button"),
          shape = RoundedCornerShape(9.dp),
          colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
          border = BorderStroke(1.dp, StudioOrange.copy(alpha = 0.6f)),
        ) {
          Text("Subdivide Mesh (+4× Tris)", style = MaterialTheme.typography.labelLarge)
        }
        Text("Tip: Use Undo / Redo in the top bar for sculpt stroke history.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
      }
    }
  }
}

@Composable
private fun SculptSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, onChange: (Float) -> Unit) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
      Text(display, style = StudioMonoStyle, color = StudioTextPrimary)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange),
    )
  }
}

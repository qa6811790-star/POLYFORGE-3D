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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneObject
import com.example.engine.sculpt.SculptBrush
import com.example.engine.sculpt.SculptFalloff
import com.example.engine.sculpt.SculptSettings
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

/**
 * Step 34 — Advanced 3D Sculpting panel: 12 brushes, Falloff curve,
 * X/Y/Z Symmetry, Vertex Mask Invert/Clear, DynTopo, Subdivide, Voxel Remesh.
 */
@Composable
fun SculptTab(
  selectedObject: SceneObject?,
  settings: SculptSettings,
  onUpdateSettings: ((SculptSettings) -> SculptSettings) -> Unit,
  onSubdivide: () -> Unit,
  modifier: Modifier = Modifier,
  onVoxelRemesh: (() -> Unit)? = null,
  onInvertMask: (() -> Unit)? = null,
  onClearMask: (() -> Unit)? = null,
  maskVertexCount: Int = 0,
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
            if (settings.enabled) "Drag or use stylus pressure on mesh • 2-finger pan/zoom" else "Enable to sculpt selected mesh directly",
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

    // 12-Brush Grid
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Brushes (${SculptBrush.entries.size})", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        SculptBrush.entries.chunked(3).forEach { row ->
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

    // Brush Parameters & Falloff
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SculptSlider("Brush Radius", settings.radius, 0.08f..2.50f, String.format("%.2fm", settings.radius)) { v ->
          onUpdateSettings { it.copy(radius = v) }
        }
        SculptSlider("Strength", settings.strength, 0.05f..1.00f, "${(settings.strength * 100).toInt()}%") { v ->
          onUpdateSettings { it.copy(strength = v) }
        }
        Text("Falloff Curve", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SculptFalloff.entries.forEach { f ->
            val sel = settings.falloff == f
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(6.dp))
                .clickable { onUpdateSettings { it.copy(falloff = f) } }
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("sculpt_falloff_${f.name.lowercase()}"),
              contentAlignment = Alignment.Center,
            ) {
              Text(f.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
            }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Invert (Carve / Erase Mask)", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
          Switch(checked = settings.invert, onCheckedChange = { v -> onUpdateSettings { it.copy(invert = v) } }, colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange))
        }

        // X / Y / Z Symmetry
        Text("Symmetry Axes", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SculptAxisToggle("X", settings.symmetryX, Modifier.weight(1f).testTag("sculpt_sym_x")) {
            onUpdateSettings { s -> s.copy(symmetryX = !s.symmetryX) }
          }
          SculptAxisToggle("Y", settings.symmetryY, Modifier.weight(1f).testTag("sculpt_sym_y")) {
            onUpdateSettings { s -> s.copy(symmetryY = !s.symmetryY) }
          }
          SculptAxisToggle("Z", settings.symmetryZ, Modifier.weight(1f).testTag("sculpt_sym_z")) {
            onUpdateSettings { s -> s.copy(symmetryZ = !s.symmetryZ) }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Dynamic Topology", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
            Text("Local triangle split (cap ${settings.dyntopoMaxVertices} verts)", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
          }
          Switch(checked = settings.dynamicTopology, onCheckedChange = { v -> onUpdateSettings { it.copy(dynamicTopology = v) } }, colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange))
        }
      }
    }

    // Mask Controls
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Vertex Mask", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          Text("$maskVertexCount masked verts", style = StudioMonoStyle, color = StudioCyan)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Button(
            onClick = { onInvertMask?.invoke() },
            enabled = onInvertMask != null,
            modifier = Modifier.weight(1f).height(40.dp).testTag("sculpt_mask_invert_btn"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
          ) { Text("Invert Mask", style = MaterialTheme.typography.labelSmall) }
          Button(
            onClick = { onClearMask?.invoke() },
            enabled = onClearMask != null,
            modifier = Modifier.weight(1f).height(40.dp).testTag("sculpt_mask_clear_btn"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
          ) { Text("Clear Mask", style = MaterialTheme.typography.labelSmall) }
        }
      }
    }

    // Mesh Resolution & Voxel Remesh
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Mesh Resolution", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("Vertices", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
          Text("${selectedObject.vertexCount}  •  ${selectedObject.triangleCount} tris", style = StudioMonoStyle, color = StudioTextPrimary)
        }
        Button(
          onClick = onSubdivide,
          modifier = Modifier.fillMaxWidth().height(42.dp).testTag("sculpt_subdivide_button"),
          shape = RoundedCornerShape(9.dp),
          colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
          border = BorderStroke(1.dp, StudioOrange.copy(alpha = 0.6f)),
        ) {
          Text("Subdivide Mesh (+4× Tris)", style = MaterialTheme.typography.labelLarge)
        }
        if (onVoxelRemesh != null) {
          Button(
            onClick = onVoxelRemesh,
            modifier = Modifier.fillMaxWidth().height(42.dp).testTag("sculpt_voxel_remesh_button"),
            shape = RoundedCornerShape(9.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioCyan),
            border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f)),
          ) {
            Text("Voxel Remesh (Uniform Grid)", style = MaterialTheme.typography.labelLarge)
          }
        }
        Text("Tip: Top-bar Undo / Redo captures every sculpt stroke.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
      }
    }
  }
}

@Composable
private fun SculptAxisToggle(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(7.dp))
      .background(if (active) StudioOrangeDim else StudioSurfaceElevated)
      .border(1.dp, if (active) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text("Sym $label", style = MaterialTheme.typography.labelSmall, color = if (active) StudioOrange else StudioTextSecondary)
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

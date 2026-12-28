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
import com.example.engine.physics.PhysicsBodySettings
import com.example.engine.physics.PhysicsBodyType
import com.example.engine.physics.PhysicsWorldSettings
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneObject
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
fun PhysicsTab(
  selectedObject: SceneObject?,
  worldSettings: PhysicsWorldSettings,
  selectedBodySettings: PhysicsBodySettings,
  onToggleSimulation: (Boolean) -> Unit,
  onResetSimulation: () -> Unit,
  onUpdateWorld: ((PhysicsWorldSettings) -> PhysicsWorldSettings) -> Unit,
  onUpdateBody: (String, PhysicsBodySettings) -> Unit,
  onAddClothSheet: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, if (worldSettings.running) StudioOrange else StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Physics Simulation", style = MaterialTheme.typography.titleSmall, color = if (worldSettings.running) StudioOrange else StudioTextPrimary)
        Text("Android-native XPBD/Verlet solver for rigid bodies, collisions, cloth, and soft-body springs.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Button(
            onClick = { onToggleSimulation(!worldSettings.running) },
            modifier = Modifier.weight(1f).height(40.dp).testTag("physics_start_stop_button"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = if (worldSettings.running) StudioOrangeDim else StudioOrange,
              contentColor = if (worldSettings.running) StudioOrange else Color(0xFF14161A),
            ),
          ) { Text(if (worldSettings.running) "Stop Sim" else "Start Sim", style = MaterialTheme.typography.labelLarge) }
          Button(
            onClick = onResetSimulation,
            modifier = Modifier.weight(1f).height(40.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
          ) { Text("Reset", style = MaterialTheme.typography.labelLarge) }
        }
        Button(
          onClick = onAddClothSheet,
          modifier = Modifier.fillMaxWidth().height(36.dp).testTag("physics_add_cloth_button"),
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
          border = BorderStroke(1.dp, StudioOrange.copy(alpha = 0.5f)),
        ) { Text("+ Add Cloth Sheet (Verlet Grid)", style = MaterialTheme.typography.labelMedium) }
      }
    }

    // World settings
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("World Forces & Quality", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        PhysSlider("Gravity", worldSettings.gravity, -20f..5f, "m/s²") { v -> onUpdateWorld { it.copy(gravity = v) } }
        PhysSlider("Wind Strength", worldSettings.windStrength, 0f..14f, "m/s") { v -> onUpdateWorld { it.copy(windStrength = v) } }
        PhysSlider("Wind Angle", worldSettings.windDirDeg, 0f..360f, "°") { v -> onUpdateWorld { it.copy(windDirDeg = v) } }
        PhysSlider("Substeps (Quality)", worldSettings.substeps.toFloat(), 1f..4f, "x") { v -> onUpdateWorld { it.copy(substeps = v.toInt()) } }
      }
    }

    // Selected object physics body
    if (selectedObject != null && selectedObject.type == ObjectType.MESH) {
      Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Body: ${selectedObject.name}", style = MaterialTheme.typography.titleSmall, color = StudioOrange)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PhysicsBodyType.entries.forEach { bt ->
              val sel = selectedBodySettings.type == bt
              Box(
                modifier = Modifier
                  .weight(1f)
                  .minimumInteractiveComponentSize()
                  .clip(RoundedCornerShape(7.dp))
                  .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                  .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                  .clickable { onUpdateBody(selectedObject.id, selectedBodySettings.copy(type = bt)) }
                  .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(bt.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
              }
            }
          }
          if (selectedBodySettings.type != PhysicsBodyType.NONE) {
            PhysSlider("Mass", selectedBodySettings.mass, 0.2f..15f, "kg") { v -> onUpdateBody(selectedObject.id, selectedBodySettings.copy(mass = v)) }
            PhysSlider("Friction", selectedBodySettings.friction, 0f..1f, "") { v -> onUpdateBody(selectedObject.id, selectedBodySettings.copy(friction = v)) }
            PhysSlider("Bounciness", selectedBodySettings.restitution, 0f..0.95f, "") { v -> onUpdateBody(selectedObject.id, selectedBodySettings.copy(restitution = v)) }
            if (selectedBodySettings.type == PhysicsBodyType.CLOTH || selectedBodySettings.type == PhysicsBodyType.SOFT_BODY) {
              PhysSlider("Stiffness", selectedBodySettings.stiffness, 0.2f..1f, "") { v -> onUpdateBody(selectedObject.id, selectedBodySettings.copy(stiffness = v)) }
            }
            if (selectedBodySettings.type == PhysicsBodyType.CLOTH) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Pin Top Edge", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
                Switch(
                  checked = selectedBodySettings.pinTopEdge,
                  onCheckedChange = { v -> onUpdateBody(selectedObject.id, selectedBodySettings.copy(pinTopEdge = v)) },
                  colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange),
                )
              }
            }
          }
        }
      }
    } else {
      Text("Select a mesh to configure Rigid, Cloth, or Soft-Body physics.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
    }
  }
}

@Composable
private fun PhysSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String, onChange: (Float) -> Unit) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      Text("${String.format("%.2f", value)}$unit", style = StudioMonoStyle, color = StudioTextPrimary)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange),
    )
  }
}

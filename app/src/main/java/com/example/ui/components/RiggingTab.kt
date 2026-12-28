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
import com.example.engine.rig.RigControlMode
import com.example.engine.rig.RigSettings
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.ui.theme.StudioBlue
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
fun RiggingTab(
  sceneData: SceneData,
  selectedObject: SceneObject?,
  rigSettings: RigSettings,
  hasSavedRig: Boolean,
  onCreateHumanArmature: () -> Unit,
  onBindSelectedMesh: () -> Unit,
  onUpdateRigSettings: ((RigSettings) -> RigSettings) -> Unit,
  onSelectBone: (String) -> Unit,
  onTransformChange: (String, Transform) -> Unit,
  onSolveArmIk: (Boolean) -> Unit,
  onResetPose: () -> Unit,
  onSaveRig: () -> Unit,
  onLoadRig: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bones = sceneData.objects.filter { it.type == ObjectType.BONE }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Armature creation & bind
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Character Armature", style = MaterialTheme.typography.titleSmall, color = StudioBlue)
        Text("Human hierarchy: Root, Pelvis, Spine, Chest, Neck, Head, Arms, Fingers, Legs & Toes.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Button(
            onClick = onCreateHumanArmature,
            modifier = Modifier.weight(1f).height(38.dp).testTag("rig_create_armature_button"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
          ) { Text("+ Human Rig", style = MaterialTheme.typography.labelMedium) }
          Button(
            onClick = onBindSelectedMesh,
            enabled = bones.isNotEmpty(),
            modifier = Modifier.weight(1f).height(38.dp).testTag("rig_bind_mesh_button"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
            border = BorderStroke(1.dp, StudioOrange.copy(alpha = 0.5f)),
          ) { Text("Bind Mesh", style = MaterialTheme.typography.labelMedium) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Button(
            onClick = onSaveRig,
            enabled = sceneData.skins.isNotEmpty(),
            modifier = Modifier.weight(1f).height(34.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
          ) { Text("Save Rig", style = MaterialTheme.typography.labelSmall) }
          Button(
            onClick = onLoadRig,
            enabled = hasSavedRig,
            modifier = Modifier.weight(1f).height(34.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
          ) { Text("Load Rig", style = MaterialTheme.typography.labelSmall) }
        }
      }
    }

    // Pose Mode / FK / IK / Weight Paint
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Pose Mode", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
          Switch(checked = rigSettings.poseMode, onCheckedChange = { v -> onUpdateRigSettings { it.copy(poseMode = v) } }, colors = SwitchDefaults.colors(checkedTrackColor = StudioOrange))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          RigControlMode.entries.forEach { mode ->
            val sel = rigSettings.controlMode == mode
            Box(
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
                .clickable { onUpdateRigSettings { it.copy(controlMode = mode) } }
                .padding(vertical = 8.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text("${mode.label} Controls", style = MaterialTheme.typography.labelMedium, color = if (sel) StudioOrange else StudioTextSecondary)
            }
          }
        }

        if (rigSettings.controlMode == RigControlMode.IK && bones.isNotEmpty()) {
          val target = rigSettings.ikTargetPos
          RigSlider("IK Target X", target.x, -1.5f..1.5f) { x -> onUpdateRigSettings { it.copy(ikTargetPos = target.copy(x = x)) } }
          RigSlider("IK Target Y", target.y, 0.2f..2.2f) { y -> onUpdateRigSettings { it.copy(ikTargetPos = target.copy(y = y)) } }
          RigSlider("IK Target Z", target.z, -1.2f..1.2f) { z -> onUpdateRigSettings { it.copy(ikTargetPos = target.copy(z = z)) } }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { onSolveArmIk(true) }, modifier = Modifier.weight(1f).height(36.dp), colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange)) {
              Text("Solve Left Arm IK", style = MaterialTheme.typography.labelSmall)
            }
            Button(onClick = { onSolveArmIk(false) }, modifier = Modifier.weight(1f).height(36.dp), colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange)) {
              Text("Solve Right Arm IK", style = MaterialTheme.typography.labelSmall)
            }
          }
        }

        // Weight painting
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Weight Painting", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
            Text("Drag on bound mesh to paint bone influence", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
          }
          Switch(
            checked = rigSettings.weightPaintMode,
            onCheckedChange = { v -> onUpdateRigSettings { it.copy(weightPaintMode = v, paintBoneId = it.paintBoneId ?: bones.firstOrNull()?.id) } },
            colors = SwitchDefaults.colors(checkedTrackColor = StudioBlue),
          )
        }
        if (rigSettings.weightPaintMode) {
          RigSlider("Brush Radius", rigSettings.weightBrushRadius, 0.1f..1.8f) { r -> onUpdateRigSettings { it.copy(weightBrushRadius = r) } }
          RigSlider("Weight Strength", rigSettings.weightBrushStrength, 0.05f..1.0f) { s -> onUpdateRigSettings { it.copy(weightBrushStrength = s) } }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Add Weight (off = Subtract)", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
            Switch(checked = rigSettings.weightAddMode, onCheckedChange = { v -> onUpdateRigSettings { it.copy(weightAddMode = v) } })
          }
        }

        Button(
          onClick = onResetPose,
          enabled = bones.isNotEmpty(),
          modifier = Modifier.fillMaxWidth().height(34.dp),
          colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextSecondary),
        ) { Text("Reset Pose", style = MaterialTheme.typography.labelSmall) }
      }
    }

    // Bone rotation slider when a bone is selected
    if (selectedObject != null && selectedObject.type == ObjectType.BONE) {
      val t = selectedObject.transform
      Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.5f))) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Selected Bone: ${selectedObject.name}", style = MaterialTheme.typography.titleSmall, color = StudioBlue)
          RigSlider("Rotate X", t.rotationDeg.x, -160f..160f) { x -> onTransformChange(selectedObject.id, t.copy(rotationDeg = t.rotationDeg.copy(x = x))) }
          RigSlider("Rotate Y", t.rotationDeg.y, -160f..160f) { y -> onTransformChange(selectedObject.id, t.copy(rotationDeg = t.rotationDeg.copy(y = y))) }
          RigSlider("Rotate Z", t.rotationDeg.z, -160f..160f) { z -> onTransformChange(selectedObject.id, t.copy(rotationDeg = t.rotationDeg.copy(z = z))) }
        }
      }
    }

    // Bone list
    if (bones.isNotEmpty()) {
      Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Skeleton Bones (${bones.size})", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          bones.forEach { b ->
            val sel = b.id == selectedObject?.id || b.id == rigSettings.paintBoneId
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .clickable {
                  onSelectBone(b.id)
                  onUpdateRigSettings { it.copy(paintBoneId = b.id) }
                }
                .padding(horizontal = 10.dp, vertical = 7.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(b.name, style = MaterialTheme.typography.labelMedium, color = if (sel) StudioOrange else StudioTextPrimary)
              Text("${b.transform.rotationDeg.x.toInt()}°/${b.transform.rotationDeg.y.toInt()}°/${b.transform.rotationDeg.z.toInt()}°", style = StudioMonoStyle, color = StudioTextMuted)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RigSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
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

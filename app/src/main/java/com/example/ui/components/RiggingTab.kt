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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import com.example.ui.theme.StudioSuccess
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
  savedPoses: List<com.example.engine.rig.SavedPose> = emptyList(),
  lastDeformationMessage: String? = null,
  onAddChildBone: () -> Unit = {},
  onDeleteSelectedBone: () -> Unit = {},
  onMirrorSelectedBonePose: () -> Unit = {},
  onAddLimitConstraint: () -> Unit = {},
  onApplyConstraints: () -> Unit = {},
  onClearVertexGroup: (String) -> Unit = {},
  onNormalizeWeights: () -> Unit = {},
  onMirrorVertexWeights: (String) -> Unit = {},
  onSavePose: (String) -> Unit = {},
  onLoadPose: (com.example.engine.rig.SavedPose) -> Unit = {},
  onDeletePose: (String) -> Unit = {},
  onRunDeformationTest: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val bones = sceneData.objects.filter { it.type == ObjectType.BONE }
  val activeSkin = sceneData.skins.values.firstOrNull()
  val boundMesh = sceneData.objects.firstOrNull { it.type == ObjectType.MESH && it.skinId == activeSkin?.id }
  val vertexGroups = if (activeSkin != null && boundMesh != null) {
    com.example.engine.rig.RiggingEngine.computeVertexGroups(boundMesh, sceneData, activeSkin)
  } else emptyList()
  var poseNameDraft by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("Pose 1") }

  // Compute hierarchy depth per bone
  val boneDepthMap = androidx.compose.runtime.remember(bones) {
    val map = bones.associateBy { it.id }
    val depths = mutableMapOf<String, Int>()
    bones.forEach { b ->
      var d = 0
      var p = b.parentId
      var guard = 0
      while (p != null && guard++ < 24 && map.containsKey(p)) {
        d++
        p = map[p]?.parentId
      }
      depths[b.id] = d
    }
    depths
  }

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
          ) { Text("Auto Bind", style = MaterialTheme.typography.labelMedium) }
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
        if (bones.isNotEmpty()) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
              onClick = onAddChildBone,
              modifier = Modifier.weight(1f).height(34.dp).testTag("rig_add_bone_button"),
              shape = RoundedCornerShape(8.dp),
              colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioBlue),
            ) { Text("+ Child Bone", style = MaterialTheme.typography.labelSmall) }
            Button(
              onClick = onDeleteSelectedBone,
              enabled = selectedObject?.type == ObjectType.BONE && bones.size > 1,
              modifier = Modifier.weight(1f).height(34.dp).testTag("rig_delete_bone_button"),
              shape = RoundedCornerShape(8.dp),
              colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = com.example.ui.theme.StudioDanger),
            ) { Text("− Del Bone", style = MaterialTheme.typography.labelSmall) }
          }
          Button(
            onClick = onRunDeformationTest,
            enabled = boundMesh != null,
            modifier = Modifier.fillMaxWidth().height(34.dp).testTag("rig_test_deform_button"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = com.example.ui.theme.StudioSuccess),
          ) { Text("Test Mesh Deformation", style = MaterialTheme.typography.labelSmall) }
          lastDeformationMessage?.let { msg ->
            Text(msg, style = StudioMonoStyle, color = if (msg.startsWith("Verified")) com.example.ui.theme.StudioSuccess else StudioTextSecondary)
          }
        }
      }
    }

    // Rig Editor Modes (Edit / Pose / Weights) + IK/FK + Constraints
    Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Rig Mode", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          com.example.engine.rig.RigEditorMode.entries.forEach { m ->
            val sel = rigSettings.editorMode == m
            Box(
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
                .clickable {
                  onUpdateRigSettings {
                    it.copy(
                      editorMode = m,
                      poseMode = m == com.example.engine.rig.RigEditorMode.POSE,
                      weightPaintMode = m == com.example.engine.rig.RigEditorMode.WEIGHT_PAINT,
                      paintBoneId = it.paintBoneId ?: bones.firstOrNull()?.id,
                    )
                  }
                }
                .padding(vertical = 8.dp)
                .testTag("rig_mode_${m.name.lowercase()}"),
              contentAlignment = Alignment.Center,
            ) {
              Text(m.label, style = MaterialTheme.typography.labelMedium, color = if (sel) StudioOrange else StudioTextSecondary)
            }
          }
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
                .clickable { onUpdateRigSettings { it.copy(controlMode = mode, ikFkBlend = if (mode == RigControlMode.IK) 1f else 0f) } }
                .padding(vertical = 8.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text("${mode.label} Controls", style = MaterialTheme.typography.labelMedium, color = if (sel) StudioOrange else StudioTextSecondary)
            }
          }
        }

        if (bones.isNotEmpty()) {
          RigSlider("IK / FK Blend", rigSettings.ikFkBlend, 0f..1f) { b ->
            onUpdateRigSettings { it.copy(ikFkBlend = b, controlMode = if (b >= 0.5f) RigControlMode.IK else RigControlMode.FK) }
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
        if (rigSettings.weightPaintMode) {
          RigSlider("Brush Radius", rigSettings.weightBrushRadius, 0.1f..1.8f) { r -> onUpdateRigSettings { it.copy(weightBrushRadius = r) } }
          RigSlider("Weight Strength", rigSettings.weightBrushStrength, 0.05f..1.0f) { s -> onUpdateRigSettings { it.copy(weightBrushStrength = s) } }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Add Weight (off = Subtract)", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
            Switch(checked = rigSettings.weightAddMode, onCheckedChange = { v -> onUpdateRigSettings { it.copy(weightAddMode = v) } })
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = onNormalizeWeights, modifier = Modifier.weight(1f).height(34.dp), colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary)) {
              Text("Normalize", style = MaterialTheme.typography.labelSmall)
            }
            Button(
              onClick = { rigSettings.paintBoneId?.let(onMirrorVertexWeights) },
              enabled = rigSettings.paintBoneId != null,
              modifier = Modifier.weight(1f).height(34.dp),
              colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioBlue),
            ) { Text("Mirror L/R", style = MaterialTheme.typography.labelSmall) }
          }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Button(
            onClick = onMirrorSelectedBonePose,
            enabled = selectedObject?.type == ObjectType.BONE,
            modifier = Modifier.weight(1f).height(34.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioBlue),
          ) { Text("Mirror Pose", style = MaterialTheme.typography.labelSmall) }
          Button(
            onClick = onResetPose,
            enabled = bones.isNotEmpty(),
            modifier = Modifier.weight(1f).height(34.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextSecondary),
          ) { Text("Reset Pose", style = MaterialTheme.typography.labelSmall) }
        }
      }
    }

    // Bone rotation slider + Constraints when a bone is selected
    if (selectedObject != null && selectedObject.type == ObjectType.BONE) {
      val t = selectedObject.transform
      Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBlue.copy(alpha = 0.5f))) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Selected Bone: ${selectedObject.name}", style = MaterialTheme.typography.titleSmall, color = StudioBlue)
          RigSlider("Rotate X", t.rotationDeg.x, -160f..160f) { x -> onTransformChange(selectedObject.id, t.copy(rotationDeg = t.rotationDeg.copy(x = x))) }
          RigSlider("Rotate Y", t.rotationDeg.y, -160f..160f) { y -> onTransformChange(selectedObject.id, t.copy(rotationDeg = t.rotationDeg.copy(y = y))) }
          RigSlider("Rotate Z", t.rotationDeg.z, -160f..160f) { z -> onTransformChange(selectedObject.id, t.copy(rotationDeg = t.rotationDeg.copy(z = z))) }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = onAddLimitConstraint, modifier = Modifier.weight(1f).height(32.dp), colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioOrange)) {
              Text("+ Limit ±60°", style = MaterialTheme.typography.labelSmall)
            }
            Button(onClick = onApplyConstraints, enabled = rigSettings.constraints.isNotEmpty(), modifier = Modifier.weight(1f).height(32.dp), colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary)) {
              Text("Apply (${rigSettings.constraints.size})", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }

    // Pose Library (Save / Load / Delete)
    if (bones.isNotEmpty()) {
      Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Pose Library (${savedPoses.size})", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.OutlinedTextField(
              value = poseNameDraft,
              onValueChange = { poseNameDraft = it },
              singleLine = true,
              placeholder = { Text("Pose name", style = MaterialTheme.typography.labelSmall) },
              modifier = Modifier.weight(1f),
            )
            Button(
              onClick = { onSavePose(poseNameDraft) },
              colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
              modifier = Modifier.testTag("rig_save_pose_button"),
            ) { Text("Save", style = MaterialTheme.typography.labelSmall) }
          }
          savedPoses.forEach { pose ->
            Row(
              modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(StudioSurfaceElevated).padding(horizontal = 8.dp, vertical = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(pose.name, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary, modifier = Modifier.weight(1f).clickable { onLoadPose(pose) })
              Text("Load", style = StudioMonoStyle, color = StudioBlue, modifier = Modifier.minimumInteractiveComponentSize().clickable { onLoadPose(pose) }.padding(horizontal = 6.dp))
              Text("Del", style = StudioMonoStyle, color = com.example.ui.theme.StudioDanger, modifier = Modifier.minimumInteractiveComponentSize().clickable { onDeletePose(pose.id) }.padding(horizontal = 6.dp))
            }
          }
        }
      }
    }

    // Vertex Groups Summary
    if (vertexGroups.isNotEmpty()) {
      Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Vertex Groups (${vertexGroups.count { it.vertexCount > 0 }} active)", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          vertexGroups.filter { it.vertexCount > 0 }.take(12).forEach { vg ->
            Row(
              modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(StudioSurfaceElevated).padding(horizontal = 8.dp, vertical = 5.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("${vg.boneName} (${vg.vertexCount}v • max ${String.format("%.2f", vg.maxWeight)})", style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.weight(1f))
              Text("Clear", style = StudioMonoStyle, color = com.example.ui.theme.StudioDanger, modifier = Modifier.minimumInteractiveComponentSize().clickable { onClearVertexGroup(vg.boneId) }.padding(horizontal = 6.dp))
            }
          }
        }
      }
    }

    // Indented Bone Hierarchy Tree
    if (bones.isNotEmpty()) {
      Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text("Skeleton Hierarchy (${bones.size})", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          bones.forEach { b ->
            val sel = b.id == selectedObject?.id || b.id == rigSettings.paintBoneId
            val depth = (boneDepthMap[b.id] ?: 0).coerceAtMost(6)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(7.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .clickable {
                  onSelectBone(b.id)
                  onUpdateRigSettings { it.copy(paintBoneId = b.id) }
                }
                .padding(start = (10 + depth * 10).dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("${if (depth > 0) "└ " else ""}${b.name}", style = MaterialTheme.typography.labelMedium, color = if (sel) StudioOrange else StudioTextPrimary)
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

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.camera.CameraAspectRatio
import com.example.engine.camera.CameraConstraint
import com.example.engine.camera.CameraPathConfig
import com.example.engine.camera.CameraRigType
import com.example.engine.camera.CameraShot
import com.example.engine.camera.FramingGuide
import com.example.engine.scene.SceneObject
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

/**
 * Step 47 – Advanced Camera Rig, Follow Path, Constraint, Shot Manager & Framing Guides Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraRigSheet(
  cameras: List<SceneObject>,
  activeCameraId: String?,
  sceneTargets: List<SceneObject>,
  shots: List<CameraShot>,
  activePath: CameraPathConfig?,
  activeFramingGuide: FramingGuide,
  activeAspectRatio: CameraAspectRatio,
  currentFrame: Int,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onCreateRig: (CameraRigType, String?) -> Unit,
  onSelectCamera: (String) -> Unit,
  onApplyConstraint: (CameraConstraint) -> Unit,
  onCreateOrbitPath: (String, Float, Float, Int) -> Unit,
  onBakePathToTimeline: (CameraPathConfig) -> Unit,
  onAddShot: (String, Int, Int, CameraAspectRatio) -> Unit,
  onDeleteShot: (String) -> Unit,
  onJumpToShot: (CameraShot) -> Unit,
  onSetFramingGuide: (FramingGuide) -> Unit,
  onSetAspectRatio: (CameraAspectRatio) -> Unit,
  onSaveShotsJson: () -> Unit,
  onLoadShotsJson: () -> Unit,
) {
  var activeTab by remember { mutableIntStateOf(0) }
  var selectedTargetId by remember(sceneTargets) { mutableStateOf(sceneTargets.firstOrNull()?.id) }
  var orbitRadius by remember { mutableStateOf(6.0f) }
  var orbitHeight by remember { mutableStateOf(2.4f) }
  var pathEndFrame by remember { mutableStateOf(96f) }

  val currentCam = cameras.firstOrNull { it.id == activeCameraId } ?: cameras.firstOrNull()

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = StudioPanelSolid,
    contentColor = StudioTextPrimary,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.Videocam, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
          Text("Camera Rigs & Shots", style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("camrig_close_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close Camera Rig Sheet", tint = StudioTextSecondary)
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CamTabChip("Rigs", activeTab == 0, "camrig_tab_rigs", Modifier.weight(1f)) { activeTab = 0 }
        CamTabChip("Path", activeTab == 1, "camrig_tab_path", Modifier.weight(1f)) { activeTab = 1 }
        CamTabChip("Shots", activeTab == 2, "camrig_tab_shots", Modifier.weight(1f)) { activeTab = 2 }
        CamTabChip("Guides", activeTab == 3, "camrig_tab_guides", Modifier.weight(1f)) { activeTab = 3 }
      }

      statusMessage?.let {
        Surface(shape = RoundedCornerShape(8.dp), color = StudioCyanDim, border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f))) {
          Text(it, style = StudioMonoStyle, color = StudioCyan, modifier = Modifier.fillMaxWidth().padding(8.dp))
        }
      }

      Column(
        modifier = Modifier.fillMaxWidth().height(420.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        when (activeTab) {
          0 -> {
            CamCard("Create Camera Rig Preset") {
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                CameraRigType.entries.forEach { rig ->
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = StudioSurfaceElevated,
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(8.dp))
                      .clickable { onCreateRig(rig, selectedTargetId) }
                      .testTag("camrig_create_${rig.name.lowercase()}"),
                  ) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                      Icon(Icons.Rounded.Add, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(14.dp))
                      Spacer(Modifier.width(4.dp))
                      Text(rig.label, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                    }
                  }
                }
              }
            }

            CamCard("Scene Cameras (${cameras.size})") {
              if (cameras.isEmpty()) {
                Text("No cameras in scene. Add a rig preset above.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
              } else {
                cameras.forEach { cam ->
                  val isSel = cam.id == currentCam?.id
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSel) StudioCyanDim else StudioSurfaceElevated,
                    border = BorderStroke(1.dp, if (isSel) StudioCyan else StudioBorder),
                    modifier = Modifier.fillMaxWidth().clickable { onSelectCamera(cam.id) },
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Text(cam.name, style = MaterialTheme.typography.titleSmall, color = if (isSel) StudioCyan else StudioTextPrimary)
                      Text(
                        "${cam.cameraSettings?.focalLengthMm?.toInt() ?: 35}mm • ${cam.cameraSettings?.projection?.name?.take(5) ?: "PERSP"}",
                        style = StudioMonoStyle,
                        color = StudioTextSecondary,
                      )
                    }
                  }
                }
              }
            }

            currentCam?.let { cam ->
              CamCard("Constraints (${cam.name})") {
                Text("Track-To Target Object", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                Row(
                  modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  sceneTargets.forEach { obj ->
                    CamPill(obj.name, selectedTargetId == obj.id) { selectedTargetId = obj.id }
                  }
                }
                Button(
                  onClick = {
                    onApplyConstraint(
                      CameraConstraint(
                        cameraId = cam.id,
                        trackTargetObjectId = selectedTargetId,
                        lockRoll = true,
                      ),
                    )
                  },
                  enabled = selectedTargetId != null,
                  modifier = Modifier.fillMaxWidth().height(48.dp).testTag("camrig_apply_constraint_button"),
                  colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF101318)),
                ) { Text("Aim Camera at Target (Track-To)") }
              }
            }
          }

          1 -> {
            CamCard("Follow Path (Catmull-Rom Spline)") {
              if (currentCam == null) {
                Text("Add a camera in the Rigs tab first.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
              } else {
                Text("Camera: ${currentCam.name}", style = StudioMonoStyle, color = StudioCyan)
                CamSlider("Orbit Radius", orbitRadius, 2.0f..14.0f, String.format("%.1fm", orbitRadius)) { orbitRadius = it }
                CamSlider("Height", orbitHeight, 0.5f..8.0f, String.format("%.1fm", orbitHeight)) { orbitHeight = it }
                CamSlider("Duration (frames)", pathEndFrame, 24f..240f, "${pathEndFrame.toInt()}f") { pathEndFrame = it }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  OutlinedButton(
                    onClick = { onCreateOrbitPath(currentCam.id, orbitRadius, orbitHeight, pathEndFrame.toInt()) },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("camrig_create_path_button"),
                  ) { Text("Build Orbit Path", color = StudioTextPrimary) }
                  Button(
                    onClick = {
                      activePath?.let(onBakePathToTimeline)
                    },
                    enabled = activePath != null,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("camrig_bake_path_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
                  ) { Text("Bake to Timeline") }
                }

                activePath?.let { p ->
                  Text(
                    "Active Path: ${p.name} • ${p.controlPoints.size} pts • f${p.startFrame}..${p.endFrame}",
                    style = StudioMonoStyle,
                    color = StudioTextSecondary,
                  )
                }
              }
            }
          }

          2 -> {
            CamCard("Shot Management (Auto-Switch on Timeline)") {
              Button(
                onClick = {
                  val camId = currentCam?.id ?: return@Button
                  onAddShot(camId, currentFrame, currentFrame + 48, activeAspectRatio)
                },
                enabled = currentCam != null,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("camrig_add_shot_button"),
                colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
              ) {
                Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Shot at f$currentFrame (${activeAspectRatio.label})")
              }

              if (shots.isEmpty()) {
                Text("No shots defined. Add shots to auto-switch cameras while scrubbing the timeline.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
              } else {
                shots.forEach { shot ->
                  val camName = cameras.firstOrNull { it.id == shot.cameraId }?.name ?: "Camera"
                  val isActiveNow = currentFrame in shot.startFrame..shot.endFrame
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isActiveNow) StudioOrangeDim else StudioSurfaceElevated,
                    border = BorderStroke(1.dp, if (isActiveNow) StudioOrange else StudioBorder),
                    modifier = Modifier.fillMaxWidth().clickable { onJumpToShot(shot) },
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(shot.name, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                        Text("$camName • f${shot.startFrame}–f${shot.endFrame} • ${shot.aspectRatio.label}", style = StudioMonoStyle, color = StudioTextSecondary)
                      }
                      IconButton(onClick = { onDeleteShot(shot.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete ${shot.name}", tint = StudioDanger)
                      }
                    }
                  }
                }
              }

              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onSaveShotsJson, modifier = Modifier.weight(1f).height(48.dp).testTag("camrig_save_shots_button")) {
                  Icon(Icons.Rounded.Save, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Save Shots", color = StudioOrange)
                }
                OutlinedButton(onClick = onLoadShotsJson, modifier = Modifier.weight(1f).height(48.dp).testTag("camrig_load_shots_button")) {
                  Text("Load Shots", color = StudioTextPrimary)
                }
              }
            }
          }

          3 -> {
            CamCard("Viewport Cinematic Framing Guides") {
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                FramingGuide.entries.forEach { g ->
                  CamPill(g.label, activeFramingGuide == g) { onSetFramingGuide(g) }
                }
              }
              Text("Active overlay renders live over the 3D Viewport.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            }
            CamCard("Aspect Ratio Preset") {
              Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                CameraAspectRatio.entries.forEach { ar ->
                  CamPill(ar.label, activeAspectRatio == ar) { onSetAspectRatio(ar) }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CamTabChip(label: String, selected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .height(42.dp)
      .clip(RoundedCornerShape(9.dp))
      .background(if (selected) StudioCyanDim else StudioSurface)
      .border(1.dp, if (selected) StudioCyan else StudioBorder, RoundedCornerShape(9.dp))
      .clickable(onClick = onClick)
      .testTag(tag),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioCyan else StudioTextSecondary)
  }
}

@Composable
private fun CamPill(label: String, selected: Boolean, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) StudioOrangeDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 7.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioOrange else StudioTextSecondary, maxLines = 1)
  }
}

@Composable
private fun CamCard(title: String, content: @Composable () -> Unit) {
  Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
      content()
    }
  }
}

@Composable
private fun CamSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, onChange: (Float) -> Unit) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      Text(display, style = StudioMonoStyle, color = StudioTextPrimary)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan, inactiveTrackColor = StudioSurfaceElevated),
    )
  }
}

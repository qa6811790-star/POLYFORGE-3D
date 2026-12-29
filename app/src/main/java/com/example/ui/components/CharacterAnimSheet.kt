package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.charanim.LocomotionAction
import com.example.engine.math.Vec3
import com.example.engine.scene.AnimationClip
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
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun CharacterAnimSheet(
  hasRig: Boolean,
  clips: List<AnimationClip>,
  activeClip: AnimationClip?,
  isPlaying: Boolean,
  hasPoseClipboard: Boolean,
  motionPathPoints: List<Vec3>,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onCreateRig: () -> Unit,
  onGenerateLocomotion: (LocomotionAction, Boolean, Float) -> Unit,
  onTogglePlay: () -> Unit,
  onSelectClip: (String) -> Unit,
  onBakeBlend: (String, String, Float) -> Unit,
  onRetargetActiveClip: () -> Unit,
  onCopyPose: () -> Unit,
  onPastePose: (Boolean) -> Unit,
  onStripRootMotion: () -> Unit,
  onSaveClipJson: () -> Unit,
) {
  var rootMotion by remember { mutableStateOf(true) }
  var speedMult by remember { mutableFloatStateOf(1.0f) }
  var blendWeight by remember { mutableFloatStateOf(0.5f) }
  var blendAId by remember(clips) { mutableStateOf(clips.getOrNull(0)?.id ?: "") }
  var blendBId by remember(clips) { mutableStateOf(clips.getOrNull(1)?.id ?: clips.getOrNull(0)?.id ?: "") }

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
            Icon(Icons.Rounded.DirectionsRun, contentDescription = "Character Animation", tint = StudioSuccess, modifier = Modifier.size(20.dp))
            Text("Character Animation", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          }
          Row {
            IconButton(onClick = onTogglePlay, modifier = Modifier.testTag("char_anim_play_btn")) {
              Icon(
                if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Stop playback" else "Play animation",
                tint = if (isPlaying) StudioOrange else StudioSuccess,
              )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("char_anim_close_btn")) {
              Icon(Icons.Rounded.Close, contentDescription = "Close character animation", tint = StudioTextPrimary)
            }
          }
        }

        Column(
          modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (!hasRig) {
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("No humanoid armature found in the scene. Create one to generate Idle, Walk, Run, and Jump clips.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                Button(
                  onClick = onCreateRig,
                  colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
                  modifier = Modifier.fillMaxWidth().testTag("char_anim_create_rig_btn"),
                ) { Text("Create Humanoid Armature", style = MaterialTheme.typography.labelMedium) }
              }
            }
          } else {
            // Locomotion generators
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Locomotion Presets", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  LocomotionAction.entries.forEach { act ->
                    Button(
                      onClick = { onGenerateLocomotion(act, rootMotion, speedMult) },
                      colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioCyan),
                      modifier = Modifier.weight(1f).testTag("char_anim_gen_${act.name.lowercase()}"),
                    ) { Text(act.label, style = MaterialTheme.typography.labelSmall) }
                  }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                  Text("Root Motion (Pelvis travel)", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                  Switch(
                    checked = rootMotion,
                    onCheckedChange = { rootMotion = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = StudioCyan),
                  )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text("Speed", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, modifier = Modifier.width(50.dp))
                  Slider(
                    value = speedMult,
                    onValueChange = { speedMult = it },
                    valueRange = 0.5f..2.0f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = StudioSuccess, activeTrackColor = StudioSuccess),
                  )
                  Text(String.format("%.2fx", speedMult), style = StudioMonoStyle, color = StudioTextPrimary)
                }
              }
            }

            // Pose Copy / Paste / Mirror
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Button(
                onClick = onCopyPose,
                colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
                modifier = Modifier.weight(1f).testTag("char_copy_pose_btn"),
              ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Copy Pose", style = MaterialTheme.typography.labelSmall)
              }
              Button(
                onClick = { onPastePose(false) },
                enabled = hasPoseClipboard,
                colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioBlue),
                modifier = Modifier.weight(1f).testTag("char_paste_pose_btn"),
              ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Paste", style = MaterialTheme.typography.labelSmall)
              }
              Button(
                onClick = { onPastePose(true) },
                enabled = hasPoseClipboard,
                colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioGold),
                modifier = Modifier.weight(1f).testTag("char_mirror_paste_btn"),
              ) { Text("Mirror", style = MaterialTheme.typography.labelSmall) }
            }

            // Clips list + Retarget / Strip Root / Save
            if (clips.isNotEmpty()) {
              Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                clips.forEach { c ->
                  val sel = activeClip?.id == c.id
                  Box(
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(7.dp))
                      .background(if (sel) StudioOrangeDim else StudioSurface)
                      .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                      .clickable { onSelectClip(c.id) }
                      .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                  ) { Text(c.name, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
                }
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onRetargetActiveClip, colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioCyan), modifier = Modifier.weight(1f)) {
                  Text("Retarget", style = MaterialTheme.typography.labelSmall)
                }
                Button(onClick = onStripRootMotion, colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioGold), modifier = Modifier.weight(1f)) {
                  Text("In-Place", style = MaterialTheme.typography.labelSmall)
                }
                Button(onClick = onSaveClipJson, colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary), modifier = Modifier.weight(1f)) {
                  Text("Save JSON", style = MaterialTheme.typography.labelSmall)
                }
              }
            }

            // Animation blending
            if (clips.size >= 2) {
              Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text("Action Blending", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("A→B", style = StudioMonoStyle, color = StudioTextSecondary)
                    Slider(
                      value = blendWeight,
                      onValueChange = { blendWeight = it },
                      valueRange = 0f..1f,
                      modifier = Modifier.weight(1f),
                      colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
                    )
                    Text("${(blendWeight * 100).toInt()}%", style = StudioMonoStyle, color = StudioTextPrimary)
                  }
                  Button(
                    onClick = { onBakeBlend(blendAId.ifBlank { clips[0].id }, blendBId.ifBlank { clips[1].id }, blendWeight) },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
                    modifier = Modifier.fillMaxWidth().testTag("char_bake_blend_btn"),
                  ) { Text("Bake Blended Clip (${clips.firstOrNull { it.id == blendAId }?.name ?: "A"} × ${clips.firstOrNull { it.id == blendBId }?.name ?: "B"})", style = MaterialTheme.typography.labelSmall) }
                }
              }
            }

            // Motion Path Preview
            if (motionPathPoints.size >= 2) {
              Surface(shape = RoundedCornerShape(10.dp), color = StudioBgDeep, border = BorderStroke(1.dp, StudioBorder), modifier = Modifier.fillMaxWidth().height(110.dp)) {
                Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                  val minZ = motionPathPoints.minOf { it.z }
                  val maxZ = motionPathPoints.maxOf { it.z }.let { if (it - minZ < 0.1f) minZ + 1f else it }
                  val minY = motionPathPoints.minOf { it.y }
                  val maxY = motionPathPoints.maxOf { it.y }.let { if (it - minY < 0.1f) minY + 1f else it }
                  val p = Path()
                  motionPathPoints.forEachIndexed { idx, pt ->
                    val sx = ((pt.z - minZ) / (maxZ - minZ)) * size.width
                    val sy = size.height - ((pt.y - minY) / (maxY - minY)) * size.height
                    if (idx == 0) p.moveTo(sx, sy) else p.lineTo(sx, sy)
                    drawCircle(StudioGold, radius = 2.5f, center = Offset(sx, sy))
                  }
                  drawPath(p, color = StudioCyan, style = Stroke(width = 2.5f))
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

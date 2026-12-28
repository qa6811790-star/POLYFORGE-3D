package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlin.math.roundToInt

@Composable
fun AnimationPanelTab(
  sceneData: SceneData,
  selectedObject: SceneObject?,
  activeClip: AnimationClip?,
  isPlaying: Boolean,
  isLooping: Boolean,
  currentFrame: Float,
  startFrame: Int,
  endFrame: Int,
  fps: Int,
  playbackSpeed: Float,
  onSelectClip: (String) -> Unit,
  onTogglePlay: () -> Unit,
  onStopReset: () -> Unit,
  onToggleLoop: () -> Unit,
  onSetFps: (Int) -> Unit,
  onSetSpeed: (Float) -> Unit,
  onSetFrameRange: (Int, Int) -> Unit,
  onAddKeyframe: () -> Unit,
  onDeleteKeyframe: () -> Unit,
  onSelectObject: (String) -> Unit,
  onTransformChange: (String, Transform) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bones = sceneData.objects.filter { it.type == ObjectType.BONE }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Transport & Playback Speed
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Playback", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
          Text("F${currentFrame.roundToInt()} / $endFrame", style = StudioMonoStyle, color = StudioOrange)
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Button(
            onClick = onTogglePlay,
            modifier = Modifier.weight(1f).height(40.dp).testTag("anim_play_button"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
            contentPadding = PaddingValues(horizontal = 8.dp),
          ) {
            Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (isPlaying) "Pause" else "Play", style = MaterialTheme.typography.labelMedium)
          }
          OutlinedButton(
            onClick = onStopReset,
            modifier = Modifier.weight(1f).height(40.dp).testTag("anim_stop_button"),
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorderBright),
            contentPadding = PaddingValues(horizontal = 6.dp),
          ) {
            Icon(Icons.Rounded.Stop, contentDescription = null, tint = StudioTextPrimary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(3.dp))
            Text("Stop", style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
          }
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .size(40.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(if (isLooping) StudioOrangeDim else StudioSurfaceElevated)
              .border(1.dp, if (isLooping) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
              .clickable(onClick = onToggleLoop),
            contentAlignment = Alignment.Center,
          ) {
            Icon(Icons.Rounded.Repeat, contentDescription = "Loop", tint = if (isLooping) StudioOrange else StudioTextMuted, modifier = Modifier.size(17.dp))
          }
        }

        // Playback speed selector
        Text("Speed", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f).forEach { spd ->
            val sel = playbackSpeed == spd
            ChipOption(
              label = if (spd == 1.0f) "1×" else "${spd}×",
              selected = sel,
              onClick = { onSetSpeed(spd) },
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    // Keyframe Creation / Deletion
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Keyframes — ${selectedObject?.name ?: "No selection"}",
          style = MaterialTheme.typography.titleSmall,
          color = StudioTextSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = onAddKeyframe,
            enabled = selectedObject != null,
            modifier = Modifier.weight(1f).height(40.dp).testTag("anim_add_keyframe_button"),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioGold, contentColor = Color(0xFF14161A)),
            contentPadding = PaddingValues(horizontal = 8.dp),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Set Key", style = MaterialTheme.typography.labelMedium)
          }
          OutlinedButton(
            onClick = onDeleteKeyframe,
            enabled = selectedObject != null && activeClip != null,
            modifier = Modifier.weight(1f).height(40.dp).testTag("anim_delete_keyframe_button"),
            shape = RoundedCornerShape(8.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioDanger.copy(alpha = 0.55f)),
            contentPadding = PaddingValues(horizontal = 8.dp),
          ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Del Key", style = MaterialTheme.typography.labelMedium, color = StudioDanger)
          }
        }
      }
    }

    // Frame Range & FPS
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Timeline Range & FPS", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          RangeStepper("Start", startFrame, onDec = { onSetFrameRange(startFrame - 10, endFrame) }, onInc = { onSetFrameRange(startFrame + 10, endFrame) }, modifier = Modifier.weight(1f))
          RangeStepper("End", endFrame, onDec = { onSetFrameRange(startFrame, endFrame - 20) }, onInc = { onSetFrameRange(startFrame, endFrame + 20) }, modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf(12, 24, 30, 60).forEach { targetFps ->
            ChipOption(
              label = "${targetFps}fps",
              selected = fps == targetFps,
              onClick = { onSetFps(targetFps) },
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    // Animation Clips
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Rounded.Timeline, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(16.dp))
          Text("Animation Clips (${sceneData.animations.size})", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        }
        if (sceneData.animations.isEmpty()) {
          Text(
            text = "Tap Set Key above or import an animated .glb/.gltf model.",
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextMuted,
          )
        } else {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(sceneData.animations, key = { it.id }) { clip ->
              val sel = clip.id == activeClip?.id
              ChipOption(
                label = "${clip.name} (${String.format("%.1fs", clip.durationSec)})",
                selected = sel,
                onClick = { onSelectClip(clip.id) },
              )
            }
          }
        }
      }
    }

    // Skeleton & Bone Hierarchy
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Rounded.Workspaces, contentDescription = null, tint = Color(0xFF4CCDF5), modifier = Modifier.size(16.dp))
          Text("Skeleton Bones (${bones.size})", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        }
        if (bones.isEmpty()) {
          Text(
            text = "Import a rigged character (.glb/.gltf) to pose bones and preview skeletal animation.",
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextMuted,
          )
        } else {
          bones.take(24).forEach { bone ->
            val sel = bone.id == selectedObject?.id
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .border(1.dp, if (sel) StudioOrange else Color.Transparent, RoundedCornerShape(7.dp))
                .clickable { onSelectObject(bone.id) }
                .padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = bone.name,
                style = MaterialTheme.typography.labelMedium,
                color = if (sel) StudioOrange else StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          if (selectedObject?.type == ObjectType.BONE) {
            Spacer(Modifier.height(4.dp))
            Text("Bone Rotation (°)", style = MaterialTheme.typography.labelMedium, color = StudioOrange)
            val rot = selectedObject.transform.rotationDeg
            BoneAxisSlider("X", rot.x, AxisRed) { onTransformChange(selectedObject.id, selectedObject.transform.copy(rotationDeg = rot.copy(x = it))) }
            BoneAxisSlider("Y", rot.y, AxisGreen) { onTransformChange(selectedObject.id, selectedObject.transform.copy(rotationDeg = rot.copy(y = it))) }
            BoneAxisSlider("Z", rot.z, AxisBlue) { onTransformChange(selectedObject.id, selectedObject.transform.copy(rotationDeg = rot.copy(z = it))) }
          }
        }
      }
    }
  }
}

@Composable
private fun BoneAxisSlider(axis: String, deg: Float, color: Color, onChange: (Float) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
    Text(axis, style = StudioMonoStyle, color = color, modifier = Modifier.width(16.dp))
    Slider(
      value = deg.coerceIn(-180f, 180f),
      onValueChange = onChange,
      valueRange = -180f..180f,
      modifier = Modifier.weight(1f).height(26.dp),
      colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = StudioSurfaceElevated),
    )
    Text("${deg.roundToInt()}°", style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(42.dp))
  }
}

@Composable
private fun RangeStepper(
  label: String,
  value: Int,
  onDec: () -> Unit,
  onInc: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(StudioSurfaceElevated)
      .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
      .padding(horizontal = 4.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Box(
      modifier = Modifier.minimumInteractiveComponentSize().size(28.dp).clickable(onClick = onDec),
      contentAlignment = Alignment.Center,
    ) { Text("−", color = StudioTextPrimary, style = MaterialTheme.typography.titleMedium) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
      Text(value.toString(), style = StudioMonoStyle, color = StudioTextPrimary)
    }
    Box(
      modifier = Modifier.minimumInteractiveComponentSize().size(28.dp).clickable(onClick = onInc),
      contentAlignment = Alignment.Center,
    ) { Text("+", color = StudioTextPrimary, style = MaterialTheme.typography.titleMedium) }
  }
}

@Composable
private fun ChipOption(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(7.dp))
      .background(if (selected) StudioOrangeDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 6.dp, vertical = 6.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (selected) StudioOrange else StudioTextSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

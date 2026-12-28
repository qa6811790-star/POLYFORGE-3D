package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.SceneData
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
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
fun BottomTimelinePanel(
  sceneData: SceneData,
  isOpen: Boolean,
  isPlaying: Boolean,
  isLooping: Boolean,
  currentFrame: Float,
  startFrame: Int,
  endFrame: Int,
  fps: Int,
  playbackSpeed: Float,
  activeClipId: String?,
  hasSelection: Boolean,
  onToggleOpen: () -> Unit,
  onTogglePlay: () -> Unit,
  onStopReset: () -> Unit,
  onToggleLoop: () -> Unit,
  onAddKeyframe: () -> Unit,
  onScrubFrame: (Float) -> Unit,
  onSelectClip: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val clips = sceneData.animations
  val activeClip = clips.firstOrNull { it.id == activeClipId } ?: clips.firstOrNull()
  val span = (endFrame - startFrame).coerceAtLeast(1)

  Surface(
    modifier = modifier
      .fillMaxWidth()
      .background(StudioBg.copy(alpha = 0.96f))
      .navigationBarsPadding(),
    color = Color.Transparent,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

      // Transport bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onToggleOpen)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("toggle_timeline_button"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Timeline,
            contentDescription = stringResource(R.string.action_toggle_timeline),
            tint = if (isOpen) StudioOrange else StudioTextSecondary,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(4.dp))
          Text(
            text = "${currentFrame.roundToInt()}/$endFrame",
            style = StudioMonoStyle,
            color = StudioTextPrimary,
          )
          Icon(
            imageVector = if (isOpen) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
            contentDescription = null,
            tint = StudioTextMuted,
            modifier = Modifier.size(15.dp),
          )
        }

        Spacer(Modifier.weight(1f))

        IconButton(onClick = onStopReset, modifier = Modifier.testTag("timeline_stop_button")) {
          Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.action_stop_reset), tint = StudioTextSecondary, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onTogglePlay, modifier = Modifier.testTag("timeline_play_button")) {
          Box(
            modifier = Modifier
              .size(34.dp)
              .clip(RoundedCornerShape(9.dp))
              .background(if (isPlaying) StudioOrange else StudioSurfaceElevated)
              .border(1.dp, if (isPlaying) StudioOrange else StudioBorderBright, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (isPlaying) stringResource(R.string.action_pause) else stringResource(R.string.action_play),
              tint = if (isPlaying) Color(0xFF14161A) else StudioTextPrimary,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        IconButton(onClick = onToggleLoop, modifier = Modifier.testTag("timeline_loop_button")) {
          Icon(Icons.Rounded.Repeat, contentDescription = stringResource(R.string.action_loop), tint = if (isLooping) StudioOrange else StudioTextMuted, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onAddKeyframe, enabled = hasSelection, modifier = Modifier.testTag("timeline_add_key_button")) {
          Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = stringResource(R.string.action_add_keyframe),
            tint = if (hasSelection) StudioGold else StudioTextMuted.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp),
          )
        }

        Spacer(Modifier.weight(1f))

        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(StudioSurface)
            .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
          Text(
            text = "${fps}f • ${if (playbackSpeed == 1f) "1×" else "${playbackSpeed}×"}",
            style = StudioMonoStyle,
            color = StudioTextSecondary,
          )
        }
      }

      // Expanded Multi-Track Timeline Scrubber
      AnimatedVisibility(visible = isOpen, enter = expandVertically(), exit = shrinkVertically()) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (clips.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items(clips, key = { it.id }) { clip ->
                val active = clip.id == activeClip?.id
                Box(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (active) StudioOrangeDim else StudioSurface)
                    .border(1.dp, if (active) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                    .clickable { onSelectClip(clip.id) }
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                  Text(
                    text = clip.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) StudioOrange else StudioTextSecondary,
                  )
                }
              }
            }
          }

          val tracksByTarget = activeClip?.tracks?.groupBy { it.targetObjectId } ?: emptyMap()
          val allKeyFracs = activeClip?.tracks
            ?.flatMap { tr -> tr.times.map { ((it * fps - startFrame) / span.toFloat()).coerceIn(0f, 1f) } }
            ?.distinct()
            ?.take(80)
            ?: emptyList()

          TimelineRulerScrubber(
            currentFrame = currentFrame,
            startFrame = startFrame,
            endFrame = endFrame,
            keyframeFractions = allKeyFracs,
            onScrubFrame = onScrubFrame,
          )

          // Show up to 3 compact multi-track lane rows (objects & bones)
          if (tracksByTarget.isNotEmpty()) {
            tracksByTarget.entries.take(3).forEach { (objId, tracks) ->
              val name = sceneData.findObject(objId)?.name ?: "Node"
              val fracs = tracks.flatMap { tr -> tr.times.map { ((it * fps - startFrame) / span.toFloat()).coerceIn(0f, 1f) } }.distinct().take(40)
              Row(
                modifier = Modifier.fillMaxWidth().height(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = name,
                  style = MaterialTheme.typography.labelSmall,
                  color = StudioTextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.width(72.dp),
                )
                Canvas(
                  modifier = Modifier
                    .weight(1f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF14171D)),
                ) {
                  val cy = size.height * 0.5f
                  val d = 3.5.dp.toPx()
                  for (f in fracs) {
                    val x = f * size.width
                    val p = Path().apply {
                      moveTo(x, cy - d); lineTo(x + d, cy); lineTo(x, cy + d); lineTo(x - d, cy); close()
                    }
                    drawPath(p, StudioGold)
                  }
                  val px = ((currentFrame - startFrame) / span.toFloat()).coerceIn(0f, 1f) * size.width
                  drawLine(StudioOrange, Offset(px, 0f), Offset(px, size.height), strokeWidth = 1.5.dp.toPx())
                }
              }
            }
          } else {
            Text(
              text = "Tap + to add a keyframe, or import an animated .glb/.gltf character.",
              style = MaterialTheme.typography.bodySmall,
              color = StudioTextMuted,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun TimelineRulerScrubber(
  currentFrame: Float,
  startFrame: Int,
  endFrame: Int,
  keyframeFractions: List<Float>,
  onScrubFrame: (Float) -> Unit,
) {
  val span = (endFrame - startFrame).coerceAtLeast(1)
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(42.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(Color(0xFF121418))
      .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
      .pointerInput(startFrame, endFrame) {
        detectTapGestures { offset ->
          val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
          onScrubFrame(startFrame + frac * span)
        }
      }
      .pointerInput(startFrame, endFrame) {
        detectHorizontalDragGestures { change, _ ->
          change.consume()
          val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
          onScrubFrame(startFrame + frac * span)
        }
      }
      .testTag("timeline_scrubber"),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width; val h = size.height
      for (i in 0..20) {
        val x = (i.toFloat() / 20f) * w
        val isMajor = i % 2 == 0
        drawLine(
          color = if (isMajor) Color(0xFF3E4654) else Color(0xFF262C36),
          start = Offset(x, if (isMajor) 4.dp.toPx() else 12.dp.toPx()),
          end = Offset(x, h - 4.dp.toPx()),
          strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
        )
      }
      val cy = h * 0.60f; val d = 4.dp.toPx()
      for (f in keyframeFractions) {
        val kx = f * w
        val diamond = Path().apply {
          moveTo(kx, cy - d); lineTo(kx + d, cy); lineTo(kx, cy + d); lineTo(kx - d, cy); close()
        }
        drawPath(diamond, StudioGold)
      }
      val px = ((currentFrame - startFrame) / span.toFloat()).coerceIn(0f, 1f) * w
      drawLine(StudioOrange, Offset(px, 0f), Offset(px, h), strokeWidth = 2.dp.toPx())
      drawRect(StudioOrange, Offset(px - 5.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(10.dp.toPx(), 9.dp.toPx()))
    }
  }
}

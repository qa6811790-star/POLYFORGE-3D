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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.animation.AnimationEditorEngine
import com.example.engine.animation.KeyframeRef
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.EasingType
import com.example.engine.scene.SceneObject
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlin.math.abs
import kotlin.math.roundToInt

enum class AnimationWorkspaceTab(val label: String) {
  TIMELINE("Timeline"),
  DOPE_SHEET("Dope"),
  GRAPH("Graph"),
  ACTIONS("Actions"),
  KEYFRAME("Keys"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimationWorkspaceSheet(
  clips: List<AnimationClip>,
  activeClip: AnimationClip?,
  objects: List<SceneObject>,
  selectedObjectId: String?,
  isPlaying: Boolean,
  currentFrame: Float,
  startFrame: Int,
  endFrame: Int,
  fps: Int,
  playbackSpeed: Float,
  loopEnabled: Boolean,
  hasClipboard: Boolean,
  onDismiss: () -> Unit,
  onTogglePlay: () -> Unit,
  onScrubFrame: (Float) -> Unit,
  onSetFrameRange: (Int, Int) -> Unit,
  onSetFps: (Int) -> Unit,
  onSetSpeed: (Float) -> Unit,
  onToggleLoop: () -> Unit,
  onSelectClip: (String) -> Unit,
  onCreateAction: (String) -> Unit,
  onDuplicateAction: (String) -> Unit,
  onRenameAction: (String, String) -> Unit,
  onDeleteAction: (String) -> Unit,
  onInsertKeyframe: (AnimationPath, AnimationInterpolation, EasingType) -> Unit,
  onDeleteKeyframe: (KeyframeRef) -> Unit,
  onMoveKeyframe: (KeyframeRef, Float) -> Unit,
  onDuplicateKeyframe: (KeyframeRef) -> Unit,
  onScaleKeyframes: (Float) -> Unit,
  onCopyKeyframe: (KeyframeRef) -> Unit,
  onPasteKeyframes: () -> Unit,
  onSetTrackInterp: (String, AnimationPath, AnimationInterpolation, EasingType) -> Unit,
  onSaveClipJson: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var tab by remember { mutableStateOf(AnimationWorkspaceTab.TIMELINE) }
  var selectedRef by remember { mutableStateOf<KeyframeRef?>(null) }
  var selectedPath by remember { mutableStateOf(AnimationPath.TRANSLATION) }
  var selectedInterp by remember { mutableStateOf(AnimationInterpolation.BEZIER) }
  var selectedEasing by remember { mutableStateOf(EasingType.EASE_IN_OUT) }
  var graphChannel by remember { mutableIntStateOf(0) }
  var actionNameInput by remember { mutableStateOf("NewAction") }

  val objNameMap = remember(objects) { objects.associate { it.id to it.name } }
  val curTimeSec = currentFrame / fps.coerceAtLeast(1)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioBgDeep,
    dragHandle = null,
  ) {
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.90f)) {
      // Top Transport Bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanel)
          .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text("Animation", style = MaterialTheme.typography.titleMedium, color = StudioOrange)
        Spacer(Modifier.width(4.dp))
        Text("F${currentFrame.roundToInt()} / $endFrame @${fps}fps", style = StudioMonoStyle, color = StudioTextSecondary)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onTogglePlay, modifier = Modifier.testTag("anim_ws_play")) {
          Icon(
            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            tint = StudioOrange,
          )
        }
        IconButton(onClick = onToggleLoop, modifier = Modifier.testTag("anim_ws_loop")) {
          Icon(Icons.Rounded.Repeat, contentDescription = "Toggle loop", tint = if (loopEnabled) StudioSuccess else StudioTextMuted)
        }
        IconButton(onClick = onSaveClipJson, modifier = Modifier.testTag("anim_ws_save")) {
          Icon(Icons.Rounded.Save, contentDescription = "Save animation JSON", tint = StudioTextPrimary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = "Close Animation Editor", tint = StudioTextSecondary)
        }
      }

      // 5-Editor Tab Switcher
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioSurface)
          .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        AnimationWorkspaceTab.entries.forEach { t ->
          val sel = t == tab
          Box(
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(7.dp))
              .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
              .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
              .clickable { tab = t }
              .padding(vertical = 8.dp)
              .testTag("anim_tab_${t.name.lowercase()}"),
            contentAlignment = Alignment.Center,
          ) {
            Text(t.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
          }
        }
      }

      // Active Tab Content
      Column(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when (tab) {
          AnimationWorkspaceTab.TIMELINE -> {
            Text("Scrub Frame", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
            Slider(
              value = currentFrame.coerceIn(startFrame.toFloat(), endFrame.coerceAtLeast(startFrame + 1).toFloat()),
              onValueChange = onScrubFrame,
              valueRange = startFrame.toFloat()..endFrame.coerceAtLeast(startFrame + 1).toFloat(),
              colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange),
              modifier = Modifier.testTag("anim_ws_scrub"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              Text("Speed ${String.format("%.2fx", playbackSpeed)}", style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.width(86.dp))
              listOf(0.25f, 0.5f, 1.0f, 1.5f, 2.0f).forEach { sp ->
                val sel = abs(playbackSpeed - sp) < 0.05f
                Box(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                    .clickable { onSetSpeed(sp) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                ) { Text("${sp}x", style = StudioMonoStyle, color = if (sel) StudioOrange else StudioTextPrimary) }
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              Text("FPS $fps", style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.width(86.dp))
              listOf(12, 24, 30, 60).forEach { f ->
                val sel = fps == f
                Box(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                    .clickable { onSetFps(f) }
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                ) { Text("$f", style = StudioMonoStyle, color = if (sel) StudioOrange else StudioTextPrimary) }
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
              Text("Range", style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.width(60.dp))
              Slider(
                value = endFrame.toFloat().coerceIn(24f, 480f),
                onValueChange = { onSetFrameRange(startFrame, it.roundToInt()) },
                valueRange = 24f..480f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = StudioBlue, activeTrackColor = StudioBlue),
              )
              Text("$startFrame–$endFrame", style = StudioMonoStyle, color = StudioTextPrimary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
              AnimationPath.entries.forEach { p ->
                Button(
                  onClick = { onInsertKeyframe(p, selectedInterp, selectedEasing) },
                  enabled = selectedObjectId != null,
                  colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioOrange),
                  modifier = Modifier.weight(1f).testTag("anim_key_${p.name.lowercase()}"),
                ) {
                  Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(14.dp))
                  Spacer(Modifier.width(3.dp))
                  Text(p.name.take(3), style = MaterialTheme.typography.labelSmall)
                }
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              OutlinedButton(onClick = { onScaleKeyframes(0.8f) }, modifier = Modifier.weight(1f)) {
                Text("Speed Keys 0.8x", style = MaterialTheme.typography.labelSmall)
              }
              OutlinedButton(onClick = { onScaleKeyframes(1.25f) }, modifier = Modifier.weight(1f)) {
                Text("Stretch Keys 1.25x", style = MaterialTheme.typography.labelSmall)
              }
            }
          }

          AnimationWorkspaceTab.DOPE_SHEET -> {
            val clip = activeClip
            if (clip == null || clip.tracks.isEmpty()) {
              Text("No keyframes in active action yet. Insert keys from Timeline or Keys tab.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            } else {
              val dur = clip.durationSec.coerceAtLeast(0.5f)
              LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                items(clip.tracks) { tr ->
                  val label = "${objNameMap[tr.targetObjectId] ?: tr.targetObjectId.take(6)} • ${tr.path.name.take(3)}"
                  Surface(color = StudioPanel, border = BorderStroke(1.dp, StudioBorder), shape = RoundedCornerShape(8.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, style = StudioMonoStyle, color = StudioTextPrimary)
                        Text("${tr.interpolation.name} / ${tr.easing.label}", style = StudioMonoStyle, color = StudioGold)
                      }
                      Box(
                        modifier = Modifier
                          .fillMaxWidth()
                          .height(28.dp)
                          .clip(RoundedCornerShape(5.dp))
                          .background(StudioBgDeep),
                      ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                          // Playhead
                          val px = ((curTimeSec / dur).coerceIn(0f, 1f)) * size.width
                          drawLine(StudioOrange, Offset(px, 0f), Offset(px, size.height), strokeWidth = 2f)
                          // Diamonds
                          tr.times.forEach { t ->
                            val x = ((t / dur).coerceIn(0f, 1f)) * size.width
                            val cy = size.height * 0.5f
                            val d = 8f
                            val path = Path().apply {
                              moveTo(x, cy - d); lineTo(x + d, cy); lineTo(x, cy + d); lineTo(x - d, cy); close()
                            }
                            drawPath(path, color = StudioGold)
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
          }

          AnimationWorkspaceTab.GRAPH -> {
            val tracks = activeClip?.tracks.orEmpty()
            val targetTrack = tracks.firstOrNull { it.targetObjectId == selectedObjectId && it.path == selectedPath }
              ?: tracks.firstOrNull()
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
              AnimationPath.entries.forEach { p ->
                val sel = p == selectedPath
                Box(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                    .clickable { selectedPath = p }
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                ) { Text(p.name.take(5), style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
              }
              listOf("X", "Y", "Z").forEachIndexed { idx, ax ->
                val sel = graphChannel == idx
                val col = when (idx) { 0 -> StudioDanger; 1 -> StudioSuccess; else -> StudioBlue }
                Box(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) col.copy(alpha = 0.25f) else StudioSurfaceElevated)
                    .clickable { graphChannel = idx }
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                ) { Text(ax, style = StudioMonoStyle, color = if (sel) col else StudioTextSecondary) }
              }
            }
            if (targetTrack != null && activeClip != null) {
              val pts = remember(targetTrack, graphChannel, activeClip.durationSec) {
                AnimationEditorEngine.sampleCurvePoints(targetTrack, graphChannel, activeClip.durationSec, 56)
              }
              val lineCol = when (graphChannel) { 0 -> StudioDanger; 1 -> StudioSuccess; else -> StudioBlue }
              Surface(color = StudioBgDeep, border = BorderStroke(1.dp, StudioBorder), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth().height(180.dp)) {
                Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                  val minV = pts.minOfOrNull { it.second } ?: -1f
                  val maxV = pts.maxOfOrNull { it.second } ?: 1f
                  val span = (maxV - minV).coerceAtLeast(0.05f)
                  // Grid
                  for (g in 0..4) {
                    val y = size.height * (g / 4f)
                    drawLine(Color(0xFF202630), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                  }
                  val path = Path()
                  pts.forEachIndexed { i, (u, v) ->
                    val x = u * size.width
                    val y = size.height - ((v - minV) / span) * size.height
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                  }
                  drawPath(path, color = lineCol, style = Stroke(width = 3.2f))
                  // Keyframe dots
                  val dur = activeClip.durationSec.coerceAtLeast(0.1f)
                  targetTrack.times.forEach { t ->
                    val u = (t / dur).coerceIn(0f, 1f)
                    val nearest = pts.minByOrNull { abs(it.first - u) }?.second ?: 0f
                    val x = u * size.width
                    val y = size.height - ((nearest - minV) / span) * size.height
                    drawCircle(StudioGold, radius = 6f, center = Offset(x, y))
                  }
                }
              }
              Text("Curve Interpolation", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
              Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(AnimationInterpolation.LINEAR, AnimationInterpolation.BEZIER, AnimationInterpolation.STEP).forEach { interp ->
                  val sel = targetTrack.interpolation == interp
                  Box(
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(6.dp))
                      .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                      .clickable { onSetTrackInterp(targetTrack.targetObjectId, targetTrack.path, interp, targetTrack.easing) }
                      .padding(horizontal = 9.dp, vertical = 6.dp),
                  ) { Text(interp.name, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                EasingType.entries.forEach { ease ->
                  val sel = targetTrack.easing == ease
                  Box(
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(6.dp))
                      .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                      .clickable { onSetTrackInterp(targetTrack.targetObjectId, targetTrack.path, targetTrack.interpolation, ease) }
                      .padding(horizontal = 8.dp, vertical = 6.dp),
                  ) { Text(ease.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
                }
              }
            } else {
              Text("Insert at least 2 keyframes to view curve graph.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            }
          }

          AnimationWorkspaceTab.ACTIONS -> {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedTextField(
                value = actionNameInput,
                onValueChange = { actionNameInput = it },
                label = { Text("Action Name", style = MaterialTheme.typography.labelSmall) },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              Button(
                onClick = { onCreateAction(actionNameInput) },
                colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = StudioBgDeep),
                modifier = Modifier.testTag("anim_create_action"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New", style = MaterialTheme.typography.labelSmall)
              }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
              items(clips, key = { it.id }) { c ->
                val active = c.id == activeClip?.id
                Surface(
                  color = if (active) StudioOrangeDim else StudioPanel,
                  border = BorderStroke(1.dp, if (active) StudioOrange else StudioBorder),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.fillMaxWidth().clickable { onSelectClip(c.id) },
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(c.name, style = MaterialTheme.typography.titleSmall, color = if (active) StudioOrange else StudioTextPrimary)
                      Text("${c.tracks.size} tracks • ${String.format("%.2fs", c.durationSec)}", style = StudioMonoStyle, color = StudioTextSecondary)
                    }
                    IconButton(onClick = { onRenameAction(c.id, actionNameInput) }) {
                      Icon(Icons.Rounded.Save, contentDescription = "Rename action", tint = StudioTextSecondary, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = { onDuplicateAction(c.id) }) {
                      Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate action", tint = StudioTextPrimary, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = { onDeleteAction(c.id) }) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete action", tint = StudioDanger, modifier = Modifier.size(17.dp))
                    }
                  }
                }
              }
            }
          }

          AnimationWorkspaceTab.KEYFRAME -> {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
              listOf(AnimationInterpolation.LINEAR, AnimationInterpolation.BEZIER, AnimationInterpolation.STEP).forEach { i ->
                val sel = selectedInterp == i
                Box(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                    .clickable { selectedInterp = i }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                ) { Text(i.name, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
              }
              Spacer(Modifier.weight(1f))
              if (hasClipboard) {
                OutlinedButton(onClick = onPasteKeyframes) {
                  Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                  Spacer(Modifier.width(3.dp))
                  Text("Paste", style = MaterialTheme.typography.labelSmall)
                }
              }
            }
            val clip = activeClip
            val allRefs = remember(clip) {
              clip?.tracks?.flatMap { tr ->
                tr.times.map { t -> KeyframeRef(tr.targetObjectId, tr.path, t) }
              }?.sortedBy { it.timeSec }.orEmpty()
            }
            if (allRefs.isEmpty()) {
              Text("No keyframes yet.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            } else {
              LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.weight(1f)) {
                items(allRefs) { ref ->
                  val sel = selectedRef == ref
                  Surface(
                    color = if (sel) StudioOrangeDim else StudioPanel,
                    border = BorderStroke(1.dp, if (sel) StudioOrange else StudioBorder),
                    shape = RoundedCornerShape(7.dp),
                    modifier = Modifier.fillMaxWidth().clickable { selectedRef = ref },
                  ) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          "${objNameMap[ref.targetObjectId] ?: ref.targetObjectId.take(6)} • ${ref.path.name}",
                          style = MaterialTheme.typography.labelSmall,
                          color = StudioTextPrimary,
                        )
                        Text(
                          "t=${String.format("%.2fs", ref.timeSec)} (F${(ref.timeSec * fps).roundToInt()})",
                          style = StudioMonoStyle,
                          color = StudioGold,
                        )
                      }
                      OutlinedButton(onClick = { onMoveKeyframe(ref, (ref.timeSec + 0.25f)) }) {
                        Text("+0.25s", style = StudioMonoStyle)
                      }
                      IconButton(onClick = { onCopyKeyframe(ref) }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy keyframe", tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
                      }
                      IconButton(onClick = { onDuplicateKeyframe(ref) }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Duplicate keyframe", tint = StudioSuccess, modifier = Modifier.size(16.dp))
                      }
                      IconButton(onClick = { onDeleteKeyframe(ref) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete keyframe", tint = StudioDanger, modifier = Modifier.size(16.dp))
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

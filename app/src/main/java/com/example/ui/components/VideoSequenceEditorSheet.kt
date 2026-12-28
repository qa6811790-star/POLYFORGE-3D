package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.JoinFull
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.video.MediaClip
import com.example.engine.video.MediaTrackType
import com.example.engine.video.SequenceProject
import com.example.engine.video.VideoEffectType
import com.example.engine.video.VideoSequenceEngine
import com.example.engine.video.VideoTransitionType
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioTurquoise
import com.example.ui.theme.StudioTurquoiseDim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoSequenceEditorSheet(
  project: SequenceProject,
  selectedClipId: String?,
  isPlaying: Boolean,
  isExporting: Boolean,
  exportProgressFraction: Float,
  exportStatusMessage: String?,
  exportedFile: File?,
  hasRendered3DClip: Boolean,
  onDismiss: () -> Unit,
  onImportVideo: () -> Unit,
  onImportAudio: () -> Unit,
  onImportRendered3D: () -> Unit,
  onSelectClip: (String?) -> Unit,
  onTogglePlay: () -> Unit,
  onSeek: (Float) -> Unit,
  onZoomChange: (Float) -> Unit,
  onSplitSelected: () -> Unit,
  onMergeSelected: () -> Unit,
  onDeleteSelected: () -> Unit,
  onMoveClipOrder: (String, Int) -> Unit,
  onTrimClip: (String, Float, Float) -> Unit,
  onUpdateClipAudio: (String, Float, Float, Float) -> Unit,
  onUpdateClipTransition: (String, VideoTransitionType, Float) -> Unit,
  onUpdateClipEffect: (String, VideoEffectType) -> Unit,
  onUpdateExportFormat: (Int, Int, Int) -> Unit,
  onStartExport: () -> Unit,
  onCancelExport: () -> Unit,
  onSaveExport: (File) -> Unit,
  onShareExport: (File) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val selectedClip = project.clips.firstOrNull { it.id == selectedClipId }
  var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

  // Live audio playback sync for active audio clip at playhead
  val activeAudioClip = remember(project.clips, project.playheadSec, isPlaying) {
    project.audioClips().lastOrNull { project.playheadSec >= it.startOnTimelineSec && project.playheadSec < it.endOnTimelineSec }
      ?: project.activeVideoClipAt(project.playheadSec)?.takeIf { it.hasAudio }
  }
  val audioPlayerRef = remember { mutableStateOf<Pair<String, MediaPlayer>?>(null) }

  DisposableEffect(Unit) {
    onDispose {
      audioPlayerRef.value?.second?.runCatching { stop(); release() }
      audioPlayerRef.value = null
      previewBitmap?.recycle()
    }
  }

  LaunchedEffect(isPlaying, activeAudioClip?.id, activeAudioClip?.sourcePath) {
    if (!isPlaying || activeAudioClip == null) {
      audioPlayerRef.value?.second?.runCatching { pause() }
      return@LaunchedEffect
    }
    try {
      val current = audioPlayerRef.value
      val player = if (current != null && current.first == activeAudioClip.id) {
        current.second
      } else {
        current?.second?.runCatching { stop(); release() }
        MediaPlayer().apply {
          setDataSource(activeAudioClip.sourcePath)
          prepare()
        }.also { audioPlayerRef.value = activeAudioClip.id to it }
      }
      val localSec = (project.playheadSec - activeAudioClip.startOnTimelineSec).coerceAtLeast(0f)
      val seekMs = ((activeAudioClip.trimStartSec + localSec) * 1000f).toInt()
      if (kotlin.math.abs(player.currentPosition - seekMs) > 350) player.seekTo(seekMs)
      val gain = VideoSequenceEngine.computeAudioGain(activeAudioClip, localSec).coerceIn(0f, 1f)
      player.setVolume(gain, gain)
      if (!player.isPlaying) player.start()
    } catch (_: Throwable) {
      // Non-fatal if device lacks decoder for a specific container
    }
  }

  // Render real composited video frame preview whenever playhead / clip effects change
  LaunchedEffect(project.playheadSec, project.clips) {
    val bmp = withContext(Dispatchers.IO) {
      val pw = 480
      val ph = 270
      val active = project.activeVideoClipAt(project.playheadSec)
      val activeFrame = active?.let {
        VideoSequenceEngine.extractVideoFrame(
          it.sourcePath,
          it.trimStartSec + (project.playheadSec - it.startOnTimelineSec),
          pw,
          ph,
        )
      }
      val prev = active?.let { project.previousVideoClipForTransition(it, project.playheadSec) }
      val prevFrame = prev?.let {
        VideoSequenceEngine.extractVideoFrame(
          it.sourcePath,
          (it.trimEndSec - 0.05f).coerceAtLeast(it.trimStartSec),
          pw,
          ph,
        )
      }
      val out = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(out)
      VideoSequenceEngine.renderFrameWithEffects(canvas, pw, ph, activeFrame, active, prevFrame, project.playheadSec)
      activeFrame?.recycle()
      prevFrame?.recycle()
      out
    }
    val old = previewBitmap
    previewBitmap = bmp
    old?.recycle()
    if (isPlaying) delay(16)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioPanelSolid,
    dragHandle = null,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.95f)
        .background(StudioBgDeep),
    ) {
      // Header bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanelSolid)
          .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.MovieCreation, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Video Sequence Editor", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          Text(
            "${project.width}×${project.height} • ${project.fps} FPS • ${formatTime(project.totalDurationSec)}",
            style = StudioMonoStyle,
            color = StudioTextMuted,
          )
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_video_editor_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = StudioTextSecondary)
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

      Column(
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState())
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Preview Player
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0B0D10))
            .border(1.dp, StudioBorder, RoundedCornerShape(10.dp)),
          contentAlignment = Alignment.Center,
        ) {
          val bmp = previewBitmap
          if (bmp != null && !bmp.isRecycled && project.videoClips().isNotEmpty()) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Sequence preview frame",
              contentScale = ContentScale.Fit,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Rounded.VideoFile, contentDescription = null, tint = StudioTextMuted, modifier = Modifier.size(34.dp))
              Text("Import video, audio, or a rendered 3D clip", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            }
          }
          Surface(
            color = Color.Black.copy(alpha = 0.65f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
          ) {
            Text(
              "${formatTime(project.playheadSec)} / ${formatTime(project.totalDurationSec)}",
              style = StudioMonoStyle,
              color = StudioCyan,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }

        // Transport + Zoom
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          IconButton(onClick = { onSeek(0f) }, modifier = Modifier.testTag("seq_jump_start")) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Jump to start", tint = StudioTextPrimary)
          }
          IconButton(onClick = onTogglePlay, modifier = Modifier.testTag("seq_play_pause")) {
            Icon(
              if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (isPlaying) "Pause" else "Play",
              tint = StudioCyan,
            )
          }
          Slider(
            value = project.playheadSec.coerceIn(0f, max(0.1f, project.totalDurationSec)),
            onValueChange = onSeek,
            valueRange = 0f..max(0.1f, project.totalDurationSec),
            colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = { onZoomChange((project.zoomPxPerSec - 16f).coerceIn(24f, 160f)) }) {
            Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = { onZoomChange((project.zoomPxPerSec + 16f).coerceIn(24f, 160f)) }) {
            Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
          }
        }

        // Import Buttons Row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          CompactActionButton(Icons.Rounded.VideoFile, "Video", onImportVideo, "seq_import_video", Modifier.weight(1f))
          CompactActionButton(Icons.Rounded.AudioFile, "Audio", onImportAudio, "seq_import_audio", Modifier.weight(1f))
          CompactActionButton(
            Icons.Rounded.AddCircleOutline,
            if (hasRendered3DClip) "3D Clip" else "Render 3D",
            onImportRendered3D,
            "seq_import_3d",
            Modifier.weight(1f),
          )
        }

        // Multi-Track Timeline
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = StudioSurface,
          border = BorderStroke(1.dp, StudioBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          val timelineWidthDp = max(340f, (project.totalDurationSec + 2f) * project.zoomPxPerSec).dp
          Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text("Multi-Track Timeline", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CompactChipBtn(Icons.Rounded.ContentCut, "Split", selectedClip != null, onSplitSelected, "seq_split_button")
                CompactChipBtn(Icons.Rounded.JoinFull, "Merge", selectedClip != null, onMergeSelected, "seq_merge_button")
                CompactChipBtn(Icons.Rounded.DeleteOutline, "Del", selectedClip != null, onDeleteSelected, "seq_delete_button", isDanger = true)
              }
            }

            Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
              Box(modifier = Modifier.width(timelineWidthDp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  // Time ruler
                  Row(modifier = Modifier.height(18.dp)) {
                    val secs = (project.totalDurationSec + 2f).toInt().coerceAtLeast(4)
                    for (s in 0..secs) {
                      Box(modifier = Modifier.width(project.zoomPxPerSec.dp)) {
                        Text("${s}s", style = StudioMonoStyle, color = StudioTextMuted)
                      }
                    }
                  }
                  TimelineTrackLane(
                    label = "V1",
                    clips = project.videoClips(),
                    selectedClipId = selectedClipId,
                    zoomPxPerSec = project.zoomPxPerSec,
                    accent = StudioCyan,
                    dim = StudioCyanDim,
                    onSelect = { onSelectClip(it) },
                  )
                  TimelineTrackLane(
                    label = "A1",
                    clips = project.audioClips(),
                    selectedClipId = selectedClipId,
                    zoomPxPerSec = project.zoomPxPerSec,
                    accent = StudioTurquoise,
                    dim = StudioTurquoiseDim,
                    onSelect = { onSelectClip(it) },
                  )
                }
                // Playhead line
                Box(
                  modifier = Modifier
                    .offset(x = (project.playheadSec * project.zoomPxPerSec).dp)
                    .width(2.dp)
                    .height(114.dp)
                    .background(StudioCyan),
                )
              }
            }
          }
        }

        // Selected Clip Inspector (Trim, Reorder, Audio Gain/Fade, Transitions & Effects)
        if (selectedClip != null) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  selectedClip.name,
                  style = MaterialTheme.typography.titleSmall,
                  color = StudioTextPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onMoveClipOrder(selectedClip.id, -1) }) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Move clip earlier", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onMoveClipOrder(selectedClip.id, 1) }) {
                  Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Move clip later", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
                }
              }

              // Trim controls
              Text("Trim In / Out (${formatTime(selectedClip.trimStartSec)} – ${formatTime(selectedClip.trimEndSec)})", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Slider(
                  value = selectedClip.trimStartSec,
                  onValueChange = { onTrimClip(selectedClip.id, it, selectedClip.trimEndSec) },
                  valueRange = 0f..(selectedClip.sourceDurationSec - 0.1f).coerceAtLeast(0.1f),
                  colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
                  modifier = Modifier.weight(1f),
                )
                Slider(
                  value = selectedClip.trimEndSec,
                  onValueChange = { onTrimClip(selectedClip.id, selectedClip.trimStartSec, it) },
                  valueRange = 0.1f..selectedClip.sourceDurationSec.coerceAtLeast(0.2f),
                  colors = SliderDefaults.colors(thumbColor = StudioTurquoise, activeTrackColor = StudioTurquoise),
                  modifier = Modifier.weight(1f),
                )
              }

              // Audio Volume & Fade In/Out
              if (selectedClip.trackType == MediaTrackType.AUDIO || selectedClip.hasAudio) {
                LabeledMiniSlider("Volume ${(selectedClip.volume * 100).toInt()}%", selectedClip.volume, 0f..1.5f) {
                  onUpdateClipAudio(selectedClip.id, it, selectedClip.fadeInSec, selectedClip.fadeOutSec)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  LabeledMiniSlider("Fade In ${String.format(Locale.US, "%.1fs", selectedClip.fadeInSec)}", selectedClip.fadeInSec, 0f..3f, Modifier.weight(1f)) {
                    onUpdateClipAudio(selectedClip.id, selectedClip.volume, it, selectedClip.fadeOutSec)
                  }
                  LabeledMiniSlider("Fade Out ${String.format(Locale.US, "%.1fs", selectedClip.fadeOutSec)}", selectedClip.fadeOutSec, 0f..3f, Modifier.weight(1f)) {
                    onUpdateClipAudio(selectedClip.id, selectedClip.volume, selectedClip.fadeInSec, it)
                  }
                }
              }

              // Video Transitions & Effects
              if (selectedClip.trackType == MediaTrackType.VIDEO) {
                Text("Transition In", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  VideoTransitionType.entries.forEach { tr ->
                    SelectablePill(tr.label, selectedClip.transitionIn == tr) {
                      onUpdateClipTransition(selectedClip.id, tr, selectedClip.transitionDurationSec)
                    }
                  }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(15.dp))
                  Text("Color Effect", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  VideoEffectType.entries.forEach { fx ->
                    SelectablePill(fx.label, selectedClip.effect == fx) {
                      onUpdateClipEffect(selectedClip.id, fx)
                    }
                  }
                }
              }
            }
          }
        }

        // Export Settings & Action
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = StudioSurface,
          border = BorderStroke(1.dp, StudioBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Export MP4 (MediaCodec H.264 + AAC)", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
              SelectablePill("720p", project.width == 1280) { onUpdateExportFormat(1280, 720, project.fps) }
              SelectablePill("1080p", project.width == 1920) { onUpdateExportFormat(1920, 1080, project.fps) }
              Spacer(Modifier.width(8.dp))
              listOf(24, 30, 60).forEach { f ->
                SelectablePill("$f fps", project.fps == f) { onUpdateExportFormat(project.width, project.height, f) }
              }
            }

            if (isExporting) {
              LinearProgressIndicator(
                progress = { exportProgressFraction },
                color = StudioCyan,
                trackColor = StudioSurfaceElevated,
                modifier = Modifier.fillMaxWidth(),
              )
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(exportStatusMessage ?: "Encoding…", style = StudioMonoStyle, color = StudioTextSecondary)
                OutlinedButton(onClick = onCancelExport) {
                  Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Cancel")
                }
              }
            } else {
              Button(
                onClick = onStartExport,
                enabled = project.clips.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgDeep),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("seq_export_button"),
              ) {
                Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export Sequence MP4")
              }
            }

            if (exportedFile != null && !isExporting) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onSaveExport(exportedFile) }, modifier = Modifier.weight(1f)) {
                  Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Save")
                }
                OutlinedButton(onClick = { onShareExport(exportedFile) }, modifier = Modifier.weight(1f)) {
                  Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Share")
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
private fun TimelineTrackLane(
  label: String,
  clips: List<MediaClip>,
  selectedClipId: String?,
  zoomPxPerSec: Float,
  accent: Color,
  dim: Color,
  onSelect: (String) -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(42.dp)
      .clip(RoundedCornerShape(6.dp))
      .background(StudioBgDeep),
  ) {
    clips.forEach { clip ->
      val selected = clip.id == selectedClipId
      Box(
        modifier = Modifier
          .offset(x = (clip.startOnTimelineSec * zoomPxPerSec).dp)
          .width(max(52f, clip.durationSec * zoomPxPerSec).dp)
          .fillMaxHeight()
          .padding(vertical = 2.dp, horizontal = 1.dp)
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(6.dp))
          .background(if (selected) dim else StudioSurfaceElevated)
          .border(1.dp, if (selected) accent else accent.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
          .clickable { onSelect(clip.id) }
          .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
      ) {
        Text(
          text = clip.name,
          style = MaterialTheme.typography.labelSmall,
          color = if (selected) accent else StudioTextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    Surface(
      color = StudioPanelSolid.copy(alpha = 0.85f),
      shape = RoundedCornerShape(4.dp),
      modifier = Modifier.align(Alignment.TopStart).padding(2.dp),
    ) {
      Text(label, style = StudioMonoStyle, color = accent, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
    }
  }
}

@Composable
private fun CompactChipBtn(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  enabled: Boolean,
  onClick: () -> Unit,
  tag: String,
  isDanger: Boolean = false,
) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(6.dp))
      .background(if (isDanger) StudioDanger.copy(alpha = 0.14f) else StudioSurfaceElevated)
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 4.dp)
      .testTag(tag),
    contentAlignment = Alignment.Center,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
      Icon(icon, contentDescription = label, tint = when {
        !enabled -> StudioTextMuted.copy(alpha = 0.4f)
        isDanger -> StudioDanger
        else -> StudioCyan
      }, modifier = Modifier.size(14.dp))
      Text(label, style = MaterialTheme.typography.labelSmall, color = when {
        !enabled -> StudioTextMuted.copy(alpha = 0.4f)
        isDanger -> StudioDanger
        else -> StudioTextPrimary
      })
    }
  }
}

@Composable
private fun LabeledMiniSlider(
  label: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  modifier: Modifier = Modifier,
  onChange: (Float) -> Unit,
) {
  Column(modifier = modifier) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
      modifier = Modifier.height(28.dp),
    )
  }
}

@Composable
private fun SelectablePill(label: String, selected: Boolean, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(7.dp))
      .background(if (selected) StudioCyanDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioCyan else StudioBorder, RoundedCornerShape(7.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 5.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioCyan else StudioTextSecondary)
  }
}

private fun formatTime(sec: Float): String {
  val total = max(0f, sec)
  val m = (total / 60f).toInt()
  val s = total - m * 60f
  return String.format(Locale.US, "%02d:%04.1f", m, s)
}

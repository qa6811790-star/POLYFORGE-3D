package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.mocap.MocapFrame
import com.example.engine.mocap.MocapTake
import com.example.engine.mocap.MotionCaptureEngine
import com.example.engine.mocap.PoseLandmarkNames
import com.example.engine.mocap.PoseLandmarkSample
import com.example.engine.mocap.SavedMocapMeta
import com.example.engine.mocap.TrackingQuality
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDangerDim
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseDetectorOptionsBase
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun MotionCaptureSheet(
  activeTake: MocapTake?,
  savedTakes: List<SavedMocapMeta>,
  hasCompatibleSkeleton: Boolean,
  retargetSummary: String?,
  onDismiss: () -> Unit,
  onTakeRecorded: (MocapTake) -> Unit,
  onSmoothTake: (Float) -> Unit,
  onTrimTake: (Float, Float) -> Unit,
  onSaveTake: () -> Unit,
  onLoadTake: (String) -> Unit,
  onDeleteTake: (String) -> Unit,
  onRetargetToRig: () -> Unit,
  onCreateHumanArmature: () -> Unit,
  onExportClipJson: () -> Unit,
  onExportTakeJson: () -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    )
  }
  val permLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasCameraPermission = granted
  }

  var useFrontCamera by remember { mutableStateOf(true) }
  var isRecording by remember { mutableStateOf(false) }
  var recordingStartNs by remember { mutableStateOf(0L) }
  var liveFrame by remember { mutableStateOf<MocapFrame?>(null) }
  var trackingQuality by remember { mutableStateOf(TrackingQuality.NO_SUBJECT) }
  var cameraError by remember { mutableStateOf<String?>(null) }
  val recordedBuffer = remember { mutableStateListOf<MocapFrame>() }

  // Playback preview of active take
  var isPlayingTake by remember { mutableStateOf(false) }
  var playbackTimeSec by remember { mutableFloatStateOf(0f) }
  var smoothingAlpha by remember { mutableFloatStateOf(0.35f) }
  var trimStartFrac by remember { mutableFloatStateOf(0f) }
  var trimEndFrac by remember { mutableFloatStateOf(1f) }
  var frameCounter by remember { mutableIntStateOf(0) }

  LaunchedEffect(activeTake?.id) {
    playbackTimeSec = 0f
    trimStartFrac = 0f
    trimEndFrac = 1f
    isPlayingTake = false
  }

  LaunchedEffect(isPlayingTake, activeTake) {
    val take = activeTake ?: return@LaunchedEffect
    if (!isPlayingTake || take.frames.size < 2) return@LaunchedEffect
    val dur = take.durationSec.coerceAtLeast(0.1f)
    var lastNs = System.nanoTime()
    while (isPlayingTake) {
      delay(33L)
      val nowNs = System.nanoTime()
      val dt = ((nowNs - lastNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.2f)
      lastNs = nowNs
      playbackTimeSec = (playbackTimeSec + dt).let { if (it > dur) 0f else it }
    }
  }

  val displayedFrame = remember(isPlayingTake, playbackTimeSec, activeTake, liveFrame, isRecording) {
    if (isRecording || activeTake == null || (!isPlayingTake && playbackTimeSec <= 0.001f)) {
      liveFrame
    } else {
      val base = activeTake.frames.firstOrNull()?.timestampSec ?: 0f
      val target = base + playbackTimeSec
      activeTake.frames.minByOrNull { kotlin.math.abs(it.timestampSec - target) } ?: liveFrame
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxSize()
        .padding(8.dp)
        .testTag("mocap_sheet"),
      shape = RoundedCornerShape(16.dp),
      color = StudioPanelSolid,
      border = BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(StudioBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
          Spacer(Modifier.width(8.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text("Motion Capture", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
            Text("CameraX + ML Kit 33-Landmark Pose", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
          }
          if (hasCameraPermission) {
            IconButton(
              onClick = { useFrontCamera = !useFrontCamera },
              modifier = Modifier.testTag("mocap_switch_camera_button"),
            ) {
              Icon(Icons.Rounded.Cameraswitch, contentDescription = "Switch camera", tint = StudioCyan)
            }
          }
          IconButton(onClick = onDismiss, modifier = Modifier.testTag("mocap_close_button")) {
            Icon(Icons.Rounded.Close, contentDescription = "Close Motion Capture", tint = StudioTextSecondary)
          }
        }

        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Honest capability notice
          Surface(
            shape = RoundedCornerShape(9.dp),
            color = StudioCyanDim.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.35f)),
          ) {
            Row(modifier = Modifier.padding(9.dp), verticalAlignment = Alignment.Top) {
              Icon(Icons.Rounded.Info, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp).padding(top = 1.dp))
              Spacer(Modifier.width(8.dp))
              Text(
                "Full-body 33-landmark pose tracking is active on-device (including coarse thumb/index/pinky wrist tips). " +
                  "Fine 21-joint finger articulation and facial blendshape expressions are not supported by ML Kit Pose Detection.",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
              )
            }
          }

          // Camera Viewport + Skeleton Overlay
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .aspectRatio(4f / 3f)
              .clip(RoundedCornerShape(12.dp))
              .background(StudioBgDeep)
              .border(1.dp, if (isRecording) StudioDanger else StudioBorder, RoundedCornerShape(12.dp)),
          ) {
            if (!hasCameraPermission) {
              Column(
                modifier = Modifier.fillMaxSize().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
              ) {
                Icon(Icons.Rounded.Videocam, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                Text("Camera permission required for live pose tracking", style = MaterialTheme.typography.bodyMedium, color = StudioTextPrimary)
                Spacer(Modifier.height(4.dp))
                Text("Frames are processed strictly on-device and never uploaded.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
                Spacer(Modifier.height(12.dp))
                Button(
                  onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                  colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0E1216)),
                  modifier = Modifier.testTag("mocap_request_camera_button"),
                ) {
                  Text("Grant Camera Access")
                }
              }
            } else {
              CameraPosePreview(
                useFrontCamera = useFrontCamera,
                lifecycleOwner = lifecycleOwner,
                onFrameDetected = { frame ->
                  liveFrame = frame
                  frameCounter++
                  trackingQuality = MotionCaptureEngine.assessTrackingQuality(frame)
                  if (isRecording) {
                    val relT = ((System.nanoTime() - recordingStartNs) / 1_000_000_000.0).toFloat().coerceAtLeast(0f)
                    recordedBuffer.add(frame.copy(timestampSec = relT))
                  }
                },
                onError = { msg -> cameraError = msg },
                modifier = Modifier.fillMaxSize(),
              )

              // Live / Playback Skeleton Overlay
              SkeletonOverlayCanvas(
                frame = displayedFrame,
                mirrorX = useFrontCamera && !isPlayingTake,
                modifier = Modifier.fillMaxSize(),
              )

              // Quality badge
              val qColor = when (trackingQuality) {
                TrackingQuality.GOOD -> StudioSuccess
                TrackingQuality.PARTIAL -> StudioGold
                TrackingQuality.POOR_LIGHTING -> StudioDanger
                TrackingQuality.NO_SUBJECT -> StudioTextSecondary
              }
              Surface(
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
                shape = RoundedCornerShape(6.dp),
                color = StudioBgDeep.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, qColor.copy(alpha = 0.65f)),
              ) {
                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                  Box(Modifier.size(7.dp).clip(CircleShape).background(qColor))
                  Spacer(Modifier.width(5.dp))
                  Text(trackingQuality.label, style = StudioMonoStyle, color = qColor)
                }
              }

              // Recording indicator
              if (isRecording) {
                val secs = recordedBuffer.lastOrNull()?.timestampSec ?: 0f
                Surface(
                  modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                  shape = RoundedCornerShape(6.dp),
                  color = StudioDangerDim.copy(alpha = 0.92f),
                  border = BorderStroke(1.dp, StudioDanger),
                ) {
                  Text(
                    String.format(Locale.US, "REC %.1fs • %df", secs, recordedBuffer.size),
                    style = StudioMonoStyle,
                    color = StudioDanger,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  )
                }
              }

              // Error overlay if camera fails
              cameraError?.let { err ->
                Surface(
                  modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                  shape = RoundedCornerShape(8.dp),
                  color = StudioDangerDim,
                  border = BorderStroke(1.dp, StudioDanger),
                ) {
                  Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(err, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                  }
                }
              }
            }
          }

          // Capture Controls
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = {
                if (!hasCameraPermission) {
                  permLauncher.launch(Manifest.permission.CAMERA)
                  return@Button
                }
                if (isRecording) {
                  isRecording = false
                  if (recordedBuffer.isNotEmpty()) {
                    val take = MocapTake(
                      name = "Capture ${savedTakes.size + 1}",
                      fps = 30,
                      frames = recordedBuffer.toList(),
                    )
                    onTakeRecorded(take)
                  }
                } else {
                  isPlayingTake = false
                  recordedBuffer.clear()
                  recordingStartNs = System.nanoTime()
                  isRecording = true
                }
              },
              modifier = Modifier.weight(1f).testTag("mocap_record_button"),
              colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecording) StudioDanger else StudioCyan,
                contentColor = if (isRecording) Color.White else Color(0xFF0E1216),
              ),
            ) {
              Icon(
                if (isRecording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(if (isRecording) "Stop Capture" else "Record Motion")
            }

            OutlinedButton(
              onClick = {
                if (activeTake != null && activeTake.frames.size >= 2) {
                  isPlayingTake = !isPlayingTake
                }
              },
              enabled = activeTake != null && activeTake.frames.size >= 2 && !isRecording,
              modifier = Modifier.testTag("mocap_play_button"),
            ) {
              Icon(if (isPlayingTake) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(4.dp))
              Text(if (isPlayingTake) "Pause" else "Preview", color = StudioTextPrimary)
            }
          }

          // Active Take Cleanup, Trim, Retarget & Export Card
          if (activeTake != null) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = StudioSurface,
              border = BorderStroke(1.dp, StudioBorder),
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val jitter = remember(activeTake) { MotionCaptureEngine.averageJitter(activeTake) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(activeTake.name, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                    Text(
                      String.format(Locale.US, "%d frames • %.2fs • Jitter %.3f", activeTake.frames.size, activeTake.durationSec, jitter),
                      style = StudioMonoStyle,
                      color = StudioTextMuted,
                    )
                  }
                  IconButton(onClick = onSaveTake, modifier = Modifier.testTag("mocap_save_button")) {
                    Icon(Icons.Rounded.Save, contentDescription = "Save motion take", tint = StudioCyan)
                  }
                }

                // Playback Scrubber
                val dur = activeTake.durationSec.coerceAtLeast(0.1f)
                Slider(
                  value = playbackTimeSec.coerceIn(0f, dur),
                  onValueChange = { isPlayingTake = false; playbackTimeSec = it },
                  valueRange = 0f..dur,
                  colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
                )

                // Smoothing cleanup
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text("Smooth α: ${String.format(Locale.US, "%.2f", smoothingAlpha)}", style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.width(100.dp))
                  Slider(
                    value = smoothingAlpha,
                    onValueChange = { smoothingAlpha = it },
                    valueRange = 0.1f..0.85f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
                  )
                  Spacer(Modifier.width(6.dp))
                  OutlinedButton(
                    onClick = { onSmoothTake(smoothingAlpha) },
                    modifier = Modifier.testTag("mocap_smooth_button"),
                  ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp), tint = StudioCyan)
                    Spacer(Modifier.width(4.dp))
                    Text("Clean", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                  }
                }

                // Trim controls
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text("Trim", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, modifier = Modifier.width(36.dp))
                  Slider(
                    value = trimStartFrac,
                    onValueChange = { trimStartFrac = it.coerceAtMost((trimEndFrac - 0.1f).coerceAtLeast(0f)) },
                    valueRange = 0f..0.9f,
                    modifier = Modifier.weight(1f),
                  )
                  Slider(
                    value = trimEndFrac,
                    onValueChange = { trimEndFrac = it.coerceAtLeast((trimStartFrac + 0.1f).coerceAtMost(1f)) },
                    valueRange = 0.1f..1f,
                    modifier = Modifier.weight(1f),
                  )
                  OutlinedButton(
                    onClick = { onTrimTake(dur * trimStartFrac, dur * trimEndFrac) },
                    modifier = Modifier.testTag("mocap_trim_button"),
                  ) {
                    Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(15.dp), tint = StudioCyan)
                  }
                }

                // Retargeting onto Active 3D Rig / Timeline
                if (!hasCompatibleSkeleton) {
                  OutlinedButton(
                    onClick = onCreateHumanArmature,
                    modifier = Modifier.fillMaxWidth().testTag("mocap_add_armature_button"),
                  ) {
                    Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Human Armature to Scene First", color = StudioCyan)
                  }
                }
                Button(
                  onClick = onRetargetToRig,
                  enabled = hasCompatibleSkeleton,
                  modifier = Modifier.fillMaxWidth().testTag("mocap_retarget_button"),
                  colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0E1216)),
                ) {
                  Text("Apply & Retarget to Character Rig + Timeline")
                }

                retargetSummary?.let { summary ->
                  Text(summary, style = MaterialTheme.typography.labelSmall, color = StudioSuccess)
                }

                // Export JSON options
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  OutlinedButton(onClick = onExportTakeJson, modifier = Modifier.weight(1f).testTag("mocap_export_take_button")) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(15.dp), tint = StudioCyan)
                    Spacer(Modifier.width(4.dp))
                    Text("Export Take", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                  }
                  OutlinedButton(onClick = onExportClipJson, modifier = Modifier.weight(1f).testTag("mocap_export_clip_button")) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(15.dp), tint = StudioCyan)
                    Spacer(Modifier.width(4.dp))
                    Text("Export Anim", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                  }
                }
              }
            }
          }

          // Saved Takes Library
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioBorder),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Saved Motion Takes (${savedTakes.size})", style = MaterialTheme.typography.titleSmall, color = StudioCyan)
              if (savedTakes.isEmpty()) {
                Text("No saved captures yet. Record a take and tap Save.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
              } else {
                savedTakes.forEach { meta ->
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(8.dp))
                      .background(StudioBgDeep)
                      .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                      .clickable { onLoadTake(meta.fileName) }
                      .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(meta.name, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
                      Text(String.format(Locale.US, "%d frames • %.2fs", meta.frameCount, meta.durationSec), style = StudioMonoStyle, color = StudioTextMuted)
                    }
                    IconButton(onClick = { onDeleteTake(meta.fileName) }) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete take", tint = StudioDanger, modifier = Modifier.size(18.dp))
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

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraPosePreview(
  useFrontCamera: Boolean,
  lifecycleOwner: androidx.lifecycle.LifecycleOwner,
  onFrameDetected: (MocapFrame) -> Unit,
  onError: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val previewView = remember {
    PreviewView(context).apply {
      scaleType = PreviewView.ScaleType.FILL_CENTER
      implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    }
  }
  val executor = remember { Executors.newSingleThreadExecutor() }
  val detector = remember {
    PoseDetection.getClient(
      PoseDetectorOptions.Builder()
        .setDetectorMode(PoseDetectorOptionsBase.STREAM_MODE)
        .build()
    )
  }
  val disposed = remember { AtomicBoolean(false) }

  DisposableEffect(useFrontCamera, lifecycleOwner) {
    disposed.set(false)
    val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
    var boundProvider: ProcessCameraProvider? = null

    cameraProviderFuture.addListener({
      if (disposed.get()) return@addListener
      runCatching {
        val provider = cameraProviderFuture.get()
        boundProvider = provider
        val preview = Preview.Builder().build().also {
          it.setSurfaceProvider(previewView.surfaceProvider)
        }
        val analysis = ImageAnalysis.Builder()
          .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
          .build()

        analysis.setAnalyzer(executor) { imageProxy ->
          val mediaImg = imageProxy.image
          if (mediaImg == null || disposed.get()) {
            imageProxy.close()
            return@setAnalyzer
          }
          val rotation = imageProxy.imageInfo.rotationDegrees
          // Fast Y-plane luma average for low-light warning
          val yPlane = imageProxy.planes.firstOrNull()?.buffer
          var meanLuma = 128f
          if (yPlane != null && yPlane.remaining() > 0) {
            val dup = yPlane.duplicate()
            val step = (dup.remaining() / 256).coerceAtLeast(1)
            var sum = 0L
            var cnt = 0
            var idx = 0
            val cap = dup.limit()
            while (idx < cap) {
              sum += (dup.get(idx).toInt() and 0xFF)
              cnt++
              idx += step
            }
            if (cnt > 0) meanLuma = sum.toFloat() / cnt
          }

          val imgW = if (rotation == 90 || rotation == 270) imageProxy.height else imageProxy.width
          val imgH = if (rotation == 90 || rotation == 270) imageProxy.width else imageProxy.height
          val inputImage = InputImage.fromMediaImage(mediaImg, rotation)

          detector.process(inputImage)
            .addOnSuccessListener { pose ->
              if (disposed.get()) return@addOnSuccessListener
              val landmarks = LinkedHashMap<String, PoseLandmarkSample>()
              var confSum = 0f
              for (lm in pose.allPoseLandmarks) {
                val name = PoseLandmarkNames.BY_MLKIT_TYPE[lm.landmarkType] ?: continue
                val nx = (lm.position.x / imgW.coerceAtLeast(1)).coerceIn(0f, 1f)
                val ny = (lm.position.y / imgH.coerceAtLeast(1)).coerceIn(0f, 1f)
                val p3 = lm.position3D
                // Flip Y to match Y-up right-handed 3D viewport coordinates
                landmarks[name] = PoseLandmarkSample(
                  name = name,
                  normX = nx,
                  normY = ny,
                  x = p3.x / 100f,
                  y = -p3.y / 100f,
                  z = -p3.z / 100f,
                  visibility = lm.inFrameLikelihood,
                )
                confSum += lm.inFrameLikelihood
              }
              val avgConf = if (landmarks.isNotEmpty()) confSum / landmarks.size else 0f
              onFrameDetected(
                MocapFrame(
                  timestampSec = (System.nanoTime() / 1_000_000_000.0).toFloat(),
                  landmarks = landmarks,
                  trackingConfidence = avgConf,
                  meanLuma = meanLuma,
                )
              )
            }
            .addOnFailureListener { err ->
              if (!disposed.get()) onError(err.message ?: "Pose detection error")
            }
            .addOnCompleteListener {
              imageProxy.close()
            }
        }

        val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        provider.unbindAll()
        provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
      }.onFailure { err ->
        onError(err.message ?: "Camera unavailable on this device")
      }
    }, ContextCompat.getMainExecutor(context))

    onDispose {
      disposed.set(true)
      runCatching { boundProvider?.unbindAll() }
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      disposed.set(true)
      runCatching { detector.close() }
      runCatching { executor.shutdown() }
    }
  }

  AndroidView(factory = { previewView }, modifier = modifier)
}

@Composable
private fun SkeletonOverlayCanvas(
  frame: MocapFrame?,
  mirrorX: Boolean,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val lm = frame?.landmarks ?: return@Canvas
    if (lm.isEmpty()) return@Canvas
    fun pt(sample: PoseLandmarkSample): Offset {
      val nx = if (mirrorX) (1f - sample.normX) else sample.normX
      return Offset(nx * size.width, sample.normY * size.height)
    }
    for ((aName, bName) in PoseLandmarkNames.SKELETON_EDGES) {
      val a = lm[aName] ?: continue
      val b = lm[bName] ?: continue
      if (a.visibility < 0.25f || b.visibility < 0.25f) continue
      val alpha = ((a.visibility + b.visibility) * 0.5f).coerceIn(0.3f, 1f)
      drawLine(
        color = StudioCyan.copy(alpha = alpha),
        start = pt(a),
        end = pt(b),
        strokeWidth = 4.5f,
        cap = StrokeCap.Round,
      )
    }
    for (sample in lm.values) {
      if (sample.visibility < 0.25f) continue
      drawCircle(
        color = if (sample.visibility > 0.65f) StudioSuccess else StudioGold,
        radius = 6f,
        center = pt(sample),
      )
    }
  }
}

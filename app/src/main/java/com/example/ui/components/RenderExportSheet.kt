package com.example.ui.components

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.engine.render.DeviceRenderCapabilities
import com.example.engine.render.ExportFormat
import com.example.engine.render.ExportProgress
import com.example.engine.render.ExportResult
import com.example.engine.render.RenderConfig
import com.example.engine.render.RenderJobStatus
import com.example.engine.render.RenderMode
import com.example.engine.render.RenderProgress
import com.example.engine.render.RenderQualityProfile
import com.example.engine.render.RenderQueueEngine
import com.example.engine.render.RenderQueueJob
import com.example.engine.render.RenderResolution
import com.example.engine.render.VideoExportConfig
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RenderExportSheet(
  capabilities: DeviceRenderCapabilities,
  renderConfig: RenderConfig,
  exportConfig: VideoExportConfig,
  isRendering: Boolean,
  renderProgress: RenderProgress?,
  renderedBitmap: Bitmap?,
  isExporting: Boolean,
  exportProgress: ExportProgress?,
  exportResult: ExportResult?,
  exportError: String?,
  audioFileName: String?,
  onDismiss: () -> Unit,
  onUpdateRenderConfig: (RenderConfig) -> Unit,
  onStartRender: () -> Unit,
  onCancelRender: () -> Unit,
  onSaveRenderedStill: () -> Unit,
  onShareRenderedStill: () -> Unit,
  onUpdateExportConfig: (VideoExportConfig) -> Unit,
  onPickAudioTrack: () -> Unit,
  onClearAudioTrack: () -> Unit,
  onStartExport: () -> Unit,
  onCancelExport: () -> Unit,
  onSaveExportToStorage: () -> Unit,
  onShareExport: () -> Unit,
  qualityProfile: RenderQualityProfile = RenderQualityProfile.MEDIUM,
  denoiseStrength: Float = 0.35f,
  renderQueue: List<RenderQueueJob> = emptyList(),
  onSelectQualityProfile: (RenderQualityProfile) -> Unit = {},
  onUpdateDenoiseStrength: (Float) -> Unit = {},
  onAddToQueue: (Boolean) -> Unit = {},
  onCancelQueueJob: (String) -> Unit = {},
  onRetryQueueJob: (String) -> Unit = {},
  onClearCompletedJobs: () -> Unit = {},
) {
  var activeTab by remember { mutableStateOf(0) } // 0=Still Render, 1=Video Export, 2=Queue

  ModalBottomSheet(
    onDismissRequest = { if (!isRendering && !isExporting) onDismiss() },
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = StudioPanelSolid,
    contentColor = StudioTextPrimary,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Render & Export Studio", style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary)
        IconButton(onClick = onDismiss, enabled = !isRendering && !isExporting) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = StudioTextSecondary)
        }
      }

      // Tabs
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SheetTabBtn(Icons.Rounded.PhotoCamera, "Still", activeTab == 0, "tab_render_still", { activeTab = 0 }, Modifier.weight(1f))
        SheetTabBtn(Icons.Rounded.MovieCreation, "Video", activeTab == 1, "tab_video_export", { activeTab = 1 }, Modifier.weight(1f))
        SheetTabBtn(Icons.Rounded.CloudQueue, "Queue (${renderQueue.size})", activeTab == 2, "tab_render_queue", { activeTab = 2 }, Modifier.weight(1f))
      }

      // Honest Device Capability & Backend Banner
      Surface(
        shape = RoundedCornerShape(9.dp),
        color = StudioSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
              "RAM: ${capabilities.availableRamMb}/${capabilities.totalRamMb} MB • GPU: ${capabilities.maxTextureSize}px",
              style = StudioMonoStyle,
              color = StudioTextSecondary,
            )
            Text(
              if (capabilities.supportsAvc4k) "H.264 4K" else if (capabilities.supportsAvc1080p) "H.264 1080p" else "H.264 720p",
              style = StudioMonoStyle,
              color = StudioOrange,
            )
          }
          Text(
            RenderQueueEngine.backendCapabilitySummary(capabilities),
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextMuted,
          )
        }
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .height(430.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (activeTab == 0) {
          StillRenderContent(
            capabilities = capabilities,
            config = renderConfig,
            qualityProfile = qualityProfile,
            denoiseStrength = denoiseStrength,
            isRendering = isRendering,
            progress = renderProgress,
            renderedBitmap = renderedBitmap,
            error = exportError,
            onUpdateConfig = onUpdateRenderConfig,
            onSelectQualityProfile = onSelectQualityProfile,
            onUpdateDenoiseStrength = onUpdateDenoiseStrength,
            onStartRender = onStartRender,
            onAddToQueue = { onAddToQueue(false) },
            onCancelRender = onCancelRender,
            onSaveStill = onSaveRenderedStill,
            onShareStill = onShareRenderedStill,
          )
        } else if (activeTab == 1) {
          VideoExportContent(
            capabilities = capabilities,
            config = exportConfig,
            isExporting = isExporting,
            progress = exportProgress,
            result = exportResult,
            error = exportError,
            audioFileName = audioFileName,
            onUpdateConfig = onUpdateExportConfig,
            onPickAudioTrack = onPickAudioTrack,
            onClearAudioTrack = onClearAudioTrack,
            onStartExport = onStartExport,
            onCancelExport = onCancelExport,
            onSaveExport = onSaveExportToStorage,
            onShareExport = onShareExport,
          )
        } else {
          RenderQueueTabContent(
            queue = renderQueue,
            onAddStillJob = { onAddToQueue(false) },
            onAddVideoJob = { onAddToQueue(true) },
            onCancelJob = onCancelQueueJob,
            onRetryJob = onRetryQueueJob,
            onClearCompleted = onClearCompletedJobs,
          )
        }
      }
    }
  }
}

@Composable
private fun StillRenderContent(
  capabilities: DeviceRenderCapabilities,
  config: RenderConfig,
  qualityProfile: RenderQualityProfile,
  denoiseStrength: Float,
  isRendering: Boolean,
  progress: RenderProgress?,
  renderedBitmap: Bitmap?,
  error: String?,
  onUpdateConfig: (RenderConfig) -> Unit,
  onSelectQualityProfile: (RenderQualityProfile) -> Unit,
  onUpdateDenoiseStrength: (Float) -> Unit,
  onStartRender: () -> Unit,
  onAddToQueue: () -> Unit,
  onCancelRender: () -> Unit,
  onSaveStill: () -> Unit,
  onShareStill: () -> Unit,
) {
  // Live Render Preview Window
  val displayBmp = progress?.previewBitmap ?: renderedBitmap
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = Color(0xFF0E1014),
    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorderBright),
    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
  ) {
    Box(contentAlignment = Alignment.Center) {
      if (displayBmp != null && !displayBmp.isRecycled) {
        Image(
          bitmap = displayBmp.asImageBitmap(),
          contentDescription = "Rendered frame preview",
          contentScale = ContentScale.Fit,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = StudioTextMuted, modifier = Modifier.size(30.dp))
          Text("Render Preview Window", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
        }
      }
    }
  }

  if (isRendering && progress != null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      LinearProgressIndicator(
        progress = { progress.currentSample.toFloat() / progress.totalSamples.coerceAtLeast(1) },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = StudioOrange,
        trackColor = StudioSurfaceElevated,
      )
      Text(
        "Sample ${progress.currentSample} / ${progress.totalSamples} • ${String.format("%.1f", progress.elapsedMs / 1000f)}s",
        style = StudioMonoStyle,
        color = StudioTextSecondary,
      )
    }
  }

  error?.let {
    WarningBanner(it)
  }

  // Render Action Buttons
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    if (isRendering) {
      OutlinedButton(
        onClick = onCancelRender,
        modifier = Modifier.weight(1f).height(48.dp).testTag("cancel_render_button"),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioDanger),
      ) {
        Icon(Icons.Rounded.Cancel, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Cancel Render", color = StudioDanger)
      }
    } else {
      Button(
        onClick = onStartRender,
        enabled = capabilities.isResolutionSupported(config.resolution, forVideo = false),
        modifier = Modifier.weight(1f).height(48.dp).testTag("start_render_button"),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
      ) {
        Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Render")
      }
      OutlinedButton(
        onClick = onAddToQueue,
        modifier = Modifier.height(48.dp).testTag("add_render_queue_button"),
        shape = RoundedCornerShape(10.dp),
      ) {
        Text("+ Queue", color = StudioOrange)
      }
    }
  }

  if (renderedBitmap != null && !isRendering) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(onClick = onSaveStill, modifier = Modifier.weight(1f).height(44.dp).testTag("save_render_button"), shape = RoundedCornerShape(10.dp)) {
        Icon(Icons.Rounded.Download, contentDescription = null, tint = StudioTextPrimary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Save PNG", color = StudioTextPrimary)
      }
      OutlinedButton(onClick = onShareStill, modifier = Modifier.weight(1f).height(44.dp).testTag("share_render_button"), shape = RoundedCornerShape(10.dp)) {
        Icon(Icons.Rounded.Share, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Share", color = StudioOrange)
      }
    }
  }

  // Quality & Mode Controls
  SectionCard("Quality Profile & Denoiser") {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      RenderQualityProfile.entries.forEach { prof ->
        SelectPill(prof.label, qualityProfile == prof, { onSelectQualityProfile(prof) }, Modifier.weight(1f))
      }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text("Bilateral Edge-Preserving Denoise", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      Text("${(denoiseStrength * 100).toInt()}%", style = StudioMonoStyle, color = StudioOrange)
    }
    Slider(
      value = denoiseStrength,
      onValueChange = onUpdateDenoiseStrength,
      valueRange = 0f..1f,
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange, inactiveTrackColor = StudioSurfaceElevated),
    )
  }

  SectionCard("Render Settings") {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      RenderMode.entries.forEach { m ->
        SelectPill(m.label, config.mode == m, { onUpdateConfig(config.copy(mode = m)) }, Modifier.weight(1f))
      }
    }
    Text("Resolution (~${config.estimatedMemoryMb()} MB working RAM)", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      RenderResolution.entries.forEach { res ->
        SelectPill(res.shortLabel, config.resolution == res, { onUpdateConfig(config.copy(resolution = res)) }, Modifier.weight(1f))
      }
    }
    capabilities.supportMessage(config.resolution, forVideo = false)?.let { WarningBanner(it) }

    if (config.mode == RenderMode.HIGH_QUALITY) {
      Text("Accumulation Samples (AA)", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(1, 2, 4, 8).forEach { s ->
          SelectPill("${s}×", config.samples == s, { onUpdateConfig(config.copy(samples = s)) }, Modifier.weight(1f))
        }
      }
    }

    ToggleOpt("Use Active Scene Camera", config.useSceneCamera) { onUpdateConfig(config.copy(useSceneCamera = it)) }
    ToggleOpt("Shadows (PCF Map)", config.enableShadows) { onUpdateConfig(config.copy(enableShadows = it)) }
    ToggleOpt("Ambient Occlusion", config.enableAo) { onUpdateConfig(config.copy(enableAo = it)) }
    ToggleOpt("Jittered Anti-Aliasing", config.enableAntiAliasing) { onUpdateConfig(config.copy(enableAntiAliasing = it)) }
    ToggleOpt("Depth of Field (Active Cam)", config.enableDof) { onUpdateConfig(config.copy(enableDof = it)) }
  }

  // Scalable Cloud Render Architecture hook
  SectionCard("Cloud Render Architecture") {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Icon(Icons.Rounded.CloudQueue, contentDescription = null, tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
      Text("Local On-Device GPU Engine Active", style = MaterialTheme.typography.labelMedium, color = StudioOrange)
    }
    Text(
      "Optional remote render farm endpoint (for off-device 4K path tracing integration). Frames currently render locally using OpenGL ES 2.0.",
      style = MaterialTheme.typography.bodySmall,
      color = StudioTextMuted,
    )
    OutlinedTextField(
      value = config.cloudEndpointUrl,
      onValueChange = { onUpdateConfig(config.copy(cloudEndpointUrl = it)) },
      singleLine = true,
      placeholder = { Text("https://render-queue.example.com/v1", style = MaterialTheme.typography.bodySmall) },
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

@Composable
private fun VideoExportContent(
  capabilities: DeviceRenderCapabilities,
  config: VideoExportConfig,
  isExporting: Boolean,
  progress: ExportProgress?,
  result: ExportResult?,
  error: String?,
  audioFileName: String?,
  onUpdateConfig: (VideoExportConfig) -> Unit,
  onPickAudioTrack: () -> Unit,
  onClearAudioTrack: () -> Unit,
  onStartExport: () -> Unit,
  onCancelExport: () -> Unit,
  onSaveExport: () -> Unit,
  onShareExport: () -> Unit,
) {
  // Rendered Video Preview
  if (result != null && result.format == ExportFormat.MP4_H264 && result.file.exists() && !isExporting) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = Color.Black,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange.copy(alpha = 0.6f)),
      modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
    ) {
      AndroidView(
        factory = { ctx ->
          VideoView(ctx).apply {
            setVideoURI(Uri.fromFile(result.file))
            setOnPreparedListener { mp: MediaPlayer ->
              mp.isLooping = true
              start()
            }
          }
        },
        modifier = Modifier.fillMaxSize(),
      )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF45C47D), modifier = Modifier.size(16.dp))
      Text(
        "${result.width}×${result.height} • ${result.fps}fps • ${result.frameCount}f • ${String.format("%.2f", result.sizeBytes / (1024f * 1024f))} MB",
        style = StudioMonoStyle,
        color = StudioTextPrimary,
      )
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(
        onClick = onSaveExport,
        modifier = Modifier.weight(1f).height(46.dp).testTag("save_video_button"),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
      ) {
        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Save to Device")
      }
      OutlinedButton(
        onClick = onShareExport,
        modifier = Modifier.weight(1f).height(46.dp).testTag("share_video_button"),
        shape = RoundedCornerShape(10.dp),
      ) {
        Icon(Icons.Rounded.Share, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text("Share", color = StudioOrange)
      }
    }
  } else if (result != null && result.format == ExportFormat.IMAGE_SEQUENCE && !isExporting) {
    SectionCard("PNG Sequence Ready") {
      Text(
        "${result.frameCount} PNG frames (${result.width}×${result.height}) • ${String.format("%.2f", result.sizeBytes / (1024f * 1024f))} MB ZIP",
        style = StudioMonoStyle,
        color = StudioTextPrimary,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onSaveExport, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A))) {
          Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Save ZIP")
        }
        OutlinedButton(onClick = onShareExport, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(10.dp)) {
          Icon(Icons.Rounded.Share, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("Share", color = StudioOrange)
        }
      }
    }
  }

  if (isExporting && progress != null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      LinearProgressIndicator(
        progress = { progress.fraction },
        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
        color = StudioOrange,
        trackColor = StudioSurfaceElevated,
      )
      Text(progress.message, style = StudioMonoStyle, color = StudioTextSecondary)
    }
  }

  error?.let { WarningBanner(it) }

  // Export / Cancel CTA
  if (isExporting) {
    OutlinedButton(
      onClick = onCancelExport,
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cancel_export_button"),
      shape = RoundedCornerShape(10.dp),
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioDanger),
    ) {
      Icon(Icons.Rounded.Cancel, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(6.dp))
      Text("Cancel Export", color = StudioDanger)
    }
  } else {
    Button(
      onClick = onStartExport,
      enabled = capabilities.isResolutionSupported(config.resolution, forVideo = config.format == ExportFormat.MP4_H264),
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("start_export_button"),
      shape = RoundedCornerShape(10.dp),
      colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
    ) {
      Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
      Spacer(Modifier.width(6.dp))
      Text("Export ${config.format.label} • ${config.frameCount}f (${String.format("%.1f", config.durationSec)}s)")
    }
  }

  SectionCard("Export Format & Resolution") {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      ExportFormat.entries.forEach { f ->
        SelectPill(f.label, config.format == f, { onUpdateConfig(config.copy(format = f)) }, Modifier.weight(1f))
      }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      RenderResolution.entries.forEach { res ->
        SelectPill(res.shortLabel, config.resolution == res, { onUpdateConfig(config.copy(resolution = res)) }, Modifier.weight(1f))
      }
    }
    capabilities.supportMessage(config.resolution, forVideo = config.format == ExportFormat.MP4_H264)?.let {
      WarningBanner(it)
    }
  }

  SectionCard("Timing & Encoding") {
    Text("Frame Rate", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf(24, 30, 60).forEach { fps ->
        SelectPill("$fps FPS", config.fps == fps, { onUpdateConfig(config.copy(fps = fps)) }, Modifier.weight(1f))
      }
    }

    if (config.format == ExportFormat.MP4_H264) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("H.264 Bitrate", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
        Text("${config.bitrateMbps} Mbps", style = StudioMonoStyle, color = StudioTextPrimary)
      }
      Slider(
        value = config.bitrateMbps.toFloat(),
        onValueChange = { onUpdateConfig(config.copy(bitrateMbps = it.toInt())) },
        valueRange = 2f..24f,
        steps = 10,
        modifier = Modifier.height(28.dp),
        colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange, inactiveTrackColor = StudioSurfaceElevated),
      )
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FrameStepper("Start", config.startFrame, Modifier.weight(1f)) { next ->
        onUpdateConfig(config.copy(startFrame = next.coerceAtLeast(0), endFrame = maxOf(config.endFrame, next)))
      }
      FrameStepper("End", config.endFrame, Modifier.weight(1f)) { next ->
        onUpdateConfig(config.copy(endFrame = next.coerceAtLeast(config.startFrame)))
      }
    }

    ToggleOpt("Use Active Scene Camera", config.useSceneCamera) { onUpdateConfig(config.copy(useSceneCamera = it)) }
    ToggleOpt("Render Shadows", config.enableShadows) { onUpdateConfig(config.copy(enableShadows = it)) }
  }

  if (config.format == ExportFormat.MP4_H264) {
    SectionCard("Optional Audio Track (AAC)") {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = if (audioFileName != null) StudioOrange else StudioTextMuted, modifier = Modifier.size(18.dp))
        Text(
          audioFileName ?: "No audio selected (silent MP4)",
          style = MaterialTheme.typography.bodySmall,
          color = if (audioFileName != null) StudioTextPrimary else StudioTextMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (audioFileName != null) {
          OutlinedButton(onClick = onClearAudioTrack, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.height(34.dp)) {
            Text("Clear", style = MaterialTheme.typography.labelSmall, color = StudioDanger)
          }
        } else {
          OutlinedButton(onClick = onPickAudioTrack, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp), modifier = Modifier.height(34.dp)) {
            Text("Pick", style = MaterialTheme.typography.labelSmall, color = StudioOrange)
          }
        }
      }
    }
  }
}

@Composable
private fun SheetTabBtn(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .height(42.dp)
      .clip(RoundedCornerShape(10.dp))
      .background(if (selected) StudioOrangeDim else StudioSurface)
      .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(10.dp))
      .clickable(onClick = onClick)
      .testTag(testTag),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = if (selected) StudioOrange else StudioTextSecondary, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(6.dp))
    Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) StudioOrange else StudioTextPrimary)
  }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = StudioSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
      content()
    }
  }
}

@Composable
private fun SelectPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) StudioOrangeDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 6.dp, vertical = 7.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioOrange else StudioTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun ToggleOpt(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF14161A), checkedTrackColor = StudioOrange, uncheckedThumbColor = StudioTextSecondary, uncheckedTrackColor = StudioSurfaceElevated),
    )
  }
}

@Composable
private fun FrameStepper(label: String, value: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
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
      modifier = Modifier.minimumInteractiveComponentSize().size(32.dp).clickable { onChange(value - 10) },
      contentAlignment = Alignment.Center,
    ) { Text("−", style = StudioMonoStyle, color = StudioTextPrimary) }
    Text("$label: $value", style = StudioMonoStyle, color = StudioOrange)
    Box(
      modifier = Modifier.minimumInteractiveComponentSize().size(32.dp).clickable { onChange(value + 10) },
      contentAlignment = Alignment.Center,
    ) { Text("+", style = StudioMonoStyle, color = StudioTextPrimary) }
  }
}

@Composable
private fun WarningBanner(message: String) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(8.dp))
      .background(StudioGold.copy(alpha = 0.14f))
      .border(1.dp, StudioGold.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
      .padding(horizontal = 10.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioGold, modifier = Modifier.size(16.dp))
    Text(message, style = MaterialTheme.typography.bodySmall, color = StudioGold)
  }
}

@Composable
private fun RenderQueueTabContent(
  queue: List<RenderQueueJob>,
  onAddStillJob: () -> Unit,
  onAddVideoJob: () -> Unit,
  onCancelJob: (String) -> Unit,
  onRetryJob: (String) -> Unit,
  onClearCompleted: () -> Unit,
) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Button(
      onClick = onAddStillJob,
      modifier = Modifier.weight(1f).height(48.dp).testTag("queue_add_still_button"),
      colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
    ) { Text("+ Still Job") }
    OutlinedButton(
      onClick = onAddVideoJob,
      modifier = Modifier.weight(1f).height(48.dp).testTag("queue_add_video_button"),
    ) { Text("+ Video Job", color = StudioOrange) }
  }

  if (queue.isEmpty()) {
    SectionCard("Persisted Render Queue") {
      Text(
        "No render jobs queued yet. Jobs persist across app restarts so interrupted renders can be recovered safely.",
        style = MaterialTheme.typography.bodySmall,
        color = StudioTextMuted,
      )
    }
  } else {
    queue.forEach { job ->
      SectionCard("${job.name} • ${job.status.label}") {
        Text(
          "${if (job.isVideo) "Video" else "Still"} • ${job.profile.label} • ${job.resolution.shortLabel} • ${job.samples}× AA",
          style = StudioMonoStyle,
          color = StudioTextSecondary,
        )
        if (job.status == RenderJobStatus.RENDERING || job.progress > 0f) {
          LinearProgressIndicator(
            progress = { job.progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = StudioOrange,
            trackColor = StudioSurfaceElevated,
          )
        }
        job.errorMessage?.let { WarningBanner(it) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (job.status == RenderJobStatus.QUEUED || job.status == RenderJobStatus.RENDERING) {
            OutlinedButton(onClick = { onCancelJob(job.id) }, modifier = Modifier.weight(1f).height(48.dp)) {
              Text("Cancel", color = StudioDanger)
            }
          }
          if (job.status == RenderJobStatus.INTERRUPTED || job.status == RenderJobStatus.FAILED || job.status == RenderJobStatus.CANCELLED) {
            Button(
              onClick = { onRetryJob(job.id) },
              modifier = Modifier.weight(1f).height(48.dp),
              colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
            ) { Text("Retry / Recover") }
          }
        }
      }
    }
    OutlinedButton(
      onClick = onClearCompleted,
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("queue_clear_completed_button"),
    ) { Text("Clear Completed Jobs", color = StudioTextSecondary) }
  }
}

package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Grid4x4
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.engine.gltf.GltfImportProgress
import com.example.engine.gltf.GltfLoader
import com.example.engine.scene.CameraPreset
import com.example.engine.scene.InterfaceMode
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.ViewportSettings
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMeshSheet(
  onDismiss: () -> Unit,
  onAddPrimitive: (PrimitiveKind) -> Unit,
  onImportModel: () -> Unit,
  importEnabled: Boolean = true,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = StudioPanelSolid,
    contentColor = StudioTextPrimary,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 18.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.action_add_mesh),
          style = MaterialTheme.typography.titleLarge,
          color = StudioTextPrimary,
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = StudioTextSecondary)
        }
      }

      val items = listOf(
        Triple(PrimitiveKind.CUBE, R.string.mesh_cube, Icons.Rounded.ViewInAr),
        Triple(PrimitiveKind.SPHERE, R.string.mesh_sphere, Icons.Rounded.Circle),
        Triple(PrimitiveKind.CYLINDER, R.string.mesh_cylinder, Icons.Rounded.Layers),
        Triple(PrimitiveKind.CONE, R.string.mesh_cone, Icons.Rounded.Category),
        Triple(PrimitiveKind.TORUS, R.string.mesh_torus, Icons.Rounded.DonutLarge),
        Triple(PrimitiveKind.PLANE, R.string.mesh_plane, Icons.Rounded.Grid4x4),
      )

      items.chunked(3).forEach { row ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          row.forEach { (kind, labelRes, icon) ->
            Surface(
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, StudioBorder, RoundedCornerShape(12.dp))
                .clickable { onAddPrimitive(kind) }
                .testTag("add_mesh_${kind.name.lowercase()}"),
              color = StudioSurface,
            ) {
              Column(
                modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(icon, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(26.dp))
                Text(
                  text = stringResource(labelRes),
                  style = MaterialTheme.typography.labelLarge,
                  color = StudioTextPrimary,
                )
              }
            }
          }
        }
      }

      Button(
        onClick = {
          onDismiss()
          onImportModel()
        },
        enabled = importEnabled,
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("sheet_import_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
      ) {
        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.action_import_model), style = MaterialTheme.typography.labelLarge)
      }
      Spacer(Modifier.height(14.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioSettingsSheet(
  settings: ViewportSettings,
  onDismiss: () -> Unit,
  onUpdateSettings: ((ViewportSettings) -> ViewportSettings) -> Unit,
  onSelectCameraPreset: (CameraPreset) -> Unit,
  onResetScene: () -> Unit,
  deviceHardwareProfile: com.example.engine.device.DeviceHardwareProfile? = null,
  adaptiveProfile: com.example.engine.device.AdaptivePerformanceProfile? = null,
  onSelectQualityPreset: (com.example.engine.device.QualityPreset) -> Unit = {},
  onToggleAdaptiveScaling: (Boolean) -> Unit = {},
  onRefreshDeviceInfo: () -> Unit = {},
  powerEngineSnapshot: com.example.engine.power.PowerEngineSnapshot = com.example.engine.power.PowerEngineSnapshot(),
  onConnectPowerEngine: () -> Unit = {},
  onDisconnectPowerEngine: () -> Unit = {},
  onRefreshPowerEngineTelemetry: () -> Unit = {},
  onRequestPowerEngineProfile: (String) -> Unit = {},
  onOpenNexoraConnect: () -> Unit = {},
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = StudioPanelSolid,
    contentColor = StudioTextPrimary,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 18.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.action_settings),
          style = MaterialTheme.typography.titleLarge,
          color = StudioTextPrimary,
        )
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = StudioTextSecondary)
        }
      }

      Text(
        text = stringResource(R.string.section_viewport_settings),
        style = MaterialTheme.typography.titleSmall,
        color = StudioTextSecondary,
      )
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
          SettingSwitchRow(stringResource(R.string.setting_show_grid), settings.showGrid) { v ->
            onUpdateSettings { it.copy(showGrid = v) }
          }
          SettingSwitchRow(stringResource(R.string.setting_show_axes), settings.showAxes) { v ->
            onUpdateSettings { it.copy(showAxes = v) }
          }
          SettingSwitchRow("Floor Frame", settings.showFloor) { v ->
            onUpdateSettings { it.copy(showFloor = v) }
          }
          SettingSwitchRow("3D Cursor", settings.showCursor3D) { v ->
            onUpdateSettings { it.copy(showCursor3D = v) }
          }
          SettingSwitchRow("Object Origin", settings.showObjectOrigin) { v ->
            onUpdateSettings { it.copy(showObjectOrigin = v) }
          }
          SettingSwitchRow("Selection Outline", settings.showSelectionOutline) { v ->
            onUpdateSettings { it.copy(showSelectionOutline = v) }
          }
          SettingSwitchRow("Camera Guides", settings.showCameraGuides) { v ->
            onUpdateSettings { it.copy(showCameraGuides = v) }
          }
          SettingSwitchRow("Light Guides", settings.showLightGuides) { v ->
            onUpdateSettings { it.copy(showLightGuides = v) }
          }
          SettingSwitchRow("Measurements (Bounds)", settings.showMeasurements) { v ->
            onUpdateSettings { it.copy(showMeasurements = v) }
          }
          SettingSwitchRow(stringResource(R.string.setting_show_helpers), settings.showHelpers) { v ->
            onUpdateSettings { it.copy(showHelpers = v) }
          }
          SettingSwitchRow(stringResource(R.string.setting_show_bones), settings.showBones) { v ->
            onUpdateSettings { it.copy(showBones = v) }
          }
          SettingSwitchRow(stringResource(R.string.setting_wireframe), settings.showWireframeOverlay) { v ->
            onUpdateSettings { it.copy(showWireframeOverlay = v) }
          }
          SettingSwitchRow(stringResource(R.string.setting_show_stats), settings.showStats) { v ->
            onUpdateSettings { it.copy(showStats = v) }
          }
          SettingSwitchRow(stringResource(R.string.setting_grid_snap), settings.snapToGrid) { v ->
            onUpdateSettings { it.copy(snapToGrid = v) }
          }
          SettingSwitchRow(stringResource(R.string.setting_auto_frame), settings.autoFrameImports) { v ->
            onUpdateSettings { it.copy(autoFrameImports = v) }
          }
        }
      }

      Text(
        text = "Interface & Desktop Mode",
        style = MaterialTheme.typography.titleSmall,
        color = StudioTextSecondary,
      )
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            InterfaceMode.entries.forEach { mode ->
              val selected = settings.interfaceMode == mode
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (selected) StudioOrange else StudioSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(
                  1.dp,
                  if (selected) StudioOrange else StudioBorderBright,
                ),
                modifier = Modifier
                  .weight(1f)
                  .clip(RoundedCornerShape(8.dp))
                  .clickable { onUpdateSettings { it.copy(interfaceMode = mode) } }
                  .testTag("settings_interface_mode_${mode.name.lowercase()}"),
              ) {
                Box(
                  modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) Color(0xFF14161A) else StudioTextPrimary,
                    maxLines = 1,
                  )
                }
              }
            }
          }
          SettingSwitchRow(
            label = "Auto-rotate landscape in Desktop Mode",
            checked = settings.autoRotateLandscapeInDesktop,
          ) { v ->
            onUpdateSettings { it.copy(autoRotateLandscapeInDesktop = v) }
          }
          Text(
            text = "Automatic uses Mobile layout in portrait and PC-Style Desktop layout in landscape or wide screens. Orientation switches preserve the live scene without reloading.",
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextSecondary,
          )
        }
      }

      Text(
        text = "Device & Adaptive Performance",
        style = MaterialTheme.typography.titleSmall,
        color = StudioTextSecondary,
      )
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            com.example.engine.device.QualityPreset.entries.forEach { preset ->
              val selected = settings.qualityPreset == preset
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (selected) StudioOrange else StudioSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(
                  1.dp,
                  if (selected) StudioOrange else StudioBorderBright,
                ),
                modifier = Modifier
                  .weight(1f)
                  .clip(RoundedCornerShape(8.dp))
                  .clickable { onSelectQualityPreset(preset) }
                  .testTag("settings_quality_preset_${preset.name.lowercase()}"),
              ) {
                Box(
                  modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = preset.shortLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) Color(0xFF14161A) else StudioTextPrimary,
                    maxLines = 1,
                  )
                }
              }
            }
          }
          SettingSwitchRow(
            label = "Adaptive thermal & memory scaling",
            checked = settings.adaptivePerformanceEnabled,
          ) { enabled ->
            onToggleAdaptiveScaling(enabled)
          }
          adaptiveProfile?.let { ap ->
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = StudioPanelSolid,
              border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                  text = "Active: ${ap.effectiveTier.label} • ${(ap.viewportRenderScale * 100).toInt()}% scale • ${ap.targetFps} FPS • ${ap.maxTextureResolution}px tex",
                  style = StudioMonoStyle,
                  color = StudioOrange,
                )
                Text(
                  text = "${ap.reasonSummary}${if (!ap.shadowsAllowed) " • Shadows paused" else " • Shadow cap ${ap.shadowCap.label}"}",
                  style = MaterialTheme.typography.bodySmall,
                  color = StudioTextSecondary,
                )
              }
            }
          }
          deviceHardwareProfile?.let { hw ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text("Android ${hw.androidRelease} (API ${hw.androidApi}) • ${hw.cpuCores} CPU cores • ${hw.availableRamMb}/${hw.totalRamMb} MB RAM", style = StudioMonoStyle, color = StudioTextSecondary)
              Text("GPU: ${hw.gpuVendorFamily} • ${hw.gpuInfo.renderer}", style = StudioMonoStyle, color = StudioTextSecondary, maxLines = 2)
              Text("Max Tex: ${hw.gpuInfo.maxTextureSize}px • GLES: ${hw.reqGlEsVersionHex} • Vulkan HW: ${if (hw.supportsVulkan) "Level ${hw.vulkanHardwareLevel}" else "No"}", style = StudioMonoStyle, color = StudioTextSecondary)
              Text("Display: ${hw.displayWidthPx}×${hw.displayHeightPx} @ ${hw.refreshRateHz.toInt()} Hz • Thermal: ${hw.thermalLevel.label} • Storage: ${hw.availableStorageMb} MB", style = StudioMonoStyle, color = StudioTextSecondary)
              Text("Rendering path: OpenGL ES 2.0 universal baseline (Vulkan is probed for capability reporting only).", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
            }
          }
          OutlinedButton(
            onClick = onRefreshDeviceInfo,
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_refresh_device_info"),
            shape = RoundedCornerShape(9.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorderBright),
          ) {
            Text("Refresh Device Diagnostics", style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
          }
        }
      }

      NexoraConnectSettingsSection(
        onOpen = onOpenNexoraConnect,
      )

      PowerEngineSettingsSection(
        snapshot = powerEngineSnapshot,
        onConnect = onConnectPowerEngine,
        onDisconnect = onDisconnectPowerEngine,
        onRefreshTelemetry = onRefreshPowerEngineTelemetry,
        onRequestProfile = onRequestPowerEngineProfile,
      )

      Text(
        text = stringResource(R.string.section_lighting),
        style = MaterialTheme.typography.titleSmall,
        color = StudioTextSecondary,
      )
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          LightingSlider(
            label = stringResource(R.string.setting_ambient_strength),
            value = settings.ambientStrength,
            range = 0.08f..1.2f,
            onValueChange = { v -> onUpdateSettings { it.copy(ambientStrength = v) } },
          )
          LightingSlider(
            label = stringResource(R.string.setting_key_light),
            value = settings.keyLightIntensity,
            range = 0.2f..2.4f,
            onValueChange = { v -> onUpdateSettings { it.copy(keyLightIntensity = v) } },
          )
        }
      }

      Text(
        text = stringResource(R.string.section_camera_views),
        style = MaterialTheme.typography.titleSmall,
        color = StudioTextSecondary,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        listOf(
          CameraPreset.FRONT to "Front",
          CameraPreset.RIGHT to "Right",
          CameraPreset.TOP to "Top",
          CameraPreset.PERSPECTIVE to "Persp",
        ).forEach { (preset, label) ->
          OutlinedButton(
            onClick = {
              onSelectCameraPreset(preset)
              onDismiss()
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(9.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorderBright),
          ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary, maxLines = 1)
          }
        }
      }

      OutlinedButton(
        onClick = onResetScene,
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("reset_scene_button"),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioDanger.copy(alpha = 0.55f)),
      ) {
        Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.label_scene_reset), color = StudioDanger)
      }

      // About POLYFORGE branding card
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Black,
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorderBright),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Image(
            painter = painterResource(id = R.drawable.ic_polyforge_logo),
            contentDescription = "POLYFORGE official logo",
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
          )
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("POLYFORGE", style = MaterialTheme.typography.titleMedium, color = Color(0xFF00FFFF))
            Text("CREATE. ANIMATE. RENDER.", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
            Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = StudioMonoStyle, color = StudioTextSecondary)
          }
        }
      }

      Spacer(Modifier.height(16.dp))
    }
  }
}

@Composable
private fun SettingSwitchRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(46.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = StudioTextPrimary)
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors = SwitchDefaults.colors(
        checkedThumbColor = Color(0xFF14161A),
        checkedTrackColor = StudioOrange,
        uncheckedThumbColor = StudioTextSecondary,
        uncheckedTrackColor = StudioSurfaceElevated,
      ),
    )
  }
}

@Composable
private fun LightingSlider(
  label: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.bodyMedium, color = StudioTextPrimary)
      Text(String.format("%.2f", value), style = StudioMonoStyle, color = StudioTextSecondary)
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = range,
      colors = SliderDefaults.colors(
        thumbColor = StudioOrange,
        activeTrackColor = StudioOrange,
        inactiveTrackColor = StudioSurfaceElevated,
      ),
    )
  }
}

@Composable
fun RenameTextDialog(
  title: String,
  initialValue: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var value by remember(initialValue) { mutableStateOf(initialValue) }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = StudioPanelSolid,
    title = { Text(title, style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary) },
    text = {
      OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("rename_text_field"),
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(value) },
        colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
        modifier = Modifier.testTag("rename_confirm_button"),
      ) {
        Text(stringResource(R.string.action_save))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.action_cancel), color = StudioTextSecondary)
      }
    },
  )
}

@Composable
fun ImportErrorDialog(
  message: String,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = StudioPanelSolid,
    icon = {
      Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(28.dp))
    },
    title = { Text(stringResource(R.string.error_import_failed), color = StudioTextPrimary) },
    text = { Text(message, style = MaterialTheme.typography.bodyMedium, color = StudioTextSecondary) },
    confirmButton = {
      Button(
        onClick = onDismiss,
        colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
      ) {
        Text(stringResource(R.string.action_done))
      }
    },
  )
}

@Composable
fun ImportingOverlay(
  fileName: String? = null,
  progress: GltfImportProgress? = null,
  onCancel: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val stageText = progress?.stage?.label ?: stringResource(R.string.label_loading_model)
  val detailText = buildString {
    if (!progress?.detail.isNullOrBlank()) append(progress?.detail)
    if (progress != null && progress.totalBytes > 0L) {
      if (isNotEmpty()) append(" • ")
      append("${GltfLoader.formatMb(progress.bytesRead)} / ${GltfLoader.formatMb(progress.totalBytes)}")
    } else if (progress != null && progress.bytesRead > 0L) {
      if (isNotEmpty()) append(" • ")
      append(GltfLoader.formatMb(progress.bytesRead))
    }
  }
  val fraction = progress?.fraction

  Box(
    modifier = modifier
      .background(Color(0xA60D0F13))
      .clickable(enabled = true, onClick = {}),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = StudioPanelSolid,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorderBright),
      shadowElevation = 12.dp,
      modifier = Modifier
        .fillMaxWidth(0.84f)
        .padding(horizontal = 16.dp),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Image(
          painter = painterResource(id = R.drawable.ic_polyforge_logo),
          contentDescription = "POLYFORGE logo",
          contentScale = ContentScale.Fit,
          modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)),
        )
        Text(
          text = stageText,
          style = MaterialTheme.typography.titleMedium,
          color = StudioTextPrimary,
        )
        if (!fileName.isNullOrBlank()) {
          Text(
            text = fileName,
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextSecondary,
            maxLines = 1,
          )
        }
        if (fraction != null) {
          LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp))
              .testTag("import_progress_bar"),
            color = StudioOrange,
            trackColor = StudioSurfaceElevated,
          )
          Text(
            text = "${(fraction * 100f).toInt()}%",
            style = StudioMonoStyle,
            color = StudioOrange,
          )
        } else {
          LinearProgressIndicator(
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(3.dp))
              .testTag("import_progress_bar"),
            color = StudioOrange,
            trackColor = StudioSurfaceElevated,
          )
        }
        if (detailText.isNotBlank() && detailText != fileName) {
          Text(
            text = detailText,
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextSecondary,
            maxLines = 2,
          )
        }
        if (onCancel != null) {
          OutlinedButton(
            onClick = onCancel,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("cancel_import_button"),
            shape = RoundedCornerShape(10.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorderBright),
          ) {
            Text("Cancel", color = StudioTextPrimary)
          }
        }
      }
    }
  }
}

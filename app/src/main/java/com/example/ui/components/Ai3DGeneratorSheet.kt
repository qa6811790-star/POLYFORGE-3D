package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.engine.ai3d.Ai3DConfigState
import com.example.engine.ai3d.Ai3DFormat
import com.example.engine.ai3d.Ai3DGeneratedAsset
import com.example.engine.ai3d.Ai3DGenerationRequest
import com.example.engine.ai3d.Ai3DJobState
import com.example.engine.ai3d.Ai3DJobStatus
import com.example.engine.ai3d.Ai3DMode
import com.example.engine.ai3d.Ai3DProvider
import com.example.engine.ai3d.Ai3DServiceConfig
import com.example.engine.ai3d.Ai3DStyle
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDangerDim
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.theme.StudioTurquoise
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Ai3DGeneratorSheet(
  request: Ai3DGenerationRequest,
  serviceConfig: Ai3DServiceConfig,
  isTestingConnection: Boolean,
  status: Ai3DJobStatus,
  generatedAsset: Ai3DGeneratedAsset?,
  onDismiss: () -> Unit,
  onUpdateRequest: ((Ai3DGenerationRequest) -> Ai3DGenerationRequest) -> Unit,
  onSaveConfig: (provider: Ai3DProvider, proxyUrl: String, proxyToken: String?, meshyKey: String?) -> Unit,
  onTestConnection: () -> Unit,
  onClearConfig: () -> Unit,
  onPickReferenceImage: () -> Unit,
  onGenerate: () -> Unit,
  onCancel: () -> Unit,
  onImportToScene: (Ai3DGeneratedAsset) -> Unit,
  onSaveToAssetLibrary: (Ai3DGeneratedAsset) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showSettings by remember { mutableStateOf(!serviceConfig.hasAnyProviderConfigured) }
  var draftProvider by remember(serviceConfig.preferredProvider) { mutableStateOf(serviceConfig.preferredProvider) }
  var draftProxyUrl by remember(serviceConfig.backendProxyUrl) { mutableStateOf(serviceConfig.backendProxyUrl) }
  var draftProxyToken by remember { mutableStateOf("") }
  var draftMeshyKey by remember { mutableStateOf("") }
  var showSecret by remember { mutableStateOf(false) }

  val isConfigured = serviceConfig.hasAnyProviderConfigured
  val isBusy = status.state in setOf(
    Ai3DJobState.SUBMITTING, Ai3DJobState.QUEUED, Ai3DJobState.IN_PROGRESS, Ai3DJobState.DOWNLOADING,
  )

  val (statusBg, statusBorder, statusIconTint, statusIcon) = when (serviceConfig.configState) {
    Ai3DConfigState.CONNECTED -> Quad(StudioCyanDim.copy(alpha = 0.45f), StudioSuccess, StudioSuccess, Icons.Rounded.CloudDone)
    Ai3DConfigState.CONFIGURED_UNTESTED -> Quad(StudioCyanDim.copy(alpha = 0.35f), StudioCyan, StudioCyan, Icons.Rounded.CheckCircle)
    Ai3DConfigState.NOT_CONFIGURED -> Quad(StudioSurfaceElevated, StudioBorder, StudioTextMuted, Icons.Rounded.CloudOff)
    Ai3DConfigState.INVALID_URL,
    Ai3DConfigState.AUTH_FAILED,
    Ai3DConfigState.OFFLINE,
    Ai3DConfigState.CONNECTION_FAILED,
    -> Quad(StudioDangerDim.copy(alpha = 0.55f), StudioDanger.copy(alpha = 0.8f), StudioDanger, Icons.Rounded.WarningAmber)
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
        .fillMaxHeight(0.92f)
        .background(StudioBgDeep),
    ) {
      // Header
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanelSolid)
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("AI 3D Generator", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          Text("Real Cloud 3D API • Encrypted Keystore Vault", style = StudioMonoStyle, color = StudioTextMuted)
        }
        IconButton(onClick = { showSettings = !showSettings }, modifier = Modifier.testTag("ai3d_toggle_settings_button")) {
          Icon(Icons.Rounded.Settings, contentDescription = "Service Settings", tint = if (showSettings) StudioCyan else StudioTextSecondary)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_ai3d_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = StudioTextSecondary)
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

      Column(
        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Cloud Backend Configuration Status
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = statusBg,
          border = BorderStroke(1.dp, statusBorder),
          modifier = Modifier.fillMaxWidth().testTag("ai3d_status_banner"),
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(statusIcon, contentDescription = null, tint = statusIconTint, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(serviceConfig.configState.label, style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
              Text(serviceConfig.statusMessage, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
            }
          }
        }

        // Expandable Service Configuration Panel
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = StudioSurface,
          border = BorderStroke(1.dp, if (showSettings) StudioCyan.copy(alpha = 0.65f) else StudioBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable { showSettings = !showSettings },
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
                Text("Service Settings (HTTPS Proxy / API Key)", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
              }
              Icon(
                if (showSettings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (showSettings) "Collapse settings" else "Expand settings",
                tint = StudioTextSecondary,
              )
            }

            if (showSettings) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ai3DProvider.entries.forEach { p ->
                  val sel = draftProvider == p
                  Box(
                    modifier = Modifier
                      .weight(1f)
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(8.dp))
                      .background(if (sel) StudioCyanDim else StudioSurfaceElevated)
                      .border(1.dp, if (sel) StudioCyan else StudioBorder, RoundedCornerShape(8.dp))
                      .clickable { draftProvider = p }
                      .padding(horizontal = 8.dp, vertical = 8.dp)
                      .testTag("ai3d_provider_${p.name.lowercase()}"),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      if (p == Ai3DProvider.CUSTOM_PROXY) "HTTPS Proxy" else "Meshy API",
                      style = MaterialTheme.typography.labelSmall,
                      color = if (sel) StudioCyan else StudioTextSecondary,
                    )
                  }
                }
              }

              if (draftProvider == Ai3DProvider.CUSTOM_PROXY) {
                OutlinedTextField(
                  value = draftProxyUrl,
                  onValueChange = { url ->
                    draftProxyUrl = url
                    onUpdateRequest { it.copy(backendProxyUrl = url) }
                  },
                  label = { Text("HTTPS Backend Proxy URL") },
                  placeholder = { Text("https://your-3d-proxy.example.com", color = StudioTextMuted) },
                  singleLine = true,
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.fillMaxWidth().testTag("ai3d_proxy_input"),
                )
                OutlinedTextField(
                  value = draftProxyToken,
                  onValueChange = { draftProxyToken = it },
                  label = {
                    Text(
                      if (serviceConfig.hasStoredProxyToken) "Proxy Auth Token (Saved: ${serviceConfig.maskedProxyToken})"
                      else "Proxy Auth Bearer Token (Optional)"
                    )
                  },
                  placeholder = { Text("Stored in Android Keystore", color = StudioTextMuted) },
                  singleLine = true,
                  visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                  trailingIcon = {
                    IconButton(onClick = { showSecret = !showSecret }) {
                      Icon(
                        if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showSecret) "Hide secret" else "Show secret",
                      )
                    }
                  },
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.fillMaxWidth().testTag("ai3d_proxy_token_input"),
                )
              } else {
                OutlinedTextField(
                  value = draftMeshyKey,
                  onValueChange = { draftMeshyKey = it },
                  label = {
                    Text(
                      when {
                        serviceConfig.hasStoredMeshyKey -> "Meshy API Key (Saved: ${serviceConfig.maskedMeshyKey})"
                        serviceConfig.hasBuildConfigMeshyKey -> "Meshy API Key (Provided via Build Secrets)"
                        else -> "Meshy API Key"
                      }
                    )
                  },
                  placeholder = { Text("Encrypted in Android Keystore", color = StudioTextMuted) },
                  singleLine = true,
                  visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                  trailingIcon = {
                    IconButton(onClick = { showSecret = !showSecret }) {
                      Icon(
                        if (showSecret) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showSecret) "Hide API key" else "Show API key",
                      )
                    }
                  },
                  shape = RoundedCornerShape(10.dp),
                  modifier = Modifier.fillMaxWidth().testTag("ai3d_meshy_key_input"),
                )
              }

              Text(
                "Recommended: use an HTTPS backend proxy so provider keys stay off the device. Credentials entered here are encrypted with Android Keystore AES-256-GCM and never written in plaintext or hardcoded in the APK.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextMuted,
              )

              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = {
                    onSaveConfig(
                      draftProvider,
                      draftProxyUrl,
                      draftProxyToken.takeIf { it.isNotBlank() },
                      draftMeshyKey.takeIf { it.isNotBlank() },
                    )
                    draftProxyToken = ""
                    draftMeshyKey = ""
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgDeep),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.weight(1f).testTag("ai3d_save_config_button"),
                ) {
                  Text("Save")
                }
                OutlinedButton(
                  onClick = {
                    onSaveConfig(
                      draftProvider,
                      draftProxyUrl,
                      draftProxyToken.takeIf { it.isNotBlank() },
                      draftMeshyKey.takeIf { it.isNotBlank() },
                    )
                    draftProxyToken = ""
                    draftMeshyKey = ""
                    onTestConnection()
                  },
                  enabled = !isTestingConnection,
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.weight(1.3f).testTag("ai3d_test_connection_button"),
                ) {
                  if (isTestingConnection) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = StudioCyan)
                    Spacer(Modifier.width(6.dp))
                    Text("Testing…")
                  } else {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Test")
                  }
                }
                IconButton(
                  onClick = {
                    draftProxyUrl = ""
                    draftProxyToken = ""
                    draftMeshyKey = ""
                    onClearConfig()
                  },
                  modifier = Modifier.testTag("ai3d_clear_config_button"),
                ) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear saved credentials", tint = StudioDanger)
                }
              }
            }
          }
        }

        // Mode Switcher
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Ai3DMode.entries.forEach { mode ->
            val sel = request.mode == mode
            Box(
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(9.dp))
                .background(if (sel) StudioCyanDim else StudioSurface)
                .border(1.dp, if (sel) StudioCyan else StudioBorder, RoundedCornerShape(9.dp))
                .clickable { onUpdateRequest { it.copy(mode = mode) } }
                .padding(vertical = 10.dp)
                .testTag("ai3d_mode_${mode.name.lowercase()}"),
              contentAlignment = Alignment.Center,
            ) {
              Text(mode.label, style = MaterialTheme.typography.labelLarge, color = if (sel) StudioCyan else StudioTextSecondary)
            }
          }
        }

        // Prompt / Image input
        if (request.mode == Ai3DMode.TEXT_TO_3D) {
          OutlinedTextField(
            value = request.prompt,
            onValueChange = { p -> onUpdateRequest { it.copy(prompt = p) } },
            label = { Text("3D Model Prompt") },
            placeholder = { Text("Stylized sci-fi drone with brushed cyan armor plating…", color = StudioTextMuted) },
            minLines = 3,
            maxLines = 5,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().testTag("ai3d_prompt_input"),
          )
        } else {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier.fillMaxWidth().clickable(onClick = onPickReferenceImage),
          ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Icon(Icons.Rounded.Image, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(28.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  if (request.imageUri != null) "Reference image selected" else "Pick Reference Image",
                  style = MaterialTheme.typography.labelLarge,
                  color = StudioTextPrimary,
                )
                Text(
                  request.imageUri?.lastPathSegment ?: "Uses zero-permission Android Photo Picker",
                  style = StudioMonoStyle,
                  color = StudioTextMuted,
                )
              }
            }
          }
        }

        // Generation Settings
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = StudioSurface,
          border = BorderStroke(1.dp, StudioBorder),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Generation Settings", style = MaterialTheme.typography.labelLarge, color = StudioTurquoise)
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Ai3DFormat.entries.forEach { fmt ->
                SelectableAiChip(fmt.label, request.format == fmt) { onUpdateRequest { it.copy(format = fmt) } }
              }
              Spacer(Modifier.width(8.dp))
              Ai3DStyle.entries.forEach { st ->
                SelectableAiChip(st.label, request.style == st) { onUpdateRequest { it.copy(style = st) } }
              }
            }
            Text("Target Polycount: ${request.targetPolycount} tris", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
            Slider(
              value = request.targetPolycount.toFloat(),
              onValueChange = { v -> onUpdateRequest { it.copy(targetPolycount = (v / 1000f).roundToInt() * 1000) } },
              valueRange = 2000f..50000f,
              colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text("Quad Remesh Topology", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
              Switch(
                checked = request.topologyQuad,
                onCheckedChange = { q -> onUpdateRequest { it.copy(topologyQuad = q) } },
                colors = SwitchDefaults.colors(checkedThumbColor = StudioBgDeep, checkedTrackColor = StudioCyan),
              )
            }
          }
        }

        // Progress / Cancel / Generate
        if (isBusy) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioSurfaceElevated,
            border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(status.state.name.replace('_', ' '), style = MaterialTheme.typography.labelLarge, color = StudioCyan)
                Text("${status.progressPercent}%", style = StudioMonoStyle, color = StudioTextPrimary)
              }
              LinearProgressIndicator(
                progress = { (status.progressPercent / 100f).coerceIn(0f, 1f) },
                color = StudioCyan,
                trackColor = StudioBgDeep,
                modifier = Modifier.fillMaxWidth(),
              )
              Text(status.message, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
              OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().testTag("ai3d_cancel_button")) {
                Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Cancel Generation")
              }
            }
          }
        } else {
          Button(
            onClick = onGenerate,
            enabled = isConfigured && (if (request.mode == Ai3DMode.TEXT_TO_3D) request.prompt.trim().length >= 3 else request.imageUri != null),
            colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgDeep),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ai3d_generate_button"),
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (isConfigured) "Generate 3D Model" else "Configure Service First")
          }
        }

        // Error display
        status.error?.let { err ->
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioDangerDim,
            border = BorderStroke(1.dp, StudioDanger),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(20.dp))
              Text(err, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
            }
          }
        }

        // Generated 3D Model Real Preview
        if (generatedAsset != null) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioCyan),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Generated Model Ready", style = MaterialTheme.typography.titleSmall, color = StudioCyan)
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .aspectRatio(1.4f)
                  .clip(RoundedCornerShape(8.dp))
                  .background(StudioBgDeep),
                contentAlignment = Alignment.Center,
              ) {
                val bmp = generatedAsset.previewThumbnail
                if (bmp != null && !bmp.isRecycled) {
                  Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Generated 3D model preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                  )
                } else {
                  Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(48.dp))
                }
              }
              Text(
                "${generatedAsset.fileName} • ${generatedAsset.importResult.triangleCount} tris • ${generatedAsset.importResult.materials.size} mat • ${generatedAsset.modelBytes.size / 1024} KB",
                style = StudioMonoStyle,
                color = StudioTextSecondary,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = { onImportToScene(generatedAsset) },
                  colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgDeep),
                  shape = RoundedCornerShape(8.dp),
                  modifier = Modifier.weight(1f).testTag("ai3d_import_scene_button"),
                ) {
                  Icon(Icons.Rounded.ViewInAr, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Add to Scene")
                }
                OutlinedButton(
                  onClick = { onSaveToAssetLibrary(generatedAsset) },
                  modifier = Modifier.weight(1f).testTag("ai3d_save_library_button"),
                ) {
                  Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Save Asset")
                }
              }
            }
          }
        }
      }
    }
  }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun SelectableAiChip(label: String, selected: Boolean, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(7.dp))
      .background(if (selected) StudioCyanDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioCyan else StudioBorder, RoundedCornerShape(7.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 5.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioCyan else StudioTextSecondary)
  }
}

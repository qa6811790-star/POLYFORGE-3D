package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.engine.plugins.InstalledPlugin
import com.example.engine.plugins.PluginEngine
import com.example.engine.plugins.PluginErrorLog
import com.example.engine.plugins.PluginManifest
import com.example.engine.plugins.PluginPermission
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

/**
 * Step 49 – Sandboxed Declarative Plugin / Add-on Manager Sheet.
 * Enforces explicit user permission approval before installing or enabling JSON plugin packages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginManagerSheet(
  installedPlugins: List<InstalledPlugin>,
  errorLogs: List<PluginErrorLog>,
  pendingInstallManifest: PluginManifest?,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onToggleEnabled: (String, Boolean) -> Unit,
  onRunPlugin: (String) -> Unit,
  onUninstallPlugin: (String) -> Unit,
  onRequestInstallFromJson: (String) -> Unit,
  onConfirmInstall: (Set<PluginPermission>) -> Unit,
  onCancelInstall: () -> Unit,
) {
  var activeTab by remember { mutableIntStateOf(0) }
  var jsonDraft by remember { mutableStateOf("") }
  val exampleCatalog = remember {
    PluginEngine.builtInExamplePackages().mapNotNull { raw ->
      PluginEngine.validatePackage(raw).manifest?.let { it to raw }
    }
  }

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
          Icon(Icons.Rounded.Extension, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(20.dp))
          Text("Plugin Manager", style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("plugins_close_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close Plugin Manager", tint = StudioTextSecondary)
        }
      }

      // Security guarantee badge
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(8.dp))
          .background(StudioSuccess.copy(alpha = 0.12f))
          .border(1.dp, StudioSuccess.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
          .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(Icons.Rounded.Security, contentDescription = null, tint = StudioSuccess, modifier = Modifier.size(16.dp))
        Text(
          "Sandboxed JSON manifests (.pfplugin.json) only • Executable code (.dex/.jar/.so) blocked.",
          style = MaterialTheme.typography.labelSmall,
          color = StudioSuccess,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PluginTabChip("Installed (${installedPlugins.size})", activeTab == 0, "plugins_tab_installed", Modifier.weight(1f)) { activeTab = 0 }
        PluginTabChip("Catalog", activeTab == 1, "plugins_tab_catalog", Modifier.weight(1f)) { activeTab = 1 }
        PluginTabChip("Import", activeTab == 2, "plugins_tab_import", Modifier.weight(1f)) { activeTab = 2 }
        PluginTabChip("Logs", activeTab == 3, "plugins_tab_logs", Modifier.weight(1f)) { activeTab = 3 }
      }

      statusMessage?.let {
        Surface(shape = RoundedCornerShape(8.dp), color = StudioCyanDim, border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f))) {
          Text(it, style = StudioMonoStyle, color = StudioCyan, modifier = Modifier.fillMaxWidth().padding(8.dp))
        }
      }

      Column(
        modifier = Modifier.fillMaxWidth().height(400.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        when (activeTab) {
          0 -> {
            if (installedPlugins.isEmpty()) {
              Text("No plugins installed yet. Browse the Catalog tab to install verified example add-ons.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            } else {
              installedPlugins.forEach { plugin ->
                val m = plugin.manifest
                Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
                  Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text("${m.name} v${m.version}", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                        Text("${m.category.label} • ${m.author} • SHA ${m.sha256.take(8)}", style = StudioMonoStyle, color = StudioTextMuted)
                      }
                      Switch(
                        checked = plugin.enabled,
                        onCheckedChange = { onToggleEnabled(m.id, it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF14161A), checkedTrackColor = StudioOrange),
                      )
                    }
                    Text(m.description, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                    plugin.lastError?.let {
                      Text("Last error: $it", style = MaterialTheme.typography.labelSmall, color = StudioDanger)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                      Button(
                        onClick = { onRunPlugin(m.id) },
                        enabled = plugin.enabled,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("plugin_run_${m.id}"),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
                      ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Run Actions")
                      }
                      IconButton(onClick = { onUninstallPlugin(m.id) }, modifier = Modifier.testTag("plugin_uninstall_${m.id}")) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Uninstall ${m.name}", tint = StudioDanger)
                      }
                    }
                  }
                }
              }
            }
          }

          1 -> {
            exampleCatalog.forEach { (manifest, raw) ->
              val existing = installedPlugins.firstOrNull { it.manifest.id == manifest.id }
              val updateAvail = existing != null && PluginEngine.isUpdateAvailable(existing, manifest)
              Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(manifest.name, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                    Text("v${manifest.version}", style = StudioMonoStyle, color = StudioCyan)
                  }
                  Text(manifest.description, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                  Text("Permissions: ${manifest.permissions.joinToString { it.label }}", style = MaterialTheme.typography.labelSmall, color = StudioGold)
                  Button(
                    onClick = { onRequestInstallFromJson(raw) },
                    enabled = existing == null || updateAvail,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("plugin_install_${manifest.id}"),
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF101318)),
                  ) {
                    Text(if (updateAvail) "Update Plugin" else if (existing != null) "Installed" else "Review & Install")
                  }
                }
              }
            }
          }

          2 -> {
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Import Declarative Plugin JSON", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                Text("Paste a .pfplugin.json manifest (API v1, max 512 KB). See docs/PLUGIN_SDK.md.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                OutlinedTextField(
                  value = jsonDraft,
                  onValueChange = { jsonDraft = it },
                  placeholder = { Text("{ \"id\": \"com.example.my_addon\", ... }") },
                  modifier = Modifier.fillMaxWidth().height(180.dp).testTag("plugin_json_input"),
                )
                Button(
                  onClick = { onRequestInstallFromJson(jsonDraft) },
                  enabled = jsonDraft.isNotBlank(),
                  modifier = Modifier.fillMaxWidth().height(48.dp).testTag("plugin_validate_import_button"),
                  colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
                ) { Text("Validate & Review Permissions") }
              }
            }
          }

          3 -> {
            if (errorLogs.isEmpty()) {
              Text("No plugin errors recorded. Faults are isolated and never crash the 3D studio.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            } else {
              errorLogs.forEach { entry ->
                Surface(shape = RoundedCornerShape(8.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioDanger.copy(alpha = 0.4f))) {
                  Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                    Text(entry.pluginId, style = StudioMonoStyle, color = StudioDanger)
                    Text(entry.message, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  pendingInstallManifest?.let { manifest ->
    AlertDialog(
      onDismissRequest = onCancelInstall,
      containerColor = StudioPanelSolid,
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioGold)
          Text("Approve Plugin Permissions", color = StudioTextPrimary)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("${manifest.name} v${manifest.version} by ${manifest.author}", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
          Text("SHA-256: ${manifest.sha256.take(24)}…", style = StudioMonoStyle, color = StudioTextMuted)
          manifest.permissions.forEach { perm ->
            Surface(shape = RoundedCornerShape(6.dp), color = StudioSurfaceElevated, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                Text(perm.label, style = MaterialTheme.typography.labelMedium, color = StudioGold)
                Text(perm.riskNote, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = { onConfirmInstall(manifest.permissions) },
          modifier = Modifier.testTag("plugin_approve_install_button"),
          colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
        ) { Text("Approve & Install") }
      },
      dismissButton = {
        TextButton(onClick = onCancelInstall) { Text("Cancel", color = StudioTextSecondary) }
      },
    )
  }
}

@Composable
private fun PluginTabChip(label: String, selected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .height(42.dp)
      .clip(RoundedCornerShape(9.dp))
      .background(if (selected) StudioOrangeDim else StudioSurface)
      .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(9.dp))
      .clickable(onClick = onClick)
      .testTag(tag),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioOrange else StudioTextSecondary, maxLines = 1)
  }
}

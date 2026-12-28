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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.scene.AutoSaveInterval
import com.example.engine.scene.IntegrityReport
import com.example.engine.scene.ProjectRecoveryManager
import com.example.engine.scene.ProjectVersionMeta
import com.example.engine.scene.RecoverySnapshotInfo
import com.example.engine.scene.StorageUsageSummary
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectRecoverySheet(
  projectName: String,
  hasUnsavedChanges: Boolean,
  lastSavedAt: Long?,
  autoSaveInterval: AutoSaveInterval,
  versions: List<ProjectVersionMeta>,
  storageSummary: StorageUsageSummary,
  lastIntegrityReport: IntegrityReport?,
  onDismiss: () -> Unit,
  onSaveNow: () -> Unit,
  onSaveAs: (String) -> Unit,
  onCreateBackup: () -> Unit,
  onSetAutoSaveInterval: (AutoSaveInterval) -> Unit,
  onExportProjectSaf: () -> Unit,
  onImportProjectSaf: () -> Unit,
  onRestoreVersion: (String) -> Unit,
  onVerifyVersion: (String) -> Unit,
  onDeleteVersion: (String) -> Unit,
  onPruneOldVersions: () -> Unit,
) {
  var saveAsText by remember(projectName) { mutableStateOf(projectName) }
  var showSaveAsInput by remember { mutableStateOf(false) }
  val fmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.US) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp)
        .heightIn(max = 720.dp)
        .testTag("recovery_sheet"),
      shape = RoundedCornerShape(16.dp),
      color = StudioPanelSolid,
      border = BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        // Header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(StudioBg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
          Spacer(Modifier.width(8.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text("Save, Auto-Save & Recovery", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
            val savedText = lastSavedAt?.let { "Last saved ${fmt.format(Date(it))}" } ?: "Not saved yet this session"
            Text(
              if (hasUnsavedChanges) "Unsaved changes • $savedText" else "All changes saved • $savedText",
              style = MaterialTheme.typography.labelSmall,
              color = if (hasUnsavedChanges) StudioGold else StudioSuccess,
            )
          }
          IconButton(onClick = onDismiss, modifier = Modifier.testTag("recovery_close_button")) {
            Icon(Icons.Rounded.Close, contentDescription = "Close Save & Recovery", tint = StudioTextSecondary)
          }
        }

        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Primary Save / Save As / Backup actions
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
              onClick = onSaveNow,
              modifier = Modifier.weight(1f).testTag("recovery_save_now_button"),
              colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0E1216)),
            ) {
              Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(5.dp))
              Text("Save")
            }
            OutlinedButton(
              onClick = { showSaveAsInput = !showSaveAsInput },
              modifier = Modifier.weight(1f).testTag("recovery_save_as_button"),
            ) {
              Icon(Icons.Rounded.SaveAs, contentDescription = null, modifier = Modifier.size(16.dp), tint = StudioCyan)
              Spacer(Modifier.width(5.dp))
              Text("Save As", color = StudioTextPrimary)
            }
            OutlinedButton(
              onClick = onCreateBackup,
              modifier = Modifier.testTag("recovery_backup_button"),
            ) {
              Icon(Icons.Rounded.Backup, contentDescription = "Create Backup", modifier = Modifier.size(16.dp), tint = StudioCyan)
            }
          }

          if (showSaveAsInput) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = saveAsText,
                onValueChange = { saveAsText = it },
                label = { Text("New project name") },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("recovery_save_as_input"),
              )
              Button(
                onClick = {
                  val clean = saveAsText.trim()
                  if (clean.isNotEmpty()) {
                    onSaveAs(clean)
                    showSaveAsInput = false
                  }
                },
                colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0E1216)),
              ) {
                Text("Confirm")
              }
            }
          }

          // Import / Export via zero-permission SAF
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onExportProjectSaf, modifier = Modifier.weight(1f).testTag("recovery_export_saf_button")) {
              Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp), tint = StudioCyan)
              Spacer(Modifier.width(5.dp))
              Text("Export File", style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
            }
            OutlinedButton(onClick = onImportProjectSaf, modifier = Modifier.weight(1f).testTag("recovery_import_saf_button")) {
              Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp), tint = StudioCyan)
              Spacer(Modifier.width(5.dp))
              Text("Import File", style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
            }
          }

          // Auto-save interval selector
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioBorder),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Auto-Save Interval (Atomic + SHA-256 Verified)", style = MaterialTheme.typography.titleSmall, color = StudioCyan)
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AutoSaveInterval.entries.forEach { opt ->
                  val sel = opt == autoSaveInterval
                  Box(
                    modifier = Modifier
                      .weight(1f)
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(7.dp))
                      .background(if (sel) StudioCyanDim else StudioBgDeep)
                      .border(1.dp, if (sel) StudioCyan else StudioBorder, RoundedCornerShape(7.dp))
                      .clickable { onSetAutoSaveInterval(opt) }
                      .padding(vertical = 6.dp)
                      .testTag("autosave_${opt.name.lowercase()}"),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(opt.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioCyan else StudioTextSecondary)
                  }
                }
              }
            }
          }

          // Integrity report banner
          lastIntegrityReport?.let { report ->
            Surface(
              shape = RoundedCornerShape(9.dp),
              color = if (report.valid) StudioSuccess.copy(alpha = 0.14f) else StudioDanger.copy(alpha = 0.14f),
              border = BorderStroke(1.dp, if (report.valid) StudioSuccess.copy(alpha = 0.55f) else StudioDanger.copy(alpha = 0.55f)),
            ) {
              Row(modifier = Modifier.fillMaxWidth().padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  if (report.valid) Icons.Rounded.VerifiedUser else Icons.Rounded.WarningAmber,
                  contentDescription = null,
                  tint = if (report.valid) StudioSuccess else StudioDanger,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("${report.projectName}: ${report.message}", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
              }
            }
          }

          // Storage & Version Management
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioBorder),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.History, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text("Version History (${versions.size})", style = MaterialTheme.typography.titleSmall, color = StudioCyan)
                  Text(
                    "Storage: ${ProjectRecoveryManager.formatBytes(storageSummary.totalBytes)} " +
                      "(Projects ${ProjectRecoveryManager.formatBytes(storageSummary.projectsBytes)} • " +
                      "Backups ${ProjectRecoveryManager.formatBytes(storageSummary.versionsBytes)})",
                    style = StudioMonoStyle,
                    color = StudioTextMuted,
                  )
                }
                if (versions.size > 5) {
                  OutlinedButton(onClick = onPruneOldVersions, modifier = Modifier.testTag("recovery_prune_button")) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Keep 5", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                  }
                }
              }

              if (versions.isEmpty()) {
                Text("No backup snapshots yet. Save or tap Backup to create one.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
              } else {
                versions.forEach { ver ->
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(8.dp))
                      .background(StudioBgDeep)
                      .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
                      .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        "${ver.projectName}${if (ver.isAutoSave) " (Auto)" else ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioTextPrimary,
                      )
                      Text(
                        "${fmt.format(Date(ver.savedAt))} • ${ver.objectCount} obj • ${ProjectRecoveryManager.formatBytes(ver.sizeBytes)} • #${ver.sha256Short}",
                        style = StudioMonoStyle,
                        color = StudioTextMuted,
                      )
                    }
                    IconButton(onClick = { onVerifyVersion(ver.fileName) }) {
                      Icon(Icons.Rounded.VerifiedUser, contentDescription = "Verify integrity", tint = StudioSuccess, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onRestoreVersion(ver.fileName) }) {
                      Icon(Icons.Rounded.Restore, contentDescription = "Restore version", tint = StudioCyan, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onDeleteVersion(ver.fileName) }) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete version", tint = StudioDanger, modifier = Modifier.size(18.dp))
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

@Composable
fun RecoveryPromptDialog(
  snapshot: RecoverySnapshotInfo,
  onRecover: () -> Unit,
  onDiscard: () -> Unit,
) {
  val fmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.US) }
  AlertDialog(
    onDismissRequest = onDiscard,
    containerColor = StudioPanelSolid,
    icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioGold) },
    title = { Text("Recover Unsaved Work?", color = StudioTextPrimary) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          "An intact auto-save snapshot from an earlier session was detected:",
          style = MaterialTheme.typography.bodySmall,
          color = StudioTextSecondary,
        )
        Spacer(Modifier.height(4.dp))
        Text("Project: ${snapshot.projectName}", style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
        Text("Saved: ${fmt.format(Date(snapshot.savedAt))}", style = StudioMonoStyle, color = StudioTextMuted)
        Text("${snapshot.objectCount} objects • ${snapshot.triangleCount} tris", style = StudioMonoStyle, color = StudioCyan)
      }
    },
    confirmButton = {
      Button(
        onClick = onRecover,
        colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0E1216)),
        modifier = Modifier.testTag("recovery_prompt_recover_button"),
      ) {
        Text("Recover")
      }
    },
    dismissButton = {
      TextButton(onClick = onDiscard, modifier = Modifier.testTag("recovery_prompt_discard_button")) {
        Text("Discard", color = StudioDanger)
      }
    },
  )
}

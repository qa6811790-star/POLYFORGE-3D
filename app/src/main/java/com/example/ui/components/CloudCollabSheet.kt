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
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Sync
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.cloud.CloudActivityDoc
import com.example.engine.cloud.CloudConflict
import com.example.engine.cloud.CloudConflictResolver
import com.example.engine.cloud.CloudProjectDoc
import com.example.engine.cloud.CloudSharedAssetDoc
import com.example.engine.cloud.CloudUserSummary
import com.example.engine.cloud.CloudVersionDoc
import com.example.engine.cloud.CollaboratorRole
import com.example.engine.cloud.OfflineQueueEntry
import com.example.engine.cloud.ProjectVisibility
import com.example.engine.cloud.SyncState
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
 * Step 50 – Real Cloud Collaboration & Sync Sheet (Firebase Auth Google Sign-In + Cloud Firestore).
 * Never displays fake online users, simulated collaborators, or fabricated sync indicators.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudCollabSheet(
  user: CloudUserSummary?,
  syncState: SyncState,
  isOnline: Boolean,
  projects: List<CloudProjectDoc>,
  activeProjectId: String?,
  versions: List<CloudVersionDoc>,
  activity: List<CloudActivityDoc>,
  sharedAssets: List<CloudSharedAssetDoc>,
  offlineQueue: List<OfflineQueueEntry>,
  conflict: CloudConflict?,
  autoSync: Boolean,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onSignInGoogle: () -> Unit,
  onSignOut: () -> Unit,
  onToggleAutoSync: (Boolean) -> Unit,
  onUploadNewProject: (String, String, ProjectVisibility) -> Unit,
  onSelectCloudProject: (CloudProjectDoc) -> Unit,
  onPushActiveProject: (String) -> Unit,
  onDownloadProject: (CloudProjectDoc) -> Unit,
  onDeleteProject: (CloudProjectDoc) -> Unit,
  onSetVisibility: (CloudProjectDoc, ProjectVisibility) -> Unit,
  onInviteCollaborator: (CloudProjectDoc, String, CollaboratorRole) -> Unit,
  onRestoreVersion: (CloudVersionDoc) -> Unit,
  onPublishActiveMaterialAsset: (String) -> Unit,
  onImportSharedAsset: (CloudSharedAssetDoc) -> Unit,
  onFlushOfflineQueue: () -> Unit,
  onResolveConflictKeepLocal: () -> Unit,
  onResolveConflictAcceptRemote: () -> Unit,
  onResolveConflictSaveCopy: () -> Unit,
) {
  var activeTab by remember { mutableIntStateOf(0) }
  var newProjectName by remember { mutableStateOf("") }
  var newProjectDesc by remember { mutableStateOf("") }
  var inviteEmail by remember { mutableStateOf("") }
  var inviteRole by remember { mutableStateOf(CollaboratorRole.VIEWER) }
  var commitSummary by remember { mutableStateOf("Scene update") }
  var assetNameDraft by remember { mutableStateOf("") }
  val activeProject = projects.firstOrNull { it.id == activeProjectId }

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
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(if (isOnline) Icons.Rounded.Cloud else Icons.Rounded.CloudOff, contentDescription = null, tint = if (isOnline) StudioCyan else StudioGold, modifier = Modifier.size(20.dp))
          Text("Cloud Collaboration", style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("cloud_close_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close Cloud Collaboration", tint = StudioTextSecondary)
        }
      }

      // Honest Network & Sync State Strip
      val stateColor = when (syncState) {
        SyncState.SYNCED, SyncState.IDLE -> StudioSuccess
        SyncState.OFFLINE, SyncState.CONFLICT -> StudioGold
        SyncState.ERROR -> StudioDanger
        SyncState.SYNCING -> StudioCyan
        SyncState.SIGNED_OUT -> StudioTextMuted
      }
      Surface(shape = RoundedCornerShape(8.dp), color = StudioSurface, border = BorderStroke(1.dp, stateColor.copy(alpha = 0.5f))) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            if (isOnline) "Network Online • ${syncState.label}" else "Offline • ${syncState.label}",
            style = StudioMonoStyle,
            color = stateColor,
          )
          if (user != null) {
            Text(user.displayName, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }

      statusMessage?.let {
        Surface(shape = RoundedCornerShape(8.dp), color = StudioCyanDim, border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.45f))) {
          Text(it, style = StudioMonoStyle, color = StudioCyan, modifier = Modifier.fillMaxWidth().padding(8.dp))
        }
      }

      if (user == null) {
        // Strict Google Sign-In Gate before any Firestore read/write
        Surface(shape = RoundedCornerShape(12.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(44.dp))
            Text("Sign in with Google", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
            Text(
              "Cloud sync, collaborator invitations, version history, and shared assets use Firebase Cloud Firestore authenticated securely with your Google account.",
              style = MaterialTheme.typography.bodySmall,
              color = StudioTextSecondary,
            )
            Button(
              onClick = onSignInGoogle,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cloud_google_signin_button"),
              colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
            ) {
              Text("Continue with Google")
            }
            Text(
              "Offline local 3D modeling continues working without signing in.",
              style = MaterialTheme.typography.labelSmall,
              color = StudioTextMuted,
            )
          }
        }
      } else {
        // Account bar
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Auto-sync", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
            Switch(
              checked = autoSync,
              onCheckedChange = onToggleAutoSync,
              colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF14161A), checkedTrackColor = StudioCyan),
            )
          }
          OutlinedButton(onClick = onSignOut, modifier = Modifier.height(48.dp).testTag("cloud_signout_button")) {
            Icon(Icons.Rounded.Logout, contentDescription = null, tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Sign Out", color = StudioTextSecondary)
          }
        }

        // Tabs
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          CloudTabChip("Projects", activeTab == 0, "cloud_tab_projects", Modifier.weight(1f)) { activeTab = 0 }
          CloudTabChip("Share", activeTab == 1, "cloud_tab_share", Modifier.weight(1f)) { activeTab = 1 }
          CloudTabChip("Versions", activeTab == 2, "cloud_tab_versions", Modifier.weight(1f)) { activeTab = 2 }
          CloudTabChip("Assets", activeTab == 3, "cloud_tab_assets", Modifier.weight(1f)) { activeTab = 3 }
        }

        Column(
          modifier = Modifier.fillMaxWidth().height(360.dp).verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          when (activeTab) {
            0 -> {
              if (offlineQueue.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(9.dp), color = StudioGold.copy(alpha = 0.14f), border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.5f))) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Text("${offlineQueue.size} queued offline edit(s)", style = MaterialTheme.typography.labelMedium, color = StudioGold)
                    Button(
                      onClick = onFlushOfflineQueue,
                      enabled = isOnline,
                      modifier = Modifier.height(48.dp).testTag("cloud_flush_queue_button"),
                      colors = ButtonDefaults.buttonColors(containerColor = StudioGold, contentColor = Color(0xFF14161A)),
                    ) { Text("Sync Now") }
                  }
                }
              }

              // Upload new project
              CloudCard("Upload Current Scene as New Cloud Project") {
                OutlinedTextField(
                  value = newProjectName,
                  onValueChange = { newProjectName = it },
                  singleLine = true,
                  placeholder = { Text("Project name") },
                  modifier = Modifier.fillMaxWidth().testTag("cloud_project_name_input"),
                )
                OutlinedTextField(
                  value = newProjectDesc,
                  onValueChange = { newProjectDesc = it },
                  singleLine = true,
                  placeholder = { Text("Short description (optional)") },
                  modifier = Modifier.fillMaxWidth(),
                )
                Button(
                  onClick = {
                    onUploadNewProject(newProjectName.ifBlank { "POLYFORGE Cloud Scene" }, newProjectDesc, ProjectVisibility.PRIVATE)
                    newProjectName = ""
                    newProjectDesc = ""
                  },
                  modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cloud_upload_new_button"),
                  colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
                ) {
                  Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Upload to Cloud")
                }
              }

              // Push update to active project
              activeProject?.let { proj ->
                val role = proj.roleFor(user.uid)
                if (CloudConflictResolver.canEditContent(role)) {
                  CloudCard("Active Link: ${proj.name} (v${proj.version})") {
                    OutlinedTextField(
                      value = commitSummary,
                      onValueChange = { commitSummary = it },
                      singleLine = true,
                      placeholder = { Text("Change summary") },
                      modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                      onClick = { onPushActiveProject(commitSummary) },
                      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cloud_push_update_button"),
                      colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF101318)),
                    ) {
                      Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(Modifier.width(6.dp))
                      Text("Push Update (Safe Conflict Check)")
                    }
                  }
                }
              }

              // Cloud Projects List
              Text("Your Cloud Projects (${projects.size})", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
              if (projects.isEmpty()) {
                Text("No cloud projects yet. Upload your current 3D scene above.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
              } else {
                projects.forEach { proj ->
                  val role = proj.roleFor(user.uid)
                  val isSel = proj.id == activeProjectId
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSel) StudioCyanDim else StudioSurface,
                    border = BorderStroke(1.dp, if (isSel) StudioCyan else StudioBorder),
                    modifier = Modifier.fillMaxWidth().clickable { onSelectCloudProject(proj) },
                  ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(proj.name, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("v${proj.version} • ${role.label}", style = StudioMonoStyle, color = StudioCyan)
                      }
                      Text(
                        "${proj.visibility.uppercase()} • ${proj.memberUids.size} member(s) • ${proj.lastModifiedByName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioTextMuted,
                      )
                      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                          onClick = { onDownloadProject(proj) },
                          modifier = Modifier.weight(1f).height(48.dp).testTag("cloud_download_${proj.id}"),
                        ) {
                          Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
                          Spacer(Modifier.width(6.dp))
                          Text("Open Scene", color = StudioCyan)
                        }
                        if (CloudConflictResolver.canDeleteProject(role)) {
                          IconButton(onClick = { onDeleteProject(proj) }, modifier = Modifier.testTag("cloud_delete_${proj.id}")) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete ${proj.name}", tint = StudioDanger)
                          }
                        }
                      }
                    }
                  }
                }
              }
            }

            1 -> {
              if (activeProject == null) {
                Text("Select a project in the Projects tab to manage sharing and invitations.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
              } else {
                val role = activeProject.roleFor(user.uid)
                val isOwner = CloudConflictResolver.canManageMembers(role)
                CloudCard("Sharing & Access: ${activeProject.name}") {
                  Text("Your Role: ${role.label} • Visibility: ${activeProject.visibility.uppercase()}", style = StudioMonoStyle, color = StudioCyan)
                  if (isOwner) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                      ProjectVisibility.entries.forEach { vis ->
                        CloudPill(vis.label, activeProject.visibility == vis.wireValue) { onSetVisibility(activeProject, vis) }
                      }
                    }
                    OutlinedTextField(
                      value = inviteEmail,
                      onValueChange = { inviteEmail = it },
                      singleLine = true,
                      placeholder = { Text("Collaborator Google email") },
                      modifier = Modifier.fillMaxWidth().testTag("cloud_invite_email_input"),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                      CloudPill("Viewer", inviteRole == CollaboratorRole.VIEWER) { inviteRole = CollaboratorRole.VIEWER }
                      CloudPill("Editor", inviteRole == CollaboratorRole.EDITOR) { inviteRole = CollaboratorRole.EDITOR }
                    }
                    Button(
                      onClick = {
                        onInviteCollaborator(activeProject, inviteEmail, inviteRole)
                        inviteEmail = ""
                      },
                      enabled = inviteEmail.contains("@"),
                      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cloud_send_invite_button"),
                      colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
                    ) {
                      Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(Modifier.width(6.dp))
                      Text("Send Invite")
                    }
                  } else {
                    Text("Only the project owner can change visibility or invite new collaborators.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
                  }
                }

                CloudCard("Activity Log (${activity.size})") {
                  if (activity.isEmpty()) {
                    Text("No activity logged yet.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
                  } else {
                    activity.take(15).forEach { entry ->
                      Text("• ${entry.actorName}: ${entry.detail}", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
                    }
                  }
                }
              }
            }

            2 -> {
              if (activeProject == null) {
                Text("Select a project in the Projects tab to inspect version history.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
              } else {
                CloudCard("Version History: ${activeProject.name}") {
                  if (versions.isEmpty()) {
                    Text("No saved snapshots yet.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
                  } else {
                    versions.forEach { ver ->
                      Surface(shape = RoundedCornerShape(8.dp), color = StudioSurfaceElevated, border = BorderStroke(1.dp, StudioBorder)) {
                        Row(
                          modifier = Modifier.fillMaxWidth().padding(8.dp),
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                          Column(modifier = Modifier.weight(1f)) {
                            Text("v${ver.version} • ${ver.summary}", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${ver.authorName} • SHA ${ver.checksum.take(8)}", style = StudioMonoStyle, color = StudioTextMuted)
                          }
                          OutlinedButton(
                            onClick = { onRestoreVersion(ver) },
                            modifier = Modifier.height(48.dp),
                          ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restore", color = StudioOrange)
                          }
                        }
                      }
                    }
                  }
                }
              }
            }

            3 -> {
              CloudCard("Publish Active Material to Shared Library") {
                OutlinedTextField(
                  value = assetNameDraft,
                  onValueChange = { assetNameDraft = it },
                  singleLine = true,
                  placeholder = { Text("Asset name (e.g., Brushed Brass)") },
                  modifier = Modifier.fillMaxWidth().testTag("cloud_asset_name_input"),
                )
                Button(
                  onClick = {
                    onPublishActiveMaterialAsset(assetNameDraft.ifBlank { "Shared Material" })
                    assetNameDraft = ""
                  },
                  modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cloud_publish_asset_button"),
                  colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF101318)),
                ) { Text("Publish Shared Asset") }
              }

              Text("Shared Library (${sharedAssets.size})", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
              if (sharedAssets.isEmpty()) {
                Text("No shared assets published yet.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
              } else {
                sharedAssets.forEach { asset ->
                  Surface(shape = RoundedCornerShape(8.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(10.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(asset.name, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                        Text("${asset.category} • by ${asset.ownerName}", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
                      }
                      OutlinedButton(onClick = { onImportSharedAsset(asset) }, modifier = Modifier.height(48.dp)) {
                        Text("Import", color = StudioOrange)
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

  // Conflict Resolution Dialog (never silently overwrites newer remote changes)
  conflict?.let { c ->
    AlertDialog(
      onDismissRequest = onResolveConflictAcceptRemote,
      containerColor = StudioPanelSolid,
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioGold)
          Text("Sync Conflict Detected", color = StudioTextPrimary)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("'${c.projectName}' was updated to v${c.remoteVersion} by ${c.remoteAuthorName} while you were editing v${c.localBaseVersion}.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
          Text("Local SHA: ${c.localChecksum.take(10)} • Remote SHA: ${c.remoteChecksum.take(10)}", style = StudioMonoStyle, color = StudioTextMuted)
          Text("Choose how to recover safely without losing work:", style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
        }
      },
      confirmButton = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Button(
            onClick = onResolveConflictSaveCopy,
            modifier = Modifier.fillMaxWidth().testTag("cloud_conflict_save_copy_button"),
            colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
          ) { Text("Save Local as Copy") }
          OutlinedButton(
            onClick = onResolveConflictKeepLocal,
            modifier = Modifier.fillMaxWidth().testTag("cloud_conflict_keep_local_button"),
          ) { Text("Overwrite with Local", color = StudioGold) }
          OutlinedButton(
            onClick = onResolveConflictAcceptRemote,
            modifier = Modifier.fillMaxWidth().testTag("cloud_conflict_accept_remote_button"),
          ) { Text("Accept Remote v${c.remoteVersion}", color = StudioCyan) }
        }
      },
    )
  }
}

@Composable
private fun CloudTabChip(label: String, selected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .height(42.dp)
      .clip(RoundedCornerShape(9.dp))
      .background(if (selected) StudioCyanDim else StudioSurface)
      .border(1.dp, if (selected) StudioCyan else StudioBorder, RoundedCornerShape(9.dp))
      .clickable(onClick = onClick)
      .testTag(tag),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioCyan else StudioTextSecondary, maxLines = 1)
  }
}

@Composable
private fun CloudPill(label: String, selected: Boolean, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) StudioOrangeDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 7.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioOrange else StudioTextSecondary)
  }
}

@Composable
private fun CloudCard(title: String, content: @Composable () -> Unit) {
  Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
      content()
    }
  }
}

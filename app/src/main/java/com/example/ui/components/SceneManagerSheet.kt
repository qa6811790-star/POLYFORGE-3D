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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.scene.SavedProjectMeta
import com.example.engine.scene.StudioSceneSlot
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SceneManagerSheet(
  projectName: String,
  scenes: List<StudioSceneSlot>,
  activeSceneId: String,
  savedProjects: List<SavedProjectMeta>,
  onDismiss: () -> Unit,
  onCreateScene: () -> Unit,
  onSwitchScene: (String) -> Unit,
  onDuplicateScene: (String) -> Unit,
  onRenameScene: (String, String) -> Unit,
  onDeleteScene: (String) -> Unit,
  onSaveProjectBundle: () -> Unit,
  onOpenSavedProject: (String) -> Unit,
  onDeleteSavedProject: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var renameTarget by remember { mutableStateOf<StudioSceneSlot?>(null) }
  val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioPanelSolid,
    dragHandle = null,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.86f)
        .background(StudioBgDeep),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanelSolid)
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.Layers, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("Scene Manager", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          Text("$projectName • ${scenes.size} scene(s)", style = StudioMonoStyle, color = StudioTextMuted)
        }
        Button(
          onClick = onSaveProjectBundle,
          colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgDeep),
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.testTag("scene_save_bundle_button"),
        ) {
          Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("Save All")
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_scene_manager_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = StudioTextSecondary)
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

      Column(
        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Text("Scenes in Project", style = MaterialTheme.typography.labelLarge, color = StudioTurquoise)
          CompactActionButton(Icons.Rounded.Add, "New Scene", onCreateScene, "scene_new_button")
        }

        scenes.forEach { slot ->
          val isActive = slot.id == activeSceneId
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isActive) StudioCyanDim.copy(alpha = 0.7f) else StudioSurface,
            border = BorderStroke(1.dp, if (isActive) StudioCyan else StudioBorder),
            modifier = Modifier.fillMaxWidth().clickable { onSwitchScene(slot.id) },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(slot.name, style = MaterialTheme.typography.labelLarge, color = if (isActive) StudioCyan else StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                  "${slot.sceneData.objects.size} objs • ${slot.sceneData.cameras().size} cam • ${slot.sceneData.lights().size} lights • ${slot.collections.size} col",
                  style = StudioMonoStyle,
                  color = StudioTextMuted,
                )
              }
              IconButton(onClick = { renameTarget = slot }) {
                Icon(Icons.Rounded.Edit, contentDescription = "Rename scene", tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
              }
              IconButton(onClick = { onDuplicateScene(slot.id) }) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate scene", tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
              }
              if (scenes.size > 1) {
                IconButton(onClick = { onDeleteScene(slot.id) }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete scene", tint = StudioDanger, modifier = Modifier.size(16.dp))
                }
              }
            }
          }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))
        Text("Saved Projects on Device", style = MaterialTheme.typography.labelLarge, color = StudioTurquoise)

        if (savedProjects.isEmpty()) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = StudioSurfaceElevated,
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              "No saved projects yet. Tap Save All to persist all scenes, collections, transforms, cameras, lights, materials, and animations.",
              style = MaterialTheme.typography.bodySmall,
              color = StudioTextMuted,
              modifier = Modifier.padding(12.dp),
            )
          }
        } else {
          savedProjects.forEach { meta ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = StudioSurface,
              border = BorderStroke(1.dp, StudioBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(meta.projectName, style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
                  Text(
                    "${meta.sceneCount} scenes • ${meta.objectCount} objs • ${dateFmt.format(Date(meta.savedAt))}",
                    style = StudioMonoStyle,
                    color = StudioTextMuted,
                  )
                }
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(StudioCyanDim)
                    .clickable { onOpenSavedProject(meta.fileName) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                  Text("Open", style = MaterialTheme.typography.labelSmall, color = StudioCyan)
                }
                IconButton(onClick = { onDeleteSavedProject(meta.fileName) }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete saved project", tint = StudioDanger, modifier = Modifier.size(16.dp))
                }
              }
            }
          }
        }
      }
    }
  }

  renameTarget?.let { slot ->
    RenameTextDialog(
      title = "Rename Scene",
      initialValue = slot.name,
      onDismiss = { renameTarget = null },
      onConfirm = { newName ->
        onRenameScene(slot.id, newName)
        renameTarget = null
      },
    )
  }
}

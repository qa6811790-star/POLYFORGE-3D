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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Upload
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.materials.MaterialCategory
import com.example.engine.materials.MaterialLibraryEngine
import com.example.engine.materials.MaterialPresetEntry
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialLibrarySheet(
  entries: List<MaterialPresetEntry>,
  favoriteIds: Set<String>,
  hasSelectedFaces: Boolean,
  exportedJsonPreview: String?,
  onDismiss: () -> Unit,
  onToggleFavorite: (String) -> Unit,
  onAssignToObject: (MaterialPresetEntry) -> Unit,
  onAssignToFaces: (MaterialPresetEntry) -> Unit,
  onSaveCurrentAsCustom: (String) -> Unit,
  onDeleteCustom: (String) -> Unit,
  onExportLibrary: () -> Unit,
  onImportJson: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var searchQuery by remember { mutableStateOf("") }
  var selectedCategory by remember { mutableStateOf(MaterialCategory.ALL) }
  var customName by remember { mutableStateOf("") }
  var showImportBox by remember { mutableStateOf(false) }
  var importText by remember { mutableStateOf("") }

  val filtered = remember(entries, searchQuery, selectedCategory, favoriteIds) {
    MaterialLibraryEngine.filter(entries, searchQuery, selectedCategory, favoriteIds)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioBgDeep,
    dragHandle = null,
  ) {
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanel)
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Material Library", style = MaterialTheme.typography.titleMedium, color = StudioOrange)
        Spacer(Modifier.width(8.dp))
        Text("${filtered.size} PBR", style = StudioMonoStyle, color = StudioTextSecondary)
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { showImportBox = !showImportBox }, modifier = Modifier.testTag("matlib_import_toggle")) {
          Icon(Icons.Rounded.Upload, contentDescription = "Import material JSON", tint = StudioTextPrimary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onExportLibrary, modifier = Modifier.testTag("matlib_export_button")) {
          Icon(Icons.Rounded.Download, contentDescription = "Export material library", tint = StudioTextPrimary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = "Close Material Library", tint = StudioTextSecondary, modifier = Modifier.size(20.dp))
        }
      }

      if (showImportBox || exportedJsonPreview != null) {
        Surface(color = StudioSurface, border = BorderStroke(1.dp, StudioBorder), modifier = Modifier.fillMaxWidth().padding(8.dp)) {
          Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showImportBox) {
              OutlinedTextField(
                value = importText,
                onValueChange = { importText = it },
                label = { Text("Paste Material Library JSON", style = MaterialTheme.typography.labelSmall) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
              )
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { onImportJson(importText); importText = ""; showImportBox = false }) {
                  Text("Import", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(onClick = { showImportBox = false }) {
                  Text("Cancel", style = MaterialTheme.typography.labelSmall)
                }
              }
            }
            exportedJsonPreview?.let {
              Text("Exported to app storage (${it.length} chars)", style = StudioMonoStyle, color = StudioGold)
            }
          }
        }
      }

      // Search & Save Active
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioSurface)
          .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Search PBR materials", style = MaterialTheme.typography.labelSmall) },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
      }

      // Category Filter Strip
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        MaterialCategory.entries.forEach { cat ->
          val sel = cat == selectedCategory
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(7.dp))
              .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
              .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
              .clickable { selectedCategory = cat }
              .padding(horizontal = 10.dp, vertical = 7.dp),
          ) {
            Text(cat.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
          }
        }
      }

      // Material Grid with Shaded PBR Sphere Thumbnails
      LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 152.dp),
        contentPadding = PaddingValues(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.weight(1f),
      ) {
        items(filtered, key = { it.id }) { entry ->
          val thumb = remember(entry.id, entry.baseColor.contentHashCode(), entry.roughness, entry.metallic) {
            MaterialLibraryEngine.renderPreviewSphere(entry, 64).asImageBitmap()
          }
          val isFav = entry.id in favoriteIds
          Surface(
            color = StudioPanel,
            border = BorderStroke(1.dp, StudioBorder),
            shape = RoundedCornerShape(10.dp),
          ) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                  bitmap = thumb,
                  contentDescription = "${entry.name} PBR preview",
                  modifier = Modifier.size(44.dp),
                )
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(entry.name, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary, maxLines = 1)
                  Text(
                    "M:${String.format("%.1f", entry.metallic)} R:${String.format("%.1f", entry.roughness)}",
                    style = StudioMonoStyle,
                    color = StudioTextMuted,
                  )
                }
                IconButton(onClick = { onToggleFavorite(entry.id) }, modifier = Modifier.testTag("matlib_fav_${entry.id}")) {
                  Icon(
                    if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (isFav) "Remove favorite" else "Favorite",
                    tint = if (isFav) StudioGold else StudioTextMuted,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                  onClick = { onAssignToObject(entry) },
                  colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = StudioBgDeep),
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                  modifier = Modifier.weight(1f).testTag("matlib_apply_${entry.id}"),
                ) { Text("Assign", style = MaterialTheme.typography.labelSmall) }
                if (hasSelectedFaces) {
                  OutlinedButton(
                    onClick = { onAssignToFaces(entry) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("matlib_faces_${entry.id}"),
                  ) { Text("Faces", style = MaterialTheme.typography.labelSmall) }
                }
                if (!entry.isBuiltIn) {
                  IconButton(onClick = { onDeleteCustom(entry.id) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete custom material", tint = StudioDanger, modifier = Modifier.size(17.dp))
                  }
                }
              }
            }
          }
        }
      }

      // Save Active Material to Custom Library Footer
      Surface(color = StudioPanel, border = BorderStroke(1.dp, StudioBorder), modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = customName,
            onValueChange = { customName = it },
            placeholder = { Text("Save active material as…", style = MaterialTheme.typography.labelSmall) },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          Button(
            onClick = { onSaveCurrentAsCustom(customName); customName = "" },
            colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioOrange),
            modifier = Modifier.testTag("matlib_save_custom"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Save", style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }
  }
}

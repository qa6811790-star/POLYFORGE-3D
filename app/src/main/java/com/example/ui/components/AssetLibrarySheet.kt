package com.example.ui.components

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.assets.AssetCategory
import com.example.engine.assets.AssetEntry
import com.example.engine.assets.AssetLibraryEngine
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetLibrarySheet(
  assets: List<AssetEntry>,
  onDismiss: () -> Unit,
  onImportModelToLibrary: (AssetCategory) -> Unit,
  onAddAssetToScene: (AssetEntry) -> Unit,
  onToggleFavorite: (String) -> Unit,
  onRenameAsset: (String, String) -> Unit,
  onDeleteAsset: (String) -> Unit,
) {
  val context = LocalContext.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var query by remember { mutableStateOf("") }
  var selectedCategory by remember { mutableStateOf<AssetCategory?>(null) }
  var favoritesOnly by remember { mutableStateOf(false) }
  var recentOnly by remember { mutableStateOf(false) }
  var renameTarget by remember { mutableStateOf<AssetEntry?>(null) }

  val filtered = remember(assets, query, selectedCategory, favoritesOnly, recentOnly) {
    AssetLibraryEngine.filterAssets(assets, query, selectedCategory, favoritesOnly, recentOnly)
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
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanelSolid)
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text("3D Asset Library", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          Text("${assets.size} offline assets • GLB/GLTF ready", style = StudioMonoStyle, color = StudioTextMuted)
        }
        Button(
          onClick = { onImportModelToLibrary(selectedCategory ?: AssetCategory.PROP) },
          colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = StudioBgDeep),
          shape = RoundedCornerShape(8.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
          modifier = Modifier.testTag("asset_import_button"),
        ) {
          Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("Import", style = MaterialTheme.typography.labelLarge)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_asset_library_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = StudioTextSecondary)
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

      Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("Search characters, props, materials…", color = StudioTextMuted) },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = StudioTextMuted) },
          singleLine = true,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth().testTag("asset_search_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          AssetFilterChip("All", selectedCategory == null && !favoritesOnly && !recentOnly) {
            selectedCategory = null; favoritesOnly = false; recentOnly = false
          }
          AssetFilterChip("★ Fav", favoritesOnly) { favoritesOnly = !favoritesOnly; recentOnly = false }
          AssetFilterChip("Recent", recentOnly) { recentOnly = !recentOnly; favoritesOnly = false }
          AssetCategory.entries.forEach { cat ->
            AssetFilterChip(cat.label, selectedCategory == cat) {
              selectedCategory = if (selectedCategory == cat) null else cat
              favoritesOnly = false; recentOnly = false
            }
          }
        }
      }

      if (filtered.isEmpty()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = StudioTextMuted, modifier = Modifier.size(40.dp))
            Text("No matching assets found", style = MaterialTheme.typography.bodyMedium, color = StudioTextSecondary)
          }
        }
      } else {
        LazyVerticalGrid(
          columns = GridCells.Adaptive(minSize = 148.dp),
          contentPadding = PaddingValues(12.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          items(filtered, key = { it.id }) { entry ->
            val thumb: Bitmap? = remember(entry.id, entry.thumbnailFileName) {
              AssetLibraryEngine.loadThumbnail(context, entry)
            }
            AssetCard(
              entry = entry,
              thumbnail = thumb,
              onAdd = { onAddAssetToScene(entry) },
              onToggleFavorite = { onToggleFavorite(entry.id) },
              onRename = { renameTarget = entry },
              onDelete = { onDeleteAsset(entry.id) },
            )
          }
        }
      }
    }
  }

  renameTarget?.let { target ->
    RenameTextDialog(
      title = "Rename Asset",
      initialValue = target.name,
      onDismiss = { renameTarget = null },
      onConfirm = { newName ->
        onRenameAsset(target.id, newName)
        renameTarget = null
      },
    )
  }
}

@Composable
private fun AssetCard(
  entry: AssetEntry,
  thumbnail: Bitmap?,
  onAdd: () -> Unit,
  onToggleFavorite: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = StudioSurface,
    border = BorderStroke(1.dp, StudioBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(1.15f)
          .background(StudioBgDeep)
          .clickable(onClick = onAdd),
        contentAlignment = Alignment.Center,
      ) {
        if (thumbnail != null && !thumbnail.isRecycled) {
          Image(
            bitmap = thumbnail.asImageBitmap(),
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(Icons.Rounded.ViewInAr, contentDescription = entry.name, tint = Color(entry.baseColorHex), modifier = Modifier.size(36.dp))
        }
        IconButton(
          onClick = onToggleFavorite,
          modifier = Modifier.align(Alignment.TopEnd),
        ) {
          Icon(
            if (entry.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = "Toggle Favorite",
            tint = if (entry.isFavorite) StudioCyan else StudioTextSecondary,
            modifier = Modifier.size(18.dp),
          )
        }
        if (entry.lastUsedAt > 0L) {
          Icon(
            Icons.Rounded.History,
            contentDescription = "Recently used",
            tint = StudioCyan.copy(alpha = 0.85f),
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(15.dp),
          )
        }
      }

      Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(entry.name, style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
          buildString {
            append(entry.category.label.dropLast(1))
            if (entry.triangleCount > 0) append(" • ${entry.triangleCount}t")
            if (entry.fileName != null) append(" • Local")
          },
          style = StudioMonoStyle,
          color = StudioTextMuted,
          maxLines = 1,
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(6.dp))
              .background(StudioCyanDim)
              .clickable(onClick = onAdd)
              .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
              Icon(Icons.Rounded.Add, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(14.dp))
              Text("Add", style = MaterialTheme.typography.labelSmall, color = StudioCyan)
            }
          }
          Row {
            IconButton(onClick = onRename) {
              Icon(Icons.Rounded.Edit, contentDescription = "Rename asset", tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onDelete) {
              Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete asset", tint = StudioDanger, modifier = Modifier.size(16.dp))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AssetFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) StudioCyanDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioCyan else StudioBorder, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 6.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioCyan else StudioTextSecondary)
  }
}

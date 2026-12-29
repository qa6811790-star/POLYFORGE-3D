package com.example.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.gltf.GltfLoader
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.FormatCategory
import com.example.engine.universal.FormatDetectionResult
import com.example.engine.universal.FormatSupportStatus
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportProgress
import com.example.engine.universal.UniversalImportProgress
import com.example.engine.universal.UniversalImportSummary
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDangerDim
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalImportExportSheet(
  projectName: String,
  sceneObjectCount: Int,
  hasSelectedObject: Boolean,
  isImporting: Boolean,
  importFileName: String?,
  importProgress: UniversalImportProgress?,
  lastDetectedFormat: FormatDetectionResult?,
  lastImportSummary: UniversalImportSummary?,
  lastImportWarnings: List<String>,
  lastImportError: String?,
  linkedFolderUri: Uri?,
  isExporting: Boolean,
  exportProgress: UniversalExportProgress?,
  selectedExportFormat: ModelFormat,
  exportOptions: ExportOptions,
  lastExportMessage: String?,
  lastExportError: String?,
  lastExportWarnings: List<String>,
  onPickImportFile: () -> Unit,
  onPickDependencyFolder: () -> Unit,
  onClearDependencyFolder: () -> Unit,
  onCancelImport: () -> Unit,
  onSelectExportFormat: (ModelFormat) -> Unit,
  onUpdateExportOptions: (ExportOptions) -> Unit,
  onTriggerExport: (ModelFormat) -> Unit,
  onCancelExport: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var activeTab by remember { mutableIntStateOf(0) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioPanelSolid,
    contentColor = StudioTextPrimary,
    dragHandle = null,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(max = 680.dp)
        .padding(top = 12.dp, bottom = 16.dp),
    ) {
      // Header
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          Icons.Rounded.SwapHoriz,
          contentDescription = "Universal 3D Import & Export",
          tint = StudioCyan,
          modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Universal 3D I/O",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = StudioTextPrimary,
          )
          Text(
            text = "${ModelFormat.importableFormats.size} import • ${ModelFormat.exportableFormats.size} export formats",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondary,
          )
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("universal_io_close_button"),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = StudioTextSecondary)
        }
      }

      // Tabs
      TabRow(
        selectedTabIndex = activeTab,
        containerColor = StudioPanelSolid,
        contentColor = StudioCyan,
        indicator = { tabPositions ->
          if (activeTab < tabPositions.size) {
            TabRowDefaults.SecondaryIndicator(
              Modifier.tabIndicatorOffset(tabPositions[activeTab]),
              color = StudioCyan,
            )
          }
        },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Tab(
          selected = activeTab == 0,
          onClick = { activeTab = 0 },
          modifier = Modifier.testTag("universal_io_tab_import"),
          text = { Text("Import", maxLines = 1) },
        )
        Tab(
          selected = activeTab == 1,
          onClick = { activeTab = 1 },
          modifier = Modifier.testTag("universal_io_tab_export"),
          text = { Text("Export", maxLines = 1) },
        )
        Tab(
          selected = activeTab == 2,
          onClick = { activeTab = 2 },
          modifier = Modifier.testTag("universal_io_tab_formats"),
          text = { Text("Formats", maxLines = 1) },
        )
      }

      when (activeTab) {
        0 -> ImportTabContent(
          isImporting = isImporting,
          importFileName = importFileName,
          importProgress = importProgress,
          lastDetectedFormat = lastDetectedFormat,
          lastImportSummary = lastImportSummary,
          lastImportWarnings = lastImportWarnings,
          lastImportError = lastImportError,
          linkedFolderUri = linkedFolderUri,
          onPickImportFile = onPickImportFile,
          onPickDependencyFolder = onPickDependencyFolder,
          onClearDependencyFolder = onClearDependencyFolder,
          onCancelImport = onCancelImport,
        )
        1 -> ExportTabContent(
          projectName = projectName,
          sceneObjectCount = sceneObjectCount,
          hasSelectedObject = hasSelectedObject,
          isExporting = isExporting,
          exportProgress = exportProgress,
          selectedFormat = selectedExportFormat,
          exportOptions = exportOptions,
          lastExportMessage = lastExportMessage,
          lastExportError = lastExportError,
          lastExportWarnings = lastExportWarnings,
          onSelectFormat = onSelectExportFormat,
          onUpdateOptions = onUpdateExportOptions,
          onTriggerExport = onTriggerExport,
          onCancelExport = onCancelExport,
        )
        2 -> FormatsCatalogTabContent()
      }
    }
  }
}

@Composable
private fun ImportTabContent(
  isImporting: Boolean,
  importFileName: String?,
  importProgress: UniversalImportProgress?,
  lastDetectedFormat: FormatDetectionResult?,
  lastImportSummary: UniversalImportSummary?,
  lastImportWarnings: List<String>,
  lastImportError: String?,
  linkedFolderUri: Uri?,
  onPickImportFile: () -> Unit,
  onPickDependencyFolder: () -> Unit,
  onClearDependencyFolder: () -> Unit,
  onCancelImport: () -> Unit,
) {
  LazyColumn(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Import 3D File (SAF)",
            style = MaterialTheme.typography.titleSmall,
            color = StudioTextPrimary,
          )
          Text(
            text = "Detects format automatically by binary signature and content structure — not just file extension. Supported: GLB, GLTF, OBJ, STL, PLY, OFF, DAE, 3MF, X3D, USDA, ASCII FBX, VOX, ASCII DXF.",
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextSecondary,
          )
          Button(
            onClick = onPickImportFile,
            enabled = !isImporting,
            colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0A1216)),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .testTag("universal_import_pick_button"),
          ) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (isImporting) "Importing..." else "Choose 3D Model File")
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onPickDependencyFolder,
              enabled = !isImporting,
              border = BorderStroke(1.dp, StudioBorderBright),
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("universal_import_folder_button"),
            ) {
              Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(
                text = if (linkedFolderUri != null) "Deps Folder Linked" else "Link .bin/.mtl Folder",
                color = StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (linkedFolderUri != null) {
              IconButton(
                onClick = onClearDependencyFolder,
                modifier = Modifier.testTag("universal_import_clear_folder_button"),
              ) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear linked folder", tint = StudioTextSecondary)
              }
            }
          }
        }
      }
    }

    if (isImporting) {
      item {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = StudioSurfaceElevated,
          border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.6f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = importProgress?.stage?.label ?: "Importing...",
                style = MaterialTheme.typography.titleSmall,
                color = StudioCyan,
                modifier = Modifier.weight(1f),
              )
              importProgress?.detectedFormat?.let { fmt ->
                StatusPill(fmt.primaryExtension.uppercase(), StudioCyan, StudioCyanDim)
              }
            }
            if (!importFileName.isNullOrBlank()) {
              Text(importFileName, style = StudioMonoStyle, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val frac = importProgress?.fraction
            if (frac != null) {
              LinearProgressIndicator(
                progress = { frac },
                color = StudioCyan,
                trackColor = StudioBg,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
              )
              Text("${(frac * 100).toInt()}%", style = StudioMonoStyle, color = StudioCyan)
            } else {
              LinearProgressIndicator(
                color = StudioCyan,
                trackColor = StudioBg,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
              )
            }
            val progressDetail = importProgress?.detail
            if (!progressDetail.isNullOrBlank()) {
              Text(progressDetail, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
            }
            OutlinedButton(
              onClick = onCancelImport,
              border = BorderStroke(1.dp, StudioDanger),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("universal_import_cancel_button"),
            ) {
              Text("Cancel Import", color = StudioDanger)
            }
          }
        }
      }
    }

    if (!lastImportError.isNullOrBlank()) {
      item {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = StudioDangerDim,
          border = BorderStroke(1.dp, StudioDanger.copy(alpha = 0.7f)),
          modifier = Modifier.fillMaxWidth().testTag("universal_import_error_card"),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(18.dp))
              Text("Import Failed (Scene Preserved)", style = MaterialTheme.typography.titleSmall, color = StudioDanger)
              Spacer(Modifier.weight(1f))
              lastDetectedFormat?.let {
                StatusPill(it.format.primaryExtension.ifBlank { "?" }.uppercase(), StudioDanger, StudioBg)
              }
            }
            Text(lastImportError, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
          }
        }
      }
    }

    if (lastImportSummary != null) {
      item {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = StudioSurface,
          border = BorderStroke(1.dp, StudioSuccess.copy(alpha = 0.55f)),
          modifier = Modifier.fillMaxWidth().testTag("universal_import_summary_card"),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StudioSuccess, modifier = Modifier.size(18.dp))
              Text("Last Import Summary", style = MaterialTheme.typography.titleSmall, color = StudioSuccess)
              Spacer(Modifier.weight(1f))
              StatusPill(lastImportSummary.detectedFormat.primaryExtension.uppercase(), StudioSuccess, StudioBg)
            }
            Text(
              "${lastImportSummary.fileName} • ${GltfLoader.formatMb(lastImportSummary.fileSizeBytes)}",
              style = StudioMonoStyle,
              color = StudioTextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "Detected: ${lastImportSummary.detectedFormat.displayName} (${lastImportSummary.detectionDetail})",
              style = MaterialTheme.typography.bodySmall,
              color = StudioTextSecondary,
            )
            Text(
              "Meshes: ${lastImportSummary.meshCount}  •  Verts: ${lastImportSummary.vertexCount}  •  Tris: ${lastImportSummary.triangleCount}",
              style = StudioMonoStyle,
              color = StudioTextPrimary,
            )
            Text(
              "Materials: ${lastImportSummary.materialCount}  •  Textures: ${lastImportSummary.textureCount}  •  Cameras: ${lastImportSummary.cameraCount}  •  Lights: ${lastImportSummary.lightCount}  •  Skins: ${lastImportSummary.skinCount}  •  Anims: ${lastImportSummary.animationCount}",
              style = MaterialTheme.typography.bodySmall,
              color = StudioTextSecondary,
            )
          }
        }
      }
    }

    if (lastImportWarnings.isNotEmpty()) {
      item {
        WarningsCard("Conversion Warnings (${lastImportWarnings.size})", lastImportWarnings)
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportTabContent(
  projectName: String,
  sceneObjectCount: Int,
  hasSelectedObject: Boolean,
  isExporting: Boolean,
  exportProgress: UniversalExportProgress?,
  selectedFormat: ModelFormat,
  exportOptions: ExportOptions,
  lastExportMessage: String?,
  lastExportError: String?,
  lastExportWarnings: List<String>,
  onSelectFormat: (ModelFormat) -> Unit,
  onUpdateOptions: (ExportOptions) -> Unit,
  onTriggerExport: (ModelFormat) -> Unit,
  onCancelExport: () -> Unit,
) {
  val exportable = remember { ModelFormat.exportableFormats }

  LazyColumn(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Text(
        text = "Select Export Format (${exportable.size} real exporters)",
        style = MaterialTheme.typography.labelMedium,
        color = StudioTextSecondary,
      )
      Spacer(Modifier.height(6.dp))
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        exportable.forEach { fmt ->
          FilterChip(
            selected = selectedFormat == fmt,
            onClick = { onSelectFormat(fmt) },
            label = { Text(".${fmt.primaryExtension.uppercase()}") },
            colors = FilterChipDefaults.filterChipColors(
              selectedContainerColor = StudioCyanDim,
              selectedLabelColor = StudioCyan,
              containerColor = StudioSurface,
              labelColor = StudioTextPrimary,
            ),
            border = FilterChipDefaults.filterChipBorder(
              enabled = true,
              selected = selectedFormat == fmt,
              borderColor = StudioBorder,
              selectedBorderColor = StudioCyan,
            ),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("export_format_chip_${fmt.id}"),
          )
        }
      }
    }

    item {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = "${selectedFormat.displayName} (.${selectedFormat.primaryExtension})",
              style = MaterialTheme.typography.titleSmall,
              color = StudioTextPrimary,
              modifier = Modifier.weight(1f),
            )
            StatusPill(
              selectedFormat.supportStatus.badgeLabel,
              if (selectedFormat.supportStatus == FormatSupportStatus.SUPPORTED_FULL) StudioSuccess else StudioGold,
              StudioBg,
            )
          }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CapabilityTag("Mesh", true)
            CapabilityTag("Materials", selectedFormat.supportsMaterials)
            CapabilityTag("Textures", selectedFormat.supportsTextures)
            CapabilityTag("Hierarchy", selectedFormat.supportsHierarchy)
            CapabilityTag("Skins", selectedFormat.supportsSkins)
            CapabilityTag("Anim", selectedFormat.supportsAnimations)
            CapabilityTag("Cameras", selectedFormat.supportsCameras)
            CapabilityTag("Lights", selectedFormat.supportsLights)
          }
          if (selectedFormat.exportLimitation.isNotBlank()) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(StudioGold.copy(alpha = 0.10f))
                .border(1.dp, StudioGold.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                .padding(10.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Rounded.Info, contentDescription = null, tint = StudioGold, modifier = Modifier.size(16.dp))
              Text(selectedFormat.exportLimitation, style = MaterialTheme.typography.bodySmall, color = StudioGold)
            }
          }
        }
      }
    }

    item {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Selected object subtree only", style = MaterialTheme.typography.bodyMedium, color = StudioTextPrimary)
              Text(
                if (hasSelectedObject) "Export active selection & children" else "No object selected (exports full scene)",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
              )
            }
            Switch(
              checked = exportOptions.selectedObjectOnly && hasSelectedObject,
              enabled = hasSelectedObject,
              onCheckedChange = { onUpdateOptions(exportOptions.copy(selectedObjectOnly = it)) },
              colors = SwitchDefaults.colors(checkedThumbColor = StudioCyan, checkedTrackColor = StudioCyanDim),
              modifier = Modifier.testTag("export_selected_only_switch"),
            )
          }
          if (selectedFormat.supportsTextures) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Embed textures as PNG", style = MaterialTheme.typography.bodyMedium, color = StudioTextPrimary)
                Text("Include material base color maps inside file", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
              }
              Switch(
                checked = exportOptions.embedTextures,
                onCheckedChange = { onUpdateOptions(exportOptions.copy(embedTextures = it)) },
                colors = SwitchDefaults.colors(checkedThumbColor = StudioCyan, checkedTrackColor = StudioCyanDim),
                modifier = Modifier.testTag("export_embed_textures_switch"),
              )
            }
          }
        }
      }
    }

    item {
      Button(
        onClick = { onTriggerExport(selectedFormat) },
        enabled = !isExporting && sceneObjectCount > 0,
        colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0A1216)),
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .testTag("universal_export_action_button"),
      ) {
        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        val targetName = "${projectName.ifBlank { "polyforge_scene" }}.${selectedFormat.primaryExtension}"
        Text(
          if (isExporting) "Exporting..." else "Export $targetName",
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (isExporting) {
      item {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = StudioSurfaceElevated,
          border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.6f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(exportProgress?.stage?.label ?: "Exporting...", style = MaterialTheme.typography.titleSmall, color = StudioCyan)
            LinearProgressIndicator(color = StudioCyan, trackColor = StudioBg, modifier = Modifier.fillMaxWidth().height(6.dp))
            OutlinedButton(
              onClick = onCancelExport,
              border = BorderStroke(1.dp, StudioDanger),
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
              Text("Cancel Export", color = StudioDanger)
            }
          }
        }
      }
    }

    if (!lastExportError.isNullOrBlank()) {
      item {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = StudioDangerDim,
          border = BorderStroke(1.dp, StudioDanger),
          modifier = Modifier.fillMaxWidth().testTag("universal_export_error_card"),
        ) {
          Text(lastExportError, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary, modifier = Modifier.padding(14.dp))
        }
      }
    }

    if (!lastExportMessage.isNullOrBlank()) {
      item {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = StudioSurface,
          border = BorderStroke(1.dp, StudioSuccess.copy(alpha = 0.6f)),
          modifier = Modifier.fillMaxWidth().testTag("universal_export_success_card"),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StudioSuccess, modifier = Modifier.size(18.dp))
            Text(lastExportMessage, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
          }
        }
      }
    }

    if (lastExportWarnings.isNotEmpty()) {
      item {
        WarningsCard("Export Notes & Limitations", lastExportWarnings)
      }
    }
  }
}

@Composable
private fun FormatsCatalogTabContent() {
  var query by remember { mutableStateOf("") }
  var selectedCategory by remember { mutableStateOf<FormatCategory?>(null) }

  val filtered = remember(query, selectedCategory) {
    val q = query.trim().lowercase()
    ModelFormat.allCatalogFormats.filter { fmt ->
      val catMatch = selectedCategory == null || fmt.category == selectedCategory
      val qMatch = q.isEmpty() ||
        fmt.displayName.lowercase().contains(q) ||
        fmt.extensions.any { it.contains(q) } ||
        fmt.category.label.lowercase().contains(q)
      catMatch && qMatch
    }
  }

  Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
    OutlinedTextField(
      value = query,
      onValueChange = { query = it },
      placeholder = { Text("Search format (e.g. glb, step, fbx, obj)") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search formats", tint = StudioTextSecondary) },
      singleLine = true,
      colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = StudioCyan,
        unfocusedBorderColor = StudioBorder,
        focusedTextColor = StudioTextPrimary,
        unfocusedTextColor = StudioTextPrimary,
        focusedContainerColor = StudioSurface,
        unfocusedContainerColor = StudioSurface,
      ),
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .testTag("formats_search_input"),
    )

    Spacer(Modifier.height(8.dp))

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      FilterChip(
        selected = selectedCategory == null,
        onClick = { selectedCategory = null },
        label = { Text("All (${ModelFormat.allCatalogFormats.size})") },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("format_cat_all"),
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioCyanDim, selectedLabelColor = StudioCyan),
      )
      FormatCategory.entries.forEach { cat ->
        FilterChip(
          selected = selectedCategory == cat,
          onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
          label = { Text(cat.label) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("format_cat_${cat.name.lowercase()}"),
          colors = FilterChipDefaults.filterChipColors(selectedContainerColor = StudioCyanDim, selectedLabelColor = StudioCyan),
        )
      }
    }

    Spacer(Modifier.height(6.dp))

    LazyColumn(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f, fill = false)
        .padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(filtered, key = { it.id }) { fmt ->
        FormatCatalogCard(fmt)
      }
      item { Spacer(Modifier.height(16.dp)) }
    }
  }
}

@Composable
private fun FormatCatalogCard(fmt: ModelFormat) {
  val statusColor = when (fmt.supportStatus) {
    FormatSupportStatus.SUPPORTED_FULL -> StudioSuccess
    FormatSupportStatus.SUPPORTED_PARTIAL -> StudioGold
    FormatSupportStatus.REQUIRES_EXTERNAL_CONVERSION -> StudioTextSecondary
    FormatSupportStatus.UNSUPPORTED -> StudioDanger
  }
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = StudioSurface,
    border = BorderStroke(1.dp, StudioBorder),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = fmt.extensions.joinToString(", ") { ".$it" }.uppercase(),
          style = StudioMonoStyle.copy(fontWeight = FontWeight.Bold),
          color = StudioCyan,
        )
        Text(
          text = fmt.displayName,
          style = MaterialTheme.typography.titleSmall,
          color = StudioTextPrimary,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        StatusPill(fmt.supportStatus.badgeLabel, statusColor, StudioBg)
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(fmt.category.label, style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
        Text("•", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
        Text(
          text = when {
            fmt.canImport && fmt.canExport -> "Import & Export"
            fmt.canImport -> "Import Only"
            else -> "Not Native"
          },
          style = MaterialTheme.typography.labelSmall,
          color = if (fmt.canImport) StudioCyan else StudioTextMuted,
        )
      }
      if (fmt.notes.isNotBlank()) {
        Text(fmt.notes, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
      }
      if (fmt.externalConversionHint.isNotBlank()) {
        Text(
          text = "Tip: ${fmt.externalConversionHint}",
          style = MaterialTheme.typography.labelSmall,
          color = StudioGold,
        )
      }
    }
  }
}

@Composable
private fun WarningsCard(title: String, warnings: List<String>) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = StudioGold.copy(alpha = 0.08f),
    border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioGold, modifier = Modifier.size(16.dp))
        Text(title, style = MaterialTheme.typography.labelMedium, color = StudioGold)
      }
      warnings.forEach { w ->
        Text("• $w", style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
      }
    }
  }
}

@Composable
private fun StatusPill(label: String, color: Color, bg: Color) {
  Box(
    modifier = Modifier
      .clip(RoundedCornerShape(6.dp))
      .background(bg)
      .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
      .padding(horizontal = 6.dp, vertical = 2.dp),
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
  }
}

@Composable
private fun CapabilityTag(label: String, supported: Boolean) {
  StatusPill(
    label = if (supported) "✓ $label" else "× $label",
    color = if (supported) StudioSuccess else StudioTextMuted,
    bg = if (supported) StudioSuccess.copy(alpha = 0.08f) else StudioBg,
  )
}

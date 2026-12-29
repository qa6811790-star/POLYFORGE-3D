package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.scene.CameraPreset
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.SelectionMode
import com.example.engine.scene.ShadingMode
import com.example.engine.scene.SnapMode
import com.example.engine.scene.TransformSpace
import com.example.engine.scene.ViewportProjectionMode
import com.example.engine.scene.ViewportSettings
import com.example.engine.workspace.WorkspaceType
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

/**
 * Compact Blender-inspired Desktop Top Menu Bar + 10 Workspace Tabs + Quick Controls.
 */
@Composable
fun DesktopMenuAndWorkspaceBar(
  activeWorkspace: WorkspaceType,
  hasUnsavedChanges: Boolean,
  canUndo: Boolean,
  canRedo: Boolean,
  isDesktopChrome: Boolean,
  onSelectWorkspace: (WorkspaceType) -> Unit,
  onOpenSaveLayout: () -> Unit,
  onResetLayout: () -> Unit,
  onSaveProject: () -> Unit,
  onOpenRecovery: () -> Unit,
  onImportModel: () -> Unit,
  onImportImagePlane: () -> Unit,
  onImportRefImage: () -> Unit,
  onOpenImportExport: () -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
  onAddPrimitive: (PrimitiveKind) -> Unit,
  onSelectCameraPreset: (CameraPreset) -> Unit,
  onToggleProjection: () -> Unit,
  onFocusSelected: () -> Unit,
  onResetCamera: () -> Unit,
  onToggleSceneCamera: () -> Unit,
  onDuplicateSelected: () -> Unit,
  onDeleteSelected: () -> Unit,
  onDeselectAll: () -> Unit,
  onToggleTabEdit: () -> Unit,
  onExtrude: () -> Unit,
  onInset: () -> Unit,
  onBevel: () -> Unit,
  onToggleSidePanel: () -> Unit,
  onToggleTimeline: () -> Unit,
  onOpenCommandSearch: () -> Unit,
  onOpenRender: () -> Unit,
  onOpenSettings: () -> Unit,
  onOpenAiHub: () -> Unit,
  applyStatusBarPadding: Boolean = true,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(StudioBg)
      .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(if (isDesktopChrome) 38.dp else 44.dp)
        .padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      StudioLogoMark(modifier = Modifier.padding(horizontal = 4.dp).size(20.dp))

      if (isDesktopChrome) {
        DesktopMenuDropdown("File", "menu_file") { close ->
          DropdownMenuItem(text = { Text("Save Project${if (hasUnsavedChanges) "*" else ""}") }, onClick = { close(); onSaveProject() })
          DropdownMenuItem(text = { Text("Save & Recovery…") }, onClick = { close(); onOpenRecovery() })
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Import 3D Model…") }, onClick = { close(); onImportModel() })
          DropdownMenuItem(text = { Text("Import Image as Plane…") }, onClick = { close(); onImportImagePlane() })
          DropdownMenuItem(text = { Text("Import Reference Image…") }, onClick = { close(); onImportRefImage() })
          DropdownMenuItem(text = { Text("Universal 3D I/O…") }, onClick = { close(); onOpenImportExport() })
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Render & Export…") }, onClick = { close(); onOpenRender() })
          DropdownMenuItem(text = { Text("Settings…") }, onClick = { close(); onOpenSettings() })
        }
        DesktopMenuDropdown("Edit", "menu_edit") { close ->
          DropdownMenuItem(text = { Text("Undo  Ctrl+Z") }, enabled = canUndo, onClick = { close(); onUndo() })
          DropdownMenuItem(text = { Text("Redo  Ctrl+Shift+Z") }, enabled = canRedo, onClick = { close(); onRedo() })
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Search Commands…  F3") }, onClick = { close(); onOpenCommandSearch() })
          DropdownMenuItem(text = { Text("Save / Restore Layout…") }, onClick = { close(); onOpenSaveLayout() })
          DropdownMenuItem(text = { Text("Reset Workspace Layout") }, onClick = { close(); onResetLayout() })
        }
        DesktopMenuDropdown("View", "menu_view") { close ->
          DropdownMenuItem(text = { Text("Perspective / Ortho  5") }, onClick = { close(); onToggleProjection() })
          DropdownMenuItem(text = { Text("Camera View  0") }, onClick = { close(); onToggleSceneCamera() })
          DropdownMenuItem(text = { Text("Focus Selected  .") }, onClick = { close(); onFocusSelected() })
          DropdownMenuItem(text = { Text("Reset View") }, onClick = { close(); onResetCamera() })
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Front  1") }, onClick = { close(); onSelectCameraPreset(CameraPreset.FRONT) })
          DropdownMenuItem(text = { Text("Back") }, onClick = { close(); onSelectCameraPreset(CameraPreset.BACK) })
          DropdownMenuItem(text = { Text("Right  3") }, onClick = { close(); onSelectCameraPreset(CameraPreset.RIGHT) })
          DropdownMenuItem(text = { Text("Left") }, onClick = { close(); onSelectCameraPreset(CameraPreset.LEFT) })
          DropdownMenuItem(text = { Text("Top  7") }, onClick = { close(); onSelectCameraPreset(CameraPreset.TOP) })
          DropdownMenuItem(text = { Text("Bottom") }, onClick = { close(); onSelectCameraPreset(CameraPreset.BOTTOM) })
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Toggle Side Panel  N") }, onClick = { close(); onToggleSidePanel() })
          DropdownMenuItem(text = { Text("Toggle Timeline") }, onClick = { close(); onToggleTimeline() })
        }
        DesktopMenuDropdown("Add", "menu_add") { close ->
          PrimitiveKind.entries.forEach { kind ->
            DropdownMenuItem(
              text = { Text(kind.name.lowercase().replaceFirstChar { it.uppercase() }) },
              onClick = { close(); onAddPrimitive(kind) },
            )
          }
          HorizontalDivider()
          DropdownMenuItem(text = { Text("Image as Plane…") }, onClick = { close(); onImportImagePlane() })
          DropdownMenuItem(text = { Text("Reference Image…") }, onClick = { close(); onImportRefImage() })
        }
        DesktopMenuDropdown("Object", "menu_object") { close ->
          DropdownMenuItem(text = { Text("Toggle Object/Edit  Tab") }, onClick = { close(); onToggleTabEdit() })
          DropdownMenuItem(text = { Text("Duplicate") }, onClick = { close(); onDuplicateSelected() })
          DropdownMenuItem(text = { Text("Deselect All") }, onClick = { close(); onDeselectAll() })
          DropdownMenuItem(text = { Text("Delete  X") }, onClick = { close(); onDeleteSelected() })
        }
        DesktopMenuDropdown("Mesh", "menu_mesh") { close ->
          DropdownMenuItem(text = { Text("Extrude Faces") }, onClick = { close(); onExtrude() })
          DropdownMenuItem(text = { Text("Inset Faces") }, onClick = { close(); onInset() })
          DropdownMenuItem(text = { Text("Bevel Faces") }, onClick = { close(); onBevel() })
        }
      }

      // Horizontal 10-Workspace Selector Strip
      Row(
        modifier = Modifier
          .weight(1f)
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        WorkspaceType.entries.forEach { ws ->
          val active = ws == activeWorkspace
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(5.dp))
              .background(if (active) StudioOrangeDim else Color.Transparent)
              .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) StudioOrange.copy(alpha = 0.7f) else Color.Transparent,
                shape = RoundedCornerShape(5.dp),
              )
              .clickable { onSelectWorkspace(ws) }
              .padding(horizontal = 7.dp, vertical = 4.dp)
              .testTag("workspace_tab_${ws.name.lowercase()}"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = if (isDesktopChrome) ws.label else ws.shortLabel,
              fontSize = 11.sp,
              fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
              color = if (active) StudioOrange else StudioTextSecondary,
              maxLines = 1,
            )
          }
        }
      }

      // Right compact actions: Save, Undo, Redo, Layout Preset, Search, Settings
      IconButton(onClick = onSaveProject, modifier = Modifier.testTag("desktop_save_button")) {
        Icon(
          Icons.Rounded.Save,
          contentDescription = "Save Project",
          tint = if (hasUnsavedChanges) StudioGold else StudioTextSecondary,
          modifier = Modifier.size(16.dp),
        )
      }
      IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.testTag("desktop_undo_button")) {
        Icon(
          Icons.AutoMirrored.Rounded.Undo,
          contentDescription = "Undo",
          tint = if (canUndo) StudioTextPrimary else StudioTextMuted.copy(alpha = 0.4f),
          modifier = Modifier.size(16.dp),
        )
      }
      IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.testTag("desktop_redo_button")) {
        Icon(
          Icons.AutoMirrored.Rounded.Redo,
          contentDescription = "Redo",
          tint = if (canRedo) StudioTextPrimary else StudioTextMuted.copy(alpha = 0.4f),
          modifier = Modifier.size(16.dp),
        )
      }
      IconButton(onClick = onOpenSaveLayout, modifier = Modifier.testTag("desktop_layout_preset_button")) {
        Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save/Restore Layout", tint = StudioCyan, modifier = Modifier.size(16.dp))
      }
      if (isDesktopChrome) {
        IconButton(onClick = onOpenCommandSearch, modifier = Modifier.testTag("desktop_search_button")) {
          Icon(Icons.Rounded.Search, contentDescription = "Command Search (F3)", tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("desktop_settings_button")) {
          Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
        }
      }
    }
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))
  }
}

@Composable
private fun DesktopMenuDropdown(
  label: String,
  tag: String,
  content: @Composable (close: () -> Unit) -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  Box {
    Box(
      modifier = Modifier
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(4.dp))
        .clickable { expanded = true }
        .padding(horizontal = 6.dp, vertical = 4.dp)
        .testTag(tag),
      contentAlignment = Alignment.Center,
    ) {
      Text(label, fontSize = 11.sp, color = StudioTextPrimary, maxLines = 1)
    }
    DropdownMenu(
      expanded = expanded,
      onDismissRequest = { expanded = false },
      modifier = Modifier.background(StudioPanelSolid),
    ) {
      content { expanded = false }
    }
  }
}

/**
 * Compact Blender-style 3D Viewport Header Strip:
 * View Presets, Persp/Ortho, Solid/Mat/Wire/Rendered, Overlays popover, Snap mode, Global/Local, Box Select.
 */
@Composable
fun ViewportHeaderStrip(
  settings: ViewportSettings,
  selectionMode: SelectionMode,
  isBoxSelectActive: Boolean,
  onSelectMode: (SelectionMode) -> Unit,
  onSelectPreset: (CameraPreset) -> Unit,
  onToggleProjection: () -> Unit,
  onToggleSceneCamera: () -> Unit,
  onFocusSelected: () -> Unit,
  onResetCamera: () -> Unit,
  onSetShadingMode: (ShadingMode) -> Unit,
  onSetTransformSpace: (TransformSpace) -> Unit,
  onSetSnapMode: (SnapMode) -> Unit,
  onToggleBoxSelect: () -> Unit,
  onUpdateSettings: ((ViewportSettings) -> ViewportSettings) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showViewMenu by remember { mutableStateOf(false) }
  var showOverlayMenu by remember { mutableStateOf(false) }
  var showSnapMenu by remember { mutableStateOf(false) }

  Row(
    modifier = modifier
      .fillMaxWidth()
      .background(StudioPanel.copy(alpha = 0.88f))
      .horizontalScroll(rememberScrollState())
      .padding(horizontal = 4.dp, vertical = 1.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    // Object / Vertex / Edge / Face quick pill
    SelectionMode.entries.forEach { m ->
      val sel = m == selectionMode
      TinyHeaderChip(
        label = when (m) {
          SelectionMode.OBJECT -> "Obj"
          SelectionMode.VERTEX -> "V"
          SelectionMode.EDGE -> "E"
          SelectionMode.FACE -> "F"
        },
        selected = sel,
        tag = "vp_mode_${m.name.lowercase()}",
      ) { onSelectMode(m) }
    }

    TinyDivider()

    // View dropdown (Persp/Ortho, Front/Back/Left/Right/Top/Bottom/Camera/Focus/Reset)
    Box {
      TinyHeaderChip(
        label = if (settings.useSceneCamera) "Cam" else settings.viewportProjection.label,
        selected = settings.viewportProjection == ViewportProjectionMode.ORTHOGRAPHIC || settings.useSceneCamera,
        tag = "vp_view_menu_btn",
      ) { showViewMenu = true }
      DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }, modifier = Modifier.background(StudioPanelSolid)) {
        DropdownMenuItem(text = { Text("Persp / Ortho (5)") }, onClick = { showViewMenu = false; onToggleProjection() })
        DropdownMenuItem(text = { Text("Camera View (0)") }, onClick = { showViewMenu = false; onToggleSceneCamera() })
        DropdownMenuItem(text = { Text("Focus Selected (.)") }, onClick = { showViewMenu = false; onFocusSelected() })
        DropdownMenuItem(text = { Text("Reset View") }, onClick = { showViewMenu = false; onResetCamera() })
        HorizontalDivider()
        listOf(
          CameraPreset.PERSPECTIVE to "Perspective",
          CameraPreset.FRONT to "Front (1)",
          CameraPreset.BACK to "Back",
          CameraPreset.LEFT to "Left",
          CameraPreset.RIGHT to "Right (3)",
          CameraPreset.TOP to "Top (7)",
          CameraPreset.BOTTOM to "Bottom",
        ).forEach { (preset, title) ->
          DropdownMenuItem(text = { Text(title) }, onClick = { showViewMenu = false; onSelectPreset(preset) })
        }
      }
    }

    // Transform Space toggle: Global / Local
    TinyHeaderChip(
      label = settings.transformSpace.label,
      selected = settings.transformSpace == TransformSpace.LOCAL,
      tag = "vp_transform_space_btn",
    ) {
      onSetTransformSpace(if (settings.transformSpace == TransformSpace.GLOBAL) TransformSpace.LOCAL else TransformSpace.GLOBAL)
    }

    // Box Select toggle
    TinyHeaderChip(
      label = "Box",
      selected = isBoxSelectActive,
      tag = "vp_box_select_btn",
      accent = StudioCyan,
    ) { onToggleBoxSelect() }

    // Snap Mode dropdown
    Box {
      TinyHeaderChip(
        label = "Snap:${settings.snapMode.label}",
        selected = settings.snapMode != SnapMode.OFF,
        tag = "vp_snap_btn",
        accent = StudioCyan,
      ) { showSnapMenu = true }
      DropdownMenu(expanded = showSnapMenu, onDismissRequest = { showSnapMenu = false }, modifier = Modifier.background(StudioPanelSolid)) {
        SnapMode.entries.forEach { sm ->
          DropdownMenuItem(
            text = { Text(if (sm == settings.snapMode) "✓ ${sm.label}" else sm.label) },
            onClick = { showSnapMenu = false; onSetSnapMode(sm) },
          )
        }
      }
    }

    // Overlays dropdown
    Box {
      TinyHeaderChip(label = "Overlays", selected = false, tag = "vp_overlays_btn") { showOverlayMenu = true }
      DropdownMenu(expanded = showOverlayMenu, onDismissRequest = { showOverlayMenu = false }, modifier = Modifier.background(StudioPanelSolid)) {
        OverlayCheckItem("Grid", settings.showGrid) { onUpdateSettings { s -> s.copy(showGrid = !s.showGrid) } }
        OverlayCheckItem("XYZ Axis", settings.showAxes) { onUpdateSettings { s -> s.copy(showAxes = !s.showAxes) } }
        OverlayCheckItem("Floor Frame", settings.showFloor) { onUpdateSettings { s -> s.copy(showFloor = !s.showFloor) } }
        OverlayCheckItem("3D Cursor", settings.showCursor3D) { onUpdateSettings { s -> s.copy(showCursor3D = !s.showCursor3D) } }
        OverlayCheckItem("Object Origin", settings.showObjectOrigin) { onUpdateSettings { s -> s.copy(showObjectOrigin = !s.showObjectOrigin) } }
        OverlayCheckItem("Selection Outline", settings.showSelectionOutline) { onUpdateSettings { s -> s.copy(showSelectionOutline = !s.showSelectionOutline) } }
        OverlayCheckItem("Camera Guides", settings.showCameraGuides) { onUpdateSettings { s -> s.copy(showCameraGuides = !s.showCameraGuides) } }
        OverlayCheckItem("Light Guides", settings.showLightGuides) { onUpdateSettings { s -> s.copy(showLightGuides = !s.showLightGuides) } }
        OverlayCheckItem("Measurements (Bounds)", settings.showMeasurements) { onUpdateSettings { s -> s.copy(showMeasurements = !s.showMeasurements) } }
      }
    }

    TinyDivider()

    // Display shading modes: Wire | Solid | Mat | Render
    listOf(
      ShadingMode.WIREFRAME to "Wire",
      ShadingMode.SOLID to "Solid",
      ShadingMode.MATERIAL to "Mat",
      ShadingMode.RENDERED to "Rend",
    ).forEach { (mode, lbl) ->
      TinyHeaderChip(
        label = lbl,
        selected = settings.shadingMode == mode,
        tag = "vp_shade_${mode.name.lowercase()}",
      ) { onSetShadingMode(mode) }
    }
  }
}

@Composable
private fun OverlayCheckItem(label: String, checked: Boolean, onToggle: () -> Unit) {
  DropdownMenuItem(
    text = { Text("${if (checked) "✓" else "  "}  $label", fontSize = 12.sp) },
    onClick = onToggle,
  )
}

@Composable
private fun TinyHeaderChip(
  label: String,
  selected: Boolean,
  tag: String,
  accent: Color = StudioOrange,
  onClick: () -> Unit,
) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(4.dp))
      .background(if (selected) accent.copy(alpha = 0.2f) else Color.Transparent)
      .border(if (selected) 1.dp else 0.dp, if (selected) accent.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(4.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 6.dp, vertical = 3.dp)
      .testTag(tag),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = StudioMonoStyle.copy(fontSize = 10.sp), color = if (selected) accent else StudioTextSecondary, maxLines = 1)
  }
}

@Composable
private fun TinyDivider() {
  Box(modifier = Modifier.padding(horizontal = 2.dp).width(1.dp).height(14.dp).background(StudioBorder))
}

data class StudioCommandItem(val title: String, val shortcut: String, val action: () -> Unit)

@Composable
fun CommandSearchDialog(
  commands: List<StudioCommandItem>,
  onDismiss: () -> Unit,
) {
  var query by remember { mutableStateOf("") }
  val filtered = remember(query, commands) {
    val q = query.trim().lowercase()
    if (q.isEmpty()) commands else commands.filter { it.title.lowercase().contains(q) || it.shortcut.lowercase().contains(q) }
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = StudioPanelSolid,
    title = { Text("Command Search (F3)", color = StudioTextPrimary, style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("Type command…") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("command_search_input"),
        )
        Column(modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
          filtered.forEach { cmd ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                  onDismiss()
                  cmd.action()
                }
                .padding(horizontal = 8.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(cmd.title, color = StudioTextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
              if (cmd.shortcut.isNotEmpty()) {
                Text(cmd.shortcut, style = StudioMonoStyle, color = StudioOrange)
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Close", color = StudioTextSecondary) }
    },
  )
}

@Composable
fun SaveRestoreLayoutDialog(
  activeWorkspaceLabel: String,
  savedNames: List<String>,
  onSaveNamed: (String) -> Unit,
  onLoadNamed: (String) -> Unit,
  onDeleteNamed: (String) -> Unit,
  onResetCurrent: () -> Unit,
  onDismiss: () -> Unit,
) {
  var name by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = StudioPanelSolid,
    title = { Text("Workspace Layouts", color = StudioTextPrimary, style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("New Layout Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("layout_name_input"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Surface(
            color = StudioOrangeDim,
            shape = RoundedCornerShape(6.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange),
            modifier = Modifier.clickable { onSaveNamed(name.ifBlank { "${activeWorkspaceLabel} Custom" }) },
          ) {
            Text("Save Layout", color = StudioOrange, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
          }
          Surface(
            color = StudioSurface,
            shape = RoundedCornerShape(6.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
            modifier = Modifier.clickable { onResetCurrent(); onDismiss() },
          ) {
            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = StudioTextSecondary, modifier = Modifier.size(14.dp))
              Spacer(Modifier.width(4.dp))
              Text("Reset $activeWorkspaceLabel", color = StudioTextSecondary, style = MaterialTheme.typography.labelMedium)
            }
          }
        }
        if (savedNames.isNotEmpty()) {
          HorizontalDivider(color = StudioBorder)
          Text("Saved Layouts", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
          Column(modifier = Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            savedNames.forEach { preset ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(6.dp))
                  .background(StudioSurface)
                  .padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  preset,
                  color = StudioTextPrimary,
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f).clickable { onLoadNamed(preset); onDismiss() }.padding(vertical = 8.dp),
                )
                IconButton(onClick = { onDeleteNamed(preset) }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete layout", tint = StudioTextMuted, modifier = Modifier.size(16.dp))
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Done", color = StudioOrange) }
    },
  )
}

@Composable
fun ViewportContextMenuDialog(
  hasSelection: Boolean,
  onAddPrimitive: (PrimitiveKind) -> Unit,
  onDuplicate: () -> Unit,
  onFocus: () -> Unit,
  onToggleTabEdit: () -> Unit,
  onSnapCursorToSelected: () -> Unit,
  onDelete: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = StudioPanelSolid,
    title = { Text("Viewport Context Menu", color = StudioTextPrimary, style = MaterialTheme.typography.titleMedium) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (hasSelection) {
          ContextRow(Icons.Rounded.CenterFocusStrong, "Focus Selected") { onFocus(); onDismiss() }
          ContextRow(Icons.Rounded.Tune, "Toggle Object / Edit Mode (Tab)") { onToggleTabEdit(); onDismiss() }
          ContextRow(Icons.Rounded.Layers, "Duplicate Selected") { onDuplicate(); onDismiss() }
          ContextRow(Icons.Rounded.SelectAll, "Snap 3D Cursor to Selected") { onSnapCursorToSelected(); onDismiss() }
          ContextRow(Icons.Rounded.DeleteOutline, "Delete Selected (X)") { onDelete(); onDismiss() }
          HorizontalDivider(color = StudioBorder)
        }
        Text("Add Mesh", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted, modifier = Modifier.padding(top = 4.dp))
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PrimitiveKind.entries.forEach { kind ->
            TinyHeaderChip(kind.name.lowercase().replaceFirstChar { it.uppercase() }, false, "ctx_add_${kind.name.lowercase()}") {
              onAddPrimitive(kind)
              onDismiss()
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = StudioTextSecondary) } },
  )
}

@Composable
private fun ContextRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(6.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(10.dp))
    Text(label, color = StudioTextPrimary, style = MaterialTheme.typography.bodySmall)
  }
}

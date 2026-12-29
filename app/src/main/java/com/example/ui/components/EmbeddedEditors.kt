package com.example.ui.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.pointerInput
import com.example.engine.modeling.MirrorAxis
import com.example.engine.modeling.ModifierKind
import com.example.engine.modeling.StackModifierKind
import com.example.engine.modeling.UvEditorEngine
import com.example.engine.modeling.UvProjectionKind
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneCollection
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.workspace.PropertiesSubTab
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.viewmodel.StudioUiState
import com.example.ui.viewmodel.StudioViewModel

/**
 * Step 26 — Professional Outliner Editor with Search, Expand/Collapse Tree,
 * Nested Collections, Hide/Lock/Hide-from-Render, Multi-Select, Rename, Duplicate, Delete.
 */
@Composable
fun EmbeddedOutlinerEditor(
  state: StudioUiState,
  viewModel: StudioViewModel,
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  var collapsedParents by remember { mutableStateOf(setOf<String>()) }
  var renameTarget by remember { mutableStateOf<SceneObject?>(null) }

  val collections = state.activeSceneSlot?.collections ?: emptyList()
  val allObjects = state.sceneData.objects
  val childrenMap = remember(allObjects) { allObjects.groupBy { it.parentId } }

  val flatRows = remember(allObjects, searchQuery, collapsedParents) {
    val q = searchQuery.trim().lowercase()
    val out = mutableListOf<Pair<SceneObject, Int>>()
    val visited = mutableSetOf<String>()
    fun visit(obj: SceneObject, depth: Int) {
      if (!visited.add(obj.id)) return
      if (q.isEmpty() || obj.name.lowercase().contains(q) || obj.type.name.lowercase().contains(q)) {
        out.add(obj to depth)
      }
      if (q.isNotEmpty() || obj.id !in collapsedParents) {
        childrenMap[obj.id]?.forEach { child -> visit(child, depth + 1) }
      }
    }
    allObjects.filter { it.parentId == null || state.sceneData.findObject(it.parentId) == null }.forEach { visit(it, 0) }
    out
  }

  Column(modifier = modifier.fillMaxSize().background(StudioPanel).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search scene…", fontSize = 11.sp) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(14.dp)) },
        singleLine = true,
        modifier = Modifier.weight(1f).testTag("outliner_search_input"),
      )
      IconButton(onClick = { viewModel.createNestedCollection(null) }, modifier = Modifier.testTag("outliner_add_collection_btn")) {
        Icon(Icons.Rounded.FolderOpen, contentDescription = "New Collection", tint = StudioOrange, modifier = Modifier.size(16.dp))
      }
    }

    // Nested Collection Tree Strip
    if (collections.isNotEmpty()) {
      NestedCollectionsBar(
        collections = collections,
        selectedObjectId = state.selectedObjectId,
        onToggleExpand = { viewModel.toggleCollectionExpanded(it) },
        onToggleVis = { viewModel.toggleCollectionVisibility(it) },
        onToggleLock = { viewModel.toggleCollectionLock(it) },
        onAddNested = { viewModel.createNestedCollection(it) },
        onAssign = { oid, cid -> viewModel.assignObjectToCollection(oid, cid) },
      )
    }

    LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      items(flatRows, key = { it.first.id }) { (obj, depth) ->
        val isSel = obj.id == state.selectedObjectId || obj.id in state.selectedObjectIds
        val hasKids = !childrenMap[obj.id].isNullOrEmpty()
        val isCollapsed = obj.id in collapsedParents
        val icon = when (obj.type) {
          ObjectType.MESH -> Icons.Rounded.ViewInAr
          ObjectType.CAMERA -> Icons.Rounded.Videocam
          ObjectType.LIGHT -> Icons.Rounded.LightMode
          ObjectType.IMPORTED_ROOT -> Icons.Rounded.FolderOpen
          else -> Icons.Rounded.ViewInAr
        }
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(if (isSel) StudioOrangeDim else StudioSurface.copy(alpha = 0.65f))
            .clickable { viewModel.selectObject(obj.id) }
            .padding(start = (4 + depth * 12).dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (hasKids) {
            IconButton(onClick = { collapsedParents = if (isCollapsed) collapsedParents - obj.id else collapsedParents + obj.id }) {
              Icon(
                if (isCollapsed) Icons.Rounded.ChevronRight else Icons.Rounded.ExpandMore,
                contentDescription = "Expand/Collapse",
                tint = StudioTextSecondary,
                modifier = Modifier.size(14.dp),
              )
            }
          } else {
            Spacer(Modifier.width(8.dp))
          }
          Icon(icon, contentDescription = null, tint = if (isSel) StudioOrange else StudioTextSecondary, modifier = Modifier.size(13.dp))
          Spacer(Modifier.width(5.dp))
          Text(
            obj.name,
            fontSize = 11.sp,
            color = if (obj.visible) StudioTextPrimary else StudioTextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          IconButton(onClick = { renameTarget = obj }) {
            Icon(Icons.Rounded.Edit, contentDescription = "Rename", tint = StudioTextMuted, modifier = Modifier.size(13.dp))
          }
          IconButton(onClick = { viewModel.toggleObjectHideFromRender(obj.id) }) {
            Icon(
              Icons.Rounded.CameraAlt,
              contentDescription = "Toggle Render Visibility",
              tint = if (obj.hideFromRender) StudioTextMuted.copy(alpha = 0.35f) else StudioCyan,
              modifier = Modifier.size(13.dp),
            )
          }
          IconButton(onClick = { viewModel.toggleObjectLock(obj.id) }) {
            Icon(
              if (obj.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
              contentDescription = "Toggle Lock",
              tint = if (obj.locked) StudioOrange else StudioTextMuted.copy(alpha = 0.45f),
              modifier = Modifier.size(13.dp),
            )
          }
          IconButton(onClick = { viewModel.toggleObjectVisibility(obj.id) }) {
            Icon(
              if (obj.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
              contentDescription = "Toggle Visibility",
              tint = if (obj.visible) StudioTextSecondary else StudioTextMuted.copy(alpha = 0.45f),
              modifier = Modifier.size(13.dp),
            )
          }
        }
      }
    }

    state.selectedObjectId?.let { selId ->
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        CompactActionButton(Icons.Rounded.ContentCopy, "Dup", { viewModel.duplicateObject(selId) }, "emb_out_dup", Modifier.weight(1f))
        CompactActionButton(Icons.Rounded.DeleteOutline, "Del", { viewModel.deleteSelectedObjectShortcut() }, "emb_out_del", Modifier.weight(1f), isDanger = true)
      }
    }
  }

  renameTarget?.let { obj ->
    RenameTextDialog(
      title = "Rename Object",
      initialValue = obj.name,
      onDismiss = { renameTarget = null },
      onConfirm = { newName -> viewModel.renameObject(obj.id, newName); renameTarget = null },
    )
  }
}

@Composable
private fun NestedCollectionsBar(
  collections: List<SceneCollection>,
  selectedObjectId: String?,
  onToggleExpand: (String) -> Unit,
  onToggleVis: (String) -> Unit,
  onToggleLock: (String) -> Unit,
  onAddNested: (String) -> Unit,
  onAssign: (String, String) -> Unit,
) {
  val roots = collections.filter { it.parentCollectionId == null || collections.none { p -> p.id == it.parentCollectionId } }
  Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    fun renderChain(col: SceneCollection, depth: Int): List<Pair<SceneCollection, Int>> {
      val list = mutableListOf(col to depth)
      if (col.expanded) {
        collections.filter { it.parentCollectionId == col.id }.forEach { child ->
          list.addAll(renderChain(child, depth + 1))
        }
      }
      return list
    }
    val ordered = roots.flatMap { renderChain(it, 0) }
    ordered.forEach { (col, depth) ->
      Row(
        modifier = Modifier
          .clip(RoundedCornerShape(5.dp))
          .background(StudioSurface)
          .border(1.dp, StudioBorder, RoundedCornerShape(5.dp))
          .clickable { if (selectedObjectId != null) onAssign(selectedObjectId, col.id) else onToggleExpand(col.id) }
          .padding(start = (6 + depth * 4).dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("${col.name} (${col.objectIds.size})", fontSize = 10.sp, color = if (col.visible) StudioTextSecondary else StudioTextMuted)
        IconButton(onClick = { onAddNested(col.id) }) {
          Icon(Icons.Rounded.FolderOpen, contentDescription = "Add sub-collection", tint = StudioCyan, modifier = Modifier.size(12.dp))
        }
        IconButton(onClick = { onToggleVis(col.id) }) {
          Icon(if (col.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, contentDescription = "Col Vis", tint = StudioTextMuted, modifier = Modifier.size(12.dp))
        }
        IconButton(onClick = { onToggleLock(col.id) }) {
          Icon(if (col.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, contentDescription = "Col Lock", tint = if (col.locked) StudioOrange else StudioTextMuted, modifier = Modifier.size(12.dp))
        }
      }
    }
  }
}

/**
 * Step 26 — Embedded Properties Editor: Object, Material, REAL Modifiers, Scene/Render & Image Plane.
 */
@Composable
fun EmbeddedPropertiesEditor(
  state: StudioUiState,
  viewModel: StudioViewModel,
  onImportBaseTex: () -> Unit,
  onImportNormalTex: () -> Unit,
  onImportImagePlane: () -> Unit,
  onImportRefImage: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  val subTab = state.activeWorkspaceConfig.propertiesSubTab
  val obj = state.selectedObject

  Column(modifier = modifier.fillMaxSize().background(StudioPanel)) {
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      PropertiesSubTab.entries.forEach { tab ->
        val sel = tab == subTab
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(4.dp))
            .background(if (sel) StudioOrangeDim else Color.Transparent)
            .clickable { viewModel.setWorkspacePropertiesSubTab(tab) }
            .padding(horizontal = 7.dp, vertical = 4.dp)
            .testTag("props_subtab_${tab.name.lowercase()}"),
          contentAlignment = Alignment.Center,
        ) {
          Text(tab.label, fontSize = 10.sp, color = if (sel) StudioOrange else StudioTextSecondary)
        }
      }
    }
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      when (subTab) {
        PropertiesSubTab.TRANSFORM, PropertiesSubTab.OBJECT, PropertiesSubTab.VISIBILITY -> {
          if (obj == null) {
            Text("No object selected", color = StudioTextMuted, style = MaterialTheme.typography.bodySmall)
          } else {
            val t = obj.transform
            Text("${obj.name} (${obj.type.name})", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
            PropInfoRow("Parent", obj.parentId?.let { state.sceneData.findObject(it)?.name } ?: "None")
            PropInfoRow("Vertices / Tris", "${obj.vertexCount} / ${obj.triangleCount}")
            val b = remember(state.sceneData, obj.id) { state.sceneData.worldBounds(obj.id) }
            if (b.isValid) PropInfoRow("Dimensions", "${fmt2(b.size.x)} × ${fmt2(b.size.y)} × ${fmt2(b.size.z)}")
            PropVecRow("Location", t.position.x, t.position.y, t.position.z, -10f, 10f) { x, y, z ->
              viewModel.updateObjectTransform(obj.id, t.copy(position = com.example.engine.math.Vec3(x, y, z)))
            }
            PropVecRow("Rotation (°)", t.rotationDeg.x, t.rotationDeg.y, t.rotationDeg.z, -180f, 180f) { x, y, z ->
              viewModel.updateObjectTransform(obj.id, t.copy(rotationDeg = com.example.engine.math.Vec3(x, y, z)))
            }
            PropVecRow("Scale", t.scale.x, t.scale.y, t.scale.z, 0.1f, 5f) { x, y, z ->
              viewModel.updateObjectTransform(obj.id, t.copy(scale = com.example.engine.math.Vec3(x, y, z)))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              TinyPillBtn(if (obj.visible) "Viewport: Shown" else "Viewport: Hidden", obj.visible) { viewModel.toggleObjectVisibility(obj.id) }
              TinyPillBtn(if (obj.hideFromRender) "Render: Hidden" else "Render: Shown", !obj.hideFromRender) { viewModel.toggleObjectHideFromRender(obj.id) }
            }
          }
        }
        PropertiesSubTab.MATERIAL -> {
          MaterialEditorTab(
            sceneData = state.sceneData,
            activeMaterial = state.activeMaterial,
            selectedObject = obj,
            onSelectMaterial = { viewModel.selectActiveMaterial(it) },
            onCreateMaterial = { viewModel.createNewMaterial() },
            onAssignMaterial = { viewModel.assignMaterialToSelected(it) },
            onUpdateMaterial = { c, m, r, o, n, u -> viewModel.updateMaterialProperties(baseColor = c, metallic = m, roughness = r, opacity = o, normalScale = n, recordUndo = u) },
            onImportBaseTexture = onImportBaseTex,
            onImportNormalMap = onImportNormalTex,
            onRemoveTexture = { viewModel.removeTextureFromMaterial(it) },
            onOpenTexturePainter = { viewModel.openTexturePainter() },
          )
        }
        PropertiesSubTab.MODIFIERS -> {
          Text("Non-Destructive Modifier Stack", style = MaterialTheme.typography.labelLarge, color = StudioOrange)
          val stack = state.selectedObject?.id?.let { state.modifierStacks[it] }.orEmpty()
          Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            MirrorAxis.entries.forEach { ax ->
              TinyPillBtn("Axis ${ax.label}", state.pendingModifierAxis == ax) { viewModel.setPendingModifierAxis(ax) }
            }
          }
          // Add any of the 10 non-destructive modifiers
          Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StackModifierKind.entries.forEach { kind ->
              TinyPillBtn("+ ${kind.shortLabel}", false) { viewModel.addStackModifier(kind) }
            }
          }
          if (stack.isEmpty()) {
            Text(
              "No stack modifiers on selected mesh. Add any of the 10 modifiers above — base geometry is preserved until Applied.",
              style = MaterialTheme.typography.labelSmall,
              color = StudioTextMuted,
            )
          } else {
            stack.forEachIndexed { idx, entry ->
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = StudioSurface,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (entry.enabled) StudioOrange.copy(alpha = 0.5f) else StudioBorder),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  Text("${idx + 1}. ${entry.kind.label}", fontSize = 10.sp, color = if (entry.enabled) StudioTextPrimary else StudioTextMuted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                  TinyPillBtn(if (entry.enabled) "ON" else "OFF", entry.enabled) { viewModel.toggleStackModifier(entry.id) }
                  TinyPillBtn("↑", false) { viewModel.moveStackModifier(idx, idx - 1) }
                  TinyPillBtn("↓", false) { viewModel.moveStackModifier(idx, idx + 1) }
                  TinyPillBtn("Apply", false) { viewModel.applyStackModifierPermanently(entry.id) }
                  TinyPillBtn("✕", false) { viewModel.removeStackModifier(entry.id) }
                }
              }
            }
          }
          if (state.modifierWarnings.isNotEmpty()) {
            Text(state.modifierWarnings.joinToString(" • "), style = StudioMonoStyle, color = StudioGold)
          }
          Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))
          Text("Modeling & Cleanup Tools", style = MaterialTheme.typography.labelLarge, color = StudioCyan)
          Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TinyPillBtn("Loop Cut", false) { viewModel.runLoopCut() }
            TinyPillBtn("Extrude Reg", false) { viewModel.runExtrudeRegion() }
            TinyPillBtn("Spin 8x", false) { viewModel.runSpinTool() }
            TinyPillBtn("Linked Dup", false) { viewModel.linkedDuplicateSelected() }
            TinyPillBtn("Cleanup", false) { viewModel.runMeshCleanup() }
            TinyPillBtn("Merge Dist", false) { viewModel.runMergeByDistance() }
            TinyPillBtn("Recalc Norm", false) { viewModel.runRecalculateNormals() }
            TinyPillBtn("Flip Norm", false) { viewModel.runFlipNormals() }
            TinyPillBtn("Validate", false) { viewModel.runValidateSelectedMesh() }
          }
          Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))
          Text("Quick Bake Modifiers", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
          ModifierKind.entries.chunked(2).forEach { pair ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              pair.forEach { kind ->
                Button(
                  onClick = { viewModel.applyModifier(kind) },
                  enabled = obj?.type == ObjectType.MESH,
                  modifier = Modifier.weight(1f).height(34.dp).testTag("modifier_apply_${kind.name.lowercase()}"),
                  colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
                  shape = RoundedCornerShape(6.dp),
                ) {
                  Text(kind.shortLabel, fontSize = 10.sp)
                }
              }
            }
          }
        }
        PropertiesSubTab.IMAGE -> {
          Text("Image Plane & Reference Controls", style = MaterialTheme.typography.labelLarge, color = StudioCyan)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = onImportImagePlane, modifier = Modifier.weight(1f).height(36.dp), shape = RoundedCornerShape(6.dp)) {
              Text("Img Plane", fontSize = 11.sp)
            }
            Button(onClick = onImportRefImage, modifier = Modifier.weight(1f).height(36.dp), shape = RoundedCornerShape(6.dp)) {
              Text("Ref Image", fontSize = 11.sp)
            }
          }
          val ip = obj?.imagePlaneSettings
          if (ip != null) {
            PropInfoRow("Mode", ip.mode.label)
            PropInfoRow("Source", ip.sourceName)
            PropInfoRow("Size", "${ip.originalWidth}×${ip.originalHeight}")
            Text("Opacity: ${(ip.opacity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
            Slider(
              value = ip.opacity,
              onValueChange = { viewModel.updateSelectedImagePlaneOpacity(it) },
              valueRange = 0.05f..1.0f,
              colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
            )
            CompactActionButton(Icons.Rounded.DeleteOutline, "Remove Image", { viewModel.deleteSelectedObjectShortcut() }, "img_plane_remove", isDanger = true)
          } else {
            Text("Import JPG/PNG/WEBP/BMP/GIF/TIFF as an aspect-ratio plane or viewport reference.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
          }
        }
        PropertiesSubTab.RENDER -> {
          Text("Scene, World & Render Settings", style = MaterialTheme.typography.labelLarge, color = StudioOrange)
          PropInfoRow("HDRI Environment", state.settings.hdriEnvironment.label)
          PropInfoRow("Shadow Quality", state.settings.shadowQuality.label)
          Text("Exposure: ${fmt2(state.settings.exposure)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
          Slider(
            value = state.settings.exposure,
            onValueChange = { v -> viewModel.updateSettings { it.copy(exposure = v) } },
            valueRange = 0.3f..2.5f,
          )
          Text("Ambient Strength: ${fmt2(state.settings.ambientStrength)}", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
          Slider(
            value = state.settings.ambientStrength,
            onValueChange = { v -> viewModel.updateSettings { it.copy(ambientStrength = v) } },
            valueRange = 0.0f..1.5f,
          )
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TinyPillBtn("Shadows", state.settings.shadowsEnabled) { viewModel.updateSettings { it.copy(shadowsEnabled = !it.shadowsEnabled) } }
            TinyPillBtn("AO", state.settings.aoEnabled) { viewModel.updateSettings { it.copy(aoEnabled = !it.aoEnabled) } }
          }
          Button(onClick = { viewModel.openRenderExportSheet(context) }, modifier = Modifier.fillMaxWidth().height(36.dp), shape = RoundedCornerShape(6.dp)) {
            Icon(Icons.Rounded.MovieCreation, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("Open Render & Export", fontSize = 11.sp)
          }
        }
      }
    }
  }
}

/**
 * Step 27 — Live UV Editor plotting actual mesh UV coordinates & mutating real mesh UVs.
 */
@Composable
fun EmbeddedUvEditor(
  state: StudioUiState,
  viewModel: StudioViewModel,
  modifier: Modifier = Modifier,
) {
  val prim = state.selectedObject?.primitives?.firstOrNull()
  var showChecker by remember { mutableStateOf(true) }
  var showOverlaps by remember { mutableStateOf(false) }
  var zoom by remember { mutableFloatStateOf(1f) }
  var panX by remember { mutableFloatStateOf(0f) }
  var panY by remember { mutableFloatStateOf(0f) }
  val checkerBmp = remember { UvEditorEngine.createCheckerBitmap(256, 8) }
  val overlapTris = remember(prim?.id, prim?.uvs, showOverlaps) {
    if (showOverlaps && prim != null && prim.uvs != null) UvEditorEngine.detectUvOverlaps(prim, prim.uvs) else emptySet()
  }
  val uvMapNames = state.selectedObject?.id?.let { state.uvMapSets[it]?.maps?.keys?.toList() }.orEmpty().ifEmpty { listOf("UVMap") }
  val activeUvMap = state.selectedObject?.id?.let { state.uvMapSets[it]?.activeMap } ?: "UVMap"

  Column(modifier = modifier.fillMaxSize().background(StudioPanel).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    // Projections & Unwrap Strip
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      UvProjectionKind.entries.forEach { proj ->
        TinyPillBtn(proj.label, false) { viewModel.projectSelectedUvs(proj) }
      }
      TinyPillBtn("Pack", false) { viewModel.packSelectedUvs() }
      TinyPillBtn("Stitch", false) { viewModel.stitchSelectedUvs() }
      TinyPillBtn("Rot 90°", false) { viewModel.transformSelectedUvs("ROTATE_90") }
      TinyPillBtn("Flip U", false) { viewModel.transformSelectedUvs("FLIP_U") }
      TinyPillBtn("Flip V", false) { viewModel.transformSelectedUvs("FLIP_V") }
      TinyPillBtn("Scale+", false) { viewModel.transformSelectedUvs("SCALE_UP") }
      TinyPillBtn("Scale−", false) { viewModel.transformSelectedUvs("SCALE_DOWN") }
    }
    // Display & Multi-UV Maps Strip
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
      TinyPillBtn("Checker", showChecker) { showChecker = !showChecker }
      TinyPillBtn(if (showOverlaps) "Overlaps (${overlapTris.size})" else "Overlaps", showOverlaps) { showOverlaps = !showOverlaps }
      TinyPillBtn("Reset View", false) { zoom = 1f; panX = 0f; panY = 0f }
      uvMapNames.forEach { name ->
        TinyPillBtn(name, name == activeUvMap) { viewModel.switchUvMap(name) }
      }
      TinyPillBtn("+ UV Map", false) { viewModel.createUvMap() }
    }
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .clip(RoundedCornerShape(6.dp))
        .background(Color(0xFF14161A))
        .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
        .pointerInput(Unit) {
          detectTransformGestures { _, pan, gestureZoom, _ ->
            zoom = (zoom * gestureZoom).coerceIn(0.6f, 5.0f)
            panX += pan.x
            panY += pan.y
          }
        },
    ) {
      if (prim == null || prim.uvs == null || prim.uvs.isEmpty()) {
        Text("Select a mesh with UVs", color = StudioTextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.align(Alignment.Center))
      } else {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
          val w = size.width; val h = size.height
          if (w <= 0f || h <= 0f) return@Canvas
          fun toScreen(u: Float, v: Float): Offset = Offset(
            panX + (u.coerceIn(-4f, 5f) * w) * zoom + (w * (1f - zoom) * 0.5f),
            panY + ((1f - v.coerceIn(-4f, 5f)) * h) * zoom + (h * (1f - zoom) * 0.5f),
          )
          // Checker preview background in [0,1]x[0,1]
          if (showChecker && !checkerBmp.isRecycled) {
            val tl = toScreen(0f, 1f)
            val br = toScreen(1f, 0f)
            val dstW = (br.x - tl.x).toInt().coerceAtLeast(1)
            val dstH = (br.y - tl.y).toInt().coerceAtLeast(1)
            drawImage(
              image = checkerBmp.asImageBitmap(),
              dstOffset = androidx.compose.ui.unit.IntOffset(tl.x.toInt(), tl.y.toInt()),
              dstSize = androidx.compose.ui.unit.IntSize(dstW, dstH),
              alpha = 0.28f,
            )
          }
          // Draw unit UV grid
          for (i in 0..4) {
            val f = i / 4f
            drawLine(StudioBorder.copy(alpha = 0.45f), toScreen(f, 0f), toScreen(f, 1f), 1f)
            drawLine(StudioBorder.copy(alpha = 0.45f), toScreen(0f, f), toScreen(1f, f), 1f)
          }
          val uvs = prim.uvs
          val idxs = prim.indices
          val vCount = minOf(prim.vertexCount, uvs.size / 2)
          var t = 0
          val maxTris = minOf(idxs.size / 3, 2500)
          while (t < maxTris) {
            val b = t * 3
            val i0 = idxs[b]; val i1 = idxs[b + 1]; val i2 = idxs[b + 2]
            if (i0 in 0 until vCount && i1 in 0 until vCount && i2 in 0 until vCount) {
              val raw = floatArrayOf(
                uvs[i0 * 2], uvs[i0 * 2 + 1],
                uvs[i1 * 2], uvs[i1 * 2 + 1],
                uvs[i2 * 2], uvs[i2 * 2 + 1],
              )
              if (raw.all { it.isFinite() }) {
                val p0 = toScreen(raw[0], raw[1])
                val p1 = toScreen(raw[2], raw[3])
                val p2 = toScreen(raw[4], raw[5])
                val col = if (t in overlapTris) Color(0xFFFF4D4F) else StudioOrange.copy(alpha = 0.78f)
                drawLine(col, p0, p1, 1.1f)
                drawLine(col, p1, p2, 1.1f)
                drawLine(col, p2, p0, 1.1f)
              }
            }
            t++
          }
        }
      }
    }
  }
}

/**
 * Step 27 — Live Image Editor displaying active texture, selected image plane, or rendered output.
 */
@Composable
fun EmbeddedImageEditor(
  state: StudioUiState,
  onImportImagePlane: () -> Unit,
  onImportRefImage: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val activeTexBmp = state.activeMaterial?.baseColorTextureId?.let { state.sceneData.textures[it]?.bitmap }
  val displayBmp = state.compPreviewBitmap ?: state.renderedBitmap ?: activeTexBmp
  Column(modifier = modifier.fillMaxSize().background(StudioPanel).padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      TinyPillBtn("Import Plane", false, onImportImagePlane)
      TinyPillBtn("Import Ref", false, onImportRefImage)
    }
    Box(
      modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(0xFF14161A)).border(1.dp, StudioBorder, RoundedCornerShape(6.dp)),
      contentAlignment = Alignment.Center,
    ) {
      if (displayBmp != null && !displayBmp.isRecycled) {
        Image(bitmap = displayBmp.asImageBitmap(), contentDescription = "Active Image", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
      } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Icon(Icons.Rounded.Image, contentDescription = null, tint = StudioTextMuted, modifier = Modifier.size(28.dp))
          Text("No image / render yet", color = StudioTextMuted, style = MaterialTheme.typography.bodySmall)
        }
      }
    }
  }
}

/**
 * Step 27 — Live Graph Editor plotting real AnimationClip keyframe curves.
 */
@Composable
fun EmbeddedGraphEditor(
  state: StudioUiState,
  viewModel: StudioViewModel,
  modifier: Modifier = Modifier,
) {
  val clip = state.activeClip
  val tracks = remember(clip, state.selectedObjectId) {
    if (clip == null) emptyList()
    else {
      val selTracks = clip.tracks.filter { it.targetObjectId == state.selectedObjectId }
      if (selTracks.isNotEmpty()) selTracks else clip.tracks.take(3)
    }
  }
  Column(modifier = modifier.fillMaxSize().background(StudioPanel).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
      Text(clip?.name ?: "No Animation Clip", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      TinyPillBtn("+ Keyframe", false) { viewModel.addOrUpdateKeyframe() }
    }
    Box(
      modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Color(0xFF14161A)).border(1.dp, StudioBorder, RoundedCornerShape(6.dp)),
    ) {
      Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        val w = size.width; val h = size.height
        val duration = (clip?.durationSec ?: 1f).coerceAtLeast(0.01f)
        // Grid
        for (i in 0..4) {
          val y = h * (i / 4f)
          drawLine(StudioBorder.copy(alpha = 0.35f), Offset(0f, y), Offset(w, y), 1f)
        }
        // Playhead
        val curT = (state.currentFrame / state.timelineFps.coerceAtLeast(1).toFloat()) / duration
        drawLine(StudioOrange, Offset(curT.coerceIn(0f, 1f) * w, 0f), Offset(curT.coerceIn(0f, 1f) * w, h), 2f)

        tracks.forEachIndexed { idx, tr ->
          val col = when (tr.path) {
            AnimationPath.TRANSLATION -> AxisRed
            AnimationPath.ROTATION -> AxisGreen
            AnimationPath.SCALE -> AxisBlue
          }
          if (tr.times.isEmpty()) return@forEachIndexed
          val stride = if (tr.path == AnimationPath.ROTATION) 4 else 3
          val path = Path()
          var minV = Float.MAX_VALUE; var maxV = -Float.MAX_VALUE
          for (k in tr.times.indices) {
            val v = tr.values.getOrElse(k * stride) { 0f }
            if (v < minV) minV = v
            if (v > maxV) maxV = v
          }
          val range = (maxV - minV).coerceAtLeast(0.5f)
          for (k in tr.times.indices) {
            val x = (tr.times[k] / duration).coerceIn(0f, 1f) * w
            val v = tr.values.getOrElse(k * stride) { 0f }
            val y = h - ((v - minV) / range) * h * 0.8f - h * 0.1f
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(col, radius = 3.5f, center = Offset(x, y))
          }
          drawPath(path, color = col.copy(alpha = 0.85f), style = Stroke(width = 2f))
        }
      }
    }
  }
}

/**
 * Step 27 — Embedded Shader / Node Editor panel with real material edits + full Node Graph launch.
 */
@Composable
fun EmbeddedShaderOrNodeEditor(
  state: StudioUiState,
  viewModel: StudioViewModel,
  isNodeMode: Boolean,
  modifier: Modifier = Modifier,
) {
  val mat = state.activeMaterial
  Column(modifier = modifier.fillMaxSize().background(StudioPanel).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
      Text(if (isNodeMode) "Node Graph (${state.nodeGraph.nodes.size} nodes)" else "Shader: ${mat?.name ?: "None"}", style = MaterialTheme.typography.labelLarge, color = StudioCyan)
      Button(onClick = { viewModel.openNodeEditor() }, modifier = Modifier.height(32.dp), shape = RoundedCornerShape(6.dp)) {
        Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text("Full Graph", fontSize = 10.sp)
      }
    }
    if (mat != null) {
      Text("Metallic: ${fmt2(mat.metallic)}", fontSize = 11.sp, color = StudioTextSecondary)
      Slider(value = mat.metallic, onValueChange = { viewModel.updateMaterialProperties(metallic = it, recordUndo = false) })
      Text("Roughness: ${fmt2(mat.roughness)}", fontSize = 11.sp, color = StudioTextSecondary)
      Slider(value = mat.roughness, onValueChange = { viewModel.updateMaterialProperties(roughness = it, recordUndo = false) })
      Text("Alpha: ${fmt2(mat.opacity)}", fontSize = 11.sp, color = StudioTextSecondary)
      Slider(value = mat.opacity, onValueChange = { viewModel.updateMaterialProperties(opacity = it, recordUndo = false) }, valueRange = 0.05f..1f)
    }
    Text("Connections: ${state.nodeGraph.connections.size}", style = StudioMonoStyle, color = StudioTextMuted)
  }
}

/**
 * Step 27 — Embedded Video Sequence Editor summary wired directly to live SequenceProject state.
 */
@Composable
fun EmbeddedVideoSequencer(
  state: StudioUiState,
  viewModel: StudioViewModel,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxSize().background(StudioPanel).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
      Text("VSE (${state.sequenceProject.clips.size} clips)", style = MaterialTheme.typography.labelLarge, color = StudioGold)
      Button(onClick = { viewModel.openVideoEditor() }, modifier = Modifier.height(32.dp), shape = RoundedCornerShape(6.dp)) {
        Text("Full VSE", fontSize = 10.sp)
      }
    }
    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      items(state.sequenceProject.clips, key = { it.id }) { clip ->
        Row(
          modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(StudioSurface).clickable { viewModel.selectSeqClip(clip.id) }.padding(horizontal = 8.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(clip.name, fontSize = 11.sp, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text("${clip.trackType.name} • ${fmt2(clip.durationSec)}s", style = StudioMonoStyle, color = StudioTextMuted)
        }
      }
    }
  }
}

@Composable
private fun PropInfoRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, fontSize = 11.sp, color = StudioTextMuted)
    Text(value, style = StudioMonoStyle.copy(fontSize = 10.sp), color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun PropVecRow(label: String, x: Float, y: Float, z: Float, min: Float, max: Float, onChanged: (Float, Float, Float) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Text("$label (${fmt2(x)}, ${fmt2(y)}, ${fmt2(z)})", fontSize = 10.sp, color = StudioTextSecondary)
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text("X", style = StudioMonoStyle, color = AxisRed, modifier = Modifier.width(12.dp))
      Slider(value = x.coerceIn(min, max), onValueChange = { onChanged(it, y, z) }, valueRange = min..max, modifier = Modifier.weight(1f).height(24.dp))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text("Y", style = StudioMonoStyle, color = AxisGreen, modifier = Modifier.width(12.dp))
      Slider(value = y.coerceIn(min, max), onValueChange = { onChanged(x, it, z) }, valueRange = min..max, modifier = Modifier.weight(1f).height(24.dp))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text("Z", style = StudioMonoStyle, color = AxisBlue, modifier = Modifier.width(12.dp))
      Slider(value = z.coerceIn(min, max), onValueChange = { onChanged(x, y, it) }, valueRange = min..max, modifier = Modifier.weight(1f).height(24.dp))
    }
  }
}

@Composable
private fun TinyPillBtn(label: String, active: Boolean, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(5.dp))
      .background(if (active) StudioOrangeDim else StudioSurface)
      .border(1.dp, if (active) StudioOrange.copy(alpha = 0.7f) else StudioBorder, RoundedCornerShape(5.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, fontSize = 10.sp, color = if (active) StudioOrange else StudioTextSecondary, maxLines = 1)
  }
}

private fun fmt2(v: Float): String = String.format("%.2f", v)

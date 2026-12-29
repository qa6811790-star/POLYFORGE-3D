package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.engine.nodes.MathOp
import com.example.engine.nodes.NodeCategory
import com.example.engine.nodes.NodeEvalResult
import com.example.engine.nodes.NodeGraph
import com.example.engine.nodes.NodeType
import com.example.engine.nodes.ShaderNode
import com.example.engine.scene.TextureAsset
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBlue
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
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NodeEditorSheet(
  graph: NodeGraph,
  evalResult: NodeEvalResult?,
  textures: Map<String, TextureAsset>,
  hasSavedGraph: Boolean,
  onDismiss: () -> Unit,
  onAddNode: (NodeType) -> Unit,
  onMoveNode: (String, Float, Float) -> Unit,
  onDeleteNode: (String) -> Unit,
  onDuplicateNode: (String) -> Unit,
  onUpdateNode: (String, (ShaderNode) -> ShaderNode) -> Unit,
  onConnectSockets: (fromNodeId: String, fromSocket: String, toNodeId: String, toSocket: String) -> Unit,
  onDisconnectInput: (toNodeId: String, toSocket: String) -> Unit,
  onSaveGraph: () -> Unit,
  onLoadGraph: () -> Unit,
  materials: Map<String, com.example.engine.scene.MaterialData> = emptyMap(),
  activeMaterialId: String? = null,
  hasSelectedFaces: Boolean = false,
  errorBanner: String? = null,
  onSelectMaterial: (String) -> Unit = {},
  onGroupNodes: (Set<String>, String) -> Unit = { _, _ -> },
  onUngroupNodes: (String) -> Unit = {},
  onAssignToFaces: () -> Unit = {},
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedNodeId by remember { mutableStateOf<String?>(graph.nodes.firstOrNull()?.id) }
  var pendingFrom by remember { mutableStateOf<Pair<String, String>?>(null) }
  var panX by remember { mutableFloatStateOf(0f) }
  var panY by remember { mutableFloatStateOf(0f) }
  var zoom by remember { mutableFloatStateOf(0.88f) }
  var searchQuery by remember { mutableStateOf("") }
  var showPropsPanel by remember { mutableStateOf(true) }
  var selectedGroupIds by remember { mutableStateOf<Set<String>>(emptySet()) }

  val selectedNode = graph.nodes.firstOrNull { it.id == selectedNodeId }
  val nodeWidthDp = 158f
  val socketRowDp = 24f
  val headerDp = 30f

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioBgDeep,
    dragHandle = null,
  ) {
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f)) {
      // Top Node Editor Bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanel)
          .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text("Node Editor", style = MaterialTheme.typography.titleMedium, color = StudioOrange)
        Spacer(Modifier.width(6.dp))
        // Live Material Preview Orb
        evalResult?.let { res ->
          val col = Color(res.baseColor[0], res.baseColor[1], res.baseColor[2], 1f)
          Canvas(modifier = Modifier.size(28.dp)) {
            drawCircle(
              brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = (1f - res.roughness) * 0.7f), col, col.copy(alpha = 0.45f)),
                center = Offset(size.width * 0.35f, size.height * 0.3f),
                radius = size.width * 0.75f,
              )
            )
          }
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { zoom = (zoom - 0.14f).coerceIn(0.45f, 1.55f) }) {
          Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", tint = StudioTextSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = { zoom = (zoom + 0.14f).coerceIn(0.45f, 1.55f) }) {
          Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", tint = StudioTextSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onSaveGraph, modifier = Modifier.testTag("node_save_button")) {
          Icon(Icons.Rounded.Save, contentDescription = "Save nodes", tint = StudioTextPrimary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onLoadGraph, enabled = hasSavedGraph, modifier = Modifier.testTag("node_load_button")) {
          Icon(Icons.Rounded.FolderOpen, contentDescription = "Load nodes", tint = if (hasSavedGraph) StudioTextPrimary else StudioTextMuted.copy(alpha = 0.4f), modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = StudioTextSecondary, modifier = Modifier.size(20.dp))
        }
      }

      // Multi-material slot switcher + Assign to Selected Faces + Group action
      if (materials.isNotEmpty()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(StudioSurface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(5.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          materials.values.forEach { m ->
            val sel = m.id == activeMaterialId
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(6.dp))
                .clickable { onSelectMaterial(m.id) }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
              Text(m.name, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
            }
          }
          if (hasSelectedFaces) {
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioOrange)
                .clickable(onClick = onAssignToFaces)
                .padding(horizontal = 9.dp, vertical = 5.dp)
                .testTag("node_assign_faces_button"),
            ) {
              Text("Assign Faces", style = MaterialTheme.typography.labelSmall, color = StudioBgDeep)
            }
          }
          if (selectedGroupIds.isNotEmpty()) {
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioBlue.copy(alpha = 0.25f))
                .clickable {
                  onGroupNodes(selectedGroupIds, "Shader Group")
                  selectedGroupIds = emptySet()
                }
                .padding(horizontal = 9.dp, vertical = 5.dp)
                .testTag("node_group_button"),
            ) {
              Text("Group (${selectedGroupIds.size})", style = MaterialTheme.typography.labelSmall, color = StudioBlue)
            }
          }
        }
      }

      if (errorBanner != null) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(StudioDanger.copy(alpha = 0.2f))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
          Text(errorBanner, style = StudioMonoStyle, color = StudioDanger)
        }
      }

      // Search + Quick Add Node strip
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioSurface)
          .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Search nodes", style = MaterialTheme.typography.labelSmall) },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
          singleLine = true,
          modifier = Modifier.width(140.dp),
        )
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          NodeType.entries.filter {
            searchQuery.isBlank() || it.title.contains(searchQuery, ignoreCase = true) || it.category.label.contains(searchQuery, ignoreCase = true)
          }.forEach { nt ->
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(7.dp))
                .background(StudioSurfaceElevated)
                .border(1.dp, nodeAccent(nt.category).copy(alpha = 0.55f), RoundedCornerShape(7.dp))
                .clickable { onAddNode(nt) }
                .padding(horizontal = 8.dp, vertical = 6.dp),
              contentAlignment = Alignment.Center,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = nodeAccent(nt.category), modifier = Modifier.size(13.dp))
                Text(nt.title, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
              }
            }
          }
        }
      }

      pendingFrom?.let { pending ->
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(StudioOrangeDim)
            .clickable { pendingFrom = null }
            .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
          Text("Tap an input socket (left dot) to connect '${pending.second}' • Tap here to cancel", style = MaterialTheme.typography.labelSmall, color = StudioOrange)
        }
      }

      val warnings = evalResult?.backendWarnings.orEmpty()
      if (warnings.isNotEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF2B2416))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
          Text("GLES 2.0 backend: ${warnings.joinToString(" • ")}", style = StudioMonoStyle, color = StudioGold)
        }
      }

      // Interactive Zoom/Pan Graph Canvas
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .clipToBounds()
          .background(Color(0xFF0E1014))
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, gestureZoom, _ ->
              panX += pan.x
              panY += pan.y
              zoom = (zoom * gestureZoom).coerceIn(0.45f, 1.65f)
            }
          },
      ) {
        // Grid background + Curved Bézier connection wires
        Canvas(modifier = Modifier.fillMaxSize()) {
          val gridStep = 40f * zoom
          if (gridStep > 10f) {
            var x = (panX % gridStep)
            while (x < size.width) {
              drawLine(Color(0xFF1A1E26), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
              x += gridStep
            }
            var y = (panY % gridStep)
            while (y < size.height) {
              drawLine(Color(0xFF1A1E26), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
              y += gridStep
            }
          }

          val nodeMap = graph.nodes.associateBy { it.id }
          val density = this.density
          for (conn in graph.connections) {
            val from = nodeMap[conn.fromNodeId] ?: continue
            val to = nodeMap[conn.toNodeId] ?: continue
            val outIdx = from.type.outputs.indexOf(conn.fromSocket).coerceAtLeast(0)
            val inIdx = to.type.inputs.indexOf(conn.toSocket).coerceAtLeast(0)
            val x0 = panX + (from.x + nodeWidthDp) * zoom * density
            val y0 = panY + (from.y + headerDp + 12f + outIdx * socketRowDp) * zoom * density
            val x1 = panX + to.x * zoom * density
            val y1 = panY + (to.y + headerDp + 12f + inIdx * socketRowDp) * zoom * density
            val cx = ((x1 - x0) * 0.45f).coerceAtLeast(40f * zoom)
            val path = Path().apply {
              moveTo(x0, y0)
              cubicTo(x0 + cx, y0, x1 - cx, y1, x1, y1)
            }
            drawPath(path, color = nodeAccent(from.type.category).copy(alpha = 0.88f), style = Stroke(width = 3.2f * zoom, cap = StrokeCap.Round))
          }
        }

        // Draggable Node Cards
        val densityPx = androidx.compose.ui.platform.LocalDensity.current.density
        graph.nodes.forEach { node ->
          val isSel = node.id == selectedNodeId
          val accent = nodeAccent(node.type.category)
          Box(
            modifier = Modifier
              .offset {
                IntOffset(
                  (panX + node.x * zoom * densityPx).roundToInt(),
                  (panY + node.y * zoom * densityPx).roundToInt(),
                )
              }
              .width((nodeWidthDp * zoom).dp)
              .clip(RoundedCornerShape((9 * zoom).dp))
              .background(if (node.type == NodeType.GROUP_FRAME) StudioSurface.copy(alpha = 0.35f) else StudioPanel.copy(alpha = 0.96f))
              .border(
                width = if (isSel) 2.dp else 1.dp,
                color = if (isSel) StudioOrange else accent.copy(alpha = 0.55f),
                shape = RoundedCornerShape((9 * zoom).dp),
              )
              .clickable { selectedNodeId = node.id }
              .pointerInput(node.id, zoom) {
                detectDragGestures { change, dragAmount ->
                  change.consume()
                  selectedNodeId = node.id
                  onMoveNode(node.id, dragAmount.x / (zoom * densityPx), dragAmount.y / (zoom * densityPx))
                }
              },
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height((headerDp * zoom).dp)
                  .background(accent.copy(alpha = 0.24f))
                  .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
              ) {
                Text(node.title, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary, maxLines = 1)
              }

              // Outputs on right
              node.type.outputs.forEach { sock ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height((socketRowDp * zoom).dp)
                    .clickable { pendingFrom = node.id to sock }
                    .padding(horizontal = 6.dp),
                  horizontalArrangement = Arrangement.End,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(sock, style = StudioMonoStyle, color = StudioTextSecondary)
                  Spacer(Modifier.width(5.dp))
                  val active = pendingFrom?.first == node.id && pendingFrom?.second == sock
                  Box(
                    modifier = Modifier
                      .size(10.dp)
                      .clip(CircleShape)
                      .background(if (active) StudioOrange else accent),
                  )
                }
              }

              // Inputs on left
              node.type.inputs.forEach { sock ->
                val connected = graph.connections.any { it.toNodeId == node.id && it.toSocket == sock }
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height((socketRowDp * zoom).dp)
                    .clickable {
                      val from = pendingFrom
                      if (from != null && from.first != node.id) {
                        onConnectSockets(from.first, from.second, node.id, sock)
                        pendingFrom = null
                      } else if (connected) {
                        onDisconnectInput(node.id, sock)
                      }
                    }
                    .padding(horizontal = 6.dp),
                  horizontalArrangement = Arrangement.Start,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    modifier = Modifier
                      .size(10.dp)
                      .clip(CircleShape)
                      .background(if (connected) StudioOrange else StudioTextMuted),
                  )
                  Spacer(Modifier.width(5.dp))
                  Text(sock, style = StudioMonoStyle, color = if (connected) StudioTextPrimary else StudioTextMuted)
                }
              }

              // Compact inline preview inside node
              if (node.type == NodeType.COLOR_INPUT || node.type == NodeType.COLOR_MIX) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .height((14 * zoom).dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(node.colorRgb[0], node.colorRgb[1], node.colorRgb[2], 1f)),
                )
              } else if (node.type == NodeType.NOISE_TEXTURE || node.type == NodeType.VORONOI_TEXTURE || node.type == NodeType.GRADIENT_TEXTURE) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .height((20 * zoom).dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                      Brush.horizontalGradient(
                        listOf(
                          Color(node.secondaryColorRgb[0], node.secondaryColorRgb[1], node.secondaryColorRgb[2], 1f),
                          Color(node.colorRgb[0], node.colorRgb[1], node.colorRgb[2], 1f),
                        )
                      )
                    ),
                )
              } else if (node.type == NodeType.VALUE_INPUT || node.type == NodeType.GEOMETRY_DISPLACE || node.type == NodeType.MATH_NODE) {
                Text(
                  text = if (node.type == NodeType.MATH_NODE) "${node.mathOp.label} (${String.format("%.2f", node.value)})" else String.format("%.2f", node.value),
                  style = StudioMonoStyle,
                  color = StudioTextSecondary,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }
        }
      }

      // Collapsible Node Properties Drawer
      Surface(
        color = StudioPanel,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
              text = selectedNode?.let { "${it.title} (${it.type.category.label})" } ?: "No node selected",
              style = MaterialTheme.typography.titleSmall,
              color = StudioOrange,
              modifier = Modifier.clickable { showPropsPanel = !showPropsPanel },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              if (selectedNode != null && selectedNode.type != NodeType.MATERIAL_OUTPUT) {
                if (selectedNode.type == NodeType.GROUP_FRAME && selectedNode.groupName != null) {
                  Button(
                    onClick = { onUngroupNodes(selectedNode.groupName) },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioBlue),
                    modifier = Modifier.height(30.dp),
                  ) { Text("Ungroup", style = MaterialTheme.typography.labelSmall) }
                } else if (selectedNode.type != NodeType.GROUP_FRAME) {
                  Button(
                    onClick = {
                      selectedGroupIds = if (selectedNode.id in selectedGroupIds) selectedGroupIds - selectedNode.id else selectedGroupIds + selectedNode.id
                    },
                    colors = ButtonDefaults.buttonColors(
                      containerColor = if (selectedNode.id in selectedGroupIds) StudioBlue.copy(alpha = 0.25f) else StudioSurfaceElevated,
                      contentColor = StudioBlue,
                    ),
                    modifier = Modifier.height(30.dp),
                  ) { Text(if (selectedNode.id in selectedGroupIds) "Grouped✓" else "+Group", style = MaterialTheme.typography.labelSmall) }
                }
                IconButton(onClick = { onDuplicateNode(selectedNode.id) }) {
                  Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate node", tint = StudioTextPrimary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onDeleteNode(selectedNode.id); selectedNodeId = null }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete node", tint = StudioDanger, modifier = Modifier.size(18.dp))
                }
              }
              Button(
                onClick = { showPropsPanel = !showPropsPanel },
                colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextSecondary),
                modifier = Modifier.height(30.dp),
              ) { Text(if (showPropsPanel) "Hide" else "Edit", style = MaterialTheme.typography.labelSmall) }
            }
          }

          if (showPropsPanel && selectedNode != null) {
            when (selectedNode.type) {
              NodeType.COLOR_INPUT, NodeType.COLOR_MIX -> {
                NodeRgbSlider("R", selectedNode.colorRgb[0]) { r -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(r, it.colorRgb[1], it.colorRgb[2])) } }
                NodeRgbSlider("G", selectedNode.colorRgb[1]) { g -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(it.colorRgb[0], g, it.colorRgb[2])) } }
                NodeRgbSlider("B", selectedNode.colorRgb[2]) { b -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(it.colorRgb[0], it.colorRgb[1], b)) } }
              }
              NodeType.VALUE_INPUT, NodeType.GEOMETRY_DISPLACE -> {
                val range = if (selectedNode.type == NodeType.GEOMETRY_DISPLACE) 0f..0.45f else 0f..1.0f
                NodeRgbSlider(if (selectedNode.type == NodeType.GEOMETRY_DISPLACE) "Wave Amp" else "Value", selectedNode.value, range) { v ->
                  onUpdateNode(selectedNode.id) { it.copy(value = v) }
                }
              }
              NodeType.MATH_NODE -> {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                  MathOp.entries.forEach { op ->
                    val sel = selectedNode.mathOp == op
                    Box(
                      modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                        .clickable { onUpdateNode(selectedNode.id) { it.copy(mathOp = op) } }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) { Text(op.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
                  }
                }
                NodeRgbSlider("Value A", selectedNode.value) { v -> onUpdateNode(selectedNode.id) { it.copy(value = v) } }
              }
              NodeType.TEXTURE_INPUT -> {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  if (textures.isEmpty()) {
                    Text("Import a texture in Mat tab first.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
                  } else {
                    textures.values.forEach { tex ->
                      val sel = selectedNode.textureId == tex.id
                      Box(
                        modifier = Modifier
                          .clip(RoundedCornerShape(6.dp))
                          .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                          .clickable { onUpdateNode(selectedNode.id) { it.copy(textureId = tex.id) } }
                          .padding(horizontal = 8.dp, vertical = 6.dp),
                      ) { Text(tex.name, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
                    }
                  }
                }
              }
              NodeType.NOISE_TEXTURE, NodeType.VORONOI_TEXTURE -> {
                NodeRgbSlider("Scale", selectedNode.value, 0.1f..1.5f) { v -> onUpdateNode(selectedNode.id) { it.copy(value = v) } }
                NodeRgbSlider("Tint R", selectedNode.colorRgb[0]) { r -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(r, it.colorRgb[1], it.colorRgb[2])) } }
                NodeRgbSlider("Tint G", selectedNode.colorRgb[1]) { g -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(it.colorRgb[0], g, it.colorRgb[2])) } }
                NodeRgbSlider("Tint B", selectedNode.colorRgb[2]) { b -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(it.colorRgb[0], it.colorRgb[1], b)) } }
              }
              NodeType.GRADIENT_TEXTURE -> {
                NodeRgbSlider("Mode (<.5 Lin)", selectedNode.value) { v -> onUpdateNode(selectedNode.id) { it.copy(value = v) } }
                NodeRgbSlider("End R", selectedNode.colorRgb[0]) { r -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(r, it.colorRgb[1], it.colorRgb[2])) } }
                NodeRgbSlider("End G", selectedNode.colorRgb[1]) { g -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(it.colorRgb[0], g, it.colorRgb[2])) } }
                NodeRgbSlider("End B", selectedNode.colorRgb[2]) { b -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(it.colorRgb[0], it.colorRgb[1], b)) } }
              }
              NodeType.NORMAL_MAP, NodeType.BUMP -> {
                NodeRgbSlider("Strength", selectedNode.value, 0.1f..2.5f) { v -> onUpdateNode(selectedNode.id) { it.copy(value = v) } }
              }
              NodeType.MAPPING -> {
                NodeRgbSlider("UV Scale", selectedNode.value, 0.25f..6.0f) { v -> onUpdateNode(selectedNode.id) { it.copy(value = v) } }
                NodeRgbSlider("Offset U", selectedNode.secondaryValue, -1.0f..1.0f) { v -> onUpdateNode(selectedNode.id) { it.copy(secondaryValue = v) } }
              }
              NodeType.DIFFUSE_BSDF, NodeType.GLOSSY_BSDF, NodeType.EMISSION_SHADER, NodeType.TRANSPARENT_BSDF -> {
                NodeRgbSlider("R", selectedNode.colorRgb[0]) { r -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(r, it.colorRgb[1], it.colorRgb[2])) } }
                NodeRgbSlider("G", selectedNode.colorRgb[1]) { g -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(it.colorRgb[0], g, it.colorRgb[2])) } }
                NodeRgbSlider("B", selectedNode.colorRgb[2]) { b -> onUpdateNode(selectedNode.id) { it.copy(colorRgb = floatArrayOf(it.colorRgb[0], it.colorRgb[1], b)) } }
                NodeRgbSlider(
                  if (selectedNode.type == NodeType.EMISSION_SHADER) "Strength" else "Param",
                  selectedNode.value,
                  if (selectedNode.type == NodeType.EMISSION_SHADER) 0.2f..2.0f else 0.05f..1.0f,
                ) { v -> onUpdateNode(selectedNode.id) { it.copy(value = v) } }
              }
              else -> {
                val note = selectedNode.type.backendNote
                Text(
                  text = note ?: "Connect node outputs into Principled PBR or Material Output sockets to drive live viewport shading & procedural textures.",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (note != null) StudioGold else StudioTextMuted,
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun nodeAccent(cat: NodeCategory): Color = when (cat) {
  NodeCategory.SHADER -> Color(0xFF38B2AC)
  NodeCategory.TEXTURE -> Color(0xFFED8936)
  NodeCategory.INPUT -> StudioBlue
  NodeCategory.COLOR -> StudioGold
  NodeCategory.MATH -> Color(0xFF9F7AEA)
  NodeCategory.VECTOR -> Color(0xFF667EEA)
  NodeCategory.GEOMETRY -> Color(0xFF4FD1C5)
  NodeCategory.OUTPUT -> StudioOrange
  NodeCategory.GROUP -> StudioTextMuted
}

@Composable
private fun NodeRgbSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, onChange: (Float) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.width(62.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      modifier = Modifier.weight(1f),
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange),
    )
    Text(String.format("%.2f", value), style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(38.dp))
  }
}

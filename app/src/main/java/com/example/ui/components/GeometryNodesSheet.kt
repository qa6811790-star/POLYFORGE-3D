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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.engine.geonodes.GeoEvalResult
import com.example.engine.geonodes.GeoMathOp
import com.example.engine.geonodes.GeoNode
import com.example.engine.geonodes.GeoNodeCategory
import com.example.engine.geonodes.GeoNodeGraph
import com.example.engine.geonodes.GeoNodeGroup
import com.example.engine.geonodes.GeoNodeType
import com.example.engine.geonodes.GeoSeparateAxis
import com.example.engine.geonodes.GeoSocketType
import com.example.engine.math.Vec3
import com.example.engine.scene.MaterialData
import com.example.engine.scene.PrimitiveKind
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioSuccess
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
fun GeometryNodesSheet(
  graph: GeoNodeGraph,
  evalResult: GeoEvalResult?,
  savedGroups: Map<String, GeoNodeGroup>,
  materials: Map<String, MaterialData>,
  errorBanner: String?,
  onDismiss: () -> Unit,
  onAddNode: (GeoNodeType) -> Unit,
  onMoveNode: (String, Float, Float) -> Unit,
  onDeleteNode: (String) -> Unit,
  onDuplicateNode: (String) -> Unit,
  onUpdateNode: (String, (GeoNode) -> GeoNode) -> Unit,
  onConnectSockets: (fromNodeId: String, fromSocket: String, toNodeId: String, toSocket: String) -> Unit,
  onDisconnectInput: (toNodeId: String, toSocket: String) -> Unit,
  onLoadPresetScatter: () -> Unit,
  onSaveAsGroup: (String) -> Unit,
  onApplyToScene: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedNodeId by remember { mutableStateOf<String?>(graph.nodes.firstOrNull()?.id) }
  var pendingFrom by remember { mutableStateOf<Pair<String, String>?>(null) }
  var panX by remember { mutableFloatStateOf(0f) }
  var panY by remember { mutableFloatStateOf(0f) }
  var zoom by remember { mutableFloatStateOf(0.84f) }
  var searchQuery by remember { mutableStateOf("") }
  var groupNameInput by remember { mutableStateOf("CustomGeo") }
  var showProps by remember { mutableStateOf(true) }

  val selectedNode = graph.nodes.firstOrNull { it.id == selectedNodeId }
  val nodeWidthDp = 166f
  val socketRowDp = 24f
  val headerDp = 30f

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioBgDeep,
    dragHandle = null,
  ) {
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.93f)) {
      // Header Bar
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanel)
          .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text("Geometry Nodes", style = MaterialTheme.typography.titleMedium, color = StudioSuccess)
        evalResult?.stats?.let { s ->
          Spacer(Modifier.width(6.dp))
          Text(
            "${s.triangleCount}T • ${s.pointCount}P • ${s.instanceCount}I",
            style = StudioMonoStyle,
            color = StudioTextSecondary,
          )
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { zoom = (zoom - 0.14f).coerceIn(0.45f, 1.5f) }) {
          Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", tint = StudioTextSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = { zoom = (zoom + 0.14f).coerceIn(0.45f, 1.5f) }) {
          Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", tint = StudioTextSecondary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onLoadPresetScatter, modifier = Modifier.testTag("geo_preset_scatter")) {
          Icon(Icons.Rounded.AutoAwesome, contentDescription = "Load scatter preset", tint = StudioGold, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = "Close Geometry Nodes", tint = StudioTextSecondary, modifier = Modifier.size(20.dp))
        }
      }

      // Add Node Strip + Save Group + Apply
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
          placeholder = { Text("Search", style = MaterialTheme.typography.labelSmall) },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(15.dp)) },
          singleLine = true,
          modifier = Modifier.width(120.dp),
        )
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          GeoNodeType.entries.filter {
            it != GeoNodeType.GROUP_INPUT && it != GeoNodeType.GROUP_OUTPUT &&
              (searchQuery.isBlank() || it.title.contains(searchQuery, true) || it.category.label.contains(searchQuery, true))
          }.forEach { nt ->
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(7.dp))
                .background(StudioSurfaceElevated)
                .border(1.dp, geoAccent(nt.category).copy(alpha = 0.55f), RoundedCornerShape(7.dp))
                .clickable { onAddNode(nt) }
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("geo_add_${nt.name.lowercase()}"),
              contentAlignment = Alignment.Center,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = geoAccent(nt.category), modifier = Modifier.size(13.dp))
                Text(nt.title, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
              }
            }
          }
        }
      }

      if (errorBanner != null) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(StudioDanger.copy(alpha = 0.18f))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
          Text(errorBanner, style = StudioMonoStyle, color = StudioDanger)
        }
      }
      pendingFrom?.let { p ->
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(StudioOrangeDim)
            .clickable { pendingFrom = null }
            .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
          Text("Tap input socket to connect '${p.second}' • Tap here to cancel", style = MaterialTheme.typography.labelSmall, color = StudioOrange)
        }
      }
      val warnings = evalResult?.warnings.orEmpty()
      if (warnings.isNotEmpty()) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF2B2416))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
          Text(warnings.joinToString(" • "), style = StudioMonoStyle, color = StudioGold, maxLines = 2)
        }
      }

      // Interactive Node Graph Canvas
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .clipToBounds()
          .background(Color(0xFF0D1116))
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, gestureZoom, _ ->
              panX += pan.x
              panY += pan.y
              zoom = (zoom * gestureZoom).coerceIn(0.45f, 1.6f)
            }
          },
      ) {
        val densityPx = LocalDensity.current.density
        Canvas(modifier = Modifier.fillMaxSize()) {
          val step = 40f * zoom
          if (step > 10f) {
            var x = panX % step
            while (x < size.width) {
              drawLine(Color(0xFF1A222C), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
              x += step
            }
            var y = panY % step
            while (y < size.height) {
              drawLine(Color(0xFF1A222C), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
              y += step
            }
          }
          val map = graph.nodes.associateBy { it.id }
          for (conn in graph.connections) {
            val from = map[conn.fromNodeId] ?: continue
            val to = map[conn.toNodeId] ?: continue
            val outIdx = from.type.outputs.indexOfFirst { it.first == conn.fromSocket }.coerceAtLeast(0)
            val inIdx = to.type.inputs.indexOfFirst { it.first == conn.toSocket }.coerceAtLeast(0)
            val sockType = from.type.outputs.getOrNull(outIdx)?.second ?: GeoSocketType.GEOMETRY
            val x0 = panX + (from.x + nodeWidthDp) * zoom * density
            val y0 = panY + (from.y + headerDp + 12f + outIdx * socketRowDp) * zoom * density
            val x1 = panX + to.x * zoom * density
            val y1 = panY + (to.y + headerDp + 12f + (to.type.outputs.size + inIdx) * socketRowDp) * zoom * density
            val cx = ((x1 - x0) * 0.45f).coerceAtLeast(36f * zoom)
            val path = Path().apply {
              moveTo(x0, y0)
              cubicTo(x0 + cx, y0, x1 - cx, y1, x1, y1)
            }
            drawPath(path, color = geoSocketColor(sockType).copy(alpha = 0.9f), style = Stroke(width = 3.2f * zoom, cap = StrokeCap.Round))
          }
        }

        graph.nodes.forEach { node ->
          val isSel = node.id == selectedNodeId
          val accent = geoAccent(node.type.category)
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
              .background(StudioPanel.copy(alpha = 0.96f))
              .border(
                width = if (isSel) 2.dp else 1.dp,
                color = if (isSel) StudioSuccess else accent.copy(alpha = 0.55f),
                shape = RoundedCornerShape((9 * zoom).dp),
              )
              .clickable { selectedNodeId = node.id }
              .pointerInput(node.id, zoom) {
                detectDragGestures { change, drag ->
                  change.consume()
                  selectedNodeId = node.id
                  onMoveNode(node.id, drag.x / (zoom * densityPx), drag.y / (zoom * densityPx))
                }
              },
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .height((headerDp * zoom).dp)
                  .background(accent.copy(alpha = 0.25f))
                  .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
              ) {
                Text(node.title, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary, maxLines = 1)
              }

              node.type.outputs.forEach { (sock, sType) ->
                val active = pendingFrom?.first == node.id && pendingFrom?.second == sock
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
                  Box(
                    modifier = Modifier
                      .size(10.dp)
                      .clip(CircleShape)
                      .background(if (active) StudioOrange else geoSocketColor(sType)),
                  )
                }
              }

              node.type.inputs.forEach { (sock, sType) ->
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
                      .background(if (connected) geoSocketColor(sType) else StudioTextMuted),
                  )
                  Spacer(Modifier.width(5.dp))
                  Text(sock, style = StudioMonoStyle, color = if (connected) StudioTextPrimary else StudioTextMuted)
                }
              }
            }
          }
        }
      }

      // Properties + Group Save + Apply Bar
      Surface(color = StudioPanel, border = BorderStroke(1.dp, StudioBorder), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              selectedNode?.let { "${it.title} (${it.type.category.label})" } ?: "Select a node",
              style = MaterialTheme.typography.titleSmall,
              color = StudioSuccess,
              modifier = Modifier.clickable { showProps = !showProps },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
              if (selectedNode != null && selectedNode.type != GeoNodeType.GROUP_INPUT && selectedNode.type != GeoNodeType.GROUP_OUTPUT) {
                IconButton(onClick = { onDuplicateNode(selectedNode.id) }) {
                  Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate geo node", tint = StudioTextPrimary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onDeleteNode(selectedNode.id); selectedNodeId = null }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete geo node", tint = StudioDanger, modifier = Modifier.size(18.dp))
                }
              }
              Button(
                onClick = onApplyToScene,
                colors = ButtonDefaults.buttonColors(containerColor = StudioSuccess, contentColor = StudioBgDeep),
                modifier = Modifier.testTag("geo_apply_scene"),
              ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Apply", style = MaterialTheme.typography.labelMedium)
              }
            }
          }

          if (showProps && selectedNode != null) {
            GeoNodeProperties(selectedNode, savedGroups, materials) { mut -> onUpdateNode(selectedNode.id, mut) }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            OutlinedTextField(
              value = groupNameInput,
              onValueChange = { groupNameInput = it },
              label = { Text("Node Group Name", style = MaterialTheme.typography.labelSmall) },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedButton(
              onClick = { onSaveAsGroup(groupNameInput) },
              modifier = Modifier.testTag("geo_save_group"),
            ) {
              Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("Save Group", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun GeoNodeProperties(
  node: GeoNode,
  savedGroups: Map<String, GeoNodeGroup>,
  materials: Map<String, MaterialData>,
  onUpdate: ((GeoNode) -> GeoNode) -> Unit,
) {
  when (node.type) {
    GeoNodeType.MESH_PRIMITIVE -> {
      Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PrimitiveKind.entries.forEach { kind ->
          val sel = node.primitiveKind == kind
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(6.dp))
              .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
              .clickable { onUpdate { it.copy(primitiveKind = kind) } }
              .padding(horizontal = 8.dp, vertical = 6.dp),
          ) { Text(kind.name, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
        }
      }
      GeoSlider("Size", node.value, 0.1f..4f) { v -> onUpdate { it.copy(value = v) } }
    }
    GeoNodeType.DISTRIBUTE_POINTS_ON_FACES -> {
      GeoSlider("Density", node.value, 1f..60f) { v -> onUpdate { it.copy(value = v) } }
      GeoSlider("Seed", node.seed.toFloat(), 0f..999f) { v -> onUpdate { it.copy(seed = v.roundToInt()) } }
    }
    GeoNodeType.INSTANCE_ON_POINTS -> {
      GeoSlider("Scale", node.value, 0.1f..2.5f) { v -> onUpdate { it.copy(value = v) } }
      GeoSlider("Seed", node.seed.toFloat(), 0f..999f) { v -> onUpdate { it.copy(seed = v.roundToInt()) } }
    }
    GeoNodeType.TRANSFORM_GEOMETRY -> {
      GeoSlider("Scale", node.value, 0.2f..3.0f) { v -> onUpdate { it.copy(value = v) } }
      GeoSlider("Offset X", node.vector.x, -4f..4f) { v -> onUpdate { it.copy(vector = Vec3(v, it.vector.y, it.vector.z)) } }
      GeoSlider("Offset Y", node.vector.y, -4f..4f) { v -> onUpdate { it.copy(vector = Vec3(it.vector.x, v, it.vector.z)) } }
    }
    GeoNodeType.SEPARATE_GEOMETRY, GeoNodeType.DELETE_GEOMETRY -> {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        GeoSeparateAxis.entries.forEach { ax ->
          val sel = node.separateAxis == ax
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(6.dp))
              .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
              .clickable { onUpdate { it.copy(separateAxis = ax) } }
              .padding(horizontal = 8.dp, vertical = 6.dp),
          ) { Text(ax.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
        }
      }
      GeoSlider("Threshold", node.value, -1.5f..1.5f) { v -> onUpdate { it.copy(value = v) } }
    }
    GeoNodeType.SUBDIVIDE_MESH -> {
      GeoSlider("Levels", node.value, 1f..2f) { v -> onUpdate { it.copy(value = v.roundToInt().toFloat()) } }
    }
    GeoNodeType.SET_POSITION -> {
      GeoSlider("Wave Amp", node.secondaryValue, 0f..0.6f) { v -> onUpdate { it.copy(secondaryValue = v) } }
      GeoSlider("Freq", node.value, 0.5f..8f) { v -> onUpdate { it.copy(value = v) } }
    }
    GeoNodeType.CURVE_TO_MESH -> {
      GeoSlider("Radius", node.value, 0.01f..0.2f) { v -> onUpdate { it.copy(value = v) } }
    }
    GeoNodeType.MATH_FIELD -> {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        GeoMathOp.entries.forEach { op ->
          val sel = node.mathOp == op
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(6.dp))
              .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
              .clickable { onUpdate { it.copy(mathOp = op) } }
              .padding(horizontal = 8.dp, vertical = 6.dp),
          ) { Text(op.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
        }
      }
      GeoSlider("A", node.value, -4f..4f) { v -> onUpdate { it.copy(value = v) } }
    }
    GeoNodeType.ATTRIBUTE_RANDOMIZE -> {
      GeoSlider("Min", node.value, 0f..2f) { v -> onUpdate { it.copy(value = v) } }
      GeoSlider("Max", node.secondaryValue, 0.1f..4f) { v -> onUpdate { it.copy(secondaryValue = v) } }
    }
    GeoNodeType.SET_MATERIAL -> {
      Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        materials.values.forEach { m ->
          val sel = node.materialId == m.id
          Box(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(6.dp))
              .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
              .clickable { onUpdate { it.copy(materialId = m.id) } }
              .padding(horizontal = 8.dp, vertical = 6.dp),
          ) { Text(m.name, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
        }
      }
    }
    GeoNodeType.GROUP_NODE -> {
      if (savedGroups.isEmpty()) {
        Text("No saved node groups yet. Use Save Group below.", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
      } else {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          savedGroups.keys.forEach { gName ->
            val sel = node.groupName == gName
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .clickable { onUpdate { it.copy(groupName = gName) } }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            ) { Text(gName, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary) }
          }
        }
      }
    }
    else -> {
      Text(
        node.type.supportNote ?: "Connect sockets to evaluate procedural scene geometry.",
        style = MaterialTheme.typography.labelSmall,
        color = StudioTextMuted,
      )
    }
  }
}

@Composable
private fun GeoSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.width(66.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      modifier = Modifier.weight(1f),
      colors = SliderDefaults.colors(thumbColor = StudioSuccess, activeTrackColor = StudioSuccess),
    )
    Text(String.format("%.2f", value), style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(40.dp))
  }
}

private fun geoAccent(cat: GeoNodeCategory): Color = when (cat) {
  GeoNodeCategory.IO -> StudioOrange
  GeoNodeCategory.PRIMITIVE -> StudioBlue
  GeoNodeCategory.GEOMETRY -> StudioSuccess
  GeoNodeCategory.INSTANCE -> StudioGold
  GeoNodeCategory.MESH -> Color(0xFF38B2AC)
  GeoNodeCategory.CURVE -> Color(0xFF667EEA)
  GeoNodeCategory.ATTRIBUTE -> Color(0xFF9F7AEA)
  GeoNodeCategory.GROUP -> StudioTextSecondary
}

private fun geoSocketColor(type: GeoSocketType): Color = when (type) {
  GeoSocketType.GEOMETRY -> StudioSuccess
  GeoSocketType.POINTS -> StudioGold
  GeoSocketType.INSTANCES -> StudioOrange
  GeoSocketType.CURVE -> Color(0xFF667EEA)
  GeoSocketType.FLOAT -> StudioBlue
  GeoSocketType.VECTOR -> Color(0xFF9F7AEA)
  GeoSocketType.STRING -> StudioTextSecondary
}

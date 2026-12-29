package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.engine.compositor.CompGraph
import com.example.engine.compositor.CompNode
import com.example.engine.compositor.CompNodeType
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
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompositorSheet(
  graph: CompGraph,
  previewBitmap: Bitmap?,
  hasSavedGraph: Boolean,
  onDismiss: () -> Unit,
  onRefreshSourceRender: () -> Unit,
  onAddNode: (CompNodeType) -> Unit,
  onMoveNode: (String, Float, Float) -> Unit,
  onDeleteNode: (String) -> Unit,
  onUpdateNode: (String, (CompNode) -> CompNode) -> Unit,
  onConnect: (fromId: String, toId: String) -> Unit,
  onDisconnectInput: (toId: String) -> Unit,
  onSaveGraph: () -> Unit,
  onLoadGraph: () -> Unit,
  onSaveCompositedImage: () -> Unit,
  onShareCompositedImage: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedNodeId by remember { mutableStateOf<String?>(graph.nodes.firstOrNull { it.type == CompNodeType.COLOR_CORRECT }?.id ?: graph.nodes.firstOrNull()?.id) }
  var pendingFromId by remember { mutableStateOf<String?>(null) }
  var panX by remember { mutableFloatStateOf(0f) }
  var panY by remember { mutableFloatStateOf(0f) }
  var zoom by remember { mutableFloatStateOf(0.82f) }

  val selectedNode = graph.nodes.firstOrNull { it.id == selectedNodeId }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioPanelSolid,
    dragHandle = null,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.95f)
        .background(StudioBgDeep),
    ) {
      // Header
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanelSolid)
          .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.AutoAwesomeMosaic, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Compositor", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary, modifier = Modifier.weight(1f))
        IconButton(onClick = onRefreshSourceRender, modifier = Modifier.testTag("comp_refresh_button")) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Refresh render source", tint = StudioTurquoise, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onSaveGraph, modifier = Modifier.testTag("comp_save_button")) {
          Icon(Icons.Rounded.Save, contentDescription = "Save compositor graph", tint = StudioTextPrimary, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onLoadGraph, enabled = hasSavedGraph, modifier = Modifier.testTag("comp_load_button")) {
          Icon(Icons.Rounded.FolderOpen, contentDescription = "Load compositor graph", tint = if (hasSavedGraph) StudioCyan else StudioTextMuted, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onSaveCompositedImage) {
          Icon(Icons.Rounded.Download, contentDescription = "Save PNG", tint = StudioCyan, modifier = Modifier.size(19.dp))
        }
        IconButton(onClick = onShareCompositedImage) {
          Icon(Icons.Rounded.Share, contentDescription = "Share PNG", tint = StudioTextPrimary, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_compositor_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = StudioTextSecondary)
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

      // Live Render Preview
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(172.dp)
          .background(Color(0xFF0A0D10))
          .padding(8.dp),
        contentAlignment = Alignment.Center,
      ) {
        if (previewBitmap != null && !previewBitmap.isRecycled) {
          Image(
            bitmap = previewBitmap.asImageBitmap(),
            contentDescription = "Live composited render preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier
              .fillMaxHeight()
              .aspectRatio(previewBitmap.width.toFloat() / previewBitmap.height.coerceAtLeast(1))
              .clip(RoundedCornerShape(8.dp))
              .border(1.dp, StudioBorder, RoundedCornerShape(8.dp)),
          )
        } else {
          Text("Tap refresh to pull the active 3D scene render", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
        }
      }

      // Add node strip + Zoom controls
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanelSolid)
          .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          CompNodeType.entries.filter { it != CompNodeType.RENDER_LAYER && it != CompNodeType.COMPOSITE_OUTPUT }.forEach { nt ->
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioSurfaceElevated)
                .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
                .clickable { onAddNode(nt) }
                .padding(horizontal = 8.dp, vertical = 5.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text("+ ${nt.label}", style = MaterialTheme.typography.labelSmall, color = StudioCyan)
            }
          }
        }
        IconButton(onClick = { zoom = (zoom - 0.12f).coerceIn(0.45f, 1.5f) }) {
          Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = { zoom = (zoom + 0.12f).coerceIn(0.45f, 1.5f) }) {
          Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
        }
      }
      Box(Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

      // Node Canvas
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f)
          .clipToBounds()
          .background(Color(0xFF101318))
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, gestureZoom, _ ->
              panX += pan.x
              panY += pan.y
              zoom = (zoom * gestureZoom).coerceIn(0.45f, 1.6f)
            }
          },
      ) {
        // Wire layer + subtle grid
        Canvas(modifier = Modifier.fillMaxSize()) {
          val step = 34f * zoom
          var gx = ((panX % step) + step) % step
          while (gx < size.width) {
            drawLine(Color(0xFF1C212A), Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
            gx += step
          }
          var gy = ((panY % step) + step) % step
          while (gy < size.height) {
            drawLine(Color(0xFF1C212A), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
            gy += step
          }
          val density = this.density
          val nodeMap = graph.nodes.associateBy { it.id }
          val cardW = 148f * density * zoom
          graph.connections.forEach { c ->
            val from = nodeMap[c.fromNodeId] ?: return@forEach
            val to = nodeMap[c.toNodeId] ?: return@forEach
            val start = Offset(panX + from.x * density * zoom + cardW, panY + (from.y + 34f) * density * zoom)
            val end = Offset(panX + to.x * density * zoom, panY + (to.y + 34f) * density * zoom)
            val midDx = kotlin.math.max(48f, kotlin.math.abs(end.x - start.x) * 0.5f)
            val p = Path().apply {
              moveTo(start.x, start.y)
              cubicTo(start.x + midDx, start.y, end.x - midDx, end.y, end.x, end.y)
            }
            drawPath(p, color = StudioCyan.copy(alpha = 0.85f), style = Stroke(width = 3.2f * zoom, cap = StrokeCap.Round))
          }
        }

        // Draggable Node Cards
        val densityPx = androidx.compose.ui.platform.LocalDensity.current.density
        graph.nodes.forEach { node ->
          val isSel = node.id == selectedNodeId
          val isPendingOut = pendingFromId == node.id
          val headerTint = when (node.type) {
            CompNodeType.RENDER_LAYER -> StudioTurquoise
            CompNodeType.COMPOSITE_OUTPUT -> Color(0xFFFFC94D)
            else -> StudioCyan
          }
          Box(
            modifier = Modifier
              .offset {
                IntOffset(
                  (panX + node.x * densityPx * zoom).roundToInt(),
                  (panY + node.y * densityPx * zoom).roundToInt(),
                )
              }
              .width((148f * zoom).dp)
              .clip(RoundedCornerShape(10.dp))
              .background(StudioPanelSolid.copy(alpha = 0.96f))
              .border(if (isSel) 2.dp else 1.dp, if (isSel) StudioCyan else StudioBorder, RoundedCornerShape(10.dp))
              .pointerInput(node.id, zoom) {
                detectDragGestures { change, drag ->
                  change.consume()
                  onMoveNode(node.id, drag.x / (densityPx * zoom), drag.y / (densityPx * zoom))
                }
              }
              .clickable { selectedNodeId = node.id },
          ) {
            Column {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .background(headerTint.copy(alpha = 0.18f))
                  .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(node.type.label, style = MaterialTheme.typography.labelSmall, color = headerTint, maxLines = 1, modifier = Modifier.weight(1f))
                if (node.type != CompNodeType.RENDER_LAYER && node.type != CompNodeType.COMPOSITE_OUTPUT) {
                  Box(
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clickable { onDeleteNode(node.id) },
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete node", tint = StudioDanger, modifier = Modifier.size(14.dp))
                  }
                }
              }
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (node.type.inputs.isNotEmpty()) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clickable {
                        val srcId = pendingFromId
                        if (srcId != null && srcId != node.id) {
                          onConnect(srcId, node.id)
                          pendingFromId = null
                        } else {
                          onDisconnectInput(node.id)
                        }
                      },
                  ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (pendingFromId != null) StudioCyan else StudioTurquoise))
                    Text("In", style = StudioMonoStyle, color = StudioTextSecondary)
                  }
                } else {
                  Spacer(Modifier.width(10.dp))
                }

                if (node.type.outputs.isNotEmpty()) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clickable { pendingFromId = if (pendingFromId == node.id) null else node.id },
                  ) {
                    Text("Out", style = StudioMonoStyle, color = if (isPendingOut) StudioCyan else StudioTextSecondary)
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (isPendingOut) Color.White else StudioCyan))
                  }
                }
              }
            }
          }
        }
      }

      // Selected Node Properties Drawer
      if (selectedNode != null) {
        Surface(
          color = StudioSurface,
          border = BorderStroke(1.dp, StudioBorder),
          modifier = Modifier.fillMaxWidth().height(168.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              "${selectedNode.type.label} Properties",
              style = MaterialTheme.typography.labelLarge,
              color = StudioCyan,
            )
            when (selectedNode.type) {
              CompNodeType.COLOR_CORRECT -> {
                CompSlider("Exposure", selectedNode.exposure, -2f..2f, " EV") { v -> onUpdateNode(selectedNode.id) { it.copy(exposure = v) } }
                CompSlider("Contrast", selectedNode.contrast, 0.2f..2.2f, "x") { v -> onUpdateNode(selectedNode.id) { it.copy(contrast = v) } }
                CompSlider("Saturation", selectedNode.saturation, 0f..2.2f, "x") { v -> onUpdateNode(selectedNode.id) { it.copy(saturation = v) } }
                CompSlider("Red Balance", selectedNode.balanceR, 0.5f..1.5f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(balanceR = v) } }
                CompSlider("Green Balance", selectedNode.balanceG, 0.5f..1.5f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(balanceG = v) } }
                CompSlider("Blue Balance", selectedNode.balanceB, 0.5f..1.5f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(balanceB = v) } }
              }
              CompNodeType.GLOW_BLOOM -> {
                CompSlider("Threshold", selectedNode.threshold, 0.1f..0.98f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(threshold = v) } }
                CompSlider("Intensity", selectedNode.intensity, 0f..2f, "x") { v -> onUpdateNode(selectedNode.id) { it.copy(intensity = v) } }
                CompSlider("Radius", selectedNode.radius.toFloat(), 2f..12f, " px") { v -> onUpdateNode(selectedNode.id) { it.copy(radius = v.roundToInt()) } }
              }
              CompNodeType.BLUR -> {
                CompSlider("Blur Radius", selectedNode.radius.toFloat(), 1f..14f, " px") { v -> onUpdateNode(selectedNode.id) { it.copy(radius = v.roundToInt()) } }
              }
              CompNodeType.SHARPEN -> {
                CompSlider("Sharpen Amount", selectedNode.intensity, 0f..2f, "x") { v -> onUpdateNode(selectedNode.id) { it.copy(intensity = v) } }
              }
              CompNodeType.VIGNETTE -> {
                CompSlider("Strength", selectedNode.vignetteStrength, 0f..1f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(vignetteStrength = v) } }
                CompSlider("Softness", selectedNode.vignetteSoftness, 0.05f..1f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(vignetteSoftness = v) } }
              }
              CompNodeType.ALPHA_CONTROL -> {
                CompSlider("Opacity", selectedNode.alphaScale, 0f..1f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(alphaScale = v) } }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                  Text("Invert Alpha", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                  Switch(
                    checked = selectedNode.invertAlpha,
                    onCheckedChange = { inv -> onUpdateNode(selectedNode.id) { it.copy(invertAlpha = inv) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = StudioBgDeep, checkedTrackColor = StudioCyan),
                  )
                }
              }
              CompNodeType.CHROMA_KEY -> {
                CompSlider("Similarity", selectedNode.keySimilarity, 0.05f..0.9f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(keySimilarity = v) } }
                CompSlider("Smoothness", selectedNode.keySmoothness, 0.01f..0.5f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(keySmoothness = v) } }
                CompSlider("Spill Cut", selectedNode.keySpill, 0f..1f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(keySpill = v) } }
              }
              CompNodeType.ROTO_MASK -> {
                CompSlider("Mask Radius", selectedNode.maskRadius, 0.08f..0.8f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(maskRadius = v) } }
                CompSlider("Feather", selectedNode.maskFeather, 0.01f..0.35f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(maskFeather = v) } }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                  Text("Invert Mask", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                  Switch(
                    checked = selectedNode.maskInvert,
                    onCheckedChange = { inv -> onUpdateNode(selectedNode.id) { it.copy(maskInvert = inv) } },
                    colors = SwitchDefaults.colors(checkedThumbColor = StudioBgDeep, checkedTrackColor = StudioCyan),
                  )
                }
              }
              CompNodeType.LENS_EFFECTS -> {
                CompSlider("Chroma Shift", selectedNode.lensAberration, 0f..0.03f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(lensAberration = v) } }
                CompSlider("Lens Flare", selectedNode.lensFlare, 0f..1.4f, "x") { v -> onUpdateNode(selectedNode.id) { it.copy(lensFlare = v) } }
                CompSlider("Film Grain", selectedNode.lensGrain, 0f..0.2f, "") { v -> onUpdateNode(selectedNode.id) { it.copy(lensGrain = v) } }
              }
              else -> Text("Connect output socket to an effect node to adjust the image.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CompSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, unit: String, onChange: (Float) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, modifier = Modifier.width(96.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
      modifier = Modifier.weight(1f).height(28.dp),
    )
    Text(String.format(Locale.US, "%.2f%s", value, unit), style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(58.dp))
  }
}

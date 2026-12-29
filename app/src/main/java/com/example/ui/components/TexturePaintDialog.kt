package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.engine.modeling.PaintBrushSettings
import com.example.engine.modeling.PaintBrushTool
import com.example.engine.modeling.PaintLayer
import com.example.engine.modeling.TexturePaintEngine
import com.example.engine.render.GalleryMediaSaver
import com.example.engine.scene.TextureAsset
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

/**
 * Step 33 — Professional Texture Painting Dialog with Brush/Soft/Eraser/Smudge/Blur/
 * Noise/Speckle/Eyedropper tools, Size/Strength/Hardness/Opacity, Multi-Layers,
 * Resolution resize, Undo/Redo, and PNG Export.
 */
@Composable
fun TexturePaintDialog(
  texture: TextureAsset,
  onStrokeCommitted: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val palette = remember { TexturePaintEngine.DEFAULT_PALETTE.map { Color(it) } }
  var selectedTool by remember { mutableStateOf(PaintBrushTool.ROUND) }
  var brushColor by remember { mutableStateOf(palette.first()) }
  var brushSize by remember { mutableFloatStateOf(26f) }
  var strength by remember { mutableFloatStateOf(0.85f) }
  var hardness by remember { mutableFloatStateOf(0.75f) }
  var opacity by remember { mutableFloatStateOf(1.0f) }
  var exportStatus by remember { mutableStateOf<String?>(null) }

  val initialSize = remember(texture.id) { texture.bitmap.width.coerceIn(128, 1024) }
  var resolution by remember { mutableIntStateOf(initialSize) }
  val layers = remember(texture.id) {
    mutableStateListOf(
      PaintLayer(
        name = "Base",
        bitmap = texture.bitmap.copy(Bitmap.Config.ARGB_8888, true),
        opacity = 1f,
        visible = true,
      )
    )
  }
  var activeLayerIndex by remember { mutableIntStateOf(0) }
  var redrawTick by remember { mutableIntStateOf(0) }
  var lastPt by remember { mutableStateOf<Offset?>(null) }
  val undoBitmaps = remember { mutableStateListOf<Pair<Int, Bitmap>>() }
  val redoBitmaps = remember { mutableStateListOf<Pair<Int, Bitmap>>() }

  val activeLayer = layers.getOrNull(activeLayerIndex) ?: layers.firstOrNull()

  fun flushCompositeToTexture() {
    val dst = texture.bitmap
    if (dst.isRecycled || !dst.isMutable) return
    val comp = TexturePaintEngine.compositeLayers(layers, dst.width, dst.height)
    val canvas = AndroidCanvas(dst)
    dst.eraseColor(android.graphics.Color.TRANSPARENT)
    canvas.drawBitmap(comp, 0f, 0f, null)
    comp.recycle()
    redrawTick++
    onStrokeCommitted()
  }

  fun saveUndo() {
    val layer = activeLayer ?: return
    if (!layer.bitmap.isRecycled) {
      undoBitmaps.add(activeLayerIndex to layer.bitmap.copy(Bitmap.Config.ARGB_8888, false))
      if (undoBitmaps.size > TexturePaintEngine.MAX_UNDO_SNAPSHOTS) undoBitmaps.removeAt(0)
      redoBitmaps.clear()
    }
  }

  fun applyPaint(xNorm: Float, yNorm: Float, isDrag: Boolean) {
    val layer = activeLayer ?: return
    if (layer.bitmap.isRecycled || !layer.bitmap.isMutable) return
    val px = xNorm.coerceIn(0f, 1f) * (layer.bitmap.width - 1)
    val py = yNorm.coerceIn(0f, 1f) * (layer.bitmap.height - 1)
    val prev = if (isDrag) lastPt ?: Offset(px, py) else Offset(px, py)
    val settings = PaintBrushSettings(
      tool = selectedTool,
      colorArgb = brushColor.toArgb(),
      sizePx = brushSize,
      strength = strength,
      hardness = hardness,
      opacity = opacity,
    )
    val sampled = TexturePaintEngine.applyDab(layer.bitmap, px, py, prev.x, prev.y, settings)
    if (sampled != null) {
      brushColor = Color(sampled)
      selectedTool = PaintBrushTool.ROUND
      exportStatus = "Sampled color"
    } else {
      flushCompositeToTexture()
    }
    lastPt = Offset(px, py)
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth(0.95f)
        .border(1.dp, StudioBorderBright, RoundedCornerShape(16.dp)),
      shape = RoundedCornerShape(16.dp),
      color = StudioPanelSolid,
    ) {
      Column(
        modifier = Modifier
          .padding(12.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Header with Undo/Redo/Fill/Export PNG/Close
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.Brush, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(6.dp))
          Text(
            text = "${stringResource(R.string.action_paint_texture)} — ${texture.name}",
            style = MaterialTheme.typography.titleSmall,
            color = StudioTextPrimary,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val (idx, snap) = undoBitmaps.removeLastOrNull() ?: return@IconButton
              val target = layers.getOrNull(idx) ?: return@IconButton
              redoBitmaps.add(idx to target.bitmap.copy(Bitmap.Config.ARGB_8888, false))
              target.bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
              AndroidCanvas(target.bitmap).drawBitmap(snap, 0f, 0f, null)
              flushCompositeToTexture()
            },
            enabled = undoBitmaps.isNotEmpty(),
            modifier = Modifier.testTag("paint_undo_btn"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", tint = if (undoBitmaps.isNotEmpty()) StudioTextPrimary else StudioTextMuted)
          }
          IconButton(
            onClick = {
              val (idx, snap) = redoBitmaps.removeLastOrNull() ?: return@IconButton
              val target = layers.getOrNull(idx) ?: return@IconButton
              undoBitmaps.add(idx to target.bitmap.copy(Bitmap.Config.ARGB_8888, false))
              target.bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
              AndroidCanvas(target.bitmap).drawBitmap(snap, 0f, 0f, null)
              flushCompositeToTexture()
            },
            enabled = redoBitmaps.isNotEmpty(),
            modifier = Modifier.testTag("paint_redo_btn"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo", tint = if (redoBitmaps.isNotEmpty()) StudioTextPrimary else StudioTextMuted)
          }
          IconButton(
            onClick = {
              saveUndo()
              activeLayer?.bitmap?.eraseColor(brushColor.toArgb())
              flushCompositeToTexture()
            },
            modifier = Modifier.testTag("paint_fill_btn"),
          ) {
            Icon(Icons.Rounded.FormatColorFill, contentDescription = "Fill Layer", tint = StudioTextSecondary)
          }
          IconButton(
            onClick = {
              val out = TexturePaintEngine.compositeLayers(layers, texture.bitmap.width, texture.bitmap.height)
              val saved = GalleryMediaSaver.savePngToGallery(context, out, "polyforge_tex_${texture.name.replace(" ", "_")}.png")
              out.recycle()
              exportStatus = if (saved.isSuccess) "Exported PNG to Gallery" else "Export failed: ${saved.exceptionOrNull()?.message}"
            },
            modifier = Modifier.testTag("paint_export_png_btn"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = "Export PNG", tint = StudioCyan)
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = StudioTextSecondary)
          }
        }

        exportStatus?.let {
          Text(it, style = StudioMonoStyle, color = StudioCyan)
        }

        // Tool Strip
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          PaintBrushTool.entries.forEach { tool ->
            val sel = selectedTool == tool
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(7.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                .clickable { selectedTool = tool }
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("paint_tool_${tool.name.lowercase()}"),
              contentAlignment = Alignment.Center,
            ) {
              Text(tool.label, fontSize = 11.sp, color = if (sel) StudioOrange else StudioTextPrimary)
            }
          }
        }

        // Paintable Composited Canvas
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1A1D24))
            .border(1.dp, StudioBorderBright, RoundedCornerShape(10.dp))
            .pointerInput(selectedTool, brushColor, brushSize, strength, hardness, opacity, activeLayerIndex) {
              detectTapGestures { offset ->
                if (selectedTool != PaintBrushTool.EYEDROPPER) saveUndo()
                lastPt = null
                applyPaint(offset.x / size.width.coerceAtLeast(1), offset.y / size.height.coerceAtLeast(1), false)
              }
            }
            .pointerInput(selectedTool, brushColor, brushSize, strength, hardness, opacity, activeLayerIndex) {
              detectDragGestures(
                onDragStart = { offset ->
                  if (selectedTool != PaintBrushTool.EYEDROPPER) saveUndo()
                  lastPt = null
                  applyPaint(offset.x / size.width.coerceAtLeast(1), offset.y / size.height.coerceAtLeast(1), false)
                },
                onDrag = { change, _ ->
                  change.consume()
                  applyPaint(change.position.x / size.width.coerceAtLeast(1), change.position.y / size.height.coerceAtLeast(1), true)
                },
                onDragEnd = { lastPt = null },
                onDragCancel = { lastPt = null },
              )
            },
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            if (redrawTick >= 0 && !texture.bitmap.isRecycled) {
              drawImage(
                image = texture.bitmap.asImageBitmap(),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
              )
            }
          }
        }

        // Palette Swatches
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          palette.forEach { col ->
            val selected = col == brushColor
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(28.dp)
                .clip(CircleShape)
                .background(col)
                .border(if (selected) 2.5.dp else 1.dp, if (selected) Color.White else StudioBorderBright, CircleShape)
                .clickable { brushColor = col },
            )
          }
        }

        // Brush Controls
        PaintSliderRow("Size", brushSize, 4f..96f, "${brushSize.toInt()}px") { brushSize = it }
        PaintSliderRow("Strength", strength, 0.05f..1f, "${(strength * 100).toInt()}%") { strength = it }
        PaintSliderRow("Hardness", hardness, 0.05f..1f, "${(hardness * 100).toInt()}%") { hardness = it }
        PaintSliderRow("Opacity", opacity, 0.05f..1f, "${(opacity * 100).toInt()}%") { opacity = it }

        // Layers Panel
        Surface(shape = RoundedCornerShape(8.dp), color = StudioSurface, border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder)) {
          Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text("Layers (${layers.size})", style = MaterialTheme.typography.labelLarge, color = StudioTextSecondary)
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TexturePaintEngine.SUPPORTED_RESOLUTIONS.forEach { res ->
                  val sel = resolution == res
                  Box(
                    modifier = Modifier
                      .minimumInteractiveComponentSize()
                      .clip(RoundedCornerShape(4.dp))
                      .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                      .clickable {
                        resolution = res
                        exportStatus = "Layer target ${res}px (active canvas ${texture.bitmap.width}px)"
                      }
                      .padding(horizontal = 6.dp, vertical = 3.dp),
                  ) { Text("${res}", fontSize = 10.sp, color = if (sel) StudioOrange else StudioTextMuted) }
                }
                IconButton(
                  onClick = {
                    if (layers.size < 6) {
                      layers.add(TexturePaintEngine.createLayer("Layer ${layers.size + 1}", texture.bitmap.width, texture.bitmap.height))
                      activeLayerIndex = layers.lastIndex
                    }
                  },
                  modifier = Modifier.testTag("paint_add_layer_btn"),
                ) {
                  Icon(Icons.Rounded.Add, contentDescription = "Add Layer", tint = StudioOrange, modifier = Modifier.size(18.dp))
                }
              }
            }
            layers.forEachIndexed { idx, layer ->
              val isAct = idx == activeLayerIndex
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(5.dp))
                  .background(if (isAct) StudioOrangeDim else StudioSurfaceElevated)
                  .clickable { activeLayerIndex = idx }
                  .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                IconButton(onClick = {
                  layers[idx] = layer.copy(visible = !layer.visible)
                  flushCompositeToTexture()
                }) {
                  Icon(if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, contentDescription = "Toggle Layer", tint = if (layer.visible) StudioTextPrimary else StudioTextMuted, modifier = Modifier.size(16.dp))
                }
                Text(layer.name, fontSize = 11.sp, color = if (isAct) StudioOrange else StudioTextPrimary, modifier = Modifier.weight(1f))
                if (layers.size > 1) {
                  IconButton(onClick = {
                    layers.removeAt(idx)
                    activeLayerIndex = (activeLayerIndex).coerceIn(0, layers.lastIndex)
                    flushCompositeToTexture()
                  }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Layer", tint = StudioTextMuted, modifier = Modifier.size(16.dp))
                  }
                }
              }
            }
          }
        }

        Button(
          onClick = onDismiss,
          modifier = Modifier.fillMaxWidth().height(46.dp),
          shape = RoundedCornerShape(10.dp),
          colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
        ) {
          Text(stringResource(R.string.action_done), style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}

@Composable
private fun PaintSliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, onChange: (Float) -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, modifier = Modifier.width(60.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      modifier = Modifier.weight(1f),
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange, inactiveTrackColor = StudioSurfaceElevated),
    )
    Text(display, style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(42.dp))
  }
}

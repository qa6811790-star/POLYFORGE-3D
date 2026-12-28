package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatColorFill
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.engine.scene.TextureAsset
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun TexturePaintDialog(
  texture: TextureAsset,
  onStrokeCommitted: () -> Unit,
  onDismiss: () -> Unit,
) {
  val palette = remember {
    listOf(
      Color(0xFFF57C32), Color(0xFF3B9EFF), Color(0xFFE8505B), Color(0xFF44C47C),
      Color(0xFFFFD14D), Color(0xFFECEFF4), Color(0xFF6B7280), Color(0xFF14161A),
    )
  }
  var brushColor by remember { mutableStateOf(palette.first()) }
  var brushSize by remember { mutableFloatStateOf(26f) }
  var redrawTick by remember { mutableIntStateOf(0) }
  var lastPt by remember { mutableStateOf<Offset?>(null) }
  val undoBitmaps = remember { mutableStateListOf<Bitmap>() }

  fun saveUndo() {
    if (!texture.bitmap.isRecycled) {
      undoBitmaps.add(texture.bitmap.copy(Bitmap.Config.ARGB_8888, false))
      if (undoBitmaps.size > 12) undoBitmaps.removeAt(0)
    }
  }

  fun paintAt(xNorm: Float, yNorm: Float, connectFromLast: Boolean) {
    val bmp = texture.bitmap
    if (bmp.isRecycled || !bmp.isMutable) return
    val canvas = AndroidCanvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = brushColor.toArgb()
      style = Paint.Style.STROKE
      strokeWidth = brushSize
      strokeCap = Paint.Cap.ROUND
      strokeJoin = Paint.Join.ROUND
    }
    val px = xNorm.coerceIn(0f, 1f) * bmp.width
    val py = yNorm.coerceIn(0f, 1f) * bmp.height
    val prev = lastPt
    if (connectFromLast && prev != null) {
      canvas.drawLine(prev.x, prev.y, px, py, paint)
    } else {
      paint.style = Paint.Style.FILL
      canvas.drawCircle(px, py, brushSize * 0.5f, paint)
    }
    lastPt = Offset(px, py)
    redrawTick++
    onStrokeCommitted()
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth(0.94f)
        .border(1.dp, StudioBorderBright, RoundedCornerShape(16.dp)),
      shape = RoundedCornerShape(16.dp),
      color = StudioPanelSolid,
    ) {
      Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.Brush, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text(
            text = "${stringResource(R.string.action_paint_texture)} — ${texture.name}",
            style = MaterialTheme.typography.titleMedium,
            color = StudioTextPrimary,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val prev = undoBitmaps.removeLastOrNull()
              if (prev != null && !texture.bitmap.isRecycled) {
                AndroidCanvas(texture.bitmap).drawBitmap(prev, 0f, 0f, null)
                redrawTick++
                onStrokeCommitted()
              }
            },
            enabled = undoBitmaps.isNotEmpty(),
          ) {
            Icon(
              Icons.AutoMirrored.Rounded.Undo,
              contentDescription = stringResource(R.string.action_undo),
              tint = if (undoBitmaps.isNotEmpty()) StudioTextPrimary else StudioTextSecondary.copy(alpha = 0.4f),
            )
          }
          IconButton(onClick = {
            saveUndo()
            AndroidCanvas(texture.bitmap).drawColor(brushColor.toArgb())
            redrawTick++
            onStrokeCommitted()
          }) {
            Icon(Icons.Rounded.FormatColorFill, contentDescription = "Fill", tint = StudioTextSecondary)
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = StudioTextSecondary)
          }
        }

        // Paintable Bitmap Canvas
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, StudioBorderBright, RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
              detectTapGestures { offset ->
                saveUndo()
                lastPt = null
                paintAt(offset.x / size.width, offset.y / size.height, false)
              }
            }
            .pointerInput(Unit) {
              detectDragGestures(
                onDragStart = { offset ->
                  saveUndo()
                  lastPt = null
                  paintAt(offset.x / size.width, offset.y / size.height, false)
                },
                onDrag = { change, _ ->
                  change.consume()
                  paintAt(change.position.x / size.width, change.position.y / size.height, true)
                },
                onDragEnd = { lastPt = null },
                onDragCancel = { lastPt = null },
              )
            },
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            // Reference redrawTick so Compose repaints immediately after each touch stroke
            if (redrawTick >= 0 && !texture.bitmap.isRecycled) {
              drawImage(
                image = texture.bitmap.asImageBitmap(),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
              )
            }
          }
        }

        // Color Palette Row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          palette.forEach { col ->
            val selected = col == brushColor
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(32.dp)
                .clip(CircleShape)
                .background(col)
                .border(
                  width = if (selected) 2.5.dp else 1.dp,
                  color = if (selected) Color.White else StudioBorderBright,
                  shape = CircleShape,
                )
                .clickable { brushColor = col },
            )
          }
        }

        // Brush size slider
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
          Text("Brush", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
          Spacer(Modifier.width(10.dp))
          Slider(
            value = brushSize,
            onValueChange = { brushSize = it },
            valueRange = 4f..96f,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
              thumbColor = StudioOrange,
              activeTrackColor = StudioOrange,
              inactiveTrackColor = StudioSurfaceElevated,
            ),
          )
          Spacer(Modifier.width(8.dp))
          Text("${brushSize.toInt()}px", style = StudioMonoStyle, color = StudioTextPrimary)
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

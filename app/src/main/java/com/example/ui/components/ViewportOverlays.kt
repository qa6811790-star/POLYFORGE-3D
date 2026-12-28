package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.engine.scene.CameraPreset
import com.example.engine.scene.OrbitCameraState
import com.example.engine.scene.ShadingMode
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Interactive Blender-style 3D orientation axis triad synced live to the viewport camera.
 * Tap X, Y, or Z orbs to smoothly snap to Right, Top, or Front camera views.
 */
@Composable
fun OrientationAxisGizmo(
  cameraState: OrbitCameraState,
  onSelectPreset: (CameraPreset) -> Unit,
  modifier: Modifier = Modifier,
) {
  val textMeasurer: TextMeasurer = rememberTextMeasurer()
  val yaw = Math.toRadians(cameraState.yawDeg.toDouble())
  val pitch = Math.toRadians(cameraState.pitchDeg.toDouble())

  fun projectAxis(vx: Float, vy: Float, vz: Float): Triple<Float, Float, Float> {
    // Rotate by -yaw around Y, then +pitch around X
    val cosY = cos(-yaw).toFloat(); val sinY = sin(-yaw).toFloat()
    val x1 = vx * cosY + vz * sinY
    val z1 = -vx * sinY + vz * cosY
    val cosP = cos(pitch).toFloat(); val sinP = sin(pitch).toFloat()
    val y2 = vy * cosP - z1 * sinP
    val z2 = vy * sinP + z1 * cosP
    return Triple(x1, -y2, z2)
  }

  val axes = listOf(
    Triple("X", AxisRed, CameraPreset.RIGHT) to projectAxis(1f, 0f, 0f),
    Triple("Y", AxisGreen, CameraPreset.TOP) to projectAxis(0f, 1f, 0f),
    Triple("Z", AxisBlue, CameraPreset.FRONT) to projectAxis(0f, 0f, 1f),
    Triple("-X", AxisRed.copy(alpha = 0.45f), CameraPreset.LEFT) to projectAxis(-1f, 0f, 0f),
    Triple("-Y", AxisGreen.copy(alpha = 0.45f), CameraPreset.BOTTOM) to projectAxis(0f, -1f, 0f),
    Triple("-Z", AxisBlue.copy(alpha = 0.45f), CameraPreset.BACK) to projectAxis(0f, 0f, -1f),
  ).sortedBy { it.second.third }

  Box(
    modifier = modifier
      .size(86.dp)
      .clip(CircleShape)
      .background(StudioPanel.copy(alpha = 0.65f))
      .border(1.dp, StudioBorder.copy(alpha = 0.7f), CircleShape)
      .pointerInput(cameraState) {
        detectTapGestures { tap ->
          val cx = size.width * 0.5f
          val cy = size.height * 0.5f
          val radius = size.width * 0.34f
          var bestPreset: CameraPreset? = null
          var bestDist = 28f * density
          for ((meta, proj) in axes) {
            val px = cx + proj.first * radius
            val py = cy + proj.second * radius
            val d = hypot(tap.x - px, tap.y - py)
            if (d < bestDist) {
              bestDist = d
              bestPreset = meta.third
            }
          }
          onSelectPreset(bestPreset ?: CameraPreset.PERSPECTIVE)
        }
      }
      .testTag("axis_gizmo_widget"),
  ) {
    Canvas(modifier = Modifier.matchParentSize()) {
      val cx = size.width * 0.5f
      val cy = size.height * 0.5f
      val radius = size.width * 0.34f
      val center = Offset(cx, cy)

      for ((meta, proj) in axes) {
        val (label, color, _) = meta
        val isPositive = !label.startsWith("-")
        val end = Offset(cx + proj.first * radius, cy + proj.second * radius)
        if (isPositive) {
          drawLine(
            color = color.copy(alpha = 0.85f),
            start = center,
            end = end,
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
          )
        }
        val dotRadius = if (isPositive) 9.5.dp.toPx() else 5.5.dp.toPx()
        drawCircle(color = color, radius = dotRadius, center = end)
        if (isPositive) {
          val measured = textMeasurer.measure(
            text = label,
            style = TextStyle(
              fontFamily = JetBrainsMonoFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 10.sp,
              color = Color(0xFF121418),
            ),
          )
          drawText(
            textLayoutResult = measured,
            topLeft = Offset(end.x - measured.size.width * 0.5f, end.y - measured.size.height * 0.5f),
          )
        }
      }
    }
  }
}

@Composable
fun ViewportStatsOverlay(
  fps: Int,
  objectCount: Int,
  triangleCount: Int,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .border(1.dp, StudioBorder.copy(alpha = 0.7f), RoundedCornerShape(8.dp)),
    color = StudioPanel.copy(alpha = 0.78f),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      StatBadge(label = "FPS", value = fps.toString())
      StatBadge(label = "OBJ", value = objectCount.toString())
      StatBadge(label = "TRI", value = formatCount(triangleCount))
    }
  }
}

@Composable
private fun StatBadge(label: String, value: String) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = StudioTextMuted,
    )
    Spacer(Modifier.width(3.dp))
    Text(
      text = value,
      style = MaterialTheme.typography.labelSmall,
      color = StudioTextPrimary,
    )
  }
}

@Composable
fun ShadingModeSwitcher(
  shadingMode: ShadingMode,
  onSelectMode: (ShadingMode) -> Unit,
  onResetCamera: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .border(1.dp, StudioBorder, RoundedCornerShape(10.dp)),
    color = StudioPanel,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ShadingChip(
        label = "Solid",
        selected = shadingMode == ShadingMode.SOLID,
        testTag = "shading_solid_button",
        onClick = { onSelectMode(ShadingMode.SOLID) },
      )
      ShadingChip(
        label = "Mat",
        selected = shadingMode == ShadingMode.MATERIAL,
        testTag = "shading_material_button",
        onClick = { onSelectMode(ShadingMode.MATERIAL) },
      )
      ShadingChip(
        label = "Wire",
        selected = shadingMode == ShadingMode.WIREFRAME,
        testTag = "shading_wire_button",
        onClick = { onSelectMode(ShadingMode.WIREFRAME) },
      )
      Box(
        modifier = Modifier
          .padding(horizontal = 2.dp)
          .size(width = 1.dp, height = 18.dp)
          .background(StudioBorder),
      )
      Box(
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(8.dp))
          .clickable(onClick = onResetCamera)
          .padding(horizontal = 8.dp, vertical = 6.dp)
          .testTag("reset_camera_button"),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Refresh,
          contentDescription = stringResource(R.string.action_reset_camera),
          tint = StudioTextSecondary,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

@Composable
private fun ShadingChip(
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(7.dp))
      .background(if (selected) StudioOrangeDim else Color.Transparent)
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 6.dp)
      .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = if (selected) StudioOrange else StudioTextSecondary,
      maxLines = 1,
    )
  }
}

@Composable
fun StatusToastBanner(
  message: String?,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = !message.isNullOrBlank(),
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioPanel,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange.copy(alpha = 0.45f)),
      shadowElevation = 6.dp,
    ) {
      Text(
        text = message.orEmpty(),
        style = MaterialTheme.typography.labelMedium,
        color = StudioTextPrimary,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      )
    }
  }
}

@Composable
fun CameraViewQuickStrip(
  onSelectPreset: (CameraPreset) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier
      .clip(RoundedCornerShape(10.dp))
      .border(1.dp, StudioBorder, RoundedCornerShape(10.dp)),
    color = StudioPanel,
  ) {
    Column(
      modifier = Modifier.padding(4.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        MiniViewChip("Front") { onSelectPreset(CameraPreset.FRONT) }
        MiniViewChip("Right") { onSelectPreset(CameraPreset.RIGHT) }
        MiniViewChip("Top") { onSelectPreset(CameraPreset.TOP) }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        MiniViewChip("Back") { onSelectPreset(CameraPreset.BACK) }
        MiniViewChip("Left") { onSelectPreset(CameraPreset.LEFT) }
        MiniViewChip("Persp") { onSelectPreset(CameraPreset.PERSPECTIVE) }
      }
    }
  }
}

@Composable
private fun MiniViewChip(label: String, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(6.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 7.dp, vertical = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = StudioTextSecondary,
      maxLines = 1,
    )
  }
}

private fun formatCount(count: Int): String = when {
  count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000f)
  count >= 1_000 -> String.format("%.1fk", count / 1_000f)
  else -> count.toString()
}

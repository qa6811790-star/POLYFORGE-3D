package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Texture
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.scene.MaterialData
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlin.math.roundToInt

@Composable
fun MaterialEditorTab(
  sceneData: SceneData,
  activeMaterial: MaterialData?,
  selectedObject: SceneObject?,
  onSelectMaterial: (String) -> Unit,
  onCreateMaterial: () -> Unit,
  onAssignMaterial: (String) -> Unit,
  onUpdateMaterial: (baseColor: FloatArray?, metallic: Float?, roughness: Float?, opacity: Float?, normalScale: Float?, recordUndo: Boolean) -> Unit,
  onImportBaseTexture: () -> Unit,
  onImportNormalMap: () -> Unit,
  onRemoveTexture: (isNormalMap: Boolean) -> Unit,
  onOpenTexturePainter: () -> Unit,
  hasSelectedFaces: Boolean = false,
  onOpenMaterialLibrary: () -> Unit = {},
  onAssignMaterialToFaces: (String) -> Unit = {},
  onUpdateExtendedPbr: (specular: Float?, heightScale: Float?, aoStrength: Float?) -> Unit = { _, _, _ -> },
  modifier: Modifier = Modifier,
) {
  val materials = sceneData.materials.values.toList()
  val mat = activeMaterial ?: materials.firstOrNull()

  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Material Library Header
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Material Library", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(7.dp))
            .background(StudioSurfaceElevated)
            .border(1.dp, StudioBorderBright, RoundedCornerShape(7.dp))
            .clickable(onClick = onOpenMaterialLibrary)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag("open_material_library_button"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.Palette, contentDescription = null, tint = StudioTextPrimary, modifier = Modifier.size(14.dp))
          Spacer(Modifier.width(3.dp))
          Text("Library", style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
        }
        Row(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(7.dp))
            .background(StudioOrangeDim)
            .border(1.dp, StudioOrange.copy(alpha = 0.6f), RoundedCornerShape(7.dp))
            .clickable(onClick = onCreateMaterial)
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag("create_material_button"),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(14.dp))
          Spacer(Modifier.width(3.dp))
          Text("New", style = MaterialTheme.typography.labelMedium, color = StudioOrange)
        }
      }
    }

    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      items(materials, key = { it.id }) { m ->
        val selected = m.id == mat?.id
        Row(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) StudioOrangeDim else StudioSurface)
            .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
            .clickable { onSelectMaterial(m.id) }
            .padding(horizontal = 9.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Box(
            modifier = Modifier
              .size(12.dp)
              .clip(CircleShape)
              .background(
                Color(
                  red = m.baseColor.getOrElse(0) { 0.76f }.coerceIn(0f, 1f),
                  green = m.baseColor.getOrElse(1) { 0.78f }.coerceIn(0f, 1f),
                  blue = m.baseColor.getOrElse(2) { 0.82f }.coerceIn(0f, 1f),
                  alpha = 1f,
                )
              )
              .border(1.dp, StudioBorderBright, CircleShape),
          )
          Text(
            text = m.name,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) StudioOrange else StudioTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    if (mat == null) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Icon(Icons.Rounded.Palette, contentDescription = null, tint = StudioTextMuted, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(8.dp))
        Text("Create a material to start editing.", style = MaterialTheme.typography.bodyMedium, color = StudioTextSecondary)
      }
      return@Column
    }

    // Live Material Preview Sphere + Assign Button
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        MaterialPreviewSphere(
          material = mat,
          sceneData = sceneData,
          modifier = Modifier.size(68.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(mat.name, style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
          val hex = String.format(
            "#%02X%02X%02X",
            (mat.baseColor[0] * 255).roundToInt().coerceIn(0, 255),
            (mat.baseColor[1] * 255).roundToInt().coerceIn(0, 255),
            (mat.baseColor[2] * 255).roundToInt().coerceIn(0, 255),
          )
          Text("$hex  •  α ${(mat.opacity * 100).roundToInt()}%", style = StudioMonoStyle, color = StudioTextMuted)
          if (selectedObject != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Button(
                onClick = { onAssignMaterial(mat.id) },
                modifier = Modifier.height(32.dp).testTag("assign_material_button"),
                shape = RoundedCornerShape(7.dp),
                colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
              ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text("Assign", style = MaterialTheme.typography.labelMedium)
              }
              if (hasSelectedFaces) {
                OutlinedButton(
                  onClick = { onAssignMaterialToFaces(mat.id) },
                  modifier = Modifier.height(32.dp).testTag("assign_material_faces_button"),
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                  Text("Faces", style = MaterialTheme.typography.labelSmall, color = StudioOrange)
                }
              }
            }
          }
        }
      }
    }

    // Base Color Swatches + RGB Color Picker
    val swatches = listOf(
      floatArrayOf(0.76f, 0.78f, 0.82f, mat.opacity),
      floatArrayOf(0.95f, 0.49f, 0.20f, mat.opacity),
      floatArrayOf(0.24f, 0.62f, 0.96f, mat.opacity),
      floatArrayOf(0.27f, 0.77f, 0.49f, mat.opacity),
      floatArrayOf(0.91f, 0.31f, 0.36f, mat.opacity),
      floatArrayOf(0.98f, 0.80f, 0.29f, mat.opacity),
      floatArrayOf(0.65f, 0.38f, 0.92f, mat.opacity),
      floatArrayOf(0.18f, 0.20f, 0.24f, mat.opacity),
    )

    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.label_base_color), style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          swatches.take(4).forEach { col ->
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(col[0], col[1], col[2], 1f))
                .border(1.5.dp, StudioBorderBright, CircleShape)
                .clickable { onUpdateMaterial(col.copyOf(), null, null, null, null, true) },
            )
          }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          swatches.drop(4).forEach { col ->
            Box(
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(col[0], col[1], col[2], 1f))
                .border(1.5.dp, StudioBorderBright, CircleShape)
                .clickable { onUpdateMaterial(col.copyOf(), null, null, null, null, true) },
            )
          }
        }
        CompactSlider("R", mat.baseColor[0], Color(0xFFE8505B)) { r ->
          onUpdateMaterial(floatArrayOf(r, mat.baseColor[1], mat.baseColor[2], mat.baseColor[3]), null, null, null, null, false)
        }
        CompactSlider("G", mat.baseColor[1], Color(0xFF44C47C)) { g ->
          onUpdateMaterial(floatArrayOf(mat.baseColor[0], g, mat.baseColor[2], mat.baseColor[3]), null, null, null, null, false)
        }
        CompactSlider("B", mat.baseColor[2], Color(0xFF4A90F5)) { b ->
          onUpdateMaterial(floatArrayOf(mat.baseColor[0], mat.baseColor[1], b, mat.baseColor[3]), null, null, null, null, false)
        }
      }
    }

    // PBR Controls: Metallic, Roughness, Opacity, Normal Scale
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("PBR Properties", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        CompactSlider(stringResource(R.string.label_metallic), mat.metallic, StudioOrange) {
          onUpdateMaterial(null, it, null, null, null, false)
        }
        CompactSlider(stringResource(R.string.label_roughness), mat.roughness, StudioOrange) {
          onUpdateMaterial(null, null, it.coerceAtLeast(0.05f), null, null, false)
        }
        CompactSlider("Opacity", mat.opacity, StudioOrange) {
          onUpdateMaterial(null, null, null, it.coerceAtLeast(0.08f), null, false)
        }
        if (mat.normalTextureId != null) {
          CompactSlider("Normal", mat.normalScale, Color(0xFF7B8CFF), range = 0f..2f) {
            onUpdateMaterial(null, null, null, null, it, false)
          }
        }
        CompactSlider("Specular", mat.specular, StudioOrange) {
          onUpdateExtendedPbr(it, null, null)
        }
        CompactSlider("Height Scale", mat.heightScale, Color(0xFF4FD1C5)) {
          onUpdateExtendedPbr(null, it, null)
        }
        CompactSlider("AO Strength", mat.aoStrength, Color(0xFF9F7AEA)) {
          onUpdateExtendedPbr(null, null, it)
        }
      }
    }

    // Textures & Painting
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Textures & Maps", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)

        TextureSlotRow(
          label = "Base Color Map",
          textureName = mat.baseColorTextureId?.let { sceneData.textures[it]?.name },
          icon = Icons.Rounded.Image,
          onImport = onImportBaseTexture,
          onClear = { onRemoveTexture(false) },
        )
        TextureSlotRow(
          label = "Normal Map",
          textureName = mat.normalTextureId?.let { sceneData.textures[it]?.name },
          icon = Icons.Rounded.Texture,
          onImport = onImportNormalMap,
          onClear = { onRemoveTexture(true) },
        )

        OutlinedButton(
          onClick = onOpenTexturePainter,
          modifier = Modifier.fillMaxWidth().height(42.dp).testTag("open_texture_paint_button"),
          shape = RoundedCornerShape(9.dp),
          border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange.copy(alpha = 0.65f)),
        ) {
          Icon(Icons.Rounded.Brush, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.action_paint_texture), color = StudioOrange, style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}

@Composable
private fun MaterialPreviewSphere(
  material: MaterialData,
  sceneData: SceneData,
  modifier: Modifier = Modifier,
) {
  val baseCol = Color(
    red = material.baseColor.getOrElse(0) { 0.76f }.coerceIn(0f, 1f),
    green = material.baseColor.getOrElse(1) { 0.78f }.coerceIn(0f, 1f),
    blue = material.baseColor.getOrElse(2) { 0.82f }.coerceIn(0f, 1f),
    alpha = material.opacity.coerceIn(0f, 1f),
  )
  val texBmp = material.baseColorTextureId?.let { sceneData.textures[it]?.bitmap }

  Box(
    modifier = modifier
      .clip(CircleShape)
      .border(1.5.dp, StudioBorderBright, CircleShape),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      // Transparency checkerboard behind sphere
      val cell = size.width / 8f
      for (y in 0 until 8) {
        for (x in 0 until 8) {
          drawRect(
            color = if ((x + y) % 2 == 0) Color(0xFF2B303A) else Color(0xFF1D2128),
            topLeft = Offset(x * cell, y * cell),
            size = androidx.compose.ui.geometry.Size(cell, cell),
          )
        }
      }
      if (texBmp != null && !texBmp.isRecycled) {
        drawImage(
          image = texBmp.asImageBitmap(),
          dstOffset = IntOffset.Zero,
          dstSize = IntSize(size.width.toInt(), size.height.toInt()),
          alpha = material.opacity,
        )
      } else {
        drawCircle(color = baseCol)
      }

      // Metallic & roughness specular highlight gradient
      val specAlpha = ((1f - material.roughness * 0.72f) * (0.45f + material.metallic * 0.5f)).coerceIn(0.12f, 0.92f)
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            Color.White.copy(alpha = specAlpha),
            baseCol.copy(alpha = 0.08f),
            Color.Black.copy(alpha = 0.58f),
          ),
          center = Offset(size.width * 0.34f, size.height * 0.30f),
          radius = size.width * 0.78f,
        ),
      )
    }
  }
}

@Composable
private fun TextureSlotRow(
  label: String,
  textureName: String?,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  onImport: () -> Unit,
  onClear: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(8.dp))
      .background(StudioSurfaceElevated)
      .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
      .clickable(onClick = onImport)
      .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = if (textureName != null) StudioOrange else StudioTextMuted, modifier = Modifier.size(16.dp))
    Spacer(Modifier.width(8.dp))
    Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
      Text(label, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
      Text(
        text = textureName ?: "Tap to import image",
        style = MaterialTheme.typography.bodySmall,
        color = if (textureName != null) StudioOrange else StudioTextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    if (textureName != null) {
      IconButton(onClick = onClear) {
        Icon(Icons.Rounded.Close, contentDescription = "Remove texture", tint = StudioDanger, modifier = Modifier.size(16.dp))
      }
    }
  }
}

@Composable
private fun CompactSlider(
  label: String,
  value: Float,
  accent: Color,
  range: ClosedFloatingPointRange<Float> = 0f..1f,
  onValueChange: (Float) -> Unit,
) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
      Text(String.format("%.2f", value), style = StudioMonoStyle, color = StudioTextPrimary)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      modifier = Modifier.height(28.dp),
      colors = SliderDefaults.colors(
        thumbColor = accent,
        activeTrackColor = accent,
        inactiveTrackColor = StudioSurfaceElevated,
      ),
    )
  }
}

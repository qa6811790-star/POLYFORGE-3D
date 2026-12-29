package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.procedural.DistributionMode
import com.example.engine.procedural.ProceduralCategory
import com.example.engine.procedural.ProceduralKind
import com.example.engine.procedural.ProceduralParams
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlin.math.roundToInt
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProceduralGeneratorSheet(
  isGenerating: Boolean,
  onDismiss: () -> Unit,
  onGenerate: (ProceduralKind, ProceduralParams) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var selectedCategory by remember { mutableStateOf(ProceduralCategory.NATURE) }
  var selectedKind by remember { mutableStateOf(ProceduralKind.TERRAIN) }
  var params by remember { mutableStateOf(ProceduralParams()) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = StudioBgDeep,
    dragHandle = null,
  ) {
    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.88f)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioPanel)
          .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Procedural Generators", style = MaterialTheme.typography.titleMedium, color = StudioOrange)
        Spacer(Modifier.weight(1f))
        IconButton(
          onClick = { params = params.copy(seed = Random.nextInt(1, 9999)) },
          modifier = Modifier.testTag("proc_randomize_seed"),
        ) {
          Icon(Icons.Rounded.Casino, contentDescription = "Randomize seed", tint = StudioTextPrimary, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = "Close Procedural Generators", tint = StudioTextSecondary, modifier = Modifier.size(20.dp))
        }
      }

      // Category Tabs
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .background(StudioSurface)
          .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        ProceduralCategory.entries.forEach { cat ->
          val sel = cat == selectedCategory
          Box(
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(8.dp))
              .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
              .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
              .clickable {
                selectedCategory = cat
                ProceduralKind.entries.firstOrNull { it.category == cat }?.let { selectedKind = it }
              }
              .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(cat.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
          }
        }
      }

      // Generator Picker Strip
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        ProceduralKind.entries.filter { it.category == selectedCategory }.forEach { kind ->
          val sel = kind == selectedKind
          Surface(
            color = if (sel) StudioOrangeDim else StudioPanel,
            border = BorderStroke(1.dp, if (sel) StudioOrange else StudioBorder),
            shape = RoundedCornerShape(9.dp),
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clickable { selectedKind = kind }
              .testTag("proc_kind_${kind.name.lowercase()}"),
          ) {
            Text(
              kind.label,
              style = MaterialTheme.typography.labelMedium,
              color = if (sel) StudioOrange else StudioTextPrimary,
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
          }
        }
      }

      // Parameter Controls
      Column(
        modifier = Modifier
          .weight(1f)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        ProcSlider("Seed", params.seed.toFloat(), 1f..9999f, format = { "${it.roundToInt()}" }) {
          params = params.copy(seed = it.roundToInt())
        }
        ProcSlider("Density", params.density, 0.1f..1f) { params = params.copy(density = it) }
        ProcSlider("Scale", params.scale, 0.2f..4f) { params = params.copy(scale = it) }
        ProcSlider("Height", params.height, 0.3f..8f) { params = params.copy(height = it) }
        ProcSlider("Width", params.width, 0.8f..12f) { params = params.copy(width = it) }
        ProcSlider("Resolution", params.resolution.toFloat(), 6f..40f, format = { "${it.roundToInt()}" }) {
          params = params.copy(resolution = it.roundToInt())
        }
        ProcSlider("Random", params.randomness, 0f..1f) { params = params.copy(randomness = it) }
        ProcSlider("Rotate °", params.rotationDeg, 0f..360f, format = { "${it.roundToInt()}°" }) {
          params = params.copy(rotationDeg = it)
        }
        ProcSlider("Detail", params.detailLevel.toFloat(), 1f..5f, format = { "${it.roundToInt()}" }) {
          params = params.copy(detailLevel = it.roundToInt())
        }

        Text("Distribution Mode", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, modifier = Modifier.padding(top = 6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          DistributionMode.entries.forEach { mode ->
            val sel = params.distribution == mode
            Box(
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(7.dp))
                .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
                .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                .clickable { params = params.copy(distribution = mode) }
                .padding(vertical = 8.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(mode.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary)
            }
          }
        }
      }

      // Generate Action Footer
      Surface(color = StudioPanel, border = BorderStroke(1.dp, StudioBorder), modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column {
            Text(selectedKind.label, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
            Text("Seed ${params.seed} • Res ${params.resolution} • ${params.distribution.label}", style = StudioMonoStyle, color = StudioTextSecondary)
          }
          Button(
            onClick = { onGenerate(selectedKind, params) },
            enabled = !isGenerating,
            colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = StudioBgDeep),
            modifier = Modifier.testTag("proc_generate_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (isGenerating) "Building…" else "Generate", style = MaterialTheme.typography.labelLarge)
          }
        }
      }
    }
  }
}

@Composable
private fun ProcSlider(
  label: String,
  value: Float,
  range: ClosedFloatingPointRange<Float>,
  format: (Float) -> String = { String.format("%.2f", it) },
  onChange: (Float) -> Unit,
) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.width(74.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      modifier = Modifier.weight(1f),
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange),
    )
    Text(format(value), style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(48.dp))
  }
}

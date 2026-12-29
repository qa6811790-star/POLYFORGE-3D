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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.scene.SceneObject
import com.example.engine.vfx.ChromaKeySettings
import com.example.engine.vfx.LensEffectsSettings
import com.example.engine.vfx.MaskShapeType
import com.example.engine.vfx.MotionTrackResult
import com.example.engine.vfx.RotoMask
import com.example.engine.vfx.VfxCache
import com.example.engine.vfx.VfxEmitter
import com.example.engine.vfx.VfxPreset
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

/**
 * Step 46 – Professional VFX Studio Sheet.
 * Supports multi-emitter particle rigs attached to animated scene objects, deterministic timeline baking/cache,
 * chroma key / rotoscoping masks, 2D SAD motion tracking status, and preset JSON persistence.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VfxStudioSheet(
  emitters: List<VfxEmitter>,
  sceneObjects: List<SceneObject>,
  vfxCache: VfxCache?,
  isBaking: Boolean,
  bakeProgress: Float,
  scrubFrame: Int,
  chromaSettings: ChromaKeySettings,
  rotoMask: RotoMask,
  lensSettings: LensEffectsSettings,
  lastTrackResult: MotionTrackResult?,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onAddEmitter: (VfxPreset) -> Unit,
  onUpdateEmitter: (VfxEmitter) -> Unit,
  onDeleteEmitter: (String) -> Unit,
  onBakeEmitter: (VfxEmitter) -> Unit,
  onCancelBake: () -> Unit,
  onScrubCache: (Int) -> Unit,
  onClearCache: () -> Unit,
  onUpdateChroma: (ChromaKeySettings) -> Unit,
  onUpdateMask: (RotoMask) -> Unit,
  onUpdateLens: (LensEffectsSettings) -> Unit,
  onRun2DTrackDemo: () -> Unit,
  onSavePresetsJson: () -> Unit,
  onLoadPresetsJson: () -> Unit,
  onOpenCompositor: () -> Unit,
) {
  var activeTab by remember { mutableIntStateOf(0) }
  var selectedEmitterId by remember(emitters) { mutableStateOf(emitters.firstOrNull()?.id) }
  val selectedEmitter = emitters.firstOrNull { it.id == selectedEmitterId } ?: emitters.firstOrNull()

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = StudioPanelSolid,
    contentColor = StudioTextPrimary,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(20.dp))
          Text("VFX Studio", style = MaterialTheme.typography.titleLarge, color = StudioTextPrimary)
        }
        IconButton(onClick = onDismiss, modifier = Modifier.testTag("vfx_close_button")) {
          Icon(Icons.Rounded.Close, contentDescription = "Close VFX Studio", tint = StudioTextSecondary)
        }
      }

      // Tabs
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        VfxTabChip("Emitters", activeTab == 0, "vfx_tab_emitters", Modifier.weight(1f)) { activeTab = 0 }
        VfxTabChip("Key & Mask", activeTab == 1, "vfx_tab_mask", Modifier.weight(1f)) { activeTab = 1 }
        VfxTabChip("Tracking", activeTab == 2, "vfx_tab_track", Modifier.weight(1f)) { activeTab = 2 }
        VfxTabChip("Presets", activeTab == 3, "vfx_tab_presets", Modifier.weight(1f)) { activeTab = 3 }
      }

      statusMessage?.let {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = StudioCyanDim,
          border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f)),
        ) {
          Text(it, style = StudioMonoStyle, color = StudioCyan, modifier = Modifier.fillMaxWidth().padding(8.dp))
        }
      }

      Column(
        modifier = Modifier.fillMaxWidth().height(430.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        when (activeTab) {
          0 -> {
            // Honest capability notice
            VfxNoteBanner("Real-time GLES 2.0 particle emitters with deterministic timeline caching. Volumetric OpenVDB & offline ray-traced smoke require desktop/offline compute.")

            // Quick add preset row
            Text("Add Emitter Preset", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              listOf(
                VfxPreset.FIRE, VfxPreset.SMOKE, VfxPreset.EXPLOSION,
                VfxPreset.SPARKS, VfxPreset.MAGIC, VfxPreset.ENERGY,
                VfxPreset.LIGHTNING, VfxPreset.ELECTRIC,
              ).forEach { preset ->
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = StudioSurfaceElevated,
                  border = BorderStroke(1.dp, StudioBorder),
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onAddEmitter(preset) }
                    .testTag("vfx_add_${preset.name.lowercase()}"),
                ) {
                  Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(preset.label, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                  }
                }
              }
            }

            // Emitter List
            emitters.forEach { emitter ->
              val isSel = emitter.id == selectedEmitter?.id
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSel) StudioOrangeDim else StudioSurface,
                border = BorderStroke(1.dp, if (isSel) StudioOrange else StudioBorder),
                modifier = Modifier.fillMaxWidth().clickable { selectedEmitterId = emitter.id },
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(emitter.name, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val attachedName = sceneObjects.firstOrNull { it.id == emitter.attachedObjectId }?.name ?: "World Origin"
                    Text("${emitter.preset.label} • ${emitter.particleCount}p • $attachedName", style = StudioMonoStyle, color = StudioTextSecondary)
                  }
                  Switch(
                    checked = emitter.enabled,
                    onCheckedChange = { onUpdateEmitter(emitter.copy(enabled = it)) },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF14161A), checkedTrackColor = StudioOrange),
                  )
                  IconButton(onClick = { onDeleteEmitter(emitter.id) }, modifier = Modifier.testTag("vfx_delete_${emitter.id}")) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete ${emitter.name}", tint = StudioDanger)
                  }
                }
              }
            }

            if (emitters.isEmpty()) {
              Text("No emitters yet. Tap any preset above to spawn particles.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
            }

            // Selected emitter controls + object attachment + bake cache
            selectedEmitter?.let { em ->
              VfxCard("Selected Emitter: ${em.name}") {
                Text("Attach to Scene Object", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
                Row(
                  modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  VfxPill("World", em.attachedObjectId == null) { onUpdateEmitter(em.copy(attachedObjectId = null)) }
                  sceneObjects.forEach { obj ->
                    VfxPill(obj.name, em.attachedObjectId == obj.id) { onUpdateEmitter(em.copy(attachedObjectId = obj.id)) }
                  }
                }

                VfxSliderRow("Particles", em.particleCount.toFloat(), 32f..600f, "${em.particleCount}") {
                  onUpdateEmitter(em.copy(particleCount = it.toInt()))
                }
                VfxSliderRow("Speed", em.speed, 0.2f..2.5f, String.format("%.2f×", em.speed)) {
                  onUpdateEmitter(em.copy(speed = it))
                }
                VfxSliderRow("Intensity", em.intensity, 0.2f..2.0f, String.format("%.2f", em.intensity)) {
                  onUpdateEmitter(em.copy(intensity = it))
                }
                VfxSliderRow("Wind", em.windStrength, 0f..2.0f, String.format("%.2f", em.windStrength)) {
                  onUpdateEmitter(em.copy(windStrength = it))
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  if (isBaking) {
                    OutlinedButton(
                      onClick = onCancelBake,
                      modifier = Modifier.weight(1f).height(48.dp).testTag("vfx_cancel_bake_button"),
                      border = BorderStroke(1.dp, StudioDanger),
                    ) {
                      Icon(Icons.Rounded.Stop, contentDescription = null, tint = StudioDanger, modifier = Modifier.size(18.dp))
                      Spacer(Modifier.width(6.dp))
                      Text("Cancel Bake", color = StudioDanger)
                    }
                  } else {
                    Button(
                      onClick = { onBakeEmitter(em) },
                      modifier = Modifier.weight(1f).height(48.dp).testTag("vfx_bake_button"),
                      colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
                    ) {
                      Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(Modifier.width(6.dp))
                      Text("Bake Cache")
                    }
                  }
                  if (vfxCache != null) {
                    OutlinedButton(
                      onClick = onClearCache,
                      modifier = Modifier.height(48.dp).testTag("vfx_clear_cache_button"),
                    ) { Text("Clear", color = StudioTextSecondary) }
                  }
                }

                if (isBaking) {
                  LinearProgressIndicator(
                    progress = { bakeProgress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = StudioOrange,
                    trackColor = StudioSurfaceElevated,
                  )
                }

                vfxCache?.let { cache ->
                  Text(
                    "Cache: ${cache.frames.size}f • ${String.format("%.1f", cache.estimatedBytes / 1024f)} KB${if (cache.cancelled) " (partial)" else ""}",
                    style = StudioMonoStyle,
                    color = StudioSuccess,
                  )
                  VfxSliderRow("Scrub Cache", scrubFrame.toFloat(), 0f..(cache.frames.lastIndex.coerceAtLeast(1)).toFloat(), "f$scrubFrame") {
                    onScrubCache(it.toInt())
                  }
                }
              }
            }
          }

          1 -> {
            VfxCard("Green Screen / Chroma Key") {
              VfxSliderRow("Similarity", chromaSettings.similarity, 0.05f..0.85f, String.format("%.2f", chromaSettings.similarity)) {
                onUpdateChroma(chromaSettings.copy(similarity = it))
              }
              VfxSliderRow("Smoothness", chromaSettings.smoothness, 0.02f..0.45f, String.format("%.2f", chromaSettings.smoothness)) {
                onUpdateChroma(chromaSettings.copy(smoothness = it))
              }
              VfxSliderRow("Spill Reduction", chromaSettings.spillReduction, 0f..1f, "${(chromaSettings.spillReduction * 100).toInt()}%") {
                onUpdateChroma(chromaSettings.copy(spillReduction = it))
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VfxPill("Green Screen", chromaSettings.keyG > chromaSettings.keyB) {
                  onUpdateChroma(chromaSettings.copy(keyR = 0.08f, keyG = 0.78f, keyB = 0.14f))
                }
                VfxPill("Blue Screen", chromaSettings.keyB >= chromaSettings.keyG) {
                  onUpdateChroma(chromaSettings.copy(keyR = 0.08f, keyG = 0.22f, keyB = 0.86f))
                }
              }
            }

            VfxCard("Rotoscoping Mask") {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MaskShapeType.entries.forEach { st ->
                  VfxPill(st.label, rotoMask.shapeType == st) { onUpdateMask(rotoMask.copy(shapeType = st)) }
                }
              }
              VfxSliderRow("Feather", rotoMask.feather, 0.01f..0.25f, String.format("%.2f", rotoMask.feather)) {
                onUpdateMask(rotoMask.copy(feather = it))
              }
              Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Invert Mask Matte", style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
                Switch(
                  checked = rotoMask.invert,
                  onCheckedChange = { onUpdateMask(rotoMask.copy(invert = it)) },
                  colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF14161A), checkedTrackColor = StudioCyan),
                )
              }
            }

            VfxCard("Lens & Glow Effects") {
              VfxSliderRow("Chromatic Aberration", lensSettings.chromaticAberration, 0f..0.03f, String.format("%.3f", lensSettings.chromaticAberration)) {
                onUpdateLens(lensSettings.copy(chromaticAberration = it))
              }
              VfxSliderRow("Anamorphic Flare", lensSettings.flareIntensity, 0f..1.2f, String.format("%.2f", lensSettings.flareIntensity)) {
                onUpdateLens(lensSettings.copy(flareIntensity = it))
              }
              VfxSliderRow("Film Grain", lensSettings.filmGrain, 0f..0.18f, String.format("%.2f", lensSettings.filmGrain)) {
                onUpdateLens(lensSettings.copy(filmGrain = it))
              }
            }

            OutlinedButton(
              onClick = onOpenCompositor,
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vfx_open_compositor_button"),
            ) {
              Icon(Icons.Rounded.Layers, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(6.dp))
              Text("Open Compositor Node Graph", color = StudioCyan)
            }
          }

          2 -> {
            VfxNoteBanner("On-device tracker uses 2D SAD block-matching to estimate pan/tilt shifts across frames. Full 3D SfM camera solving requires offline processing.")
            VfxCard("2D Motion & Camera Tracker") {
              Button(
                onClick = onRun2DTrackDemo,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("vfx_run_track_button"),
                colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF101318)),
              ) {
                Icon(Icons.Rounded.TrackChanges, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Track Scene Motion (2D SAD)")
              }
              if (lastTrackResult != null) {
                Text("${lastTrackResult.trackName}: ${lastTrackResult.points.size} tracked frames", style = StudioMonoStyle, color = StudioSuccess)
                val lastPt = lastTrackResult.points.lastOrNull()
                if (lastPt != null) {
                  Text(
                    "Latest: (${String.format("%.2f", lastPt.x)}, ${String.format("%.2f", lastPt.y)}) • Conf ${(lastPt.confidence * 100).toInt()}%",
                    style = StudioMonoStyle,
                    color = StudioTextPrimary,
                  )
                }
                Text(lastTrackResult.note, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
              } else {
                Text("No track data yet. Tap above to run real 2D block-matching on rendered viewport sequence buffers.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
              }
            }
          }

          3 -> {
            VfxCard("Emitter Setup Persistence") {
              Text("Save and reload your multi-emitter VFX rig as JSON in app storage.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = onSavePresetsJson,
                  modifier = Modifier.weight(1f).height(48.dp).testTag("vfx_save_json_button"),
                  colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
                ) {
                  Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text("Save VFX JSON")
                }
                OutlinedButton(
                  onClick = onLoadPresetsJson,
                  modifier = Modifier.weight(1f).height(48.dp).testTag("vfx_load_json_button"),
                ) { Text("Load VFX JSON", color = StudioTextPrimary) }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun VfxTabChip(label: String, selected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .height(42.dp)
      .clip(RoundedCornerShape(9.dp))
      .background(if (selected) StudioOrangeDim else StudioSurface)
      .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(9.dp))
      .clickable(onClick = onClick)
      .testTag(tag),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioOrange else StudioTextSecondary, maxLines = 1)
  }
}

@Composable
private fun VfxPill(label: String, selected: Boolean, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) StudioCyanDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioCyan else StudioBorder, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 10.dp, vertical = 7.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioCyan else StudioTextSecondary, maxLines = 1)
  }
}

@Composable
private fun VfxCard(title: String, content: @Composable () -> Unit) {
  Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
      content()
    }
  }
}

@Composable
private fun VfxSliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String, onChange: (Float) -> Unit) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      Text(display, style = StudioMonoStyle, color = StudioTextPrimary)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onChange,
      valueRange = range,
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange, inactiveTrackColor = StudioSurfaceElevated),
    )
  }
}

@Composable
private fun VfxNoteBanner(text: String) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(8.dp))
      .background(StudioGold.copy(alpha = 0.14f))
      .border(1.dp, StudioGold.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
      .padding(horizontal = 10.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioGold, modifier = Modifier.size(16.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = StudioGold)
  }
}

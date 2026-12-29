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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Verified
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.engine.facial.FacialExpressionPreset
import com.example.engine.facial.FacialRigData
import com.example.engine.facial.PhonemeViseme
import com.example.engine.facial.ShapeKeyCategory
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun FacialAnimationSheet(
  facialRig: FacialRigData?,
  hasHeadBone: Boolean,
  currentTimeSec: Float,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onCreateDemoHead: () -> Unit,
  onBindSelectedMesh: () -> Unit,
  onAttachToHeadBone: () -> Unit,
  onApplyExpression: (FacialExpressionPreset) -> Unit,
  onApplyPhoneme: (PhonemeViseme) -> Unit,
  onSetWeight: (String, Float) -> Unit,
  onGenerateLipSync: (String) -> Unit,
  onInsertKeyframe: () -> Unit,
  onScrubFacialTime: (Float) -> Unit,
  onVerifyDeformation: () -> Unit,
  onSaveJson: () -> Unit,
  onLoadJson: () -> Unit,
) {
  var selectedCat by remember { mutableStateOf(ShapeKeyCategory.MOUTH) }
  var speechText by remember { mutableStateOf("Hello Polyforge") }

  Box(modifier = Modifier.fillMaxSize().background(StudioBgDeep.copy(alpha = 0.88f)).padding(10.dp)) {
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = StudioPanel,
      border = BorderStroke(1.dp, StudioBorder),
      modifier = Modifier.fillMaxSize(),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth().background(StudioSurface).padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Face, contentDescription = "Facial Animation", tint = StudioCyan, modifier = Modifier.size(20.dp))
            Text("Facial Animation & Lip Sync", style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onSaveJson, enabled = facialRig != null, modifier = Modifier.testTag("facial_save_btn")) {
              Icon(Icons.Rounded.Save, contentDescription = "Save facial data", tint = if (facialRig != null) StudioTextPrimary else StudioTextMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.testTag("facial_close_btn")) {
              Icon(Icons.Rounded.Close, contentDescription = "Close facial editor", tint = StudioTextPrimary)
            }
          }
        }

        Column(
          modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Setup bar
          Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                  onClick = onCreateDemoHead,
                  colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
                  modifier = Modifier.weight(1f).testTag("facial_create_head_btn"),
                ) {
                  Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("Head Mesh", style = MaterialTheme.typography.labelSmall)
                }
                Button(
                  onClick = onBindSelectedMesh,
                  colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextPrimary),
                  modifier = Modifier.weight(1f).testTag("facial_bind_mesh_btn"),
                ) { Text("Bind Selected", style = MaterialTheme.typography.labelSmall) }
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                  onClick = onAttachToHeadBone,
                  enabled = facialRig != null && hasHeadBone,
                  colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioBlue),
                  modifier = Modifier.weight(1f).testTag("facial_attach_head_bone_btn"),
                ) { Text("Link Head Bone", style = MaterialTheme.typography.labelSmall) }
                Button(
                  onClick = onLoadJson,
                  enabled = facialRig != null,
                  colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioTextSecondary),
                  modifier = Modifier.weight(1f).testTag("facial_load_btn"),
                ) { Text("Load Saved", style = MaterialTheme.typography.labelSmall) }
              }
              statusMessage?.let {
                Text(it, style = StudioMonoStyle, color = if (it.startsWith("Verified")) StudioSuccess else StudioGold)
              }
            }
          }

          if (facialRig == null) {
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Text(
                "Tap 'Head Mesh' to create a subdivided character face with 16 real blend shapes, or select an existing mesh and tap 'Bind Selected'.",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
                modifier = Modifier.padding(14.dp),
              )
            }
          } else {
            // Expression presets
            Text("Expression Presets", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FacialExpressionPreset.entries.forEach { preset ->
                Box(
                  modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioSurfaceElevated)
                    .border(1.dp, StudioCyan.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .clickable { onApplyExpression(preset) }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("facial_expr_${preset.name.lowercase()}"),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(preset.label, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
                }
              }
            }

            // Lip sync generator & visemes
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = StudioGold, modifier = Modifier.size(16.dp))
                  Text("Lip Sync & Phonemes", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                  OutlinedTextField(
                    value = speechText,
                    onValueChange = { speechText = it },
                    singleLine = true,
                    placeholder = { Text("Enter spoken text") },
                    modifier = Modifier.weight(1f).testTag("facial_speech_input"),
                  )
                  Button(
                    onClick = { onGenerateLipSync(speechText) },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
                    modifier = Modifier.testTag("facial_gen_lipsync_btn"),
                  ) { Text("Generate", style = MaterialTheme.typography.labelSmall) }
                }
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  PhonemeViseme.entries.forEach { ph ->
                    Box(
                      modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(7.dp))
                        .background(StudioSurfaceElevated)
                        .border(1.dp, StudioGold.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
                        .clickable { onApplyPhoneme(ph) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                      contentAlignment = Alignment.Center,
                    ) { Text(ph.label, style = MaterialTheme.typography.labelSmall, color = StudioGold) }
                  }
                }
                // Facial clip scrubber & keyframe
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  Text("Keyframes: ${facialRig.clip.keyframes.size}", style = StudioMonoStyle, color = StudioTextMuted)
                  Spacer(Modifier.weight(1f))
                  Button(
                    onClick = onInsertKeyframe,
                    colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioSuccess),
                    modifier = Modifier.testTag("facial_insert_kf_btn"),
                  ) { Text("+ Keyframe", style = MaterialTheme.typography.labelSmall) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
                  Slider(
                    value = currentTimeSec.coerceIn(0f, facialRig.clip.durationSec.coerceAtLeast(0.5f)),
                    onValueChange = onScrubFacialTime,
                    valueRange = 0f..facialRig.clip.durationSec.coerceAtLeast(0.5f),
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = StudioCyan, activeTrackColor = StudioCyan),
                  )
                  Text(String.format("%.2fs", currentTimeSec), style = StudioMonoStyle, color = StudioTextPrimary)
                }
              }
            }

            // Shape Keys by category
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              ShapeKeyCategory.entries.forEach { cat ->
                val sel = selectedCat == cat
                Box(
                  modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (sel) StudioOrangeDim else StudioSurface)
                    .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(7.dp))
                    .clickable { selectedCat = cat }
                    .padding(vertical = 6.dp),
                  contentAlignment = Alignment.Center,
                ) { Text(cat.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextSecondary) }
              }
            }
            Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                facialRig.shapeKeys.filter { it.category == selectedCat }.forEach { sk ->
                  val v = facialRig.currentWeights[sk.id] ?: 0f
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(sk.name, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary, modifier = Modifier.width(86.dp))
                    Slider(
                      value = v,
                      onValueChange = { onSetWeight(sk.id, it) },
                      valueRange = 0f..1f,
                      modifier = Modifier.weight(1f),
                      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange),
                    )
                    Text(String.format("%.2f", v), style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.width(34.dp))
                  }
                }
              }
            }

            Button(
              onClick = onVerifyDeformation,
              colors = ButtonDefaults.buttonColors(containerColor = StudioSurfaceElevated, contentColor = StudioSuccess),
              modifier = Modifier.fillMaxWidth().testTag("facial_verify_btn"),
            ) {
              Icon(Icons.Rounded.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text("Verify Real Mesh Deformation", style = MaterialTheme.typography.labelMedium)
            }
          }
        }
      }
    }
  }
}

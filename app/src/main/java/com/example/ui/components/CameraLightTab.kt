package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.math.Vec3
import com.example.engine.scene.CameraProjectionType
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.HdriEnvironment
import com.example.engine.scene.LightSettings
import com.example.engine.scene.LightType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.ShadowQuality
import com.example.engine.scene.Transform
import com.example.engine.scene.ViewportSettings
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun CameraLightTab(
  sceneData: SceneData,
  selectedObject: SceneObject?,
  settings: ViewportSettings,
  onAddCamera: () -> Unit,
  onSwitchCamera: (String, Boolean) -> Unit,
  onToggleUseSceneCamera: (Boolean) -> Unit,
  onUpdateCameraSettings: (String, CameraSettings) -> Unit,
  onAddLight: (LightType) -> Unit,
  onSelectObject: (String) -> Unit,
  onUpdateLightSettings: (String, LightSettings) -> Unit,
  onTransformChange: (String, Transform) -> Unit,
  onUpdateSettings: ((ViewportSettings) -> ViewportSettings) -> Unit,
  modifier: Modifier = Modifier,
) {
  var section by remember { mutableStateOf(0) } // 0=Cam, 1=Light, 2=Env
  val cameras = remember(sceneData.objects) { sceneData.cameras() }
  val lights = remember(sceneData.objects) { sceneData.lights() }

  val activeCamObj = selectedObject?.takeIf { it.type == com.example.engine.scene.ObjectType.CAMERA }
    ?: sceneData.findObject(settings.activeCameraId)?.takeIf { it.type == com.example.engine.scene.ObjectType.CAMERA }
    ?: cameras.firstOrNull()

  val activeLightObj = selectedObject?.takeIf { it.type == com.example.engine.scene.ObjectType.LIGHT }
    ?: lights.firstOrNull()

  Column(modifier = modifier.fillMaxWidth()) {
    // Sub-section switcher: Camera | Lights | HDRI
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      SubChip("Camera", section == 0, "cam_section_camera", { section = 0 }, Modifier.weight(1f))
      SubChip("Lights", section == 1, "cam_section_lights", { section = 1 }, Modifier.weight(1f))
      SubChip("HDRI", section == 2, "cam_section_hdri", { section = 2 }, Modifier.weight(1f))
    }

    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 12.dp, vertical = 4.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      when (section) {
        0 -> CameraSection(
          cameras = cameras,
          activeCam = activeCamObj,
          useSceneCamera = settings.useSceneCamera,
          activeCameraId = settings.activeCameraId,
          onAddCamera = onAddCamera,
          onSwitchCamera = onSwitchCamera,
          onToggleUseSceneCamera = onToggleUseSceneCamera,
          onUpdateCameraSettings = onUpdateCameraSettings,
          onTransformChange = onTransformChange,
        )

        1 -> LightsSection(
          lights = lights,
          activeLight = activeLightObj,
          onAddLight = onAddLight,
          onSelectObject = onSelectObject,
          onUpdateLightSettings = onUpdateLightSettings,
          onTransformChange = onTransformChange,
        )

        2 -> HdriEnvironmentSection(
          settings = settings,
          onUpdateSettings = onUpdateSettings,
        )
      }
      Spacer(Modifier.height(14.dp))
    }
  }
}

@Composable
private fun CameraSection(
  cameras: List<SceneObject>,
  activeCam: SceneObject?,
  useSceneCamera: Boolean,
  activeCameraId: String?,
  onAddCamera: () -> Unit,
  onSwitchCamera: (String, Boolean) -> Unit,
  onToggleUseSceneCamera: (Boolean) -> Unit,
  onUpdateCameraSettings: (String, CameraSettings) -> Unit,
  onTransformChange: (String, Transform) -> Unit,
) {
  CardBox {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text("Scene Cameras (${cameras.size})", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
      SmallOrangeBtn(Icons.Rounded.Add, "New", onAddCamera, "add_camera_button")
    }
    if (cameras.isEmpty()) {
      Text("No cameras in scene. Tap New to add one.", style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
    } else {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        cameras.forEach { cam ->
          val isSel = cam.id == activeCameraId || cam.id == activeCam?.id
          Row(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(8.dp))
              .background(if (isSel) StudioOrangeDim else StudioSurfaceElevated)
              .border(1.dp, if (isSel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
              .clickable { onSwitchCamera(cam.id, useSceneCamera) }
              .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(Icons.Rounded.Videocam, contentDescription = null, tint = if (isSel) StudioOrange else AxisBlue, modifier = Modifier.size(14.dp))
            Text(cam.name, style = MaterialTheme.typography.labelMedium, color = if (isSel) StudioOrange else StudioTextPrimary, maxLines = 1)
          }
        }
      }
    }
    SwitchRow("Camera Preview View", useSceneCamera, onToggleUseSceneCamera, "toggle_scene_camera")
  }

  activeCam?.let { cam ->
    val cs = cam.effectiveCamera
    CardBox {
      Text("${cam.name} Optics", style = MaterialTheme.typography.titleSmall, color = StudioOrange)

      // Projection toggle
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SubChip(
          label = "Perspective",
          selected = cs.projection == CameraProjectionType.PERSPECTIVE,
          testTag = "cam_proj_perspective",
          onClick = { onUpdateCameraSettings(cam.id, cs.copy(projection = CameraProjectionType.PERSPECTIVE)) },
          modifier = Modifier.weight(1f),
        )
        SubChip(
          label = "Orthographic",
          selected = cs.projection == CameraProjectionType.ORTHOGRAPHIC,
          testTag = "cam_proj_ortho",
          onClick = { onUpdateCameraSettings(cam.id, cs.copy(projection = CameraProjectionType.ORTHOGRAPHIC)) },
          modifier = Modifier.weight(1f),
        )
      }

      if (cs.projection == CameraProjectionType.PERSPECTIVE) {
        LabeledSlider("Focal Length", cs.focalLengthMm, 14f..135f, "${cs.focalLengthMm.toInt()} mm") { mm ->
          onUpdateCameraSettings(cam.id, cs.copy(focalLengthMm = mm, fovDeg = CameraSettings.fovFromFocalLength(mm)))
        }
        LabeledSlider("Field of View", cs.fovDeg, 10f..100f, "${String.format("%.1f", cs.fovDeg)}°") { fov ->
          onUpdateCameraSettings(cam.id, cs.copy(fovDeg = fov, focalLengthMm = CameraSettings.focalLengthFromFov(fov)))
        }
      } else {
        LabeledSlider("Ortho Scale", cs.orthoScale, 1.0f..20.0f, String.format("%.1f", cs.orthoScale)) { sc ->
          onUpdateCameraSettings(cam.id, cs.copy(orthoScale = sc))
        }
      }

      SwitchRow("Depth of Field (DOF)", cs.dofEnabled, { v ->
        onUpdateCameraSettings(cam.id, cs.copy(dofEnabled = v))
      }, "toggle_cam_dof")

      if (cs.dofEnabled) {
        LabeledSlider("Focus Distance", cs.focusDistance, 0.5f..25f, "${String.format("%.1f", cs.focusDistance)} m") { d ->
          onUpdateCameraSettings(cam.id, cs.copy(focusDistance = d))
        }
        LabeledSlider("Aperture", cs.apertureFStop, 1.4f..11.0f, "f/${String.format("%.1f", cs.apertureFStop)}") { f ->
          onUpdateCameraSettings(cam.id, cs.copy(apertureFStop = f))
        }
      }
    }

    // Position & Rotation controls
    CardBox {
      Text("Camera Transform", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
      val p = cam.transform.position
      val r = cam.transform.rotationDeg
      AxisSlider("Pos X", AxisRed, p.x, -12f..12f) { onTransformChange(cam.id, cam.transform.copy(position = p.copy(x = it))) }
      AxisSlider("Pos Y", AxisGreen, p.y, 0.2f..12f) { onTransformChange(cam.id, cam.transform.copy(position = p.copy(y = it))) }
      AxisSlider("Pos Z", AxisBlue, p.z, -12f..12f) { onTransformChange(cam.id, cam.transform.copy(position = p.copy(z = it))) }
      Spacer(Modifier.height(2.dp))
      AxisSlider("Pitch", AxisRed, r.x, -85f..85f) { onTransformChange(cam.id, cam.transform.copy(rotationDeg = r.copy(x = it))) }
      AxisSlider("Yaw", AxisGreen, r.y, -180f..180f) { onTransformChange(cam.id, cam.transform.copy(rotationDeg = r.copy(y = it))) }
      AxisSlider("Roll", AxisBlue, r.z, -45f..45f) { onTransformChange(cam.id, cam.transform.copy(rotationDeg = r.copy(z = it))) }
    }
  }
}

@Composable
private fun LightsSection(
  lights: List<SceneObject>,
  activeLight: SceneObject?,
  onAddLight: (LightType) -> Unit,
  onSelectObject: (String) -> Unit,
  onUpdateLightSettings: (String, LightSettings) -> Unit,
  onTransformChange: (String, Transform) -> Unit,
) {
  CardBox {
    Text("Add Cinematic Light (max 4 active)", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
      LightType.entries.forEach { type ->
        Box(
          modifier = Modifier
            .weight(1f)
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(7.dp))
            .background(StudioOrangeDim)
            .border(1.dp, StudioOrange.copy(alpha = 0.5f), RoundedCornerShape(7.dp))
            .clickable { onAddLight(type) }
            .padding(vertical = 6.dp)
            .testTag("add_light_${type.name.lowercase()}"),
          contentAlignment = Alignment.Center,
        ) {
          Text("+${type.label}", style = MaterialTheme.typography.labelSmall, color = StudioOrange, maxLines = 1)
        }
      }
    }

    if (lights.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        lights.forEach { l ->
          val isSel = l.id == activeLight?.id
          Row(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(8.dp))
              .background(if (isSel) StudioOrangeDim else StudioSurfaceElevated)
              .border(1.dp, if (isSel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
              .clickable { onSelectObject(l.id) }
              .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(Icons.Rounded.LightMode, contentDescription = null, tint = if (isSel) StudioOrange else StudioGold, modifier = Modifier.size(14.dp))
            Text(l.name, style = MaterialTheme.typography.labelMedium, color = if (isSel) StudioOrange else StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }

  activeLight?.let { light ->
    val ls = light.effectiveLight
    CardBox {
      Text("${light.name} Properties", style = MaterialTheme.typography.titleSmall, color = StudioOrange)
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        LightType.entries.forEach { type ->
          SubChip(type.label, ls.type == type, "light_type_${type.name.lowercase()}", {
            onUpdateLightSettings(light.id, ls.copy(type = type))
          }, Modifier.weight(1f))
        }
      }

      // Color swatches
      val swatches = listOf(
        floatArrayOf(1.0f, 0.96f, 0.90f), // Warm white
        floatArrayOf(1.0f, 1.0f, 1.0f),   // Pure white
        floatArrayOf(1.0f, 0.72f, 0.42f), // Golden sun
        floatArrayOf(0.55f, 0.76f, 1.0f), // Cool sky
        floatArrayOf(0.96f, 0.36f, 0.56f), // Magenta rim
        floatArrayOf(0.30f, 0.92f, 0.85f), // Cyan key
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        swatches.forEach { rgb ->
          Box(
            modifier = Modifier
              .size(28.dp)
              .clip(CircleShape)
              .background(Color(rgb[0], rgb[1], rgb[2]))
              .border(1.dp, StudioBorderBright, CircleShape)
              .clickable { onUpdateLightSettings(light.id, ls.copy(colorRgb = rgb.copyOf())) },
          )
        }
      }

      LabeledSlider("Intensity", ls.intensity, 0.05f..6.0f, String.format("%.2f", ls.intensity)) {
        onUpdateLightSettings(light.id, ls.copy(intensity = it))
      }
      if (ls.type != LightType.DIRECTIONAL) {
        LabeledSlider("Range", ls.range, 2f..40f, "${String.format("%.1f", ls.range)} m") {
          onUpdateLightSettings(light.id, ls.copy(range = it))
        }
      }
      if (ls.type == LightType.SPOT) {
        LabeledSlider("Spot Angle", ls.spotAngleDeg, 10f..80f, "${ls.spotAngleDeg.toInt()}°") {
          onUpdateLightSettings(light.id, ls.copy(spotAngleDeg = it))
        }
        LabeledSlider("Softness", ls.spotSoftness, 0.05f..1.0f, String.format("%.2f", ls.spotSoftness)) {
          onUpdateLightSettings(light.id, ls.copy(spotSoftness = it))
        }
      }
      if (ls.type == LightType.AREA) {
        LabeledSlider("Area Width", ls.areaWidth, 0.5f..8f, "${String.format("%.1f", ls.areaWidth)} m") {
          onUpdateLightSettings(light.id, ls.copy(areaWidth = it))
        }
        LabeledSlider("Area Height", ls.areaHeight, 0.5f..8f, "${String.format("%.1f", ls.areaHeight)} m") {
          onUpdateLightSettings(light.id, ls.copy(areaHeight = it))
        }
      }

      SwitchRow("Cast Shadows", ls.castShadows, { v ->
        onUpdateLightSettings(light.id, ls.copy(castShadows = v))
      }, "toggle_light_shadow")
      if (ls.castShadows) {
        LabeledSlider("Shadow Bias", ls.shadowBias, 0.001f..0.02f, String.format("%.4f", ls.shadowBias)) {
          onUpdateLightSettings(light.id, ls.copy(shadowBias = it))
        }
        LabeledSlider("Shadow Softness", ls.shadowSoftness, 0.5f..2.5f, String.format("%.2f", ls.shadowSoftness)) {
          onUpdateLightSettings(light.id, ls.copy(shadowSoftness = it))
        }
      }
    }

    CardBox {
      Text("Light Position & Aim", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
      val p = light.transform.position
      val r = light.transform.rotationDeg
      AxisSlider("Pos X", AxisRed, p.x, -10f..10f) { onTransformChange(light.id, light.transform.copy(position = p.copy(x = it))) }
      AxisSlider("Pos Y", AxisGreen, p.y, 0.2f..12f) { onTransformChange(light.id, light.transform.copy(position = p.copy(y = it))) }
      AxisSlider("Pos Z", AxisBlue, p.z, -10f..10f) { onTransformChange(light.id, light.transform.copy(position = p.copy(z = it))) }
      AxisSlider("Tilt", AxisRed, r.x, -89f..89f) { onTransformChange(light.id, light.transform.copy(rotationDeg = r.copy(x = it))) }
      AxisSlider("Pan", AxisGreen, r.y, -180f..180f) { onTransformChange(light.id, light.transform.copy(rotationDeg = r.copy(y = it))) }
    }
  }
}

@Composable
private fun HdriEnvironmentSection(
  settings: ViewportSettings,
  onUpdateSettings: ((ViewportSettings) -> ViewportSettings) -> Unit,
) {
  CardBox {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = StudioGold, modifier = Modifier.size(16.dp))
      Text("HDRI Environment", style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
    }

    HdriEnvironment.entries.chunked(3).forEach { row ->
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        row.forEach { env ->
          val sel = settings.hdriEnvironment == env
          Column(
            modifier = Modifier
              .weight(1f)
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(8.dp))
              .background(if (sel) StudioOrangeDim else StudioSurfaceElevated)
              .border(1.dp, if (sel) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
              .clickable { onUpdateSettings { it.copy(hdriEnvironment = env) } }
              .padding(vertical = 8.dp, horizontal = 4.dp)
              .testTag("hdri_${env.name.lowercase()}"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Box(
              modifier = Modifier
                .width(34.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(
                  androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                      Color(env.skyZenith[0], env.skyZenith[1], env.skyZenith[2]),
                      Color(env.horizon[0], env.horizon[1], env.horizon[2]),
                      Color(env.ground[0], env.ground[1], env.ground[2]),
                    )
                  )
                ),
            )
            Text(env.label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextPrimary, maxLines = 1)
          }
        }
      }
    }

    LabeledSlider("HDRI Strength", settings.hdriStrength, 0.1f..2.2f, String.format("%.2f", settings.hdriStrength)) { v ->
      onUpdateSettings { it.copy(hdriStrength = v) }
    }
    LabeledSlider("HDRI Rotation", settings.hdriRotationDeg, 0f..360f, "${settings.hdriRotationDeg.toInt()}°") { v ->
      onUpdateSettings { it.copy(hdriRotationDeg = v) }
    }
    LabeledSlider("Ambient Light", settings.ambientStrength, 0.05f..1.4f, String.format("%.2f", settings.ambientStrength)) { v ->
      onUpdateSettings { it.copy(ambientStrength = v) }
    }
    LabeledSlider("Exposure", settings.exposure, 0.4f..2.2f, String.format("%.2f EV", settings.exposure)) { v ->
      onUpdateSettings { it.copy(exposure = v) }
    }
  }

  CardBox {
    Text("Shadows & Ambient Occlusion", style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
    SwitchRow("Enable Shadows", settings.shadowsEnabled, { v ->
      onUpdateSettings { it.copy(shadowsEnabled = v) }
    }, "toggle_global_shadows")
    if (settings.shadowsEnabled) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ShadowQuality.entries.forEach { q ->
          SubChip("${q.label} (${q.mapSize})", settings.shadowQuality == q, "shadow_q_${q.name.lowercase()}", {
            onUpdateSettings { it.copy(shadowQuality = q) }
          }, Modifier.weight(1f))
        }
      }
    }
    SwitchRow("Ambient Occlusion", settings.aoEnabled, { v ->
      onUpdateSettings { it.copy(aoEnabled = v) }
    }, "toggle_global_ao")
    if (settings.aoEnabled) {
      LabeledSlider("AO Strength", settings.aoStrength, 0f..1f, String.format("%.2f", settings.aoStrength)) { v ->
        onUpdateSettings { it.copy(aoStrength = v) }
      }
    }
  }
}

@Composable
private fun CardBox(content: @Composable () -> Unit) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = StudioSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
      content()
    }
  }
}

@Composable
private fun SubChip(
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) StudioOrangeDim else StudioSurfaceElevated)
      .border(1.dp, if (selected) StudioOrange else StudioBorder, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 4.dp, vertical = 7.dp)
      .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioOrange else StudioTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun SmallOrangeBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, testTag: String) {
  Button(
    onClick = onClick,
    modifier = Modifier.height(34.dp).testTag(testTag),
    shape = RoundedCornerShape(8.dp),
    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
    colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
    border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange.copy(alpha = 0.55f)),
  ) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
    Spacer(Modifier.width(4.dp))
    Text(label, style = MaterialTheme.typography.labelSmall)
  }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, testTag: String) {
  Row(
    modifier = Modifier.fillMaxWidth().height(40.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
      colors = SwitchDefaults.colors(
        checkedThumbColor = Color(0xFF14161A),
        checkedTrackColor = StudioOrange,
        uncheckedThumbColor = StudioTextSecondary,
        uncheckedTrackColor = StudioSurfaceElevated,
      ),
    )
  }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onValueChange: (Float) -> Unit) {
  Column {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      Text(valueText, style = StudioMonoStyle, color = StudioTextPrimary)
    }
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      modifier = Modifier.height(28.dp),
      colors = SliderDefaults.colors(thumbColor = StudioOrange, activeTrackColor = StudioOrange, inactiveTrackColor = StudioSurfaceElevated),
    )
  }
}

@Composable
private fun AxisSlider(axisLabel: String, color: Color, value: Float, range: ClosedFloatingPointRange<Float>, onValueChange: (Float) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(axisLabel, style = StudioMonoStyle, color = color, modifier = Modifier.width(38.dp))
    Slider(
      value = value.coerceIn(range.start, range.endInclusive),
      onValueChange = onValueChange,
      valueRange = range,
      modifier = Modifier.weight(1f).height(26.dp),
      colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = StudioSurfaceElevated),
    )
    Text(String.format("%.1f", value), style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.width(38.dp))
  }
}

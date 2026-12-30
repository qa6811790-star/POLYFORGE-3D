package com.example.ui.viewmodel

import android.content.Context
import com.example.engine.aiconnect.PolyforgeAiToolBridge
import com.example.engine.math.Vec3
import com.example.engine.modeling.MeshEditor
import com.example.engine.modeling.MeshModifiers
import com.example.engine.modeling.MirrorAxis
import com.example.engine.modeling.ModifierKind
import com.example.engine.modeling.ModifierParams
import com.example.engine.nexora.NexoraEngineBridge
import com.example.engine.nexora.NexoraErrorCodes
import com.example.engine.nexora.NexoraProtocolHandler
import com.example.engine.nexora.NexoraToolExecutionOutcome
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.LightType
import com.example.engine.scene.MaterialData
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.SceneObject
import com.example.engine.sculpt.SculptEngine
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.Universal3DExporter
import com.example.engine.universal.UniversalExportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Real engine bridge wiring every supported NEXORA @CONNECT tool (Categories A–G)
 * directly to the live [StudioViewModel] and POLYFORGE 3D scene engine.
 */
class StudioNexoraBridge(
  private val viewModel: StudioViewModel,
  private val appContext: Context,
) : NexoraEngineBridge {

  override suspend fun getSceneSummary(): JSONObject = withContext(Dispatchers.Main.immediate) {
    buildSceneSummary()
  }

  override suspend fun executeTool(
    toolName: String,
    args: JSONObject,
    confirmed: Boolean,
  ): NexoraToolExecutionOutcome = withContext(Dispatchers.Main.immediate) {
    when (toolName) {
      // ==================== A. Scene Management ====================
      "create_scene" -> {
        viewModel.createNewSceneSlot()
        val name = args.optString("name", "").trim()
        val slotId = viewModel.uiState.value.activeSceneId
        if (name.isNotEmpty()) viewModel.renameSceneSlot(slotId, name.take(64))
        ok(
          JSONObject().apply {
            put("sceneId", slotId)
            put("name", viewModel.uiState.value.activeSceneSlot?.name ?: name)
          },
        )
      }

      "delete_scene" -> {
        val state = viewModel.uiState.value
        val targetRaw = args.optString("sceneId", "").trim()
        val slot = state.sceneSlots.firstOrNull {
          it.id == targetRaw || it.name.equals(targetRaw, ignoreCase = true)
        } ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Scene '$targetRaw' not found.")
        if (state.sceneSlots.size <= 1) {
          return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "Cannot delete the last remaining scene.")
        }
        viewModel.deleteSceneSlot(slot.id)
        ok(JSONObject().apply { put("deletedSceneId", slot.id); put("name", slot.name) })
      }

      "list_objects" -> ok(buildSceneSummary(includeDetailedObjects = true))

      "select_object" -> {
        val target = resolveObject(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        viewModel.selectObject(target.id)
        ok(objectToJson(target))
      }

      "duplicate_object" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        viewModel.duplicateObject(target.id)
        val created = viewModel.uiState.value.selectedObject
        ok(JSONObject().apply {
          put("duplicatedFromId", target.id)
          if (created != null) put("createdObject", objectToJson(created))
        })
      }

      "delete_object" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        viewModel.deleteObject(target.id)
        ok(JSONObject().apply { put("deletedId", target.id); put("name", target.name) })
      }

      // ==================== B. Modeling ====================
      "add_cube" -> addPrimitiveTool(PrimitiveKind.CUBE, args)
      "add_uv_sphere" -> addPrimitiveTool(PrimitiveKind.SPHERE, args)
      "add_cylinder" -> addPrimitiveTool(PrimitiveKind.CYLINDER, args)
      "add_plane" -> addPrimitiveTool(PrimitiveKind.PLANE, args)

      "move_object" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        val nextPos = when {
          args.has("position") -> parseVec3Strict(args.optJSONArray("position"))
            ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "position must be [x,y,z] numbers.")
          args.has("delta") -> {
            val delta = parseVec3Strict(args.optJSONArray("delta"))
              ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "delta must be [dx,dy,dz] numbers.")
            target.transform.position + delta
          }
          else -> return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "Provide 'position' or 'delta'.")
        }
        viewModel.updateObjectTransform(target.id, target.transform.copy(position = nextPos), recordUndoImmediately = true)
        val updated = viewModel.uiState.value.sceneData.findObject(target.id)
        ok(updated?.let(::objectToJson) ?: JSONObject())
      }

      "rotate_object" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        val rot = parseVec3Strict(args.optJSONArray("rotationDeg"))
          ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "rotationDeg must be [x,y,z] numbers.")
        viewModel.updateObjectTransform(target.id, target.transform.copy(rotationDeg = rot), recordUndoImmediately = true)
        val updated = viewModel.uiState.value.sceneData.findObject(target.id)
        ok(updated?.let(::objectToJson) ?: JSONObject())
      }

      "scale_object" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        val sc = parseVec3Strict(args.optJSONArray("scale"))
          ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "scale must be [x,y,z] numbers.")
        val safeScale = Vec3(
          sc.x.coerceIn(0.01f, 100f),
          sc.y.coerceIn(0.01f, 100f),
          sc.z.coerceIn(0.01f, 100f),
        )
        viewModel.updateObjectTransform(target.id, target.transform.copy(scale = safeScale), recordUndoImmediately = true)
        val updated = viewModel.uiState.value.sceneData.findObject(target.id)
        ok(updated?.let(::objectToJson) ?: JSONObject())
      }

      "edit_mesh" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target mesh not found.")
        if (target.type != ObjectType.MESH || target.primitives.isEmpty()) {
          return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "Target '${target.name}' is not an editable mesh.")
        }
        val op = args.optString("operation", "").trim().uppercase(Locale.US)
        val amount = args.optDouble("amount", 0.22).toFloat().coerceIn(0.01f, 1.0f)
        if (op == "BOX_PROJECT_UV") {
          viewModel.selectObject(target.id)
          viewModel.transformSelectedUvs("BOX_PROJECT")
          val updated = viewModel.uiState.value.sceneData.findObject(target.id)
          return@withContext ok(updated?.let(::objectToJson) ?: JSONObject())
        }
        val editedPrims = when (op) {
          "SUBDIVIDE" -> target.primitives.map { SculptEngine.subdivideUniform(it) }
          "EXTRUDE_FACES" -> target.primitives.map { MeshEditor.extrudeFaces(it, emptySet(), amount).first }
          "INSET_FACES" -> target.primitives.map { MeshEditor.insetFaces(it, emptySet(), amount.coerceIn(0.05f, 0.72f)).first }
          "BEVEL_FACES" -> target.primitives.map { MeshEditor.bevelFaces(it, emptySet(), amount.coerceIn(0.05f, 0.5f), amount * 0.5f).first }
          else -> return@withContext err(
            NexoraErrorCodes.NOT_SUPPORTED,
            "Unsupported mesh edit operation '$op'. Use SUBDIVIDE, EXTRUDE_FACES, INSET_FACES, BEVEL_FACES, or BOX_PROJECT_UV.",
          )
        }
        val updated = viewModel.replaceObjectPrimitivesFromNexora(target.id, editedPrims, "Mesh Edit: $op")
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object disappeared during edit.")
        ok(objectToJson(updated))
      }

      "apply_modifier" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target mesh not found.")
        val modName = args.optString("modifier", "").trim().uppercase(Locale.US)
        val kind = runCatching { ModifierKind.valueOf(modName) }.getOrNull()
          ?: return@withContext err(
            NexoraErrorCodes.NOT_SUPPORTED,
            "Unsupported modifier '$modName'. Supported: ${ModifierKind.entries.joinToString { it.name }}.",
          )
        val axis = runCatching {
          MirrorAxis.valueOf(args.optString("axis", "X").trim().uppercase(Locale.US))
        }.getOrDefault(MirrorAxis.X)
        val res = MeshModifiers.apply(target, kind, ModifierParams(mirrorAxis = axis))
        res.fold(
          onSuccess = { modified ->
            val saved = viewModel.replaceObjectPrimitivesFromNexora(target.id, modified.primitives, "Modifier: ${kind.label}")
              ?: modified
            ok(objectToJson(saved).apply { put("modifier", kind.name) })
          },
          onFailure = { e -> err(NexoraErrorCodes.INVALID_ARGUMENTS, e.message ?: "Modifier failed.") },
        )
      }

      // ==================== C. Materials ====================
      "create_material" -> {
        val name = args.optString("name", "AI Material").trim().ifEmpty { "AI Material" }.take(64)
        val color = PolyforgeAiToolBridge.parseHexColorRgb(args.optString("baseColor", "#00D4E6"))
        val metal = args.optDouble("metallic", 0.2).toFloat().coerceIn(0f, 1f)
        val rough = args.optDouble("roughness", 0.4).toFloat().coerceIn(0.04f, 1f)
        val matId = "mat_nx_${UUID.randomUUID().toString().take(8)}"
        val mat = MaterialData(id = matId, name = name, baseColor = color, metallic = metal, roughness = rough)
        viewModel.addOrUpdateMaterialFromNexora(mat)
        ok(materialToJson(mat))
      }

      "edit_material", "update_material_properties" -> {
        val matRef = args.optString("material", "").trim()
        val cur = viewModel.uiState.value.sceneData
        val mat = cur.materials[matRef]
          ?: cur.materials.values.firstOrNull { it.name.equals(matRef, ignoreCase = true) }
          ?: viewModel.uiState.value.activeMaterial
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Material '$matRef' not found.")
        val baseColor = if (args.has("baseColor")) {
          PolyforgeAiToolBridge.parseHexColorRgb(args.optString("baseColor"))
        } else null
        val metallic = if (args.has("metallic")) args.optDouble("metallic").toFloat().coerceIn(0f, 1f) else null
        val roughness = if (args.has("roughness")) args.optDouble("roughness").toFloat().coerceIn(0.04f, 1f) else null
        val opacity = if (args.has("opacity")) args.optDouble("opacity").toFloat().coerceIn(0.05f, 1f) else null
        val normalScale = if (args.has("normalScale")) args.optDouble("normalScale").toFloat().coerceIn(0f, 2f) else null
        val newName = args.optString("name", "").trim().take(64)
        viewModel.updateMaterialProperties(
          materialId = mat.id,
          baseColor = baseColor,
          metallic = metallic,
          roughness = roughness,
          opacity = opacity,
          normalScale = normalScale,
          recordUndo = true,
        )
        if (newName.isNotEmpty()) {
          val updatedMat = viewModel.uiState.value.sceneData.materials[mat.id]
          if (updatedMat != null) viewModel.addOrUpdateMaterialFromNexora(updatedMat.copy(name = newName))
        }
        val finalMat = viewModel.uiState.value.sceneData.materials[mat.id] ?: mat
        ok(materialToJson(finalMat))
      }

      "assign_material" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        val matRef = args.optString("material", "").trim()
        val cur = viewModel.uiState.value.sceneData
        val mat = cur.materials[matRef]
          ?: cur.materials.values.firstOrNull { it.name.equals(matRef, ignoreCase = true) }
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Material '$matRef' not found.")
        viewModel.selectObject(target.id)
        viewModel.assignMaterialToSelected(mat.id)
        ok(JSONObject().apply {
          put("objectId", target.id)
          put("materialId", mat.id)
          put("materialName", mat.name)
        })
      }

      // ==================== D. Lighting ====================
      "add_light" -> {
        val typeStr = args.optString("lightType", "POINT").trim().uppercase(Locale.US)
        val type = runCatching { LightType.valueOf(typeStr) }.getOrNull()
          ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "Invalid lightType '$typeStr'.")
        viewModel.addLight(type)
        val lightId = viewModel.uiState.value.selectedObjectId
          ?: return@withContext err(NexoraErrorCodes.INTERNAL_ERROR, "Failed to create light.")
        val name = args.optString("name", "").trim()
        if (name.isNotEmpty()) viewModel.renameObject(lightId, name.take(64))
        val obj = viewModel.uiState.value.sceneData.findObject(lightId)
        if (obj != null) {
          val intensity = args.optDouble("intensity", obj.effectiveLight.intensity.toDouble()).toFloat().coerceIn(0f, 12f)
          val color = if (args.has("color")) {
            val c = PolyforgeAiToolBridge.parseHexColorRgb(args.optString("color"))
            floatArrayOf(c[0], c[1], c[2])
          } else obj.effectiveLight.colorRgb
          viewModel.updateLightSettings(lightId, obj.effectiveLight.copy(intensity = intensity, colorRgb = color))
          parseVec3Strict(args.optJSONArray("position"))?.let { pos ->
            viewModel.updateObjectTransform(lightId, obj.transform.copy(position = pos))
          }
        }
        val finalObj = viewModel.uiState.value.sceneData.findObject(lightId)
        ok(finalObj?.let(::objectToJson) ?: JSONObject())
      }

      "change_light_type" -> {
        val light = resolveLight(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Light not found.")
        val typeStr = args.optString("lightType", "").trim().uppercase(Locale.US)
        val type = runCatching { LightType.valueOf(typeStr) }.getOrNull()
          ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "Invalid lightType '$typeStr'.")
        viewModel.updateLightSettings(light.id, light.effectiveLight.copy(type = type))
        ok(viewModel.uiState.value.sceneData.findObject(light.id)?.let(::objectToJson) ?: JSONObject())
      }

      "adjust_light_intensity" -> {
        val light = resolveLight(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Light not found.")
        if (!args.has("intensity")) return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "Missing intensity.")
        val intensity = args.optDouble("intensity").toFloat().coerceIn(0f, 12f)
        viewModel.updateLightSettings(light.id, light.effectiveLight.copy(intensity = intensity))
        ok(viewModel.uiState.value.sceneData.findObject(light.id)?.let(::objectToJson) ?: JSONObject())
      }

      "change_light_color" -> {
        val light = resolveLight(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Light not found.")
        val c = PolyforgeAiToolBridge.parseHexColorRgb(args.optString("color", "#FFFFFF"))
        viewModel.updateLightSettings(light.id, light.effectiveLight.copy(colorRgb = floatArrayOf(c[0], c[1], c[2])))
        ok(viewModel.uiState.value.sceneData.findObject(light.id)?.let(::objectToJson) ?: JSONObject())
      }

      "position_light" -> {
        val light = resolveLight(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Light not found.")
        val pos = parseVec3Strict(args.optJSONArray("position"))
          ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "position must be [x,y,z] numbers.")
        viewModel.updateObjectTransform(light.id, light.transform.copy(position = pos), recordUndoImmediately = true)
        ok(viewModel.uiState.value.sceneData.findObject(light.id)?.let(::objectToJson) ?: JSONObject())
      }

      // ==================== E. Camera ====================
      "create_camera" -> {
        viewModel.addCamera()
        val camId = viewModel.uiState.value.selectedObjectId
          ?: return@withContext err(NexoraErrorCodes.INTERNAL_ERROR, "Failed to create camera.")
        val name = args.optString("name", "").trim()
        if (name.isNotEmpty()) viewModel.renameObject(camId, name.take(64))
        val cam = viewModel.uiState.value.sceneData.findObject(camId)
        if (cam != null) {
          if (args.has("focalLengthMm")) {
            val fl = args.optDouble("focalLengthMm").toFloat().coerceIn(12f, 200f)
            viewModel.updateCameraSettings(camId, cam.effectiveCamera.copy(focalLengthMm = fl, fovDeg = CameraSettings.fovFromFocalLength(fl)))
          }
          parseVec3Strict(args.optJSONArray("position"))?.let { pos ->
            viewModel.updateObjectTransform(camId, cam.transform.copy(position = pos))
          }
        }
        ok(viewModel.uiState.value.sceneData.findObject(camId)?.let(::objectToJson) ?: JSONObject())
      }

      "set_camera_position" -> {
        val cam = resolveCamera(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Camera not found.")
        val pos = parseVec3Strict(args.optJSONArray("position"))
          ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "position must be [x,y,z] numbers.")
        viewModel.updateObjectTransform(cam.id, cam.transform.copy(position = pos), recordUndoImmediately = true)
        ok(viewModel.uiState.value.sceneData.findObject(cam.id)?.let(::objectToJson) ?: JSONObject())
      }

      "set_camera_rotation" -> {
        val cam = resolveCamera(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Camera not found.")
        val rot = parseVec3Strict(args.optJSONArray("rotationDeg"))
          ?: return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "rotationDeg must be [x,y,z] numbers.")
        viewModel.updateObjectTransform(cam.id, cam.transform.copy(rotationDeg = rot), recordUndoImmediately = true)
        ok(viewModel.uiState.value.sceneData.findObject(cam.id)?.let(::objectToJson) ?: JSONObject())
      }

      "change_focal_length" -> {
        val cam = resolveCamera(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Camera not found.")
        if (!args.has("focalLengthMm")) return@withContext err(NexoraErrorCodes.INVALID_ARGUMENTS, "Missing focalLengthMm.")
        val fl = args.optDouble("focalLengthMm").toFloat().coerceIn(12f, 200f)
        val fov = CameraSettings.fovFromFocalLength(fl)
        viewModel.updateCameraSettings(cam.id, cam.effectiveCamera.copy(focalLengthMm = fl, fovDeg = fov))
        ok(JSONObject().apply {
          put("cameraId", cam.id)
          put("focalLengthMm", fl.toDouble())
          put("fovDeg", fov.toDouble())
        })
      }

      "set_camera_active" -> {
        val cam = resolveCamera(args.optString("target", ""))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Camera not found.")
        viewModel.selectSceneCamera(cam.id)
        ok(JSONObject().apply { put("activeCameraId", cam.id); put("name", cam.name) })
      }

      // ==================== F. Animation ====================
      "create_keyframe" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        val frame = args.optInt("frame", viewModel.uiState.value.currentFrame.toInt())
          .coerceIn(viewModel.uiState.value.startFrame, viewModel.uiState.value.endFrame)
        viewModel.selectObject(target.id)
        viewModel.scrubFrame(frame.toFloat())
        viewModel.addOrUpdateKeyframe()
        ok(JSONObject().apply { put("objectId", target.id); put("frame", frame) })
      }

      "change_object_transform" -> {
        val target = resolveObject(args.optString("target", "selected"))
          ?: return@withContext err(NexoraErrorCodes.NOT_FOUND, "Target object not found.")
        val next = target.transform.copy(
          position = parseVec3Strict(args.optJSONArray("position")) ?: target.transform.position,
          rotationDeg = parseVec3Strict(args.optJSONArray("rotationDeg")) ?: target.transform.rotationDeg,
          scale = parseVec3Strict(args.optJSONArray("scale"))?.let {
            Vec3(it.x.coerceIn(0.01f, 100f), it.y.coerceIn(0.01f, 100f), it.z.coerceIn(0.01f, 100f))
          } ?: target.transform.scale,
        )
        viewModel.updateObjectTransform(target.id, next, recordUndoImmediately = true)
        if (args.optBoolean("recordKeyframe", false)) {
          val frame = args.optInt("frame", viewModel.uiState.value.currentFrame.toInt())
          viewModel.selectObject(target.id)
          viewModel.scrubFrame(frame.toFloat())
          viewModel.addOrUpdateKeyframe()
        }
        ok(viewModel.uiState.value.sceneData.findObject(target.id)?.let(::objectToJson) ?: JSONObject())
      }

      "set_animation_duration" -> {
        val cur = viewModel.uiState.value
        val start = args.optInt("startFrame", cur.startFrame).coerceIn(0, 1000)
        val end = args.optInt("endFrame", cur.endFrame).coerceIn(start + 1, 2400)
        viewModel.setFrameRange(start, end)
        ok(JSONObject().apply { put("startFrame", start); put("endFrame", end) })
      }

      "play_animation" -> {
        if (!viewModel.uiState.value.isPlaying) viewModel.togglePlayback()
        ok(JSONObject().apply { put("isPlaying", true); put("frame", viewModel.uiState.value.currentFrame.toDouble()) })
      }

      "stop_animation" -> {
        if (viewModel.uiState.value.isPlaying) viewModel.togglePlayback()
        ok(JSONObject().apply { put("isPlaying", false); put("frame", viewModel.uiState.value.currentFrame.toDouble()) })
      }

      // ==================== G. Rendering & Export ====================
      "configure_render_settings" -> {
        val cur = viewModel.uiState.value.renderConfig
        val nextRes = when (args.optString("resolution", "").trim().uppercase(Locale.US)) {
          "HD_720", "720P" -> com.example.engine.render.RenderResolution.HD_720
          "FHD_1080", "1080P" -> com.example.engine.render.RenderResolution.FHD_1080
          "UHD_4K", "4K" -> com.example.engine.render.RenderResolution.UHD_4K
          else -> cur.resolution
        }
        val nextMode = when (args.optString("mode", "").trim().uppercase(Locale.US)) {
          "PREVIEW" -> com.example.engine.render.RenderMode.PREVIEW
          "HIGH_QUALITY" -> com.example.engine.render.RenderMode.HIGH_QUALITY
          else -> cur.mode
        }
        val next = cur.copy(
          resolution = nextRes,
          mode = nextMode,
          samples = args.optInt("samples", cur.samples).coerceIn(1, 32),
          enableShadows = args.optBoolean("enableShadows", cur.enableShadows),
          enableAo = args.optBoolean("enableAo", cur.enableAo),
        )
        viewModel.updateRenderConfig(next)
        ok(JSONObject().apply {
          put("resolution", next.resolution.name)
          put("width", next.resolution.width)
          put("height", next.resolution.height)
          put("mode", next.mode.name)
          put("samples", next.samples)
          put("enableShadows", next.enableShadows)
          put("enableAo", next.enableAo)
        })
      }

      "start_render" -> {
        if (viewModel.uiState.value.isRendering) {
          return@withContext ok(JSONObject().apply { put("status", "already_rendering") })
        }
        viewModel.startStillRender()
        ok(JSONObject().apply { put("status", "started") })
      }

      "check_render_status" -> {
        val st = viewModel.uiState.value
        ok(JSONObject().apply {
          put("isRendering", st.isRendering)
          put("isExporting", st.isExporting)
          put("currentSample", st.renderProgress?.currentSample ?: 0)
          put("totalSamples", st.renderProgress?.totalSamples ?: st.renderConfig.samples)
          put("error", st.exportError ?: JSONObject.NULL)
          put("hasRenderedOutput", st.renderedBitmap != null)
        })
      }

      "export_output" -> {
        val formatStr = args.optString("format", "GLB").trim().uppercase(Locale.US)
        val format = when (formatStr) {
          "GLB" -> ModelFormat.GLB
          "GLTF" -> ModelFormat.GLTF
          "OBJ" -> ModelFormat.OBJ
          "STL" -> ModelFormat.STL
          "PLY" -> ModelFormat.PLY
          else -> return@withContext err(
            NexoraErrorCodes.NOT_SUPPORTED,
            "Export format '$formatStr' is not supported via NEXORA @CONNECT. Supported: GLB, GLTF, OBJ, STL, PLY.",
          )
        }
        val baseName = NexoraProtocolHandler.sanitizeExportBaseName(
          args.optString("fileName", viewModel.uiState.value.projectName),
        )
        val exportDir = File(appContext.filesDir, "nexora_exports").apply { mkdirs() }
        val outFile = File(exportDir, "$baseName.${format.primaryExtension}")
        if (outFile.exists() && !confirmed) {
          return@withContext NexoraToolExecutionOutcome(
            success = false,
            errorCode = NexoraErrorCodes.CONFIRMATION_REQUIRED,
            errorDescription = "File '${outFile.name}' already exists in sandboxed exports.",
            requiresConfirmationReason = "Export '${outFile.name}' already exists and will be overwritten. Approve in POLYFORGE 3D.",
            updatedSceneSummary = buildSceneSummary(),
          )
        }
        val sceneSnapshot = viewModel.uiState.value.sceneData
        val exportResult = withContext(Dispatchers.IO) {
          Universal3DExporter.exportToBytes(sceneSnapshot, baseName, format)
        }
        when (exportResult) {
          is UniversalExportResult.Success -> {
            withContext(Dispatchers.IO) { outFile.writeBytes(exportResult.bytes) }
            ok(JSONObject().apply {
              put("format", format.name)
              put("fileName", outFile.name)
              put("sandboxRelativePath", "nexora_exports/${outFile.name}")
              put("byteSize", exportResult.bytes.size)
              put("triangleCount", exportResult.triangleCount)
            })
          }
          is UniversalExportResult.Error -> err(NexoraErrorCodes.INTERNAL_ERROR, exportResult.message)
        }
      }

      else -> err(NexoraErrorCodes.NOT_SUPPORTED, "Tool '$toolName' is not implemented.")
    }
  }

  private fun addPrimitiveTool(kind: PrimitiveKind, args: JSONObject): NexoraToolExecutionOutcome {
    viewModel.addPrimitive(kind)
    val id = viewModel.uiState.value.selectedObjectId
      ?: return err(NexoraErrorCodes.INTERNAL_ERROR, "Failed to create ${kind.name}.")
    val customName = args.optString("name", "").trim()
    if (customName.isNotEmpty()) viewModel.renameObject(id, customName.take(64))
    val pos = parseVec3Strict(args.optJSONArray("position"))
    if (pos != null) {
      val obj = viewModel.uiState.value.sceneData.findObject(id)
      if (obj != null) viewModel.updateObjectTransform(id, obj.transform.copy(position = pos))
    }
    val created = viewModel.uiState.value.sceneData.findObject(id)
    return ok(created?.let(::objectToJson) ?: JSONObject().apply { put("id", id) })
  }

  private fun resolveObject(raw: String): SceneObject? {
    val st = viewModel.uiState.value
    val key = raw.trim()
    if (key.isEmpty() || key.equals("selected", ignoreCase = true)) return st.selectedObject
    return st.sceneData.findObject(key)
      ?: st.sceneData.objects.firstOrNull { it.name.equals(key, ignoreCase = true) }
      ?: st.sceneData.objects.firstOrNull { it.name.contains(key, ignoreCase = true) }
  }

  private fun resolveLight(raw: String): SceneObject? {
    val st = viewModel.uiState.value
    val key = raw.trim()
    if (key.isNotEmpty() && !key.equals("selected", ignoreCase = true)) {
      val direct = resolveObject(key)
      if (direct?.type == ObjectType.LIGHT) return direct
    }
    if (st.selectedObject?.type == ObjectType.LIGHT) return st.selectedObject
    return st.sceneData.lights().firstOrNull()
  }

  private fun resolveCamera(raw: String): SceneObject? {
    val st = viewModel.uiState.value
    val key = raw.trim()
    if (key.isNotEmpty() && !key.equals("selected", ignoreCase = true)) {
      val direct = resolveObject(key)
      if (direct?.type == ObjectType.CAMERA) return direct
    }
    if (st.selectedObject?.type == ObjectType.CAMERA) return st.selectedObject
    return st.sceneData.findObject(st.settings.activeCameraId) ?: st.sceneData.cameras().firstOrNull()
  }

  private fun parseVec3Strict(arr: JSONArray?): Vec3? {
    if (arr == null || arr.length() != 3) return null
    val x = arr.optDouble(0, Double.NaN)
    val y = arr.optDouble(1, Double.NaN)
    val z = arr.optDouble(2, Double.NaN)
    if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return null
    return Vec3(x.toFloat().coerceIn(-1000f, 1000f), y.toFloat().coerceIn(-1000f, 1000f), z.toFloat().coerceIn(-1000f, 1000f))
  }

  private fun buildSceneSummary(includeDetailedObjects: Boolean = false): JSONObject {
    val st = viewModel.uiState.value
    val scene = st.sceneData
    return JSONObject().apply {
      put("projectName", st.projectName)
      put("activeSceneId", st.activeSceneId)
      put("activeSceneName", st.activeSceneSlot?.name ?: "Scene 1")
      put("objectCount", scene.objects.size)
      put("materialCount", scene.materials.size)
      put("selectedObjectId", st.selectedObjectId ?: JSONObject.NULL)
      put("activeCameraId", st.settings.activeCameraId ?: JSONObject.NULL)
      put("currentFrame", st.currentFrame.toDouble())
      put("startFrame", st.startFrame)
      put("endFrame", st.endFrame)
      put("isPlaying", st.isPlaying)
      if (includeDetailedObjects) {
        put("objects", JSONArray().apply { scene.objects.forEach { put(objectToJson(it)) } })
        put("materials", JSONArray().apply { scene.materials.values.forEach { put(materialToJson(it)) } })
      }
    }
  }

  private fun objectToJson(obj: SceneObject): JSONObject = JSONObject().apply {
    put("id", obj.id)
    put("name", obj.name)
    put("type", obj.type.name)
    put("visible", obj.visible)
    put("position", JSONArray(listOf(obj.transform.position.x.toDouble(), obj.transform.position.y.toDouble(), obj.transform.position.z.toDouble())))
    put("rotationDeg", JSONArray(listOf(obj.transform.rotationDeg.x.toDouble(), obj.transform.rotationDeg.y.toDouble(), obj.transform.rotationDeg.z.toDouble())))
    put("scale", JSONArray(listOf(obj.transform.scale.x.toDouble(), obj.transform.scale.y.toDouble(), obj.transform.scale.z.toDouble())))
    if (obj.type == ObjectType.MESH) {
      put("triangleCount", obj.triangleCount)
    } else if (obj.type == ObjectType.LIGHT) {
      put("lightType", obj.effectiveLight.type.name)
      put("intensity", obj.effectiveLight.intensity.toDouble())
    } else if (obj.type == ObjectType.CAMERA) {
      put("focalLengthMm", obj.effectiveCamera.focalLengthMm.toDouble())
      put("fovDeg", obj.effectiveCamera.fovDeg.toDouble())
    }
  }

  private fun materialToJson(mat: MaterialData): JSONObject = JSONObject().apply {
    put("id", mat.id)
    put("name", mat.name)
    put("metallic", mat.metallic.toDouble())
    put("roughness", mat.roughness.toDouble())
    put("opacity", mat.opacity.toDouble())
    put("normalScale", mat.normalScale.toDouble())
  }

  private fun ok(result: JSONObject): NexoraToolExecutionOutcome = NexoraToolExecutionOutcome(
    success = true,
    resultJson = result,
    updatedSceneSummary = buildSceneSummary(),
  )

  private fun err(code: String, description: String): NexoraToolExecutionOutcome = NexoraToolExecutionOutcome(
    success = false,
    errorCode = code,
    errorDescription = description,
    updatedSceneSummary = buildSceneSummary(),
  )
}

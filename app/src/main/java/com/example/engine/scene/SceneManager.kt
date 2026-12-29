package com.example.engine.scene

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

data class SceneCollection(
  val id: String = "col_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val visible: Boolean = true,
  val locked: Boolean = false,
  val expanded: Boolean = true,
  val parentCollectionId: String? = null,
  val objectIds: Set<String> = emptySet(),
)

data class StudioSceneSlot(
  val id: String = "scn_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val sceneData: SceneData,
  val collections: List<SceneCollection> = listOf(defaultCollection(sceneData)),
  val updatedAt: Long = System.currentTimeMillis(),
) {
  companion object {
    fun defaultCollection(sceneData: SceneData): SceneCollection = SceneCollection(
      id = "col_main",
      name = "Main Collection",
      objectIds = sceneData.objects.map { it.id }.toSet(),
    )
  }
}

data class SceneProjectBundle(
  val projectName: String,
  val activeSceneId: String,
  val scenes: List<StudioSceneSlot>,
  val savedAt: Long = System.currentTimeMillis(),
)

data class SavedProjectMeta(
  val fileName: String,
  val projectName: String,
  val sceneCount: Int,
  val objectCount: Int,
  val savedAt: Long,
)

object SceneManager {
  private const val PROJECTS_DIR = "projects"

  private fun projectsDir(context: Context): File = File(context.filesDir, PROJECTS_DIR).apply { mkdirs() }

  /**
   * Assigns or clears parentId while preventing cycles (an object cannot be parented to itself or a descendant).
   */
  fun setObjectParent(scene: SceneData, childId: String, newParentId: String?): SceneData {
    if (childId == newParentId) return scene
    if (newParentId != null) {
      if (scene.findObject(newParentId) == null) return scene
      val subtree = scene.subtreeIds(childId)
      if (newParentId in subtree) return scene // cycle guard
    }
    return scene.copy(
      objects = scene.objects.map { obj ->
        if (obj.id == childId) obj.copy(parentId = newParentId) else obj
      }
    )
  }

  fun toggleObjectLocked(scene: SceneData, objectId: String): SceneData =
    scene.copy(
      objects = scene.objects.map { obj ->
        if (obj.id == objectId) obj.copy(locked = !obj.locked) else obj
      }
    )

  fun toggleObjectHideFromRender(scene: SceneData, objectId: String): SceneData =
    scene.copy(
      objects = scene.objects.map { obj ->
        if (obj.id == objectId) obj.copy(hideFromRender = !obj.hideFromRender) else obj
      }
    )

  fun assignToCollection(collections: List<SceneCollection>, objectId: String, targetCollectionId: String): List<SceneCollection> =
    collections.map { col ->
      if (col.id == targetCollectionId) col.copy(objectIds = col.objectIds + objectId)
      else col.copy(objectIds = col.objectIds - objectId)
    }

  fun toggleCollectionVisibility(
    scene: SceneData,
    collections: List<SceneCollection>,
    collectionId: String,
  ): Pair<SceneData, List<SceneCollection>> {
    val target = collections.firstOrNull { it.id == collectionId } ?: return scene to collections
    val nextVis = !target.visible
    val nextCols = collections.map { if (it.id == collectionId) it.copy(visible = nextVis) else it }
    val nextObjs = scene.objects.map { o ->
      if (o.id in target.objectIds) o.copy(visible = nextVis) else o
    }
    return scene.copy(objects = nextObjs) to nextCols
  }

  fun toggleCollectionLocked(
    scene: SceneData,
    collections: List<SceneCollection>,
    collectionId: String,
  ): Pair<SceneData, List<SceneCollection>> {
    val target = collections.firstOrNull { it.id == collectionId } ?: return scene to collections
    val nextLock = !target.locked
    val nextCols = collections.map { if (it.id == collectionId) it.copy(locked = nextLock) else it }
    val nextObjs = scene.objects.map { o ->
      if (o.id in target.objectIds) o.copy(locked = nextLock) else o
    }
    return scene.copy(objects = nextObjs) to nextCols
  }

  fun duplicateSceneSlot(slot: StudioSceneSlot): StudioSceneSlot {
    val copyData = slot.sceneData.copy(
      objects = slot.sceneData.objects.map { it.copy(primitives = it.primitives.map { p -> p.copy() }) },
    )
    return StudioSceneSlot(
      name = "${slot.name} Copy",
      sceneData = copyData,
      collections = slot.collections.map { it.copy(objectIds = it.objectIds.toSet()) },
    )
  }

  fun saveBundleToStorage(context: Context, bundle: SceneProjectBundle): Result<File> = runCatching {
    val safeName = bundle.projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_').ifBlank { "project" }
    val outFile = File(projectsDir(context), "${safeName}.polyforge.json")
    val json = serializeBundle(bundle)
    outFile.writeText(json)
    outFile
  }

  fun listSavedProjects(context: Context): List<SavedProjectMeta> {
    val dir = projectsDir(context)
    return dir.listFiles { f -> f.name.endsWith(".polyforge.json") }
      ?.mapNotNull { file ->
        runCatching {
          val root = JSONObject(file.readText())
          if (root.optString("format") == "polyforge_project_v2") {
            val payload = root.optString("payload", "")
            val payloadRoot = if (payload.isNotEmpty()) runCatching { JSONObject(payload) }.getOrNull() else null
            val sceneCount = payloadRoot?.optJSONArray("scenes")?.length() ?: 1
            SavedProjectMeta(
              fileName = file.name,
              projectName = root.optString("projectName", file.nameWithoutExtension),
              sceneCount = sceneCount,
              objectCount = root.optInt("objectCount", 0),
              savedAt = root.optLong("savedAt", file.lastModified()),
            )
          } else {
            val scenesArr = root.getJSONArray("scenes")
            var objCount = 0
            for (i in 0 until scenesArr.length()) {
              objCount += scenesArr.getJSONObject(i).getJSONObject("sceneData").getJSONArray("objects").length()
            }
            SavedProjectMeta(
              fileName = file.name,
              projectName = root.optString("projectName", file.nameWithoutExtension),
              sceneCount = scenesArr.length(),
              objectCount = objCount,
              savedAt = root.optLong("savedAt", file.lastModified()),
            )
          }
        }.getOrNull()
      }
      ?.sortedByDescending { it.savedAt }
      ?: emptyList()
  }

  fun loadBundleFromStorage(context: Context, fileName: String): Result<SceneProjectBundle> = runCatching {
    // Path confinement check against traversal
    val dir = projectsDir(context).canonicalFile
    val target = File(dir, File(fileName).name).canonicalFile
    require(target.path.startsWith(dir.path + File.separator)) { "Invalid project file path" }
    require(target.exists()) { "Saved project not found" }
    ProjectRecoveryManager.unwrapBundle(target.readText(Charsets.UTF_8)).getOrThrow()
  }

  fun deleteSavedProject(context: Context, fileName: String): Boolean {
    val dir = projectsDir(context).canonicalFile
    val target = File(dir, File(fileName).name).canonicalFile
    if (!target.path.startsWith(dir.path + File.separator)) return false
    return target.delete()
  }

  /**
   * Full lossless serialization of project scenes, collections, transforms, parents, locks,
   * cameras, lights, materials, textures, skins, and animations.
   */
  fun serializeBundle(bundle: SceneProjectBundle): String {
    val root = JSONObject()
    root.put("version", 1)
    root.put("projectName", bundle.projectName)
    root.put("activeSceneId", bundle.activeSceneId)
    root.put("savedAt", bundle.savedAt)
    val scenesArr = JSONArray()
    bundle.scenes.forEach { slot ->
      scenesArr.put(
        JSONObject().apply {
          put("id", slot.id)
          put("name", slot.name)
          put("updatedAt", slot.updatedAt)
          put("sceneData", serializeSceneData(slot.sceneData))
          val colArr = JSONArray()
          slot.collections.forEach { c ->
            colArr.put(
              JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("visible", c.visible)
                put("locked", c.locked)
                put("expanded", c.expanded)
                put("parentCollectionId", c.parentCollectionId ?: JSONObject.NULL)
                val ids = JSONArray()
                c.objectIds.forEach { ids.put(it) }
                put("objectIds", ids)
              }
            )
          }
          put("collections", colArr)
        }
      )
    }
    root.put("scenes", scenesArr)
    return root.toString()
  }

  fun deserializeBundle(json: String): SceneProjectBundle? = runCatching {
    val root = JSONObject(json)
    val scenesArr = root.getJSONArray("scenes")
    val scenes = (0 until scenesArr.length()).map { i ->
      val o = scenesArr.getJSONObject(i)
      val sd = deserializeSceneData(o.getJSONObject("sceneData"))
      val colArr = o.optJSONArray("collections")
      val cols = if (colArr != null && colArr.length() > 0) {
        (0 until colArr.length()).map { ci ->
          val co = colArr.getJSONObject(ci)
          val idsArr = co.optJSONArray("objectIds")
          val ids = mutableSetOf<String>()
          if (idsArr != null) {
            for (k in 0 until idsArr.length()) ids.add(idsArr.getString(k))
          }
          SceneCollection(
            id = co.getString("id"),
            name = co.getString("name"),
            visible = co.optBoolean("visible", true),
            locked = co.optBoolean("locked", false),
            expanded = co.optBoolean("expanded", true),
            parentCollectionId = co.optString("parentCollectionId").takeIf { it.isNotBlank() && it != "null" },
            objectIds = ids,
          )
        }
      } else listOf(StudioSceneSlot.defaultCollection(sd))
      StudioSceneSlot(
        id = o.getString("id"),
        name = o.getString("name"),
        sceneData = sd,
        collections = cols,
        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
      )
    }
    if (scenes.isEmpty()) return null
    val activeId = root.optString("activeSceneId", scenes.first().id).let { id ->
      if (scenes.any { it.id == id }) id else scenes.first().id
    }
    SceneProjectBundle(
      projectName = root.optString("projectName", "Untitled Project"),
      activeSceneId = activeId,
      scenes = scenes,
      savedAt = root.optLong("savedAt", System.currentTimeMillis()),
    )
  }.getOrNull()

  fun serializeSceneData(sd: SceneData): JSONObject = JSONObject().apply {
    // Textures (PNG base64)
    val texObj = JSONObject()
    sd.textures.forEach { (id, tex) ->
      val pngBytes = runCatching {
        val baos = ByteArrayOutputStream()
        tex.bitmap.compress(Bitmap.CompressFormat.PNG, 90, baos)
        baos.toByteArray()
      }.getOrNull()
      texObj.put(
        id,
        JSONObject().apply {
          put("id", tex.id)
          put("name", tex.name)
          if (pngBytes != null) put("png", Base64.encodeToString(pngBytes, Base64.NO_WRAP))
        }
      )
    }
    put("textures", texObj)

    // Materials
    val matObj = JSONObject()
    sd.materials.forEach { (id, m) ->
      matObj.put(
        id,
        JSONObject().apply {
          put("id", m.id); put("name", m.name)
          put("baseColor", encodeFloatArray(m.baseColor))
          put("metallic", m.metallic.toDouble()); put("roughness", m.roughness.toDouble())
          put("emissive", encodeFloatArray(m.emissive))
          put("baseColorTextureId", m.baseColorTextureId ?: JSONObject.NULL)
          put("normalTextureId", m.normalTextureId ?: JSONObject.NULL)
          put("normalScale", m.normalScale.toDouble())
          put("doubleSided", m.doubleSided)
          put("alphaMode", m.alphaMode.name)
          put("alphaCutoff", m.alphaCutoff.toDouble())
          put("unlit", m.unlit)
          put("specular", m.specular.toDouble())
          put("heightScale", m.heightScale.toDouble())
          put("heightTextureId", m.heightTextureId ?: JSONObject.NULL)
          put("aoStrength", m.aoStrength.toDouble())
          put("aoTextureId", m.aoTextureId ?: JSONObject.NULL)
          put("category", m.category)
        }
      )
    }
    put("materials", matObj)

    // Skins
    val skinObj = JSONObject()
    sd.skins.forEach { (id, sk) ->
      skinObj.put(
        id,
        JSONObject().apply {
          put("id", sk.id); put("name", sk.name)
          put("joints", JSONArray(sk.jointObjectIds))
          val ibm = JSONArray()
          sk.inverseBindMatrices.forEach { ibm.put(encodeFloatArray(it)) }
          put("ibm", ibm)
        }
      )
    }
    put("skins", skinObj)

    // Objects
    val objs = JSONArray()
    sd.objects.forEach { obj ->
      objs.put(
        JSONObject().apply {
          put("id", obj.id); put("name", obj.name); put("type", obj.type.name)
          put("parentId", obj.parentId ?: JSONObject.NULL)
          put("pos", encodeVec3(obj.transform.position))
          put("rot", encodeVec3(obj.transform.rotationDeg))
          put("scale", encodeVec3(obj.transform.scale))
          put("visible", obj.visible); put("locked", obj.locked)
          put("hideFromRender", obj.hideFromRender)
          put("isImported", obj.isImported)
          put("sourceFileName", obj.sourceFileName ?: JSONObject.NULL)
          put("primitiveKind", obj.primitiveKind?.name ?: JSONObject.NULL)
          put("materialId", obj.materialId ?: JSONObject.NULL)
          put("skinId", obj.skinId ?: JSONObject.NULL)
          obj.imagePlaneSettings?.let { ip ->
            put(
              "imagePlane",
              JSONObject().apply {
                put("mode", ip.mode.name)
                put("sourceName", ip.sourceName)
                put("mimeType", ip.mimeType)
                put("originalWidth", ip.originalWidth)
                put("originalHeight", ip.originalHeight)
                put("decodedWidth", ip.decodedWidth)
                put("decodedHeight", ip.decodedHeight)
                put("maxResolution", ip.maxResolution)
                put("sourceUriString", ip.sourceUriString ?: JSONObject.NULL)
                put("opacity", ip.opacity.toDouble())
                put("preserveAspectRatio", ip.preserveAspectRatio)
                put("doubleSided", ip.doubleSided)
                put("hasAlpha", ip.hasAlpha)
              }
            )
          }

          obj.cameraSettings?.let { c ->
            put(
              "camera",
              JSONObject().apply {
                put("projection", c.projection.name)
                put("fovDeg", c.fovDeg.toDouble())
                put("focalLengthMm", c.focalLengthMm.toDouble())
                put("orthoScale", c.orthoScale.toDouble())
                put("nearClip", c.nearClip.toDouble())
                put("farClip", c.farClip.toDouble())
                put("dofEnabled", c.dofEnabled)
                put("focusDistance", c.focusDistance.toDouble())
                put("apertureFStop", c.apertureFStop.toDouble())
              }
            )
          }
          obj.lightSettings?.let { l ->
            put(
              "light",
              JSONObject().apply {
                put("type", l.type.name)
                put("colorRgb", encodeFloatArray(l.colorRgb))
                put("intensity", l.intensity.toDouble())
                put("range", l.range.toDouble())
                put("spotAngleDeg", l.spotAngleDeg.toDouble())
                put("spotSoftness", l.spotSoftness.toDouble())
                put("areaWidth", l.areaWidth.toDouble())
                put("areaHeight", l.areaHeight.toDouble())
                put("castShadows", l.castShadows)
                put("shadowBias", l.shadowBias.toDouble())
                put("shadowSoftness", l.shadowSoftness.toDouble())
              }
            )
          }

          val prims = JSONArray()
          obj.primitives.forEach { p ->
            prims.put(
              JSONObject().apply {
                put("id", p.id)
                put("positions", encodeFloatArray(p.positions))
                put("normals", encodeFloatArray(p.normals))
                if (p.uvs != null) put("uvs", encodeFloatArray(p.uvs))
                put("indices", encodeIntArray(p.indices))
                put("materialId", p.materialId ?: JSONObject.NULL)
                if (p.jointIndices != null) put("jointIndices", encodeIntArray(p.jointIndices))
                if (p.jointWeights != null) put("jointWeights", encodeFloatArray(p.jointWeights))
              }
            )
          }
          put("primitives", prims)
        }
      )
    }
    put("objects", objs)

    // Animations
    val anims = JSONArray()
    sd.animations.forEach { clip ->
      anims.put(
        JSONObject().apply {
          put("id", clip.id); put("name", clip.name)
          put("durationSec", clip.durationSec.toDouble())
          put("isUserClip", clip.isUserClip)
          val tracks = JSONArray()
          clip.tracks.forEach { tr ->
            tracks.put(
              JSONObject().apply {
                put("targetObjectId", tr.targetObjectId)
                put("path", tr.path.name)
                put("interp", tr.interpolation.name)
                put("times", encodeFloatArray(tr.times))
                put("values", encodeFloatArray(tr.values))
                put("easing", tr.easing.name)
                put("tangentIn", tr.tangentIn.toDouble())
                put("tangentOut", tr.tangentOut.toDouble())
              }
            )
          }
          put("tracks", tracks)
        }
      )
    }
    put("animations", anims)
  }

  fun deserializeSceneData(o: JSONObject): SceneData {
    val textures = LinkedHashMap<String, TextureAsset>()
    o.optJSONObject("textures")?.let { texObj ->
      texObj.keys().forEach { k ->
        val to = texObj.getJSONObject(k)
        val b64 = to.optString("png")
        if (b64.isNotBlank() && b64.length <= 24 * 1024 * 1024) {
          val bmp = try {
            val bytes = Base64.decode(b64, Base64.NO_WRAP)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight.toLong() <= 64_000_000L) {
              var sample = 1
              while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
              BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
              })
            } else null
          } catch (_: OutOfMemoryError) {
            null
          } catch (_: Exception) {
            null
          }
          if (bmp != null) {
            textures[k] = TextureAsset(id = to.getString("id"), name = to.optString("name", "Texture"), bitmap = bmp)
          }
        }
      }
    }

    val materials = LinkedHashMap<String, MaterialData>()
    o.optJSONObject("materials")?.let { matObj ->
      matObj.keys().forEach { k ->
        val m = matObj.getJSONObject(k)
        materials[k] = MaterialData(
          id = m.getString("id"),
          name = m.optString("name", "Material"),
          baseColor = decodeFloatArray(m.getString("baseColor")),
          metallic = m.optDouble("metallic", 0.1).toFloat(),
          roughness = m.optDouble("roughness", 0.5).toFloat(),
          emissive = decodeFloatArray(m.optString("emissive")),
          baseColorTextureId = m.optString("baseColorTextureId").takeIf { it.isNotBlank() && it != "null" },
          normalTextureId = m.optString("normalTextureId").takeIf { it.isNotBlank() && it != "null" },
          normalScale = m.optDouble("normalScale", 1.0).toFloat(),
          doubleSided = m.optBoolean("doubleSided", false),
          alphaMode = runCatching { AlphaMode.valueOf(m.optString("alphaMode")) }.getOrDefault(AlphaMode.OPAQUE),
          alphaCutoff = m.optDouble("alphaCutoff", 0.5).toFloat(),
          unlit = m.optBoolean("unlit", false),
          specular = m.optDouble("specular", 0.5).toFloat(),
          heightScale = m.optDouble("heightScale", 0.0).toFloat(),
          heightTextureId = m.optString("heightTextureId").takeIf { it.isNotBlank() && it != "null" },
          aoStrength = m.optDouble("aoStrength", 1.0).toFloat(),
          aoTextureId = m.optString("aoTextureId").takeIf { it.isNotBlank() && it != "null" },
          category = m.optString("category", "Custom").ifBlank { "Custom" },
        )
      }
    }

    val skins = LinkedHashMap<String, SkinData>()
    o.optJSONObject("skins")?.let { skinObj ->
      skinObj.keys().forEach { k ->
        val sk = skinObj.getJSONObject(k)
        val joints = mutableListOf<String>()
        val ja = sk.getJSONArray("joints")
        for (i in 0 until ja.length()) joints.add(ja.getString(i))
        val ibms = mutableListOf<FloatArray>()
        val ia = sk.getJSONArray("ibm")
        for (i in 0 until ia.length()) ibms.add(decodeFloatArray(ia.getString(i)))
        skins[k] = SkinData(id = sk.getString("id"), name = sk.optString("name", "Armature"), jointObjectIds = joints, inverseBindMatrices = ibms)
      }
    }

    val objects = mutableListOf<SceneObject>()
    val objArr = o.optJSONArray("objects") ?: JSONArray()
    for (i in 0 until objArr.length()) {
      val jo = objArr.getJSONObject(i)
      val prims = mutableListOf<MeshPrimitive>()
      val pa = jo.optJSONArray("primitives") ?: JSONArray()
      for (pi in 0 until pa.length()) {
        val jp = pa.getJSONObject(pi)
        val pos = decodeFloatArray(jp.getString("positions"))
        val rawNorm = decodeFloatArray(jp.getString("normals"))
        val vCount = pos.size / 3
        val safeNorm = if (rawNorm.size >= vCount * 3) rawNorm else FloatArray(vCount * 3).also { out ->
          rawNorm.copyInto(out, 0, 0, minOf(rawNorm.size, out.size))
          var n = (rawNorm.size / 3) * 3 + 1
          while (n < out.size) { out[n] = 1f; n += 3 }
        }
        prims.add(
          MeshPrimitive(
            id = jp.getString("id"),
            positions = pos,
            normals = safeNorm,
            uvs = jp.optString("uvs").takeIf { it.isNotBlank() }?.let { decodeFloatArray(it) },
            indices = decodeIntArray(jp.getString("indices")),
            materialId = jp.optString("materialId").takeIf { it.isNotBlank() && it != "null" },
            bounds = AABB.fromPositions(pos),
            jointIndices = jp.optString("jointIndices").takeIf { it.isNotBlank() }?.let { decodeIntArray(it) },
            jointWeights = jp.optString("jointWeights").takeIf { it.isNotBlank() }?.let { decodeFloatArray(it) },
          )
        )
      }

      val cam = jo.optJSONObject("camera")?.let { c ->
        CameraSettings(
          projection = runCatching { CameraProjectionType.valueOf(c.optString("projection")) }.getOrDefault(CameraProjectionType.PERSPECTIVE),
          fovDeg = c.optDouble("fovDeg", 37.8).toFloat(),
          focalLengthMm = c.optDouble("focalLengthMm", 35.0).toFloat(),
          orthoScale = c.optDouble("orthoScale", 5.0).toFloat(),
          nearClip = c.optDouble("nearClip", 0.08).toFloat(),
          farClip = c.optDouble("farClip", 500.0).toFloat(),
          dofEnabled = c.optBoolean("dofEnabled", false),
          focusDistance = c.optDouble("focusDistance", 5.5).toFloat(),
          apertureFStop = c.optDouble("apertureFStop", 2.8).toFloat(),
        )
      }

      val light = jo.optJSONObject("light")?.let { l ->
        val rawColor = l.optString("colorRgb").takeIf { it.isNotBlank() } ?: l.optString("color")
        LightSettings(
          type = runCatching { LightType.valueOf(l.optString("type")) }.getOrDefault(LightType.POINT),
          colorRgb = if (rawColor.isNotBlank()) decodeFloatArray(rawColor) else floatArrayOf(1f, 0.96f, 0.9f),
          intensity = l.optDouble("intensity", 1.25).toFloat(),
          range = l.optDouble("range", 18.0).toFloat(),
          spotAngleDeg = l.optDouble("spotAngleDeg", 42.0).toFloat(),
          spotSoftness = l.optDouble("spotSoftness", 0.35).toFloat(),
          areaWidth = l.optDouble("areaWidth", 2.2).toFloat(),
          areaHeight = l.optDouble("areaHeight", 2.2).toFloat(),
          castShadows = l.optBoolean("castShadows", true),
          shadowBias = l.optDouble("shadowBias", 0.004).toFloat(),
          shadowSoftness = l.optDouble("shadowSoftness", 1.0).toFloat(),
        )
      }

      objects.add(
        SceneObject(
          id = jo.getString("id"),
          name = jo.getString("name"),
          type = runCatching { ObjectType.valueOf(jo.getString("type")) }.getOrDefault(ObjectType.MESH),
          parentId = jo.optString("parentId").takeIf { it.isNotBlank() && it != "null" },
          transform = Transform(
            position = decodeVec3(jo.getString("pos")),
            rotationDeg = decodeVec3(jo.getString("rot")),
            scale = decodeVec3(jo.getString("scale")),
          ),
          primitives = prims,
          visible = jo.optBoolean("visible", true),
          locked = jo.optBoolean("locked", false),
          hideFromRender = jo.optBoolean("hideFromRender", false),
          isImported = jo.optBoolean("isImported", false),
          sourceFileName = jo.optString("sourceFileName").takeIf { it.isNotBlank() && it != "null" },
          primitiveKind = jo.optString("primitiveKind").takeIf { it.isNotBlank() && it != "null" }?.let { runCatching { PrimitiveKind.valueOf(it) }.getOrNull() },
          materialId = jo.optString("materialId").takeIf { it.isNotBlank() && it != "null" },
          skinId = jo.optString("skinId").takeIf { it.isNotBlank() && it != "null" },
          cameraSettings = cam,
          lightSettings = light,
          imagePlaneSettings = jo.optJSONObject("imagePlane")?.let { ip ->
            ImagePlaneSettings(
              mode = runCatching { ImageImportMode.valueOf(ip.optString("mode")) }.getOrDefault(ImageImportMode.PLANE),
              sourceName = ip.optString("sourceName", ""),
              mimeType = ip.optString("mimeType", "image/png"),
              originalWidth = ip.optInt("originalWidth", 1).coerceAtLeast(1),
              originalHeight = ip.optInt("originalHeight", 1).coerceAtLeast(1),
              decodedWidth = ip.optInt("decodedWidth", 1).coerceAtLeast(1),
              decodedHeight = ip.optInt("decodedHeight", 1).coerceAtLeast(1),
              maxResolution = ip.optInt("maxResolution", 2048).coerceIn(128, 4096),
              sourceUriString = ip.optString("sourceUriString").takeIf { it.isNotBlank() && it != "null" },
              opacity = ip.optDouble("opacity", 1.0).toFloat().coerceIn(0.05f, 1f),
              preserveAspectRatio = ip.optBoolean("preserveAspectRatio", true),
              doubleSided = ip.optBoolean("doubleSided", true),
              hasAlpha = ip.optBoolean("hasAlpha", false),
            )
          },
        )
      )
    }

    val anims = mutableListOf<AnimationClip>()
    val animArr = o.optJSONArray("animations") ?: JSONArray()
    for (i in 0 until animArr.length()) {
      val ja = animArr.getJSONObject(i)
      val trArr = ja.optJSONArray("tracks") ?: JSONArray()
      val tracks = (0 until trArr.length()).mapNotNull { ti ->
        val jt = trArr.getJSONObject(ti)
        val path = runCatching { AnimationPath.valueOf(jt.getString("path")) }.getOrNull() ?: return@mapNotNull null
        val interp = runCatching { AnimationInterpolation.valueOf(jt.getString("interp")) }.getOrDefault(AnimationInterpolation.LINEAR)
        AnimationTrack(
          targetObjectId = jt.getString("targetObjectId"),
          path = path,
          interpolation = interp,
          times = decodeFloatArray(jt.getString("times")),
          values = decodeFloatArray(jt.getString("values")),
          easing = runCatching { EasingType.valueOf(jt.optString("easing", EasingType.AUTO.name)) }.getOrDefault(EasingType.AUTO),
          tangentIn = jt.optDouble("tangentIn", 0.0).toFloat(),
          tangentOut = jt.optDouble("tangentOut", 0.0).toFloat(),
        )
      }
      anims.add(
        AnimationClip(
          id = ja.getString("id"),
          name = ja.getString("name"),
          durationSec = ja.optDouble("durationSec", 1.0).toFloat(),
          tracks = tracks,
          isUserClip = ja.optBoolean("isUserClip", false),
        )
      )
    }

    return SceneData(objects = objects, materials = materials, textures = textures, animations = anims, skins = skins)
  }

  private fun encodeVec3(v: Vec3): String = encodeFloatArray(floatArrayOf(v.x, v.y, v.z))
  private fun decodeVec3(s: String): Vec3 {
    val a = decodeFloatArray(s)
    return if (a.size >= 3) Vec3(a[0], a[1], a[2]) else Vec3.ZERO
  }

  private fun encodeFloatArray(arr: FloatArray): String {
    val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
    for (f in arr) bb.putFloat(f)
    return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
  }

  private fun decodeFloatArray(b64: String): FloatArray {
    val bytes = runCatching { Base64.decode(b64, Base64.NO_WRAP) }.getOrNull() ?: return FloatArray(0)
    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val out = FloatArray(bytes.size / 4)
    for (i in out.indices) out[i] = bb.getFloat()
    return out
  }

  private fun encodeIntArray(arr: IntArray): String {
    val bb = ByteBuffer.allocate(arr.size * 4).order(ByteOrder.LITTLE_ENDIAN)
    for (v in arr) bb.putInt(v)
    return Base64.encodeToString(bb.array(), Base64.NO_WRAP)
  }

  private fun decodeIntArray(b64: String): IntArray {
    val bytes = runCatching { Base64.decode(b64, Base64.NO_WRAP) }.getOrNull() ?: return IntArray(0)
    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val out = IntArray(bytes.size / 4)
    for (i in out.indices) out[i] = bb.getInt()
    return out
  }
}

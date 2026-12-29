package com.example.engine.universal.exporters

import android.graphics.Bitmap
import android.util.Base64
import com.example.engine.math.Mat4
import com.example.engine.math.Quat
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * Real glTF 2.0 Exporter producing both self-contained Binary (.glb) and embedded JSON (.gltf).
 * Preserves meshes, normals, UVs, PBR materials, embedded PNG textures, node hierarchy,
 * transforms, skins/joints/inverseBindMatrices, and animation clips.
 */
object GltfExporter {
  private const val GLB_MAGIC = 0x46546C67
  private const val CHUNK_JSON = 0x4E4F534A
  private const val CHUNK_BIN = 0x004E4942

  fun export(
    scene: SceneData,
    baseName: String,
    binary: Boolean,
    options: ExportOptions,
  ): UniversalExportResult {
    val objects = ExportSceneHelper.collectExportObjects(scene, options)
    if (objects.isEmpty()) {
      return UniversalExportResult.Error("No objects available to export.", if (binary) ModelFormat.GLB else ModelFormat.GLTF)
    }

    val bin = ByteArrayOutputStream()
    val bufferViews = JSONArray()
    val accessors = JSONArray()
    val images = JSONArray()
    val textures = JSONArray()
    val materials = JSONArray()
    val meshes = JSONArray()
    val nodes = JSONArray()
    val skins = JSONArray()
    val animations = JSONArray()
    val warnings = ArrayList<String>()

    fun align4() {
      val rem = bin.size() % 4
      if (rem != 0) repeat(4 - rem) { bin.write(0) }
    }

    fun addBufferView(data: ByteArray, target: Int? = null): Int {
      align4()
      val offset = bin.size()
      bin.write(data)
      val bv = JSONObject().apply {
        put("buffer", 0)
        put("byteOffset", offset)
        put("byteLength", data.size)
        if (target != null) put("target", target)
      }
      val idx = bufferViews.length()
      bufferViews.put(bv)
      return idx
    }

    fun addFloatAccessor(values: FloatArray, type: String, comps: Int, target: Int? = null, includeMinMax: Boolean = false): Int {
      val bb = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
      values.forEach { bb.putFloat(if (it.isFinite()) it else 0f) }
      val bvIdx = addBufferView(bb.array(), target)
      val count = values.size / comps
      val acc = JSONObject().apply {
        put("bufferView", bvIdx)
        put("componentType", 5126) // FLOAT
        put("count", count)
        put("type", type)
        if (includeMinMax && count > 0) {
          val mn = FloatArray(comps) { Float.POSITIVE_INFINITY }
          val mx = FloatArray(comps) { Float.NEGATIVE_INFINITY }
          for (i in 0 until count) {
            for (c in 0 until comps) {
              val v = values[i * comps + c].let { if (it.isFinite()) it else 0f }
              mn[c] = min(mn[c], v)
              mx[c] = max(mx[c], v)
            }
          }
          put("min", JSONArray(mn.toList()))
          put("max", JSONArray(mx.toList()))
        }
      }
      val idx = accessors.length()
      accessors.put(acc)
      return idx
    }

    fun addIndexAccessor(indices: IntArray): Int {
      val bb = ByteBuffer.allocate(indices.size * 4).order(ByteOrder.LITTLE_ENDIAN)
      indices.forEach { bb.putInt(it.coerceAtLeast(0)) }
      val bvIdx = addBufferView(bb.array(), 34963) // ELEMENT_ARRAY_BUFFER
      val acc = JSONObject().apply {
        put("bufferView", bvIdx)
        put("componentType", 5125) // UNSIGNED_INT
        put("count", indices.size)
        put("type", "SCALAR")
      }
      val idx = accessors.length()
      accessors.put(acc)
      return idx
    }

    // 1. Textures (optional)
    val texIdToGltfIdx = HashMap<String, Int>()
    if (options.embedTextures) {
      for ((texId, asset) in scene.textures) {
        if (asset.bitmap.isRecycled) continue
        val pngOut = ByteArrayOutputStream()
        val ok = runCatching { asset.bitmap.compress(Bitmap.CompressFormat.PNG, 92, pngOut) }.getOrDefault(false)
        if (!ok || pngOut.size() == 0) {
          warnings.add("Skipped unreadable texture '${asset.name}'.")
          continue
        }
        val bvIdx = addBufferView(pngOut.toByteArray())
        val imgIdx = images.length()
        images.put(JSONObject().apply {
          put("name", asset.name)
          put("bufferView", bvIdx)
          put("mimeType", "image/png")
        })
        val texIdx = textures.length()
        textures.put(JSONObject().put("source", imgIdx))
        texIdToGltfIdx[texId] = texIdx
      }
    }

    // 2. Materials
    val matIdToGltfIdx = HashMap<String, Int>()
    for ((matId, mat) in scene.materials) {
      val pbr = JSONObject().apply {
        put("baseColorFactor", JSONArray(listOf(
          mat.baseColor.getOrElse(0) { 0.8f }.toDouble(),
          mat.baseColor.getOrElse(1) { 0.8f }.toDouble(),
          mat.baseColor.getOrElse(2) { 0.8f }.toDouble(),
          mat.baseColor.getOrElse(3) { 1.0f }.toDouble(),
        )))
        put("metallicFactor", mat.metallic.coerceIn(0f, 1f).toDouble())
        put("roughnessFactor", mat.roughness.coerceIn(0.04f, 1f).toDouble())
        mat.baseColorTextureId?.let { texIdToGltfIdx[it] }?.let { ti ->
          put("baseColorTexture", JSONObject().put("index", ti))
        }
      }
      val mObj = JSONObject().apply {
        put("name", mat.name)
        put("pbrMetallicRoughness", pbr)
        val em = mat.emissive
        if (em.size >= 3 && (em[0] > 0.001f || em[1] > 0.001f || em[2] > 0.001f)) {
          put("emissiveFactor", JSONArray(listOf(em[0].toDouble(), em[1].toDouble(), em[2].toDouble())))
        }
        if (mat.doubleSided) put("doubleSided", true)
        when (mat.alphaMode) {
          AlphaMode.MASK -> {
            put("alphaMode", "MASK")
            put("alphaCutoff", mat.alphaCutoff.toDouble())
          }
          AlphaMode.BLEND -> put("alphaMode", "BLEND")
          AlphaMode.OPAQUE -> Unit
        }
        mat.normalTextureId?.let { texIdToGltfIdx[it] }?.let { ti ->
          put("normalTexture", JSONObject().apply {
            put("index", ti)
            put("scale", mat.normalScale.toDouble())
          })
        }
      }
      matIdToGltfIdx[matId] = materials.length()
      materials.put(mObj)
    }

    // 3. Build node indices (excluding pure camera/light? keep them as named transform nodes for hierarchy fidelity!)
    val objIdToNodeIdx = HashMap<String, Int>()
    objects.forEachIndexed { idx, obj -> objIdToNodeIdx[obj.id] = idx }
    val childrenByParent = HashMap<String, MutableList<Int>>()
    val rootNodeIndices = JSONArray()
    objects.forEachIndexed { idx, obj ->
      val pid = obj.parentId
      if (pid != null && pid in objIdToNodeIdx) {
        childrenByParent.getOrPut(pid) { mutableListOf() }.add(idx)
      } else {
        rootNodeIndices.put(idx)
      }
    }

    // 4. Skins
    val skinIdToGltfIdx = HashMap<String, Int>()
    for ((skinId, skin) in scene.skins) {
      val jointIndices = skin.jointObjectIds.mapNotNull { objIdToNodeIdx[it] }
      if (jointIndices.isEmpty()) continue
      val ibmValues = FloatArray(jointIndices.size * 16)
      for (j in jointIndices.indices) {
        val m = skin.inverseBindMatrices.getOrNull(j) ?: Mat4.identity()
        System.arraycopy(m, 0, ibmValues, j * 16, 16)
      }
      val ibmAcc = addFloatAccessor(ibmValues, "MAT4", 16)
      val skinObj = JSONObject().apply {
        put("name", skin.name)
        put("inverseBindMatrices", ibmAcc)
        put("joints", JSONArray(jointIndices))
        put("skeleton", jointIndices.first())
      }
      skinIdToGltfIdx[skinId] = skins.length()
      skins.put(skinObj)
    }

    // 5. Meshes + Nodes
    var totalTris = 0
    for (obj in objects) {
      val nodeObj = JSONObject().apply {
        put("name", obj.name)
        val tr = obj.transform
        put("translation", JSONArray(listOf(tr.position.x.toDouble(), tr.position.y.toDouble(), tr.position.z.toDouble())))
        val q = Quat.fromEulerDeg(tr.rotationDeg)
        put("rotation", JSONArray(listOf(q.x.toDouble(), q.y.toDouble(), q.z.toDouble(), q.w.toDouble())))
        put("scale", JSONArray(listOf(tr.scale.x.toDouble(), tr.scale.y.toDouble(), tr.scale.z.toDouble())))
        childrenByParent[obj.id]?.takeIf { it.isNotEmpty() }?.let { kids ->
          put("children", JSONArray(kids))
        }
      }

      if (obj.primitives.isNotEmpty()) {
        val primArr = JSONArray()
        for (prim in obj.primitives) {
          if (prim.positions.size < 9 || prim.indices.size < 3) continue
          val attrs = JSONObject()
          attrs.put("POSITION", addFloatAccessor(prim.positions, "VEC3", 3, target = 34962, includeMinMax = true))
          if (prim.normals.size == prim.positions.size) {
            attrs.put("NORMAL", addFloatAccessor(prim.normals, "VEC3", 3, target = 34962))
          }
          if (prim.uvs != null && prim.uvs.size == prim.vertexCount * 2) {
            attrs.put("TEXCOORD_0", addFloatAccessor(prim.uvs, "VEC2", 2, target = 34962))
          }
          if (prim.jointIndices != null && prim.jointWeights != null &&
            prim.jointIndices.size == prim.vertexCount * 4 &&
            prim.jointWeights.size == prim.vertexCount * 4
          ) {
            val jBuf = ByteBuffer.allocate(prim.jointIndices.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            prim.jointIndices.forEach { jBuf.putShort(it.coerceIn(0, 65535).toShort()) }
            val jBv = addBufferView(jBuf.array(), 34962)
            val jAcc = accessors.length()
            accessors.put(JSONObject().apply {
              put("bufferView", jBv)
              put("componentType", 5123) // UNSIGNED_SHORT
              put("count", prim.vertexCount)
              put("type", "VEC4")
            })
            attrs.put("JOINTS_0", jAcc)
            attrs.put("WEIGHTS_0", addFloatAccessor(prim.jointWeights, "VEC4", 4, target = 34962))
          }

          val pJson = JSONObject().apply {
            put("attributes", attrs)
            put("indices", addIndexAccessor(prim.indices))
            val matKey = prim.materialId ?: obj.materialId
            matKey?.let { matIdToGltfIdx[it] }?.let { put("material", it) }
          }
          primArr.put(pJson)
          totalTris += prim.triangleCount
        }
        if (primArr.length() > 0) {
          val meshIdx = meshes.length()
          meshes.put(JSONObject().apply {
            put("name", obj.name)
            put("primitives", primArr)
          })
          nodeObj.put("mesh", meshIdx)
          obj.skinId?.let { skinIdToGltfIdx[it] }?.let { nodeObj.put("skin", it) }
        }
      }
      nodes.put(nodeObj)
    }

    // 6. Animations
    for (clip in scene.animations) {
      val samplers = JSONArray()
      val channels = JSONArray()
      for (track in clip.tracks) {
        val nodeIdx = objIdToNodeIdx[track.targetObjectId] ?: continue
        if (track.times.isEmpty()) continue
        val (pathStr, valType, comps) = when (track.path) {
          AnimationPath.TRANSLATION -> Triple("translation", "VEC3", 3)
          AnimationPath.ROTATION -> Triple("rotation", "VEC4", 4)
          AnimationPath.SCALE -> Triple("scale", "VEC3", 3)
        }
        if (track.values.size < track.times.size * comps) continue
        val inAcc = addFloatAccessor(track.times, "SCALAR", 1, includeMinMax = true)
        val outAcc = addFloatAccessor(track.values.copyOf(track.times.size * comps), valType, comps)
        val sIdx = samplers.length()
        val interp = when (track.interpolation) {
          AnimationInterpolation.STEP -> "STEP"
          AnimationInterpolation.CUBICSPLINE, AnimationInterpolation.BEZIER -> "LINEAR" // normalized safely for interoperability
          AnimationInterpolation.LINEAR -> "LINEAR"
        }
        samplers.put(JSONObject().apply {
          put("input", inAcc)
          put("output", outAcc)
          put("interpolation", interp)
        })
        channels.put(JSONObject().apply {
          put("sampler", sIdx)
          put("target", JSONObject().apply {
            put("node", nodeIdx)
            put("path", pathStr)
          })
        })
      }
      if (channels.length() > 0) {
        animations.put(JSONObject().apply {
          put("name", clip.name)
          put("samplers", samplers)
          put("channels", channels)
        })
      }
    }

    align4()
    val binBytes = bin.toByteArray()

    val root = JSONObject().apply {
      put("asset", JSONObject().apply {
        put("version", "2.0")
        put("generator", "POLYFORGE Universal 3D Exporter")
      })
      put("scene", 0)
      put("scenes", JSONArray().put(JSONObject().put("nodes", rootNodeIndices)))
      if (nodes.length() > 0) put("nodes", nodes)
      if (meshes.length() > 0) put("meshes", meshes)
      if (materials.length() > 0) put("materials", materials)
      if (textures.length() > 0) put("textures", textures)
      if (images.length() > 0) put("images", images)
      if (skins.length() > 0) put("skins", skins)
      if (animations.length() > 0) put("animations", animations)
      if (accessors.length() > 0) put("accessors", accessors)
      if (bufferViews.length() > 0) put("bufferViews", bufferViews)
      val bufObj = JSONObject().put("byteLength", binBytes.size)
      if (!binary) {
        bufObj.put("uri", "data:application/octet-stream;base64," + Base64.encodeToString(binBytes, Base64.NO_WRAP))
      }
      put("buffers", JSONArray().put(bufObj))
    }

    if (objects.any { it.type == ObjectType.CAMERA || it.type == ObjectType.LIGHT }) {
      warnings.add("Scene cameras and lights are preserved as transform nodes; KHR_lights_punctual is not emitted yet.")
    }

    val format = if (binary) ModelFormat.GLB else ModelFormat.GLTF
    val fileName = "${baseName}.${format.primaryExtension}"
    val outBytes = if (binary) {
      packGlb(root.toString(), binBytes)
    } else {
      root.toString(2).toByteArray(Charsets.UTF_8)
    }
    return UniversalExportResult.Success(
      format = format,
      fileName = fileName,
      bytes = outBytes,
      triangleCount = totalTris,
      objectCount = objects.size,
      warnings = warnings,
    )
  }

  private fun packGlb(jsonText: String, binBytes: ByteArray): ByteArray {
    val jsonRaw = jsonText.toByteArray(Charsets.UTF_8)
    val jsonPad = (4 - (jsonRaw.size % 4)) % 4
    val jsonChunkLen = jsonRaw.size + jsonPad
    val binPad = (4 - (binBytes.size % 4)) % 4
    val hasBin = binBytes.isNotEmpty()
    val binChunkTotal = if (hasBin) 8 + binBytes.size + binPad else 0
    val totalLen = 12 + 8 + jsonChunkLen + binChunkTotal

    val out = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
    out.putInt(GLB_MAGIC)
    out.putInt(2)
    out.putInt(totalLen)
    out.putInt(jsonChunkLen)
    out.putInt(CHUNK_JSON)
    out.put(jsonRaw)
    repeat(jsonPad) { out.put(0x20.toByte()) }
    if (hasBin) {
      out.putInt(binBytes.size + binPad)
      out.putInt(CHUNK_BIN)
      out.put(binBytes)
      repeat(binPad) { out.put(0) }
    }
    return out.array()
  }
}

internal object ExportSceneHelper {
  fun collectExportObjects(scene: SceneData, options: ExportOptions): List<SceneObject> {
    if (!options.selectedObjectOnly || options.selectedObjectId == null) {
      return scene.objects
    }
    val ids = scene.subtreeIds(options.selectedObjectId)
    return scene.objects.filter { it.id in ids }
  }

  fun sanitizeName(raw: String): String =
    raw.trim().replace(Regex("[^A-Za-z0-9_.-]"), "_").ifBlank { "Object" }

  fun xmlEscape(raw: String): String = raw
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")
    .replace("'", "&apos;")
}

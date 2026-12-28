package com.example.engine.gltf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Quat
import com.example.engine.math.Vec3
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SkinData
import com.example.engine.scene.TextureAsset
import com.example.engine.scene.Transform
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.max
import kotlin.math.sqrt

sealed class GltfImportResult {
  data class Success(
    val rootObjectId: String,
    val fileName: String,
    val objects: List<SceneObject>,
    val materials: Map<String, MaterialData>,
    val textures: Map<String, TextureAsset>,
    val animations: List<AnimationClip>,
    val skins: Map<String, SkinData>,
    val worldBounds: AABB,
    val vertexCount: Int,
    val triangleCount: Int,
    val materialCount: Int,
    val textureCount: Int,
    val warning: String? = null,
  ) : GltfImportResult()

  data class Error(val message: String) : GltfImportResult()
}

object GltfLoader {
  private const val GLB_MAGIC = 0x46546C67 // "glTF"
  private const val CHUNK_JSON = 0x4E4F534A // "JSON"
  private const val CHUNK_BIN = 0x004E4942  // "BIN\0"
  private const val MAX_TEXTURE_DIM = 1024

  private const val COMP_BYTE = 5120
  private const val COMP_UNSIGNED_BYTE = 5121
  private const val COMP_SHORT = 5122
  private const val COMP_UNSIGNED_SHORT = 5123
  private const val COMP_UNSIGNED_INT = 5125
  private const val COMP_FLOAT = 5126

  fun queryDisplayName(context: Context, uri: Uri): String {
    var name: String? = null
    try {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) name = cursor.getString(idx)
          }
        }
    } catch (_: Exception) {
    }
    return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "imported_model.glb"
  }

  fun loadFromUri(context: Context, uri: Uri): GltfImportResult {
    val fileName = queryDisplayName(context, uri)
    val bytes = try {
      context.contentResolver.openInputStream(uri)?.use { stream ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
          val n = stream.read(buf)
          if (n <= 0) break
          out.write(buf, 0, n)
        }
        out.toByteArray()
      } ?: return GltfImportResult.Error("Unable to open selected file stream.")
    } catch (e: Exception) {
      return GltfImportResult.Error("Failed to read file: ${e.message ?: "unknown error"}")
    }

    return loadFromBytes(bytes, fileName)
  }

  fun loadFromBytes(bytes: ByteArray, fileName: String): GltfImportResult {
    if (bytes.size < 12) {
      return GltfImportResult.Error("File is too small to be a valid .glb or .gltf 3D model.")
    }
    val lower = fileName.lowercase()
    val hasGlbMagic = readUInt32LE(bytes, 0) == GLB_MAGIC

    val parsed = if (hasGlbMagic) {
      parseGlb(bytes)
    } else if (lower.endsWith(".gltf") || looksLikeJson(bytes)) {
      parseGltfJson(bytes)
    } else if (lower.endsWith(".glb")) {
      return GltfImportResult.Error("Invalid GLB binary header. The file may be corrupted or an unsupported format.")
    } else {
      return GltfImportResult.Error("Unsupported file format \"$fileName\". Please choose a .glb or .gltf file.")
    }

    return when (parsed) {
      is ParsedPayload.Err -> GltfImportResult.Error(parsed.message)
      is ParsedPayload.Ok -> buildSceneFromGltf(parsed.json, parsed.binChunk, fileName)
    }
  }

  private sealed class ParsedPayload {
    data class Ok(val json: JSONObject, val binChunk: ByteArray?) : ParsedPayload()
    data class Err(val message: String) : ParsedPayload()
  }

  private fun looksLikeJson(bytes: ByteArray): Boolean {
    for (i in 0 until minOf(bytes.size, 64)) {
      val c = bytes[i].toInt().toChar()
      if (!c.isWhitespace()) return c == '{'
    }
    return false
  }

  private fun parseGlb(bytes: ByteArray): ParsedPayload {
    val version = readUInt32LE(bytes, 4)
    if (version != 2) {
      return ParsedPayload.Err("Unsupported GLB version ($version). Only glTF 2.0 (.glb) is supported.")
    }
    val totalLength = readUInt32LE(bytes, 8).coerceAtMost(bytes.size)
    var offset = 12
    var jsonText: String? = null
    var binChunk: ByteArray? = null

    while (offset + 8 <= totalLength) {
      val chunkLength = readUInt32LE(bytes, offset)
      val chunkType = readUInt32LE(bytes, offset + 4)
      offset += 8
      if (chunkLength < 0 || offset + chunkLength > bytes.size) {
        return ParsedPayload.Err("Corrupted GLB chunk length.")
      }
      when (chunkType) {
        CHUNK_JSON -> jsonText = String(bytes, offset, chunkLength, Charsets.UTF_8)
        CHUNK_BIN -> binChunk = bytes.copyOfRange(offset, offset + chunkLength)
      }
      offset += chunkLength
    }

    if (jsonText.isNullOrBlank()) {
      return ParsedPayload.Err("GLB file does not contain a JSON scene chunk.")
    }
    return try {
      ParsedPayload.Ok(JSONObject(jsonText), binChunk)
    } catch (e: Exception) {
      ParsedPayload.Err("Malformed GLB JSON metadata: ${e.message}")
    }
  }

  private fun parseGltfJson(bytes: ByteArray): ParsedPayload {
    return try {
      val text = String(bytes, Charsets.UTF_8)
      ParsedPayload.Ok(JSONObject(text), null)
    } catch (e: Exception) {
      ParsedPayload.Err("Could not parse .gltf JSON file: ${e.message}")
    }
  }

  private fun buildSceneFromGltf(
    json: JSONObject,
    glbBin: ByteArray?,
    fileName: String,
  ): GltfImportResult {
    val warnings = mutableListOf<String>()

    // 1. Load buffers
    val buffersJson = json.optJSONArray("buffers") ?: JSONArray()
    val buffers = ArrayList<ByteArray?>(buffersJson.length())
    for (i in 0 until buffersJson.length()) {
      val bufObj = buffersJson.optJSONObject(i)
      val uri = bufObj?.optString("uri", "") ?: ""
      val data = when {
        uri.isEmpty() && i == 0 && glbBin != null -> glbBin
        uri.startsWith("data:") -> decodeDataUri(uri)
        uri.isNotEmpty() -> {
          warnings.add("External buffer \"$uri\" is not embedded; try exporting as a single .glb file.")
          null
        }
        else -> null
      }
      buffers.add(data)
    }
    if (buffers.isNotEmpty() && buffers.all { it == null }) {
      return GltfImportResult.Error(
        "This .gltf file references external .bin data that isn't embedded. Please export it as a self-contained .glb or embedded .gltf."
      )
    }

    val bufferViews = json.optJSONArray("bufferViews") ?: JSONArray()
    val accessors = json.optJSONArray("accessors") ?: JSONArray()
    val imagesJson = json.optJSONArray("images") ?: JSONArray()
    val texturesJson = json.optJSONArray("textures") ?: JSONArray()
    val materialsJson = json.optJSONArray("materials") ?: JSONArray()
    val meshesJson = json.optJSONArray("meshes") ?: JSONArray()
    val nodesJson = json.optJSONArray("nodes") ?: JSONArray()
    val skinsJson = json.optJSONArray("skins") ?: JSONArray()

    // Collect all node indices referenced as skin joints so they become ObjectType.BONE
    val jointNodeIndices = HashSet<Int>()
    for (s in 0 until skinsJson.length()) {
      val jArr = skinsJson.optJSONObject(s)?.optJSONArray("joints") ?: continue
      for (j in 0 until jArr.length()) jointNodeIndices.add(jArr.getInt(j))
    }

    // 2. Decode images -> TextureAsset
    val imageTextures = HashMap<Int, TextureAsset>()
    val textureMap = LinkedHashMap<String, TextureAsset>()
    for (i in 0 until imagesJson.length()) {
      val imgObj = imagesJson.optJSONObject(i) ?: continue
      val imgBytes = when {
        imgObj.has("bufferView") -> sliceBufferView(bufferViews, buffers, imgObj.getInt("bufferView"))
        imgObj.has("uri") -> {
          val u = imgObj.getString("uri")
          if (u.startsWith("data:")) decodeDataUri(u) else {
            warnings.add("External texture \"$u\" skipped (not embedded).")
            null
          }
        }
        else -> null
      }
      if (imgBytes != null && imgBytes.isNotEmpty()) {
        val bmp = decodeBitmapSafely(imgBytes, MAX_TEXTURE_DIM)
        if (bmp != null) {
          val asset = TextureAsset(
            id = "tex_${UUID.randomUUID().toString().take(8)}_$i",
            name = imgObj.optString("name", "").ifBlank { "Texture_${i + 1}" },
            bitmap = bmp,
          )
          imageTextures[i] = asset
          textureMap[asset.id] = asset
        }
      }
    }

    // Helper: glTF texture index -> TextureAsset id
    fun resolveTextureId(texIndex: Int): String? {
      if (texIndex < 0 || texIndex >= texturesJson.length()) return null
      val texObj = texturesJson.optJSONObject(texIndex) ?: return null
      val srcIdx = texObj.optInt("source", -1)
      return imageTextures[srcIdx]?.id
    }

    // 3. Parse materials
    val materialIds = ArrayList<String>(materialsJson.length())
    val materialMap = LinkedHashMap<String, MaterialData>()
    for (i in 0 until materialsJson.length()) {
      val matObj = materialsJson.optJSONObject(i) ?: continue
      val pbr = matObj.optJSONObject("pbrMetallicRoughness")
      val baseArr = pbr?.optJSONArray("baseColorFactor")
      val baseColor = floatArrayOf(
        baseArr?.optDouble(0, 1.0)?.toFloat() ?: 1f,
        baseArr?.optDouble(1, 1.0)?.toFloat() ?: 1f,
        baseArr?.optDouble(2, 1.0)?.toFloat() ?: 1f,
        baseArr?.optDouble(3, 1.0)?.toFloat() ?: 1f,
      )
      val metallic = pbr?.optDouble("metallicFactor", 1.0)?.toFloat()?.coerceIn(0f, 1f) ?: 0.0f
      val roughness = pbr?.optDouble("roughnessFactor", 1.0)?.toFloat()?.coerceIn(0.04f, 1f) ?: 0.5f
      val baseTexObj = pbr?.optJSONObject("baseColorTexture")
      val baseTexId = baseTexObj?.optInt("index", -1)?.let { resolveTextureId(it) }
      val normalTexObj = matObj.optJSONObject("normalTexture")
      val normalTexId = normalTexObj?.optInt("index", -1)?.let { resolveTextureId(it) }
      val normalScale = normalTexObj?.optDouble("scale", 1.0)?.toFloat() ?: 1.0f

      val emissiveArr = matObj.optJSONArray("emissiveFactor")
      val emissive = floatArrayOf(
        emissiveArr?.optDouble(0, 0.0)?.toFloat() ?: 0f,
        emissiveArr?.optDouble(1, 0.0)?.toFloat() ?: 0f,
        emissiveArr?.optDouble(2, 0.0)?.toFloat() ?: 0f,
      )
      val alphaMode = when (matObj.optString("alphaMode", "OPAQUE")) {
        "MASK" -> AlphaMode.MASK
        "BLEND" -> AlphaMode.BLEND
        else -> AlphaMode.OPAQUE
      }
      val alphaCutoff = matObj.optDouble("alphaCutoff", 0.5).toFloat()
      val doubleSided = matObj.optBoolean("doubleSided", false)
      val unlit = matObj.optJSONObject("extensions")?.has("KHR_materials_unlit") == true

      val matId = "mat_${UUID.randomUUID().toString().take(8)}_$i"
      val mat = MaterialData(
        id = matId,
        name = matObj.optString("name", "").ifBlank { "Material_${i + 1}" },
        baseColor = baseColor,
        metallic = metallic,
        roughness = roughness,
        emissive = emissive,
        baseColorTextureId = baseTexId,
        normalTextureId = normalTexId,
        normalScale = normalScale,
        doubleSided = doubleSided,
        alphaMode = alphaMode,
        alphaCutoff = alphaCutoff,
        unlit = unlit,
      )
      materialIds.add(matId)
      materialMap[matId] = mat
    }

    // Default fallback material if primitives omit material
    var fallbackMatId: String? = null
    fun ensureFallbackMaterial(): String {
      fallbackMatId?.let { return it }
      val id = "mat_${UUID.randomUUID().toString().take(8)}_default"
      materialMap[id] = MaterialData(id = id, name = "Default Material")
      fallbackMatId = id
      return id
    }

    // 4. Parse meshes -> List<MeshPrimitive>
    val parsedMeshes = ArrayList<List<MeshPrimitive>>(meshesJson.length())
    for (i in 0 until meshesJson.length()) {
      val meshObj = meshesJson.optJSONObject(i) ?: run {
        parsedMeshes.add(emptyList())
        continue
      }
      val primsJson = meshObj.optJSONArray("primitives") ?: JSONArray()
      val primList = mutableListOf<MeshPrimitive>()
      for (p in 0 until primsJson.length()) {
        val primObj = primsJson.optJSONObject(p) ?: continue
        val mode = primObj.optInt("mode", 4) // 4 = TRIANGLES
        if (mode != 4 && mode != 5 && mode != 6) continue

        val attrs = primObj.optJSONObject("attributes") ?: continue
        val posAccessorIdx = attrs.optInt("POSITION", -1)
        if (posAccessorIdx < 0) continue

        val positions = readAccessorAsFloatArray(accessors, bufferViews, buffers, posAccessorIdx, 3) ?: continue
        val vertCount = positions.size / 3
        if (vertCount == 0) continue

        val rawIndices = if (primObj.has("indices")) {
          readIndicesAccessor(accessors, bufferViews, buffers, primObj.getInt("indices"))
        } else {
          IntArray(vertCount) { it }
        } ?: continue

        val triIndices = when (mode) {
          4 -> rawIndices // TRIANGLES
          5 -> stripToTriangles(rawIndices)
          6 -> fanToTriangles(rawIndices)
          else -> rawIndices
        }
        if (triIndices.size < 3) continue

        val normals = if (attrs.has("NORMAL")) {
          readAccessorAsFloatArray(accessors, bufferViews, buffers, attrs.getInt("NORMAL"), 3)
            ?.takeIf { it.size == positions.size }
            ?: computeSmoothNormals(positions, triIndices)
        } else {
          computeSmoothNormals(positions, triIndices)
        }

        val uvs = if (attrs.has("TEXCOORD_0")) {
          readAccessorAsFloatArray(accessors, bufferViews, buffers, attrs.getInt("TEXCOORD_0"), 2)
            ?.takeIf { it.size == vertCount * 2 }
        } else null

        val jointIndices = if (attrs.has("JOINTS_0")) {
          readAccessorAsFloatArray(accessors, bufferViews, buffers, attrs.getInt("JOINTS_0"), 4)
            ?.takeIf { it.size == vertCount * 4 }
            ?.let { f -> IntArray(f.size) { f[it].toInt().coerceAtLeast(0) } }
        } else null
        val jointWeights = if (attrs.has("WEIGHTS_0")) {
          readAccessorAsFloatArray(accessors, bufferViews, buffers, attrs.getInt("WEIGHTS_0"), 4)
            ?.takeIf { it.size == vertCount * 4 }
        } else null

        val matIdx = primObj.optInt("material", -1)
        val matId = if (matIdx in materialIds.indices) materialIds[matIdx] else ensureFallbackMaterial()

        primList.add(
          MeshPrimitive(
            id = "prim_${UUID.randomUUID().toString().take(8)}",
            positions = positions,
            normals = normals,
            uvs = uvs,
            indices = triIndices,
            materialId = matId,
            jointIndices = jointIndices,
            jointWeights = jointWeights,
          )
        )
      }
      parsedMeshes.add(primList)
    }

    // 5. Build node hierarchy under a clean IMPORTED_ROOT
    val cleanName = fileName.substringBeforeLast('.').ifBlank { "Imported Model" }
    val rootId = "obj_imp_${UUID.randomUUID().toString().take(8)}"
    val createdObjects = mutableListOf<SceneObject>()
    val nodeIndexToObjectId = HashMap<Int, String>()

    // Determine scene root nodes
    val defaultSceneIdx = json.optInt("scene", 0)
    val scenesJson = json.optJSONArray("scenes")
    val rootNodeIndices = mutableListOf<Int>()
    if (scenesJson != null && scenesJson.length() > 0) {
      val sceneObj = scenesJson.optJSONObject(defaultSceneIdx.coerceIn(0, scenesJson.length() - 1))
      val nodesArr = sceneObj?.optJSONArray("nodes")
      if (nodesArr != null) {
        for (i in 0 until nodesArr.length()) rootNodeIndices.add(nodesArr.getInt(i))
      }
    }
    if (rootNodeIndices.isEmpty() && nodesJson.length() > 0) {
      // Find nodes not referenced as a child of any other node
      val children = mutableSetOf<Int>()
      for (i in 0 until nodesJson.length()) {
        val ch = nodesJson.optJSONObject(i)?.optJSONArray("children") ?: continue
        for (j in 0 until ch.length()) children.add(ch.getInt(j))
      }
      for (i in 0 until nodesJson.length()) {
        if (i !in children) rootNodeIndices.add(i)
      }
    }

    fun buildNode(nodeIdx: Int, parentId: String) {
      if (nodeIdx < 0 || nodeIdx >= nodesJson.length()) return
      if (nodeIndexToObjectId.containsKey(nodeIdx)) return // cycle guard
      val nodeObj = nodesJson.optJSONObject(nodeIdx) ?: return

      val transform = parseNodeTransform(nodeObj)
      val meshIdx = nodeObj.optInt("mesh", -1)
      val meshPrims = if (meshIdx in parsedMeshes.indices) parsedMeshes[meshIdx] else emptyList()
      val meshName = if (meshIdx >= 0) meshesJson.optJSONObject(meshIdx)?.optString("name", "") else ""
      val nodeName = nodeObj.optString("name", "")
        .ifBlank { meshName ?: "" }
        .ifBlank { if (meshPrims.isNotEmpty()) "Mesh_${nodeIdx + 1}" else "Node_${nodeIdx + 1}" }

      val objId = "obj_node_${UUID.randomUUID().toString().take(8)}_$nodeIdx"
      nodeIndexToObjectId[nodeIdx] = objId

      val skinIdx = nodeObj.optInt("skin", -1)
      val skinIdStr = if (skinIdx in 0 until skinsJson.length()) "skin_${rootId}_$skinIdx" else null

      val objType = when {
        meshPrims.isNotEmpty() -> ObjectType.MESH
        nodeIdx in jointNodeIndices -> ObjectType.BONE
        else -> ObjectType.EMPTY
      }
      createdObjects.add(
        SceneObject(
          id = objId,
          name = nodeName,
          type = objType,
          parentId = parentId,
          transform = transform,
          primitives = meshPrims,
          isImported = true,
          sourceFileName = fileName,
          materialId = meshPrims.firstOrNull()?.materialId,
          skinId = skinIdStr,
        )
      )

      val children = nodeObj.optJSONArray("children")
      if (children != null) {
        for (i in 0 until children.length()) {
          buildNode(children.getInt(i), objId)
        }
      }
    }

    val rootObj = SceneObject(
      id = rootId,
      name = cleanName,
      type = ObjectType.IMPORTED_ROOT,
      parentId = null,
      transform = Transform(),
      isImported = true,
      sourceFileName = fileName,
    )
    createdObjects.add(rootObj)

    for (rIdx in rootNodeIndices) {
      buildNode(rIdx, rootId)
    }

    // Fallback: if no nodes existed but meshes did
    if (createdObjects.size == 1 && parsedMeshes.any { it.isNotEmpty() }) {
      parsedMeshes.forEachIndexed { idx, prims ->
        if (prims.isEmpty()) return@forEachIndexed
        val name = meshesJson.optJSONObject(idx)?.optString("name", "")?.ifBlank { "Mesh_${idx + 1}" } ?: "Mesh_${idx + 1}"
        createdObjects.add(
          SceneObject(
            id = "obj_mesh_${UUID.randomUUID().toString().take(8)}_$idx",
            name = name,
            type = ObjectType.MESH,
            parentId = rootId,
            primitives = prims,
            isImported = true,
            sourceFileName = fileName,
            materialId = prims.firstOrNull()?.materialId,
          )
        )
      }
    }

    val totalVerts = createdObjects.sumOf { it.vertexCount }
    val totalTris = createdObjects.sumOf { it.triangleCount }
    if (totalVerts == 0 || totalTris == 0) {
      return GltfImportResult.Error("No renderable triangle geometry was found in \"$fileName\".")
    }

    // 6. Parse animations
    val animsJson = json.optJSONArray("animations") ?: JSONArray()
    val clips = mutableListOf<AnimationClip>()
    for (a in 0 until animsJson.length()) {
      val animObj = animsJson.optJSONObject(a) ?: continue
      val samplersJson = animObj.optJSONArray("samplers") ?: continue
      val channelsJson = animObj.optJSONArray("channels") ?: continue
      val tracks = mutableListOf<AnimationTrack>()
      var maxDuration = 0f

      for (c in 0 until channelsJson.length()) {
        val ch = channelsJson.optJSONObject(c) ?: continue
        val target = ch.optJSONObject("target") ?: continue
        val targetNode = target.optInt("node", -1)
        val targetObjId = nodeIndexToObjectId[targetNode] ?: continue
        val path = when (target.optString("path", "")) {
          "translation" -> AnimationPath.TRANSLATION
          "rotation" -> AnimationPath.ROTATION
          "scale" -> AnimationPath.SCALE
          else -> continue
        }
        val samplerIdx = ch.optInt("sampler", -1)
        val sampler = samplersJson.optJSONObject(samplerIdx) ?: continue
        val inputIdx = sampler.optInt("input", -1)
        val outputIdx = sampler.optInt("output", -1)
        if (inputIdx < 0 || outputIdx < 0) continue

        val times = readAccessorAsFloatArray(accessors, bufferViews, buffers, inputIdx, 1) ?: continue
        val components = if (path == AnimationPath.ROTATION) 4 else 3
        val values = readAccessorAsFloatArray(accessors, bufferViews, buffers, outputIdx, components) ?: continue
        val interp = when (sampler.optString("interpolation", "LINEAR")) {
          "STEP" -> AnimationInterpolation.STEP
          "CUBICSPLINE" -> AnimationInterpolation.CUBICSPLINE
          else -> AnimationInterpolation.LINEAR
        }
        if (times.isNotEmpty()) {
          maxDuration = max(maxDuration, times.last())
          tracks.add(AnimationTrack(targetObjId, path, interp, times, values))
        }
      }

      if (tracks.isNotEmpty()) {
        clips.add(
          AnimationClip(
            name = animObj.optString("name", "").ifBlank { "Take ${a + 1}" },
            durationSec = maxDuration.coerceAtLeast(0.1f),
            tracks = tracks,
          )
        )
      }
    }

    // 6b. Parse glTF skins (skeletons & inverse bind matrices)
    val skinMap = LinkedHashMap<String, SkinData>()
    for (s in 0 until skinsJson.length()) {
      val sObj = skinsJson.optJSONObject(s) ?: continue
      val jointsArr = sObj.optJSONArray("joints") ?: continue
      val jointObjIds = mutableListOf<String>()
      for (j in 0 until jointsArr.length()) {
        val jId = nodeIndexToObjectId[jointsArr.getInt(j)]
        if (jId != null) jointObjIds.add(jId)
      }
      if (jointObjIds.isEmpty()) continue
      val ibmIdx = sObj.optInt("inverseBindMatrices", -1)
      val ibmFloats = if (ibmIdx >= 0) {
        readAccessorAsFloatArray(accessors, bufferViews, buffers, ibmIdx, 16)
      } else null
      val ibms = List(jointObjIds.size) { j ->
        val start = j * 16
        if (ibmFloats != null && start + 16 <= ibmFloats.size) {
          ibmFloats.copyOfRange(start, start + 16)
        } else {
          Mat4.identity()
        }
      }
      val skinId = "skin_${rootId}_$s"
      skinMap[skinId] = SkinData(
        id = skinId,
        name = sObj.optString("name", "").ifBlank { "Skeleton_${s + 1}" },
        jointObjectIds = jointObjIds,
        inverseBindMatrices = ibms,
      )
    }

    // 7. Compute world bounds for auto-framing
    val tempScene = SceneData(
      objects = createdObjects,
      materials = materialMap,
      textures = textureMap,
      animations = clips,
      skins = skinMap,
    )
    val worldBounds = tempScene.worldBounds(rootId)

    return GltfImportResult.Success(
      rootObjectId = rootId,
      fileName = fileName,
      objects = createdObjects,
      materials = materialMap,
      textures = textureMap,
      animations = clips,
      skins = skinMap,
      worldBounds = worldBounds,
      vertexCount = totalVerts,
      triangleCount = totalTris,
      materialCount = materialMap.size,
      textureCount = textureMap.size,
      warning = warnings.firstOrNull(),
    )
  }

  private fun parseNodeTransform(nodeObj: JSONObject): Transform {
    val matArr = nodeObj.optJSONArray("matrix")
    if (matArr != null && matArr.length() == 16) {
      val m = FloatArray(16) { matArr.optDouble(it, 0.0).toFloat() }
      return Transform(
        position = Mat4.decomposeTranslation(m),
        rotationDeg = Mat4.decomposeRotationDeg(m),
        scale = Mat4.decomposeScale(m),
      )
    }
    val t = nodeObj.optJSONArray("translation")
    val r = nodeObj.optJSONArray("rotation")
    val s = nodeObj.optJSONArray("scale")
    val pos = if (t != null && t.length() >= 3) {
      Vec3(t.optDouble(0).toFloat(), t.optDouble(1).toFloat(), t.optDouble(2).toFloat())
    } else Vec3.ZERO
    val rot = if (r != null && r.length() >= 4) {
      Quat(
        r.optDouble(0).toFloat(),
        r.optDouble(1).toFloat(),
        r.optDouble(2).toFloat(),
        r.optDouble(3).toFloat(),
      ).toEulerDeg()
    } else Vec3.ZERO
    val scale = if (s != null && s.length() >= 3) {
      Vec3(s.optDouble(0, 1.0).toFloat(), s.optDouble(1, 1.0).toFloat(), s.optDouble(2, 1.0).toFloat())
    } else Vec3.ONE
    return Transform(pos, rot, scale)
  }

  private fun sliceBufferView(
    bufferViews: JSONArray,
    buffers: List<ByteArray?>,
    bvIndex: Int,
  ): ByteArray? {
    val bv = bufferViews.optJSONObject(bvIndex) ?: return null
    val bufIdx = bv.optInt("buffer", 0)
    val buf = buffers.getOrNull(bufIdx) ?: return null
    val offset = bv.optInt("byteOffset", 0)
    val length = bv.optInt("byteLength", 0)
    if (offset < 0 || length < 0 || offset + length > buf.size) return null
    return buf.copyOfRange(offset, offset + length)
  }

  private fun readAccessorAsFloatArray(
    accessors: JSONArray,
    bufferViews: JSONArray,
    buffers: List<ByteArray?>,
    accessorIdx: Int,
    expectedComponents: Int,
  ): FloatArray? {
    val acc = accessors.optJSONObject(accessorIdx) ?: return null
    val bvIdx = acc.optInt("bufferView", -1)
    if (bvIdx < 0) return null
    val bv = bufferViews.optJSONObject(bvIdx) ?: return null
    val buf = buffers.getOrNull(bv.optInt("buffer", 0)) ?: return null

    val count = acc.optInt("count", 0)
    val compType = acc.optInt("componentType", COMP_FLOAT)
    val normalized = acc.optBoolean("normalized", false)
    val accOffset = acc.optInt("byteOffset", 0)
    val bvOffset = bv.optInt("byteOffset", 0)
    val baseOffset = bvOffset + accOffset
    val compSize = componentByteSize(compType)
    val elemSize = compSize * expectedComponents
    val stride = bv.optInt("byteStride", 0).let { if (it > 0) it else elemSize }

    val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
    val out = FloatArray(count * expectedComponents)
    for (i in 0 until count) {
      val rowStart = baseOffset + i * stride
      if (rowStart + elemSize > buf.size) break
      for (c in 0 until expectedComponents) {
        val pos = rowStart + c * compSize
        out[i * expectedComponents + c] = when (compType) {
          COMP_FLOAT -> bb.getFloat(pos)
          COMP_BYTE -> {
            val v = bb.get(pos).toInt()
            if (normalized) max(v / 127f, -1f) else v.toFloat()
          }
          COMP_UNSIGNED_BYTE -> {
            val v = bb.get(pos).toInt() and 0xFF
            if (normalized) v / 255f else v.toFloat()
          }
          COMP_SHORT -> {
            val v = bb.getShort(pos).toInt()
            if (normalized) max(v / 32767f, -1f) else v.toFloat()
          }
          COMP_UNSIGNED_SHORT -> {
            val v = bb.getShort(pos).toInt() and 0xFFFF
            if (normalized) v / 65535f else v.toFloat()
          }
          COMP_UNSIGNED_INT -> {
            val v = bb.getInt(pos).toLong() and 0xFFFFFFFFL
            v.toFloat()
          }
          else -> 0f
        }
      }
    }
    return out
  }

  private fun readIndicesAccessor(
    accessors: JSONArray,
    bufferViews: JSONArray,
    buffers: List<ByteArray?>,
    accessorIdx: Int,
  ): IntArray? {
    val acc = accessors.optJSONObject(accessorIdx) ?: return null
    val bvIdx = acc.optInt("bufferView", -1)
    if (bvIdx < 0) return null
    val bv = bufferViews.optJSONObject(bvIdx) ?: return null
    val buf = buffers.getOrNull(bv.optInt("buffer", 0)) ?: return null

    val count = acc.optInt("count", 0)
    val compType = acc.optInt("componentType", COMP_UNSIGNED_SHORT)
    val baseOffset = bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
    val compSize = componentByteSize(compType)
    val stride = bv.optInt("byteStride", 0).let { if (it > 0) it else compSize }
    val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)

    val out = IntArray(count)
    for (i in 0 until count) {
      val pos = baseOffset + i * stride
      if (pos + compSize > buf.size) break
      out[i] = when (compType) {
        COMP_UNSIGNED_BYTE -> bb.get(pos).toInt() and 0xFF
        COMP_UNSIGNED_SHORT -> bb.getShort(pos).toInt() and 0xFFFF
        COMP_UNSIGNED_INT -> bb.getInt(pos)
        else -> 0
      }
    }
    return out
  }

  private fun componentByteSize(compType: Int): Int = when (compType) {
    COMP_BYTE, COMP_UNSIGNED_BYTE -> 1
    COMP_SHORT, COMP_UNSIGNED_SHORT -> 2
    COMP_UNSIGNED_INT, COMP_FLOAT -> 4
    else -> 4
  }

  private fun stripToTriangles(indices: IntArray): IntArray {
    if (indices.size < 3) return IntArray(0)
    val tris = indices.size - 2
    val out = IntArray(tris * 3)
    for (i in 0 until tris) {
      val base = i * 3
      if (i % 2 == 0) {
        out[base] = indices[i]
        out[base + 1] = indices[i + 1]
        out[base + 2] = indices[i + 2]
      } else {
        out[base] = indices[i]
        out[base + 1] = indices[i + 2]
        out[base + 2] = indices[i + 1]
      }
    }
    return out
  }

  private fun fanToTriangles(indices: IntArray): IntArray {
    if (indices.size < 3) return IntArray(0)
    val tris = indices.size - 2
    val out = IntArray(tris * 3)
    for (i in 0 until tris) {
      val base = i * 3
      out[base] = indices[0]
      out[base + 1] = indices[i + 1]
      out[base + 2] = indices[i + 2]
    }
    return out
  }

  private fun computeSmoothNormals(positions: FloatArray, indices: IntArray): FloatArray {
    val normals = FloatArray(positions.size)
    var i = 0
    while (i + 2 < indices.size) {
      val i0 = indices[i] * 3
      val i1 = indices[i + 1] * 3
      val i2 = indices[i + 2] * 3
      if (i0 + 2 < positions.size && i1 + 2 < positions.size && i2 + 2 < positions.size) {
        val ax = positions[i1] - positions[i0]
        val ay = positions[i1 + 1] - positions[i0 + 1]
        val az = positions[i1 + 2] - positions[i0 + 2]
        val bx = positions[i2] - positions[i0]
        val by = positions[i2 + 1] - positions[i0 + 1]
        val bz = positions[i2 + 2] - positions[i0 + 2]
        val nx = ay * bz - az * by
        val ny = az * bx - ax * bz
        val nz = ax * by - ay * bx
        normals[i0] += nx; normals[i0 + 1] += ny; normals[i0 + 2] += nz
        normals[i1] += nx; normals[i1 + 1] += ny; normals[i1 + 2] += nz
        normals[i2] += nx; normals[i2 + 1] += ny; normals[i2 + 2] += nz
      }
      i += 3
    }
    var v = 0
    while (v + 2 < normals.size) {
      val len = sqrt(normals[v] * normals[v] + normals[v + 1] * normals[v + 1] + normals[v + 2] * normals[v + 2])
      if (len > 1e-6f) {
        normals[v] /= len; normals[v + 1] /= len; normals[v + 2] /= len
      } else {
        normals[v] = 0f; normals[v + 1] = 1f; normals[v + 2] = 0f
      }
      v += 3
    }
    return normals
  }

  private fun decodeDataUri(uri: String): ByteArray? {
    val comma = uri.indexOf(',')
    if (comma < 0) return null
    val payload = uri.substring(comma + 1)
    return try {
      Base64.decode(payload, Base64.DEFAULT)
    } catch (_: Exception) {
      null
    }
  }

  private fun decodeBitmapSafely(bytes: ByteArray, maxDim: Int): Bitmap? {
    return try {
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
      var sample = 1
      val largest = max(boundsOpts.outWidth, boundsOpts.outHeight)
      while (largest / sample > maxDim) sample *= 2
      val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } catch (_: Exception) {
      null
    }
  }

  private fun readUInt32LE(bytes: ByteArray, offset: Int): Int {
    return (bytes[offset].toInt() and 0xFF) or
      ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
      ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
      ((bytes[offset + 3].toInt() and 0xFF) shl 24)
  }
}

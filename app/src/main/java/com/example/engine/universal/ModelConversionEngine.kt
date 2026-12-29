package com.example.engine.universal

import com.example.engine.math.AABB
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.LightSettings
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import java.util.UUID

/**
 * Intermediate scene representation shared across all universal importers before
 * final conversion and validation into POLYFORGE SceneData objects.
 */
data class IntermediateMesh(
  val name: String,
  val positions: FloatArray,
  val normals: FloatArray? = null,
  val uvs: FloatArray? = null,
  val indices: IntArray,
  val materialKey: String? = null,
  val transform: Transform = Transform(),
  val parentKey: String? = null,
  val nodeKey: String? = null,
  val hasVertexColors: Boolean = false,
  val averageColor: FloatArray? = null,
)

data class IntermediateMaterial(
  val key: String,
  val name: String,
  val baseColor: FloatArray = floatArrayOf(0.76f, 0.78f, 0.82f, 1.0f),
  val metallic: Float = 0.1f,
  val roughness: Float = 0.5f,
  val emissive: FloatArray = floatArrayOf(0f, 0f, 0f),
  val doubleSided: Boolean = false,
  val alphaMode: AlphaMode = AlphaMode.OPAQUE,
)

data class IntermediateNode(
  val key: String,
  val name: String,
  val type: ObjectType = ObjectType.EMPTY,
  val parentKey: String? = null,
  val transform: Transform = Transform(),
  val cameraSettings: CameraSettings? = null,
  val lightSettings: LightSettings? = null,
)

data class IntermediateScene(
  val meshes: List<IntermediateMesh>,
  val materials: Map<String, IntermediateMaterial> = emptyMap(),
  val extraNodes: List<IntermediateNode> = emptyList(),
  val warnings: List<String> = emptyList(),
)

object ModelConversionEngine {
  fun convertToImportResult(
    intermediate: IntermediateScene,
    fileName: String,
    fileSizeBytes: Long,
    detection: FormatDetectionResult,
    options: ImportOptions,
  ): UniversalImportResult {
    val warnings = LinkedHashSet<String>(intermediate.warnings)
    if (intermediate.meshes.isEmpty() && intermediate.extraNodes.isEmpty()) {
      return UniversalImportResult.Error(
        message = "No valid 3D geometry found in \"$fileName\".",
        detectedFormat = detection.format,
        fileName = fileName,
        fileSizeBytes = fileSizeBytes,
        warnings = warnings.toList(),
      )
    }

    val materialsOut = LinkedHashMap<String, MaterialData>()
    val matKeyToId = HashMap<String, String>()
    for ((k, m) in intermediate.materials) {
      val id = "mat_${UUID.randomUUID().toString().take(8)}"
      matKeyToId[k] = id
      materialsOut[id] = MaterialData(
        id = id,
        name = m.name.ifBlank { k },
        baseColor = m.baseColor.copyOf(4).also { arr ->
          for (i in 0..3) arr[i] = ImportValidationEngine.sanitizeFloat(arr[i], if (i == 3) 1f else 0.78f).coerceIn(0f, 1f)
        },
        metallic = ImportValidationEngine.sanitizeFloat(m.metallic, 0.1f).coerceIn(0f, 1f),
        roughness = ImportValidationEngine.sanitizeFloat(m.roughness, 0.5f).coerceIn(0.04f, 1f),
        emissive = m.emissive.copyOf(3).also { arr ->
          for (i in 0..2) arr[i] = ImportValidationEngine.sanitizeFloat(arr[i], 0f).coerceIn(0f, 4f)
        },
        doubleSided = m.doubleSided,
        alphaMode = m.alphaMode,
      )
    }

    val rootId = "obj_${UUID.randomUUID().toString().take(8)}"
    val baseName = fileName.substringBeforeLast('.').ifBlank { "Imported Model" }
    val rootObj = SceneObject(
      id = rootId,
      name = baseName,
      type = ObjectType.IMPORTED_ROOT,
      isImported = true,
      sourceFileName = fileName,
    )

    val objectsOut = ArrayList<SceneObject>()
    objectsOut.add(rootObj)
    val nodeKeyToId = HashMap<String, String>()

    // First register extra hierarchy/camera/light nodes
    for (node in intermediate.extraNodes) {
      val id = "obj_${UUID.randomUUID().toString().take(8)}"
      nodeKeyToId[node.key] = id
    }
    for (node in intermediate.extraNodes) {
      val id = nodeKeyToId[node.key] ?: continue
      val parentId = node.parentKey?.let { nodeKeyToId[it] } ?: rootId
      objectsOut.add(
        SceneObject(
          id = id,
          name = node.name.ifBlank { "Node" },
          type = node.type,
          parentId = parentId,
          transform = node.transform,
          isImported = true,
          sourceFileName = fileName,
          cameraSettings = node.cameraSettings,
          lightSettings = node.lightSettings,
        )
      )
    }

    var totalVerts = 0
    var totalTris = 0
    var sawVertexColors = false
    var generatedNormalsCount = 0

    for (mesh in intermediate.meshes) {
      if (mesh.positions.size < 9 || mesh.indices.size < 3) {
        warnings.add("Skipped empty or degenerate mesh '${mesh.name}'.")
        continue
      }
      val vCount = mesh.positions.size / 3
      if (vCount > options.maxVerticesPerMesh) {
        warnings.add("Skipped mesh '${mesh.name}' ($vCount vertices exceeds ${options.maxVerticesPerMesh} limit).")
        continue
      }
      if (totalVerts + vCount > options.maxTotalVertices) {
        warnings.add("Reached total vertex budget (${options.maxTotalVertices}); remaining meshes skipped.")
        break
      }

      // Sanitize positions and indices
      val cleanPos = FloatArray(vCount * 3) { i ->
        ImportValidationEngine.sanitizeFloat(mesh.positions[i], 0f)
      }
      val cleanIdxBuf = ImportValidationEngine.PrimitiveIntBuilder(mesh.indices.size.coerceAtLeast(16))
      var t = 0
      while (t + 2 < mesh.indices.size) {
        val a = mesh.indices[t]
        val b = mesh.indices[t + 1]
        val c = mesh.indices[t + 2]
        if (a in 0 until vCount && b in 0 until vCount && c in 0 until vCount) {
          cleanIdxBuf.add(a); cleanIdxBuf.add(b); cleanIdxBuf.add(c)
        }
        t += 3
      }
      if (cleanIdxBuf.size < 3) {
        warnings.add("Skipped mesh '${mesh.name}' (all triangles had out-of-range indices).")
        continue
      }
      val triCount = cleanIdxBuf.size / 3
      if (totalTris + triCount > options.maxTotalTriangles) {
        warnings.add("Reached total triangle budget (${options.maxTotalTriangles}); remaining meshes skipped.")
        break
      }
      val cleanIdx = cleanIdxBuf.toIntArray()

      val cleanNorm = if (mesh.normals != null && mesh.normals.size == cleanPos.size) {
        FloatArray(cleanPos.size) { i -> ImportValidationEngine.sanitizeFloat(mesh.normals[i], 0f) }
      } else {
        if (options.generateMissingNormals) generatedNormalsCount++
        ImportValidationEngine.computeSmoothNormals(cleanPos, cleanIdx)
      }

      val cleanUv = if (mesh.uvs != null && mesh.uvs.size == vCount * 2) {
        FloatArray(vCount * 2) { i -> ImportValidationEngine.sanitizeFloat(mesh.uvs[i], 0f) }
      } else null

      if (mesh.hasVertexColors) sawVertexColors = true

      // Resolve or synthesize material (including average vertex color fallback so color isn't lost!)
      val matId = mesh.materialKey?.let { matKeyToId[it] } ?: run {
        if (mesh.averageColor != null) {
          val id = "mat_${UUID.randomUUID().toString().take(8)}"
          materialsOut[id] = MaterialData(
            id = id,
            name = "${mesh.name}_Color",
            baseColor = mesh.averageColor.copyOf(4),
            metallic = 0.05f,
            roughness = 0.65f,
          )
          id
        } else {
          if (materialsOut.isEmpty()) {
            val id = "mat_${UUID.randomUUID().toString().take(8)}"
            materialsOut[id] = MaterialData(id = id, name = "Default", baseColor = floatArrayOf(0.76f, 0.78f, 0.82f, 1.0f))
            id
          } else {
            materialsOut.keys.first()
          }
        }
      }

      val prim = MeshPrimitive(
        id = "prim_${UUID.randomUUID().toString().take(8)}",
        positions = cleanPos,
        normals = cleanNorm,
        uvs = cleanUv,
        indices = cleanIdx,
        materialId = matId,
        bounds = AABB.fromPositions(cleanPos),
      )

      val objId = "obj_${UUID.randomUUID().toString().take(8)}"
      if (mesh.nodeKey != null) nodeKeyToId[mesh.nodeKey] = objId
      val parentId = mesh.parentKey?.let { nodeKeyToId[it] } ?: rootId
      objectsOut.add(
        SceneObject(
          id = objId,
          name = mesh.name.ifBlank { "Mesh" },
          type = ObjectType.MESH,
          parentId = parentId,
          transform = mesh.transform,
          primitives = listOf(prim),
          isImported = true,
          sourceFileName = fileName,
          materialId = matId,
        )
      )
      totalVerts += vCount
      totalTris += triCount
    }

    if (totalTris == 0) {
      return UniversalImportResult.Error(
        message = "No valid triangles could be imported from \"$fileName\".",
        detectedFormat = detection.format,
        fileName = fileName,
        fileSizeBytes = fileSizeBytes,
        warnings = warnings.toList(),
      )
    }

    if (generatedNormalsCount > 0) {
      warnings.add("Generated smooth normals for $generatedNormalsCount mesh(es) that omitted normals.")
    }
    if (sawVertexColors) {
      warnings.add("POLYFORGE viewport shader does not yet render per-vertex colors; average color was preserved as material tint.")
    }

    // Compute combined world bounds
    val tempScene = com.example.engine.scene.SceneData(objects = objectsOut, materials = materialsOut)
    val worldBounds = tempScene.worldBounds(rootId)

    return UniversalImportResult.Success(
      rootObjectId = rootId,
      fileName = fileName,
      fileSizeBytes = fileSizeBytes,
      detectedFormat = detection.format,
      detectionDetail = detection.detail,
      objects = objectsOut,
      materials = materialsOut,
      textures = emptyMap(),
      animations = emptyList(),
      skins = emptyMap(),
      worldBounds = worldBounds,
      vertexCount = totalVerts,
      triangleCount = totalTris,
      warnings = warnings.toList(),
    )
  }
}

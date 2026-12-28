package com.example.engine.universal.importers

import com.example.engine.math.Vec3
import com.example.engine.scene.ObjectType
import com.example.engine.scene.Transform
import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.IntermediateMaterial
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateNode
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException

/**
 * Real ASCII FBX 7.x importer.
 * Parses Objects (Geometry, Model, Material) and Connections (OO edges for hierarchy & material binding).
 * Binary FBX is strictly detected by FormatDetector and never mis-parsed here.
 */
object FbxAsciiImporter {
  private data class FbxGeo(
    val id: String,
    val name: String,
    val positions: FloatArray,
    val normals: FloatArray?,
    val uvs: FloatArray?,
    val indices: IntArray,
  )

  private data class FbxModel(
    val id: String,
    val name: String,
    val transform: Transform,
  )

  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    val text = String(bytes, Charsets.UTF_8)
    val geos = LinkedHashMap<String, FbxGeo>()
    val models = LinkedHashMap<String, FbxModel>()
    val materials = LinkedHashMap<String, IntermediateMaterial>()
    val ooLinks = ArrayList<Pair<String, String>>() // child -> parent

    val lines = text.lines()
    var i = 0
    while (i < lines.size) {
      if ((i and 0x7FF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
      val line = lines[i].trim()
      when {
        line.startsWith("Geometry:") && line.endsWith("{") -> {
          val id = line.substringAfter("Geometry:").substringBefore(',').trim()
          val name = Regex(""""Geometry::([^"]*)"""").find(line)?.groupValues?.get(1)?.ifBlank { "FBX_Mesh" } ?: "FBX_Mesh"
          val block = readBlock(lines, i)
          i = block.second
          parseGeometry(id, name, block.first, options)?.let { geos[id] = it }
          continue
        }
        line.startsWith("Model:") && line.endsWith("{") -> {
          val id = line.substringAfter("Model:").substringBefore(',').trim()
          val name = Regex(""""Model::([^"]*)"""").find(line)?.groupValues?.get(1)?.ifBlank { "FBX_Node" } ?: "FBX_Node"
          val block = readBlock(lines, i)
          i = block.second
          models[id] = FbxModel(id, name, parseTransform(block.first))
          continue
        }
        line.startsWith("Material:") && line.endsWith("{") -> {
          val id = line.substringAfter("Material:").substringBefore(',').trim()
          val name = Regex(""""Material::([^"]*)"""").find(line)?.groupValues?.get(1)?.ifBlank { "FBX_Mat" } ?: "FBX_Mat"
          val block = readBlock(lines, i)
          i = block.second
          materials[id] = parseMaterial(id, name, block.first)
          continue
        }
        line.startsWith("C:") -> {
          val m = Regex("""C:\s*"OO"\s*,\s*(\d+)\s*,\s*(\d+)""").find(line)
          if (m != null) ooLinks.add(m.groupValues[1] to m.groupValues[2])
        }
      }
      i++
    }

    val modelToGeo = HashMap<String, String>()
    val modelToMat = HashMap<String, String>()
    val modelParent = HashMap<String, String>()
    for ((child, parent) in ooLinks) {
      when {
        child in geos && parent in models -> modelToGeo[parent] = child
        child in materials && parent in models -> modelToMat[parent] = child
        child in models && parent in models -> modelParent[child] = parent
      }
    }

    val meshes = ArrayList<IntermediateMesh>()
    val extraNodes = ArrayList<IntermediateNode>()
    val placedGeos = HashSet<String>()

    for ((mid, model) in models) {
      val geoId = modelToGeo[mid]
      val parentKey = modelParent[mid]
      if (geoId != null) {
        val geo = geos[geoId] ?: continue
        placedGeos.add(geoId)
        meshes.add(
          IntermediateMesh(
            name = model.name,
            positions = geo.positions,
            normals = geo.normals,
            uvs = geo.uvs,
            indices = geo.indices,
            materialKey = modelToMat[mid],
            transform = model.transform,
            parentKey = parentKey,
            nodeKey = mid,
          )
        )
      } else {
        extraNodes.add(IntermediateNode(mid, model.name, ObjectType.EMPTY, parentKey, model.transform))
      }
    }

    // Emit unlinked geometries directly
    for ((gid, geo) in geos) {
      if (gid !in placedGeos) {
        meshes.add(
          IntermediateMesh(
            name = geo.name,
            positions = geo.positions,
            normals = geo.normals,
            uvs = geo.uvs,
            indices = geo.indices,
            materialKey = materials.keys.firstOrNull(),
          )
        )
      }
    }

    return IntermediateScene(
      meshes = meshes,
      materials = materials,
      extraNodes = extraNodes,
      warnings = listOf("ASCII FBX importer supports geometry, normals, UVs, materials, and hierarchy. Skeleton weights and animation curves require GLB conversion."),
    )
  }

  private fun readBlock(lines: List<String>, startIdx: Int): Pair<String, Int> {
    var depth = 0
    val sb = StringBuilder()
    var idx = startIdx
    while (idx < lines.size) {
      val l = lines[idx]
      depth += l.count { it == '{' }
      depth -= l.count { it == '}' }
      sb.append(l).append('\n')
      idx++
      if (depth <= 0) break
    }
    return sb.toString() to idx
  }

  private fun parseGeometry(id: String, name: String, block: String, options: ImportOptions): FbxGeo? {
    val vertMatch = Regex("""Vertices:\s*\*\d+\s*\{\s*a:\s*([^}]+)\}""", RegexOption.DOT_MATCHES_ALL).find(block) ?: return null
    val idxMatch = Regex("""PolygonVertexIndex:\s*\*\d+\s*\{\s*a:\s*([^}]+)\}""", RegexOption.DOT_MATCHES_ALL).find(block) ?: return null
    val positions = ImportValidationEngine.parseFloatList(vertMatch.groupValues[1], options.maxVerticesPerMesh * 3)
    val rawIdx = ImportValidationEngine.parseIntList(idxMatch.groupValues[1])
    if (positions.size < 9 || rawIdx.size < 3) return null
    val vCount = positions.size / 3

    // FBX terminates polygons with bitwise-NOT index (negative: actual = -idx - 1)
    val triIdx = ArrayList<Int>(rawIdx.size)
    val poly = ArrayList<Int>(8)
    for (r in rawIdx) {
      val isEnd = r < 0
      val actual = if (isEnd) (-r - 1) else r
      if (actual in 0 until vCount) poly.add(actual)
      if (isEnd) {
        if (poly.size >= 3) {
          val v0 = poly[0]
          for (k in 1 until poly.size - 1) {
            triIdx.add(v0); triIdx.add(poly[k]); triIdx.add(poly[k + 1])
          }
        }
        poly.clear()
      }
    }
    if (triIdx.size < 3) return null

    val normMatch = Regex("""Normals:\s*\*\d+\s*\{\s*a:\s*([^}]+)\}""", RegexOption.DOT_MATCHES_ALL).find(block)
    val rawNorms = normMatch?.let { ImportValidationEngine.parseFloatList(it.groupValues[1]) }
    val norms = rawNorms?.takeIf { it.size == positions.size }

    val uvMatch = Regex("""UV:\s*\*\d+\s*\{\s*a:\s*([^}]+)\}""", RegexOption.DOT_MATCHES_ALL).find(block)
    val rawUvs = uvMatch?.let { ImportValidationEngine.parseFloatList(it.groupValues[1]) }
    val uvs = rawUvs?.takeIf { it.size == vCount * 2 }?.also { arr ->
      for (k in 1 until arr.size step 2) arr[k] = 1f - arr[k]
    }

    return FbxGeo(id, name, positions, norms, uvs, triIdx.toIntArray())
  }

  private fun parseTransform(block: String): Transform {
    fun propVec(propName: String, fallback: Float): Vec3 {
      val m = Regex("""P:\s*"$propName"\s*,\s*"[^"]*"\s*,\s*"[^"]*"\s*,\s*"[^"]*"\s*,\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)""").find(block)
      return if (m != null) {
        Vec3(
          ImportValidationEngine.parseFiniteFloat(m.groupValues[1], fallback),
          ImportValidationEngine.parseFiniteFloat(m.groupValues[2], fallback),
          ImportValidationEngine.parseFiniteFloat(m.groupValues[3], fallback),
        )
      } else Vec3(fallback, fallback, fallback)
    }
    return Transform(
      position = propVec("Lcl Translation", 0f),
      rotationDeg = propVec("Lcl Rotation", 0f),
      scale = propVec("Lcl Scaling", 1f),
    )
  }

  private fun parseMaterial(id: String, name: String, block: String): IntermediateMaterial {
    val diff = Regex("""P:\s*"DiffuseColor"\s*,\s*"[^"]*"\s*,\s*"[^"]*"\s*,\s*"[^"]*"\s*,\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)\s*,\s*([-+0-9.eE]+)""").find(block)
    val color = if (diff != null) {
      floatArrayOf(
        ImportValidationEngine.parseFiniteFloat(diff.groupValues[1], 0.76f).coerceIn(0f, 1f),
        ImportValidationEngine.parseFiniteFloat(diff.groupValues[2], 0.78f).coerceIn(0f, 1f),
        ImportValidationEngine.parseFiniteFloat(diff.groupValues[3], 0.82f).coerceIn(0f, 1f),
        1f,
      )
    } else floatArrayOf(0.76f, 0.78f, 0.82f, 1f)
    return IntermediateMaterial(id, name, color, metallic = 0.1f, roughness = 0.5f)
  }
}

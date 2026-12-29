package com.example.engine.universal.importers

import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.IntermediateMaterial
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException

/**
 * Real Wavefront OBJ (+ optional sibling .mtl) importer.
 * Supports v/vt/vn, vertex colors, negative indices, quads/n-gons, o/g grouping, and usemtl splitting.
 */
object ObjImporter {
  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    externalResourceResolver: ((String) -> ByteArray?)? = null,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    val text = String(bytes, Charsets.UTF_8)
    val posPool = ArrayList<Float>(1024)
    val colPool = ArrayList<Float>()
    val uvPool = ArrayList<Float>(512)
    val normPool = ArrayList<Float>(1024)

    val materials = LinkedHashMap<String, IntermediateMaterial>()
    val warnings = LinkedHashSet<String>()
    val meshes = ArrayList<IntermediateMesh>()

    class MeshBucket(val name: String, val matKey: String?) {
      val positions = ArrayList<Float>()
      val normals = ArrayList<Float>()
      val uvs = ArrayList<Float>()
      val indices = ArrayList<Int>()
      val vertCache = HashMap<String, Int>()
      var hasNormals = false
      var hasUvs = false
      var hasColors = false
      var colR = 0.0; var colG = 0.0; var colB = 0.0; var colCount = 0
    }

    var currentObjName = "Mesh"
    var currentMat: String? = null
    val buckets = LinkedHashMap<String, MeshBucket>()
    var activeBucket: MeshBucket? = null

    fun ensureBucket(): MeshBucket {
      val key = "${currentObjName}::${currentMat ?: ""}"
      return buckets.getOrPut(key) {
        val matName = currentMat
        val label = if (matName != null && currentObjName == "Mesh") matName else currentObjName
        MeshBucket(label, matName)
      }.also { activeBucket = it }
    }

    fun resolveIdx(raw: Int, poolCount: Int): Int {
      return when {
        raw > 0 -> raw - 1
        raw < 0 -> poolCount + raw
        else -> -1
      }
    }

    fun loadMtl(mtlName: String) {
      val data = externalResourceResolver?.invoke(mtlName)
      if (data == null) {
        warnings.add("Referenced material library '$mtlName' was not found; default materials used. Grant folder access to load .mtl files.")
        return
      }
      val mtlText = String(data, Charsets.UTF_8)
      var matName: String? = null
      var diffuse = floatArrayOf(0.76f, 0.78f, 0.82f, 1.0f)
      var emissive = floatArrayOf(0f, 0f, 0f)
      var roughness = 0.5f
      var metallic = 0.05f
      var opacity = 1f

      fun flushMat() {
        val name = matName ?: return
        diffuse[3] = opacity
        materials[name] = IntermediateMaterial(
          key = name,
          name = name,
          baseColor = diffuse.copyOf(),
          metallic = metallic,
          roughness = roughness,
          emissive = emissive.copyOf(),
        )
      }

      for (rawLine in mtlText.lineSequence()) {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("#")) continue
        val parts = line.split(Regex("\\s+"))
        when (parts[0]) {
          "newmtl" -> {
            flushMat()
            matName = line.substringAfter("newmtl").trim()
            diffuse = floatArrayOf(0.76f, 0.78f, 0.82f, 1.0f)
            emissive = floatArrayOf(0f, 0f, 0f)
            roughness = 0.5f
            metallic = 0.05f
            opacity = 1f
          }
          "Kd" -> if (parts.size >= 4) {
            diffuse[0] = ImportValidationEngine.parseFiniteFloat(parts[1], 0.76f).coerceIn(0f, 1f)
            diffuse[1] = ImportValidationEngine.parseFiniteFloat(parts[2], 0.78f).coerceIn(0f, 1f)
            diffuse[2] = ImportValidationEngine.parseFiniteFloat(parts[3], 0.82f).coerceIn(0f, 1f)
          }
          "Ke" -> if (parts.size >= 4) {
            emissive[0] = ImportValidationEngine.parseFiniteFloat(parts[1], 0f).coerceIn(0f, 4f)
            emissive[1] = ImportValidationEngine.parseFiniteFloat(parts[2], 0f).coerceIn(0f, 4f)
            emissive[2] = ImportValidationEngine.parseFiniteFloat(parts[3], 0f).coerceIn(0f, 4f)
          }
          "d" -> if (parts.size >= 2) opacity = ImportValidationEngine.parseFiniteFloat(parts[1], 1f).coerceIn(0f, 1f)
          "Tr" -> if (parts.size >= 2) opacity = (1f - ImportValidationEngine.parseFiniteFloat(parts[1], 0f)).coerceIn(0f, 1f)
          "Ns" -> if (parts.size >= 2) {
            val ns = ImportValidationEngine.parseFiniteFloat(parts[1], 100f).coerceIn(0f, 1000f)
            roughness = (1f - kotlin.math.sqrt(ns / 1000f)).coerceIn(0.06f, 1f)
          }
          "Pm" -> if (parts.size >= 2) metallic = ImportValidationEngine.parseFiniteFloat(parts[1], 0.05f).coerceIn(0f, 1f)
          "Pr" -> if (parts.size >= 2) roughness = ImportValidationEngine.parseFiniteFloat(parts[1], 0.5f).coerceIn(0.04f, 1f)
          "map_Kd", "map_Bump", "norm" -> warnings.add("OBJ external texture map '${parts.drop(1).joinToString(" ")}' is not embedded; use GLB for textured import.")
        }
      }
      flushMat()
    }

    var lineNo = 0
    for (rawLine in text.lineSequence()) {
      if ((++lineNo and 0x7FF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
      val line = rawLine.trim()
      if (line.isEmpty() || line.startsWith("#")) continue
      val spaceIdx = line.indexOfFirst { it.isWhitespace() }
      if (spaceIdx <= 0) continue
      val cmd = line.substring(0, spaceIdx)
      val rest = line.substring(spaceIdx + 1).trim()
      if (rest.isEmpty()) continue

      when (cmd) {
        "v" -> {
          val p = rest.split(Regex("\\s+"))
          if (p.size >= 3) {
            posPool.add(ImportValidationEngine.parseFiniteFloat(p[0]))
            posPool.add(ImportValidationEngine.parseFiniteFloat(p[1]))
            posPool.add(ImportValidationEngine.parseFiniteFloat(p[2]))
            if (p.size >= 6) {
              colPool.add(ImportValidationEngine.parseFiniteFloat(p[3], 1f).coerceIn(0f, 1f))
              colPool.add(ImportValidationEngine.parseFiniteFloat(p[4], 1f).coerceIn(0f, 1f))
              colPool.add(ImportValidationEngine.parseFiniteFloat(p[5], 1f).coerceIn(0f, 1f))
            }
          }
        }
        "vt" -> {
          val p = rest.split(Regex("\\s+"))
          if (p.size >= 2) {
            uvPool.add(ImportValidationEngine.parseFiniteFloat(p[0]))
            // Flip V for OpenGL texture origin compatibility
            uvPool.add(1f - ImportValidationEngine.parseFiniteFloat(p[1]))
          }
        }
        "vn" -> {
          val p = rest.split(Regex("\\s+"))
          if (p.size >= 3) {
            normPool.add(ImportValidationEngine.parseFiniteFloat(p[0]))
            normPool.add(ImportValidationEngine.parseFiniteFloat(p[1]))
            normPool.add(ImportValidationEngine.parseFiniteFloat(p[2]))
          }
        }
        "o", "g" -> {
          val name = rest.replace(Regex("\\s+"), "_").take(64)
          if (name.isNotBlank()) currentObjName = name
          activeBucket = null
        }
        "usemtl" -> {
          currentMat = rest.take(64)
          activeBucket = null
        }
        "mtllib" -> loadMtl(rest)
        "f" -> {
          val faceTokens = rest.split(Regex("\\s+")).filter { it.isNotEmpty() }
          if (faceTokens.size < 3) continue
          val bucket = activeBucket ?: ensureBucket()
          val vPoolCount = posPool.size / 3
          val uvPoolCount = uvPool.size / 2
          val nPoolCount = normPool.size / 3
          val cPoolCount = colPool.size / 3

          val faceVerts = IntArray(faceTokens.size)
          var valid = true
          for (i in faceTokens.indices) {
            val tok = faceTokens[i]
            val cached = bucket.vertCache[tok]
            if (cached != null) {
              faceVerts[i] = cached
              continue
            }
            val segs = tok.split('/')
            val vi = resolveIdx(segs[0].toIntOrNull() ?: 0, vPoolCount)
            if (vi !in 0 until vPoolCount) {
              valid = false
              break
            }
            val uvi = if (segs.size >= 2 && segs[1].isNotEmpty()) resolveIdx(segs[1].toIntOrNull() ?: 0, uvPoolCount) else -1
            val ni = if (segs.size >= 3 && segs[2].isNotEmpty()) resolveIdx(segs[2].toIntOrNull() ?: 0, nPoolCount) else -1

            val outIdx = bucket.positions.size / 3
            if (outIdx >= options.maxVerticesPerMesh) {
              valid = false
              warnings.add("OBJ mesh '${bucket.name}' reached vertex limit (${options.maxVerticesPerMesh}); truncated.")
              break
            }
            bucket.positions.add(posPool[vi * 3])
            bucket.positions.add(posPool[vi * 3 + 1])
            bucket.positions.add(posPool[vi * 3 + 2])

            if (uvi in 0 until uvPoolCount) {
              bucket.uvs.add(uvPool[uvi * 2])
              bucket.uvs.add(uvPool[uvi * 2 + 1])
              bucket.hasUvs = true
            } else {
              bucket.uvs.add(0f); bucket.uvs.add(0f)
            }
            if (ni in 0 until nPoolCount) {
              bucket.normals.add(normPool[ni * 3])
              bucket.normals.add(normPool[ni * 3 + 1])
              bucket.normals.add(normPool[ni * 3 + 2])
              bucket.hasNormals = true
            } else {
              bucket.normals.add(0f); bucket.normals.add(1f); bucket.normals.add(0f)
            }
            if (vi in 0 until cPoolCount) {
              bucket.hasColors = true
              bucket.colR += colPool[vi * 3]
              bucket.colG += colPool[vi * 3 + 1]
              bucket.colB += colPool[vi * 3 + 2]
              bucket.colCount++
            }
            bucket.vertCache[tok] = outIdx
            faceVerts[i] = outIdx
          }
          if (!valid) continue
          // Fan triangulation for triangles, quads, and n-gons
          for (i in 1 until faceVerts.size - 1) {
            bucket.indices.add(faceVerts[0])
            bucket.indices.add(faceVerts[i])
            bucket.indices.add(faceVerts[i + 1])
          }
        }
      }
    }

    for (b in buckets.values) {
      if (b.indices.size < 3 || b.positions.size < 9) continue
      val avgColor = if (b.hasColors && b.colCount > 0) {
        floatArrayOf(
          (b.colR / b.colCount).toFloat().coerceIn(0f, 1f),
          (b.colG / b.colCount).toFloat().coerceIn(0f, 1f),
          (b.colB / b.colCount).toFloat().coerceIn(0f, 1f),
          1f,
        )
      } else null
      meshes.add(
        IntermediateMesh(
          name = b.name,
          positions = b.positions.toFloatArray(),
          normals = if (b.hasNormals) b.normals.toFloatArray() else null,
          uvs = if (b.hasUvs) b.uvs.toFloatArray() else null,
          indices = b.indices.toIntArray(),
          materialKey = b.matKey?.takeIf { it in materials },
          hasVertexColors = b.hasColors,
          averageColor = avgColor,
        )
      )
    }

    return IntermediateScene(meshes = meshes, materials = materials, warnings = warnings.toList())
  }
}

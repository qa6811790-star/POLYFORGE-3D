package com.example.engine.universal.importers

import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.ImportValidationEngine.PrimitiveFloatBuilder
import com.example.engine.universal.ImportValidationEngine.PrimitiveIntBuilder
import com.example.engine.universal.IntermediateMaterial
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Real Wavefront OBJ (+ optional sibling .mtl) importer.
 * Streams input incrementally with primitive float/int buffers, zero per-line Regex allocations,
 * integer vertex-tuple deduplication, negative index resolution, and strict memory/topology caps.
 */
object ObjImporter {
  private const val MAX_POOL_ENTRIES = 1_500_000
  private const val MAX_FACE_SIDES = 256
  private val WHITESPACE_REGEX = Regex("\\s+")

  private data class VertKey(val vi: Int, val uvi: Int, val ni: Int)

  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    externalResourceResolver: ((String) -> ByteArray?)? = null,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    return ByteArrayInputStream(bytes).use { stream ->
      parseStream(stream, options, externalResourceResolver, isCancelled)
    }
  }

  fun parseStream(
    stream: InputStream,
    options: ImportOptions,
    externalResourceResolver: ((String) -> ByteArray?)? = null,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    val maxPool = minOf(MAX_POOL_ENTRIES, maxOf(options.maxVerticesPerMesh * 2, options.maxTotalVertices))
    val maxTotalTris = minOf(ImportValidationEngine.MAX_FACES_PER_MESH, options.maxTotalTriangles)
    val posPool = PrimitiveFloatBuilder(1024)
    val colPool = PrimitiveFloatBuilder(64)
    val uvPool = PrimitiveFloatBuilder(512)
    val normPool = PrimitiveFloatBuilder(1024)

    val materials = LinkedHashMap<String, IntermediateMaterial>()
    val warnings = LinkedHashSet<String>()
    val meshes = ArrayList<IntermediateMesh>()
    var totalTrisAdded = 0

    class MeshBucket(val name: String, val matKey: String?) {
      val positions = PrimitiveFloatBuilder(256)
      val normals = PrimitiveFloatBuilder(256)
      val uvs = PrimitiveFloatBuilder(256)
      val indices = PrimitiveIntBuilder(256)
      val vertCache = HashMap<VertKey, Int>()
      var hasNormals = false
      var hasUvs = false
      var hasColors = false
      var colR = 0.0; var colG = 0.0; var colB = 0.0; var colCount = 0
    }

    var currentObjName = "Mesh"
    var currentMat: String? = null
    val buckets = LinkedHashMap<String, MeshBucket>()
    var activeBucket: MeshBucket? = null
    val loadedMtls = HashSet<String>()

    fun ensureBucket(): MeshBucket {
      val key = "${currentObjName}::${currentMat ?: ""}"
      return buckets.getOrPut(key) {
        val matName = currentMat
        val label = if (matName != null && currentObjName == "Mesh") matName else currentObjName
        MeshBucket(label, matName)
      }.also { activeBucket = it }
    }

    fun resolveIdx(raw: Int, poolCount: Int): Int = when {
      raw > 0 -> raw - 1
      raw < 0 -> poolCount + raw
      else -> -1
    }

    fun parseIntSlice(s: String, start: Int, end: Int): Int {
      if (start >= end) return 0
      var i = start
      var negative = false
      val first = s[i]
      if (first == '-') {
        negative = true
        i++
      } else if (first == '+') {
        i++
      }
      if (i >= end) return 0
      var value = 0L
      while (i < end) {
        val ch = s[i]
        if (ch !in '0'..'9') return 0
        value = value * 10L + (ch - '0')
        if (value > Int.MAX_VALUE.toLong()) return 0
        i++
      }
      val signed = if (negative) -value else value
      return signed.toInt()
    }

    fun loadMtl(mtlName: String) {
      if (!loadedMtls.add(mtlName)) return
      val data = externalResourceResolver?.invoke(mtlName)
      if (data == null) {
        warnings.add("Referenced material library '$mtlName' was not found; default materials used. Grant folder access to load .mtl files.")
        return
      }
      BufferedReader(InputStreamReader(ByteArrayInputStream(data), Charsets.UTF_8), 8 * 1024).use { reader ->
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

        var mtlLineNo = 0
        while (true) {
          val rawLine = reader.readLine() ?: break
          if ((++mtlLineNo and 0x3FF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
          val line = rawLine.trim()
          if (line.isEmpty() || line.startsWith("#")) continue
          val parts = ImportValidationEngine.splitWhitespace(line)
          if (parts.isEmpty()) continue
          when (parts[0]) {
            "newmtl" -> {
              flushMat()
              matName = line.substringAfter("newmtl").trim().take(64)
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
    }

    BufferedReader(InputStreamReader(stream, Charsets.UTF_8), 32 * 1024).use { reader ->
      var lineNo = 0
      var poolLimitWarned = false
      var triLimitWarned = false
      var invalidFaceWarned = false
      val faceVertsScratch = IntArray(MAX_FACE_SIDES)

      while (true) {
        val rawLine = reader.readLine() ?: break
        if ((++lineNo and 0x3FF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
        val line = rawLine.trim()
        if (line.isEmpty() || line[0] == '#') continue
        val spaceIdx = line.indexOfFirst { it.isWhitespace() }
        if (spaceIdx <= 0) continue
        val cmd = line.substring(0, spaceIdx)
        val rest = line.substring(spaceIdx + 1).trim()
        if (rest.isEmpty()) continue

        when (cmd) {
          "v" -> {
            if (posPool.size / 3 >= maxPool) {
              if (!poolLimitWarned) {
                poolLimitWarned = true
                warnings.add("OBJ vertex pool reached safety cap ($maxPool); remaining vertices skipped.")
              }
              continue
            }
            val p = ImportValidationEngine.splitWhitespace(rest)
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
            if (uvPool.size / 2 >= maxPool) continue
            val p = ImportValidationEngine.splitWhitespace(rest)
            if (p.size >= 2) {
              uvPool.add(ImportValidationEngine.parseFiniteFloat(p[0]))
              // Flip V for OpenGL texture origin compatibility
              uvPool.add(1f - ImportValidationEngine.parseFiniteFloat(p[1]))
            }
          }
          "vn" -> {
            if (normPool.size / 3 >= maxPool) continue
            val p = ImportValidationEngine.splitWhitespace(rest)
            if (p.size >= 3) {
              normPool.add(ImportValidationEngine.parseFiniteFloat(p[0]))
              normPool.add(ImportValidationEngine.parseFiniteFloat(p[1]))
              normPool.add(ImportValidationEngine.parseFiniteFloat(p[2]))
            }
          }
          "o", "g" -> {
            val name = rest.replace(WHITESPACE_REGEX, "_").take(64)
            if (name.isNotBlank()) currentObjName = name
            activeBucket = null
          }
          "usemtl" -> {
            currentMat = rest.take(64)
            activeBucket = null
          }
          "mtllib" -> loadMtl(rest)
          "f" -> {
            if (totalTrisAdded >= maxTotalTris) {
              if (!triLimitWarned) {
                triLimitWarned = true
                warnings.add("OBJ triangle count reached safety cap ($maxTotalTris); remaining faces skipped.")
              }
              continue
            }
            val faceTokens = ImportValidationEngine.splitWhitespace(rest)
            if (faceTokens.size < 3) continue
            val vertCountInFace = minOf(faceTokens.size, MAX_FACE_SIDES)
            val bucket = activeBucket ?: ensureBucket()
            val vPoolCount = posPool.size / 3
            val uvPoolCount = uvPool.size / 2
            val nPoolCount = normPool.size / 3
            val cPoolCount = colPool.size / 3

            val faceVi = IntArray(vertCountInFace)
            val faceUvi = IntArray(vertCountInFace)
            val faceNi = IntArray(vertCountInFace)
            var valid = true
            // Pass 1: validate all face indices BEFORE mutating bucket buffers so malformed faces
            // never leak orphaned vertices into positions/normals/uvs/vertCache.
            for (i in 0 until vertCountInFace) {
              val tok = faceTokens[i]
              val s1 = tok.indexOf('/')
              val s2 = if (s1 >= 0) tok.indexOf('/', s1 + 1) else -1
              val rawVi = if (s1 >= 0) parseIntSlice(tok, 0, s1) else parseIntSlice(tok, 0, tok.length)
              val vi = resolveIdx(rawVi, vPoolCount)
              if (vi !in 0 until vPoolCount) {
                valid = false
                if (!invalidFaceWarned) {
                  invalidFaceWarned = true
                  warnings.add("Skipped one or more OBJ faces with out-of-range vertex indices.")
                }
                break
              }
              val uvi = if (s1 >= 0) {
                val endUv = if (s2 >= 0) s2 else tok.length
                if (endUv > s1 + 1) resolveIdx(parseIntSlice(tok, s1 + 1, endUv), uvPoolCount) else -1
              } else -1
              val ni = if (s2 >= 0 && tok.length > s2 + 1) {
                resolveIdx(parseIntSlice(tok, s2 + 1, tok.length), nPoolCount)
              } else -1
              faceVi[i] = vi
              faceUvi[i] = if (uvi in 0 until uvPoolCount) uvi else -1
              faceNi[i] = if (ni in 0 until nPoolCount) ni else -1
            }
            if (!valid) continue

            // Pass 2: verify vertex limit headroom before inserting new vertices
            var newVertsNeeded = 0
            for (i in 0 until vertCountInFace) {
              val key = VertKey(faceVi[i], faceUvi[i], faceNi[i])
              if (!bucket.vertCache.containsKey(key)) newVertsNeeded++
            }
            if ((bucket.positions.size / 3) + newVertsNeeded > options.maxVerticesPerMesh) {
              warnings.add("OBJ mesh '${bucket.name}' reached vertex limit (${options.maxVerticesPerMesh}); truncated.")
              continue
            }

            // Pass 3: emit validated vertices
            for (i in 0 until vertCountInFace) {
              val vi = faceVi[i]
              val safeUvi = faceUvi[i]
              val safeNi = faceNi[i]
              val key = VertKey(vi, safeUvi, safeNi)
              val cached = bucket.vertCache[key]
              if (cached != null) {
                faceVertsScratch[i] = cached
                continue
              }
              val outIdx = bucket.positions.size / 3
              bucket.positions.add(posPool.get(vi * 3))
              bucket.positions.add(posPool.get(vi * 3 + 1))
              bucket.positions.add(posPool.get(vi * 3 + 2))

              if (safeUvi >= 0) {
                bucket.uvs.add(uvPool.get(safeUvi * 2))
                bucket.uvs.add(uvPool.get(safeUvi * 2 + 1))
                bucket.hasUvs = true
              } else {
                bucket.uvs.add(0f); bucket.uvs.add(0f)
              }
              if (safeNi >= 0) {
                bucket.normals.add(normPool.get(safeNi * 3))
                bucket.normals.add(normPool.get(safeNi * 3 + 1))
                bucket.normals.add(normPool.get(safeNi * 3 + 2))
                bucket.hasNormals = true
              } else {
                bucket.normals.add(0f); bucket.normals.add(1f); bucket.normals.add(0f)
              }
              if (vi in 0 until cPoolCount) {
                bucket.hasColors = true
                bucket.colR += colPool.get(vi * 3)
                bucket.colG += colPool.get(vi * 3 + 1)
                bucket.colB += colPool.get(vi * 3 + 2)
                bucket.colCount++
              }
              bucket.vertCache[key] = outIdx
              faceVertsScratch[i] = outIdx
            }
            // Fan triangulation for triangles, quads, and n-gons
            for (i in 1 until vertCountInFace - 1) {
              if (totalTrisAdded >= maxTotalTris) break
              bucket.indices.add(faceVertsScratch[0])
              bucket.indices.add(faceVertsScratch[i])
              bucket.indices.add(faceVertsScratch[i + 1])
              totalTrisAdded++
            }
          }
        }
      }
    }

    for (b in buckets.values) {
      b.vertCache.clear()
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

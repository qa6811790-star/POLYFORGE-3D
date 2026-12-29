package com.example.engine.universal.importers

import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.ImportValidationEngine.PrimitiveFloatBuilder
import com.example.engine.universal.ImportValidationEngine.PrimitiveIntBuilder
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real Binary and ASCII STL importer with strict length validation and streaming ASCII parsing.
 */
object StlImporter {
  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    if (bytes.size >= 84) {
      val triCount = ByteBuffer.wrap(bytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
      val expectedLen = 84L + triCount * 50L
      if (triCount in 1L..20_000_000L && expectedLen == bytes.size.toLong()) {
        return parseBinary(bytes, triCount.toInt(), options, isCancelled)
      }
    }
    return parseAscii(bytes, options, isCancelled)
  }

  private fun parseBinary(
    bytes: ByteArray,
    triCount: Int,
    options: ImportOptions,
    isCancelled: () -> Boolean,
  ): IntermediateScene {
    val maxTris = minOf(triCount, options.maxTotalTriangles, options.maxVerticesPerMesh / 3).coerceAtLeast(0)
    if (maxTris <= 0) {
      return IntermediateScene(emptyList(), warnings = listOf("STL file contains no importable triangles within memory limits."))
    }
    val warnings = mutableListOf<String>()
    if (triCount > maxTris) {
      warnings.add("STL triangle count ($triCount) exceeded mobile limit; imported first $maxTris triangles.")
    }
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    buf.position(84)
    val pos = FloatArray(maxTris * 9)
    val norm = FloatArray(maxTris * 9)
    val idx = IntArray(maxTris * 3) { it }
    for (t in 0 until maxTris) {
      if ((t and 0x3FFF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
      val nx = ImportValidationEngine.sanitizeFloat(buf.float, 0f)
      val ny = ImportValidationEngine.sanitizeFloat(buf.float, 1f)
      val nz = ImportValidationEngine.sanitizeFloat(buf.float, 0f)
      val b9 = t * 9
      for (v in 0 until 3) {
        pos[b9 + v * 3] = ImportValidationEngine.sanitizeFloat(buf.float)
        pos[b9 + v * 3 + 1] = ImportValidationEngine.sanitizeFloat(buf.float)
        pos[b9 + v * 3 + 2] = ImportValidationEngine.sanitizeFloat(buf.float)
        norm[b9 + v * 3] = nx
        norm[b9 + v * 3 + 1] = ny
        norm[b9 + v * 3 + 2] = nz
      }
      buf.short // attribute byte count
    }
    warnings.add("STL format contains geometry only (no materials, UVs, textures, hierarchy, or animations).")
    return IntermediateScene(
      meshes = listOf(IntermediateMesh(name = "STL_Mesh", positions = pos, normals = norm, indices = idx)),
      warnings = warnings,
    )
  }

  private fun parseAscii(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean,
  ): IntermediateScene {
    val meshes = ArrayList<IntermediateMesh>()
    val pos = PrimitiveFloatBuilder(256)
    val norm = PrimitiveFloatBuilder(256)
    val idx = PrimitiveIntBuilder(256)
    val maxTotalTris = options.maxTotalTriangles.coerceAtLeast(0)
    var totalTrisAdded = 0
    var curSolid = "STL_Solid"
    var nx = 0f; var ny = 1f; var nz = 0f
    val triVerts = FloatArray(9)
    var triVertFloats = 0
    var lineNo = 0

    fun flushSolid() {
      if (idx.size >= 3 && pos.size >= 9) {
        meshes.add(
          IntermediateMesh(
            name = curSolid,
            positions = pos.toFloatArray(),
            normals = norm.toFloatArray(),
            indices = idx.toIntArray(),
          )
        )
      }
      pos.clear(); norm.clear(); idx.clear()
    }

    BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8), 32 * 1024).use { reader ->
      while (true) {
        val raw = reader.readLine() ?: break
        if ((++lineNo and 0x3FF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
        val line = raw.trim()
        when {
          line.startsWith("solid", ignoreCase = true) && !line.startsWith("solid_", ignoreCase = true) -> {
            flushSolid()
            curSolid = line.substring(5).trim().take(64).ifBlank { "STL_Solid_${meshes.size + 1}" }
          }
          line.startsWith("endsolid", ignoreCase = true) -> flushSolid()
          line.startsWith("facet", ignoreCase = true) -> {
            val nIdx = line.indexOf("normal", ignoreCase = true)
            if (nIdx >= 0) {
              val parts = ImportValidationEngine.splitWhitespace(line.substring(nIdx + 6).trim())
              if (parts.size >= 3) {
                nx = ImportValidationEngine.parseFiniteFloat(parts[0], 0f)
                ny = ImportValidationEngine.parseFiniteFloat(parts[1], 1f)
                nz = ImportValidationEngine.parseFiniteFloat(parts[2], 0f)
              }
            }
            triVertFloats = 0
          }
          line.startsWith("vertex", ignoreCase = true) -> {
            val parts = ImportValidationEngine.splitWhitespace(line.substring(6).trim())
            if (parts.size >= 3 && triVertFloats <= 6) {
              triVerts[triVertFloats++] = ImportValidationEngine.parseFiniteFloat(parts[0])
              triVerts[triVertFloats++] = ImportValidationEngine.parseFiniteFloat(parts[1])
              triVerts[triVertFloats++] = ImportValidationEngine.parseFiniteFloat(parts[2])
            }
          }
          line.startsWith("endfacet", ignoreCase = true) -> {
            if (triVertFloats == 9 && totalTrisAdded < maxTotalTris && (pos.size / 3) + 3 <= options.maxVerticesPerMesh) {
              val base = pos.size / 3
              for (k in 0 until 9) pos.add(triVerts[k])
              repeat(3) { norm.add(nx); norm.add(ny); norm.add(nz) }
              idx.add(base); idx.add(base + 1); idx.add(base + 2)
              totalTrisAdded++
            }
            triVertFloats = 0
          }
        }
      }
    }
    flushSolid()
    return IntermediateScene(
      meshes = meshes,
      warnings = listOf("STL format contains geometry only (no materials, UVs, textures, hierarchy, or animations)."),
    )
  }
}

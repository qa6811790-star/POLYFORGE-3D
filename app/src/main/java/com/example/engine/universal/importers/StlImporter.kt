package com.example.engine.universal.importers

import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real Binary and ASCII STL importer with strict length validation.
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
    val maxTris = minOf(triCount, options.maxTotalTriangles, options.maxVerticesPerMesh / 3)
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
    val text = String(bytes, Charsets.UTF_8)
    val meshes = ArrayList<IntermediateMesh>()
    val pos = ArrayList<Float>()
    val norm = ArrayList<Float>()
    val idx = ArrayList<Int>()
    var curSolid = "STL_Solid"
    var nx = 0f; var ny = 1f; var nz = 0f
    val triVerts = ArrayList<Float>(9)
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

    for (raw in text.lineSequence()) {
      if ((++lineNo and 0x7FF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
      val line = raw.trim()
      when {
        line.startsWith("solid", ignoreCase = true) && !line.startsWith("solid_", ignoreCase = true) -> {
          flushSolid()
          curSolid = line.substring(5).trim().ifBlank { "STL_Solid_${meshes.size + 1}" }
        }
        line.startsWith("endsolid", ignoreCase = true) -> flushSolid()
        line.startsWith("facet", ignoreCase = true) -> {
          val nIdx = line.indexOf("normal", ignoreCase = true)
          if (nIdx >= 0) {
            val parts = line.substring(nIdx + 6).trim().split(Regex("\\s+"))
            if (parts.size >= 3) {
              nx = ImportValidationEngine.parseFiniteFloat(parts[0], 0f)
              ny = ImportValidationEngine.parseFiniteFloat(parts[1], 1f)
              nz = ImportValidationEngine.parseFiniteFloat(parts[2], 0f)
            }
          }
          triVerts.clear()
        }
        line.startsWith("vertex", ignoreCase = true) -> {
          val parts = line.substring(6).trim().split(Regex("\\s+"))
          if (parts.size >= 3 && triVerts.size < 9) {
            triVerts.add(ImportValidationEngine.parseFiniteFloat(parts[0]))
            triVerts.add(ImportValidationEngine.parseFiniteFloat(parts[1]))
            triVerts.add(ImportValidationEngine.parseFiniteFloat(parts[2]))
          }
        }
        line.startsWith("endfacet", ignoreCase = true) -> {
          if (triVerts.size == 9 && (pos.size / 3) + 3 <= options.maxVerticesPerMesh) {
            val base = pos.size / 3
            pos.addAll(triVerts)
            repeat(3) { norm.add(nx); norm.add(ny); norm.add(nz) }
            idx.add(base); idx.add(base + 1); idx.add(base + 2)
          }
          triVerts.clear()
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

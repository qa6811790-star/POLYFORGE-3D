package com.example.engine.universal.importers

import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.ImportValidationEngine.PrimitiveIntBuilder
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader

/**
 * Real ASCII OFF / COFF / NOFF / CNOFF importer with streaming parsing and fan triangulation.
 */
object OffImporter {
  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    BufferedReader(InputStreamReader(ByteArrayInputStream(bytes), Charsets.UTF_8), 32 * 1024).use { reader ->
      fun nextDataLine(): String? {
        while (true) {
          val raw = reader.readLine() ?: return null
          val hash = raw.indexOf('#')
          val clean = (if (hash >= 0) raw.substring(0, hash) else raw).trim()
          if (clean.isNotEmpty()) return clean
        }
      }

      val headerLine = nextDataLine() ?: return IntermediateScene(emptyList(), warnings = listOf("Empty OFF file."))
      val headerParts = ImportValidationEngine.splitWhitespace(headerLine)
      if (headerParts.isEmpty()) return IntermediateScene(emptyList(), warnings = listOf("Empty OFF header."))
      val tag = headerParts[0].uppercase()
      val hasColor = tag.contains("C")
      val hasNormal = tag.contains("N")

      val countsLine = if (headerParts.size >= 3) {
        headerParts.drop(1)
      } else {
        val line = nextDataLine() ?: return IntermediateScene(emptyList(), warnings = listOf("OFF file missing vertex/face counts."))
        ImportValidationEngine.splitWhitespace(line)
      }
      if (countsLine.size < 2) return IntermediateScene(emptyList(), warnings = listOf("Invalid OFF counts line."))
      val vCount = (countsLine[0].toIntOrNull() ?: 0).coerceIn(0, options.maxVerticesPerMesh)
      val fCount = (countsLine[1].toIntOrNull() ?: 0).coerceIn(0, options.maxTotalTriangles)
      if (vCount < 3 || fCount < 1) return IntermediateScene(emptyList(), warnings = listOf("OFF file contains no valid mesh."))

      val pos = FloatArray(vCount * 3)
      val norm = if (hasNormal) FloatArray(vCount * 3) else null
      var colR = 0.0; var colG = 0.0; var colB = 0.0; var colCount = 0

      for (v in 0 until vCount) {
        if ((v and 0x1FFF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
        val line = nextDataLine() ?: break
        val p = ImportValidationEngine.splitWhitespace(line)
        if (p.size < 3) continue
        pos[v * 3] = ImportValidationEngine.parseFiniteFloat(p[0])
        pos[v * 3 + 1] = ImportValidationEngine.parseFiniteFloat(p[1])
        pos[v * 3 + 2] = ImportValidationEngine.parseFiniteFloat(p[2])
        var cursor = 3
        if (hasNormal && p.size >= cursor + 3 && norm != null) {
          norm[v * 3] = ImportValidationEngine.parseFiniteFloat(p[cursor], 0f)
          norm[v * 3 + 1] = ImportValidationEngine.parseFiniteFloat(p[cursor + 1], 1f)
          norm[v * 3 + 2] = ImportValidationEngine.parseFiniteFloat(p[cursor + 2], 0f)
          cursor += 3
        }
        if (hasColor && p.size >= cursor + 3) {
          val rawR = ImportValidationEngine.parseFiniteFloat(p[cursor], 0.75f)
          val rawG = ImportValidationEngine.parseFiniteFloat(p[cursor + 1], 0.75f)
          val rawB = ImportValidationEngine.parseFiniteFloat(p[cursor + 2], 0.75f)
          val div = if (rawR > 1.01f || rawG > 1.01f || rawB > 1.01f) 255f else 1f
          colR += (rawR / div).coerceIn(0f, 1f)
          colG += (rawG / div).coerceIn(0f, 1f)
          colB += (rawB / div).coerceIn(0f, 1f)
          colCount++
        }
      }

      val maxIdxCount = options.maxTotalTriangles.coerceAtLeast(0).toLong() * 3L
      val idx = PrimitiveIntBuilder(minOf(fCount * 3, 262_144))
      for (f in 0 until fCount) {
        if ((f and 0x1FFF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
        if (idx.size.toLong() >= maxIdxCount) break
        val line = nextDataLine() ?: break
        val p = ImportValidationEngine.splitWhitespace(line)
        if (p.isEmpty()) continue
        val n = p[0].toIntOrNull()?.coerceIn(0, 64) ?: 0
        if (n < 3 || p.size < n + 1) continue
        val v0 = p[1].toIntOrNull() ?: -1
        for (k in 1 until n - 1) {
          if (idx.size.toLong() + 3L > maxIdxCount) break
          val v1 = p[k + 1].toIntOrNull() ?: -1
          val v2 = p[k + 2].toIntOrNull() ?: -1
          if (v0 in 0 until vCount && v1 in 0 until vCount && v2 in 0 until vCount) {
            idx.add(v0); idx.add(v1); idx.add(v2)
          }
        }
      }

      val avgColor = if (hasColor && colCount > 0) {
        floatArrayOf(
          (colR / colCount).toFloat(),
          (colG / colCount).toFloat(),
          (colB / colCount).toFloat(),
          1f,
        )
      } else null

      return IntermediateScene(
        meshes = listOf(
          IntermediateMesh(
            name = "OFF_Mesh",
            positions = pos,
            normals = norm,
            indices = idx.toIntArray(),
            hasVertexColors = hasColor,
            averageColor = avgColor,
          )
        ),
      )
    }
  }
}

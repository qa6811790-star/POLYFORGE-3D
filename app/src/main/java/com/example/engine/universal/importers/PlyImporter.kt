package com.example.engine.universal.importers

import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real PLY importer supporting ASCII, Binary Little-Endian, and Binary Big-Endian.
 * Parses positions (x/y/z), normals (nx/ny/nz), UVs (s/t/u/v), vertex colors, and polygon faces.
 */
object PlyImporter {
  private data class PlyProp(val name: String, val type: String, val isList: Boolean = false, val listCountType: String = "")
  private data class PlyElement(val name: String, val count: Int, val props: MutableList<PlyProp> = mutableListOf())

  private fun typeSize(t: String): Int = when (t) {
    "char", "int8", "uchar", "uint8" -> 1
    "short", "int16", "ushort", "uint16" -> 2
    "int", "int32", "uint", "uint32", "float", "float32" -> 4
    "double", "float64" -> 8
    else -> 0
  }

  private fun readBinaryScalar(buf: ByteBuffer, t: String): Double {
    return when (t) {
      "char", "int8" -> buf.get().toDouble()
      "uchar", "uint8" -> (buf.get().toInt() and 0xFF).toDouble()
      "short", "int16" -> buf.short.toDouble()
      "ushort", "uint16" -> (buf.short.toInt() and 0xFFFF).toDouble()
      "int", "int32" -> buf.int.toDouble()
      "uint", "uint32" -> (buf.int.toLong() and 0xFFFFFFFFL).toDouble()
      "float", "float32" -> buf.float.toDouble()
      "double", "float64" -> buf.double
      else -> 0.0
    }
  }

  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    // Locate end_header line in raw bytes
    val headerMarker = "end_header".toByteArray(Charsets.US_ASCII)
    var headerEndPos = -1
    val searchLimit = minOf(bytes.size, 65536)
    outer@ for (i in 0 until searchLimit - headerMarker.size) {
      for (j in headerMarker.indices) {
        if (bytes[i + j] != headerMarker[j]) continue@outer
      }
      headerEndPos = i + headerMarker.size
      // Consume trailing CR/LF
      if (headerEndPos < bytes.size && bytes[headerEndPos] == '\r'.code.toByte()) headerEndPos++
      if (headerEndPos < bytes.size && bytes[headerEndPos] == '\n'.code.toByte()) headerEndPos++
      break
    }
    if (headerEndPos < 0) return IntermediateScene(emptyList(), warnings = listOf("Invalid PLY: missing end_header."))

    val headerText = String(bytes, 0, headerEndPos, Charsets.US_ASCII)
    var format = "ascii"
    val elements = ArrayList<PlyElement>()
    var curElem: PlyElement? = null

    for (raw in headerText.lineSequence()) {
      val line = raw.trim()
      if (line.isEmpty() || line.startsWith("comment") || line.startsWith("obj_info")) continue
      val p = line.split(Regex("\\s+"))
      when (p[0]) {
        "format" -> if (p.size >= 2) format = p[1].lowercase()
        "element" -> if (p.size >= 3) {
          val cnt = p[2].toIntOrNull()?.coerceIn(0, options.maxVerticesPerMesh * 2) ?: 0
          curElem = PlyElement(p[1].lowercase(), cnt).also { elements.add(it) }
        }
        "property" -> if (curElem != null) {
          if (p[1] == "list" && p.size >= 5) {
            curElem.props.add(PlyProp(name = p[4].lowercase(), type = p[3].lowercase(), isList = true, listCountType = p[2].lowercase()))
          } else if (p.size >= 3) {
            curElem.props.add(PlyProp(name = p[2].lowercase(), type = p[1].lowercase()))
          }
        }
      }
    }

    val vertElem = elements.firstOrNull { it.name == "vertex" }
      ?: return IntermediateScene(emptyList(), warnings = listOf("PLY file contains no 'vertex' element."))
    if (vertElem.count <= 0) return IntermediateScene(emptyList(), warnings = listOf("PLY vertex count is 0."))

    val vCount = minOf(vertElem.count, options.maxVerticesPerMesh)
    val pos = FloatArray(vCount * 3)
    val norm = FloatArray(vCount * 3)
    val uv = FloatArray(vCount * 2)
    val idxOut = ArrayList<Int>()
    var hasNormals = false
    var hasUvs = false
    var hasColors = false
    var colR = 0.0; var colG = 0.0; var colB = 0.0; var colCount = 0

    val warnings = mutableListOf<String>()

    fun assignVertProp(v: Int, name: String, value: Double, propType: String) {
      val f = ImportValidationEngine.sanitizeFloat(value.toFloat())
      when (name) {
        "x" -> pos[v * 3] = f
        "y" -> pos[v * 3 + 1] = f
        "z" -> pos[v * 3 + 2] = f
        "nx" -> { norm[v * 3] = f; hasNormals = true }
        "ny" -> { norm[v * 3 + 1] = f; hasNormals = true }
        "nz" -> { norm[v * 3 + 2] = f; hasNormals = true }
        "s", "u", "texture_u" -> { uv[v * 2] = f; hasUvs = true }
        "t", "v", "texture_v" -> { uv[v * 2 + 1] = 1f - f; hasUvs = true }
        "red", "diffuse_red", "r" -> {
          hasColors = true
          colR += if (propType in setOf("uchar", "uint8")) value / 255.0 else value.coerceIn(0.0, 1.0)
          colCount++
        }
        "green", "diffuse_green", "g" -> {
          hasColors = true
          colG += if (propType in setOf("uchar", "uint8")) value / 255.0 else value.coerceIn(0.0, 1.0)
        }
        "blue", "diffuse_blue", "b" -> {
          hasColors = true
          colB += if (propType in setOf("uchar", "uint8")) value / 255.0 else value.coerceIn(0.0, 1.0)
        }
      }
    }

    if (format == "ascii") {
      val body = String(bytes, headerEndPos, bytes.size - headerEndPos, Charsets.UTF_8)
      val lines = body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.iterator()
      for (elem in elements) {
        for (i in 0 until elem.count) {
          if ((i and 0x1FFF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
          if (!lines.hasNext()) break
          val toks = lines.next().split(Regex("\\s+"))
          if (elem.name == "vertex" && i < vCount) {
            for ((pi, prop) in elem.props.withIndex()) {
              if (pi >= toks.size) break
              val v = toks[pi].toDoubleOrNull() ?: 0.0
              assignVertProp(i, prop.name, v, prop.type)
            }
          } else if (elem.name == "face" && toks.isNotEmpty()) {
            val n = toks[0].toIntOrNull()?.coerceIn(0, 64) ?: 0
            if (n >= 3 && toks.size >= n + 1 && idxOut.size < options.maxTotalTriangles * 3) {
              val v0 = toks[1].toIntOrNull() ?: -1
              for (k in 1 until n - 1) {
                val v1 = toks[k + 1].toIntOrNull() ?: -1
                val v2 = toks[k + 2].toIntOrNull() ?: -1
                if (v0 in 0 until vCount && v1 in 0 until vCount && v2 in 0 until vCount) {
                  idxOut.add(v0); idxOut.add(v1); idxOut.add(v2)
                }
              }
            }
          }
        }
      }
    } else if (format == "binary_little_endian" || format == "binary_big_endian") {
      val order = if (format == "binary_little_endian") ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
      val buf = ByteBuffer.wrap(bytes, headerEndPos, bytes.size - headerEndPos).order(order)
      for (elem in elements) {
        for (i in 0 until elem.count) {
          if ((i and 0x1FFF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
          if (elem.name == "vertex") {
            for (prop in elem.props) {
              if (prop.isList) {
                if (buf.remaining() < typeSize(prop.listCountType)) break
                val cnt = readBinaryScalar(buf, prop.listCountType).toInt().coerceIn(0, 4096)
                val skipBytes = cnt * typeSize(prop.type)
                if (skipBytes <= buf.remaining()) buf.position(buf.position() + skipBytes) else break
              } else {
                if (buf.remaining() < typeSize(prop.type)) break
                val v = readBinaryScalar(buf, prop.type)
                if (i < vCount) assignVertProp(i, prop.name, v, prop.type)
              }
            }
          } else if (elem.name == "face") {
            for (prop in elem.props) {
              if (prop.isList) {
                if (buf.remaining() < typeSize(prop.listCountType)) break
                val cnt = readBinaryScalar(buf, prop.listCountType).toInt().coerceIn(0, 256)
                val isFaceIndices = prop.name == "vertex_indices" || prop.name == "vertex_index"
                val face = if (isFaceIndices) IntArray(cnt) else null
                for (k in 0 until cnt) {
                  if (buf.remaining() < typeSize(prop.type)) break
                  val v = readBinaryScalar(buf, prop.type).toInt()
                  if (face != null) face[k] = v
                }
                if (face != null && cnt >= 3 && idxOut.size < options.maxTotalTriangles * 3) {
                  val v0 = face[0]
                  for (k in 1 until cnt - 1) {
                    val v1 = face[k]
                    val v2 = face[k + 1]
                    if (v0 in 0 until vCount && v1 in 0 until vCount && v2 in 0 until vCount) {
                      idxOut.add(v0); idxOut.add(v1); idxOut.add(v2)
                    }
                  }
                }
              } else {
                val sz = typeSize(prop.type)
                if (sz <= buf.remaining()) buf.position(buf.position() + sz) else break
              }
            }
          } else {
            for (prop in elem.props) {
              if (prop.isList) {
                if (buf.remaining() < typeSize(prop.listCountType)) break
                val cnt = readBinaryScalar(buf, prop.listCountType).toInt().coerceIn(0, 4096)
                val skip = cnt * typeSize(prop.type)
                if (skip <= buf.remaining()) buf.position(buf.position() + skip) else break
              } else {
                val sz = typeSize(prop.type)
                if (sz <= buf.remaining()) buf.position(buf.position() + sz) else break
              }
            }
          }
        }
      }
    } else {
      warnings.add("Unsupported PLY encoding '$format'.")
      return IntermediateScene(emptyList(), warnings = warnings)
    }

    if (idxOut.size < 3) {
      return IntermediateScene(
        emptyList(),
        warnings = listOf("PLY contains $vCount points but no polygon faces. Point-cloud-only rendering requires meshing in CloudCompare/MeshLab first."),
      )
    }

    val avgColor = if (hasColors && colCount > 0) {
      floatArrayOf(
        (colR / colCount).toFloat().coerceIn(0f, 1f),
        (colG / colCount).toFloat().coerceIn(0f, 1f),
        (colB / colCount).toFloat().coerceIn(0f, 1f),
        1f,
      )
    } else null

    return IntermediateScene(
      meshes = listOf(
        IntermediateMesh(
          name = "PLY_Mesh",
          positions = pos,
          normals = if (hasNormals) norm else null,
          uvs = if (hasUvs) uv else null,
          indices = idxOut.toIntArray(),
          hasVertexColors = hasColors,
          averageColor = avgColor,
        )
      ),
      warnings = warnings,
    )
  }
}

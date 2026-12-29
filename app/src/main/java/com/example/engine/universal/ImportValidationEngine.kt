package com.example.engine.universal

import android.util.Xml
import com.example.engine.gltf.GltfLoader
import com.example.engine.math.Vec3
import kotlinx.coroutines.CancellationException
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlin.math.sqrt

object ImportValidationEngine {
  const val MAX_ZIP_ENTRY_BYTES = 40L * 1024L * 1024L
  const val MAX_ZIP_ENTRIES = 256
  const val MAX_FACES_PER_MESH = 1_500_000

  fun readStreamBounded(
    stream: InputStream,
    maxBytes: Long,
    expectedTotalBytes: Long = -1L,
    isCancelled: () -> Boolean = { false },
    onBytesRead: ((read: Long, total: Long) -> Unit)? = null,
  ): ByteArray = GltfLoader.readStreamBounded(
    stream = stream,
    maxBytes = maxBytes,
    expectedTotalBytes = expectedTotalBytes,
    isCancelled = isCancelled,
    onBytesRead = onBytesRead,
  )

  fun createSafeXmlPullParser(): XmlPullParser {
    val parser = Xml.newPullParser()
    runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false) }
    runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
    runCatching { parser.setFeature("http://xml.org/sax/features/external-general-entities", false) }
    runCatching { parser.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    return parser
  }

  fun readZipEntryBounded(zis: ZipInputStream, maxEntryBytes: Long = MAX_ZIP_ENTRY_BYTES, isCancelled: () -> Boolean = { false }): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0L
    while (true) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      val n = zis.read(buf)
      if (n < 0) break
      if (n == 0) continue
      total += n.toLong()
      if (total > maxEntryBytes) {
        throw IllegalArgumentException("Archive entry exceeds safety limit (${GltfLoader.formatMb(maxEntryBytes)}).")
      }
      out.write(buf, 0, n)
    }
    return out.toByteArray()
  }

  fun sanitizeFloat(v: Float, fallback: Float = 0f): Float = if (v.isFinite()) v else fallback

  fun parseFiniteFloat(token: String, fallback: Float = 0f): Float =
    token.toFloatOrNull()?.takeIf { it.isFinite() } ?: fallback

  fun parseFloatList(raw: String, maxCount: Int = 6_000_000): FloatArray {
    if (maxCount <= 0 || raw.isEmpty()) return FloatArray(0)
    val builder = PrimitiveFloatBuilder(minOf(maxCount, maxOf(16, raw.length / 8)))
    var i = 0
    val n = raw.length
    while (i < n && builder.size < maxCount) {
      while (i < n && (raw[i].isWhitespace() || raw[i] == ',')) i++
      val start = i
      while (i < n && !raw[i].isWhitespace() && raw[i] != ',') i++
      if (i > start) {
        builder.add(parseFiniteFloat(raw.substring(start, i)))
      }
    }
    return builder.toFloatArray()
  }

  fun parseIntList(raw: String, maxCount: Int = 6_000_000): IntArray {
    if (maxCount <= 0 || raw.isEmpty()) return IntArray(0)
    val builder = PrimitiveIntBuilder(minOf(maxCount, maxOf(16, raw.length / 4)))
    var i = 0
    val n = raw.length
    while (i < n && builder.size < maxCount) {
      while (i < n && (raw[i].isWhitespace() || raw[i] == ',')) i++
      val start = i
      while (i < n && !raw[i].isWhitespace() && raw[i] != ',') i++
      if (i > start) {
        builder.add(raw.substring(start, i).toIntOrNull() ?: 0)
      }
    }
    return builder.toIntArray()
  }

  /** Fast, allocation-friendly whitespace tokenizer (never compiles a Regex per line). */
  fun splitWhitespace(raw: String): List<String> {
    if (raw.isEmpty()) return emptyList()
    val out = ArrayList<String>(8)
    var i = 0
    val n = raw.length
    while (i < n) {
      while (i < n && raw[i].isWhitespace()) i++
      val start = i
      while (i < n && !raw[i].isWhitespace()) i++
      if (i > start) out.add(raw.substring(start, i))
    }
    return out
  }

  fun tokenizeWhitespace(raw: String): List<String> {
    val out = ArrayList<String>()
    var i = 0
    val n = raw.length
    while (i < n) {
      while (i < n && (raw[i].isWhitespace() || raw[i] == ',')) i++
      val start = i
      while (i < n && !raw[i].isWhitespace() && raw[i] != ',') i++
      if (i > start) out.add(raw.substring(start, i))
    }
    return out
  }

  /** Compact primitive float accumulator avoiding boxed ArrayList<Float> overhead (5x–6x less RAM). */
  class PrimitiveFloatBuilder(initialCapacity: Int = 256) {
    private var data = FloatArray(initialCapacity.coerceAtLeast(16))
    var size: Int = 0
      private set

    fun add(v: Float) {
      ensureCapacity(size + 1)
      data[size++] = v
    }

    fun get(index: Int): Float = data[index]

    fun clear() {
      size = 0
    }

    private fun ensureCapacity(minCap: Int) {
      if (minCap <= data.size) return
      val grown = maxOf(minCap, data.size + (data.size ushr 1).coerceAtLeast(16))
      data = data.copyOf(grown)
    }

    fun toFloatArray(): FloatArray = data.copyOf(size)
  }

  /** Compact primitive int accumulator avoiding boxed ArrayList<Int> overhead. */
  class PrimitiveIntBuilder(initialCapacity: Int = 256) {
    private var data = IntArray(initialCapacity.coerceAtLeast(16))
    var size: Int = 0
      private set

    fun add(v: Int) {
      ensureCapacity(size + 1)
      data[size++] = v
    }

    fun get(index: Int): Int = data[index]

    fun clear() {
      size = 0
    }

    private fun ensureCapacity(minCap: Int) {
      if (minCap <= data.size) return
      val grown = maxOf(minCap, data.size + (data.size ushr 1).coerceAtLeast(16))
      data = data.copyOf(grown)
    }

    fun toIntArray(): IntArray = data.copyOf(size)
  }

  fun computeSmoothNormals(positions: FloatArray, indices: IntArray): FloatArray {
    val vCount = positions.size / 3
    val normals = FloatArray(vCount * 3)
    var i = 0
    while (i + 2 < indices.size) {
      val a = indices[i]
      val b = indices[i + 1]
      val c = indices[i + 2]
      if (a in 0 until vCount && b in 0 until vCount && c in 0 until vCount) {
        val ax = positions[a * 3]; val ay = positions[a * 3 + 1]; val az = positions[a * 3 + 2]
        val bx = positions[b * 3]; val by = positions[b * 3 + 1]; val bz = positions[b * 3 + 2]
        val cx = positions[c * 3]; val cy = positions[c * 3 + 1]; val cz = positions[c * 3 + 2]
        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        val nx = uy * vz - uz * vy
        val ny = uz * vx - ux * vz
        val nz = ux * vy - uy * vx
        if (nx.isFinite() && ny.isFinite() && nz.isFinite()) {
          normals[a * 3] += nx; normals[a * 3 + 1] += ny; normals[a * 3 + 2] += nz
          normals[b * 3] += nx; normals[b * 3 + 1] += ny; normals[b * 3 + 2] += nz
          normals[c * 3] += nx; normals[c * 3 + 1] += ny; normals[c * 3 + 2] += nz
        }
      }
      i += 3
    }
    for (v in 0 until vCount) {
      val b3 = v * 3
      val x = normals[b3]; val y = normals[b3 + 1]; val z = normals[b3 + 2]
      val len = sqrt(x * x + y * y + z * z)
      if (len > 1e-6f && len.isFinite()) {
        normals[b3] = x / len
        normals[b3 + 1] = y / len
        normals[b3 + 2] = z / len
      } else {
        normals[b3] = 0f; normals[b3 + 1] = 1f; normals[b3 + 2] = 0f
      }
    }
    return normals
  }

  fun validateMesh(
    positions: FloatArray,
    indices: IntArray,
    normals: FloatArray?,
    uvs: FloatArray?,
    options: ImportOptions,
  ): Boolean {
    if (positions.size < 9 || positions.size % 3 != 0) return false
    val vCount = positions.size / 3
    if (vCount > options.maxVerticesPerMesh) return false
    if (indices.size < 3 || indices.size % 3 != 0) return false
    if (indices.size / 3 > options.maxTotalTriangles) return false
    for (p in positions) {
      if (!p.isFinite()) return false
    }
    for (idx in indices) {
      if (idx < 0 || idx >= vCount) return false
    }
    if (normals != null) {
      if (normals.size != positions.size) return false
      for (n in normals) {
        if (!n.isFinite()) return false
      }
    }
    if (uvs != null) {
      if (uvs.size.toLong() != vCount.toLong() * 2L) return false
      for (u in uvs) {
        if (!u.isFinite()) return false
      }
    }
    return true
  }

  fun sanitizeVec3(v: Vec3): Vec3 = Vec3(sanitizeFloat(v.x), sanitizeFloat(v.y), sanitizeFloat(v.z))
}

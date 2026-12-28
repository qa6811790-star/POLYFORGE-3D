package com.example.engine.universal.importers

import com.example.engine.universal.ImportOptions
import com.example.engine.universal.IntermediateMaterial
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real MagicaVoxel binary (.vox) importer with hidden-face culled voxel meshing
 * and RGBA palette material conversion.
 */
object VoxImporter {
  private const val VOX_MAGIC = 0x20584F56 // "VOX "

  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    if (bytes.size < 20) return IntermediateScene(emptyList(), warnings = listOf("Invalid VOX file (too short)."))
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    if (buf.int != VOX_MAGIC) return IntermediateScene(emptyList(), warnings = listOf("Invalid VOX magic header."))
    buf.int // version (usually 150)

    var sizeX = 0; var sizeY = 0; var sizeZ = 0
    val voxels = ArrayList<IntArray>() // [x, y, z, colorIndex(1..255)]
    val palette = IntArray(256) { idx ->
      val v = (idx * 255) / 255
      (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    var hasCustomPalette = false

    fun readChunks(limit: Int) {
      while (buf.position() + 12 <= limit) {
        if (isCancelled()) throw CancellationException("Import cancelled")
        val idBytes = ByteArray(4)
        buf.get(idBytes)
        val id = String(idBytes, Charsets.US_ASCII)
        val contentSize = buf.int
        val childSize = buf.int
        if (contentSize < 0 || childSize < 0 || buf.position().toLong() + contentSize + childSize > limit.toLong()) break
        val contentStart = buf.position()
        when (id) {
          "SIZE" -> if (contentSize >= 12) {
            sizeX = buf.int.coerceIn(0, 512)
            sizeY = buf.int.coerceIn(0, 512)
            sizeZ = buf.int.coerceIn(0, 512)
          }
          "XYZI" -> if (contentSize >= 4) {
            val count = buf.int.coerceIn(0, minOf(250_000, (contentSize - 4) / 4))
            for (i in 0 until count) {
              val x = buf.get().toInt() and 0xFF
              val y = buf.get().toInt() and 0xFF
              val z = buf.get().toInt() and 0xFF
              val ci = buf.get().toInt() and 0xFF
              voxels.add(intArrayOf(x, y, z, ci))
            }
          }
          "RGBA" -> if (contentSize >= 1024) {
            hasCustomPalette = true
            for (i in 1..255) {
              val r = buf.get().toInt() and 0xFF
              val g = buf.get().toInt() and 0xFF
              val b = buf.get().toInt() and 0xFF
              val a = buf.get().toInt() and 0xFF
              palette[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
          }
        }
        buf.position(contentStart + contentSize)
        if (childSize > 0) readChunks(buf.position() + childSize)
      }
    }

    readChunks(bytes.size)
    if (voxels.isEmpty()) return IntermediateScene(emptyList(), warnings = listOf("VOX file contains no voxel data (XYZI chunk empty)."))

    // Build occupied lookup set (convert Z-up MagicaVoxel -> Y-up POLYFORGE)
    fun packKey(x: Int, y: Int, z: Int): Long = ((x.toLong() and 0x3FFL) shl 20) or ((y.toLong() and 0x3FFL) shl 10) or (z.toLong() and 0x3FFL)
    val occupied = HashSet<Long>(voxels.size * 2)
    for (v in voxels) occupied.add(packKey(v[0], v[2], v[1]))

    // Group emitted exposed faces by colorIndex (capped to keep material count compact)
    class ColorBucket(val ci: Int) {
      val pos = ArrayList<Float>()
      val norm = ArrayList<Float>()
      val idx = ArrayList<Int>()
    }
    val buckets = LinkedHashMap<Int, ColorBucket>()
    val scale = 0.1f
    val halfX = sizeX * 0.5f * scale
    val halfZ = sizeY * 0.5f * scale

    // 6 neighbor face definitions in Y-up space
    val dirs = arrayOf(
      intArrayOf(1, 0, 0), intArrayOf(-1, 0, 0),
      intArrayOf(0, 1, 0), intArrayOf(0, -1, 0),
      intArrayOf(0, 0, 1), intArrayOf(0, 0, -1),
    )
    val faceQuads = arrayOf(
      floatArrayOf(1f, 0f, 1f, 1f, 0f, 0f, 1f, 1f, 0f, 1f, 1f, 1f), // +X
      floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f, 0f), // -X
      floatArrayOf(0f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 0f, 0f, 1f, 0f), // +Y
      floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 1f), // -Y
      floatArrayOf(0f, 0f, 1f, 1f, 0f, 1f, 1f, 1f, 1f, 0f, 1f, 1f), // +Z
      floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 0f), // -Z
    )

    var totalEmittedVerts = 0
    for (vox in voxels) {
      val vx = vox[0]; val vy = vox[2]; val vz = vox[1]
      val ci = vox[3].coerceIn(1, 255)
      if (totalEmittedVerts + 24 > options.maxTotalVertices) break
      val bucket = buckets.getOrPut(ci) { ColorBucket(ci) }
      for (f in 0 until 6) {
        val d = dirs[f]
        if (occupied.contains(packKey(vx + d[0], vy + d[1], vz + d[2]))) continue
        val base = bucket.pos.size / 3
        val q = faceQuads[f]
        for (c in 0 until 4) {
          bucket.pos.add((vx + q[c * 3]) * scale - halfX)
          bucket.pos.add((vy + q[c * 3 + 1]) * scale)
          bucket.pos.add((vz + q[c * 3 + 2]) * scale - halfZ)
          bucket.norm.add(d[0].toFloat())
          bucket.norm.add(d[1].toFloat())
          bucket.norm.add(d[2].toFloat())
        }
        bucket.idx.add(base); bucket.idx.add(base + 1); bucket.idx.add(base + 2)
        bucket.idx.add(base); bucket.idx.add(base + 2); bucket.idx.add(base + 3)
        totalEmittedVerts += 4
      }
    }

    val materials = LinkedHashMap<String, IntermediateMaterial>()
    val meshes = ArrayList<IntermediateMesh>()
    for ((ci, b) in buckets) {
      if (b.idx.isEmpty()) continue
      val rgba = if (hasCustomPalette) palette[ci] else defaultPaletteColor(ci)
      val r = ((rgba shr 16) and 0xFF) / 255f
      val g = ((rgba shr 8) and 0xFF) / 255f
      val bl = (rgba and 0xFF) / 255f
      val matKey = "vox_mat_$ci"
      materials[matKey] = IntermediateMaterial(
        key = matKey,
        name = "Voxel_$ci",
        baseColor = floatArrayOf(r, g, bl, 1f),
        metallic = 0.05f,
        roughness = 0.72f,
      )
      meshes.add(
        IntermediateMesh(
          name = "VoxelLayer_$ci",
          positions = b.pos.toFloatArray(),
          normals = b.norm.toFloatArray(),
          indices = b.idx.toIntArray(),
          materialKey = matKey,
        )
      )
    }

    return IntermediateScene(
      meshes = meshes,
      materials = materials,
      warnings = listOf("Imported ${voxels.size} voxels with hidden-face culled meshing (0.1 m/voxel scale)."),
    )
  }

  private fun defaultPaletteColor(index: Int): Int {
    val hue = ((index * 37) % 360).toFloat()
    return android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.9f))
  }
}

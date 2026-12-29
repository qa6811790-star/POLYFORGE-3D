package com.example.engine.modeling

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class UvProjectionKind(val label: String) {
  SMART("Smart UV"),
  PLANAR("Planar"),
  CUBE("Cube"),
  CYLINDER("Cylinder"),
  SPHERE("Sphere"),
}

data class UvMapSet(
  val activeMap: String = "UVMap",
  val maps: Map<String, FloatArray> = emptyMap(),
) {
  fun createMap(name: String, initialUvs: FloatArray): UvMapSet {
    val clean = name.trim().ifEmpty { "UVMap_${maps.size + 1}" }.take(24)
    val nextName = if (clean in maps) "${clean}_${maps.size + 1}" else clean
    return copy(activeMap = nextName, maps = maps + (nextName to initialUvs.copyOf()))
  }

  fun renameMap(oldName: String, newName: String): UvMapSet {
    val data = maps[oldName] ?: return this
    val clean = newName.trim().ifEmpty { return this }.take(24)
    if (clean == oldName || clean in maps) return this
    val next = LinkedHashMap(maps)
    next.remove(oldName)
    next[clean] = data
    return copy(activeMap = if (activeMap == oldName) clean else activeMap, maps = next)
  }

  fun deleteMap(name: String): UvMapSet {
    if (maps.size <= 1 || name !in maps) return this
    val next = LinkedHashMap(maps)
    next.remove(name)
    val nextActive = if (activeMap == name) next.keys.first() else activeMap
    return copy(activeMap = nextActive, maps = next)
  }
}

/**
 * Step 32: Professional UV Editor Engine with Smart UV Project, Planar/Cube/Cylinder/Sphere
 * projections, Island selection, Pin/Unpin, Stitch, Shelf Packing with margin, Overlap detection,
 * Checker texture preview, and strict finiteness/bounds safety guards.
 */
object UvEditorEngine {
  private const val MIN_UV = -4f
  private const val MAX_UV = 5f
  private const val MAX_OVERLAP_CHECK_TRIS = 2_500

  fun projectUvs(prim: MeshPrimitive, kind: UvProjectionKind, margin: Float = 0.02f): FloatArray {
    val vCount = prim.vertexCount
    if (vCount == 0 || prim.positions.size < vCount * 3) return FloatArray(0)
    return when (kind) {
      UvProjectionKind.PLANAR -> projectPlanar(prim)
      UvProjectionKind.CUBE -> projectCube(prim)
      UvProjectionKind.CYLINDER -> projectCylinder(prim)
      UvProjectionKind.SPHERE -> projectSphere(prim)
      UvProjectionKind.SMART -> smartUvProject(prim, margin)
    }.also { sanitizeUvs(it) }
  }

  private fun projectPlanar(prim: MeshPrimitive): FloatArray {
    val vCount = prim.vertexCount
    val b = prim.bounds
    val minX = if (b.isValid) b.min.x else -1f
    val minZ = if (b.isValid) b.min.z else -1f
    val spanX = (if (b.isValid) b.size.x else 1f).coerceAtLeast(1e-4f)
    val spanZ = (if (b.isValid) b.size.z else 1f).coerceAtLeast(1e-4f)
    val out = FloatArray(vCount * 2)
    for (i in 0 until vCount) {
      out[i * 2] = ((prim.positions[i * 3] - minX) / spanX).coerceIn(0f, 1f)
      out[i * 2 + 1] = ((prim.positions[i * 3 + 2] - minZ) / spanZ).coerceIn(0f, 1f)
    }
    return out
  }

  private fun projectCube(prim: MeshPrimitive): FloatArray {
    val vCount = prim.vertexCount
    val b = prim.bounds
    val minP = if (b.isValid) b.min else Vec3(-1f, -1f, -1f)
    val span = if (b.isValid) Vec3(
      b.size.x.coerceAtLeast(1e-4f),
      b.size.y.coerceAtLeast(1e-4f),
      b.size.z.coerceAtLeast(1e-4f),
    ) else Vec3.ONE
    val out = FloatArray(vCount * 2)
    for (i in 0 until vCount) {
      val pb = i * 3
      val nx = abs(prim.normals.getOrElse(pb) { 0f })
      val ny = abs(prim.normals.getOrElse(pb + 1) { 1f })
      val nz = abs(prim.normals.getOrElse(pb + 2) { 0f })
      val x = (prim.positions[pb] - minP.x) / span.x
      val y = (prim.positions[pb + 1] - minP.y) / span.y
      val z = (prim.positions[pb + 2] - minP.z) / span.z
      val (u, v) = when {
        nx >= ny && nx >= nz -> z to y
        ny >= nx && ny >= nz -> x to z
        else -> x to y
      }
      out[i * 2] = u.coerceIn(0f, 1f)
      out[i * 2 + 1] = v.coerceIn(0f, 1f)
    }
    return out
  }

  private fun projectCylinder(prim: MeshPrimitive): FloatArray {
    val vCount = prim.vertexCount
    val b = prim.bounds
    val cx = if (b.isValid) b.center.x else 0f
    val cz = if (b.isValid) b.center.z else 0f
    val minY = if (b.isValid) b.min.y else -1f
    val spanY = (if (b.isValid) b.size.y else 1f).coerceAtLeast(1e-4f)
    val out = FloatArray(vCount * 2)
    for (i in 0 until vCount) {
      val dx = prim.positions[i * 3] - cx
      val dy = prim.positions[i * 3 + 1] - minY
      val dz = prim.positions[i * 3 + 2] - cz
      val u = (atan2(dz.toDouble(), dx.toDouble()) / (2.0 * PI) + 0.5).toFloat()
      val v = (dy / spanY).coerceIn(0f, 1f)
      out[i * 2] = u.coerceIn(0f, 1f)
      out[i * 2 + 1] = v
    }
    return out
  }

  private fun projectSphere(prim: MeshPrimitive): FloatArray {
    val vCount = prim.vertexCount
    val center = if (prim.bounds.isValid) prim.bounds.center else Vec3.ZERO
    val out = FloatArray(vCount * 2)
    for (i in 0 until vCount) {
      val dx = prim.positions[i * 3] - center.x
      val dy = prim.positions[i * 3 + 1] - center.y
      val dz = prim.positions[i * 3 + 2] - center.z
      val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
      val u = (atan2(dz.toDouble(), dx.toDouble()) / (2.0 * PI) + 0.5).toFloat()
      val v = (kotlin.math.acos((dy / len).coerceIn(-1f, 1f)) / PI).toFloat()
      out[i * 2] = u.coerceIn(0f, 1f)
      out[i * 2 + 1] = v.coerceIn(0f, 1f)
    }
    return out
  }

  /**
   * Smart UV Project: groups vertices into 6 dominant-normal directional charts (+X/-X/+Y/-Y/+Z/-Z)
   * and packs them cleanly into a 3x2 atlas with configurable margin.
   */
  fun smartUvProject(prim: MeshPrimitive, margin: Float = 0.025f): FloatArray {
    val vCount = prim.vertexCount
    val b = prim.bounds
    if (!b.isValid || vCount == 0) return FloatArray(vCount * 2)
    val safeMargin = margin.coerceIn(0.0f, 0.1f)
    val minP = b.min
    val span = Vec3(b.size.x.coerceAtLeast(1e-4f), b.size.y.coerceAtLeast(1e-4f), b.size.z.coerceAtLeast(1e-4f))

    val cellW = (1f - safeMargin * 4f) / 3f
    val cellH = (1f - safeMargin * 3f) / 2f
    val out = FloatArray(vCount * 2)

    for (i in 0 until vCount) {
      val pb = i * 3
      val nx = prim.normals.getOrElse(pb) { 0f }
      val ny = prim.normals.getOrElse(pb + 1) { 1f }
      val nz = prim.normals.getOrElse(pb + 2) { 0f }
      val ax = abs(nx); val ay = abs(ny); val az = abs(nz)

      val px = ((prim.positions[pb] - minP.x) / span.x).coerceIn(0f, 1f)
      val py = ((prim.positions[pb + 1] - minP.y) / span.y).coerceIn(0f, 1f)
      val pz = ((prim.positions[pb + 2] - minP.z) / span.z).coerceIn(0f, 1f)

      val (slot, lu, lv) = when {
        ax >= ay && ax >= az -> if (nx >= 0f) Triple(0, pz, py) else Triple(1, 1f - pz, py)
        ay >= ax && ay >= az -> if (ny >= 0f) Triple(2, px, pz) else Triple(3, px, 1f - pz)
        else -> if (nz >= 0f) Triple(4, px, py) else Triple(5, 1f - px, py)
      }
      val col = slot % 3
      val row = slot / 3
      val baseU = safeMargin + col * (cellW + safeMargin)
      val baseV = safeMargin + row * (cellH + safeMargin)
      out[i * 2] = baseU + lu * cellW
      out[i * 2 + 1] = baseV + lv * cellH
    }
    return out
  }

  /**
   * Finds all vertex indices connected to `seedVertex` via shared triangle indices & UV coordinates.
   */
  fun selectUvIsland(prim: MeshPrimitive, seedVertex: Int): Set<Int> {
    val vCount = prim.vertexCount
    if (seedVertex !in 0 until vCount) return emptySet()
    val adj = AdvancedModelingOps.buildVertexAdjacency(prim.indices, vCount)
    val visited = linkedSetOf(seedVertex)
    val queue = ArrayDeque<Int>()
    queue.add(seedVertex)
    while (queue.isNotEmpty() && visited.size < vCount) {
      val u = queue.removeFirst()
      for (v in adj[u]) {
        if (visited.add(v)) queue.add(v)
      }
    }
    return visited
  }

  /**
   * Transforms selected UV vertices around their centroid while keeping pinned vertices fixed.
   */
  fun transformUvs(
    uvs: FloatArray,
    selected: Set<Int>,
    pinned: Set<Int>,
    translateU: Float = 0f,
    translateV: Float = 0f,
    rotateDeg: Float = 0f,
    scale: Float = 1f,
  ): FloatArray {
    val vCount = uvs.size / 2
    if (vCount == 0) return uvs
    val out = uvs.copyOf()
    val active = (if (selected.isEmpty()) (0 until vCount).toList() else selected.filter { it in 0 until vCount })
      .filter { it !in pinned }
    if (active.isEmpty()) return out

    var cu = 0f; var cv = 0f
    for (vi in active) {
      cu += out[vi * 2]
      cv += out[vi * 2 + 1]
    }
    cu /= active.size.toFloat()
    cv /= active.size.toFloat()

    val rad = Math.toRadians(rotateDeg.toDouble())
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    val k = scale.coerceIn(0.1f, 5f)

    for (vi in active) {
      val du = (out[vi * 2] - cu) * k
      val dv = (out[vi * 2 + 1] - cv) * k
      val ru = du * c - dv * s + cu + translateU
      val rv = du * s + dv * c + cv + translateV
      out[vi * 2] = if (ru.isFinite()) ru.coerceIn(MIN_UV, MAX_UV) else 0f
      out[vi * 2 + 1] = if (rv.isFinite()) rv.coerceIn(MIN_UV, MAX_UV) else 0f
    }
    return out
  }

  /**
   * Stitches nearby UV seam vertices within `threshold` to their shared midpoint.
   */
  fun stitchUvs(uvs: FloatArray, selected: Set<Int>, threshold: Float = 0.08f): Pair<FloatArray, Int> {
    val vCount = uvs.size / 2
    if (vCount < 2) return uvs to 0
    val out = uvs.copyOf()
    val targets = if (selected.isEmpty()) (0 until vCount).toList() else selected.filter { it in 0 until vCount }
    val inv = 1f / threshold.coerceIn(0.005f, 0.35f)
    val buckets = HashMap<Long, MutableList<Int>>()
    for (vi in targets) {
      val u = out[vi * 2]; val v = out[vi * 2 + 1]
      if (!u.isFinite() || !v.isFinite()) continue
      val key = ((u * inv).roundToInt().toLong() shl 32) xor ((v * inv).roundToInt().toLong() and 0xFFFFFFFFL)
      buckets.getOrPut(key) { mutableListOf() }.add(vi)
    }
    var stitched = 0
    for (group in buckets.values) {
      if (group.size < 2) continue
      var su = 0f; var sv = 0f
      for (vi in group) { su += out[vi * 2]; sv += out[vi * 2 + 1] }
      su /= group.size.toFloat(); sv /= group.size.toFloat()
      for (vi in group) {
        out[vi * 2] = su
        out[vi * 2 + 1] = sv
      }
      stitched += group.size
    }
    return out to stitched
  }

  /**
   * Shelf-packs connected UV islands into [0,1]x[0,1] with configurable padding margin.
   */
  fun packUvIslands(prim: MeshPrimitive, uvs: FloatArray, margin: Float = 0.02f): FloatArray {
    val vCount = prim.vertexCount
    if (vCount == 0 || uvs.size < vCount * 2) return uvs
    val out = uvs.copyOf()
    val islands = findAllIslands(prim)
    if (islands.isEmpty()) return out

    val pad = margin.coerceIn(0.0f, 0.08f)
    val cols = ceil(sqrt(islands.size.toDouble())).toInt().coerceAtLeast(1)
    val rows = ceil(islands.size.toDouble() / cols).toInt().coerceAtLeast(1)
    val cellW = ((1f - pad * (cols + 1)) / cols).coerceAtLeast(0.05f)
    val cellH = ((1f - pad * (rows + 1)) / rows).coerceAtLeast(0.05f)

    islands.forEachIndexed { idx, island ->
      var minU = Float.POSITIVE_INFINITY; var maxU = Float.NEGATIVE_INFINITY
      var minV = Float.POSITIVE_INFINITY; var maxV = Float.NEGATIVE_INFINITY
      for (vi in island) {
        val u = out[vi * 2]; val v = out[vi * 2 + 1]
        if (!u.isFinite() || !v.isFinite()) continue
        minU = min(minU, u); maxU = max(maxU, u)
        minV = min(minV, v); maxV = max(maxV, v)
      }
      val spanU = (maxU - minU).coerceAtLeast(1e-4f)
      val spanV = (maxV - minV).coerceAtLeast(1e-4f)
      val col = idx % cols
      val row = idx / cols
      val ox = pad + col * (cellW + pad)
      val oy = pad + row * (cellH + pad)
      for (vi in island) {
        val nu = ((out[vi * 2] - minU) / spanU).coerceIn(0f, 1f)
        val nv = ((out[vi * 2 + 1] - minV) / spanV).coerceIn(0f, 1f)
        out[vi * 2] = (ox + nu * cellW).coerceIn(0f, 1f)
        out[vi * 2 + 1] = (oy + nv * cellH).coerceIn(0f, 1f)
      }
    }
    return out
  }

  /**
   * Detects overlapping UV triangles using grid-bucketed centroid & bounding-box overlap checks.
   * Capped at MAX_OVERLAP_CHECK_TRIS to keep UI interactive on Android phones.
   */
  fun detectUvOverlaps(prim: MeshPrimitive, uvs: FloatArray): Set<Int> {
    val vCount = prim.vertexCount
    val triCount = minOf(prim.triangleCount, MAX_OVERLAP_CHECK_TRIS)
    if (vCount == 0 || triCount < 2 || uvs.size < vCount * 2) return emptySet()

    class TriBox(val tri: Int, val minU: Float, val minV: Float, val maxU: Float, val maxV: Float, val cu: Float, val cv: Float)
    val boxes = ArrayList<TriBox>(triCount)
    for (t in 0 until triCount) {
      val a = prim.indices[t * 3]; val b = prim.indices[t * 3 + 1]; val c = prim.indices[t * 3 + 2]
      if (a !in 0 until vCount || b !in 0 until vCount || c !in 0 until vCount) continue
      val u0 = uvs[a * 2]; val v0 = uvs[a * 2 + 1]
      val u1 = uvs[b * 2]; val v1 = uvs[b * 2 + 1]
      val u2 = uvs[c * 2]; val v2 = uvs[c * 2 + 1]
      if (!u0.isFinite() || !v0.isFinite() || !u1.isFinite() || !v1.isFinite() || !u2.isFinite() || !v2.isFinite()) continue
      boxes.add(
        TriBox(
          t,
          minOf(u0, u1, u2), minOf(v0, v1, v2),
          maxOf(u0, u1, u2), maxOf(v0, v1, v2),
          (u0 + u1 + u2) / 3f, (v0 + v1 + v2) / 3f,
        )
      )
    }

    val overlaps = linkedSetOf<Int>()
    val grid = HashMap<Long, MutableList<TriBox>>()
    for (box in boxes) {
      val gx = floor((box.cu * 10f).toDouble()).toLong()
      val gy = floor((box.cv * 10f).toDouble()).toLong()
      val bucket = grid.getOrPut((gx shl 32) xor (gy and 0xFFFFFFFFL)) { mutableListOf() }
      for (other in bucket) {
        val du = abs(box.cu - other.cu)
        val dv = abs(box.cv - other.cv)
        val overlapsBox = box.minU < other.maxU && box.maxU > other.minU && box.minV < other.maxV && box.maxV > other.minV
        if (overlapsBox && du < 0.025f && dv < 0.025f) {
          overlaps.add(box.tri)
          overlaps.add(other.tri)
        }
      }
      bucket.add(box)
    }
    return overlaps
  }

  fun setUvCoordinate(uvs: FloatArray, vertexIndex: Int, u: Float, v: Float): FloatArray {
    if (vertexIndex < 0 || vertexIndex * 2 + 1 >= uvs.size) return uvs
    val out = uvs.copyOf()
    out[vertexIndex * 2] = if (u.isFinite()) u.coerceIn(MIN_UV, MAX_UV) else 0f
    out[vertexIndex * 2 + 1] = if (v.isFinite()) v.coerceIn(MIN_UV, MAX_UV) else 0f
    return out
  }

  fun createCheckerBitmap(size: Int = 256, tiles: Int = 8): Bitmap {
    val safeSize = size.coerceIn(64, 512)
    val safeTiles = tiles.coerceIn(2, 16)
    val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
    val cell = safeSize / safeTiles
    val pixels = IntArray(safeSize * safeSize)
    val light = Color.rgb(185, 192, 204)
    val dark = Color.rgb(58, 63, 72)
    for (y in 0 until safeSize) {
      val ry = y / cell
      for (x in 0 until safeSize) {
        val rx = x / cell
        val isLight = ((rx + ry) and 1) == 0
        pixels[y * safeSize + x] = if (isLight) light else dark
      }
    }
    bmp.setPixels(pixels, 0, safeSize, 0, 0, safeSize, safeSize)
    return bmp
  }

  private fun findAllIslands(prim: MeshPrimitive): List<Set<Int>> {
    val vCount = prim.vertexCount
    val adj = AdvancedModelingOps.buildVertexAdjacency(prim.indices, vCount)
    val seen = BooleanArray(vCount)
    val islands = mutableListOf<Set<Int>>()
    for (start in 0 until vCount) {
      if (seen[start]) continue
      val island = linkedSetOf<Int>()
      val q = ArrayDeque<Int>()
      seen[start] = true
      q.add(start)
      while (q.isNotEmpty()) {
        val u = q.removeFirst()
        island.add(u)
        for (v in adj[u]) {
          if (!seen[v]) {
            seen[v] = true
            q.add(v)
          }
        }
      }
      islands.add(island)
    }
    return islands
  }

  private fun sanitizeUvs(uvs: FloatArray) {
    for (i in uvs.indices) {
      uvs[i] = if (uvs[i].isFinite()) uvs[i].coerceIn(MIN_UV, MAX_UV) else 0f
    }
  }
}

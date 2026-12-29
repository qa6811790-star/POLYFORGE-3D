package com.example.engine.modeling

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.scene.EdgeKey
import com.example.engine.scene.MeshPrimitive
import com.example.engine.sculpt.SculptEngine
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class TransformPivot(val label: String) {
  MEDIAN("Median"),
  ORIGIN("Origin"),
  CURSOR_3D("3D Cursor"),
  ACTIVE("Active"),
  BOUNDING_BOX("Bounds"),
}

enum class ProportionalFalloff(val label: String) {
  SMOOTH("Smooth"),
  SPHERE("Sphere"),
  LINEAR("Linear"),
  SHARP("Sharp"),
  CONSTANT("Const"),
}

/**
 * Step 31: Advanced Mesh Editing engine — Circle/Lasso/Loop/Ring selection,
 * Proportional & Connected Proportional Editing, Cleanup, Merge by Distance,
 * Normal Recalculation/Flip, Non-Manifold & Sharp Edge queries, and Pivot computation.
 */
object MeshEditingEngine {

  fun selectInCircle(
    screenPoints: List<Pair<Float, Float>>,
    centerX: Float,
    centerY: Float,
    radius: Float,
  ): Set<Int> {
    val r2 = radius * radius
    val out = linkedSetOf<Int>()
    screenPoints.forEachIndexed { idx, (px, py) ->
      val dx = px - centerX
      val dy = py - centerY
      if (dx.isFinite() && dy.isFinite() && dx * dx + dy * dy <= r2) out.add(idx)
    }
    return out
  }

  fun selectInLasso(
    screenPoints: List<Pair<Float, Float>>,
    polygon: List<Pair<Float, Float>>,
  ): Set<Int> {
    if (polygon.size < 3) return emptySet()
    val out = linkedSetOf<Int>()
    screenPoints.forEachIndexed { idx, (px, py) ->
      if (px.isFinite() && py.isFinite() && pointInPolygon(px, py, polygon)) {
        out.add(idx)
      }
    }
    return out
  }

  /**
   * Selects a connected edge loop starting from `startEdge` by following the most collinear edge
   * at each endpoint.
   */
  fun selectEdgeLoop(prim: MeshPrimitive, startEdge: EdgeKey, maxEdges: Int = 256): Set<EdgeKey> {
    val vCount = prim.vertexCount
    if (startEdge.a !in 0 until vCount || startEdge.b !in 0 until vCount) return emptySet()
    val adj = AdvancedModelingOps.buildVertexAdjacency(prim.indices, vCount)
    val result = linkedSetOf(startEdge)

    fun walk(from: Int, to: Int) {
      var prev = from
      var curr = to
      var guard = 0
      while (guard++ < maxEdges) {
        val dir = (readVec3(prim.positions, curr) - readVec3(prim.positions, prev)).normalized()
        if (dir.lengthSq() < 1e-6f) break
        var bestNbr = -1
        var bestDot = 0.25f
        for (nbr in adj[curr]) {
          if (nbr == prev) continue
          val cand = (readVec3(prim.positions, nbr) - readVec3(prim.positions, curr)).normalized()
          val d = dir.dot(cand)
          if (d > bestDot) {
            bestDot = d
            bestNbr = nbr
          }
        }
        if (bestNbr < 0) break
        val edge = EdgeKey.of(curr, bestNbr)
        if (!result.add(edge)) break
        prev = curr
        curr = bestNbr
      }
    }

    walk(startEdge.a, startEdge.b)
    walk(startEdge.b, startEdge.a)
    return result
  }

  /**
   * Selects a ring of parallel/opposite edges across adjacent triangles sharing edges.
   */
  fun selectEdgeRing(prim: MeshPrimitive, startEdge: EdgeKey, maxEdges: Int = 256): Set<EdgeKey> {
    val triCount = prim.triangleCount
    val vCount = prim.vertexCount
    if (triCount == 0 || startEdge.a !in 0 until vCount || startEdge.b !in 0 until vCount) return emptySet()

    val edgeToFaces = HashMap<EdgeKey, MutableList<Int>>(triCount)
    for (f in 0 until triCount) {
      val a = prim.indices[f * 3]
      val b = prim.indices[f * 3 + 1]
      val c = prim.indices[f * 3 + 2]
      edgeToFaces.getOrPut(EdgeKey.of(a, b)) { mutableListOf() }.add(f)
      edgeToFaces.getOrPut(EdgeKey.of(b, c)) { mutableListOf() }.add(f)
      edgeToFaces.getOrPut(EdgeKey.of(c, a)) { mutableListOf() }.add(f)
    }

    val result = linkedSetOf(startEdge)
    val startDir = (readVec3(prim.positions, startEdge.b) - readVec3(prim.positions, startEdge.a)).normalized()
    val queue = ArrayDeque<EdgeKey>()
    queue.add(startEdge)
    val visitedFaces = HashSet<Int>()

    while (queue.isNotEmpty() && result.size < maxEdges) {
      val edge = queue.removeFirst()
      val faces = edgeToFaces[edge] ?: continue
      for (f in faces) {
        if (!visitedFaces.add(f)) continue
        val tri = intArrayOf(prim.indices[f * 3], prim.indices[f * 3 + 1], prim.indices[f * 3 + 2])
        val otherEdges = listOf(EdgeKey.of(tri[0], tri[1]), EdgeKey.of(tri[1], tri[2]), EdgeKey.of(tri[2], tri[0]))
          .filter { it != edge }
        val parallel = otherEdges.maxByOrNull { cand ->
          val d = (readVec3(prim.positions, cand.b) - readVec3(prim.positions, cand.a)).normalized()
          abs(d.dot(startDir))
        }
        if (parallel != null && result.add(parallel)) {
          queue.add(parallel)
        }
      }
    }
    return result
  }

  /**
   * Proportional (Euclidean) & Connected Proportional (geodesic BFS) vertex translation.
   */
  fun proportionalTranslate(
    prim: MeshPrimitive,
    selectedVertices: Set<Int>,
    delta: Vec3,
    radius: Float,
    falloff: ProportionalFalloff = ProportionalFalloff.SMOOTH,
    connectedOnly: Boolean = false,
  ): MeshPrimitive {
    val vCount = prim.vertexCount
    if (vCount == 0 || selectedVertices.isEmpty() || !delta.x.isFinite() || !delta.y.isFinite() || !delta.z.isFinite()) {
      return prim
    }
    val safeRadius = radius.coerceIn(0.05f, 20f)
    val weights = FloatArray(vCount)

    if (connectedOnly) {
      val adj = AdvancedModelingOps.buildVertexAdjacency(prim.indices, vCount)
      val dist = FloatArray(vCount) { Float.POSITIVE_INFINITY }
      val queue = ArrayDeque<Int>()
      for (vi in selectedVertices) {
        if (vi in 0 until vCount) {
          dist[vi] = 0f
          queue.add(vi)
        }
      }
      while (queue.isNotEmpty()) {
        val u = queue.removeFirst()
        val pu = readVec3(prim.positions, u)
        for (v in adj[u]) {
          val nd = dist[u] + (readVec3(prim.positions, v) - pu).length()
          if (nd <= safeRadius && nd < dist[v]) {
            dist[v] = nd
            queue.add(v)
          }
        }
      }
      for (i in 0 until vCount) {
        if (dist[i] <= safeRadius) {
          weights[i] = evalFalloff(dist[i] / safeRadius, falloff)
        }
      }
    } else {
      val validSel = selectedVertices.filter { it in 0 until vCount }
      for (i in 0 until vCount) {
        val p = readVec3(prim.positions, i)
        var minD = Float.POSITIVE_INFINITY
        for (s in validSel) {
          val d = (p - readVec3(prim.positions, s)).length()
          if (d < minD) minD = d
        }
        if (minD <= safeRadius) {
          weights[i] = evalFalloff(minD / safeRadius, falloff)
        }
      }
    }

    val outPos = prim.positions.copyOf()
    for (i in 0 until vCount) {
      val w = weights[i]
      if (w <= 1e-4f) continue
      val b = i * 3
      outPos[b] += delta.x * w
      outPos[b + 1] += delta.y * w
      outPos[b + 2] += delta.z * w
    }
    return prim.copy(
      id = "prim_prop_${UUID.randomUUID().toString().take(8)}",
      positions = outPos,
      normals = SculptEngine.recomputeVertexNormals(outPos, prim.indices, vCount),
      bounds = AABB.fromPositions(outPos),
    )
  }

  /**
   * Mesh Cleanup: removes degenerate and duplicate triangles, then compacts unused vertices.
   */
  fun cleanupMesh(prim: MeshPrimitive, areaEps: Float = 1e-6f): Pair<MeshPrimitive, Int> {
    val vCount = prim.vertexCount
    val triCount = prim.triangleCount
    if (vCount == 0 || triCount == 0) return prim to 0

    val seen = HashSet<Triple<Int, Int, Int>>(triCount)
    val kept = ArrayList<Int>(prim.indices.size)
    var removed = 0

    for (t in 0 until triCount) {
      val a = prim.indices[t * 3]
      val b = prim.indices[t * 3 + 1]
      val c = prim.indices[t * 3 + 2]
      if (a !in 0 until vCount || b !in 0 until vCount || c !in 0 until vCount || a == b || b == c || c == a) {
        removed++
        continue
      }
      val area2 = (readVec3(prim.positions, b) - readVec3(prim.positions, a))
        .cross(readVec3(prim.positions, c) - readVec3(prim.positions, a)).length()
      if (area2 < areaEps || !area2.isFinite()) {
        removed++
        continue
      }
      val s = intArrayOf(a, b, c).sortedArray()
      val key = Triple(s[0], s[1], s[2])
      if (!seen.add(key)) {
        removed++
        continue
      }
      kept.add(a); kept.add(b); kept.add(c)
    }

    if (removed == 0 || kept.isEmpty()) return prim to 0
    val cleaned = AdvancedModelingOps.compactUnusedVertices(
      prim.copy(
        id = "prim_cln_${UUID.randomUUID().toString().take(8)}",
        indices = kept.toIntArray(),
      )
    )
    return cleaned to removed
  }

  /**
   * Merge by Distance (spatial weld): collapses vertices within `threshold` units into shared verts.
   */
  fun mergeByDistance(prim: MeshPrimitive, threshold: Float = 0.01f): Pair<MeshPrimitive, Int> {
    val vCount = prim.vertexCount
    if (vCount == 0 || prim.triangleCount == 0) return prim to 0
    val eps = threshold.coerceIn(1e-5f, 1.0f)
    val invEps = 1f / eps

    val grid = HashMap<Triple<Long, Long, Long>, Int>(vCount)
    val remap = IntArray(vCount)
    val pos = ArrayList<Float>(prim.positions.size)
    val norm = ArrayList<Float>(prim.normals.size)
    val uv = ArrayList<Float>(vCount * 2)
    val hasUv = prim.uvs != null && prim.uvs.size >= vCount * 2
    var mergedCount = 0

    for (i in 0 until vCount) {
      val b = i * 3
      val px = if (prim.positions[b].isFinite()) prim.positions[b] else 0f
      val py = if (prim.positions[b + 1].isFinite()) prim.positions[b + 1] else 0f
      val pz = if (prim.positions[b + 2].isFinite()) prim.positions[b + 2] else 0f
      val qx = (px * invEps).roundToInt().toLong()
      val qy = (py * invEps).roundToInt().toLong()
      val qz = (pz * invEps).roundToInt().toLong()
      val key = Triple(qx, qy, qz)
      val existing = grid[key]
      if (existing != null) {
        remap[i] = existing
        mergedCount++
      } else {
        val next = pos.size / 3
        grid[key] = next
        remap[i] = next
        pos.add(px); pos.add(py); pos.add(pz)
        norm.add(prim.normals.getOrElse(b) { 0f })
        norm.add(prim.normals.getOrElse(b + 1) { 1f })
        norm.add(prim.normals.getOrElse(b + 2) { 0f })
        if (hasUv && prim.uvs != null) {
          uv.add(prim.uvs[i * 2]); uv.add(prim.uvs[i * 2 + 1])
        } else {
          uv.add(0f); uv.add(0f)
        }
      }
    }

    val outIdx = ArrayList<Int>(prim.indices.size)
    for (t in 0 until prim.triangleCount) {
      val i0 = prim.indices[t * 3].let { if (it in 0 until vCount) remap[it] else -1 }
      val i1 = prim.indices[t * 3 + 1].let { if (it in 0 until vCount) remap[it] else -1 }
      val i2 = prim.indices[t * 3 + 2].let { if (it in 0 until vCount) remap[it] else -1 }
      if (i0 >= 0 && i1 >= 0 && i2 >= 0 && i0 != i1 && i1 != i2 && i2 != i0) {
        outIdx.add(i0); outIdx.add(i1); outIdx.add(i2)
      }
    }
    if (outIdx.isEmpty()) return prim to 0
    val posArr = pos.toFloatArray()
    val idxArr = outIdx.toIntArray()
    return prim.copy(
      id = "prim_weld_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = SculptEngine.recomputeVertexNormals(posArr, idxArr, posArr.size / 3),
      uvs = if (hasUv) uv.toFloatArray() else null,
      indices = idxArr,
      bounds = AABB.fromPositions(posArr),
      jointIndices = null,
      jointWeights = null,
    ) to mergedCount
  }

  /**
   * Recalculate Normals: checks signed mesh volume; flips winding if inverted, then recomputes smooth normals.
   */
  fun recalculateNormals(prim: MeshPrimitive): MeshPrimitive {
    val vCount = prim.vertexCount
    val triCount = prim.triangleCount
    if (vCount == 0 || triCount == 0) return prim

    var signedVol6 = 0.0
    for (t in 0 until triCount) {
      val a = prim.indices[t * 3]
      val b = prim.indices[t * 3 + 1]
      val c = prim.indices[t * 3 + 2]
      if (a !in 0 until vCount || b !in 0 until vCount || c !in 0 until vCount) continue
      val p0 = readVec3(prim.positions, a)
      val p1 = readVec3(prim.positions, b)
      val p2 = readVec3(prim.positions, c)
      signedVol6 += p0.dot(p1.cross(p2)).toDouble()
    }

    val idx = if (signedVol6 < -1e-6) {
      IntArray(prim.indices.size).also { out ->
        for (t in 0 until triCount) {
          out[t * 3] = prim.indices[t * 3]
          out[t * 3 + 1] = prim.indices[t * 3 + 2]
          out[t * 3 + 2] = prim.indices[t * 3 + 1]
        }
      }
    } else {
      prim.indices
    }

    return prim.copy(
      id = "prim_nrm_${UUID.randomUUID().toString().take(8)}",
      indices = idx,
      normals = SculptEngine.recomputeVertexNormals(prim.positions, idx, vCount),
    )
  }

  /**
   * Flip Normals: reverses winding order of selected faces (or all faces if empty) and recomputes normals.
   */
  fun flipNormals(prim: MeshPrimitive, selectedFaces: Set<Int> = emptySet()): MeshPrimitive {
    val vCount = prim.vertexCount
    val triCount = prim.triangleCount
    if (vCount == 0 || triCount == 0) return prim
    val idx = prim.indices.copyOf()
    val flipAll = selectedFaces.isEmpty()
    for (t in 0 until triCount) {
      if (flipAll || t in selectedFaces) {
        val tmp = idx[t * 3 + 1]
        idx[t * 3 + 1] = idx[t * 3 + 2]
        idx[t * 3 + 2] = tmp
      }
    }
    return prim.copy(
      id = "prim_flip_${UUID.randomUUID().toString().take(8)}",
      indices = idx,
      normals = SculptEngine.recomputeVertexNormals(prim.positions, idx, vCount),
    )
  }

  /**
   * Returns all edges whose incident face count is not 2 (open boundaries or internal T-junctions).
   */
  fun selectNonManifoldEdges(prim: MeshPrimitive): Set<EdgeKey> {
    val vCount = prim.vertexCount
    val counts = HashMap<EdgeKey, Int>(prim.indices.size)
    for (t in 0 until prim.triangleCount) {
      val a = prim.indices[t * 3]; val b = prim.indices[t * 3 + 1]; val c = prim.indices[t * 3 + 2]
      if (a !in 0 until vCount || b !in 0 until vCount || c !in 0 until vCount) continue
      counts[EdgeKey.of(a, b)] = (counts[EdgeKey.of(a, b)] ?: 0) + 1
      counts[EdgeKey.of(b, c)] = (counts[EdgeKey.of(b, c)] ?: 0) + 1
      counts[EdgeKey.of(c, a)] = (counts[EdgeKey.of(c, a)] ?: 0) + 1
    }
    return counts.filterValues { it != 2 }.keys.toSet()
  }

  /**
   * Returns edges shared by two faces whose normal dihedral angle exceeds `angleDeg`.
   */
  fun selectSharpEdges(prim: MeshPrimitive, angleDeg: Float = 35f): Set<EdgeKey> {
    val vCount = prim.vertexCount
    val cosThresh = cos(Math.toRadians(angleDeg.coerceIn(1f, 179f).toDouble())).toFloat()
    val edgeNormals = HashMap<EdgeKey, MutableList<Vec3>>(prim.indices.size)
    for (t in 0 until prim.triangleCount) {
      val a = prim.indices[t * 3]; val b = prim.indices[t * 3 + 1]; val c = prim.indices[t * 3 + 2]
      if (a !in 0 until vCount || b !in 0 until vCount || c !in 0 until vCount) continue
      val fn = (readVec3(prim.positions, b) - readVec3(prim.positions, a))
        .cross(readVec3(prim.positions, c) - readVec3(prim.positions, a)).normalized()
      if (fn.lengthSq() < 1e-6f) continue
      edgeNormals.getOrPut(EdgeKey.of(a, b)) { mutableListOf() }.add(fn)
      edgeNormals.getOrPut(EdgeKey.of(b, c)) { mutableListOf() }.add(fn)
      edgeNormals.getOrPut(EdgeKey.of(c, a)) { mutableListOf() }.add(fn)
    }
    val sharp = linkedSetOf<EdgeKey>()
    for ((edge, normals) in edgeNormals) {
      if (normals.size >= 2 && normals[0].dot(normals[1]) < cosThresh) {
        sharp.add(edge)
      }
    }
    return sharp
  }

  fun computePivot(
    prim: MeshPrimitive,
    selectedVertices: Set<Int>,
    mode: TransformPivot,
    cursor3D: Vec3 = Vec3.ZERO,
    activeVertex: Int? = null,
  ): Vec3 {
    val vCount = prim.vertexCount
    return when (mode) {
      TransformPivot.ORIGIN -> Vec3.ZERO
      TransformPivot.CURSOR_3D -> cursor3D
      TransformPivot.ACTIVE -> activeVertex?.takeIf { it in 0 until vCount }?.let { readVec3(prim.positions, it) } ?: prim.bounds.center
      TransformPivot.BOUNDING_BOX -> prim.bounds.center
      TransformPivot.MEDIAN -> {
        val valid = selectedVertices.filter { it in 0 until vCount }
        if (valid.isEmpty()) prim.bounds.center
        else {
          var sum = Vec3.ZERO
          for (vi in valid) sum += readVec3(prim.positions, vi)
          sum / valid.size.toFloat()
        }
      }
    }
  }

  private fun evalFalloff(tNorm: Float, falloff: ProportionalFalloff): Float {
    val u = (1f - tNorm).coerceIn(0f, 1f)
    return when (falloff) {
      ProportionalFalloff.SMOOTH -> u * u * (3f - 2f * u)
      ProportionalFalloff.SPHERE -> sqrt((1f - tNorm * tNorm).coerceAtLeast(0f))
      ProportionalFalloff.LINEAR -> u
      ProportionalFalloff.SHARP -> u * u
      ProportionalFalloff.CONSTANT -> 1f
    }
  }

  private fun pointInPolygon(x: Float, y: Float, poly: List<Pair<Float, Float>>): Boolean {
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
      val (xi, yi) = poly[i]
      val (xj, yj) = poly[j]
      val intersects = ((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / ((yj - yi).let { if (abs(it) < 1e-6f) 1e-6f else it }) + xi)
      if (intersects) inside = !inside
      j = i
    }
    return inside
  }

  private fun readVec3(arr: FloatArray, vi: Int): Vec3 {
    val b = vi * 3
    if (vi < 0 || b + 2 >= arr.size) return Vec3.ZERO
    val x = arr[b]; val y = arr[b + 1]; val z = arr[b + 2]
    return if (x.isFinite() && y.isFinite() && z.isFinite()) Vec3(x, y, z) else Vec3.ZERO
  }
}

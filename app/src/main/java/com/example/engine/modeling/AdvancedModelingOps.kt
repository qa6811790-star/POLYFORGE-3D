package com.example.engine.modeling

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.scene.EdgeKey
import com.example.engine.scene.MeshPrimitive
import com.example.engine.sculpt.SculptEngine
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class CutAxis(val label: String) {
  X("X"),
  Y("Y"),
  Z("Z"),
}

enum class MergeMode(val label: String) {
  CENTER("At Center"),
  FIRST("At First"),
  LAST("At Last"),
}

enum class DeleteMode(val label: String) {
  VERTICES("Vertices"),
  EDGES("Edges"),
  FACES("Faces"),
}

data class MeshValidationReport(
  val isValid: Boolean,
  val vertexCount: Int,
  val triangleCount: Int,
  val invalidIndexCount: Int,
  val nonFiniteValueCount: Int,
  val degenerateTriangleCount: Int,
  val nonManifoldEdgeCount: Int,
  val summary: String,
)

/**
 * Step 29: Advanced Modeling Toolkit operating cleanly on immutable MeshPrimitive buffers.
 * All operations enforce triangle/vertex budgets, finite coordinates, and safe index bounds.
 */
object AdvancedModelingOps {
  const val MAX_OUTPUT_TRIS = 60_000

  /**
   * Extrude Region: displaces selected faces together as one unified region along their
   * average normal, creating side walls ONLY on the outer boundary edges of the region.
   */
  fun extrudeRegion(
    prim: MeshPrimitive,
    selectedFaces: Set<Int>,
    distance: Float = 0.30f,
  ): Pair<MeshPrimitive, Set<Int>> {
    val triCount = prim.triangleCount
    val vCount = prim.vertexCount
    if (triCount == 0 || vCount == 0 || !distance.isFinite()) return prim to emptySet()
    val faces = if (selectedFaces.isEmpty()) (0 until triCount).toSet()
    else selectedFaces.filter { it in 0 until triCount }.toSet()
    if (faces.isEmpty()) return prim to emptySet()

    // Count directed edges inside the selected face region; boundary edges appear exactly once.
    val edgeCounts = HashMap<EdgeKey, Pair<Int, Pair<Int, Int>>>(faces.size * 2)
    var avgNormal = Vec3.ZERO
    val usedVerts = HashSet<Int>()

    for (f in faces) {
      val i0 = prim.indices[f * 3]
      val i1 = prim.indices[f * 3 + 1]
      val i2 = prim.indices[f * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue
      usedVerts.add(i0); usedVerts.add(i1); usedVerts.add(i2)
      val p0 = readVec3(prim.positions, i0)
      val p1 = readVec3(prim.positions, i1)
      val p2 = readVec3(prim.positions, i2)
      avgNormal += (p1 - p0).cross(p2 - p0)

      val directed = arrayOf(i0 to i1, i1 to i2, i2 to i0)
      for ((u, v) in directed) {
        val key = EdgeKey.of(u, v)
        val prev = edgeCounts[key]
        edgeCounts[key] = if (prev == null) 1 to (u to v) else (prev.first + 1) to prev.second
      }
    }

    val boundary = edgeCounts.values.filter { it.first == 1 }.map { it.second }
    if (triCount + boundary.size * 2L > MAX_OUTPUT_TRIS) return prim to emptySet()

    val dir = avgNormal.normalized().let { if (it.lengthSq() < 1e-6f) Vec3.UP else it }
    val offset = dir * distance.coerceIn(-4f, 4f)

    val pos = prim.positions.toMutableList()
    val norm = normalizedCopy(prim.normals, vCount * 3).toMutableList()
    val uv = prim.uvs?.takeIf { it.size >= vCount * 2 }?.toMutableList() ?: MutableList(vCount * 2) { 0f }

    // Duplicate vertices belonging to the region cap so unselected adjacent faces keep base verts.
    val remap = HashMap<Int, Int>(usedVerts.size)
    for (vi in usedVerts) {
      val np = readVec3(prim.positions, vi) + offset
      val nn = readVec3(prim.normals, vi).normalized().let { if (it.lengthSq() < 1e-6f) dir else it }
      remap[vi] = addVert(pos, norm, uv, np, nn, readUv(uv, vi))
    }

    val idx = ArrayList<Int>(prim.indices.size + boundary.size * 6)
    val nextSelected = linkedSetOf<Int>()

    for (f in 0 until triCount) {
      val i0 = prim.indices[f * 3]
      val i1 = prim.indices[f * 3 + 1]
      val i2 = prim.indices[f * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue
      if (f in faces) {
        nextSelected.add(idx.size / 3)
        idx.add(remap[i0]!!); idx.add(remap[i1]!!); idx.add(remap[i2]!!)
      } else {
        idx.add(i0); idx.add(i1); idx.add(i2)
      }
    }

    // Bridge boundary edges from original vertices to extruded vertices.
    for ((u, v) in boundary) {
      val pU = readVec3(prim.positions, u)
      val pV = readVec3(prim.positions, v)
      addQuad(pos, norm, uv, idx, pU, pV, pV + offset, pU + offset)
    }

    return buildPrim("prim_ereg", prim, pos, norm, uv, idx) to nextSelected
  }

  /**
   * Loop Cut: cleanly slices all mesh triangles across 1..N evenly spaced axis-aligned planes.
   */
  fun loopCut(
    prim: MeshPrimitive,
    axis: CutAxis = CutAxis.Y,
    cuts: Int = 1,
    offsetNorm: Float = 0.5f,
  ): MeshPrimitive {
    if (prim.triangleCount == 0 || prim.vertexCount == 0) return prim
    val b = prim.bounds
    if (!b.isValid) return prim
    val minA = axisCoord(b.min, axis)
    val maxA = axisCoord(b.max, axis)
    val span = maxA - minA
    if (span < 1e-4f) return prim

    val count = cuts.coerceIn(1, 6)
    var current = prim
    val normal = when (axis) {
      CutAxis.X -> Vec3(1f, 0f, 0f)
      CutAxis.Y -> Vec3(0f, 1f, 0f)
      CutAxis.Z -> Vec3(0f, 0f, 1f)
    }
    val planePositions = if (count == 1) {
      listOf(minA + span * offsetNorm.coerceIn(0.05f, 0.95f))
    } else {
      List(count) { i -> minA + span * ((i + 1f) / (count + 1f)) }
    }
    for (p in planePositions) {
      val origin = when (axis) {
        CutAxis.X -> Vec3(p, 0f, 0f)
        CutAxis.Y -> Vec3(0f, p, 0f)
        CutAxis.Z -> Vec3(0f, 0f, p)
      }
      current = knifeCut(current, origin, normal, emptySet())
    }
    return current
  }

  /**
   * Knife Tool: splits any triangle (within selectedFaces, or all faces if empty) intersected by
   * the given local-space plane into exact sub-triangles with linearly interpolated UVs & normals.
   */
  fun knifeCut(
    prim: MeshPrimitive,
    planeOrigin: Vec3,
    planeNormal: Vec3,
    selectedFaces: Set<Int> = emptySet(),
  ): MeshPrimitive {
    val triCount = prim.triangleCount
    val vCount = prim.vertexCount
    if (triCount == 0 || vCount == 0) return prim
    val n = planeNormal.normalized()
    if (n.lengthSq() < 1e-6f) return prim
    val filter = selectedFaces.filter { it in 0 until triCount }.toSet()

    val pos = prim.positions.toMutableList()
    val norm = normalizedCopy(prim.normals, vCount * 3).toMutableList()
    val uv = prim.uvs?.takeIf { it.size >= vCount * 2 }?.toMutableList() ?: MutableList(vCount * 2) { 0f }
    val idx = ArrayList<Int>(prim.indices.size + triCount * 3)
    val eps = 1e-5f

    fun signedDist(vi: Int): Float = (readVec3(prim.positions, vi) - planeOrigin).dot(n)

    fun interpVertex(a: Int, b: Int, da: Float, db: Float): Int {
      val denom = da - db
      val t = if (abs(denom) < 1e-7f) 0.5f else (da / denom).coerceIn(0f, 1f)
      val pa = readVec3(prim.positions, a)
      val pb = readVec3(prim.positions, b)
      val na = readVec3(prim.normals, a)
      val nb = readVec3(prim.normals, b)
      val uva = readUv(uv, a)
      val uvb = readUv(uv, b)
      val p = Vec3.lerp(pa, pb, t)
      val nv = Vec3.lerp(na, nb, t).normalized().let { if (it.lengthSq() < 1e-6f) n else it }
      val uvt = (uva.first + (uvb.first - uva.first) * t) to (uva.second + (uvb.second - uva.second) * t)
      return addVert(pos, norm, uv, p, nv, uvt)
    }

    var splitOccurred = false
    for (f in 0 until triCount) {
      val i0 = prim.indices[f * 3]
      val i1 = prim.indices[f * 3 + 1]
      val i2 = prim.indices[f * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue

      if (filter.isNotEmpty() && f !in filter) {
        idx.add(i0); idx.add(i1); idx.add(i2)
        continue
      }
      if (idx.size / 3 + 4 > MAX_OUTPUT_TRIS) {
        idx.add(i0); idx.add(i1); idx.add(i2)
        continue
      }

      val d0 = signedDist(i0)
      val d1 = signedDist(i1)
      val d2 = signedDist(i2)
      val s0 = if (d0 > eps) 1 else if (d0 < -eps) -1 else 0
      val s1 = if (d1 > eps) 1 else if (d1 < -eps) -1 else 0
      val s2 = if (d2 > eps) 1 else if (d2 < -eps) -1 else 0

      val hasPos = s0 > 0 || s1 > 0 || s2 > 0
      val hasNeg = s0 < 0 || s1 < 0 || s2 < 0
      if (!hasPos || !hasNeg) {
        idx.add(i0); idx.add(i1); idx.add(i2)
        continue
      }

      splitOccurred = true
      val verts = intArrayOf(i0, i1, i2)
      val dists = floatArrayOf(d0, d1, d2)
      val signs = intArrayOf(s0, s1, s2)

      // One vertex on the plane -> split opposite edge into 2 tris.
      val zeroIdx = (0..2).firstOrNull { signs[it] == 0 }
      if (zeroIdx != null) {
        val a = verts[zeroIdx]
        val b = verts[(zeroIdx + 1) % 3]
        val c = verts[(zeroIdx + 2) % 3]
        val m = interpVertex(b, c, dists[(zeroIdx + 1) % 3], dists[(zeroIdx + 2) % 3])
        idx.add(a); idx.add(b); idx.add(m)
        idx.add(a); idx.add(m); idx.add(c)
      } else {
        // Isolate the lone vertex on one side of the plane -> 1 tri + 1 quad (2 tris).
        val lone = (0..2).first { i ->
          val otherA = signs[(i + 1) % 3]
          val otherB = signs[(i + 2) % 3]
          signs[i] != otherA && signs[i] != otherB
        }
        val a = verts[lone]
        val b = verts[(lone + 1) % 3]
        val c = verts[(lone + 2) % 3]
        val da = dists[lone]
        val db = dists[(lone + 1) % 3]
        val dc = dists[(lone + 2) % 3]
        val mAB = interpVertex(a, b, da, db)
        val mCA = interpVertex(c, a, dc, da)
        idx.add(a); idx.add(mAB); idx.add(mCA)
        idx.add(mAB); idx.add(b); idx.add(c)
        idx.add(mAB); idx.add(c); idx.add(mCA)
      }
    }

    if (!splitOccurred) return prim
    return buildPrim("prim_knife", prim, pos, norm, uv, idx)
  }

  /**
   * Bridge Edge Loops: connects two ordered lists of vertex indices with a quad strip.
   */
  fun bridgeEdgeLoops(
    prim: MeshPrimitive,
    loopA: List<Int>,
    loopB: List<Int>,
  ): MeshPrimitive {
    val vCount = prim.vertexCount
    val validA = loopA.filter { it in 0 until vCount }
    val validB = loopB.filter { it in 0 until vCount }
    val segCount = minOf(validA.size, validB.size)
    if (segCount < 2 || prim.triangleCount + segCount * 2 > MAX_OUTPUT_TRIS) return prim

    val pos = prim.positions.toMutableList()
    val norm = normalizedCopy(prim.normals, vCount * 3).toMutableList()
    val uv = prim.uvs?.takeIf { it.size >= vCount * 2 }?.toMutableList() ?: MutableList(vCount * 2) { 0f }
    val idx = prim.indices.toMutableList()

    val count = if (segCount >= 3) segCount else segCount - 1
    for (i in 0 until count) {
      val a0 = readVec3(prim.positions, validA[i])
      val a1 = readVec3(prim.positions, validA[(i + 1) % validA.size])
      val b1 = readVec3(prim.positions, validB[(i + 1) % validB.size])
      val b0 = readVec3(prim.positions, validB[i])
      addQuad(pos, norm, uv, idx, a0, a1, b1, b0)
    }
    return buildPrim("prim_bridge", prim, pos, norm, uv, idx)
  }

  /**
   * Merge Vertices: collapses selected vertices into Center, First, or Last position and
   * removes any resulting degenerate triangles.
   */
  fun mergeVertices(
    prim: MeshPrimitive,
    selectedVertices: List<Int>,
    mode: MergeMode = MergeMode.CENTER,
  ): MeshPrimitive {
    val vCount = prim.vertexCount
    val valid = selectedVertices.distinct().filter { it in 0 until vCount }
    if (valid.size < 2 || prim.triangleCount == 0) return prim

    val targetPos = when (mode) {
      MergeMode.FIRST -> readVec3(prim.positions, valid.first())
      MergeMode.LAST -> readVec3(prim.positions, valid.last())
      MergeMode.CENTER -> {
        var sum = Vec3.ZERO
        for (vi in valid) sum += readVec3(prim.positions, vi)
        sum / valid.size.toFloat()
      }
    }
    val keep = valid.first()
    val mergeSet = valid.toSet()
    val pos = prim.positions.copyOf()
    pos[keep * 3] = targetPos.x
    pos[keep * 3 + 1] = targetPos.y
    pos[keep * 3 + 2] = targetPos.z

    val outIdx = ArrayList<Int>(prim.indices.size)
    var t = 0
    while (t + 2 < prim.indices.size) {
      val i0 = prim.indices[t].let { if (it in mergeSet) keep else it }
      val i1 = prim.indices[t + 1].let { if (it in mergeSet) keep else it }
      val i2 = prim.indices[t + 2].let { if (it in mergeSet) keep else it }
      if (i0 != i1 && i1 != i2 && i2 != i0 && i0 in 0 until vCount && i1 in 0 until vCount && i2 in 0 until vCount) {
        outIdx.add(i0); outIdx.add(i1); outIdx.add(i2)
      }
      t += 3
    }
    if (outIdx.isEmpty()) return prim
    val idxArr = outIdx.toIntArray()
    val updated = prim.copy(
      id = "prim_mrg_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = SculptEngine.recomputeVertexNormals(pos, idxArr, vCount),
      indices = idxArr,
      bounds = AABB.fromPositions(pos),
      jointIndices = null,
      jointWeights = null,
    )
    return compactUnusedVertices(updated)
  }

  /**
   * Fill Faces: fills a hole or closes a loop using ordered vertices (or auto-sorted boundary vertices).
   */
  fun fillFaces(prim: MeshPrimitive, selectedVertices: Set<Int>): MeshPrimitive {
    val vCount = prim.vertexCount
    val verts = selectedVertices.filter { it in 0 until vCount }
    if (verts.size < 3 || prim.triangleCount + verts.size > MAX_OUTPUT_TRIS) return prim

    val pos = prim.positions.toMutableList()
    val norm = normalizedCopy(prim.normals, vCount * 3).toMutableList()
    val uv = prim.uvs?.takeIf { it.size >= vCount * 2 }?.toMutableList() ?: MutableList(vCount * 2) { 0f }
    val idx = prim.indices.toMutableList()

    var center = Vec3.ZERO
    var avgN = Vec3.ZERO
    for (vi in verts) {
      center += readVec3(prim.positions, vi)
      avgN += readVec3(prim.normals, vi)
    }
    center /= verts.size.toFloat()
    val n = avgN.normalized().let { if (it.lengthSq() < 1e-6f) Vec3.UP else it }
    val ref = if (abs(n.y) < 0.9f) Vec3.UP else Vec3.RIGHT
    val tangent = ref.cross(n).normalized()
    val bitangent = n.cross(tangent).normalized()

    val sorted = verts.sortedBy { vi ->
      val d = readVec3(prim.positions, vi) - center
      kotlin.math.atan2(d.dot(bitangent), d.dot(tangent))
    }

    val centerId = addVert(pos, norm, uv, center, n, 0.5f to 0.5f)
    for (i in sorted.indices) {
      val a = sorted[i]
      val b = sorted[(i + 1) % sorted.size]
      idx.add(a); idx.add(b); idx.add(centerId)
    }
    return buildPrim("prim_fill", prim, pos, norm, uv, idx)
  }

  /**
   * Delete Vertices, Edges, or Faces and compact unused vertex buffers.
   */
  fun deleteGeometry(
    prim: MeshPrimitive,
    mode: DeleteMode,
    selectedVertices: Set<Int> = emptySet(),
    selectedEdges: Set<EdgeKey> = emptySet(),
    selectedFaces: Set<Int> = emptySet(),
  ): MeshPrimitive {
    val triCount = prim.triangleCount
    val vCount = prim.vertexCount
    if (triCount == 0 || vCount == 0) return prim

    val kept = ArrayList<Int>(prim.indices.size)
    for (f in 0 until triCount) {
      val i0 = prim.indices[f * 3]
      val i1 = prim.indices[f * 3 + 1]
      val i2 = prim.indices[f * 3 + 2]
      val remove = when (mode) {
        DeleteMode.FACES -> f in selectedFaces
        DeleteMode.VERTICES -> i0 in selectedVertices || i1 in selectedVertices || i2 in selectedVertices
        DeleteMode.EDGES -> EdgeKey.of(i0, i1) in selectedEdges ||
          EdgeKey.of(i1, i2) in selectedEdges ||
          EdgeKey.of(i2, i0) in selectedEdges
      }
      if (!remove) {
        kept.add(i0); kept.add(i1); kept.add(i2)
      }
    }
    if (kept.isEmpty() || kept.size == prim.indices.size) return prim
    val out = prim.copy(
      id = "prim_del_${UUID.randomUUID().toString().take(8)}",
      indices = kept.toIntArray(),
      jointIndices = null,
      jointWeights = null,
    )
    return compactUnusedVertices(out)
  }

  /**
   * Spin Tool: revolves the mesh profile (or selected vertices) around an axis by `angleDeg` over `steps`.
   */
  fun spinTool(
    prim: MeshPrimitive,
    axis: CutAxis = CutAxis.Y,
    steps: Int = 8,
    angleDeg: Float = 360f,
    center: Vec3 = Vec3.ZERO,
  ): MeshPrimitive {
    val vCount = prim.vertexCount
    if (vCount < 2 || prim.triangleCount == 0) return prim
    val safeSteps = steps.coerceIn(3, 24)
    val totalRad = (angleDeg.coerceIn(15f, 360f) * PI / 180.0).toFloat()
    val estTris = prim.triangleCount * safeSteps
    if (estTris > MAX_OUTPUT_TRIS) return prim

    val hasUv = prim.uvs != null && prim.uvs.size >= vCount * 2
    val outPos = FloatArray(vCount * 3 * (safeSteps + 1))
    val outNorm = FloatArray(vCount * 3 * (safeSteps + 1))
    val outUv = if (hasUv) FloatArray(vCount * 2 * (safeSteps + 1)) else null

    val stepList = ArrayList<Int>(prim.indices.size * safeSteps)
    for (s in 0..safeSteps) {
      val frac = s.toFloat() / safeSteps.toFloat()
      val rad = totalRad * frac
      val baseV = s * vCount
      for (i in 0 until vCount) {
        val p = rotateAroundAxis(readVec3(prim.positions, i) - center, axis, rad) + center
        val nv = rotateAroundAxis(readVec3(prim.normals, i), axis, rad).normalized()
        val dst = (baseV + i) * 3
        outPos[dst] = p.x; outPos[dst + 1] = p.y; outPos[dst + 2] = p.z
        outNorm[dst] = nv.x; outNorm[dst + 1] = nv.y; outNorm[dst + 2] = nv.z
        if (outUv != null && prim.uvs != null) {
          outUv[(baseV + i) * 2] = prim.uvs[i * 2]
          outUv[(baseV + i) * 2 + 1] = prim.uvs[i * 2 + 1]
        }
      }
      if (s < safeSteps) {
        for (t in 0 until prim.triangleCount) {
          val a = prim.indices[t * 3]
          val b = prim.indices[t * 3 + 1]
          val c = prim.indices[t * 3 + 2]
          if (a in 0 until vCount && b in 0 until vCount && c in 0 until vCount) {
            stepList.add(baseV + a)
            stepList.add(baseV + b)
            stepList.add(baseV + c)
          }
        }
      }
    }
    return prim.copy(
      id = "prim_spin_${UUID.randomUUID().toString().take(8)}",
      positions = outPos,
      normals = outNorm,
      uvs = outUv,
      indices = stepList.toIntArray(),
      bounds = AABB.fromPositions(outPos),
      jointIndices = null,
      jointWeights = null,
    )
  }

  /**
   * Vertex Slide: slides a vertex (and coincident seam copies) along the edge toward `neighborIndex`.
   */
  fun vertexSlide(
    prim: MeshPrimitive,
    vertexIndex: Int,
    neighborIndex: Int,
    factor: Float,
  ): MeshPrimitive {
    val vCount = prim.vertexCount
    if (vertexIndex !in 0 until vCount || neighborIndex !in 0 until vCount) return prim
    val k = factor.coerceIn(0f, 0.92f)
    val p0 = readVec3(prim.positions, vertexIndex)
    val p1 = readVec3(prim.positions, neighborIndex)
    val delta = (p1 - p0) * k
    return MeshEditor.translateVertices(prim, setOf(vertexIndex), delta)
  }

  /**
   * Edge Slide: slides the selected edge along average adjacent connected edge vectors.
   */
  fun edgeSlide(prim: MeshPrimitive, edge: EdgeKey, factor: Float): MeshPrimitive {
    val vCount = prim.vertexCount
    if (edge.a !in 0 until vCount || edge.b !in 0 until vCount) return prim
    val k = factor.coerceIn(-0.45f, 0.45f)
    val pos = prim.positions.copyOf()
    val adj = buildVertexAdjacency(prim.indices, vCount)

    fun slideOne(vi: Int, other: Int): Vec3 {
      val p = readVec3(prim.positions, vi)
      val nbrs = adj[vi].filter { it != other }
      if (nbrs.isEmpty()) return Vec3.ZERO
      val target = readVec3(prim.positions, nbrs.first())
      return (target - p) * k
    }

    val dA = slideOne(edge.a, edge.b)
    val dB = slideOne(edge.b, edge.a)
    val avgDelta = (dA + dB) * 0.5f
    return MeshEditor.translateVertices(prim, setOf(edge.a, edge.b), avgDelta).let {
      it.copy(id = "prim_esld_${UUID.randomUUID().toString().take(8)}")
    }
  }

  /**
   * Validates topology, index bounds, finite values, degenerate triangles, and manifold edges.
   */
  fun validateMesh(prim: MeshPrimitive): MeshValidationReport {
    val vCount = prim.vertexCount
    var invalidIdx = 0
    var nonFinite = 0
    var degenerate = 0

    for (v in prim.positions) if (!v.isFinite()) nonFinite++
    for (v in prim.normals) if (!v.isFinite()) nonFinite++
    prim.uvs?.forEach { if (!it.isFinite()) nonFinite++ }

    val edgeCount = HashMap<EdgeKey, Int>(prim.indices.size)
    val triCount = prim.triangleCount
    for (t in 0 until triCount) {
      val a = prim.indices[t * 3]
      val b = prim.indices[t * 3 + 1]
      val c = prim.indices[t * 3 + 2]
      if (a !in 0 until vCount || b !in 0 until vCount || c !in 0 until vCount) {
        invalidIdx++
        continue
      }
      if (a == b || b == c || c == a) {
        degenerate++
        continue
      }
      val area2 = (readVec3(prim.positions, b) - readVec3(prim.positions, a))
        .cross(readVec3(prim.positions, c) - readVec3(prim.positions, a)).length()
      if (area2 < 1e-6f) degenerate++
      edgeCount[EdgeKey.of(a, b)] = (edgeCount[EdgeKey.of(a, b)] ?: 0) + 1
      edgeCount[EdgeKey.of(b, c)] = (edgeCount[EdgeKey.of(b, c)] ?: 0) + 1
      edgeCount[EdgeKey.of(c, a)] = (edgeCount[EdgeKey.of(c, a)] ?: 0) + 1
    }
    val nonManifold = edgeCount.values.count { it != 2 }
    val valid = invalidIdx == 0 && nonFinite == 0 && vCount > 0 && triCount > 0
    val summary = if (valid) {
      "$vCount verts, $triCount tris, $degenerate degenerate, $nonManifold non-manifold edges"
    } else {
      "Invalid: $invalidIdx bad indices, $nonFinite non-finite values"
    }
    return MeshValidationReport(
      isValid = valid,
      vertexCount = vCount,
      triangleCount = triCount,
      invalidIndexCount = invalidIdx,
      nonFiniteValueCount = nonFinite,
      degenerateTriangleCount = degenerate,
      nonManifoldEdgeCount = nonManifold,
      summary = summary,
    )
  }

  internal fun compactUnusedVertices(prim: MeshPrimitive): MeshPrimitive {
    val vCount = prim.vertexCount
    val remap = HashMap<Int, Int>(vCount)
    val pos = ArrayList<Float>(prim.positions.size)
    val norm = ArrayList<Float>(prim.normals.size)
    val uv = ArrayList<Float>(vCount * 2)
    val hasUv = prim.uvs != null && prim.uvs.size >= vCount * 2
    val outIdx = IntArray(prim.indices.size)
    var writeIdx = 0

    for (i in prim.indices.indices) {
      val oldV = prim.indices[i]
      if (oldV !in 0 until vCount) continue
      val newV = remap.getOrPut(oldV) {
        val next = pos.size / 3
        val b = oldV * 3
        pos.add(prim.positions[b]); pos.add(prim.positions[b + 1]); pos.add(prim.positions[b + 2])
        if (b + 2 < prim.normals.size) {
          norm.add(prim.normals[b]); norm.add(prim.normals[b + 1]); norm.add(prim.normals[b + 2])
        } else {
          norm.add(0f); norm.add(1f); norm.add(0f)
        }
        if (hasUv && prim.uvs != null) {
          uv.add(prim.uvs[oldV * 2]); uv.add(prim.uvs[oldV * 2 + 1])
        } else {
          uv.add(0f); uv.add(0f)
        }
        next
      }
      outIdx[writeIdx++] = newV
    }
    val finalIdx = if (writeIdx == outIdx.size) outIdx else outIdx.copyOf(writeIdx - (writeIdx % 3))
    val posArr = pos.toFloatArray()
    return prim.copy(
      id = prim.id,
      positions = posArr,
      normals = SculptEngine.recomputeVertexNormals(posArr, finalIdx, posArr.size / 3),
      uvs = if (hasUv) uv.toFloatArray() else null,
      indices = finalIdx,
      bounds = AABB.fromPositions(posArr),
      jointIndices = null,
      jointWeights = null,
    )
  }

  internal fun buildVertexAdjacency(indices: IntArray, vertexCount: Int): Array<MutableSet<Int>> {
    val adj = Array<MutableSet<Int>>(vertexCount) { LinkedHashSet() }
    var t = 0
    while (t + 2 < indices.size) {
      val a = indices[t]; val b = indices[t + 1]; val c = indices[t + 2]
      if (a in 0 until vertexCount && b in 0 until vertexCount && c in 0 until vertexCount) {
        adj[a].add(b); adj[a].add(c)
        adj[b].add(a); adj[b].add(c)
        adj[c].add(a); adj[c].add(b)
      }
      t += 3
    }
    return adj
  }

  private fun rotateAroundAxis(v: Vec3, axis: CutAxis, rad: Float): Vec3 {
    val c = cos(rad)
    val s = sin(rad)
    return when (axis) {
      CutAxis.X -> Vec3(v.x, v.y * c - v.z * s, v.y * s + v.z * c)
      CutAxis.Y -> Vec3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c)
      CutAxis.Z -> Vec3(v.x * c - v.y * s, v.x * s + v.y * c, v.z)
    }
  }

  private fun axisCoord(v: Vec3, axis: CutAxis): Float = when (axis) {
    CutAxis.X -> v.x
    CutAxis.Y -> v.y
    CutAxis.Z -> v.z
  }

  private fun buildPrim(
    prefix: String,
    src: MeshPrimitive,
    pos: List<Float>,
    norm: List<Float>,
    uv: List<Float>,
    idx: List<Int>,
  ): MeshPrimitive {
    val posArr = pos.toFloatArray()
    val idxArr = idx.toIntArray()
    val normArr = if (norm.size == posArr.size) norm.toFloatArray() else SculptEngine.recomputeVertexNormals(posArr, idxArr, posArr.size / 3)
    return src.copy(
      id = "${prefix}_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = normArr,
      uvs = uv.toFloatArray(),
      indices = idxArr,
      bounds = AABB.fromPositions(posArr),
      jointIndices = null,
      jointWeights = null,
    )
  }

  private fun addQuad(
    pos: MutableList<Float>,
    norm: MutableList<Float>,
    uv: MutableList<Float>,
    idx: MutableList<Int>,
    a: Vec3,
    b: Vec3,
    c: Vec3,
    d: Vec3,
  ) {
    val n = (b - a).cross(c - a).normalized().let { if (it.lengthSq() < 1e-6f) Vec3.UP else it }
    val i0 = addVert(pos, norm, uv, a, n, 0f to 1f)
    val i1 = addVert(pos, norm, uv, b, n, 1f to 1f)
    val i2 = addVert(pos, norm, uv, c, n, 1f to 0f)
    val i3 = addVert(pos, norm, uv, d, n, 0f to 0f)
    idx.add(i0); idx.add(i1); idx.add(i2)
    idx.add(i0); idx.add(i2); idx.add(i3)
  }

  private fun addVert(
    pos: MutableList<Float>,
    norm: MutableList<Float>,
    uv: MutableList<Float>,
    p: Vec3,
    n: Vec3,
    t: Pair<Float, Float>,
  ): Int {
    val id = pos.size / 3
    pos.add(p.x); pos.add(p.y); pos.add(p.z)
    norm.add(n.x); norm.add(n.y); norm.add(n.z)
    uv.add(t.first); uv.add(t.second)
    return id
  }

  private fun normalizedCopy(src: FloatArray, expectedLen: Int): FloatArray {
    if (src.size >= expectedLen) return src.copyOf(expectedLen)
    val out = FloatArray(expectedLen)
    src.copyInto(out, 0, 0, src.size)
    var i = (src.size / 3) * 3 + 1
    while (i < expectedLen) {
      out[i] = 1f
      i += 3
    }
    return out
  }

  private fun readVec3(arr: FloatArray, vi: Int): Vec3 {
    val b = vi * 3
    if (vi < 0 || b + 2 >= arr.size) return Vec3.ZERO
    val x = arr[b]; val y = arr[b + 1]; val z = arr[b + 2]
    return if (x.isFinite() && y.isFinite() && z.isFinite()) Vec3(x, y, z) else Vec3.ZERO
  }

  private fun readUv(uv: List<Float>, vi: Int): Pair<Float, Float> {
    val b = vi * 2
    return if (vi >= 0 && b + 1 < uv.size) uv[b] to uv[b + 1] else 0f to 0f
  }
}

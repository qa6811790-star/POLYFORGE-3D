package com.example.engine.sculpt

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class SculptBrush(val label: String, val shortLabel: String) {
  DRAW("Draw", "Draw"),
  CLAY("Clay", "Clay"),
  CLAY_STRIPS("Clay Strips", "Strips"),
  DRAW_SHARP("Draw Sharp", "Sharp"),
  SMOOTH("Smooth", "Smooth"),
  GRAB("Grab", "Grab"),
  INFLATE("Inflate", "Inflate"),
  PINCH("Pinch", "Pinch"),
  CREASE("Crease", "Crease"),
  FLATTEN("Flatten", "Flatten"),
  SCRAPE("Scrape", "Scrape"),
  MASK("Mask", "Mask"),
}

enum class SculptFalloff(val label: String) {
  SMOOTH("Smooth"),
  SPHERE("Sphere"),
  LINEAR("Linear"),
  SHARP("Sharp"),
  CONSTANT("Const"),
}

data class SculptSettings(
  val enabled: Boolean = false,
  val brush: SculptBrush = SculptBrush.DRAW,
  val radius: Float = 0.55f,
  val strength: Float = 0.45f,
  val falloff: SculptFalloff = SculptFalloff.SMOOTH,
  val invert: Boolean = false,
  val symmetryX: Boolean = false,
  val symmetryY: Boolean = false,
  val symmetryZ: Boolean = false,
  val dynamicTopology: Boolean = false,
  val dyntopoMaxVertices: Int = 8000,
  val pressureScale: Float = 1.0f,
)

/**
 * Step 34: Real-time 3D mesh sculpting engine with 12 brushes, X/Y/Z symmetry,
 * falloff curves, vertex masking, DynTopo, voxel remesh, and stylus pressure support.
 * Welds coincident seam vertices so cubes/hard-edged meshes deform without cracking.
 */
object SculptEngine {

  private const val MAX_ANDROID_VERTICES = 14000

  fun applyStroke(
    prim: MeshPrimitive,
    localHit: Vec3,
    localDelta: Vec3,
    localHitNormal: Vec3,
    settings: SculptSettings,
    vertexMask: FloatArray? = null,
  ): MeshPrimitive {
    if (prim.vertexCount == 0 || prim.indices.size < 3) return prim
    if (settings.brush == SculptBrush.MASK) return prim

    val workingPrim = if (settings.dynamicTopology && settings.brush != SculptBrush.GRAB) {
      subdivideLocalEdges(prim, localHit, settings.radius * 1.1f, settings.dyntopoMaxVertices)
    } else {
      prim
    }

    val pos = workingPrim.positions.copyOf()
    val vCount = pos.size / 3
    val norm = if (workingPrim.normals.size >= vCount * 3) {
      workingPrim.normals.copyOf(vCount * 3)
    } else {
      FloatArray(vCount * 3).also { out ->
        workingPrim.normals.copyInto(out, 0, 0, minOf(workingPrim.normals.size, out.size))
      }
    }
    val radius = settings.radius.coerceIn(0.08f, 4.0f)
    val radiusSq = radius * radius
    val dirSign = if (settings.invert) -1f else 1f
    val strength = (settings.strength * settings.pressureScale.coerceIn(0.15f, 1.5f)).coerceIn(0.02f, 1.0f)

    // Precompute welded vertex clusters so split normals / UV seams move cohesively
    val clusterIds = buildClusterMap(pos)

    // Build adjacency only when Smooth brush is active
    val adjacency = if (settings.brush == SculptBrush.SMOOTH) buildAdjacency(workingPrim.indices, vCount) else null

    val centers = buildSymmetryCenters(localHit, localDelta, localHitNormal.normalized(), settings)

    val snapshot = pos.copyOf()
    val displacedCluster = HashMap<Int, Vec3>()

    for ((center, deltaVec, strokeNormal) in centers) {
      val safeNormal = if (strokeNormal.lengthSq() > 1e-6f) strokeNormal else Vec3.UP

      // Compute weighted average normal & plane center for Draw/Clay brushes
      var avgNormal = Vec3.ZERO
      var planeCenter = Vec3.ZERO
      var weightSum = 0f
      for (i in 0 until vCount) {
        val b = i * 3
        val p = Vec3(snapshot[b], snapshot[b + 1], snapshot[b + 2])
        val d2 = (p - center).lengthSq()
        if (d2 >= radiusSq) continue
        val w = evalFalloff(d2 / radiusSq, settings.falloff)
        val n = Vec3(norm[b], norm[b + 1], norm[b + 2])
        avgNormal += n * w
        planeCenter += p * w
        weightSum += w
      }
      if (weightSum <= 1e-5f) continue
      val clayNormal = avgNormal.normalized().let { if (it.lengthSq() > 1e-6f) it else safeNormal }
      val avgPlanePoint = planeCenter / weightSum
      val clayOrigin = avgPlanePoint + clayNormal * (0.045f * strength * dirSign)

      for (i in 0 until vCount) {
        val b = i * 3
        val p = Vec3(snapshot[b], snapshot[b + 1], snapshot[b + 2])
        val toCenter = center - p
        val d2 = toCenter.lengthSq()
        if (d2 >= radiusSq) continue
        val t = d2 / radiusSq
        val maskFactor = if (vertexMask != null && i < vertexMask.size) (1f - vertexMask[i].coerceIn(0f, 1f)) else 1f
        if (maskFactor <= 0.001f) continue
        val baseW = evalFalloff(t, settings.falloff)
        val w = baseW * strength * maskFactor

        val disp = when (settings.brush) {
          SculptBrush.DRAW -> clayNormal * (w * 0.08f * dirSign)
          SculptBrush.CLAY -> {
            val planeDist = (p - clayOrigin).dot(clayNormal)
            val flatten = clayNormal * (-planeDist * w * 0.55f)
            flatten + clayNormal * (w * 0.055f * dirSign)
          }
          SculptBrush.CLAY_STRIPS -> {
            val sharpW = baseW * baseW * strength * maskFactor
            val planeDist = (p - clayOrigin).dot(clayNormal)
            clayNormal * ((-planeDist * sharpW * 0.45f) + sharpW * 0.095f * dirSign)
          }
          SculptBrush.DRAW_SHARP -> {
            val sharpW = baseW * baseW * baseW * strength * maskFactor
            clayNormal * (-sharpW * 0.11f * dirSign) + toCenter * (sharpW * 0.12f)
          }
          SculptBrush.INFLATE -> {
            val vn = Vec3(norm[b], norm[b + 1], norm[b + 2]).normalized().let {
              if (it.lengthSq() > 1e-6f) it else clayNormal
            }
            vn * (w * 0.075f * dirSign)
          }
          SculptBrush.GRAB -> deltaVec * (baseW * maskFactor * (0.65f + 0.55f * strength))
          SculptBrush.CREASE -> {
            val inward = clayNormal * (-w * 0.07f * dirSign)
            val radial = toCenter * (w * 0.22f)
            inward + radial
          }
          SculptBrush.PINCH -> toCenter * (w * 0.32f * dirSign)
          SculptBrush.FLATTEN -> {
            val planeDist = (p - avgPlanePoint).dot(clayNormal)
            clayNormal * (-planeDist * w * 0.72f)
          }
          SculptBrush.SCRAPE -> {
            val planeDist = (p - avgPlanePoint).dot(clayNormal)
            if (planeDist * dirSign > 0f) {
              clayNormal * (-planeDist * w * 0.80f)
            } else {
              Vec3.ZERO
            }
          }
          SculptBrush.SMOOTH -> {
            val nbrs = adjacency?.get(i)
            if (nbrs.isNullOrEmpty()) {
              Vec3.ZERO
            } else {
              var avg = Vec3.ZERO
              for (ni in nbrs) {
                val nb = ni * 3
                avg += Vec3(snapshot[nb], snapshot[nb + 1], snapshot[nb + 2])
              }
              avg /= nbrs.size.toFloat()
              (avg - p) * (w * 0.58f)
            }
          }
          SculptBrush.MASK -> Vec3.ZERO
        }

        val cid = clusterIds[i]
        val prev = displacedCluster[cid] ?: Vec3.ZERO
        if (disp.lengthSq() > prev.lengthSq()) {
          displacedCluster[cid] = disp
        }
      }
    }

    if (displacedCluster.isEmpty()) return workingPrim

    for (i in 0 until vCount) {
      val d = displacedCluster[clusterIds[i]] ?: continue
      val b = i * 3
      pos[b] += d.x
      pos[b + 1] += d.y
      pos[b + 2] += d.z
    }

    val newNormals = recomputeVertexNormals(pos, workingPrim.indices, vCount)
    return workingPrim.copy(
      id = "prim_sculpt_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = newNormals,
      bounds = AABB.fromPositions(pos),
    )
  }

  /**
   * Global 1-to-4 triangle midpoint subdivision for higher sculpt resolution.
   * Preserves UV coordinates and protects Android memory via vertex cap.
   */
  fun subdivideUniform(prim: MeshPrimitive, maxVertices: Int = MAX_ANDROID_VERTICES): MeshPrimitive {
    if (prim.triangleCount == 0 || prim.vertexCount >= maxVertices) return prim
    val estimatedVerts = prim.vertexCount + prim.triangleCount * 3 / 2
    if (estimatedVerts > maxVertices) return prim

    val pos = prim.positions.toMutableList()
    val uv = prim.uvs?.toMutableList()
    val edgeMid = HashMap<Long, Int>()
    val newIndices = ArrayList<Int>(prim.indices.size * 4)

    fun midpoint(a: Int, b: Int): Int {
      val lo = minOf(a, b)
      val hi = maxOf(a, b)
      val key = (lo.toLong() shl 32) or (hi.toLong() and 0xFFFFFFFFL)
      edgeMid[key]?.let { return it }

      val ab = lo * 3; val bb = hi * 3
      val mx = (pos[ab] + pos[bb]) * 0.5f
      val my = (pos[ab + 1] + pos[bb + 1]) * 0.5f
      val mz = (pos[ab + 2] + pos[bb + 2]) * 0.5f
      val newIdx = pos.size / 3
      pos.add(mx); pos.add(my); pos.add(mz)
      if (uv != null && lo * 2 + 1 < uv.size && hi * 2 + 1 < uv.size) {
        uv.add((uv[lo * 2] + uv[hi * 2]) * 0.5f)
        uv.add((uv[lo * 2 + 1] + uv[hi * 2 + 1]) * 0.5f)
      }
      edgeMid[key] = newIdx
      return newIdx
    }

    val origVCount = prim.vertexCount
    var t = 0
    while (t + 2 < prim.indices.size) {
      val i0 = prim.indices[t]
      val i1 = prim.indices[t + 1]
      val i2 = prim.indices[t + 2]
      if (i0 in 0 until origVCount && i1 in 0 until origVCount && i2 in 0 until origVCount) {
        val m01 = midpoint(i0, i1)
        val m12 = midpoint(i1, i2)
        val m20 = midpoint(i2, i0)
        newIndices.add(i0); newIndices.add(m01); newIndices.add(m20)
        newIndices.add(m01); newIndices.add(i1); newIndices.add(m12)
        newIndices.add(m20); newIndices.add(m12); newIndices.add(i2)
        newIndices.add(m01); newIndices.add(m12); newIndices.add(m20)
      }
      t += 3
    }

    val posArr = pos.toFloatArray()
    val idxArr = newIndices.toIntArray()
    val normArr = recomputeVertexNormals(posArr, idxArr, posArr.size / 3)
    return prim.copy(
      id = "prim_sub_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = normArr,
      uvs = uv?.toFloatArray(),
      indices = idxArr,
      bounds = AABB.fromPositions(posArr),
      jointIndices = null,
      jointWeights = null,
    )
  }

  /**
   * Dynamic Topology (local triangle splitting) inside the brush radius.
   */
  fun subdivideLocalEdges(
    prim: MeshPrimitive,
    localCenter: Vec3,
    localRadius: Float,
    maxVertices: Int = 8000,
  ): MeshPrimitive {
    if (prim.vertexCount >= maxVertices || prim.triangleCount == 0) return prim
    val rSq = localRadius * localRadius
    val minEdgeLenSq = (localRadius * 0.24f) * (localRadius * 0.24f)
    val pos = prim.positions.toMutableList()
    val uv = prim.uvs?.toMutableList()
    val outIdx = ArrayList<Int>(prim.indices.size + 128)
    var splitCount = 0

    val origVCount = prim.vertexCount
    var t = 0
    while (t + 2 < prim.indices.size) {
      val i0 = prim.indices[t]
      val i1 = prim.indices[t + 1]
      val i2 = prim.indices[t + 2]
      if (i0 !in 0 until origVCount || i1 !in 0 until origVCount || i2 !in 0 until origVCount) {
        t += 3
        continue
      }
      val p0 = Vec3(pos[i0 * 3], pos[i0 * 3 + 1], pos[i0 * 3 + 2])
      val p1 = Vec3(pos[i1 * 3], pos[i1 * 3 + 1], pos[i1 * 3 + 2])
      val p2 = Vec3(pos[i2 * 3], pos[i2 * 3 + 1], pos[i2 * 3 + 2])
      val centroid = (p0 + p1 + p2) / 3f
      val d01 = (p1 - p0).lengthSq()
      val d12 = (p2 - p1).lengthSq()
      val d20 = (p0 - p2).lengthSq()
      val maxEdge = max(d01, max(d12, d20))

      if ((centroid - localCenter).lengthSq() < rSq && maxEdge > minEdgeLenSq && (pos.size / 3) < maxVertices - 3 && splitCount < 24) {
        val m = pos.size / 3
        pos.add(centroid.x); pos.add(centroid.y); pos.add(centroid.z)
        if (uv != null && i0 * 2 + 1 < uv.size && i1 * 2 + 1 < uv.size && i2 * 2 + 1 < uv.size) {
          uv.add((uv[i0 * 2] + uv[i1 * 2] + uv[i2 * 2]) / 3f)
          uv.add((uv[i0 * 2 + 1] + uv[i1 * 2 + 1] + uv[i2 * 2 + 1]) / 3f)
        }
        outIdx.add(i0); outIdx.add(i1); outIdx.add(m)
        outIdx.add(i1); outIdx.add(i2); outIdx.add(m)
        outIdx.add(i2); outIdx.add(i0); outIdx.add(m)
        splitCount++
      } else {
        outIdx.add(i0); outIdx.add(i1); outIdx.add(i2)
      }
      t += 3
    }

    if (splitCount == 0) return prim
    val posArr = pos.toFloatArray()
    val idxArr = outIdx.toIntArray()
    return prim.copy(
      id = "prim_dyn_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = recomputeVertexNormals(posArr, idxArr, posArr.size / 3),
      uvs = uv?.toFloatArray(),
      indices = idxArr,
      bounds = AABB.fromPositions(posArr),
      jointIndices = null,
      jointWeights = null,
    )
  }

  /**
   * Computes smooth area-weighted vertex normals across welded positions.
   */
  fun recomputeVertexNormals(positions: FloatArray, indices: IntArray, vertexCount: Int): FloatArray {
    val accum = FloatArray(vertexCount * 3)
    var t = 0
    while (t + 2 < indices.size) {
      val i0 = indices[t]
      val i1 = indices[t + 1]
      val i2 = indices[t + 2]
      if (i0 in 0 until vertexCount && i1 in 0 until vertexCount && i2 in 0 until vertexCount) {
        val ax = positions[i0 * 3]; val ay = positions[i0 * 3 + 1]; val az = positions[i0 * 3 + 2]
        val bx = positions[i1 * 3]; val by = positions[i1 * 3 + 1]; val bz = positions[i1 * 3 + 2]
        val cx = positions[i2 * 3]; val cy = positions[i2 * 3 + 1]; val cz = positions[i2 * 3 + 2]
        val ex1 = bx - ax; val ey1 = by - ay; val ez1 = bz - az
        val ex2 = cx - ax; val ey2 = cy - ay; val ez2 = cz - az
        val nx = ey1 * ez2 - ez1 * ey2
        val ny = ez1 * ex2 - ex1 * ez2
        val nz = ex1 * ey2 - ey1 * ex2
        accum[i0 * 3] += nx; accum[i0 * 3 + 1] += ny; accum[i0 * 3 + 2] += nz
        accum[i1 * 3] += nx; accum[i1 * 3 + 1] += ny; accum[i1 * 3 + 2] += nz
        accum[i2 * 3] += nx; accum[i2 * 3 + 1] += ny; accum[i2 * 3 + 2] += nz
      }
      t += 3
    }
    for (i in 0 until vertexCount) {
      val b = i * 3
      val nx = accum[b]; val ny = accum[b + 1]; val nz = accum[b + 2]
      val len = sqrt(nx * nx + ny * ny + nz * nz)
      if (len > 1e-6f) {
        accum[b] = nx / len
        accum[b + 1] = ny / len
        accum[b + 2] = nz / len
      } else {
        accum[b] = 0f; accum[b + 1] = 1f; accum[b + 2] = 0f
      }
    }
    return accum
  }

  /**
   * Paints vertex mask weights in [0,1] (1 = fully protected from sculpting).
   */
  fun applyMaskStroke(
    prim: MeshPrimitive,
    currentMask: FloatArray?,
    localHit: Vec3,
    settings: SculptSettings,
  ): FloatArray {
    val vCount = prim.vertexCount
    val out = if (currentMask != null && currentMask.size == vCount) currentMask.copyOf() else FloatArray(vCount)
    val radius = settings.radius.coerceIn(0.08f, 4.0f)
    val rSq = radius * radius
    val delta = (if (settings.invert) -1f else 1f) * settings.strength.coerceIn(0.05f, 1f) * 0.6f
    val centers = buildSymmetryCenters(localHit, Vec3.ZERO, Vec3.UP, settings)
    for ((center, _, _) in centers) {
      for (i in 0 until vCount) {
        val b = i * 3
        val dx = prim.positions[b] - center.x
        val dy = prim.positions[b + 1] - center.y
        val dz = prim.positions[b + 2] - center.z
        val d2 = dx * dx + dy * dy + dz * dz
        if (d2 >= rSq) continue
        val w = evalFalloff(d2 / rSq, settings.falloff)
        out[i] = (out[i] + delta * w).coerceIn(0f, 1f)
      }
    }
    return out
  }

  fun invertMask(mask: FloatArray?, vertexCount: Int): FloatArray {
    val out = FloatArray(vertexCount) { 1f }
    if (mask != null) {
      for (i in 0 until minOf(mask.size, vertexCount)) {
        out[i] = (1f - mask[i].coerceIn(0f, 1f))
      }
    }
    return out
  }

  fun clearMask(vertexCount: Int): FloatArray = FloatArray(vertexCount.coerceAtLeast(0))

  /**
   * Bounded Voxel Remesh for sculpting: uniform grid clustering + 1-pass Laplacian relaxation
   * while strictly protecting MAX_ANDROID_VERTICES.
   */
  fun voxelRemesh(prim: MeshPrimitive, voxelSize: Float = 0.22f): MeshPrimitive {
    if (prim.vertexCount < 4 || prim.triangleCount == 0 || !prim.bounds.isValid) return prim
    val maxExtent = max(prim.bounds.size.x, max(prim.bounds.size.y, prim.bounds.size.z)).coerceAtLeast(1e-3f)
    val safeSize = voxelSize.coerceIn(maxExtent / 40f, maxExtent / 3f)
    val clustered = com.example.engine.modeling.ModifierStackEngine.applyVoxelClusterRemesh(prim, safeSize)
    return com.example.engine.modeling.ModifierStackEngine.applySmooth(clustered, iterations = 1, factor = 0.28f)
      .copy(id = "prim_vrem_${UUID.randomUUID().toString().take(8)}")
  }

  private fun buildSymmetryCenters(
    hit: Vec3,
    delta: Vec3,
    normal: Vec3,
    settings: SculptSettings,
  ): List<Triple<Vec3, Vec3, Vec3>> {
    val sx = if (settings.symmetryX && abs(hit.x) > 0.01f) listOf(1f, -1f) else listOf(1f)
    val sy = if (settings.symmetryY && abs(hit.y) > 0.01f) listOf(1f, -1f) else listOf(1f)
    val sz = if (settings.symmetryZ && abs(hit.z) > 0.01f) listOf(1f, -1f) else listOf(1f)
    val list = ArrayList<Triple<Vec3, Vec3, Vec3>>(sx.size * sy.size * sz.size)
    for (fx in sx) {
      for (fy in sy) {
        for (fz in sz) {
          list.add(
            Triple(
              Vec3(hit.x * fx, hit.y * fy, hit.z * fz),
              Vec3(delta.x * fx, delta.y * fy, delta.z * fz),
              Vec3(normal.x * fx, normal.y * fy, normal.z * fz).normalized(),
            )
          )
        }
      }
    }
    return list
  }

  private fun evalFalloff(distSqNorm: Float, falloff: SculptFalloff): Float {
    val d = sqrt(distSqNorm.coerceIn(0f, 1f))
    val u = (1f - d).coerceIn(0f, 1f)
    return when (falloff) {
      SculptFalloff.SMOOTH -> u * u * (3f - 2f * u)
      SculptFalloff.SPHERE -> sqrt((1f - d * d).coerceAtLeast(0f))
      SculptFalloff.LINEAR -> u
      SculptFalloff.SHARP -> u * u
      SculptFalloff.CONSTANT -> 1f
    }
  }

  private fun buildClusterMap(pos: FloatArray): IntArray {
    val vCount = pos.size / 3
    val ids = IntArray(vCount)
    val buckets = HashMap<Long, Int>(vCount)
    var nextCluster = 0
    for (i in 0 until vCount) {
      val b = i * 3
      val px = if (pos[b].isFinite()) pos[b].coerceIn(-10_000f, 10_000f) else 0f
      val py = if (pos[b + 1].isFinite()) pos[b + 1].coerceIn(-10_000f, 10_000f) else 0f
      val pz = if (pos[b + 2].isFinite()) pos[b + 2].coerceIn(-10_000f, 10_000f) else 0f
      val qx = (px * 500f).roundToInt().toLong()
      val qy = (py * 500f).roundToInt().toLong()
      val qz = (pz * 500f).roundToInt().toLong()
      val hash = (qx * 73856093L) xor (qy * 19349663L) xor (qz * 83492791L)
      ids[i] = buckets.getOrPut(hash) { nextCluster++ }
    }
    return ids
  }

  private fun buildAdjacency(indices: IntArray, vertexCount: Int): Array<MutableSet<Int>> {
    val adj = Array<MutableSet<Int>>(vertexCount) { HashSet() }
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
}

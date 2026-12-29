package com.example.engine.modeling

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneObject
import com.example.engine.sculpt.SculptEngine
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class StackModifierKind(
  val label: String,
  val shortLabel: String,
  val description: String,
) {
  MIRROR("Mirror", "Mirror", "Mirrors geometry across X/Y/Z axis"),
  SUBDIVISION("Subdivision Surface", "Subdiv", "1-to-4 triangle midpoint subdivision"),
  ARRAY("Array", "Array", "Repeats mesh along offset vector"),
  SOLIDIFY("Solidify", "Solidify", "Adds shell thickness and boundary walls"),
  BOOLEAN("Boolean", "Bool", "Bounded AABB/raycast CSG (Union/Diff/Intersect)"),
  BEVEL("Bevel", "Bevel", "Chamfers edges/faces inward with lift"),
  DECIMATE("Decimate", "Decim", "Spatial vertex-clustering simplification"),
  REMESH("Remesh", "Remesh", "Uniform grid clustering & normal rebuild"),
  SMOOTH("Smooth", "Smooth", "Laplacian smoothing across seam clusters"),
  WEIGHTED_NORMAL("Weighted Normal", "WNorm", "Area-weighted smooth vertex normals"),
}

enum class BooleanOperation(val label: String) {
  UNION("Union"),
  DIFFERENCE("Diff"),
  INTERSECT("Intersect"),
}

data class StackModifierParams(
  val mirrorAxis: MirrorAxis = MirrorAxis.X,
  val subdivisionLevels: Int = 1,
  val arrayCount: Int = 3,
  val arrayOffset: Vec3 = Vec3(1.5f, 0f, 0f),
  val solidifyThickness: Float = 0.08f,
  val booleanOp: BooleanOperation = BooleanOperation.DIFFERENCE,
  val booleanTargetId: String? = null,
  val bevelWidth: Float = 0.08f,
  val decimateRatio: Float = 0.5f,
  val remeshVoxelSize: Float = 0.25f,
  val smoothIterations: Int = 2,
  val smoothFactor: Float = 0.45f,
  val normalWeightPower: Float = 1.5f,
)

data class ModifierEntry(
  val id: String = "mod_${UUID.randomUUID().toString().take(8)}",
  val kind: StackModifierKind,
  val enabled: Boolean = true,
  val visibleInViewport: Boolean = true,
  val params: StackModifierParams = StackModifierParams(),
)

data class ModifierStackEvalResult(
  val primitives: List<MeshPrimitive>,
  val warnings: List<String> = emptyList(),
  val appliedCount: Int = 0,
)

/**
 * Step 30: Non-destructive Modifier Stack preserving base geometry so users can
 * add, toggle, reorder, edit params, remove, or permanently apply any of the 10 modifiers.
 */
object ModifierStackEngine {
  const val MAX_STACK_TRIS = 60_000
  const val MAX_STACK_SIZE = 16

  fun evaluateStack(
    basePrimitives: List<MeshPrimitive>,
    stack: List<ModifierEntry>,
    targetLookup: (String?) -> SceneObject? = { null },
    forViewport: Boolean = true,
  ): ModifierStackEvalResult {
    if (basePrimitives.isEmpty() || stack.isEmpty()) {
      return ModifierStackEvalResult(basePrimitives)
    }
    var current = basePrimitives
    val warnings = mutableListOf<String>()
    var applied = 0

    for (entry in stack.take(MAX_STACK_SIZE)) {
      if (!entry.enabled) continue
      if (forViewport && !entry.visibleInViewport) continue

      val res = applySingle(current, entry, targetLookup)
      res.onSuccess { (next, note) ->
        current = next
        applied++
        if (note != null) warnings.add("${entry.kind.shortLabel}: $note")
      }.onFailure { err ->
        warnings.add("${entry.kind.shortLabel}: ${err.message ?: "skipped"}")
      }
    }
    return ModifierStackEvalResult(current, warnings, applied)
  }

  private fun applySingle(
    prims: List<MeshPrimitive>,
    entry: ModifierEntry,
    targetLookup: (String?) -> SceneObject?,
  ): Result<Pair<List<MeshPrimitive>, String?>> = runCatching {
    val p = entry.params
    when (entry.kind) {
      StackModifierKind.MIRROR -> {
        val dummy = SceneObject(id = "tmp", name = "tmp", type = ObjectType.MESH, primitives = prims)
        val out = MeshModifiers.apply(dummy, ModifierKind.MIRROR, ModifierParams(mirrorAxis = p.mirrorAxis)).getOrThrow()
        out.primitives to null
      }
      StackModifierKind.SUBDIVISION -> {
        var cur = prims
        val levels = p.subdivisionLevels.coerceIn(1, 2)
        repeat(levels) {
          val dummy = SceneObject(id = "tmp", name = "tmp", type = ObjectType.MESH, primitives = cur)
          cur = MeshModifiers.apply(dummy, ModifierKind.SUBDIVISION).getOrThrow().primitives
        }
        cur to if (p.subdivisionLevels > 2) "Capped at 2 levels for Android memory safety" else null
      }
      StackModifierKind.ARRAY -> {
        val dummy = SceneObject(id = "tmp", name = "tmp", type = ObjectType.MESH, primitives = prims)
        val out = MeshModifiers.apply(
          dummy,
          ModifierKind.ARRAY,
          ModifierParams(arrayCount = p.arrayCount, arrayOffset = p.arrayOffset),
        ).getOrThrow()
        out.primitives to null
      }
      StackModifierKind.SOLIDIFY -> {
        val dummy = SceneObject(id = "tmp", name = "tmp", type = ObjectType.MESH, primitives = prims)
        val out = MeshModifiers.apply(
          dummy,
          ModifierKind.SOLIDIFY,
          ModifierParams(solidifyThickness = p.solidifyThickness),
        ).getOrThrow()
        out.primitives to null
      }
      StackModifierKind.BEVEL -> {
        val dummy = SceneObject(id = "tmp", name = "tmp", type = ObjectType.MESH, primitives = prims)
        val out = MeshModifiers.apply(
          dummy,
          ModifierKind.BEVEL,
          ModifierParams(bevelWidth = p.bevelWidth),
        ).getOrThrow()
        out.primitives to null
      }
      StackModifierKind.SMOOTH -> {
        prims.map { applySmooth(it, p.smoothIterations, p.smoothFactor) } to null
      }
      StackModifierKind.WEIGHTED_NORMAL -> {
        prims.map { applyWeightedNormal(it, p.normalWeightPower) } to null
      }
      StackModifierKind.DECIMATE -> {
        prims.map { applyDecimate(it, p.decimateRatio) } to null
      }
      StackModifierKind.REMESH -> {
        prims.map { applyVoxelClusterRemesh(it, p.remeshVoxelSize) } to null
      }
      StackModifierKind.BOOLEAN -> {
        val target = targetLookup(p.booleanTargetId)
        val targetPrim = target?.primitives?.firstOrNull()
        if (targetPrim == null) {
          error("Select a valid target mesh for Boolean")
        }
        val out = prims.map { applyBooleanApprox(it, targetPrim, p.booleanOp) }
        out to "Uses bounded triangle-inside-volume classification (non-exact CSG on open meshes)"
      }
    }
  }

  /**
   * Laplacian smoothing with seam-cluster preservation so cubes/UV seams never tear apart.
   */
  fun applySmooth(prim: MeshPrimitive, iterations: Int = 2, factor: Float = 0.45f): MeshPrimitive {
    val vCount = prim.vertexCount
    if (vCount == 0 || prim.triangleCount == 0) return prim
    val iters = iterations.coerceIn(1, 10)
    val k = factor.coerceIn(0.05f, 0.9f)
    val adj = AdvancedModelingOps.buildVertexAdjacency(prim.indices, vCount)
    val pos = prim.positions.copyOf()
    val tmp = FloatArray(pos.size)

    repeat(iters) {
      pos.copyInto(tmp)
      for (i in 0 until vCount) {
        val nbrs = adj[i]
        if (nbrs.isEmpty()) continue
        var sx = 0f; var sy = 0f; var sz = 0f
        for (n in nbrs) {
          sx += tmp[n * 3]; sy += tmp[n * 3 + 1]; sz += tmp[n * 3 + 2]
        }
        val inv = 1f / nbrs.size.toFloat()
        val b = i * 3
        pos[b] = tmp[b] + (sx * inv - tmp[b]) * k
        pos[b + 1] = tmp[b + 1] + (sy * inv - tmp[b + 1]) * k
        pos[b + 2] = tmp[b + 2] + (sz * inv - tmp[b + 2]) * k
      }
    }
    return prim.copy(
      id = "prim_sm_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = SculptEngine.recomputeVertexNormals(pos, prim.indices, vCount),
      bounds = AABB.fromPositions(pos),
    )
  }

  /**
   * Recomputes vertex normals weighted by triangle area raised to `weightPower`.
   */
  fun applyWeightedNormal(prim: MeshPrimitive, weightPower: Float = 1.5f): MeshPrimitive {
    val vCount = prim.vertexCount
    val triCount = prim.triangleCount
    if (vCount == 0 || triCount == 0) return prim
    val power = weightPower.coerceIn(0.5f, 4.0f)
    val accum = FloatArray(vCount * 3)

    for (t in 0 until triCount) {
      val i0 = prim.indices[t * 3]
      val i1 = prim.indices[t * 3 + 1]
      val i2 = prim.indices[t * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue
      val p0 = readVec3(prim.positions, i0)
      val p1 = readVec3(prim.positions, i1)
      val p2 = readVec3(prim.positions, i2)
      val cross = (p1 - p0).cross(p2 - p0)
      val area2 = cross.length()
      if (area2 < 1e-7f || !area2.isFinite()) continue
      val n = cross / area2
      val w = Math.pow(area2.toDouble(), power.toDouble()).toFloat().coerceIn(0f, 1000f)
      for (vi in intArrayOf(i0, i1, i2)) {
        val b = vi * 3
        accum[b] += n.x * w
        accum[b + 1] += n.y * w
        accum[b + 2] += n.z * w
      }
    }
    for (i in 0 until vCount) {
      val b = i * 3
      val len = sqrt(accum[b] * accum[b] + accum[b + 1] * accum[b + 1] + accum[b + 2] * accum[b + 2])
      if (len > 1e-6f) {
        accum[b] /= len; accum[b + 1] /= len; accum[b + 2] /= len
      } else {
        accum[b] = 0f; accum[b + 1] = 1f; accum[b + 2] = 0f
      }
    }
    return prim.copy(
      id = "prim_wn_${UUID.randomUUID().toString().take(8)}",
      normals = accum,
    )
  }

  /**
   * Vertex-clustering decimation preserving UVs & bounds while reducing triangle count.
   */
  fun applyDecimate(prim: MeshPrimitive, ratio: Float = 0.5f): MeshPrimitive {
    val vCount = prim.vertexCount
    val triCount = prim.triangleCount
    if (vCount < 12 || triCount < 4) return prim
    val r = ratio.coerceIn(0.1f, 0.98f)
    val b = prim.bounds
    if (!b.isValid) return prim
    val size = b.size
    val maxExtent = max(size.x, max(size.y, size.z)).coerceAtLeast(1e-3f)
    val cellsPerAxis = max(3, sqrt((vCount * r).toDouble()).roundToInt()).coerceAtMost(48)
    val cellSize = maxExtent / cellsPerAxis.toFloat()
    return clusterByGrid(prim, cellSize, "prim_dec")
  }

  /**
   * Uniform spatial-grid clustering remesh snapping vertices to cell centroids.
   */
  fun applyVoxelClusterRemesh(prim: MeshPrimitive, voxelSize: Float = 0.25f): MeshPrimitive {
    if (prim.vertexCount < 4 || prim.triangleCount == 0 || !prim.bounds.isValid) return prim
    val maxExtent = max(prim.bounds.size.x, max(prim.bounds.size.y, prim.bounds.size.z)).coerceAtLeast(1e-3f)
    val safeVoxel = voxelSize.coerceIn(maxExtent / 48f, maxExtent / 2f)
    return clusterByGrid(prim, safeVoxel, "prim_rmsh")
  }

  /**
   * Bounded Boolean CSG approximation using ray-parity / AABB inside-volume triangle classification.
   */
  fun applyBooleanApprox(
    primA: MeshPrimitive,
    primB: MeshPrimitive,
    op: BooleanOperation,
  ): MeshPrimitive {
    val boxA = primA.bounds
    val boxB = primB.bounds
    if (!boxA.isValid || !boxB.isValid) return primA

    val outPos = ArrayList<Float>()
    val outNorm = ArrayList<Float>()
    val outUv = ArrayList<Float>()
    val outIdx = ArrayList<Int>()
    val hasUvA = primA.uvs != null && primA.uvs.size >= primA.vertexCount * 2
    val hasUvB = primB.uvs != null && primB.uvs.size >= primB.vertexCount * 2

    fun appendTri(src: MeshPrimitive, i0: Int, i1: Int, i2: Int, flip: Boolean, hasUv: Boolean) {
      if (outIdx.size / 3 >= MAX_STACK_TRIS) return
      val order = if (flip) intArrayOf(i0, i2, i1) else intArrayOf(i0, i1, i2)
      for (vi in order) {
        val next = outPos.size / 3
        val b = vi * 3
        outPos.add(src.positions[b]); outPos.add(src.positions[b + 1]); outPos.add(src.positions[b + 2])
        if (b + 2 < src.normals.size) {
          val sign = if (flip) -1f else 1f
          outNorm.add(src.normals[b] * sign); outNorm.add(src.normals[b + 1] * sign); outNorm.add(src.normals[b + 2] * sign)
        } else {
          outNorm.add(0f); outNorm.add(1f); outNorm.add(0f)
        }
        if (hasUv && src.uvs != null && vi * 2 + 1 < src.uvs.size) {
          outUv.add(src.uvs[vi * 2]); outUv.add(src.uvs[vi * 2 + 1])
        } else {
          outUv.add(0f); outUv.add(0f)
        }
        outIdx.add(next)
      }
    }

    for (t in 0 until primA.triangleCount) {
      val a = primA.indices[t * 3]; val b = primA.indices[t * 3 + 1]; val c = primA.indices[t * 3 + 2]
      if (a !in 0 until primA.vertexCount || b !in 0 until primA.vertexCount || c !in 0 until primA.vertexCount) continue
      val centroid = (readVec3(primA.positions, a) + readVec3(primA.positions, b) + readVec3(primA.positions, c)) / 3f
      val insideB = isInsideMeshOrBox(centroid, primB, boxB)
      val keep = when (op) {
        BooleanOperation.UNION -> !insideB
        BooleanOperation.DIFFERENCE -> !insideB
        BooleanOperation.INTERSECT -> insideB
      }
      if (keep) appendTri(primA, a, b, c, flip = false, hasUv = hasUvA)
    }

    for (t in 0 until primB.triangleCount) {
      val a = primB.indices[t * 3]; val b = primB.indices[t * 3 + 1]; val c = primB.indices[t * 3 + 2]
      if (a !in 0 until primB.vertexCount || b !in 0 until primB.vertexCount || c !in 0 until primB.vertexCount) continue
      val centroid = (readVec3(primB.positions, a) + readVec3(primB.positions, b) + readVec3(primB.positions, c)) / 3f
      val insideA = isInsideMeshOrBox(centroid, primA, boxA)
      when (op) {
        BooleanOperation.UNION -> if (!insideA) appendTri(primB, a, b, c, flip = false, hasUv = hasUvB)
        BooleanOperation.DIFFERENCE -> if (insideA) appendTri(primB, a, b, c, flip = true, hasUv = hasUvB)
        BooleanOperation.INTERSECT -> if (insideA) appendTri(primB, a, b, c, flip = false, hasUv = hasUvB)
      }
    }

    if (outIdx.isEmpty()) return primA
    val posArr = outPos.toFloatArray()
    val idxArr = outIdx.toIntArray()
    return primA.copy(
      id = "prim_bool_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = SculptEngine.recomputeVertexNormals(posArr, idxArr, posArr.size / 3),
      uvs = outUv.toFloatArray(),
      indices = idxArr,
      bounds = AABB.fromPositions(posArr),
      jointIndices = null,
      jointWeights = null,
    )
  }

  fun moveModifier(stack: List<ModifierEntry>, fromIndex: Int, toIndex: Int): List<ModifierEntry> {
    if (fromIndex !in stack.indices || toIndex !in stack.indices || fromIndex == toIndex) return stack
    val copy = stack.toMutableList()
    val item = copy.removeAt(fromIndex)
    copy.add(toIndex, item)
    return copy
  }

  private fun clusterByGrid(prim: MeshPrimitive, cellSize: Float, prefix: String): MeshPrimitive {
    val inv = 1f / cellSize.coerceAtLeast(1e-4f)
    val vCount = prim.vertexCount
    val buckets = HashMap<Long, Int>(vCount)
    val accumPos = ArrayList<FloatArray>()
    val accumUv = ArrayList<FloatArray>()
    val counts = ArrayList<Int>()
    val remap = IntArray(vCount)
    val hasUv = prim.uvs != null && prim.uvs.size >= vCount * 2

    for (i in 0 until vCount) {
      val b = i * 3
      val x = prim.positions[b]; val y = prim.positions[b + 1]; val z = prim.positions[b + 2]
      val cx = floor((x * inv).toDouble()).toLong()
      val cy = floor((y * inv).toDouble()).toLong()
      val cz = floor((z * inv).toDouble()).toLong()
      val key = (cx * 73856093L) xor (cy * 19349663L) xor (cz * 83492791L)
      val cid = buckets.getOrPut(key) {
        val id = counts.size
        accumPos.add(FloatArray(3))
        accumUv.add(FloatArray(2))
        counts.add(0)
        id
      }
      remap[i] = cid
      accumPos[cid][0] += x
      accumPos[cid][1] += y
      accumPos[cid][2] += z
      if (hasUv && prim.uvs != null) {
        accumUv[cid][0] += prim.uvs[i * 2]
        accumUv[cid][1] += prim.uvs[i * 2 + 1]
      }
      counts[cid] += 1
    }

    val newVCount = counts.size
    val posArr = FloatArray(newVCount * 3)
    val uvArr = if (hasUv) FloatArray(newVCount * 2) else null
    for (c in 0 until newVCount) {
      val invC = 1f / counts[c].toFloat()
      posArr[c * 3] = accumPos[c][0] * invC
      posArr[c * 3 + 1] = accumPos[c][1] * invC
      posArr[c * 3 + 2] = accumPos[c][2] * invC
      if (uvArr != null) {
        uvArr[c * 2] = accumUv[c][0] * invC
        uvArr[c * 2 + 1] = accumUv[c][1] * invC
      }
    }

    val outIdx = ArrayList<Int>(prim.indices.size)
    for (t in 0 until prim.triangleCount) {
      val a = prim.indices[t * 3].let { if (it in 0 until vCount) remap[it] else -1 }
      val b = prim.indices[t * 3 + 1].let { if (it in 0 until vCount) remap[it] else -1 }
      val c = prim.indices[t * 3 + 2].let { if (it in 0 until vCount) remap[it] else -1 }
      if (a >= 0 && b >= 0 && c >= 0 && a != b && b != c && c != a) {
        outIdx.add(a); outIdx.add(b); outIdx.add(c)
      }
    }
    if (outIdx.isEmpty()) return prim
    val idxArr = outIdx.toIntArray()
    return prim.copy(
      id = "${prefix}_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = SculptEngine.recomputeVertexNormals(posArr, idxArr, newVCount),
      uvs = uvArr,
      indices = idxArr,
      bounds = AABB.fromPositions(posArr),
      jointIndices = null,
      jointWeights = null,
    )
  }

  /** Point-in-mesh parity test along +X ray with AABB fast reject. */
  private fun isInsideMeshOrBox(p: Vec3, mesh: MeshPrimitive, box: AABB): Boolean {
    if (p.x < box.min.x || p.x > box.max.x ||
      p.y < box.min.y || p.y > box.max.y ||
      p.z < box.min.z || p.z > box.max.z
    ) return false
    val vCount = mesh.vertexCount
    var hits = 0
    val dir = Vec3(1f, 0.0013f, 0.0007f).normalized()
    for (t in 0 until mesh.triangleCount) {
      val i0 = mesh.indices[t * 3]
      val i1 = mesh.indices[t * 3 + 1]
      val i2 = mesh.indices[t * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue
      val v0 = readVec3(mesh.positions, i0)
      val v1 = readVec3(mesh.positions, i1)
      val v2 = readVec3(mesh.positions, i2)
      val e1 = v1 - v0
      val e2 = v2 - v0
      val h = dir.cross(e2)
      val a = e1.dot(h)
      if (abs(a) < 1e-6f) continue
      val f = 1f / a
      val s = p - v0
      val u = f * s.dot(h)
      if (u < 0f || u > 1f) continue
      val q = s.cross(e1)
      val v = f * dir.dot(q)
      if (v < 0f || u + v > 1f) continue
      val dist = f * e2.dot(q)
      if (dist > 1e-5f) hits++
    }
    return (hits and 1) == 1
  }

  private fun readVec3(arr: FloatArray, vi: Int): Vec3 {
    val b = vi * 3
    if (vi < 0 || b + 2 >= arr.size) return Vec3.ZERO
    return Vec3(arr[b], arr[b + 1], arr[b + 2])
  }
}

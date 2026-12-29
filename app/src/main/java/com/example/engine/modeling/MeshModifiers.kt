package com.example.engine.modeling

import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneObject
import com.example.engine.sculpt.SculptEngine
import kotlin.math.abs

enum class ModifierKind(val label: String, val shortLabel: String) {
  SUBDIVISION("Subdivision Surface", "Subdiv"),
  BEVEL("Bevel", "Bevel"),
  MIRROR("Mirror", "Mirror"),
  SOLIDIFY("Solidify", "Solidify"),
  ARRAY("Array", "Array"),
}

enum class MirrorAxis(val label: String) { X("X"), Y("Y"), Z("Z") }

data class ModifierParams(
  val mirrorAxis: MirrorAxis = MirrorAxis.X,
  val bevelWidth: Float = 0.08f,
  val solidifyThickness: Float = 0.08f,
  val arrayCount: Int = 3,
  val arrayOffset: Vec3 = Vec3(1.5f, 0f, 0f),
)

/**
 * Real mesh modifier operations executed directly on SceneObject MeshPrimitives.
 * Boolean CSG is intentionally omitted because no constructive solid geometry solver is bundled.
 */
object MeshModifiers {
  const val MAX_MODIFIER_TRIS = 60_000

  fun apply(obj: SceneObject, kind: ModifierKind, params: ModifierParams = ModifierParams()): Result<SceneObject> = runCatching {
    require(obj.type == ObjectType.MESH) { "Modifiers require a Mesh object" }
    require(obj.primitives.isNotEmpty()) { "Selected mesh has no geometry" }
    val updatedPrims = when (kind) {
      ModifierKind.SUBDIVISION -> obj.primitives.map { applySubdivision(it) }
      ModifierKind.BEVEL -> obj.primitives.map { applyBevel(it, params.bevelWidth) }
      ModifierKind.MIRROR -> obj.primitives.map { applyMirror(it, params.mirrorAxis) }
      ModifierKind.SOLIDIFY -> obj.primitives.map { applySolidify(it, params.solidifyThickness) }
      ModifierKind.ARRAY -> obj.primitives.map { applyArray(it, params.arrayCount, params.arrayOffset) }
    }
    obj.copy(primitives = updatedPrims)
  }

  private fun applySubdivision(prim: MeshPrimitive): MeshPrimitive {
    require(prim.triangleCount * 4 <= MAX_MODIFIER_TRIS) {
      "Subdivision exceeds ${MAX_MODIFIER_TRIS} triangle budget (${prim.triangleCount * 4} tris)"
    }
    return SculptEngine.subdivideUniform(prim)
  }

  private fun applyBevel(prim: MeshPrimitive, width: Float): MeshPrimitive {
    val safeW = width.coerceIn(0.01f, 0.45f)
    val (edited, _) = MeshEditor.bevelFaces(prim, emptySet(), safeW)
    return edited
  }

  private fun applyMirror(prim: MeshPrimitive, axis: MirrorAxis): MeshPrimitive {
    val vCount = prim.vertexCount
    val triCount = prim.triangleCount
    require(vCount > 0 && triCount > 0) { "Mesh is empty" }
    require(triCount * 2 <= MAX_MODIFIER_TRIS) {
      "Mirror exceeds $MAX_MODIFIER_TRIS triangle budget"
    }
    val outPos = FloatArray(prim.positions.size * 2)
    val outNorm = FloatArray(vCount * 3 * 2)
    val hasUv = prim.uvs != null && prim.uvs.size >= vCount * 2
    val outUv = if (hasUv) FloatArray(vCount * 2 * 2) else null
    val outIdx = IntArray(prim.indices.size * 2)

    System.arraycopy(prim.positions, 0, outPos, 0, vCount * 3)
    for (i in 0 until vCount) {
      val b = i * 3
      val nx = prim.normals.getOrElse(b) { 0f }
      val ny = prim.normals.getOrElse(b + 1) { 1f }
      val nz = prim.normals.getOrElse(b + 2) { 0f }
      outNorm[b] = nx; outNorm[b + 1] = ny; outNorm[b + 2] = nz
      val m = (vCount + i) * 3
      val px = prim.positions[b]
      val py = prim.positions[b + 1]
      val pz = prim.positions[b + 2]
      when (axis) {
        MirrorAxis.X -> {
          outPos[m] = -px; outPos[m + 1] = py; outPos[m + 2] = pz
          outNorm[m] = -nx; outNorm[m + 1] = ny; outNorm[m + 2] = nz
        }
        MirrorAxis.Y -> {
          outPos[m] = px; outPos[m + 1] = -py; outPos[m + 2] = pz
          outNorm[m] = nx; outNorm[m + 1] = -ny; outNorm[m + 2] = nz
        }
        MirrorAxis.Z -> {
          outPos[m] = px; outPos[m + 1] = py; outPos[m + 2] = -pz
          outNorm[m] = nx; outNorm[m + 1] = ny; outNorm[m + 2] = -nz
        }
      }
      if (outUv != null && prim.uvs != null) {
        outUv[i * 2] = prim.uvs[i * 2]
        outUv[i * 2 + 1] = prim.uvs[i * 2 + 1]
        outUv[(vCount + i) * 2] = prim.uvs[i * 2]
        outUv[(vCount + i) * 2 + 1] = prim.uvs[i * 2 + 1]
      }
    }

    System.arraycopy(prim.indices, 0, outIdx, 0, triCount * 3)
    for (t in 0 until triCount) {
      val b = t * 3
      val a = prim.indices[b].coerceIn(0, vCount - 1)
      val c1 = prim.indices[b + 1].coerceIn(0, vCount - 1)
      val c2 = prim.indices[b + 2].coerceIn(0, vCount - 1)
      val mb = (triCount + t) * 3
      // Flip triangle winding for mirrored half so normals point outward.
      outIdx[mb] = vCount + a
      outIdx[mb + 1] = vCount + c2
      outIdx[mb + 2] = vCount + c1
    }

    return prim.copy(
      id = "${prim.id}_mir_${axis.name}",
      positions = outPos,
      normals = outNorm,
      uvs = outUv,
      indices = outIdx,
    ).let { p -> p.copy(bounds = com.example.engine.math.AABB.fromPositions(p.positions)) }
  }

  private fun applySolidify(prim: MeshPrimitive, thickness: Float): MeshPrimitive {
    val vCount = prim.vertexCount
    val triCount = prim.triangleCount
    require(vCount > 0 && triCount > 0) { "Mesh is empty" }
    val safeThick = thickness.coerceIn(0.005f, 2.0f)
    // Collect boundary edges (edges belonging to exactly 1 triangle) to bridge rim walls.
    val edgeCounts = HashMap<Pair<Int, Int>, Pair<Int, Pair<Int, Int>>>(triCount)
    for (t in 0 until triCount) {
      val b = t * 3
      val i0 = prim.indices[b].coerceIn(0, vCount - 1)
      val i1 = prim.indices[b + 1].coerceIn(0, vCount - 1)
      val i2 = prim.indices[b + 2].coerceIn(0, vCount - 1)
      val directed = arrayOf(i0 to i1, i1 to i2, i2 to i0)
      for ((u, v) in directed) {
        val key = if (u <= v) u to v else v to u
        val existing = edgeCounts[key]
        edgeCounts[key] = if (existing == null) 1 to (u to v) else (existing.first + 1) to existing.second
      }
    }
    val boundary = edgeCounts.values.filter { it.first == 1 }.map { it.second }
    val totalTris = triCount * 2 + boundary.size * 2
    require(totalTris <= MAX_MODIFIER_TRIS) {
      "Solidify exceeds $MAX_MODIFIER_TRIS triangle budget ($totalTris tris)"
    }

    val outPos = FloatArray(vCount * 3 * 2)
    val outNorm = FloatArray(vCount * 3 * 2)
    val hasUv = prim.uvs != null && prim.uvs.size >= vCount * 2
    val outUv = if (hasUv) FloatArray(vCount * 2 * 2) else null

    for (i in 0 until vCount) {
      val b = i * 3
      val px = prim.positions[b]
      val py = prim.positions[b + 1]
      val pz = prim.positions[b + 2]
      val nx = prim.normals.getOrElse(b) { 0f }
      val ny = prim.normals.getOrElse(b + 1) { 1f }
      val nz = prim.normals.getOrElse(b + 2) { 0f }
      val nLen = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
      val ux = if (nLen > 1e-5f) nx / nLen else 0f
      val uy = if (nLen > 1e-5f) ny / nLen else 1f
      val uz = if (nLen > 1e-5f) nz / nLen else 0f

      outPos[b] = px; outPos[b + 1] = py; outPos[b + 2] = pz
      outNorm[b] = ux; outNorm[b + 1] = uy; outNorm[b + 2] = uz
      val m = (vCount + i) * 3
      outPos[m] = px - ux * safeThick
      outPos[m + 1] = py - uy * safeThick
      outPos[m + 2] = pz - uz * safeThick
      outNorm[m] = -ux; outNorm[m + 1] = -uy; outNorm[m + 2] = -uz
      if (outUv != null && prim.uvs != null) {
        outUv[i * 2] = prim.uvs[i * 2]; outUv[i * 2 + 1] = prim.uvs[i * 2 + 1]
        outUv[(vCount + i) * 2] = prim.uvs[i * 2]; outUv[(vCount + i) * 2 + 1] = prim.uvs[i * 2 + 1]
      }
    }

    val outIdx = IntArray(totalTris * 3)
    var cursor = 0
    for (t in 0 until triCount) {
      val b = t * 3
      outIdx[cursor++] = prim.indices[b].coerceIn(0, vCount - 1)
      outIdx[cursor++] = prim.indices[b + 1].coerceIn(0, vCount - 1)
      outIdx[cursor++] = prim.indices[b + 2].coerceIn(0, vCount - 1)
    }
    for (t in 0 until triCount) {
      val b = t * 3
      val a = prim.indices[b].coerceIn(0, vCount - 1)
      val c1 = prim.indices[b + 1].coerceIn(0, vCount - 1)
      val c2 = prim.indices[b + 2].coerceIn(0, vCount - 1)
      outIdx[cursor++] = vCount + a
      outIdx[cursor++] = vCount + c2
      outIdx[cursor++] = vCount + c1
    }
    for ((u, v) in boundary) {
      val u2 = vCount + u
      val v2 = vCount + v
      outIdx[cursor++] = v; outIdx[cursor++] = u; outIdx[cursor++] = u2
      outIdx[cursor++] = v; outIdx[cursor++] = u2; outIdx[cursor++] = v2
    }

    return prim.copy(
      id = "${prim.id}_sol",
      positions = outPos,
      normals = outNorm,
      uvs = outUv,
      indices = outIdx,
    ).let { p -> p.copy(bounds = com.example.engine.math.AABB.fromPositions(p.positions)) }
  }

  private fun applyArray(prim: MeshPrimitive, rawCount: Int, offset: Vec3): MeshPrimitive {
    val count = rawCount.coerceIn(2, 12)
    val vCount = prim.vertexCount
    val triCount = prim.triangleCount
    require(vCount > 0 && triCount > 0) { "Mesh is empty" }
    require(triCount * count <= MAX_MODIFIER_TRIS) {
      "Array ($count copies) exceeds $MAX_MODIFIER_TRIS triangle budget"
    }
    val safeOffset = if (abs(offset.x) + abs(offset.y) + abs(offset.z) < 0.001f) Vec3(1.5f, 0f, 0f) else offset
    val outPos = FloatArray(vCount * 3 * count)
    val outNorm = FloatArray(vCount * 3 * count)
    val hasUv = prim.uvs != null && prim.uvs.size >= vCount * 2
    val outUv = if (hasUv) FloatArray(vCount * 2 * count) else null
    val outIdx = IntArray(triCount * 3 * count)

    for (k in 0 until count) {
      val dx = safeOffset.x * k
      val dy = safeOffset.y * k
      val dz = safeOffset.z * k
      val vBase = k * vCount
      for (i in 0 until vCount) {
        val src = i * 3
        val dst = (vBase + i) * 3
        outPos[dst] = prim.positions[src] + dx
        outPos[dst + 1] = prim.positions[src + 1] + dy
        outPos[dst + 2] = prim.positions[src + 2] + dz
        outNorm[dst] = prim.normals.getOrElse(src) { 0f }
        outNorm[dst + 1] = prim.normals.getOrElse(src + 1) { 1f }
        outNorm[dst + 2] = prim.normals.getOrElse(src + 2) { 0f }
        if (outUv != null && prim.uvs != null) {
          outUv[(vBase + i) * 2] = prim.uvs[i * 2]
          outUv[(vBase + i) * 2 + 1] = prim.uvs[i * 2 + 1]
        }
      }
      val iBase = k * triCount * 3
      for (j in 0 until triCount * 3) {
        outIdx[iBase + j] = prim.indices[j].coerceIn(0, vCount - 1) + vBase
      }
    }

    return prim.copy(
      id = "${prim.id}_arr_$count",
      positions = outPos,
      normals = outNorm,
      uvs = outUv,
      indices = outIdx,
    ).let { p -> p.copy(bounds = com.example.engine.math.AABB.fromPositions(p.positions)) }
  }
}

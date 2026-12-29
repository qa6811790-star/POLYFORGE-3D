package com.example.engine.modeling

import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Ray
import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SkinData
import com.example.engine.scene.Transform
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure non-destructive 3D mesh modeling & editing operations for POLYFORGE 3D.
 * Always returns new immutable MeshPrimitive / SceneObject instances so Undo/Redo
 * and original imported GLB/GLTF data remain safely preserved.
 */
object MeshEditor {

  private const val MAX_MODELING_OUTPUT_TRIS = 60_000

  /**
   * Extrudes selected faces (or all faces if none selected) outward along their face normals.
   */
  fun extrudeFaces(
    prim: MeshPrimitive,
    selectedFaces: Set<Int>,
    distance: Float = 0.32f,
  ): Pair<MeshPrimitive, Set<Int>> {
    val triCount = prim.triangleCount
    val vCount = prim.vertexCount
    if (triCount == 0 || vCount == 0 || prim.positions.size < vCount * 3) return prim to emptySet()
    val faces = if (selectedFaces.isEmpty()) (0 until triCount).toSet() else selectedFaces.filter { it in 0 until triCount }.toSet()
    if (faces.isEmpty()) return prim to emptySet()
    if (triCount + faces.size * 6L > MAX_MODELING_OUTPUT_TRIS) return prim to emptySet()

    val pos = prim.positions.toMutableList()
    val norm = normalizedArrayCopy(prim.normals, vCount * 3).toMutableList()
    val uv = prim.uvs?.takeIf { it.size >= vCount * 2 }?.toMutableList() ?: MutableList(vCount * 2) { 0f }
    val idx = ArrayList<Int>(prim.indices.size + faces.size * 18)
    val newSelectedFaces = linkedSetOf<Int>()

    for (t in 0 until triCount) {
      val i0 = prim.indices[t * 3]
      val i1 = prim.indices[t * 3 + 1]
      val i2 = prim.indices[t * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue

      if (t !in faces) {
        idx.add(i0); idx.add(i1); idx.add(i2)
        continue
      }

      val p0 = readVec3(prim.positions, i0)
      val p1 = readVec3(prim.positions, i1)
      val p2 = readVec3(prim.positions, i2)
      val faceNormal = (p1 - p0).cross(p2 - p0).normalized().let {
        if (it.lengthSq() < 1e-6f) Vec3.UP else it
      }
      val offset = faceNormal * distance

      val n0 = addVertex(pos, norm, uv, p0 + offset, faceNormal, readUv(uv, i0))
      val n1 = addVertex(pos, norm, uv, p1 + offset, faceNormal, readUv(uv, i1))
      val n2 = addVertex(pos, norm, uv, p2 + offset, faceNormal, readUv(uv, i2))

      // Extruded cap triangle
      newSelectedFaces.add(idx.size / 3)
      idx.add(n0); idx.add(n1); idx.add(n2)

      // 3 side wall quads (6 tris) connecting original base edges to extruded cap
      addQuad(pos, norm, uv, idx, p0, p1, p1 + offset, p0 + offset)
      addQuad(pos, norm, uv, idx, p1, p2, p2 + offset, p1 + offset)
      addQuad(pos, norm, uv, idx, p2, p0, p0 + offset, p2 + offset)
    }

    val newPrim = prim.copy(
      id = "prim_ext_${UUID.randomUUID().toString().take(8)}",
      positions = pos.toFloatArray(),
      normals = norm.toFloatArray(),
      uvs = uv.toFloatArray(),
      indices = idx.toIntArray(),
      bounds = AABB.fromPositions(pos.toFloatArray()),
      jointIndices = null,
      jointWeights = null,
    )
    return newPrim to newSelectedFaces
  }

  /**
   * Insets selected faces toward each face centroid, creating crisp surrounding border quads.
   */
  fun insetFaces(
    prim: MeshPrimitive,
    selectedFaces: Set<Int>,
    amount: Float = 0.24f,
  ): Pair<MeshPrimitive, Set<Int>> {
    val triCount = prim.triangleCount
    val vCount = prim.vertexCount
    if (triCount == 0 || vCount == 0 || prim.positions.size < vCount * 3) return prim to emptySet()
    val faces = if (selectedFaces.isEmpty()) (0 until triCount).toSet() else selectedFaces.filter { it in 0 until triCount }.toSet()
    if (faces.isEmpty()) return prim to emptySet()
    if (triCount + faces.size * 6L > MAX_MODELING_OUTPUT_TRIS) return prim to emptySet()
    val k = amount.coerceIn(0.05f, 0.72f)

    val pos = prim.positions.toMutableList()
    val norm = normalizedArrayCopy(prim.normals, vCount * 3).toMutableList()
    val uv = prim.uvs?.takeIf { it.size >= vCount * 2 }?.toMutableList() ?: MutableList(vCount * 2) { 0f }
    val idx = ArrayList<Int>(prim.indices.size + faces.size * 18)
    val newSelectedFaces = linkedSetOf<Int>()

    for (t in 0 until triCount) {
      val i0 = prim.indices[t * 3]
      val i1 = prim.indices[t * 3 + 1]
      val i2 = prim.indices[t * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue

      if (t !in faces) {
        idx.add(i0); idx.add(i1); idx.add(i2)
        continue
      }

      val p0 = readVec3(prim.positions, i0)
      val p1 = readVec3(prim.positions, i1)
      val p2 = readVec3(prim.positions, i2)
      val center = (p0 + p1 + p2) / 3f
      val fn = (p1 - p0).cross(p2 - p0).normalized().let {
        if (it.lengthSq() < 1e-6f) Vec3.UP else it
      }

      val ip0 = Vec3.lerp(p0, center, k)
      val ip1 = Vec3.lerp(p1, center, k)
      val ip2 = Vec3.lerp(p2, center, k)

      val uv0 = readUv(uv, i0); val uv1 = readUv(uv, i1); val uv2 = readUv(uv, i2)
      val uvc = ((uv0.first + uv1.first + uv2.first) / 3f) to ((uv0.second + uv1.second + uv2.second) / 3f)

      val v0 = addVertex(pos, norm, uv, ip0, fn, lerpUv(uv0, uvc, k))
      val v1 = addVertex(pos, norm, uv, ip1, fn, lerpUv(uv1, uvc, k))
      val v2 = addVertex(pos, norm, uv, ip2, fn, lerpUv(uv2, uvc, k))

      newSelectedFaces.add(idx.size / 3)
      idx.add(v0); idx.add(v1); idx.add(v2)

      // Border frame quads
      addQuad(pos, norm, uv, idx, p0, p1, ip1, ip0, fn)
      addQuad(pos, norm, uv, idx, p1, p2, ip2, ip1, fn)
      addQuad(pos, norm, uv, idx, p2, p0, ip0, ip2, fn)
    }

    val newPrim = prim.copy(
      id = "prim_ins_${UUID.randomUUID().toString().take(8)}",
      positions = pos.toFloatArray(),
      normals = norm.toFloatArray(),
      uvs = uv.toFloatArray(),
      indices = idx.toIntArray(),
      bounds = AABB.fromPositions(pos.toFloatArray()),
      jointIndices = null,
      jointWeights = null,
    )
    return newPrim to newSelectedFaces
  }

  /**
   * Bevels selected faces (or whole mesh) by chamfering inward and lifting slightly along face normals.
   */
  fun bevelFaces(
    prim: MeshPrimitive,
    selectedFaces: Set<Int>,
    insetAmount: Float = 0.16f,
    liftDistance: Float = 0.12f,
  ): Pair<MeshPrimitive, Set<Int>> {
    val triCount = prim.triangleCount
    val vCount = prim.vertexCount
    if (triCount == 0 || vCount == 0 || prim.positions.size < vCount * 3) return prim to emptySet()
    val faces = if (selectedFaces.isEmpty()) (0 until triCount).toSet() else selectedFaces.filter { it in 0 until triCount }.toSet()
    if (faces.isEmpty()) return prim to emptySet()
    if (triCount + faces.size * 6L > MAX_MODELING_OUTPUT_TRIS) return prim to emptySet()
    val k = insetAmount.coerceIn(0.05f, 0.5f)

    val pos = prim.positions.toMutableList()
    val norm = normalizedArrayCopy(prim.normals, vCount * 3).toMutableList()
    val uv = prim.uvs?.takeIf { it.size >= vCount * 2 }?.toMutableList() ?: MutableList(vCount * 2) { 0f }
    val idx = ArrayList<Int>(prim.indices.size + faces.size * 18)
    val newSelectedFaces = linkedSetOf<Int>()

    for (t in 0 until triCount) {
      val i0 = prim.indices[t * 3]
      val i1 = prim.indices[t * 3 + 1]
      val i2 = prim.indices[t * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue

      if (t !in faces) {
        idx.add(i0); idx.add(i1); idx.add(i2)
        continue
      }

      val p0 = readVec3(prim.positions, i0)
      val p1 = readVec3(prim.positions, i1)
      val p2 = readVec3(prim.positions, i2)
      val center = (p0 + p1 + p2) / 3f
      val fn = (p1 - p0).cross(p2 - p0).normalized().let {
        if (it.lengthSq() < 1e-6f) Vec3.UP else it
      }
      val lift = fn * liftDistance

      val bp0 = Vec3.lerp(p0, center, k) + lift
      val bp1 = Vec3.lerp(p1, center, k) + lift
      val bp2 = Vec3.lerp(p2, center, k) + lift

      val uv0 = readUv(uv, i0); val uv1 = readUv(uv, i1); val uv2 = readUv(uv, i2)
      val uvc = ((uv0.first + uv1.first + uv2.first) / 3f) to ((uv0.second + uv1.second + uv2.second) / 3f)

      val v0 = addVertex(pos, norm, uv, bp0, fn, lerpUv(uv0, uvc, k))
      val v1 = addVertex(pos, norm, uv, bp1, fn, lerpUv(uv1, uvc, k))
      val v2 = addVertex(pos, norm, uv, bp2, fn, lerpUv(uv2, uvc, k))

      newSelectedFaces.add(idx.size / 3)
      idx.add(v0); idx.add(v1); idx.add(v2)

      // Angled chamfer quads
      addQuad(pos, norm, uv, idx, p0, p1, bp1, bp0)
      addQuad(pos, norm, uv, idx, p1, p2, bp2, bp1)
      addQuad(pos, norm, uv, idx, p2, p0, bp0, bp2)
    }

    val newPrim = prim.copy(
      id = "prim_bev_${UUID.randomUUID().toString().take(8)}",
      positions = pos.toFloatArray(),
      normals = norm.toFloatArray(),
      uvs = uv.toFloatArray(),
      indices = idx.toIntArray(),
      bounds = AABB.fromPositions(pos.toFloatArray()),
      jointIndices = null,
      jointWeights = null,
    )
    return newPrim to newSelectedFaces
  }

  /**
   * Translates selected vertex indices in local space and recomputes smooth normals & bounds.
   */
  fun translateVertices(
    prim: MeshPrimitive,
    vertexIndices: Set<Int>,
    delta: Vec3,
  ): MeshPrimitive {
    if (vertexIndices.isEmpty()) return prim
    val nextPos = prim.positions.copyOf()
    val movedCoords = vertexIndices.mapNotNull { vi ->
      val b = vi * 3
      if (b + 2 < nextPos.size) Triple(nextPos[b], nextPos[b + 1], nextPos[b + 2]) else null
    }.toSet()

    // Move coincident seam vertices together so cubes/cylinders don't tear open when dragging a corner!
    var v = 0
    while (v < prim.vertexCount) {
      val b = v * 3
      val coord = Triple(prim.positions[b], prim.positions[b + 1], prim.positions[b + 2])
      if (v in vertexIndices || coord in movedCoords) {
        nextPos[b] += delta.x
        nextPos[b + 1] += delta.y
        nextPos[b + 2] += delta.z
      }
      v++
    }
    val nextNormals = recomputeNormals(nextPos, prim.indices)
    return prim.copy(
      id = "prim_edit_${UUID.randomUUID().toString().take(8)}",
      positions = nextPos,
      normals = nextNormals,
      bounds = AABB.fromPositions(nextPos),
    )
  }

  /**
   * Combines 2+ selected mesh objects into a single multi-primitive SceneObject
   * preserving world transforms, UVs, and materials.
   */
  fun combineObjects(scene: SceneData, selectedIds: Set<String>): Pair<SceneData, String>? {
    val targets = scene.objects.filter { it.id in selectedIds && it.type == ObjectType.MESH && it.primitives.isNotEmpty() }
    if (targets.size < 2) return null

    val cache = mutableMapOf<String, FloatArray>()
    val mergedPrims = mutableListOf<MeshPrimitive>()
    var centerSum = Vec3.ZERO
    for (obj in targets) {
      centerSum += Mat4.decomposeTranslation(scene.worldMatrix(obj.id, cache))
    }
    val pivot = centerSum / targets.size.toFloat()

    for (obj in targets) {
      val world = scene.worldMatrix(obj.id, cache)
      for (prim in obj.primitives) {
        val bakedPos = FloatArray(prim.positions.size)
        val bakedNorm = FloatArray(prim.positions.size)
        var i = 0
        while (i + 2 < prim.positions.size) {
          val wp = Mat4.transformPoint(world, Vec3(prim.positions[i], prim.positions[i + 1], prim.positions[i + 2])) - pivot
          bakedPos[i] = wp.x; bakedPos[i + 1] = wp.y; bakedPos[i + 2] = wp.z
          val nx = if (i + 2 < prim.normals.size) prim.normals[i] else 0f
          val ny = if (i + 2 < prim.normals.size) prim.normals[i + 1] else 1f
          val nz = if (i + 2 < prim.normals.size) prim.normals[i + 2] else 0f
          val wn = Mat4.transformDirection(world, Vec3(nx, ny, nz)).normalized()
          bakedNorm[i] = wn.x; bakedNorm[i + 1] = wn.y; bakedNorm[i + 2] = wn.z
          i += 3
        }
        mergedPrims.add(
          prim.copy(
            id = "prim_comb_${UUID.randomUUID().toString().take(8)}",
            positions = bakedPos,
            normals = bakedNorm,
            bounds = AABB.fromPositions(bakedPos),
            materialId = prim.materialId ?: obj.materialId,
            jointIndices = null,
            jointWeights = null,
          )
        )
      }
    }

    val combinedId = "obj_comb_${UUID.randomUUID().toString().take(8)}"
    val combinedObj = SceneObject(
      id = combinedId,
      name = "${targets.first().name} Combined",
      type = ObjectType.MESH,
      transform = Transform(position = pivot),
      primitives = mergedPrims,
      materialId = mergedPrims.firstOrNull()?.materialId,
    )
    val removeIds = targets.map { it.id }.toSet()
    val nextObjects = scene.objects.filterNot { it.id in removeIds } + combinedObj
    return scene.copy(objects = nextObjects) to combinedId
  }

  /**
   * Separates a multi-primitive object into individual objects, OR separates selected faces
   * into a new standalone object.
   */
  fun separateObject(
    scene: SceneData,
    objectId: String,
    selectedFaces: Set<Int> = emptySet(),
  ): Pair<SceneData, String>? {
    val obj = scene.findObject(objectId) ?: return null
    if (obj.primitives.isEmpty()) return null

    // Case 1: Split selected faces out of primary primitive
    if (selectedFaces.isNotEmpty() && obj.primitives.first().triangleCount > selectedFaces.size) {
      val prim = obj.primitives.first()
      val (keepPrim, splitPrim) = splitFaces(prim, selectedFaces)
      val newObjId = "obj_sep_${UUID.randomUUID().toString().take(8)}"
      val newObj = obj.copy(
        id = newObjId,
        name = "${obj.name} Part",
        primitives = listOf(splitPrim),
        transform = obj.transform.copy(position = obj.transform.position + Vec3(0.35f, 0f, 0f)),
        materialId = splitPrim.materialId ?: obj.materialId,
      )
      val updatedObj = obj.copy(primitives = listOf(keepPrim) + obj.primitives.drop(1))
      val nextObjects = scene.objects.map { if (it.id == objectId) updatedObj else it } + newObj
      return scene.copy(objects = nextObjects) to newObjId
    }

    // Case 2: Split multi-primitive mesh into separate objects
    if (obj.primitives.size < 2) return null
    val newObjects = obj.primitives.mapIndexed { idx, prim ->
      SceneObject(
        id = "obj_sep_${UUID.randomUUID().toString().take(8)}_$idx",
        name = "${obj.name}_${idx + 1}",
        type = ObjectType.MESH,
        parentId = obj.parentId,
        transform = obj.transform,
        primitives = listOf(prim.copy(id = "prim_sep_${UUID.randomUUID().toString().take(8)}")),
        materialId = prim.materialId ?: obj.materialId,
      )
    }
    val nextObjects = scene.objects.filterNot { it.id == objectId } + newObjects
    return scene.copy(objects = nextObjects) to newObjects.first().id
  }

  private fun splitFaces(prim: MeshPrimitive, selectedFaces: Set<Int>): Pair<MeshPrimitive, MeshPrimitive> {
    val keepIdx = ArrayList<Int>()
    val splitIdx = ArrayList<Int>()
    for (t in 0 until prim.triangleCount) {
      val dst = if (t in selectedFaces) splitIdx else keepIdx
      dst.add(prim.indices[t * 3])
      dst.add(prim.indices[t * 3 + 1])
      dst.add(prim.indices[t * 3 + 2])
    }
    val keep = compactMesh(prim, keepIdx.toIntArray())
    val split = compactMesh(prim, splitIdx.toIntArray())
    return keep to split
  }

  private fun compactMesh(prim: MeshPrimitive, subIndices: IntArray): MeshPrimitive {
    val remap = HashMap<Int, Int>()
    val pos = ArrayList<Float>()
    val norm = ArrayList<Float>()
    val uv = ArrayList<Float>()
    val newIdx = IntArray(subIndices.size)

    val vCount = prim.vertexCount
    for (i in subIndices.indices) {
      val oldV = subIndices[i]
      if (oldV !in 0 until vCount) {
        newIdx[i] = 0
        continue
      }
      newIdx[i] = remap.getOrPut(oldV) {
        val nextId = pos.size / 3
        val b = oldV * 3
        pos.add(prim.positions[b]); pos.add(prim.positions[b + 1]); pos.add(prim.positions[b + 2])
        if (b + 2 < prim.normals.size) {
          norm.add(prim.normals[b]); norm.add(prim.normals[b + 1]); norm.add(prim.normals[b + 2])
        } else {
          norm.add(0f); norm.add(1f); norm.add(0f)
        }
        if (prim.uvs != null && oldV * 2 + 1 < prim.uvs.size) {
          uv.add(prim.uvs[oldV * 2]); uv.add(prim.uvs[oldV * 2 + 1])
        } else {
          uv.add(0f); uv.add(0f)
        }
        nextId
      }
    }
    val posArr = pos.toFloatArray()
    return prim.copy(
      id = "prim_cmp_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = norm.toFloatArray(),
      uvs = uv.toFloatArray(),
      indices = newIdx,
      bounds = AABB.fromPositions(posArr),
      jointIndices = null,
      jointWeights = null,
    )
  }

  /**
   * Ray-triangle Möller–Trumbore picker for Face selection mode. Returns closest hit face index.
   */
  fun pickTriangleFace(ray: Ray, prim: MeshPrimitive, worldMatrix: FloatArray): Int? {
    val inv = Mat4.invert(worldMatrix) ?: return null
    val localOrigin = Mat4.transformPoint(inv, ray.origin)
    val localDir = Mat4.transformDirection(inv, ray.direction).normalized()
    var bestFace: Int? = null
    var bestT = Float.MAX_VALUE

    val vCount = prim.vertexCount
    if (vCount <= 0) return null
    for (f in 0 until prim.triangleCount) {
      val i0 = prim.indices[f * 3]
      val i1 = prim.indices[f * 3 + 1]
      val i2 = prim.indices[f * 3 + 2]
      if (i0 !in 0 until vCount || i1 !in 0 until vCount || i2 !in 0 until vCount) continue
      val v0 = readVec3(prim.positions, i0)
      val v1 = readVec3(prim.positions, i1)
      val v2 = readVec3(prim.positions, i2)
      val e1 = v1 - v0
      val e2 = v2 - v0
      val h = localDir.cross(e2)
      val a = e1.dot(h)
      if (abs(a) < 1e-6f) continue
      val invA = 1f / a
      val s = localOrigin - v0
      val u = invA * s.dot(h)
      if (u < 0f || u > 1f) continue
      val q = s.cross(e1)
      val v = invA * localDir.dot(q)
      if (v < 0f || u + v > 1f) continue
      val t = invA * e2.dot(q)
      if (t > 1e-4f && t < bestT) {
        bestT = t
        bestFace = f
      }
    }
    return bestFace
  }

  /**
   * Computes CPU-skinned vertex positions & normals for a skinned glTF primitive.
   */
  fun computeSkinnedArrays(
    prim: MeshPrimitive,
    skin: SkinData,
    meshWorldInv: FloatArray,
    scene: SceneData,
    worldCache: MutableMap<String, FloatArray>,
  ): Pair<FloatArray, FloatArray>? {
    val jIdx = prim.jointIndices ?: return null
    val jWgt = prim.jointWeights ?: return null
    val jointCount = skin.jointObjectIds.size
    if (jointCount == 0) return null

    // Compute palette matrices: meshWorldInv * jointWorld * inverseBind
    val jointMats = Array(jointCount) { j ->
      val jWorld = scene.worldMatrix(skin.jointObjectIds[j], worldCache)
      val invBind = skin.inverseBindMatrices.getOrNull(j) ?: Mat4.identity()
      Mat4.multiply(meshWorldInv, Mat4.multiply(jWorld, invBind))
    }

    val vCount = prim.vertexCount
    if (vCount <= 0) return null
    if (prim.positions.size < vCount * 3 || prim.normals.size < vCount * 3) return null
    if (jIdx.size < vCount * 4 || jWgt.size < vCount * 4) return null

    val outPos = FloatArray(prim.positions.size)
    val outNorm = FloatArray(prim.normals.size)

    for (v in 0 until vCount) {
      val b3 = v * 3
      val b4 = v * 4
      val px = prim.positions[b3]; val py = prim.positions[b3 + 1]; val pz = prim.positions[b3 + 2]
      val nx = prim.normals[b3]; val ny = prim.normals[b3 + 1]; val nz = prim.normals[b3 + 2]

      var rx = 0f; var ry = 0f; var rz = 0f
      var rnx = 0f; var rny = 0f; var rnz = 0f
      var totalW = 0f

      for (k in 0 until 4) {
        val w = jWgt[b4 + k]
        if (w <= 0.0001f) continue
        val ji = jIdx[b4 + k].coerceIn(0, jointCount - 1)
        val m = jointMats[ji]
        rx += (m[0] * px + m[4] * py + m[8] * pz + m[12]) * w
        ry += (m[1] * px + m[5] * py + m[9] * pz + m[13]) * w
        rz += (m[2] * px + m[6] * py + m[10] * pz + m[14]) * w
        rnx += (m[0] * nx + m[4] * ny + m[8] * nz) * w
        rny += (m[1] * nx + m[5] * ny + m[9] * nz) * w
        rnz += (m[2] * nx + m[6] * ny + m[10] * nz) * w
        totalW += w
      }
      if (totalW > 1e-4f) {
        outPos[b3] = rx; outPos[b3 + 1] = ry; outPos[b3 + 2] = rz
        val nLen = sqrt(rnx * rnx + rny * rny + rnz * rnz)
        if (nLen > 1e-5f) {
          outNorm[b3] = rnx / nLen; outNorm[b3 + 1] = rny / nLen; outNorm[b3 + 2] = rnz / nLen
        } else {
          outNorm[b3] = nx; outNorm[b3 + 1] = ny; outNorm[b3 + 2] = nz
        }
      } else {
        outPos[b3] = px; outPos[b3 + 1] = py; outPos[b3 + 2] = pz
        outNorm[b3] = nx; outNorm[b3 + 1] = ny; outNorm[b3 + 2] = nz
      }
    }
    return outPos to outNorm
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
    normalOverride: Vec3? = null,
  ) {
    val n = normalOverride ?: (b - a).cross(c - a).normalized().let {
      if (it.lengthSq() < 1e-6f) Vec3.UP else it
    }
    val i0 = addVertex(pos, norm, uv, a, n, 0f to 1f)
    val i1 = addVertex(pos, norm, uv, b, n, 1f to 1f)
    val i2 = addVertex(pos, norm, uv, c, n, 1f to 0f)
    val i3 = addVertex(pos, norm, uv, d, n, 0f to 0f)
    idx.add(i0); idx.add(i1); idx.add(i2)
    idx.add(i0); idx.add(i2); idx.add(i3)
  }

  private fun addVertex(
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

  private fun normalizedArrayCopy(src: FloatArray, expectedLen: Int): FloatArray {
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

  private fun lerpUv(a: Pair<Float, Float>, b: Pair<Float, Float>, k: Float): Pair<Float, Float> =
    (a.first + (b.first - a.first) * k) to (a.second + (b.second - a.second) * k)

  private fun recomputeNormals(positions: FloatArray, indices: IntArray): FloatArray {
    val normals = FloatArray(positions.size)
    var i = 0
    while (i + 2 < indices.size) {
      val r0 = indices[i]
      val r1 = indices[i + 1]
      val r2 = indices[i + 2]
      val i0 = r0 * 3
      val i1 = r1 * 3
      val i2 = r2 * 3
      if (r0 >= 0 && r1 >= 0 && r2 >= 0 && i0 + 2 < positions.size && i1 + 2 < positions.size && i2 + 2 < positions.size) {
        val ax = positions[i1] - positions[i0]
        val ay = positions[i1 + 1] - positions[i0 + 1]
        val az = positions[i1 + 2] - positions[i0 + 2]
        val bx = positions[i2] - positions[i0]
        val by = positions[i2 + 1] - positions[i0 + 1]
        val bz = positions[i2 + 2] - positions[i0 + 2]
        val nx = ay * bz - az * by
        val ny = az * bx - ax * bz
        val nz = ax * by - ay * bx
        normals[i0] += nx; normals[i0 + 1] += ny; normals[i0 + 2] += nz
        normals[i1] += nx; normals[i1 + 1] += ny; normals[i1 + 2] += nz
        normals[i2] += nx; normals[i2 + 1] += ny; normals[i2 + 2] += nz
      }
      i += 3
    }
    var v = 0
    while (v + 2 < normals.size) {
      val len = sqrt(normals[v] * normals[v] + normals[v + 1] * normals[v + 1] + normals[v + 2] * normals[v + 2])
      if (len > 1e-6f) {
        normals[v] /= len; normals[v + 1] /= len; normals[v + 2] /= len
      } else {
        normals[v] = 0f; normals[v + 1] = 1f; normals[v + 2] = 0f
      }
      v += 3
    }
    return normals
  }
}

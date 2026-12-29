package com.example.engine.rig

import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SkinData
import com.example.engine.scene.Transform
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

enum class RigControlMode(val label: String) {
  FK("FK"),
  IK("IK"),
}

enum class RigEditorMode(val label: String) {
  EDIT("Edit"),
  POSE("Pose"),
  WEIGHT_PAINT("Weights"),
}

enum class BoneConstraintType(val label: String) {
  LIMIT_ROTATION("Limit Rot"),
  COPY_ROTATION("Copy Rot"),
  LOOK_AT("Look At"),
}

data class BoneConstraint(
  val id: String = "cst_${UUID.randomUUID().toString().take(8)}",
  val boneId: String,
  val type: BoneConstraintType,
  val targetBoneId: String? = null,
  val minDeg: Float = -60f,
  val maxDeg: Float = 60f,
  val influence: Float = 1.0f,
)

data class VertexGroupSummary(
  val boneId: String,
  val boneName: String,
  val jointIndex: Int,
  val vertexCount: Int,
  val maxWeight: Float,
  val averageWeight: Float,
)

data class SavedPose(
  val id: String = "pose_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val boneRotations: Map<String, Vec3>,
  val bonePositions: Map<String, Vec3> = emptyMap(),
)

data class RigDeformationReport(
  val passed: Boolean,
  val testedBoneName: String,
  val deformedVertices: Int,
  val maxDisplacement: Float,
  val message: String,
)

data class RigSettings(
  val poseMode: Boolean = false,
  val editorMode: RigEditorMode = RigEditorMode.POSE,
  val controlMode: RigControlMode = RigControlMode.FK,
  val ikFkBlend: Float = 0f,
  val weightPaintMode: Boolean = false,
  val paintBoneId: String? = null,
  val weightBrushRadius: Float = 0.45f,
  val weightBrushStrength: Float = 0.65f,
  val weightAddMode: Boolean = true,
  val ikTargetPos: Vec3 = Vec3(0.7f, 1.25f, 0.35f),
  val constraints: List<BoneConstraint> = emptyList(),
)

/**
 * Real skeletal rigging, humanoid armature builder, automatic vertex skinning,
 * analytical 2-bone IK solver, weight painting, and JSON save/load for POLYFORGE 3D.
 */
object RiggingEngine {

  /**
   * Creates a full humanoid skeleton hierarchy (Root, Spine, Chest, Neck, Head, Arms,
   * Hands, Fingers, Legs, Feet) plus SkinData with valid inverse bind matrices.
   */
  fun createHumanArmature(name: String = "HumanArmature", baseOffset: Vec3 = Vec3.ZERO): Pair<List<SceneObject>, SkinData> {
    val prefix = "bone_${UUID.randomUUID().toString().take(5)}"
    val created = mutableListOf<SceneObject>()
    val jointIds = mutableListOf<String>()

    fun bone(key: String, label: String, parentId: String?, pos: Vec3): SceneObject {
      val obj = SceneObject(
        id = "${prefix}_$key",
        name = label,
        type = ObjectType.BONE,
        parentId = parentId,
        transform = Transform(position = pos),
      )
      created.add(obj)
      jointIds.add(obj.id)
      return obj
    }

    val root = bone("root", "Root", null, baseOffset)
    val pelvis = bone("pelvis", "Pelvis", root.id, Vec3(0f, 0.96f, 0f))
    val spine = bone("spine", "Spine", pelvis.id, Vec3(0f, 0.22f, 0f))
    val chest = bone("chest", "Chest", spine.id, Vec3(0f, 0.26f, 0f))
    val neck = bone("neck", "Neck", chest.id, Vec3(0f, 0.22f, 0f))
    bone("head", "Head", neck.id, Vec3(0f, 0.16f, 0f))

    // Arms + Hands + Fingers (L / R)
    for ((side, s) in listOf("L" to 1f, "R" to -1f)) {
      val clav = bone("clav_$side", "Clavicle_$side", chest.id, Vec3(0.10f * s, 0.16f, 0f))
      val upper = bone("upperarm_$side", "UpperArm_$side", clav.id, Vec3(0.16f * s, 0f, 0f))
      val fore = bone("forearm_$side", "Forearm_$side", upper.id, Vec3(0.28f * s, 0f, 0f))
      val hand = bone("hand_$side", "Hand_$side", fore.id, Vec3(0.26f * s, 0f, 0f))
      bone("thumb_$side", "Thumb_$side", hand.id, Vec3(0.05f * s, -0.02f, 0.05f))
      bone("index_$side", "Index_$side", hand.id, Vec3(0.09f * s, 0f, 0.02f))
      bone("middle_$side", "Middle_$side", hand.id, Vec3(0.10f * s, 0f, -0.01f))
      bone("pinky_$side", "Pinky_$side", hand.id, Vec3(0.08f * s, 0f, -0.04f))
    }

    // Legs + Feet + Toes (L / R)
    for ((side, s) in listOf("L" to 1f, "R" to -1f)) {
      val thigh = bone("thigh_$side", "Thigh_$side", pelvis.id, Vec3(0.11f * s, -0.04f, 0f))
      val calf = bone("calf_$side", "Calf_$side", thigh.id, Vec3(0f, -0.44f, 0f))
      val foot = bone("foot_$side", "Foot_$side", calf.id, Vec3(0f, -0.42f, 0f))
      bone("toe_$side", "Toe_$side", foot.id, Vec3(0f, -0.04f, 0.16f))
    }

    // Compute exact inverse bind matrices from rest world transforms
    val tempScene = SceneData(objects = created)
    val worldCache = mutableMapOf<String, FloatArray>()
    val invBind = jointIds.map { jid ->
      val wm = tempScene.worldMatrix(jid, worldCache)
      Mat4.invert(wm) ?: Mat4.identity()
    }

    val skin = SkinData(
      id = "skin_${UUID.randomUUID().toString().take(8)}",
      name = name,
      jointObjectIds = jointIds,
      inverseBindMatrices = invBind,
    )
    return created to skin
  }

  /**
   * Automatically binds a mesh to a SkinData armature using smooth inverse-distance weights
   * (top 4 bones per vertex, normalized to sum to 1.0).
   */
  fun bindMeshToArmature(
    meshObj: SceneObject,
    scene: SceneData,
    skin: SkinData,
  ): SceneObject {
    if (meshObj.primitives.isEmpty() || skin.jointObjectIds.isEmpty()) return meshObj
    val worldCache = mutableMapOf<String, FloatArray>()
    val meshWorld = scene.worldMatrix(meshObj.id, worldCache)
    val jointPositions = skin.jointObjectIds.map { jid ->
      Mat4.decomposeTranslation(scene.worldMatrix(jid, worldCache))
    }

    val boundPrims = meshObj.primitives.map { prim ->
      val vCount = prim.vertexCount
      val jIndices = IntArray(vCount * 4)
      val jWeights = FloatArray(vCount * 4)
      val scored = ArrayList<Pair<Int, Float>>(jointPositions.size)

      for (v in 0 until vCount) {
        val b = v * 3
        val wp = Mat4.transformPoint(meshWorld, Vec3(prim.positions[b], prim.positions[b + 1], prim.positions[b + 2]))
        scored.clear()
        for (j in jointPositions.indices) {
          val distSq = (wp - jointPositions[j]).lengthSq()
          val w = 1f / (distSq + 0.03f).let { it * it }
          scored.add(j to w)
        }
        scored.sortByDescending { it.second }
        val top = scored.take(4)
        val sum = top.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(1e-6f)
        for (k in 0 until 4) {
          val pair = top.getOrNull(k)
          jIndices[v * 4 + k] = pair?.first ?: 0
          jWeights[v * 4 + k] = if (pair != null) pair.second / sum else 0f
        }
      }
      prim.copy(
        id = "prim_skin_${UUID.randomUUID().toString().take(8)}",
        jointIndices = jIndices,
        jointWeights = jWeights,
      )
    }

    return meshObj.copy(primitives = boundPrims, skinId = skin.id)
  }

  /**
   * Real-time vertex weight painting for a specific bone on a skinned mesh.
   * Re-normalizes the vertex's 4 joint weights so total influence remains 1.0.
   */
  fun paintBoneWeights(
    prim: MeshPrimitive,
    skin: SkinData,
    boneObjectId: String,
    localHit: Vec3,
    radius: Float,
    strength: Float,
    addMode: Boolean,
  ): MeshPrimitive {
    val jointSlot = skin.jointObjectIds.indexOf(boneObjectId)
    if (jointSlot < 0 || prim.jointIndices == null || prim.jointWeights == null) return prim

    val jIdx = prim.jointIndices.copyOf()
    val jW = prim.jointWeights.copyOf()
    val rSq = (radius.coerceIn(0.05f, 4f)).let { it * it }
    val sign = if (addMode) 1f else -1f

    for (v in 0 until prim.vertexCount) {
      val b = v * 3
      val p = Vec3(prim.positions[b], prim.positions[b + 1], prim.positions[b + 2])
      val d2 = (p - localHit).lengthSq()
      if (d2 >= rSq) continue
      val f = (1f - d2 / rSq).let { it * it } * strength.coerceIn(0.05f, 1f)

      val base = v * 4
      var existingPos = -1
      var minPos = 0
      var minVal = Float.MAX_VALUE
      for (k in 0 until 4) {
        if (jIdx[base + k] == jointSlot) existingPos = k
        if (jW[base + k] < minVal) {
          minVal = jW[base + k]
          minPos = k
        }
      }

      if (existingPos >= 0) {
        jW[base + existingPos] = (jW[base + existingPos] + sign * f).coerceIn(0f, 1f)
      } else if (addMode) {
        jIdx[base + minPos] = jointSlot
        jW[base + minPos] = f.coerceIn(0f, 1f)
      }

      val sum = jW[base] + jW[base + 1] + jW[base + 2] + jW[base + 3]
      if (sum > 1e-5f) {
        for (k in 0 until 4) jW[base + k] /= sum
      }
    }

    return prim.copy(
      id = "prim_wp_${UUID.randomUUID().toString().take(8)}",
      jointIndices = jIdx,
      jointWeights = jW,
    )
  }

  /**
   * Analytical 2-bone Inverse Kinematics (IK) solver using Law of Cosines.
   * Computes upper & lower joint Euler rotations to reach a world-space target point.
   */
  fun solveTwoBoneIk(
    scene: SceneData,
    upperBoneId: String,
    lowerBoneId: String,
    endBoneId: String,
    targetWorld: Vec3,
  ): Map<String, Vec3> {
    val upperObj = scene.findObject(upperBoneId) ?: return emptyMap()
    val lowerObj = scene.findObject(lowerBoneId) ?: return emptyMap()
    val endObj = scene.findObject(endBoneId) ?: return emptyMap()

    val cache = mutableMapOf<String, FloatArray>()
    val rootPos = Mat4.decomposeTranslation(scene.worldMatrix(upperObj.id, cache))
    val midPos = Mat4.decomposeTranslation(scene.worldMatrix(lowerObj.id, cache))
    val endPos = Mat4.decomposeTranslation(scene.worldMatrix(endObj.id, cache))

    val len1 = (midPos - rootPos).length().coerceAtLeast(0.05f)
    val len2 = (endPos - midPos).length().coerceAtLeast(0.05f)
    val toTarget = targetWorld - rootPos
    val dist = toTarget.length().coerceIn(0.05f, (len1 + len2) * 0.995f)

    val cosKnee = ((len1 * len1 + len2 * len2 - dist * dist) / (2f * len1 * len2)).coerceIn(-1f, 1f)
    val kneeAngleDeg = Math.toDegrees((Math.PI - acos(cosKnee.toDouble()))).toFloat()

    val cosShoulder = ((len1 * len1 + dist * dist - len2 * len2) / (2f * len1 * dist)).coerceIn(-1f, 1f)
    val shoulderOffsetDeg = Math.toDegrees(acos(cosShoulder.toDouble())).toFloat()

    val dir = toTarget.normalized()
    val baseYawDeg = Math.toDegrees(atan2(dir.x.toDouble(), dir.z.toDouble())).toFloat()
    val basePitchDeg = Math.toDegrees(atan2(dir.y.toDouble(), sqrt((dir.x * dir.x + dir.z * dir.z).toDouble()))).toFloat()

    return mapOf(
      upperBoneId to Vec3(basePitchDeg + shoulderOffsetDeg * 0.5f, baseYawDeg * 0.35f, upperObj.transform.rotationDeg.z),
      lowerBoneId to Vec3(-kneeAngleDeg, lowerObj.transform.rotationDeg.y, lowerObj.transform.rotationDeg.z),
    )
  }

  /** Serializes a skeleton armature and SkinData to JSON for persistent Save/Load. */
  fun serializeRigToJson(scene: SceneData, skin: SkinData): String {
    val root = JSONObject()
    root.put("skinId", skin.id)
    root.put("name", skin.name)
    val jointsArr = JSONArray()
    for (jid in skin.jointObjectIds) {
      val obj = scene.findObject(jid) ?: continue
      val jo = JSONObject()
      jo.put("id", obj.id)
      jo.put("name", obj.name)
      jo.put("parentId", obj.parentId ?: JSONObject.NULL)
      jo.put("pos", JSONArray(listOf(obj.transform.position.x, obj.transform.position.y, obj.transform.position.z)))
      jo.put("rot", JSONArray(listOf(obj.transform.rotationDeg.x, obj.transform.rotationDeg.y, obj.transform.rotationDeg.z)))
      jo.put("scale", JSONArray(listOf(obj.transform.scale.x, obj.transform.scale.y, obj.transform.scale.z)))
      jointsArr.put(jo)
    }
    root.put("joints", jointsArr)
    val ibmArr = JSONArray()
    for (m in skin.inverseBindMatrices) {
      val ma = JSONArray()
      for (f in m) ma.put(f.toDouble())
      ibmArr.put(ma)
    }
    root.put("inverseBindMatrices", ibmArr)
    return root.toString(2)
  }

  /** Deserializes a rig JSON string back into SceneObject bones and SkinData. */
  fun deserializeRigFromJson(jsonStr: String): Pair<List<SceneObject>, SkinData>? {
    return try {
      val root = JSONObject(jsonStr)
      val skinId = root.getString("skinId")
      val name = root.optString("name", "LoadedRig")
      val jointsArr = root.getJSONArray("joints")
      val bones = mutableListOf<SceneObject>()
      val jointIds = mutableListOf<String>()
      for (i in 0 until jointsArr.length()) {
        val jo = jointsArr.getJSONObject(i)
        val pArr = jo.getJSONArray("pos")
        val rArr = jo.getJSONArray("rot")
        val sArr = jo.getJSONArray("scale")
        val parent = if (jo.isNull("parentId")) null else jo.getString("parentId")
        val id = jo.getString("id")
        jointIds.add(id)
        bones.add(
          SceneObject(
            id = id,
            name = jo.getString("name"),
            type = ObjectType.BONE,
            parentId = parent,
            transform = Transform(
              position = Vec3(pArr.getDouble(0).toFloat(), pArr.getDouble(1).toFloat(), pArr.getDouble(2).toFloat()),
              rotationDeg = Vec3(rArr.getDouble(0).toFloat(), rArr.getDouble(1).toFloat(), rArr.getDouble(2).toFloat()),
              scale = Vec3(sArr.getDouble(0).toFloat(), sArr.getDouble(1).toFloat(), sArr.getDouble(2).toFloat()),
            ),
          )
        )
      }
      val ibmArr = root.getJSONArray("inverseBindMatrices")
      val ibms = mutableListOf<FloatArray>()
      for (i in 0 until ibmArr.length()) {
        val ma = ibmArr.getJSONArray(i)
        ibms.add(FloatArray(ma.length()) { idx -> ma.getDouble(idx).toFloat() })
      }
      bones to SkinData(id = skinId, name = name, jointObjectIds = jointIds, inverseBindMatrices = ibms)
    } catch (_: Throwable) {
      null
    }
  }

  // ---- Step 39: Advanced Character Rigging Extensions ----

  /** Adds a new child bone to parentBoneId (or root if null) and updates SkinData inverse bind matrices. */
  fun addChildBone(
    scene: SceneData,
    skin: SkinData,
    parentBoneId: String?,
    name: String,
    localOffset: Vec3 = Vec3(0f, 0.25f, 0f),
  ): Pair<SceneData, String> {
    val boneId = "bone_${UUID.randomUUID().toString().take(8)}"
    val newBone = SceneObject(
      id = boneId,
      name = name.trim().ifBlank { "Bone_${skin.jointObjectIds.size + 1}" },
      type = ObjectType.BONE,
      parentId = parentBoneId,
      transform = Transform(position = localOffset),
    )
    val tempScene = scene.copy(objects = scene.objects + newBone)
    val worldCache = mutableMapOf<String, FloatArray>()
    val wm = tempScene.worldMatrix(boneId, worldCache)
    val ibm = Mat4.invert(wm) ?: Mat4.identity()
    val updatedSkin = skin.copy(
      jointObjectIds = skin.jointObjectIds + boneId,
      inverseBindMatrices = skin.inverseBindMatrices + ibm,
    )
    return tempScene.copy(skins = tempScene.skins + (skin.id to updatedSkin)) to boneId
  }

  /** Deletes a bone and re-parents its direct children to the deleted bone's parent. */
  fun deleteBone(scene: SceneData, skin: SkinData, boneId: String): SceneData {
    val target = scene.findObject(boneId) ?: return scene
    if (skin.jointObjectIds.size <= 1) return scene
    val slot = skin.jointObjectIds.indexOf(boneId)
    val nextObjects = scene.objects
      .filterNot { it.id == boneId }
      .map { o -> if (o.parentId == boneId) o.copy(parentId = target.parentId) else o }
    val nextJoints = skin.jointObjectIds.filterNot { it == boneId }
    val nextIbms = skin.inverseBindMatrices.filterIndexed { i, _ -> i != slot }
    val updatedSkin = skin.copy(jointObjectIds = nextJoints, inverseBindMatrices = nextIbms)
    return scene.copy(objects = nextObjects, skins = scene.skins + (skin.id to updatedSkin))
  }

  /** Blends FK Euler rotation and solved 2-bone IK rotations by ikFkBlend (0 = pure FK, 1 = pure IK). */
  fun solveIkFkBlend(
    scene: SceneData,
    upperBoneId: String,
    lowerBoneId: String,
    endBoneId: String,
    targetWorld: Vec3,
    ikFkBlend: Float,
  ): Map<String, Vec3> {
    val blend = ikFkBlend.coerceIn(0f, 1f)
    val ik = solveTwoBoneIk(scene, upperBoneId, lowerBoneId, endBoneId, targetWorld)
    return ik.mapValues { (boneId, ikRot) ->
      val fkRot = scene.findObject(boneId)?.transform?.rotationDeg ?: Vec3.ZERO
      Vec3.lerp(fkRot, ikRot, blend)
    }
  }

  /** Applies BoneConstraints (Limit Rotation, Copy Rotation, Look At) onto scene bone transforms. */
  fun applyConstraints(scene: SceneData, constraints: List<BoneConstraint>): SceneData {
    if (constraints.isEmpty()) return scene
    var curScene = scene
    for (c in constraints) {
      val bone = curScene.findObject(c.boneId) ?: continue
      val inf = c.influence.coerceIn(0f, 1f)
      if (inf <= 0.001f) continue
      val curRot = bone.transform.rotationDeg
      val nextRot = when (c.type) {
        BoneConstraintType.LIMIT_ROTATION -> {
          val clamped = Vec3(
            curRot.x.coerceIn(c.minDeg, c.maxDeg),
            curRot.y.coerceIn(c.minDeg, c.maxDeg),
            curRot.z.coerceIn(c.minDeg, c.maxDeg),
          )
          Vec3.lerp(curRot, clamped, inf)
        }
        BoneConstraintType.COPY_ROTATION -> {
          val targetRot = curScene.findObject(c.targetBoneId)?.transform?.rotationDeg ?: curRot
          Vec3.lerp(curRot, targetRot, inf)
        }
        BoneConstraintType.LOOK_AT -> {
          val targetObj = curScene.findObject(c.targetBoneId) ?: continue
          val cache = mutableMapOf<String, FloatArray>()
          val bp = Mat4.decomposeTranslation(curScene.worldMatrix(bone.id, cache))
          val tp = Mat4.decomposeTranslation(curScene.worldMatrix(targetObj.id, cache))
          val dir = (tp - bp).normalized()
          val yaw = Math.toDegrees(atan2(dir.x.toDouble(), dir.z.toDouble())).toFloat()
          val pitch = Math.toDegrees(atan2(dir.y.toDouble(), sqrt((dir.x * dir.x + dir.z * dir.z).toDouble()))).toFloat()
          Vec3.lerp(curRot, Vec3(pitch, yaw, curRot.z), inf)
        }
      }
      curScene = curScene.copy(
        objects = curScene.objects.map { if (it.id == bone.id) it.copy(transform = it.transform.copy(rotationDeg = nextRot)) else it }
      )
    }
    return curScene
  }

  /** Mirrors L/R bone rotations across the X symmetry plane (e.g. UpperArm_L <-> UpperArm_R). */
  fun mirrorBonePose(scene: SceneData, skin: SkinData, sourceBoneId: String): SceneData {
    val src = scene.findObject(sourceBoneId) ?: return scene
    val mirrorName = when {
      src.name.endsWith("_L") -> src.name.dropLast(2) + "_R"
      src.name.endsWith("_R") -> src.name.dropLast(2) + "_L"
      else -> return scene
    }
    val dst = skin.jointObjectIds.mapNotNull { scene.findObject(it) }.firstOrNull { it.name == mirrorName } ?: return scene
    val r = src.transform.rotationDeg
    val mirroredRot = Vec3(r.x, -r.y, -r.z)
    return scene.copy(
      objects = scene.objects.map { if (it.id == dst.id) it.copy(transform = it.transform.copy(rotationDeg = mirroredRot)) else it }
    )
  }

  /** Summarizes vertex groups (bone influences) across a skinned mesh object. */
  fun computeVertexGroups(meshObj: SceneObject, scene: SceneData, skin: SkinData): List<VertexGroupSummary> {
    val jointCount = skin.jointObjectIds.size
    val counts = IntArray(jointCount)
    val sums = FloatArray(jointCount)
    val maxW = FloatArray(jointCount)
    for (p in meshObj.primitives) {
      val jIdx = p.jointIndices ?: continue
      val jW = p.jointWeights ?: continue
      for (v in 0 until p.vertexCount) {
        val base = v * 4
        for (k in 0 until 4) {
          val w = jW.getOrElse(base + k) { 0f }
          if (w <= 0.01f) continue
          val slot = jIdx.getOrElse(base + k) { 0 }.coerceIn(0, jointCount - 1)
          counts[slot]++
          sums[slot] += w
          if (w > maxW[slot]) maxW[slot] = w
        }
      }
    }
    return skin.jointObjectIds.mapIndexed { idx, boneId ->
      val boneName = scene.findObject(boneId)?.name ?: "Bone_$idx"
      val c = counts[idx]
      VertexGroupSummary(
        boneId = boneId,
        boneName = boneName,
        jointIndex = idx,
        vertexCount = c,
        maxWeight = maxW[idx],
        averageWeight = if (c > 0) sums[idx] / c else 0f,
      )
    }
  }

  /** Normalizes every vertex's 4 joint weights so they sum to 1.0. */
  fun normalizeVertexWeights(prim: MeshPrimitive): MeshPrimitive {
    val jW = prim.jointWeights?.copyOf() ?: return prim
    for (v in 0 until prim.vertexCount) {
      val b = v * 4
      val sum = jW[b] + jW[b + 1] + jW[b + 2] + jW[b + 3]
      if (sum > 1e-5f) {
        for (k in 0 until 4) jW[b + k] /= sum
      } else {
        jW[b] = 1f; jW[b + 1] = 0f; jW[b + 2] = 0f; jW[b + 3] = 0f
      }
    }
    return prim.copy(id = "prim_normw_${UUID.randomUUID().toString().take(8)}", jointWeights = jW)
  }

  /** Clears a bone's influence from all vertices and re-normalizes remaining weights. */
  fun clearVertexGroup(prim: MeshPrimitive, skin: SkinData, boneId: String): MeshPrimitive {
    val slot = skin.jointObjectIds.indexOf(boneId)
    if (slot < 0) return prim
    val jIdx = prim.jointIndices ?: return prim
    val jW = prim.jointWeights?.copyOf() ?: return prim
    for (v in 0 until prim.vertexCount) {
      val b = v * 4
      for (k in 0 until 4) {
        if (jIdx[b + k] == slot) jW[b + k] = 0f
      }
    }
    return normalizeVertexWeights(prim.copy(jointWeights = jW))
  }

  /** Mirrors painted weights from a _L bone onto its _R counterpart (or vice versa) across X = 0. */
  fun mirrorVertexWeights(prim: MeshPrimitive, scene: SceneData, skin: SkinData, boneId: String): MeshPrimitive {
    val srcObj = scene.findObject(boneId) ?: return prim
    val mirrorName = when {
      srcObj.name.endsWith("_L") -> srcObj.name.dropLast(2) + "_R"
      srcObj.name.endsWith("_R") -> srcObj.name.dropLast(2) + "_L"
      else -> return prim
    }
    val dstSlot = skin.jointObjectIds.indexOfFirst { scene.findObject(it)?.name == mirrorName }
    val srcSlot = skin.jointObjectIds.indexOf(boneId)
    if (srcSlot < 0 || dstSlot < 0) return prim
    val jIdx = prim.jointIndices?.copyOf() ?: return prim
    val jW = prim.jointWeights?.copyOf() ?: return prim
    val pos = prim.positions
    for (v in 0 until prim.vertexCount) {
      val b = v * 4
      var srcW = 0f
      for (k in 0 until 4) if (jIdx[b + k] == srcSlot) srcW += jW[b + k]
      if (srcW <= 0.01f) continue
      val mx = -pos[v * 3]; val my = pos[v * 3 + 1]; val mz = pos[v * 3 + 2]
      var bestV = -1; var bestD = Float.MAX_VALUE
      for (u in 0 until prim.vertexCount) {
        val dx = pos[u * 3] - mx; val dy = pos[u * 3 + 1] - my; val dz = pos[u * 3 + 2] - mz
        val d = dx * dx + dy * dy + dz * dz
        if (d < bestD) { bestD = d; bestV = u }
      }
      if (bestV >= 0 && bestD < 0.25f) {
        val db = bestV * 4
        var minK = 0; var minV = Float.MAX_VALUE; var existing = -1
        for (k in 0 until 4) {
          if (jIdx[db + k] == dstSlot) existing = k
          if (jW[db + k] < minV) { minV = jW[db + k]; minK = k }
        }
        if (existing >= 0) jW[db + existing] = srcW
        else { jIdx[db + minK] = dstSlot; jW[db + minK] = srcW }
      }
    }
    return normalizeVertexWeights(prim.copy(jointIndices = jIdx, jointWeights = jW))
  }

  /** Captures current bone rotations/positions for a named pose preset. */
  fun capturePose(scene: SceneData, skin: SkinData, poseName: String): SavedPose {
    val rots = LinkedHashMap<String, Vec3>()
    val poss = LinkedHashMap<String, Vec3>()
    skin.jointObjectIds.forEach { jid ->
      val o = scene.findObject(jid) ?: return@forEach
      rots[jid] = o.transform.rotationDeg
      poss[jid] = o.transform.position
    }
    return SavedPose(name = poseName.trim().ifBlank { "Pose" }, boneRotations = rots, bonePositions = poss)
  }

  /** Applies a saved pose onto matching bone IDs in the scene. */
  fun applyPose(scene: SceneData, pose: SavedPose): SceneData = scene.copy(
    objects = scene.objects.map { obj ->
      val r = pose.boneRotations[obj.id]
      val p = pose.bonePositions[obj.id]
      if (r != null || p != null) {
        obj.copy(transform = obj.transform.copy(rotationDeg = r ?: obj.transform.rotationDeg, position = p ?: obj.transform.position))
      } else obj
    }
  )

  fun serializePosesToJson(poses: List<SavedPose>): String {
    val root = JSONObject()
    val arr = JSONArray()
    for (p in poses) {
      val rotsObj = JSONObject()
      p.boneRotations.forEach { (id, v) -> rotsObj.put(id, JSONArray(listOf(v.x, v.y, v.z))) }
      val posObj = JSONObject()
      p.bonePositions.forEach { (id, v) -> posObj.put(id, JSONArray(listOf(v.x, v.y, v.z))) }
      arr.put(JSONObject().apply { put("id", p.id); put("name", p.name); put("rots", rotsObj); put("pos", posObj) })
    }
    root.put("poses", arr)
    return root.toString(2)
  }

  fun deserializePosesFromJson(jsonStr: String): List<SavedPose> = runCatching {
    val arr = JSONObject(jsonStr).getJSONArray("poses")
    (0 until arr.length()).map { i ->
      val o = arr.getJSONObject(i)
      val rots = LinkedHashMap<String, Vec3>()
      o.optJSONObject("rots")?.let { ro ->
        ro.keys().forEach { k ->
          val a = ro.getJSONArray(k)
          rots[k] = Vec3(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat())
        }
      }
      val poss = LinkedHashMap<String, Vec3>()
      o.optJSONObject("pos")?.let { po ->
        po.keys().forEach { k ->
          val a = po.getJSONArray(k)
          poss[k] = Vec3(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat())
        }
      }
      SavedPose(id = o.optString("id", "pose_$i"), name = o.optString("name", "Pose $i"), boneRotations = rots, bonePositions = poss)
    }
  }.getOrDefault(emptyList())

  /**
   * Real skinning verification test: rotates the target bone temporarily and measures
   * actual vertex displacement through MeshEditor.computeSkinnedArrays.
   */
  fun runRigDeformationTest(
    scene: SceneData,
    meshObj: SceneObject,
    skin: SkinData,
    testBoneId: String? = null,
  ): RigDeformationReport {
    val prim = meshObj.primitives.firstOrNull { it.isSkinned }
      ?: return RigDeformationReport(false, "None", 0, 0f, "Mesh has no skin weights; run Auto Bind first.")
    val boneId = testBoneId?.takeIf { it in skin.jointObjectIds }
      ?: skin.jointObjectIds.firstOrNull { scene.findObject(it)?.name?.contains("UpperArm_L") == true }
      ?: skin.jointObjectIds.getOrNull(skin.jointObjectIds.size / 2)
      ?: skin.jointObjectIds.firstOrNull()
      ?: return RigDeformationReport(false, "None", 0, 0f, "Armature has no bones.")
    val boneName = scene.findObject(boneId)?.name ?: boneId
    val meshInv = Mat4.invert(scene.worldMatrix(meshObj.id)) ?: Mat4.identity()
    val rest = com.example.engine.modeling.MeshEditor.computeSkinnedArrays(prim, skin, meshInv, scene, mutableMapOf())
      ?: return RigDeformationReport(false, boneName, 0, 0f, "Skinned array evaluation failed.")

    val posedScene = scene.copy(
      objects = scene.objects.map { o ->
        if (o.id == boneId) o.copy(transform = o.transform.copy(rotationDeg = o.transform.rotationDeg + Vec3(0f, 0f, 35f)))
        else o
      }
    )
    val posed = com.example.engine.modeling.MeshEditor.computeSkinnedArrays(prim, skin, meshInv, posedScene, mutableMapOf())
      ?: return RigDeformationReport(false, boneName, 0, 0f, "Posed evaluation failed.")

    var moved = 0
    var maxDisp = 0f
    for (v in 0 until prim.vertexCount) {
      val b = v * 3
      val dx = posed.first[b] - rest.first[b]
      val dy = posed.first[b + 1] - rest.first[b + 1]
      val dz = posed.first[b + 2] - rest.first[b + 2]
      val d = sqrt(dx * dx + dy * dy + dz * dz)
      if (d > 1e-4f) moved++
      if (d > maxDisp) maxDisp = d
    }
    val ok = moved > 0 && maxDisp > 0.005f
    return RigDeformationReport(
      passed = ok,
      testedBoneName = boneName,
      deformedVertices = moved,
      maxDisplacement = maxDisp,
      message = if (ok) "Verified: '$boneName' deformed $moved verts (max ${String.format("%.3f", maxDisp)}m)."
      else "No vertex deformation detected for '$boneName'. Check binding weights.",
    )
  }
}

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

data class RigSettings(
  val poseMode: Boolean = false,
  val controlMode: RigControlMode = RigControlMode.FK,
  val weightPaintMode: Boolean = false,
  val paintBoneId: String? = null,
  val weightBrushRadius: Float = 0.45f,
  val weightBrushStrength: Float = 0.65f,
  val weightAddMode: Boolean = true,
  val ikTargetPos: Vec3 = Vec3(0.7f, 1.25f, 0.35f),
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
}

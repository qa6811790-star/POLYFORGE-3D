package com.example.engine.charanim

import com.example.engine.math.Mat4
import com.example.engine.math.Quat
import com.example.engine.math.Vec3
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneEvaluator
import com.example.engine.scene.SkinData
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class LocomotionAction(val label: String, val durationSec: Float, val loop: Boolean) {
  IDLE("Idle", 2.4f, true),
  WALK("Walk", 1.2f, true),
  RUN("Run", 0.72f, true),
  JUMP("Jump", 1.1f, false),
}

data class PoseClipboard(
  val sourceName: String,
  val rotationsByBoneName: Map<String, Vec3>,
  val positionsByBoneName: Map<String, Vec3>,
)

data class RetargetReport(
  val clip: AnimationClip,
  val mappedBones: Int,
  val unmappedBones: List<String>,
)

/**
 * Step 43: Character animation system driving real skeletal rigs:
 * - Procedural locomotion generators (Idle, Walk, Run, Jump) with optional root motion
 * - Weighted animation blending (Vec3 lerp + Quat slerp)
 * - 3D motion path sampling
 * - Semantic skeleton retargeting
 * - Copy/Paste/Mirror pose clipboard
 */
object CharacterAnimationEngine {

  private fun findBoneId(scene: SceneData, skin: SkinData, namePart: String): String? =
    skin.jointObjectIds.firstOrNull { id -> scene.findObject(id)?.name?.equals(namePart, ignoreCase = true) == true }
      ?: skin.jointObjectIds.firstOrNull { id -> scene.findObject(id)?.name?.contains(namePart, ignoreCase = true) == true }

  /** Builds a real multi-bone AnimationClip driving pelvis, torso, head, arms, hands, legs, and feet. */
  fun generateLocomotionClip(
    scene: SceneData,
    skin: SkinData,
    action: LocomotionAction,
    includeRootMotion: Boolean = false,
    speedMultiplier: Float = 1.0f,
    samples: Int = 16,
  ): AnimationClip {
    val dur = (action.durationSec / speedMultiplier.coerceIn(0.3f, 2.5f)).coerceAtLeast(0.4f)
    val steps = samples.coerceIn(8, 32)
    val times = FloatArray(steps + 1) { i -> dur * i / steps }

    val tracks = mutableListOf<AnimationTrack>()

    fun addRotTrack(boneName: String, evalEuler: (Float) -> Vec3) {
      val id = findBoneId(scene, skin, boneName) ?: return
      val baseRot = scene.findObject(id)?.transform?.rotationDeg ?: Vec3.ZERO
      val vals = FloatArray((steps + 1) * 4)
      for (i in 0..steps) {
        val u = i.toFloat() / steps
        val q = Quat.fromEulerDeg(baseRot + evalEuler(u)).normalized()
        vals[i * 4] = q.x; vals[i * 4 + 1] = q.y; vals[i * 4 + 2] = q.z; vals[i * 4 + 3] = q.w
      }
      tracks.add(AnimationTrack(id, AnimationPath.ROTATION, AnimationInterpolation.LINEAR, times.copyOf(), vals))
    }

    fun addPosTrack(boneName: String, evalDelta: (Float) -> Vec3) {
      val id = findBoneId(scene, skin, boneName) ?: return
      val basePos = scene.findObject(id)?.transform?.position ?: Vec3.ZERO
      val vals = FloatArray((steps + 1) * 3)
      for (i in 0..steps) {
        val u = i.toFloat() / steps
        val p = basePos + evalDelta(u)
        vals[i * 3] = p.x; vals[i * 3 + 1] = p.y; vals[i * 3 + 2] = p.z
      }
      tracks.add(AnimationTrack(id, AnimationPath.TRANSLATION, AnimationInterpolation.LINEAR, times.copyOf(), vals))
    }

    val tau = (2.0 * PI).toFloat()
    when (action) {
      LocomotionAction.IDLE -> {
        addPosTrack("Pelvis") { u -> Vec3(0f, sin(u * tau) * 0.018f, 0f) }
        addRotTrack("Spine") { u -> Vec3(sin(u * tau) * 2.2f, 0f, sin(u * tau * 0.5f) * 1.4f) }
        addRotTrack("Chest") { u -> Vec3(sin(u * tau) * 2.8f, 0f, 0f) }
        addRotTrack("Head") { u -> Vec3(sin(u * tau) * -2f, sin(u * tau * 0.5f) * 4f, 0f) }
        addRotTrack("UpperArm_L") { u -> Vec3(0f, 0f, -68f + sin(u * tau) * 3f) }
        addRotTrack("UpperArm_R") { u -> Vec3(0f, 0f, 68f - sin(u * tau) * 3f) }
        addRotTrack("Forearm_L") { u -> Vec3(0f, 0f, -12f) }
        addRotTrack("Forearm_R") { u -> Vec3(0f, 0f, 12f) }
      }
      LocomotionAction.WALK -> {
        addPosTrack("Pelvis") { u ->
          val bob = kotlin.math.abs(sin(u * tau)) * 0.055f
          val fwd = if (includeRootMotion) u * 1.6f else 0f
          Vec3(0f, bob, fwd)
        }
        addRotTrack("Pelvis") { u -> Vec3(2f, sin(u * tau) * 6f, sin(u * tau) * 3f) }
        addRotTrack("Chest") { u -> Vec3(4f, -sin(u * tau) * 8f, 0f) }
        addRotTrack("Head") { u -> Vec3(-2f, sin(u * tau) * 3f, 0f) }
        addRotTrack("Thigh_L") { u -> Vec3(sin(u * tau) * 30f, 0f, 0f) }
        addRotTrack("Thigh_R") { u -> Vec3(-sin(u * tau) * 30f, 0f, 0f) }
        addRotTrack("Calf_L") { u -> Vec3(maxOf(0f, -sin(u * tau + 0.6f)) * 42f, 0f, 0f) }
        addRotTrack("Calf_R") { u -> Vec3(maxOf(0f, sin(u * tau + 0.6f)) * 42f, 0f, 0f) }
        addRotTrack("Foot_L") { u -> Vec3(sin(u * tau - 0.5f) * 14f, 0f, 0f) }
        addRotTrack("Foot_R") { u -> Vec3(-sin(u * tau - 0.5f) * 14f, 0f, 0f) }
        addRotTrack("UpperArm_L") { u -> Vec3(-sin(u * tau) * 28f, 0f, -66f) }
        addRotTrack("UpperArm_R") { u -> Vec3(sin(u * tau) * 28f, 0f, 66f) }
        addRotTrack("Forearm_L") { u -> Vec3(maxOf(0f, sin(u * tau)) * -20f, 0f, -15f) }
        addRotTrack("Forearm_R") { u -> Vec3(maxOf(0f, -sin(u * tau)) * -20f, 0f, 15f) }
      }
      LocomotionAction.RUN -> {
        addPosTrack("Pelvis") { u ->
          val bob = kotlin.math.abs(sin(u * tau)) * 0.14f
          val fwd = if (includeRootMotion) u * 3.4f else 0f
          Vec3(0f, bob, fwd)
        }
        addRotTrack("Pelvis") { u -> Vec3(8f, sin(u * tau) * 11f, sin(u * tau) * 5f) }
        addRotTrack("Spine") { u -> Vec3(14f, -sin(u * tau) * 10f, 0f) }
        addRotTrack("Chest") { u -> Vec3(8f, -sin(u * tau) * 12f, 0f) }
        addRotTrack("Head") { u -> Vec3(-12f, sin(u * tau) * 5f, 0f) }
        addRotTrack("Thigh_L") { u -> Vec3(sin(u * tau) * 52f - 8f, 0f, 0f) }
        addRotTrack("Thigh_R") { u -> Vec3(-sin(u * tau) * 52f - 8f, 0f, 0f) }
        addRotTrack("Calf_L") { u -> Vec3(maxOf(0f, -sin(u * tau + 0.5f)) * 78f + 10f, 0f, 0f) }
        addRotTrack("Calf_R") { u -> Vec3(maxOf(0f, sin(u * tau + 0.5f)) * 78f + 10f, 0f, 0f) }
        addRotTrack("UpperArm_L") { u -> Vec3(-sin(u * tau) * 52f, 0f, -58f) }
        addRotTrack("UpperArm_R") { u -> Vec3(sin(u * tau) * 52f, 0f, 58f) }
        addRotTrack("Forearm_L") { u -> Vec3(-45f, 0f, -28f) }
        addRotTrack("Forearm_R") { u -> Vec3(-45f, 0f, 28f) }
        addRotTrack("Hand_L") { u -> Vec3(-10f, 0f, sin(u * tau) * 8f) }
        addRotTrack("Hand_R") { u -> Vec3(-10f, 0f, -sin(u * tau) * 8f) }
      }
      LocomotionAction.JUMP -> {
        fun jumpCurve(u: Float): Float = when {
          u < 0.22f -> -0.22f * sin((u / 0.22f) * PI).toFloat()
          u < 0.78f -> {
            val t = (u - 0.22f) / 0.56f
            sin(t * PI).toFloat() * 0.92f
          }
          else -> {
            val t = (u - 0.78f) / 0.22f
            -0.16f * sin(t * PI).toFloat()
          }
        }
        addPosTrack("Pelvis") { u ->
          val fwd = if (includeRootMotion) u * 1.4f else 0f
          Vec3(0f, jumpCurve(u), fwd)
        }
        addRotTrack("Spine") { u ->
          val pitch = if (u < 0.22f) 24f * sin((u / 0.22f) * PI).toFloat() else if (u < 0.78f) -10f else 18f * (1f - u)
          Vec3(pitch, 0f, 0f)
        }
        addRotTrack("Thigh_L") { u ->
          val bend = if (u < 0.22f || u > 0.78f) -35f else -55f * sin(((u - 0.22f) / 0.56f) * PI).toFloat()
          Vec3(bend, 0f, 0f)
        }
        addRotTrack("Thigh_R") { u ->
          val bend = if (u < 0.22f || u > 0.78f) -35f else -55f * sin(((u - 0.22f) / 0.56f) * PI).toFloat()
          Vec3(bend, 0f, 0f)
        }
        addRotTrack("Calf_L") { u -> Vec3(if (u in 0.25f..0.75f) 65f else 35f, 0f, 0f) }
        addRotTrack("Calf_R") { u -> Vec3(if (u in 0.25f..0.75f) 65f else 35f, 0f, 0f) }
        addRotTrack("UpperArm_L") { u ->
          val lift = if (u < 0.22f) -55f else if (u < 0.78f) 40f else -45f
          Vec3(0f, 0f, lift)
        }
        addRotTrack("UpperArm_R") { u ->
          val lift = if (u < 0.22f) 55f else if (u < 0.78f) -40f else 45f
          Vec3(0f, 0f, lift)
        }
      }
    }

    return AnimationClip(
      id = "act_char_${action.name.lowercase()}_${UUID.randomUUID().toString().take(6)}",
      name = "${action.label}${if (includeRootMotion) " (Root)" else ""}",
      durationSec = dur,
      tracks = tracks,
      isUserClip = true,
    )
  }

  /** Blends two animation clips at timeA/timeB by weight (0 = clipA, 1 = clipB) directly onto scene transforms. */
  fun blendClipsOntoScene(
    scene: SceneData,
    clipA: AnimationClip,
    clipB: AnimationClip,
    timeA: Float,
    timeB: Float,
    blendWeight: Float,
  ): SceneData {
    val w = blendWeight.coerceIn(0f, 1f)
    val evalA = SceneEvaluator.evaluateAtTime(scene, clipA, timeA)
    val evalB = SceneEvaluator.evaluateAtTime(scene, clipB, timeB)
    val mapA = evalA.objects.associateBy { it.id }
    val mapB = evalB.objects.associateBy { it.id }

    return scene.copy(
      objects = scene.objects.map { obj ->
        val oa = mapA[obj.id] ?: obj
        val ob = mapB[obj.id] ?: obj
        val qa = Quat.fromEulerDeg(oa.transform.rotationDeg).normalized()
        val qb = Quat.fromEulerDeg(ob.transform.rotationDeg).normalized()
        val qBlend = Quat.slerp(qa, qb, w).normalized()
        obj.copy(
          transform = obj.transform.copy(
            position = Vec3.lerp(oa.transform.position, ob.transform.position, w),
            rotationDeg = qBlend.toEulerDeg(),
            scale = Vec3.lerp(oa.transform.scale, ob.transform.scale, w),
          )
        )
      }
    )
  }

  /** Bakes a blended clip across durationSec so it can be scrubbed, looped, and saved like any action. */
  fun bakeBlendedClip(
    scene: SceneData,
    skin: SkinData,
    clipA: AnimationClip,
    clipB: AnimationClip,
    blendWeight: Float,
    samples: Int = 18,
  ): AnimationClip {
    val dur = maxOf(clipA.durationSec, clipB.durationSec).coerceAtLeast(0.5f)
    val steps = samples.coerceIn(8, 36)
    val times = FloatArray(steps + 1) { i -> dur * i / steps }
    val tracks = mutableListOf<AnimationTrack>()

    val jointIds = (clipA.tracks + clipB.tracks).map { it.targetObjectId }.distinct().filter { id ->
      scene.findObject(id) != null && (skin.jointObjectIds.isEmpty() || id in skin.jointObjectIds)
    }

    for (jid in jointIds) {
      val posVals = FloatArray((steps + 1) * 3)
      val rotVals = FloatArray((steps + 1) * 4)
      for (i in 0..steps) {
        val t = times[i]
        val ta = t % clipA.durationSec.coerceAtLeast(0.01f)
        val tb = t % clipB.durationSec.coerceAtLeast(0.01f)
        val blended = blendClipsOntoScene(scene, clipA, clipB, ta, tb, blendWeight)
        val o = blended.findObject(jid) ?: continue
        posVals[i * 3] = o.transform.position.x
        posVals[i * 3 + 1] = o.transform.position.y
        posVals[i * 3 + 2] = o.transform.position.z
        val q = Quat.fromEulerDeg(o.transform.rotationDeg).normalized()
        rotVals[i * 4] = q.x; rotVals[i * 4 + 1] = q.y; rotVals[i * 4 + 2] = q.z; rotVals[i * 4 + 3] = q.w
      }
      tracks.add(AnimationTrack(jid, AnimationPath.TRANSLATION, AnimationInterpolation.LINEAR, times.copyOf(), posVals))
      tracks.add(AnimationTrack(jid, AnimationPath.ROTATION, AnimationInterpolation.LINEAR, times.copyOf(), rotVals))
    }
    return AnimationClip(
      id = "act_blend_${UUID.randomUUID().toString().take(6)}",
      name = "${clipA.name} × ${clipB.name}",
      durationSec = dur,
      tracks = tracks,
      isUserClip = true,
    )
  }

  /** Computes 3D world-space motion path samples for a target object or bone across an animation clip. */
  fun sampleMotionPath(scene: SceneData, clip: AnimationClip, targetObjectId: String, samples: Int = 24): List<Vec3> {
    val n = samples.coerceIn(4, 64)
    val dur = clip.durationSec.coerceAtLeast(0.05f)
    return (0..n).map { i ->
      val t = dur * i / n
      val eval = SceneEvaluator.evaluateAtTime(scene, clip, t)
      Mat4.decomposeTranslation(eval.worldMatrix(targetObjectId, mutableMapOf()))
    }
  }

  /** Retargets an animation clip between compatible skeletons using normalized semantic bone names. */
  fun retargetClip(
    clip: AnimationClip,
    sourceScene: SceneData,
    sourceSkin: SkinData,
    targetScene: SceneData,
    targetSkin: SkinData,
  ): RetargetReport {
    val targetByNorm = targetSkin.jointObjectIds.mapNotNull { id ->
      val name = targetScene.findObject(id)?.name ?: return@mapNotNull null
      normalizeBoneName(name) to id
    }.toMap()

    val mappedTracks = mutableListOf<AnimationTrack>()
    val unmapped = LinkedHashSet<String>()
    val mappedIds = LinkedHashSet<String>()

    for (tr in clip.tracks) {
      val srcName = sourceScene.findObject(tr.targetObjectId)?.name ?: continue
      val norm = normalizeBoneName(srcName)
      val dstId = targetByNorm[norm]
      if (dstId != null) {
        mappedTracks.add(tr.copy(targetObjectId = dstId, times = tr.times.copyOf(), values = tr.values.copyOf()))
        mappedIds.add(dstId)
      } else {
        unmapped.add(srcName)
      }
    }
    val retargeted = clip.copy(
      id = "act_retarget_${UUID.randomUUID().toString().take(6)}",
      name = "${clip.name} (Retargeted)",
      tracks = mappedTracks,
      isUserClip = true,
    )
    return RetargetReport(retargeted, mappedIds.size, unmapped.toList())
  }

  private fun normalizeBoneName(raw: String): String =
    raw.lowercase()
      .replace("mixamorig:", "")
      .replace("bip01_", "")
      .replace("left", "_l")
      .replace("right", "_r")
      .replace("lowerarm", "forearm")
      .replace("shin", "calf")
      .replace(Regex("[^a-z0-9_]"), "")

  /** Copies all bone rotations/positions keyed by bone name. */
  fun copyCharacterPose(scene: SceneData, skin: SkinData, label: String = "Copied Pose"): PoseClipboard {
    val rots = LinkedHashMap<String, Vec3>()
    val poss = LinkedHashMap<String, Vec3>()
    skin.jointObjectIds.forEach { jid ->
      val obj = scene.findObject(jid) ?: return@forEach
      rots[obj.name] = obj.transform.rotationDeg
      poss[obj.name] = obj.transform.position
    }
    return PoseClipboard(label, rots, poss)
  }

  /** Pastes a PoseClipboard onto matching bone names (optionally mirrored across X axis). */
  fun pasteCharacterPose(scene: SceneData, skin: SkinData, clipboard: PoseClipboard, mirror: Boolean = false): SceneData {
    val dstById = skin.jointObjectIds.toSet()
    return scene.copy(
      objects = scene.objects.map { obj ->
        if (obj.id !in dstById) return@map obj
        val srcName = if (mirror) mirrorName(obj.name) else obj.name
        val rot = clipboard.rotationsByBoneName[srcName] ?: return@map obj
        val pos = clipboard.positionsByBoneName[srcName] ?: obj.transform.position
        val nextRot = if (mirror) Vec3(rot.x, -rot.y, -rot.z) else rot
        val nextPos = if (mirror) Vec3(-pos.x, pos.y, pos.z) else pos
        obj.copy(transform = obj.transform.copy(rotationDeg = nextRot, position = nextPos))
      }
    )
  }

  private fun mirrorName(name: String): String = when {
    name.endsWith("_L") -> name.dropLast(2) + "_R"
    name.endsWith("_R") -> name.dropLast(2) + "_L"
    else -> name
  }

  /** Removes horizontal Z root motion from a clip's Pelvis translation track (in-place mode). */
  fun stripRootMotion(clip: AnimationClip, scene: SceneData, skin: SkinData): AnimationClip {
    val pelvisId = findBoneId(scene, skin, "Pelvis") ?: return clip
    return clip.copy(
      tracks = clip.tracks.map { tr ->
        if (tr.targetObjectId != pelvisId || tr.path != AnimationPath.TRANSLATION || tr.values.size < 3) tr
        else {
          val baseZ = tr.values[2]
          val out = tr.values.copyOf()
          var i = 2
          while (i < out.size) {
            out[i] = baseZ
            i += 3
          }
          tr.copy(values = out)
        }
      }
    )
  }
}

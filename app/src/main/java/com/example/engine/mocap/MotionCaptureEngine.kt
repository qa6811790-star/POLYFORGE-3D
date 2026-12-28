package com.example.engine.mocap

import android.content.Context
import android.net.Uri
import com.example.engine.math.Quat
import com.example.engine.math.Vec3
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Canonical 33 ML Kit PoseLandmark names (0..32).
 * Note: ML Kit Pose Detection provides 33 full-body landmarks including coarse
 * wrist/thumb/index/pinky tips, NOT 21-joint individual finger articulation or
 * facial blendshape expressions.
 */
object PoseLandmarkNames {
  const val NOSE = "nose"
  const val LEFT_EYE_INNER = "left_eye_inner"
  const val LEFT_EYE = "left_eye"
  const val LEFT_EYE_OUTER = "left_eye_outer"
  const val RIGHT_EYE_INNER = "right_eye_inner"
  const val RIGHT_EYE = "right_eye"
  const val RIGHT_EYE_OUTER = "right_eye_outer"
  const val LEFT_EAR = "left_ear"
  const val RIGHT_EAR = "right_ear"
  const val LEFT_MOUTH = "left_mouth"
  const val RIGHT_MOUTH = "right_mouth"
  const val LEFT_SHOULDER = "left_shoulder"
  const val RIGHT_SHOULDER = "right_shoulder"
  const val LEFT_ELBOW = "left_elbow"
  const val RIGHT_ELBOW = "right_elbow"
  const val LEFT_WRIST = "left_wrist"
  const val RIGHT_WRIST = "right_wrist"
  const val LEFT_PINKY = "left_pinky"
  const val RIGHT_PINKY = "right_pinky"
  const val LEFT_INDEX = "left_index"
  const val RIGHT_INDEX = "right_index"
  const val LEFT_THUMB = "left_thumb"
  const val RIGHT_THUMB = "right_thumb"
  const val LEFT_HIP = "left_hip"
  const val RIGHT_HIP = "right_hip"
  const val LEFT_KNEE = "left_knee"
  const val RIGHT_KNEE = "right_knee"
  const val LEFT_ANKLE = "left_ankle"
  const val RIGHT_ANKLE = "right_ankle"
  const val LEFT_HEEL = "left_heel"
  const val RIGHT_HEEL = "right_heel"
  const val LEFT_FOOT_INDEX = "left_foot_index"
  const val RIGHT_FOOT_INDEX = "right_foot_index"

  val BY_MLKIT_TYPE: Map<Int, String> = mapOf(
    0 to NOSE,
    1 to LEFT_EYE_INNER,
    2 to LEFT_EYE,
    3 to LEFT_EYE_OUTER,
    4 to RIGHT_EYE_INNER,
    5 to RIGHT_EYE,
    6 to RIGHT_EYE_OUTER,
    7 to LEFT_EAR,
    8 to RIGHT_EAR,
    9 to LEFT_MOUTH,
    10 to RIGHT_MOUTH,
    11 to LEFT_SHOULDER,
    12 to RIGHT_SHOULDER,
    13 to LEFT_ELBOW,
    14 to RIGHT_ELBOW,
    15 to LEFT_WRIST,
    16 to RIGHT_WRIST,
    17 to LEFT_PINKY,
    18 to RIGHT_PINKY,
    19 to LEFT_INDEX,
    20 to RIGHT_INDEX,
    21 to LEFT_THUMB,
    22 to RIGHT_THUMB,
    23 to LEFT_HIP,
    24 to RIGHT_HIP,
    25 to LEFT_KNEE,
    26 to RIGHT_KNEE,
    27 to LEFT_ANKLE,
    28 to RIGHT_ANKLE,
    29 to LEFT_HEEL,
    30 to RIGHT_HEEL,
    31 to LEFT_FOOT_INDEX,
    32 to RIGHT_FOOT_INDEX,
  )

  val SKELETON_EDGES: List<Pair<String, String>> = listOf(
    LEFT_EAR to LEFT_EYE, LEFT_EYE to NOSE, NOSE to RIGHT_EYE, RIGHT_EYE to RIGHT_EAR,
    LEFT_MOUTH to RIGHT_MOUTH,
    LEFT_SHOULDER to RIGHT_SHOULDER,
    LEFT_SHOULDER to LEFT_ELBOW, LEFT_ELBOW to LEFT_WRIST,
    LEFT_WRIST to LEFT_THUMB, LEFT_WRIST to LEFT_INDEX, LEFT_WRIST to LEFT_PINKY,
    RIGHT_SHOULDER to RIGHT_ELBOW, RIGHT_ELBOW to RIGHT_WRIST,
    RIGHT_WRIST to RIGHT_THUMB, RIGHT_WRIST to RIGHT_INDEX, RIGHT_WRIST to RIGHT_PINKY,
    LEFT_SHOULDER to LEFT_HIP, RIGHT_SHOULDER to RIGHT_HIP,
    LEFT_HIP to RIGHT_HIP,
    LEFT_HIP to LEFT_KNEE, LEFT_KNEE to LEFT_ANKLE, LEFT_ANKLE to LEFT_HEEL, LEFT_ANKLE to LEFT_FOOT_INDEX,
    RIGHT_HIP to RIGHT_KNEE, RIGHT_KNEE to RIGHT_ANKLE, RIGHT_ANKLE to RIGHT_HEEL, RIGHT_ANKLE to RIGHT_FOOT_INDEX,
  )
}

enum class TrackingQuality(val label: String) {
  NO_SUBJECT("No Subject"),
  POOR_LIGHTING("Low Light / Weak"),
  PARTIAL("Partial Body"),
  GOOD("Good Tracking"),
}

data class PoseLandmarkSample(
  val name: String,
  /** Image-normalized X (0..1) for overlay rendering. */
  val normX: Float,
  /** Image-normalized Y (0..1) for overlay rendering. */
  val normY: Float,
  /** 3D camera-relative X (right-handed, meters-scale). */
  val x: Float,
  /** 3D camera-relative Y (up). */
  val y: Float,
  /** 3D camera-relative Z (toward camera). */
  val z: Float,
  /** ML Kit inFrameLikelihood (0..1). */
  val visibility: Float,
) {
  fun toVec3(): Vec3 = Vec3(x, y, z)
}

data class MocapFrame(
  val timestampSec: Float,
  val landmarks: Map<String, PoseLandmarkSample>,
  val trackingConfidence: Float,
  val meanLuma: Float = 128f,
)

data class MocapTake(
  val id: String = "mocap_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val fps: Int = 30,
  val frames: List<MocapFrame>,
  val sourceDescription: String = "CameraX + ML Kit Pose (33 body landmarks)",
  val createdAt: Long = System.currentTimeMillis(),
) {
  val durationSec: Float
    get() = if (frames.size < 2) 0f else (frames.last().timestampSec - frames.first().timestampSec).coerceAtLeast(0f)
}

data class SavedMocapMeta(
  val fileName: String,
  val name: String,
  val frameCount: Int,
  val durationSec: Float,
  val createdAt: Long,
)

data class RetargetResult(
  val clip: AnimationClip,
  val mappedBones: List<String>,
  val skeletonSource: String,
)

/**
 * Pure Kotlin Motion Capture processing engine:
 * - Quality & low-light assessment
 * - EMA smoothing + low-visibility interpolation cleanup
 * - Frame range trimming
 * - 3D landmark → quaternion bone retargeting onto POLYFORGE HumanArmature
 *   AND fuzzy-matched imported GLB/GLTF skeletons (Mixamo, Blender, VRM)
 * - JSON persistence, loading, and animation clip export
 */
object MotionCaptureEngine {
  private const val MOCAP_DIR = "mocap_takes"

  private fun mocapDir(context: Context): File = File(context.filesDir, MOCAP_DIR).apply { mkdirs() }

  fun assessTrackingQuality(frame: MocapFrame?): TrackingQuality {
    if (frame == null || frame.landmarks.isEmpty()) return TrackingQuality.NO_SUBJECT
    if (frame.meanLuma < 42f && frame.trackingConfidence < 0.65f) return TrackingQuality.POOR_LIGHTING
    val coreNames = listOf(
      PoseLandmarkNames.LEFT_SHOULDER,
      PoseLandmarkNames.RIGHT_SHOULDER,
      PoseLandmarkNames.LEFT_HIP,
      PoseLandmarkNames.RIGHT_HIP,
      PoseLandmarkNames.LEFT_KNEE,
      PoseLandmarkNames.RIGHT_KNEE,
    )
    val visibleCore = coreNames.count { (frame.landmarks[it]?.visibility ?: 0f) >= 0.45f }
    if (frame.trackingConfidence < 0.35f) return TrackingQuality.POOR_LIGHTING
    return when {
      visibleCore >= 5 && frame.trackingConfidence >= 0.55f -> TrackingQuality.GOOD
      visibleCore >= 2 -> TrackingQuality.PARTIAL
      else -> TrackingQuality.POOR_LIGHTING
    }
  }

  /**
   * Cleans noisy camera landmarks with exponential moving average (EMA) smoothing
   * and outlier velocity clamping. Lower alpha = smoother (0.1..1.0).
   */
  fun smoothTake(take: MocapTake, alpha: Float = 0.35f, maxJumpPerFrame: Float = 0.65f): MocapTake {
    if (take.frames.size < 2) return take
    val a = alpha.coerceIn(0.08f, 1.0f)
    val out = ArrayList<MocapFrame>(take.frames.size)
    val prevState = HashMap<String, PoseLandmarkSample>()
    for (frame in take.frames) {
      val smoothed = LinkedHashMap<String, PoseLandmarkSample>(frame.landmarks.size)
      for ((name, sample) in frame.landmarks) {
        val prev = prevState[name]
        if (prev == null) {
          smoothed[name] = sample
          prevState[name] = sample
        } else {
          // Hold previous stable value if visibility drops sharply
          if (sample.visibility < 0.25f && prev.visibility >= 0.45f) {
            val held = prev.copy(visibility = prev.visibility * 0.92f)
            smoothed[name] = held
            prevState[name] = held
          } else {
            val dx = (sample.x - prev.x).coerceIn(-maxJumpPerFrame, maxJumpPerFrame)
            val dy = (sample.y - prev.y).coerceIn(-maxJumpPerFrame, maxJumpPerFrame)
            val dz = (sample.z - prev.z).coerceIn(-maxJumpPerFrame, maxJumpPerFrame)
            val clampedX = prev.x + dx
            val clampedY = prev.y + dy
            val clampedZ = prev.z + dz
            val next = PoseLandmarkSample(
              name = name,
              normX = prev.normX + (sample.normX - prev.normX) * a,
              normY = prev.normY + (sample.normY - prev.normY) * a,
              x = prev.x + (clampedX - prev.x) * a,
              y = prev.y + (clampedY - prev.y) * a,
              z = prev.z + (clampedZ - prev.z) * a,
              visibility = prev.visibility + (sample.visibility - prev.visibility) * a,
            )
            smoothed[name] = next
            prevState[name] = next
          }
        }
      }
      out.add(frame.copy(landmarks = smoothed))
    }
    return take.copy(frames = out)
  }

  /**
   * Trims a take to [startSec, endSec] and rebases timestamps to start at 0s.
   */
  fun trimTake(take: MocapTake, startSec: Float, endSec: Float): MocapTake {
    if (take.frames.isEmpty()) return take
    val base = take.frames.first().timestampSec
    val s = min(startSec, endSec)
    val e = max(startSec, endSec)
    val kept = take.frames.filter { f ->
      val rel = f.timestampSec - base
      rel in (s - 1e-4f)..(e + 1e-4f)
    }
    if (kept.isEmpty()) return take
    val newBase = kept.first().timestampSec
    return take.copy(frames = kept.map { it.copy(timestampSec = (it.timestampSec - newBase).coerceAtLeast(0f)) })
  }

  /**
   * Retargets a captured MocapTake onto any compatible humanoid skeleton in [scene].
   * Matches POLYFORGE HumanArmature names as well as Mixamo / Blender / VRM aliases.
   */
  fun retargetToScene(take: MocapTake, scene: SceneData, clipName: String = "${take.name} (Mocap)"): Result<RetargetResult> = runCatching {
    require(take.frames.isNotEmpty()) { "No motion frames recorded yet" }
    val bones = scene.objects.filter { it.type == ObjectType.BONE || it.name.contains("hips", true) || it.name.contains("pelvis", true) || it.name.contains("spine", true) }
    require(bones.isNotEmpty()) { "No compatible skeleton/armature in scene. Add a Human Armature in Rig tab or import a rigged GLB/GLTF." }

    // Canonical logical bone slots mapped to fuzzy lowercase aliases
    val slotAliases: Map<String, List<String>> = mapOf(
      "pelvis" to listOf("pelvis", "hips", "hip", "mixamorig:hips", "j_bip_c_hips"),
      "spine" to listOf("spine", "spine1", "mixamorig:spine", "j_bip_c_spine"),
      "chest" to listOf("chest", "upperchest", "spine2", "mixamorig:spine2", "mixamorig:spine1", "j_bip_c_chest"),
      "neck" to listOf("neck", "mixamorig:neck", "j_bip_c_neck"),
      "head" to listOf("head", "mixamorig:head", "j_bip_c_head"),
      "upperarm_l" to listOf("upperarm_l", "leftarm", "upper_arm.l", "mixamorig:leftarm", "j_bip_l_upperarm"),
      "forearm_l" to listOf("forearm_l", "leftforearm", "forearm.l", "mixamorig:leftforearm", "j_bip_l_lowerarm"),
      "hand_l" to listOf("hand_l", "lefthand", "hand.l", "mixamorig:lefthand", "j_bip_l_hand"),
      "upperarm_r" to listOf("upperarm_r", "rightarm", "upper_arm.r", "mixamorig:rightarm", "j_bip_r_upperarm"),
      "forearm_r" to listOf("forearm_r", "rightforearm", "forearm.r", "mixamorig:rightforearm", "j_bip_r_lowerarm"),
      "hand_r" to listOf("hand_r", "righthand", "hand.r", "mixamorig:righthand", "j_bip_r_hand"),
      "thigh_l" to listOf("thigh_l", "leftupleg", "thigh.l", "mixamorig:leftupleg", "j_bip_l_upperleg"),
      "calf_l" to listOf("calf_l", "leftleg", "shin.l", "mixamorig:leftleg", "j_bip_l_lowerleg"),
      "foot_l" to listOf("foot_l", "leftfoot", "foot.l", "mixamorig:leftfoot", "j_bip_l_foot"),
      "thigh_r" to listOf("thigh_r", "rightupleg", "thigh.r", "mixamorig:rightupleg", "j_bip_r_upperleg"),
      "calf_r" to listOf("calf_r", "rightleg", "shin.r", "mixamorig:rightleg", "j_bip_r_lowerleg"),
      "foot_r" to listOf("foot_r", "rightfoot", "foot.r", "mixamorig:rightfoot", "j_bip_r_foot"),
    )

    val matchedBones = LinkedHashMap<String, SceneObject>()
    for ((slot, aliases) in slotAliases) {
      val hit = bones.firstOrNull { b ->
        val norm = b.name.lowercase().trim()
        aliases.any { it == norm }
      } ?: bones.firstOrNull { b ->
        val norm = b.name.lowercase().replace(" ", "_")
        aliases.any { norm.endsWith(it) || norm.contains(it) }
      }
      if (hit != null) matchedBones[slot] = hit
    }

    require(matchedBones.isNotEmpty()) { "Could not match any bone names to humanoid pose slots." }

    val baseTime = take.frames.first().timestampSec
    val times = FloatArray(take.frames.size) { i -> (take.frames[i].timestampSec - baseTime).coerceAtLeast(0f) }
    // Ensure strictly non-decreasing timestamps
    for (i in 1 until times.size) {
      if (times[i] <= times[i - 1]) times[i] = times[i - 1] + (1f / take.fps.coerceAtLeast(1))
    }

    val tracks = mutableListOf<AnimationTrack>()
    val mappedNames = mutableListOf<String>()

    fun addRotationTrack(slot: String, restDir: Vec3, dirProvider: (MocapFrame) -> Vec3?) {
      val bone = matchedBones[slot] ?: return
      val values = FloatArray(take.frames.size * 4)
      var lastQuat = Quat.IDENTITY
      var anySample = false
      take.frames.forEachIndexed { idx, frame ->
        val dir = dirProvider(frame)
        val q = if (dir != null && dir.lengthSq() > 1e-6f) {
          anySample = true
          val computed = quatFromTwoVectors(restDir, dir.normalized())
          lastQuat = computed
          computed
        } else {
          lastQuat
        }
        val o = idx * 4
        values[o] = q.x; values[o + 1] = q.y; values[o + 2] = q.z; values[o + 3] = q.w
      }
      if (anySample) {
        tracks.add(
          AnimationTrack(
            targetObjectId = bone.id,
            path = AnimationPath.ROTATION,
            interpolation = AnimationInterpolation.LINEAR,
            times = times,
            values = values,
          )
        )
        mappedNames.add(bone.name)
      }
    }

    // Helper vector between landmarks
    fun boneVec(f: MocapFrame, from: String, to: String): Vec3? {
      val a = f.landmarks[from] ?: return null
      val b = f.landmarks[to] ?: return null
      if (a.visibility < 0.2f || b.visibility < 0.2f) return null
      return b.toVec3() - a.toVec3()
    }

    fun midpoint(f: MocapFrame, a: String, b: String): Vec3? {
      val la = f.landmarks[a] ?: return null
      val lb = f.landmarks[b] ?: return null
      if (la.visibility < 0.2f && lb.visibility < 0.2f) return null
      return (la.toVec3() + lb.toVec3()) * 0.5f
    }

    // Pelvis root translation (relative to frame 0 so character stays grounded)
    matchedBones["pelvis"]?.let { pelvis ->
      val origin = midpoint(take.frames.first(), PoseLandmarkNames.LEFT_HIP, PoseLandmarkNames.RIGHT_HIP) ?: Vec3.ZERO
      val restPos = pelvis.transform.position
      val values = FloatArray(take.frames.size * 3)
      var lastPos = restPos
      take.frames.forEachIndexed { idx, frame ->
        val hip = midpoint(frame, PoseLandmarkNames.LEFT_HIP, PoseLandmarkNames.RIGHT_HIP)
        val p = if (hip != null) {
          val delta = hip - origin
          // Keep gentle lateral/vertical translation in meters scale
          Vec3(restPos.x + delta.x * 0.6f, (restPos.y + delta.y * 0.6f).coerceAtLeast(0.25f), restPos.z + delta.z * 0.35f)
        } else lastPos
        lastPos = p
        val o = idx * 3
        values[o] = p.x; values[o + 1] = p.y; values[o + 2] = p.z
      }
      tracks.add(
        AnimationTrack(
          targetObjectId = pelvis.id,
          path = AnimationPath.TRANSLATION,
          interpolation = AnimationInterpolation.LINEAR,
          times = times,
          values = values,
        )
      )
      mappedNames.add("${pelvis.name} (Pos)")
    }

    // Spine / Chest / Neck / Head (rest direction = +Y up)
    addRotationTrack("spine", Vec3.UP) { f ->
      val hip = midpoint(f, PoseLandmarkNames.LEFT_HIP, PoseLandmarkNames.RIGHT_HIP) ?: return@addRotationTrack null
      val sh = midpoint(f, PoseLandmarkNames.LEFT_SHOULDER, PoseLandmarkNames.RIGHT_SHOULDER) ?: return@addRotationTrack null
      sh - hip
    }
    addRotationTrack("chest", Vec3.UP) { f ->
      val hip = midpoint(f, PoseLandmarkNames.LEFT_HIP, PoseLandmarkNames.RIGHT_HIP) ?: return@addRotationTrack null
      val sh = midpoint(f, PoseLandmarkNames.LEFT_SHOULDER, PoseLandmarkNames.RIGHT_SHOULDER) ?: return@addRotationTrack null
      (sh - hip) * 0.5f
    }
    addRotationTrack("neck", Vec3.UP) { f ->
      val sh = midpoint(f, PoseLandmarkNames.LEFT_SHOULDER, PoseLandmarkNames.RIGHT_SHOULDER) ?: return@addRotationTrack null
      val ear = midpoint(f, PoseLandmarkNames.LEFT_EAR, PoseLandmarkNames.RIGHT_EAR) ?: f.landmarks[PoseLandmarkNames.NOSE]?.toVec3() ?: return@addRotationTrack null
      ear - sh
    }
    addRotationTrack("head", Vec3.UP) { f ->
      val ear = midpoint(f, PoseLandmarkNames.LEFT_EAR, PoseLandmarkNames.RIGHT_EAR) ?: return@addRotationTrack null
      val nose = f.landmarks[PoseLandmarkNames.NOSE]?.toVec3() ?: return@addRotationTrack null
      Vec3(nose.x - ear.x, 0.35f, nose.z - ear.z)
    }

    // Left / Right Arms (POLYFORGE rest T-pose: L = +X, R = -X)
    addRotationTrack("upperarm_l", Vec3.RIGHT) { f -> boneVec(f, PoseLandmarkNames.LEFT_SHOULDER, PoseLandmarkNames.LEFT_ELBOW) }
    addRotationTrack("forearm_l", Vec3.RIGHT) { f -> boneVec(f, PoseLandmarkNames.LEFT_ELBOW, PoseLandmarkNames.LEFT_WRIST) }
    addRotationTrack("hand_l", Vec3.RIGHT) { f -> boneVec(f, PoseLandmarkNames.LEFT_WRIST, PoseLandmarkNames.LEFT_INDEX) }

    addRotationTrack("upperarm_r", -Vec3.RIGHT) { f -> boneVec(f, PoseLandmarkNames.RIGHT_SHOULDER, PoseLandmarkNames.RIGHT_ELBOW) }
    addRotationTrack("forearm_r", -Vec3.RIGHT) { f -> boneVec(f, PoseLandmarkNames.RIGHT_ELBOW, PoseLandmarkNames.RIGHT_WRIST) }
    addRotationTrack("hand_r", -Vec3.RIGHT) { f -> boneVec(f, PoseLandmarkNames.RIGHT_WRIST, PoseLandmarkNames.RIGHT_INDEX) }

    // Left / Right Legs (rest direction = -Y down)
    addRotationTrack("thigh_l", -Vec3.UP) { f -> boneVec(f, PoseLandmarkNames.LEFT_HIP, PoseLandmarkNames.LEFT_KNEE) }
    addRotationTrack("calf_l", -Vec3.UP) { f -> boneVec(f, PoseLandmarkNames.LEFT_KNEE, PoseLandmarkNames.LEFT_ANKLE) }
    addRotationTrack("foot_l", Vec3.FORWARD) { f -> boneVec(f, PoseLandmarkNames.LEFT_HEEL, PoseLandmarkNames.LEFT_FOOT_INDEX) }

    addRotationTrack("thigh_r", -Vec3.UP) { f -> boneVec(f, PoseLandmarkNames.RIGHT_HIP, PoseLandmarkNames.RIGHT_KNEE) }
    addRotationTrack("calf_r", -Vec3.UP) { f -> boneVec(f, PoseLandmarkNames.RIGHT_KNEE, PoseLandmarkNames.RIGHT_ANKLE) }
    addRotationTrack("foot_r", Vec3.FORWARD) { f -> boneVec(f, PoseLandmarkNames.RIGHT_HEEL, PoseLandmarkNames.RIGHT_FOOT_INDEX) }

    require(tracks.isNotEmpty()) { "Not enough visible landmarks to generate joint animation tracks." }

    val duration = times.lastOrNull()?.coerceAtLeast(0.1f) ?: 1f
    val clip = AnimationClip(
      id = "clip_mocap_${UUID.randomUUID().toString().take(6)}",
      name = clipName,
      durationSec = duration,
      tracks = tracks,
      isUserClip = true,
    )
    val sourceLabel = if (bones.any { it.name.contains("mixamorig", true) }) "Mixamo GLB/GLTF"
    else if (bones.any { it.name.contains("j_bip", true) }) "VRM GLB/GLTF"
    else if (bones.any { it.name == "UpperArm_L" }) "POLYFORGE HumanArmature"
    else "Rigged Skeleton"
    RetargetResult(clip = clip, mappedBones = mappedNames.distinct(), skeletonSource = sourceLabel)
  }

  /**
   * Computes shortest-arc quaternion rotating unit vector [from] onto unit vector [to].
   */
  fun quatFromTwoVectors(from: Vec3, to: Vec3): Quat {
    val u = from.normalized()
    val v = to.normalized()
    val dot = u.dot(v).coerceIn(-1f, 1f)
    if (dot > 0.9999f) return Quat.IDENTITY
    if (dot < -0.9999f) {
      var ortho = Vec3.RIGHT.cross(u)
      if (ortho.lengthSq() < 1e-4f) ortho = Vec3.FORWARD.cross(u)
      return Quat.fromAxisAngle(ortho.normalized(), Math.PI.toFloat())
    }
    val axis = u.cross(v)
    val s = sqrt((1f + dot) * 2f)
    val invS = 1f / s
    return Quat(axis.x * invS, axis.y * invS, axis.z * invS, s * 0.5f).normalized()
  }

  /**
   * Computes an angular delta summary between two frames (useful for UI cleanup readout).
   */
  fun averageJitter(take: MocapTake): Float {
    if (take.frames.size < 3) return 0f
    var sum = 0f
    var count = 0
    for (i in 1 until take.frames.size - 1) {
      val prev = take.frames[i - 1].landmarks
      val cur = take.frames[i].landmarks
      val next = take.frames[i + 1].landmarks
      for ((k, c) in cur) {
        val p = prev[k] ?: continue
        val n = next[k] ?: continue
        val mid = (p.toVec3() + n.toVec3()) * 0.5f
        sum += c.toVec3().distanceTo(mid)
        count++
      }
    }
    return if (count > 0) sum / count else 0f
  }

  // ---- Serialization & Storage ----

  fun serializeTakeToJson(take: MocapTake): String {
    val root = JSONObject()
    root.put("format", "polyforge_mocap_v1")
    root.put("id", take.id)
    root.put("name", take.name)
    root.put("fps", take.fps)
    root.put("sourceDescription", take.sourceDescription)
    root.put("createdAt", take.createdAt)
    val framesArr = JSONArray()
    take.frames.forEach { f ->
      val fo = JSONObject()
      fo.put("t", f.timestampSec.toDouble())
      fo.put("c", f.trackingConfidence.toDouble())
      fo.put("l", f.meanLuma.toDouble())
      val lmObj = JSONObject()
      f.landmarks.forEach { (k, s) ->
        lmObj.put(
          k,
          JSONArray().apply {
            put(s.normX.toDouble()); put(s.normY.toDouble())
            put(s.x.toDouble()); put(s.y.toDouble()); put(s.z.toDouble())
            put(s.visibility.toDouble())
          },
        )
      }
      fo.put("lm", lmObj)
      framesArr.put(fo)
    }
    root.put("frames", framesArr)
    return root.toString()
  }

  fun deserializeTakeFromJson(json: String): MocapTake? = runCatching {
    val root = JSONObject(json)
    val framesArr = root.getJSONArray("frames")
    val frames = (0 until framesArr.length()).map { i ->
      val fo = framesArr.getJSONObject(i)
      val lmObj = fo.getJSONObject("lm")
      val map = LinkedHashMap<String, PoseLandmarkSample>()
      lmObj.keys().forEach { k ->
        val a = lmObj.getJSONArray(k)
        map[k] = PoseLandmarkSample(
          name = k,
          normX = a.optDouble(0, 0.5).toFloat(),
          normY = a.optDouble(1, 0.5).toFloat(),
          x = a.optDouble(2, 0.0).toFloat(),
          y = a.optDouble(3, 0.0).toFloat(),
          z = a.optDouble(4, 0.0).toFloat(),
          visibility = a.optDouble(5, 0.0).toFloat(),
        )
      }
      MocapFrame(
        timestampSec = fo.getDouble("t").toFloat(),
        landmarks = map,
        trackingConfidence = fo.optDouble("c", 0.0).toFloat(),
        meanLuma = fo.optDouble("l", 128.0).toFloat(),
      )
    }
    MocapTake(
      id = root.optString("id", "mocap_${UUID.randomUUID().toString().take(8)}"),
      name = root.optString("name", "Mocap Take"),
      fps = root.optInt("fps", 30),
      frames = frames,
      sourceDescription = root.optString("sourceDescription", "CameraX + ML Kit Pose"),
      createdAt = root.optLong("createdAt", System.currentTimeMillis()),
    )
  }.getOrNull()

  fun serializeAnimationClipToJson(clip: AnimationClip, skeletonName: String = "HumanArmature"): String {
    val root = JSONObject()
    root.put("format", "polyforge_anim_v1")
    root.put("id", clip.id)
    root.put("name", clip.name)
    root.put("skeleton", skeletonName)
    root.put("durationSec", clip.durationSec.toDouble())
    val tracksArr = JSONArray()
    clip.tracks.forEach { tr ->
      tracksArr.put(
        JSONObject().apply {
          put("targetObjectId", tr.targetObjectId)
          put("path", tr.path.name)
          put("interpolation", tr.interpolation.name)
          put("times", JSONArray().apply { tr.times.forEach { put(it.toDouble()) } })
          put("values", JSONArray().apply { tr.values.forEach { put(it.toDouble()) } })
        },
      )
    }
    root.put("tracks", tracksArr)
    return root.toString(2)
  }

  fun saveTakeToStorage(context: Context, take: MocapTake): Result<File> = runCatching {
    val safeName = take.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_').ifBlank { "take" }
    val out = File(mocapDir(context), "${safeName}_${take.id}.mocap.json")
    out.writeText(serializeTakeToJson(take))
    out
  }

  fun listSavedTakes(context: Context): List<SavedMocapMeta> =
    mocapDir(context).listFiles { f -> f.name.endsWith(".mocap.json") }
      ?.mapNotNull { file ->
        runCatching {
          val root = JSONObject(file.readText())
          val frames = root.getJSONArray("frames")
          val dur = if (frames.length() >= 2) {
            (frames.getJSONObject(frames.length() - 1).getDouble("t") - frames.getJSONObject(0).getDouble("t")).toFloat().coerceAtLeast(0f)
          } else 0f
          SavedMocapMeta(
            fileName = file.name,
            name = root.optString("name", file.nameWithoutExtension),
            frameCount = frames.length(),
            durationSec = dur,
            createdAt = root.optLong("createdAt", file.lastModified()),
          )
        }.getOrNull()
      }
      ?.sortedByDescending { it.createdAt }
      ?: emptyList()

  fun loadTakeFromStorage(context: Context, fileName: String): Result<MocapTake> = runCatching {
    val dir = mocapDir(context).canonicalFile
    val target = File(dir, File(fileName).name).canonicalFile
    require(target.path.startsWith(dir.path + File.separator)) { "Invalid mocap file path" }
    deserializeTakeFromJson(target.readText()) ?: error("Corrupt mocap take file")
  }

  fun deleteTakeFromStorage(context: Context, fileName: String): Boolean {
    val dir = mocapDir(context).canonicalFile
    val target = File(dir, File(fileName).name).canonicalFile
    if (!target.path.startsWith(dir.path + File.separator)) return false
    return target.delete()
  }

  fun exportJsonToUri(context: Context, uri: Uri, jsonContent: String): Result<Unit> = runCatching {
    val out = context.contentResolver.openOutputStream(uri) ?: error("Unable to open output destination")
    out.use { it.write(jsonContent.toByteArray(Charsets.UTF_8)); it.flush() }
  }
}

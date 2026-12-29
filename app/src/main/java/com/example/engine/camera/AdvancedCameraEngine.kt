package com.example.engine.camera

import com.example.engine.math.Vec3
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.CameraProjectionType
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Step 47 – Advanced 3D Camera Rig, Path, Constraint, Shot & Framing Guide Engine.
 * Works directly with SceneData cameras and bakes real AnimationTrack keyframes into SceneData.animations.
 */
enum class CameraRigType(val label: String) {
  FREE("Free"),
  DOLLY("Dolly"),
  CRANE_BOOM("Crane"),
  ORBIT_TURNTABLE("Orbit"),
  TWO_NODE_TARGET("Track-To"),
}

enum class FramingGuide(val label: String) {
  NONE("None"),
  RULE_OF_THIRDS("Thirds"),
  GOLDEN_RATIO("Golden"),
  SAFE_ZONES("Safe Zones"),
  CENTER_CROSS("Center"),
  LETTERBOX_239("2.39:1"),
}

enum class CameraAspectRatio(val label: String, val ratio: Float) {
  WIDESCREEN_16_9("16:9", 16f / 9f),
  CINEMASCOPE_239("2.39:1", 2.39f),
  CLASSIC_4_3("4:3", 4f / 3f),
  SQUARE_1_1("1:1", 1f),
  VERTICAL_9_16("9:16", 9f / 16f),
}

data class CameraConstraint(
  val cameraId: String,
  val trackTargetObjectId: String? = null,
  val copyLocationObjectId: String? = null,
  val copyLocationOffset: Vec3 = Vec3(0f, 1.5f, 5f),
  val minDistance: Float = 0.5f,
  val maxDistance: Float = 40f,
  val lockRoll: Boolean = true,
)

data class CameraPathConfig(
  val id: String = "cpath_${UUID.randomUUID().toString().take(8)}",
  val name: String = "Orbit Path",
  val cameraId: String,
  val controlPoints: List<Vec3> = listOf(
    Vec3(0f, 2.2f, 6f),
    Vec3(6f, 2.5f, 0f),
    Vec3(0f, 2.2f, -6f),
    Vec3(-6f, 2.5f, 0f),
  ),
  val closed: Boolean = true,
  val lookAtObjectId: String? = null,
  val lookAtPoint: Vec3 = Vec3(0f, 0.7f, 0f),
  val startFrame: Int = 0,
  val endFrame: Int = 96,
)

data class CameraShot(
  val id: String = "shot_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val cameraId: String,
  val startFrame: Int,
  val endFrame: Int,
  val focalLengthMm: Float = 35f,
  val aspectRatio: CameraAspectRatio = CameraAspectRatio.WIDESCREEN_16_9,
  val notes: String = "",
)

object AdvancedCameraEngine {

  /** Creates a camera object configured for a specific rig preset and adds it to the scene. */
  fun createCameraRig(
    scene: SceneData,
    rigType: CameraRigType,
    name: String = "${rigType.label} Cam",
    targetObjectId: String? = null,
  ): Pair<SceneData, SceneObject> {
    val targetPos = targetObjectId?.let { scene.findObject(it)?.transform?.position } ?: Vec3(0f, 0.6f, 0f)
    val camPos = when (rigType) {
      CameraRigType.FREE -> Vec3(4f, 2.4f, 5.5f)
      CameraRigType.DOLLY -> Vec3(0f, 1.5f, 6.2f)
      CameraRigType.CRANE_BOOM -> Vec3(0f, 5.2f, 6.8f)
      CameraRigType.ORBIT_TURNTABLE -> Vec3(5.8f, 2.2f, 5.8f)
      CameraRigType.TWO_NODE_TARGET -> Vec3(targetPos.x + 3.5f, targetPos.y + 1.8f, targetPos.z + 5.0f)
    }
    val rot = computeLookAtEulerDeg(camPos, targetPos)
    val focalMm = when (rigType) {
      CameraRigType.DOLLY -> 50f
      CameraRigType.CRANE_BOOM -> 24f
      CameraRigType.ORBIT_TURNTABLE -> 35f
      CameraRigType.TWO_NODE_TARGET -> 85f
      CameraRigType.FREE -> 35f
    }
    val camObj = SceneObject(
      id = "cam_${UUID.randomUUID().toString().take(8)}",
      name = name,
      type = ObjectType.CAMERA,
      transform = Transform(position = camPos, rotationDeg = rot),
      cameraSettings = CameraSettings(
        projection = CameraProjectionType.PERSPECTIVE,
        focalLengthMm = focalMm,
        fovDeg = CameraSettings.fovFromFocalLength(focalMm),
        dofEnabled = rigType == CameraRigType.TWO_NODE_TARGET,
        focusDistance = hypot(hypot(camPos.x - targetPos.x, camPos.y - targetPos.y), camPos.z - targetPos.z).coerceIn(1f, 30f),
        apertureFStop = 2.8f,
      ),
    )
    return scene.copy(objects = scene.objects + camObj) to camObj
  }

  /** Evaluates a smooth Catmull-Rom spline position at normalized parameter t in [0, 1]. */
  fun samplePath(path: CameraPathConfig, tNorm: Float): Vec3 {
    val pts = path.controlPoints
    if (pts.isEmpty()) return Vec3(0f, 2f, 6f)
    if (pts.size == 1) return pts.first()
    val t = tNorm.coerceIn(0f, 1f)
    val segCount = if (path.closed) pts.size else pts.size - 1
    val scaled = t * segCount
    val i1 = scaled.toInt().coerceIn(0, segCount - 1)
    val u = scaled - i1

    fun ptAt(idx: Int): Vec3 =
      if (path.closed) pts[((idx % pts.size) + pts.size) % pts.size]
      else pts[idx.coerceIn(0, pts.lastIndex)]

    val p0 = ptAt(i1 - 1)
    val p1 = ptAt(i1)
    val p2 = ptAt(i1 + 1)
    val p3 = ptAt(i1 + 2)
    val u2 = u * u
    val u3 = u2 * u
    fun catmull(a: Float, b: Float, c: Float, d: Float): Float =
      0.5f * ((2f * b) + (-a + c) * u + (2f * a - 5f * b + 4f * c - d) * u2 + (-a + 3f * b - 3f * c + d) * u3)

    return Vec3(
      catmull(p0.x, p1.x, p2.x, p3.x),
      catmull(p0.y, p1.y, p2.y, p3.y),
      catmull(p0.z, p1.z, p2.z, p3.z),
    )
  }

  /** Computes camera Euler rotation (degrees) looking from eye toward target (right-handed -Z forward). */
  fun computeLookAtEulerDeg(eye: Vec3, target: Vec3): Vec3 {
    val dx = target.x - eye.x
    val dy = target.y - eye.y
    val dz = target.z - eye.z
    val horiz = hypot(dx, dz).coerceAtLeast(1e-4f)
    val yawDeg = Math.toDegrees(atan2(-dx.toDouble(), -dz.toDouble())).toFloat()
    val pitchDeg = Math.toDegrees(atan2(dy.toDouble(), horiz.toDouble())).toFloat().coerceIn(-89f, 89f)
    return Vec3(pitchDeg, yawDeg, 0f)
  }

  /** Applies active camera constraints (Copy Location, Distance Clamp, Track-To) directly to SceneData. */
  fun applyConstraint(scene: SceneData, constraint: CameraConstraint): SceneData {
    val cam = scene.findObject(constraint.cameraId) ?: return scene
    var pos = cam.transform.position
    constraint.copyLocationObjectId?.let { refId ->
      scene.findObject(refId)?.let { ref ->
        pos = Vec3(
          ref.transform.position.x + constraint.copyLocationOffset.x,
          ref.transform.position.y + constraint.copyLocationOffset.y,
          ref.transform.position.z + constraint.copyLocationOffset.z,
        )
      }
    }
    var rot = cam.transform.rotationDeg
    constraint.trackTargetObjectId?.let { tgtId ->
      scene.findObject(tgtId)?.let { tgt ->
        val tPos = tgt.transform.position
        val dx = pos.x - tPos.x
        val dy = pos.y - tPos.y
        val dz = pos.z - tPos.z
        val dist = hypot(hypot(dx, dy), dz)
        if (dist > 1e-4f) {
          val clamped = dist.coerceIn(constraint.minDistance, constraint.maxDistance)
          if (clamped != dist) {
            val s = clamped / dist
            pos = Vec3(tPos.x + dx * s, tPos.y + dy * s, tPos.z + dz * s)
          }
        }
        val aimed = computeLookAtEulerDeg(pos, tPos)
        rot = Vec3(aimed.x, aimed.y, if (constraint.lockRoll) 0f else rot.z)
      }
    }
    return scene.copy(
      objects = scene.objects.map {
        if (it.id == cam.id) it.copy(transform = it.transform.copy(position = pos, rotationDeg = rot)) else it
      },
    )
  }

  /** Generates a real turntable orbit path around a target point. */
  fun createOrbitPath(cameraId: String, center: Vec3 = Vec3(0f, 0.7f, 0f), radius: Float = 6f, height: Float = 2.4f, segments: Int = 8): CameraPathConfig {
    val pts = (0 until segments.coerceAtLeast(4)).map { i ->
      val ang = (i.toFloat() / segments.coerceAtLeast(4)) * Math.PI.toFloat() * 2f
      Vec3(center.x + sin(ang) * radius, height, center.z + cos(ang) * radius)
    }
    return CameraPathConfig(
      name = "Orbit Path",
      cameraId = cameraId,
      controlPoints = pts,
      closed = true,
      lookAtPoint = center,
    )
  }

  /** Bakes a CameraPathConfig into a real AnimationClip driving the camera object's translation & rotation. */
  fun bakePathToAnimationClip(
    scene: SceneData,
    path: CameraPathConfig,
    fps: Int = 24,
    clipName: String = "${path.name} Clip",
  ): Pair<SceneData, AnimationClip> {
    val safeFps = fps.coerceIn(12, 60)
    val startF = path.startFrame.coerceAtLeast(0)
    val endF = path.endFrame.coerceAtLeast(startF + 1)
    val sampleCount = ((endF - startF) / 2).coerceIn(4, 90)
    val times = FloatArray(sampleCount + 1)
    val posVals = FloatArray((sampleCount + 1) * 3)
    val rotVals = FloatArray((sampleCount + 1) * 4)

    val lookTarget = path.lookAtObjectId?.let { scene.findObject(it)?.transform?.position } ?: path.lookAtPoint
    for (i in 0..sampleCount) {
      val tNorm = i.toFloat() / sampleCount.toFloat()
      val frame = startF + (endF - startF) * tNorm
      times[i] = frame / safeFps.toFloat()
      val pos = samplePath(path, tNorm)
      posVals[i * 3] = pos.x
      posVals[i * 3 + 1] = pos.y
      posVals[i * 3 + 2] = pos.z
      val euler = computeLookAtEulerDeg(pos, lookTarget)
      val q = eulerDegToQuat(euler)
      rotVals[i * 4] = q[0]; rotVals[i * 4 + 1] = q[1]; rotVals[i * 4 + 2] = q[2]; rotVals[i * 4 + 3] = q[3]
    }
    val clip = AnimationClip(
      id = "clip_cam_${UUID.randomUUID().toString().take(8)}",
      name = clipName,
      durationSec = (endF - startF).toFloat() / safeFps.toFloat(),
      tracks = listOf(
        AnimationTrack(path.cameraId, AnimationPath.TRANSLATION, AnimationInterpolation.LINEAR, times, posVals),
        AnimationTrack(path.cameraId, AnimationPath.ROTATION, AnimationInterpolation.LINEAR, times, rotVals),
      ),
      isUserClip = true,
    )
    return scene.copy(animations = scene.animations + clip) to clip
  }

  /** Returns the active CameraShot covering the given timeline frame, if any. */
  fun resolveActiveShot(shots: List<CameraShot>, frame: Int): CameraShot? =
    shots.firstOrNull { frame in it.startFrame..it.endFrame }

  private fun eulerDegToQuat(deg: Vec3): FloatArray {
    val rx = Math.toRadians(deg.x.toDouble()) * 0.5
    val ry = Math.toRadians(deg.y.toDouble()) * 0.5
    val rz = Math.toRadians(deg.z.toDouble()) * 0.5
    val cx = cos(rx); val sx = sin(rx)
    val cy = cos(ry); val sy = sin(ry)
    val cz = cos(rz); val sz = sin(rz)
    val w = (cx * cy * cz + sx * sy * sz).toFloat()
    val x = (sx * cy * cz - cx * sy * sz).toFloat()
    val y = (cx * sy * cz + sx * cy * sz).toFloat()
    val z = (cx * cy * sz - sx * sy * cz).toFloat()
    return floatArrayOf(x, y, z, w)
  }

  fun serializeShots(shots: List<CameraShot>): String {
    val arr = JSONArray()
    shots.forEach { s ->
      arr.put(
        JSONObject().apply {
          put("id", s.id); put("name", s.name); put("cameraId", s.cameraId)
          put("startFrame", s.startFrame); put("endFrame", s.endFrame)
          put("focalLengthMm", s.focalLengthMm.toDouble())
          put("aspectRatio", s.aspectRatio.name)
          put("notes", s.notes)
        },
      )
    }
    return arr.toString(2)
  }

  fun deserializeShots(json: String): List<CameraShot> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { i ->
      val o = arr.getJSONObject(i)
      CameraShot(
        id = o.optString("id", "shot_$i"),
        name = o.optString("name", "Shot ${i + 1}"),
        cameraId = o.optString("cameraId", ""),
        startFrame = o.optInt("startFrame", 0),
        endFrame = o.optInt("endFrame", 48),
        focalLengthMm = o.optDouble("focalLengthMm", 35.0).toFloat(),
        aspectRatio = CameraAspectRatio.entries.firstOrNull { it.name == o.optString("aspectRatio") } ?: CameraAspectRatio.WIDESCREEN_16_9,
        notes = o.optString("notes", ""),
      )
    }
  }.getOrDefault(emptyList())
}

package com.example.engine.scene

import com.example.engine.math.Quat
import com.example.engine.math.Vec3

/**
 * Deterministic animation evaluator shared between live viewport playback,
 * offscreen rendering, and animation-to-video MP4 export so frame timing is exact.
 */
object SceneEvaluator {

  fun evaluateAtFrame(scene: SceneData, clip: AnimationClip?, frame: Float, fps: Int): SceneData {
    if (clip == null || clip.tracks.isEmpty()) return scene
    val timeSec = (frame / fps.coerceAtLeast(1)).coerceIn(0f, clip.durationSec.coerceAtLeast(0.001f))
    return evaluateAtTime(scene, clip, timeSec)
  }

  fun evaluateAtTime(scene: SceneData, clip: AnimationClip?, timeSec: Float): SceneData {
    if (clip == null || clip.tracks.isEmpty()) return scene
    val clamped = timeSec.coerceIn(0f, clip.durationSec.coerceAtLeast(0.001f))
    val byObject = clip.tracks.groupBy { it.targetObjectId }
    val updated = scene.objects.map { obj ->
      val tracks = byObject[obj.id] ?: return@map obj
      var t = obj.transform
      for (track in tracks) {
        when (track.path) {
          AnimationPath.TRANSLATION -> sampleVec3(track, clamped)?.let { t = t.copy(position = it) }
          AnimationPath.SCALE -> sampleVec3(track, clamped)?.let { t = t.copy(scale = it) }
          AnimationPath.ROTATION -> sampleQuat(track, clamped)?.let { t = t.copy(rotationDeg = it.toEulerDeg()) }
        }
      }
      obj.copy(transform = t)
    }
    return scene.copy(objects = updated)
  }

  fun sampleVec3(track: AnimationTrack, timeSec: Float): Vec3? {
    val times = track.times
    val vals = track.values
    if (times.isEmpty()) return null
    val stride = if (track.interpolation == AnimationInterpolation.CUBICSPLINE) 9 else 3
    val offset = if (track.interpolation == AnimationInterpolation.CUBICSPLINE) 3 else 0
    if (times.size == 1 || timeSec <= times.first()) {
      return if (vals.size >= offset + 3) Vec3(vals[offset], vals[offset + 1], vals[offset + 2]) else null
    }
    if (timeSec >= times.last()) {
      val base = times.lastIndex * stride + offset
      return if (base + 2 < vals.size) Vec3(vals[base], vals[base + 1], vals[base + 2]) else null
    }
    val i = findSegment(times, timeSec)
    val t0 = times[i]
    val t1 = times[i + 1]
    val dt = (t1 - t0).coerceAtLeast(1e-6f)
    val rawU = if (track.interpolation == AnimationInterpolation.STEP) 0f else ((timeSec - t0) / dt).coerceIn(0f, 1f)
    val alpha = applyEasing(rawU, track.interpolation, track.easing)
    val b0 = i * stride + offset
    val b1 = (i + 1) * stride + offset
    if (b1 + 2 >= vals.size) return null
    val p0 = Vec3(vals[b0], vals[b0 + 1], vals[b0 + 2])
    val p1 = Vec3(vals[b1], vals[b1 + 1], vals[b1 + 2])
    return when (track.interpolation) {
      AnimationInterpolation.STEP -> p0
      AnimationInterpolation.CUBICSPLINE -> {
        val m0b = i * stride + 6
        val m1b = (i + 1) * stride
        val m0 = if (m0b + 2 < vals.size) Vec3(vals[m0b], vals[m0b + 1], vals[m0b + 2]) * dt else Vec3.ZERO
        val m1 = if (m1b + 2 < vals.size) Vec3(vals[m1b], vals[m1b + 1], vals[m1b + 2]) * dt else Vec3.ZERO
        evalHermiteVec3(p0, m0, p1, m1, alpha)
      }
      AnimationInterpolation.BEZIER -> {
        val slope = p1 - p0
        val m0 = slope * (1f + track.tangentOut).coerceIn(0f, 2.5f)
        val m1 = slope * (1f + track.tangentIn).coerceIn(0f, 2.5f)
        evalHermiteVec3(p0, m0, p1, m1, alpha)
      }
      AnimationInterpolation.LINEAR -> Vec3.lerp(p0, p1, alpha)
    }
  }

  fun sampleQuat(track: AnimationTrack, timeSec: Float): Quat? {
    val times = track.times
    val vals = track.values
    if (times.isEmpty()) return null
    val stride = if (track.interpolation == AnimationInterpolation.CUBICSPLINE) 12 else 4
    val offset = if (track.interpolation == AnimationInterpolation.CUBICSPLINE) 4 else 0
    if (times.size == 1 || timeSec <= times.first()) {
      return if (vals.size >= offset + 4) Quat(vals[offset], vals[offset + 1], vals[offset + 2], vals[offset + 3]).normalized() else null
    }
    if (timeSec >= times.last()) {
      val base = times.lastIndex * stride + offset
      return if (base + 3 < vals.size) Quat(vals[base], vals[base + 1], vals[base + 2], vals[base + 3]).normalized() else null
    }
    val i = findSegment(times, timeSec)
    val t0 = times[i]
    val t1 = times[i + 1]
    val rawU = if (track.interpolation == AnimationInterpolation.STEP || t1 - t0 < 1e-6f) 0f else ((timeSec - t0) / (t1 - t0)).coerceIn(0f, 1f)
    val alpha = applyEasing(rawU, track.interpolation, track.easing)
    val b0 = i * stride + offset
    val b1 = (i + 1) * stride + offset
    if (b1 + 3 >= vals.size) return null
    val q0 = Quat(vals[b0], vals[b0 + 1], vals[b0 + 2], vals[b0 + 3]).normalized()
    val q1 = Quat(vals[b1], vals[b1 + 1], vals[b1 + 2], vals[b1 + 3]).normalized()
    return Quat.slerp(q0, q1, alpha)
  }

  fun applyEasing(u: Float, interpolation: AnimationInterpolation, easing: EasingType): Float {
    val t = u.coerceIn(0f, 1f)
    if (interpolation == AnimationInterpolation.STEP) return 0f
    return when (easing) {
      EasingType.AUTO -> if (interpolation == AnimationInterpolation.BEZIER) t * t * (3f - 2f * t) else t
      EasingType.EASE_IN -> t * t
      EasingType.EASE_OUT -> 1f - (1f - t) * (1f - t)
      EasingType.EASE_IN_OUT -> if (t < 0.5f) 2f * t * t else 1f - ((-2f * t + 2f).let { it * it }) * 0.5f
    }
  }

  private fun evalHermiteVec3(p0: Vec3, m0: Vec3, p1: Vec3, m1: Vec3, t: Float): Vec3 {
    val t2 = t * t
    val t3 = t2 * t
    val h00 = 2f * t3 - 3f * t2 + 1f
    val h10 = t3 - 2f * t2 + t
    val h01 = -2f * t3 + 3f * t2
    val h11 = t3 - t2
    return p0 * h00 + m0 * h10 + p1 * h01 + m1 * h11
  }

  private fun findSegment(times: FloatArray, t: Float): Int {
    var lo = 0
    var hi = times.size - 2
    while (lo <= hi) {
      val mid = (lo + hi) ushr 1
      if (t < times[mid]) hi = mid - 1
      else if (t >= times[mid + 1]) lo = mid + 1
      else return mid
    }
    return lo.coerceIn(0, times.size - 2)
  }
}

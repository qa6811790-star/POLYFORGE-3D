package com.example.engine.animation

import com.example.engine.math.Quat
import com.example.engine.math.Vec3
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.EasingType
import com.example.engine.scene.SceneEvaluator
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

data class KeyframeRef(
  val targetObjectId: String,
  val path: AnimationPath,
  val timeSec: Float,
)

data class KeyframeClipboard(
  val sourcePath: AnimationPath,
  val entries: List<Pair<Float, FloatArray>>, // relativeOffsetSec to packed value tuple
)

/**
 * Step 40: Pure, deterministic animation editor operations for Timeline, Dope Sheet,
 * Graph Editor, Action Editor, and Keyframe Editor.
 */
object AnimationEditorEngine {

  private fun tupleSize(path: AnimationPath): Int = if (path == AnimationPath.ROTATION) 4 else 3

  fun packValue(path: AnimationPath, vec: Vec3): FloatArray =
    if (path == AnimationPath.ROTATION) {
      val q = Quat.fromEulerDeg(vec).normalized()
      floatArrayOf(q.x, q.y, q.z, q.w)
    } else {
      floatArrayOf(vec.x, vec.y, vec.z)
    }

  fun insertOrUpdateKeyframe(
    clip: AnimationClip,
    targetObjectId: String,
    path: AnimationPath,
    timeSec: Float,
    valueVec: Vec3,
    interpolation: AnimationInterpolation = AnimationInterpolation.LINEAR,
    easing: EasingType = EasingType.AUTO,
  ): AnimationClip {
    val t = timeSec.coerceAtLeast(0f)
    val packed = packValue(path, valueVec)
    val comp = tupleSize(path)
    val existingIdx = clip.tracks.indexOfFirst { it.targetObjectId == targetObjectId && it.path == path }
    val nextTracks = clip.tracks.toMutableList()

    if (existingIdx < 0) {
      nextTracks.add(
        AnimationTrack(
          targetObjectId = targetObjectId,
          path = path,
          interpolation = interpolation,
          times = floatArrayOf(t),
          values = packed,
          easing = easing,
        )
      )
    } else {
      val tr = nextTracks[existingIdx]
      val pairs = unpackLinear(tr, comp).toMutableList()
      val match = pairs.indexOfFirst { abs(it.first - t) < 1e-3f }
      if (match >= 0) pairs[match] = t to packed else pairs.add(t to packed)
      pairs.sortBy { it.first }
      nextTracks[existingIdx] = tr.copy(
        times = pairs.map { it.first }.toFloatArray(),
        values = flattenTuples(pairs.map { it.second }),
        interpolation = if (tr.interpolation == AnimationInterpolation.CUBICSPLINE) AnimationInterpolation.LINEAR else tr.interpolation,
      )
    }
    return clip.copy(
      durationSec = maxOf(clip.durationSec, t + 0.001f),
      tracks = nextTracks,
      isUserClip = true,
    )
  }

  fun deleteKeyframe(clip: AnimationClip, ref: KeyframeRef): AnimationClip {
    val nextTracks = clip.tracks.mapNotNull { tr ->
      if (tr.targetObjectId != ref.targetObjectId || tr.path != ref.path) return@mapNotNull tr
      val comp = tupleSize(tr.path)
      val kept = unpackLinear(tr, comp).filterNot { abs(it.first - ref.timeSec) < 1e-3f }
      if (kept.isEmpty()) null
      else tr.copy(
        times = kept.map { it.first }.toFloatArray(),
        values = flattenTuples(kept.map { it.second }),
      )
    }
    return clip.copy(tracks = nextTracks)
  }

  fun moveKeyframe(clip: AnimationClip, ref: KeyframeRef, newTimeSec: Float): AnimationClip {
    val nt = newTimeSec.coerceAtLeast(0f)
    val nextTracks = clip.tracks.map { tr ->
      if (tr.targetObjectId != ref.targetObjectId || tr.path != ref.path) return@map tr
      val comp = tupleSize(tr.path)
      val pairs = unpackLinear(tr, comp).map { (t, v) ->
        if (abs(t - ref.timeSec) < 1e-3f) nt to v else t to v
      }.sortedBy { it.first }
      tr.copy(times = pairs.map { it.first }.toFloatArray(), values = flattenTuples(pairs.map { it.second }))
    }
    return clip.copy(durationSec = maxOf(clip.durationSec, nt), tracks = nextTracks)
  }

  fun duplicateKeyframe(clip: AnimationClip, ref: KeyframeRef, offsetSec: Float = 0.25f): AnimationClip {
    val tr = clip.tracks.firstOrNull { it.targetObjectId == ref.targetObjectId && it.path == ref.path } ?: return clip
    val comp = tupleSize(tr.path)
    val pairs = unpackLinear(tr, comp).toMutableList()
    val src = pairs.firstOrNull { abs(it.first - ref.timeSec) < 1e-3f } ?: return clip
    val newTime = (src.first + offsetSec).coerceAtLeast(0f)
    pairs.add(newTime to src.second.copyOf())
    pairs.sortBy { it.first }
    val nextTracks = clip.tracks.map {
      if (it.targetObjectId == ref.targetObjectId && it.path == ref.path) {
        it.copy(times = pairs.map { p -> p.first }.toFloatArray(), values = flattenTuples(pairs.map { p -> p.second }))
      } else it
    }
    return clip.copy(durationSec = maxOf(clip.durationSec, newTime), tracks = nextTracks)
  }

  fun scaleKeyframes(clip: AnimationClip, factor: Float, targetObjectId: String? = null): AnimationClip {
    val f = factor.coerceIn(0.25f, 4f)
    val nextTracks = clip.tracks.map { tr ->
      if (targetObjectId != null && tr.targetObjectId != targetObjectId) tr
      else tr.copy(times = FloatArray(tr.times.size) { tr.times[it] * f })
    }
    val maxT = nextTracks.maxOfOrNull { it.times.lastOrNull() ?: 0f } ?: clip.durationSec
    return clip.copy(durationSec = maxOf(0.5f, maxT), tracks = nextTracks)
  }

  fun copyKeyframes(clip: AnimationClip, refs: List<KeyframeRef>): KeyframeClipboard? {
    if (refs.isEmpty()) return null
    val first = refs.first()
    val baseTime = refs.minOf { it.timeSec }
    val tr = clip.tracks.firstOrNull { it.targetObjectId == first.targetObjectId && it.path == first.path } ?: return null
    val comp = tupleSize(tr.path)
    val pairs = unpackLinear(tr, comp)
    val copied = refs.mapNotNull { r ->
      pairs.firstOrNull { abs(it.first - r.timeSec) < 1e-3f }?.let { (it.first - baseTime) to it.second.copyOf() }
    }
    return if (copied.isEmpty()) null else KeyframeClipboard(first.path, copied)
  }

  fun pasteKeyframes(clip: AnimationClip, targetObjectId: String, clipboard: KeyframeClipboard, atTimeSec: Float): AnimationClip {
    val comp = tupleSize(clipboard.sourcePath)
    val existingIdx = clip.tracks.indexOfFirst { it.targetObjectId == targetObjectId && it.path == clipboard.sourcePath }
    val nextTracks = clip.tracks.toMutableList()
    val pasted = clipboard.entries.map { (off, v) -> (atTimeSec + off).coerceAtLeast(0f) to v.copyOf() }
    if (existingIdx < 0) {
      val sorted = pasted.sortedBy { it.first }
      nextTracks.add(
        AnimationTrack(
          targetObjectId = targetObjectId,
          path = clipboard.sourcePath,
          interpolation = AnimationInterpolation.LINEAR,
          times = sorted.map { it.first }.toFloatArray(),
          values = flattenTuples(sorted.map { it.second }),
        )
      )
    } else {
      val tr = nextTracks[existingIdx]
      val merged = unpackLinear(tr, comp).toMutableList()
      for ((t, v) in pasted) {
        val m = merged.indexOfFirst { abs(it.first - t) < 1e-3f }
        if (m >= 0) merged[m] = t to v else merged.add(t to v)
      }
      merged.sortBy { it.first }
      nextTracks[existingIdx] = tr.copy(times = merged.map { it.first }.toFloatArray(), values = flattenTuples(merged.map { it.second }))
    }
    val maxT = nextTracks.maxOfOrNull { it.times.lastOrNull() ?: 0f } ?: clip.durationSec
    return clip.copy(durationSec = maxOf(clip.durationSec, maxT), tracks = nextTracks, isUserClip = true)
  }

  fun setTrackInterpolation(
    clip: AnimationClip,
    targetObjectId: String,
    path: AnimationPath,
    interpolation: AnimationInterpolation,
    easing: EasingType? = null,
    tangentIn: Float? = null,
    tangentOut: Float? = null,
  ): AnimationClip = clip.copy(
    tracks = clip.tracks.map { tr ->
      if (tr.targetObjectId == targetObjectId && tr.path == path) {
        tr.copy(
          interpolation = interpolation,
          easing = easing ?: tr.easing,
          tangentIn = tangentIn ?: tr.tangentIn,
          tangentOut = tangentOut ?: tr.tangentOut,
        )
      } else tr
    }
  )

  fun createAction(name: String, durationSec: Float = 3.0f): AnimationClip = AnimationClip(
    id = "act_${UUID.randomUUID().toString().take(8)}",
    name = name.trim().ifBlank { "Action" },
    durationSec = durationSec.coerceAtLeast(0.5f),
    tracks = emptyList(),
    isUserClip = true,
  )

  fun duplicateAction(clip: AnimationClip): AnimationClip = clip.copy(
    id = "act_${UUID.randomUUID().toString().take(8)}",
    name = "${clip.name} Copy",
    tracks = clip.tracks.map { it.copy(times = it.times.copyOf(), values = it.values.copyOf()) },
    isUserClip = true,
  )

  fun renameAction(clip: AnimationClip, newName: String): AnimationClip =
    clip.copy(name = newName.trim().ifBlank { clip.name })

  /** Samples curve points (timeNormalized 0..1, scalarValue) for Graph Editor rendering. */
  fun sampleCurvePoints(track: AnimationTrack, channelIndex: Int, durationSec: Float, samples: Int = 48): List<Pair<Float, Float>> {
    val dur = durationSec.coerceAtLeast(0.05f)
    val ch = channelIndex.coerceIn(0, 2)
    return (0..samples).map { i ->
      val u = i.toFloat() / samples
      val t = u * dur
      val v = when (track.path) {
        AnimationPath.TRANSLATION, AnimationPath.SCALE -> {
          val vec = SceneEvaluator.sampleVec3(track, t) ?: Vec3.ZERO
          when (ch) { 0 -> vec.x; 1 -> vec.y; else -> vec.z }
        }
        AnimationPath.ROTATION -> {
          val euler = SceneEvaluator.sampleQuat(track, t)?.toEulerDeg() ?: Vec3.ZERO
          when (ch) { 0 -> euler.x; 1 -> euler.y; else -> euler.z }
        }
      }
      u to v
    }
  }

  fun serializeClipToJson(clip: AnimationClip): String {
    val root = JSONObject()
    root.put("format", "polyforge_animation_v1")
    root.put("id", clip.id)
    root.put("name", clip.name)
    root.put("durationSec", clip.durationSec.toDouble())
    root.put("isUserClip", clip.isUserClip)
    val tracksArr = JSONArray()
    for (tr in clip.tracks) {
      tracksArr.put(
        JSONObject().apply {
          put("targetObjectId", tr.targetObjectId)
          put("path", tr.path.name)
          put("interpolation", tr.interpolation.name)
          put("easing", tr.easing.name)
          put("tangentIn", tr.tangentIn.toDouble())
          put("tangentOut", tr.tangentOut.toDouble())
          put("times", JSONArray(tr.times.map { it.toDouble() }))
          put("values", JSONArray(tr.values.map { it.toDouble() }))
        }
      )
    }
    root.put("tracks", tracksArr)
    return root.toString(2)
  }

  fun deserializeClipFromJson(jsonStr: String): AnimationClip? = runCatching {
    val root = JSONObject(jsonStr)
    val trArr = root.getJSONArray("tracks")
    val tracks = (0 until trArr.length()).mapNotNull { i ->
      val o = trArr.getJSONObject(i)
      val path = runCatching { AnimationPath.valueOf(o.getString("path")) }.getOrNull() ?: return@mapNotNull null
      val tArr = o.getJSONArray("times")
      val vArr = o.getJSONArray("values")
      AnimationTrack(
        targetObjectId = o.getString("targetObjectId"),
        path = path,
        interpolation = runCatching { AnimationInterpolation.valueOf(o.optString("interpolation")) }.getOrDefault(AnimationInterpolation.LINEAR),
        times = FloatArray(tArr.length()) { tArr.getDouble(it).toFloat() },
        values = FloatArray(vArr.length()) { vArr.getDouble(it).toFloat() },
        easing = runCatching { EasingType.valueOf(o.optString("easing")) }.getOrDefault(EasingType.AUTO),
        tangentIn = o.optDouble("tangentIn", 0.0).toFloat(),
        tangentOut = o.optDouble("tangentOut", 0.0).toFloat(),
      )
    }
    AnimationClip(
      id = root.optString("id", "act_${UUID.randomUUID().toString().take(8)}"),
      name = root.optString("name", "Imported Action"),
      durationSec = root.optDouble("durationSec", 2.0).toFloat().coerceAtLeast(0.1f),
      tracks = tracks,
      isUserClip = true,
    )
  }.getOrNull()

  private fun unpackLinear(track: AnimationTrack, comp: Int): List<Pair<Float, FloatArray>> {
    val isCubic = track.interpolation == AnimationInterpolation.CUBICSPLINE
    val stride = if (isCubic) comp * 3 else comp
    val offset = if (isCubic) comp else 0
    return track.times.indices.mapNotNull { i ->
      val base = i * stride + offset
      if (base + comp > track.values.size) return@mapNotNull null
      track.times[i] to FloatArray(comp) { k -> track.values[base + k] }
    }
  }

  private fun flattenTuples(tuples: List<FloatArray>): FloatArray {
    if (tuples.isEmpty()) return FloatArray(0)
    val total = tuples.sumOf { it.size }
    val out = FloatArray(total)
    var o = 0
    for (arr in tuples) {
      arr.copyInto(out, o)
      o += arr.size
    }
    return out
  }
}

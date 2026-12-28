package com.example.engine.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

enum class MediaTrackType { VIDEO, AUDIO }

enum class VideoTransitionType(val label: String) {
  NONE("Cut"),
  CROSS_DISSOLVE("Dissolve"),
  FADE_BLACK("Fade Black"),
  WIPE_LEFT("Wipe Left"),
  SLIDE_RIGHT("Slide"),
}

enum class VideoEffectType(val label: String) {
  NONE("Original"),
  CONTRAST_BOOST("Punch"),
  GRAYSCALE("Mono"),
  SEPIA("Warm"),
  COOL_TEAL("Teal Look"),
  VIGNETTE("Vignette"),
}

data class MediaClip(
  val id: String = "clip_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val trackType: MediaTrackType,
  val sourcePath: String,
  val sourceDurationSec: Float,
  val startOnTimelineSec: Float,
  val trimStartSec: Float = 0f,
  val trimEndSec: Float = sourceDurationSec,
  val width: Int = 1280,
  val height: Int = 720,
  val hasAudio: Boolean = trackType == MediaTrackType.AUDIO,
  val volume: Float = 1.0f,
  val fadeInSec: Float = 0f,
  val fadeOutSec: Float = 0f,
  val transitionIn: VideoTransitionType = VideoTransitionType.NONE,
  val transitionDurationSec: Float = 0.5f,
  val effect: VideoEffectType = VideoEffectType.NONE,
  val isRendered3D: Boolean = false,
) {
  val durationSec: Float get() = (trimEndSec - trimStartSec).coerceAtLeast(0.1f)
  val endOnTimelineSec: Float get() = startOnTimelineSec + durationSec
}

data class SequenceProject(
  val name: String = "Main Sequence",
  val clips: List<MediaClip> = emptyList(),
  val width: Int = 1280,
  val height: Int = 720,
  val fps: Int = 30,
  val playheadSec: Float = 0f,
  val zoomPxPerSec: Float = 56f,
) {
  val totalDurationSec: Float
    get() = clips.maxOfOrNull { it.endOnTimelineSec } ?: 0f

  fun videoClips(): List<MediaClip> =
    clips.filter { it.trackType == MediaTrackType.VIDEO }.sortedBy { it.startOnTimelineSec }

  fun audioClips(): List<MediaClip> =
    clips.filter { it.trackType == MediaTrackType.AUDIO }.sortedBy { it.startOnTimelineSec }

  fun activeVideoClipAt(timeSec: Float): MediaClip? =
    videoClips().lastOrNull { timeSec >= it.startOnTimelineSec && timeSec < it.endOnTimelineSec }

  fun previousVideoClipForTransition(active: MediaClip, timeSec: Float): MediaClip? {
    if (active.transitionIn == VideoTransitionType.NONE || active.transitionDurationSec <= 0.01f) return null
    val elapsed = timeSec - active.startOnTimelineSec
    if (elapsed > active.transitionDurationSec) return null
    return videoClips()
      .filter { it.id != active.id && it.startOnTimelineSec < active.startOnTimelineSec }
      .maxByOrNull { it.endOnTimelineSec }
  }
}

object VideoSequenceEngine {

  fun addClip(project: SequenceProject, clip: MediaClip): SequenceProject =
    project.copy(clips = project.clips + clip)

  fun removeClip(project: SequenceProject, clipId: String): SequenceProject =
    project.copy(clips = project.clips.filterNot { it.id == clipId })

  fun updateClip(project: SequenceProject, clipId: String, fn: (MediaClip) -> MediaClip): SequenceProject =
    project.copy(clips = project.clips.map { if (it.id == clipId) fn(it) else it })

  fun trimClip(project: SequenceProject, clipId: String, trimStartSec: Float, trimEndSec: Float): SequenceProject =
    updateClip(project, clipId) { c ->
      val s = trimStartSec.coerceIn(0f, (c.sourceDurationSec - 0.2f).coerceAtLeast(0f))
      val e = trimEndSec.coerceIn(s + 0.1f, c.sourceDurationSec.coerceAtLeast(s + 0.1f))
      val maxFade = (e - s) * 0.5f
      c.copy(
        trimStartSec = s,
        trimEndSec = e,
        fadeInSec = c.fadeInSec.coerceAtMost(maxFade),
        fadeOutSec = c.fadeOutSec.coerceAtMost(maxFade),
      )
    }

  fun moveClipOnTimeline(project: SequenceProject, clipId: String, newStartSec: Float): SequenceProject =
    updateClip(project, clipId) { c -> c.copy(startOnTimelineSec = newStartSec.coerceAtLeast(0f)) }

  fun shiftClipOrder(project: SequenceProject, clipId: String, delta: Int): SequenceProject {
    val target = project.clips.firstOrNull { it.id == clipId } ?: return project
    val sameTrack = project.clips
      .filter { it.trackType == target.trackType }
      .sortedBy { it.startOnTimelineSec }
      .toMutableList()
    val idx = sameTrack.indexOfFirst { it.id == clipId }
    val nextIdx = (idx + delta).coerceIn(0, sameTrack.lastIndex)
    if (idx == nextIdx || idx < 0) return project
    val item = sameTrack.removeAt(idx)
    sameTrack.add(nextIdx, item)
    var cursor = 0f
    val repositioned = sameTrack.map { c ->
      val updated = c.copy(startOnTimelineSec = cursor)
      cursor += updated.durationSec
      updated
    }
    val others = project.clips.filter { it.trackType != target.trackType }
    return project.copy(clips = others + repositioned)
  }

  /**
   * Splits a clip at the given timeline time into two independent trimmed segments.
   */
  fun splitClipAt(project: SequenceProject, clipId: String, timelineSec: Float): SequenceProject {
    val clip = project.clips.firstOrNull { it.id == clipId } ?: return project
    val localOffset = timelineSec - clip.startOnTimelineSec
    if (localOffset <= 0.12f || localOffset >= clip.durationSec - 0.12f) return project
    val splitSourceSec = clip.trimStartSec + localOffset

    val left = clip.copy(
      trimEndSec = splitSourceSec,
      fadeOutSec = 0f,
    )
    val right = clip.copy(
      id = "clip_${UUID.randomUUID().toString().take(8)}",
      name = "${clip.name} (2)",
      startOnTimelineSec = timelineSec,
      trimStartSec = splitSourceSec,
      fadeInSec = 0f,
      transitionIn = VideoTransitionType.NONE,
    )
    val next = project.clips.flatMap { if (it.id == clipId) listOf(left, right) else listOf(it) }
    return project.copy(clips = next)
  }

  /**
   * Merges a clip with the next adjacent clip on the same track if they share the same source file
   * and are contiguous, OR packs/joins them seamlessly back-to-back.
   */
  fun mergeWithNext(project: SequenceProject, clipId: String): Pair<SequenceProject, String> {
    val cur = project.clips.firstOrNull { it.id == clipId } ?: return project to "Clip not found"
    val trackSorted = project.clips
      .filter { it.trackType == cur.trackType }
      .sortedBy { it.startOnTimelineSec }
    val idx = trackSorted.indexOfFirst { it.id == clipId }
    val next = trackSorted.getOrNull(idx + 1) ?: return project to "No next clip on track to merge"

    if (cur.sourcePath == next.sourcePath && kotlin.math.abs(cur.trimEndSec - next.trimStartSec) < 0.25f) {
      val merged = cur.copy(
        trimEndSec = next.trimEndSec,
        fadeOutSec = next.fadeOutSec,
      )
      val outClips = project.clips
        .filterNot { it.id == next.id }
        .map { if (it.id == cur.id) merged else it }
      return project.copy(clips = outClips) to "Merged ${cur.name} + ${next.name}"
    }

    // Different sources: ripple-snap next clip flush right after cur (gapless edit)
    val snapped = next.copy(startOnTimelineSec = cur.endOnTimelineSec)
    val outClips = project.clips.map { if (it.id == next.id) snapped else it }
    return project.copy(clips = outClips) to "Snapped ${next.name} flush to ${cur.name}"
  }

  /**
   * Computes real linear audio gain (0..2) applying clip volume, fade-in, and fade-out envelopes.
   */
  fun computeAudioGain(clip: MediaClip, timeInClipSec: Float): Float {
    val dur = clip.durationSec
    var gain = clip.volume.coerceIn(0f, 2f)
    if (clip.fadeInSec > 0.01f && timeInClipSec < clip.fadeInSec) {
      gain *= (timeInClipSec / clip.fadeInSec).coerceIn(0f, 1f)
    }
    val remaining = dur - timeInClipSec
    if (clip.fadeOutSec > 0.01f && remaining < clip.fadeOutSec) {
      gain *= (remaining / clip.fadeOutSec).coerceIn(0f, 1f)
    }
    return gain.coerceIn(0f, 2f)
  }

  fun importMediaFromUri(
    context: Context,
    uri: Uri,
    trackType: MediaTrackType,
    insertAtSec: Float,
  ): Result<MediaClip> = runCatching {
    val dir = File(context.filesDir, "seq_media").apply { mkdirs() }
    val displayName = queryFileName(context, uri) ?: if (trackType == MediaTrackType.VIDEO) "video.mp4" else "audio.m4a"
    val ext = displayName.substringAfterLast('.', if (trackType == MediaTrackType.VIDEO) "mp4" else "m4a")
      .replace(Regex("[^a-zA-Z0-9]"), "").ifBlank { if (trackType == MediaTrackType.VIDEO) "mp4" else "m4a" }
    val dest = File(dir, "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$ext")

    val input = context.contentResolver.openInputStream(uri) ?: error("Unable to open selected file")
    input.use { src ->
      FileOutputStream(dest).use { dst ->
        src.copyTo(dst, bufferSize = 32 * 1024)
      }
    }
    if (dest.length() == 0L) {
      dest.delete()
      error("Selected media file is empty")
    }

    createClipFromFile(
      file = dest,
      displayName = displayName,
      trackType = trackType,
      insertAtSec = insertAtSec,
      isRendered3D = false,
    )
  }

  fun createClipFromFile(
    file: File,
    displayName: String,
    trackType: MediaTrackType,
    insertAtSec: Float,
    isRendered3D: Boolean,
  ): MediaClip {
    val retriever = MediaMetadataRetriever()
    var durationSec = 5f
    var width = 1280
    var height = 720
    var hasAudio = trackType == MediaTrackType.AUDIO
    try {
      retriever.setDataSource(file.absolutePath)
      val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
      if (durMs > 0L) durationSec = (durMs / 1000f).coerceAtLeast(0.2f)
      if (trackType == MediaTrackType.VIDEO) {
        width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
        height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
        hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
      }
    } finally {
      runCatching { retriever.release() }
    }
    return MediaClip(
      name = displayName.substringBeforeLast('.').ifBlank { displayName },
      trackType = trackType,
      sourcePath = file.absolutePath,
      sourceDurationSec = durationSec,
      startOnTimelineSec = insertAtSec.coerceAtLeast(0f),
      trimStartSec = 0f,
      trimEndSec = durationSec,
      width = width,
      height = height,
      hasAudio = hasAudio,
      isRendered3D = isRendered3D,
    )
  }

  fun queryFileName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
      if (c.moveToFirst()) c.getString(0) else null
    }
  }.getOrNull()

  fun extractVideoFrame(path: String, timeSec: Float, targetW: Int, targetH: Int): Bitmap? {
    val f = File(path)
    if (!f.exists()) return null
    val r = MediaMetadataRetriever()
    return try {
      r.setDataSource(f.absolutePath)
      val timeUs = (timeSec.coerceAtLeast(0f) * 1_000_000f).toLong()
      val raw = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
        r.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, targetW, targetH)
      } else {
        r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
      }
      raw?.let {
        if (it.width == targetW && it.height == targetH) it
        else Bitmap.createScaledBitmap(it, targetW, targetH, true).also { scaled ->
          if (scaled !== it) it.recycle()
        }
      }
    } catch (_: Throwable) {
      null
    } finally {
      runCatching { r.release() }
    }
  }

  fun buildEffectColorMatrix(effect: VideoEffectType): ColorMatrix? = when (effect) {
    VideoEffectType.NONE, VideoEffectType.VIGNETTE -> null
    VideoEffectType.GRAYSCALE -> ColorMatrix().apply { setSaturation(0f) }
    VideoEffectType.SEPIA -> ColorMatrix(
      floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
      )
    )
    VideoEffectType.CONTRAST_BOOST -> {
      val c = 1.28f
      val t = (-0.5f * c + 0.5f) * 255f
      ColorMatrix(
        floatArrayOf(
          c, 0f, 0f, 0f, t,
          0f, c, 0f, 0f, t,
          0f, 0f, c, 0f, t,
          0f, 0f, 0f, 1f, 0f,
        )
      )
    }
    VideoEffectType.COOL_TEAL -> ColorMatrix(
      floatArrayOf(
        0.84f, 0f, 0f, 0f, -8f,
        0f, 1.06f, 0f, 0f, 6f,
        0f, 0f, 1.18f, 0f, 14f,
        0f, 0f, 0f, 1f, 0f,
      )
    )
  }

  fun renderFrameWithEffects(
    canvas: Canvas,
    width: Int,
    height: Int,
    activeBitmap: Bitmap?,
    activeClip: MediaClip?,
    prevBitmap: Bitmap?,
    timeSec: Float,
  ) {
    canvas.drawColor(Color.rgb(12, 14, 18))
    if (activeClip == null || activeBitmap == null) return

    val dst = Rect(0, 0, width, height)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    buildEffectColorMatrix(activeClip.effect)?.let { paint.colorFilter = ColorMatrixColorFilter(it) }

    val elapsed = (timeSec - activeClip.startOnTimelineSec).coerceAtLeast(0f)
    val transDur = activeClip.transitionDurationSec.coerceAtLeast(0.01f)
    val t = if (activeClip.transitionIn != VideoTransitionType.NONE && elapsed < transDur) {
      (elapsed / transDur).coerceIn(0f, 1f)
    } else 1f

    when (activeClip.transitionIn) {
      VideoTransitionType.NONE -> canvas.drawBitmap(activeBitmap, null, dst, paint)
      VideoTransitionType.FADE_BLACK -> {
        canvas.drawBitmap(activeBitmap, null, dst, paint)
        if (t < 1f) {
          val dim = Paint().apply { color = Color.argb(((1f - t) * 255f).toInt(), 0, 0, 0) }
          canvas.drawRect(dst, dim)
        }
      }
      VideoTransitionType.CROSS_DISSOLVE -> {
        if (prevBitmap != null && t < 1f) {
          canvas.drawBitmap(prevBitmap, null, dst, null)
          paint.alpha = (t * 255f).toInt()
        }
        canvas.drawBitmap(activeBitmap, null, dst, paint)
      }
      VideoTransitionType.WIPE_LEFT -> {
        if (prevBitmap != null && t < 1f) {
          canvas.drawBitmap(prevBitmap, null, dst, null)
          canvas.save()
          canvas.clipRect(0, 0, (width * t).toInt(), height)
          canvas.drawBitmap(activeBitmap, null, dst, paint)
          canvas.restore()
        } else {
          canvas.drawBitmap(activeBitmap, null, dst, paint)
        }
      }
      VideoTransitionType.SLIDE_RIGHT -> {
        if (prevBitmap != null && t < 1f) {
          canvas.drawBitmap(prevBitmap, null, dst, null)
          val dx = ((t - 1f) * width).toInt()
          canvas.drawBitmap(activeBitmap, null, Rect(dx, 0, dx + width, height), paint)
        } else {
          canvas.drawBitmap(activeBitmap, null, dst, paint)
        }
      }
    }

    if (activeClip.effect == VideoEffectType.VIGNETTE) {
      val radius = max(width, height) * 0.65f
      val vig = Paint().apply {
        shader = RadialGradient(
          width * 0.5f, height * 0.5f, radius,
          intArrayOf(Color.TRANSPARENT, Color.argb(175, 0, 0, 0)),
          floatArrayOf(0.45f, 1.0f),
          Shader.TileMode.CLAMP,
        )
      }
      canvas.drawRect(dst, vig)
    }

    // Fade-to-black visual envelope check if video clip has fadeIn/fadeOut
    val fadeGain = min(
      if (activeClip.fadeInSec > 0.01f) (elapsed / activeClip.fadeInSec).coerceIn(0f, 1f) else 1f,
      if (activeClip.fadeOutSec > 0.01f) ((activeClip.durationSec - elapsed) / activeClip.fadeOutSec).coerceIn(0f, 1f) else 1f,
    )
    if (fadeGain < 0.99f) {
      val p = Paint().apply { color = Color.argb(((1f - fadeGain) * 255f).toInt(), 0, 0, 0) }
      canvas.drawRect(dst, p)
    }
  }
}

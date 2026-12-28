package com.example.engine.render

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.OrbitCameraState
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneEvaluator
import com.example.engine.scene.ViewportSettings
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max

enum class ExportFormat(val label: String) {
  MP4_H264("MP4 (H.264)"),
  IMAGE_SEQUENCE("PNG Sequence (ZIP)"),
}

data class VideoExportConfig(
  val format: ExportFormat = ExportFormat.MP4_H264,
  val resolution: RenderResolution = RenderResolution.HD_720,
  val fps: Int = 30,
  val bitrateMbps: Int = 8,
  val startFrame: Int = 0,
  val endFrame: Int = 60,
  val useSceneCamera: Boolean = false,
  val enableShadows: Boolean = true,
  val enableAo: Boolean = true,
  val audioTrackUri: Uri? = null,
) {
  val frameCount: Int get() = (endFrame - startFrame + 1).coerceAtLeast(1)
  val durationSec: Float get() = frameCount.toFloat() / fps.coerceAtLeast(1)
  val bitrateBps: Int get() = (bitrateMbps.coerceIn(1, 40) * 1_000_000)

  fun validate(): String? {
    if (fps !in listOf(24, 30, 60)) return "FPS must be 24, 30, or 60."
    if (endFrame < startFrame) return "End frame must be greater than or equal to start frame."
    if (resolution.width % 16 != 0 || resolution.height % 16 != 0) return "Resolution must be a multiple of 16."
    return null
  }
}

data class ExportProgress(
  val currentFrame: Int,
  val totalFrames: Int,
  val message: String,
) {
  val fraction: Float get() = if (totalFrames > 0) (currentFrame.toFloat() / totalFrames).coerceIn(0f, 1f) else 0f
}

data class ExportResult(
  val file: File,
  val mimeType: String,
  val format: ExportFormat,
  val frameCount: Int,
  val width: Int,
  val height: Int,
  val fps: Int,
  val durationSec: Float,
  val sizeBytes: Long,
)

/**
 * Real animation-to-video export engine (NOT screen recording).
 * Renders every frame deterministically using OffscreenEglSession + SceneEvaluator,
 * then encodes H.264 MP4 via native Android MediaCodec + MediaMuxer (with optional audio mux),
 * or packages lossless numbered PNG frames into a ZIP sequence.
 */
object VideoExportEngine {

  fun sanitizeFileName(raw: String): String =
    raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_').ifBlank { "polyforge_render" }

  fun presentationTimeUs(frameIndex: Int, fps: Int): Long =
    (frameIndex.toLong() * 1_000_000L) / fps.coerceAtLeast(1).toLong()

  /**
   * Converts top-down RGBA bytes to NV12 (semi-planar) or I420 (planar) YUV420 buffers
   * using standard BT.601 studio-swing coefficients.
   */
  fun rgbaToYuv420(rgba: ByteArray, width: Int, height: Int, semiPlanar: Boolean, outYuv: ByteArray) {
    val frameSize = width * height
    var yIdx = 0
    var uIdx = frameSize
    var vIdx = frameSize + frameSize / 4
    var uvIdx = frameSize

    for (j in 0 until height) {
      val rowOffset = j * width * 4
      for (i in 0 until width) {
        val p = rowOffset + i * 4
        val r = rgba[p].toInt() and 0xFF
        val g = rgba[p + 1].toInt() and 0xFF
        val b = rgba[p + 2].toInt() and 0xFF

        val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
        outYuv[yIdx++] = y.coerceIn(0, 255).toByte()

        if ((j and 1) == 0 && (i and 1) == 0) {
          val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
          val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
          val uByte = u.coerceIn(0, 255).toByte()
          val vByte = v.coerceIn(0, 255).toByte()
          if (semiPlanar) {
            outYuv[uvIdx++] = uByte
            outYuv[uvIdx++] = vByte
          } else {
            outYuv[uIdx++] = uByte
            outYuv[vIdx++] = vByte
          }
        }
      }
    }
  }

  fun export(
    context: Context,
    scene: SceneData,
    activeClip: AnimationClip?,
    timelineFps: Int,
    projectName: String,
    baseSettings: ViewportSettings,
    orbitCamera: OrbitCameraState,
    config: VideoExportConfig,
    isCancelled: () -> Boolean,
    onProgress: (ExportProgress) -> Unit,
  ): Result<ExportResult> {
    config.validate()?.let { return Result.failure(IllegalArgumentException(it)) }

    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safeName = sanitizeFileName(projectName)
    val renderSettings = baseSettings.copy(
      shadowsEnabled = config.enableShadows,
      aoEnabled = config.enableAo,
      useSceneCamera = config.useSceneCamera,
    )

    return when (config.format) {
      ExportFormat.MP4_H264 -> exportMp4(
        context = context,
        outputDir = exportDir,
        baseName = safeName,
        scene = scene,
        activeClip = activeClip,
        timelineFps = timelineFps,
        settings = renderSettings,
        orbitCamera = orbitCamera,
        config = config,
        isCancelled = isCancelled,
        onProgress = onProgress,
      )

      ExportFormat.IMAGE_SEQUENCE -> exportPngSequenceZip(
        outputDir = exportDir,
        baseName = safeName,
        scene = scene,
        activeClip = activeClip,
        timelineFps = timelineFps,
        settings = renderSettings,
        orbitCamera = orbitCamera,
        config = config,
        isCancelled = isCancelled,
        onProgress = onProgress,
      )
    }
  }

  private fun exportMp4(
    context: Context,
    outputDir: File,
    baseName: String,
    scene: SceneData,
    activeClip: AnimationClip?,
    timelineFps: Int,
    settings: ViewportSettings,
    orbitCamera: OrbitCameraState,
    config: VideoExportConfig,
    isCancelled: () -> Boolean,
    onProgress: (ExportProgress) -> Unit,
  ): Result<ExportResult> {
    val w = config.resolution.width
    val h = config.resolution.height
    val outFile = File(outputDir, "${baseName}_${config.resolution.shortLabel}_${config.fps}fps_${System.currentTimeMillis()}.mp4")
    val session = OffscreenEglSession(w, h)
    if (!session.init()) {
      return Result.failure(IllegalStateException("Could not initialize offscreen GL context at ${w}×${h}."))
    }

    var encoder: MediaCodec? = null
    var muxer: MediaMuxer? = null
    var audioExtractor: MediaExtractor? = null
    var muxerStarted = false

    return try {
      val (mime, colorFormat) = selectAvcColorFormat()
      val format = MediaFormat.createVideoFormat(mime, w, h).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
        setInteger(MediaFormat.KEY_BIT_RATE, config.bitrateBps)
        setInteger(MediaFormat.KEY_FRAME_RATE, config.fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
      }
      val semiPlanar = colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar ||
        colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedSemiPlanar

      encoder = MediaCodec.createEncoderByType(mime).apply {
        configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        start()
      }
      muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

      var videoTrackIndex = -1
      var audioTrackIndex = -1
      var audioSourceTrack = -1
      val maxAudioUs = (config.durationSec * 1_000_000f).toLong()

      // Optional audio track setup
      if (config.audioTrackUri != null) {
        try {
          val ext = MediaExtractor()
          ext.setDataSource(context, config.audioTrackUri, null)
          for (i in 0 until ext.trackCount) {
            val tf = ext.getTrackFormat(i)
            val m = tf.getString(MediaFormat.KEY_MIME) ?: continue
            if (m.startsWith("audio/mp4a") || m.startsWith("audio/aac")) {
              ext.selectTrack(i)
              audioExtractor = ext
              audioSourceTrack = i
              audioTrackIndex = muxer.addTrack(tf)
              break
            }
          }
          if (audioSourceTrack < 0) ext.release()
        } catch (_: Throwable) {
          audioExtractor?.release()
          audioExtractor = null
        }
      }

      val bufferInfo = MediaCodec.BufferInfo()
      val rgbaBuf = ByteArray(w * h * 4)
      val yuvBuf = ByteArray(w * h * 3 / 2)
      val totalFrames = config.frameCount

      fun drainEncoder(endOfStream: Boolean) {
        if (endOfStream) {
          var eosQueued = false
          for (attempt in 0 until 20) {
            if (isCancelled()) throw CancellationException("Export cancelled")
            val eosIn = encoder.dequeueInputBuffer(10_000L)
            if (eosIn >= 0) {
              encoder.queueInputBuffer(eosIn, 0, 0, presentationTimeUs(totalFrames, config.fps), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              eosQueued = true
              break
            }
          }
          if (!eosQueued) return
        }
        var tryAgainCount = 0
        while (true) {
          val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
          when {
            outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
              if (!endOfStream) break
              tryAgainCount++
              if (tryAgainCount > 100 || isCancelled()) break
            }
            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
              tryAgainCount = 0
              if (muxerStarted) throw IllegalStateException("MediaCodec output format changed twice")
              videoTrackIndex = muxer.addTrack(encoder.outputFormat)
              muxer.start()
              muxerStarted = true
            }
            outIdx >= 0 -> {
              tryAgainCount = 0
              val encoded = encoder.getOutputBuffer(outIdx)
              if (encoded != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                encoded.position(bufferInfo.offset)
                encoded.limit(bufferInfo.offset + bufferInfo.size)
                muxer.writeSampleData(videoTrackIndex, encoded, bufferInfo)
              }
              encoder.releaseOutputBuffer(outIdx, false)
              if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
            }
          }
        }
      }

      for (idx in 0 until totalFrames) {
        if (isCancelled()) throw CancellationException("Export cancelled")
        val sceneFrame = config.startFrame + idx
        val timeSec = if (timelineFps > 0 && activeClip != null) {
          // Map exported frame onto original animation time accurately
          (sceneFrame.toFloat() / timelineFps.toFloat()).coerceIn(0f, activeClip.durationSec)
        } else {
          idx.toFloat() / config.fps.toFloat()
        }
        val evalScene = SceneEvaluator.evaluateAtTime(scene, activeClip, timeSec)
        session.renderToRgbaBytes(evalScene, settings, orbitCamera, config.useSceneCamera, outRgbaTopDown = rgbaBuf)
        rgbaToYuv420(rgbaBuf, w, h, semiPlanar, yuvBuf)

        val inIdx = encoder.dequeueInputBuffer(20_000L)
        if (inIdx >= 0) {
          val inBuf = encoder.getInputBuffer(inIdx)
          if (inBuf != null) {
            inBuf.clear()
            inBuf.put(yuvBuf, 0, minOf(yuvBuf.size, inBuf.capacity()))
            encoder.queueInputBuffer(inIdx, 0, minOf(yuvBuf.size, inBuf.capacity()), presentationTimeUs(idx, config.fps), 0)
          }
        }
        drainEncoder(false)
        onProgress(ExportProgress(idx + 1, totalFrames, "Encoding frame ${idx + 1} / $totalFrames"))
      }

      drainEncoder(true)

      // Mux trimmed audio track after video frames are written
      val aExt = audioExtractor
      if (aExt != null && audioTrackIndex >= 0 && muxerStarted) {
        val aBuf = ByteBuffer.allocate(256 * 1024)
        val aInfo = MediaCodec.BufferInfo()
        aExt.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        while (!isCancelled()) {
          val sampleSize = aExt.readSampleData(aBuf, 0)
          if (sampleSize < 0) break
          val pts = aExt.sampleTime
          if (pts > maxAudioUs) break
          aInfo.offset = 0
          aInfo.size = sampleSize
          aInfo.presentationTimeUs = pts.coerceAtLeast(0L)
          aInfo.flags = aExt.sampleFlags
          muxer.writeSampleData(audioTrackIndex, aBuf, aInfo)
          aExt.advance()
        }
      }

      if (muxerStarted) muxer.stop()
      Result.success(
        ExportResult(
          file = outFile,
          mimeType = "video/mp4",
          format = ExportFormat.MP4_H264,
          frameCount = totalFrames,
          width = w,
          height = h,
          fps = config.fps,
          durationSec = config.durationSec,
          sizeBytes = outFile.length(),
        )
      )
    } catch (c: CancellationException) {
      outFile.delete()
      Result.failure(c)
    } catch (oom: OutOfMemoryError) {
      outFile.delete()
      Result.failure(IllegalStateException("Out of memory encoding ${w}×${h} MP4. Try 720p or shorter frame range."))
    } catch (t: Throwable) {
      outFile.delete()
      Result.failure(t)
    } finally {
      try { encoder?.stop() } catch (_: Throwable) {}
      try { encoder?.release() } catch (_: Throwable) {}
      try { if (muxerStarted) muxer?.release() } catch (_: Throwable) {}
      try { audioExtractor?.release() } catch (_: Throwable) {}
      session.close()
    }
  }

  private fun exportPngSequenceZip(
    outputDir: File,
    baseName: String,
    scene: SceneData,
    activeClip: AnimationClip?,
    timelineFps: Int,
    settings: ViewportSettings,
    orbitCamera: OrbitCameraState,
    config: VideoExportConfig,
    isCancelled: () -> Boolean,
    onProgress: (ExportProgress) -> Unit,
  ): Result<ExportResult> {
    val w = config.resolution.width
    val h = config.resolution.height
    val outZip = File(outputDir, "${baseName}_sequence_${config.resolution.shortLabel}_${System.currentTimeMillis()}.zip")
    val session = OffscreenEglSession(w, h)
    if (!session.init()) {
      return Result.failure(IllegalStateException("Could not initialize offscreen GL context at ${w}×${h}."))
    }
    val totalFrames = config.frameCount

    return try {
      ZipOutputStream(FileOutputStream(outZip)).use { zos ->
        for (idx in 0 until totalFrames) {
          if (isCancelled()) throw CancellationException("Export cancelled")
          val sceneFrame = config.startFrame + idx
          val timeSec = if (timelineFps > 0 && activeClip != null) {
            (sceneFrame.toFloat() / timelineFps.toFloat()).coerceIn(0f, activeClip.durationSec)
          } else {
            idx.toFloat() / config.fps.toFloat()
          }
          val evalScene = SceneEvaluator.evaluateAtTime(scene, activeClip, timeSec)
          val bmp = session.renderToBitmap(evalScene, settings, orbitCamera, config.useSceneCamera)
          zos.putNextEntry(ZipEntry(String.format("frame_%04d.png", sceneFrame)))
          bmp.compress(Bitmap.CompressFormat.PNG, 95, zos)
          zos.closeEntry()
          bmp.recycle()
          onProgress(ExportProgress(idx + 1, totalFrames, "Saving PNG ${idx + 1} / $totalFrames"))
        }
      }
      Result.success(
        ExportResult(
          file = outZip,
          mimeType = "application/zip",
          format = ExportFormat.IMAGE_SEQUENCE,
          frameCount = totalFrames,
          width = w,
          height = h,
          fps = config.fps,
          durationSec = config.durationSec,
          sizeBytes = outZip.length(),
        )
      )
    } catch (c: CancellationException) {
      outZip.delete()
      Result.failure(c)
    } catch (oom: OutOfMemoryError) {
      outZip.delete()
      Result.failure(IllegalStateException("Out of memory exporting PNG sequence. Try 720p or shorter range."))
    } catch (t: Throwable) {
      outZip.delete()
      Result.failure(t)
    } finally {
      session.close()
    }
  }

  private fun selectAvcColorFormat(): Pair<String, Int> {
    val mime = MediaFormat.MIMETYPE_VIDEO_AVC
    val preferred = intArrayOf(
      MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
      MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
      MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420PackedSemiPlanar,
      MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
    )
    try {
      val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
      for (info in list.codecInfos) {
        if (!info.isEncoder) continue
        if (info.supportedTypes.none { it.equals(mime, ignoreCase = true) }) continue
        val caps = info.getCapabilitiesForType(mime)
        for (p in preferred) {
          if (caps.colorFormats.contains(p)) return mime to p
        }
      }
    } catch (_: Throwable) {
    }
    return mime to MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
  }

  /**
   * Saves an exported MP4 or ZIP to Android public storage (Movies/POLYFORGE 3D or Downloads/POLYFORGE 3D)
   * using zero-permission Scoped Storage (MediaStore) on Android 10+.
   */
  fun saveExportToDeviceStorage(context: Context, result: ExportResult): Result<String> {
    return try {
      val fileName = result.file.name
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val isVideo = result.format == ExportFormat.MP4_H264
        val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val relPath = if (isVideo) "${Environment.DIRECTORY_MOVIES}/POLYFORGE 3D" else "${Environment.DIRECTORY_DOWNLOADS}/POLYFORGE 3D"
        val values = ContentValues().apply {
          put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
          put(MediaStore.MediaColumns.MIME_TYPE, result.mimeType)
          put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
          put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(collection, values)
          ?: return Result.failure(IllegalStateException("Could not create storage entry"))
        context.contentResolver.openOutputStream(uri)?.use { out ->
          FileInputStream(result.file).use { input -> input.copyTo(out) }
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        Result.success("Saved to $relPath/$fileName")
      } else {
        val root = if (result.format == ExportFormat.MP4_H264) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_DOWNLOADS
        val dir = File(Environment.getExternalStoragePublicDirectory(root), "POLYFORGE 3D").apply { mkdirs() }
        val dst = File(dir, fileName)
        result.file.copyTo(dst, overwrite = true)
        Result.success("Saved to ${dst.absolutePath}")
      }
    } catch (t: Throwable) {
      Result.failure(t)
    }
  }
}

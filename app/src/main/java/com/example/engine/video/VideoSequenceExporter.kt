package com.example.engine.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.engine.render.VideoExportEngine
import kotlinx.coroutines.CancellationException
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Real Android video sequence exporter using MediaMetadataRetriever, Canvas effects/transitions,
 * MediaCodec H.264 video encoding, PCM audio mixing with volume/fade envelopes (AAC encoded),
 * and MediaMuxer MP4 packaging.
 */
object VideoSequenceExporter {

  fun exportSequenceToMp4(
    context: Context,
    project: SequenceProject,
    bitrateMbps: Int = 6,
    cancelled: AtomicBoolean,
    onProgress: (frame: Int, total: Int, msg: String) -> Unit,
  ): File {
    val totalSec = project.totalDurationSec
    require(totalSec >= 0.1f) { "Add at least one clip to the timeline before exporting." }

    val width = (project.width / 16) * 16
    val height = (project.height / 16) * 16
    val fps = project.fps.coerceIn(15, 60)
    val totalFrames = (totalSec * fps).roundToInt().coerceAtLeast(1)

    val outDir = File(context.filesDir, "exports").apply { mkdirs() }
    val safeName = VideoExportEngine.sanitizeFileName(project.name)
    val outFile = File(outDir, "${safeName}_seq_${System.currentTimeMillis()}.mp4")

    val colorFormat = pickYuvColorFormat()
    val semiPlanar = colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
    val vFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
      setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
      setInteger(MediaFormat.KEY_BIT_RATE, (bitrateMbps.coerceIn(2, 24) * 1_000_000))
      setInteger(MediaFormat.KEY_FRAME_RATE, fps)
      setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }

    val videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    videoCodec.configure(vFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    videoCodec.start()

    // Prepare mixed PCM audio track if any audio clip or video-with-audio clip exists
    val audioSources = project.clips.filter { it.trackType == MediaTrackType.AUDIO || (it.trackType == MediaTrackType.VIDEO && it.hasAudio) }
    val sampleRate = 44100
    val channelCount = 1
    val mixedPcm = if (audioSources.isNotEmpty()) {
      onProgress(0, totalFrames, "Mixing audio tracks…")
      mixAudioTracksToMonoPcm(audioSources, totalSec, sampleRate, cancelled)
    } else null

    val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    val bufferInfo = MediaCodec.BufferInfo()
    var videoTrackIdx = -1
    var audioTrackIdx = -1
    var muxerStarted = false

    val frameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(frameBitmap)
    val rgbaBuf = ByteBuffer.allocateDirect(width * height * 4)
    val rgbaBytes = ByteArray(width * height * 4)
    val yuvBytes = ByteArray(width * height * 3 / 2)

    // Pre-build optional AAC encoder
    var audioCodec: MediaCodec? = null
    if (mixedPcm != null && mixedPcm.isNotEmpty()) {
      runCatching {
        val aFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
          setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
          setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val ac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        ac.configure(aFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        ac.start()
        audioCodec = ac
      }
    }

    val expectedTracks = if (audioCodec != null) 2 else 1
    var tracksReady = 0
    val pendingVideoSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
    val pendingAudioSamples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()

    fun maybeStartMuxer() {
      if (!muxerStarted && tracksReady == expectedTracks) {
        muxer.start()
        muxerStarted = true
        pendingVideoSamples.forEach { (bytes, info) ->
          muxer.writeSampleData(videoTrackIdx, ByteBuffer.wrap(bytes), info)
        }
        pendingVideoSamples.clear()
        pendingAudioSamples.forEach { (bytes, info) ->
          muxer.writeSampleData(audioTrackIdx, ByteBuffer.wrap(bytes), info)
        }
        pendingAudioSamples.clear()
      }
    }

    fun drainCodec(codec: MediaCodec, isVideo: Boolean, eos: Boolean) {
      var idle = 0
      while (true) {
        val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (eos) 10_000L else 0L)
        when {
          outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
            if (!eos || ++idle > 80 || cancelled.get()) break
          }
          outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
            val idx = muxer.addTrack(codec.outputFormat)
            if (isVideo) videoTrackIdx = idx else audioTrackIdx = idx
            tracksReady++
            maybeStartMuxer()
          }
          outIdx >= 0 -> {
            idle = 0
            val outBuf = codec.getOutputBuffer(outIdx)
            if (outBuf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
              outBuf.position(bufferInfo.offset)
              outBuf.limit(bufferInfo.offset + bufferInfo.size)
              val targetTrack = if (isVideo) videoTrackIdx else audioTrackIdx
              if (muxerStarted && targetTrack >= 0) {
                muxer.writeSampleData(targetTrack, outBuf, bufferInfo)
              } else {
                val copy = ByteArray(bufferInfo.size)
                outBuf.get(copy)
                val infoCopy = MediaCodec.BufferInfo().apply {
                  set(0, copy.size, bufferInfo.presentationTimeUs, bufferInfo.flags)
                }
                if (isVideo) pendingVideoSamples.add(copy to infoCopy) else pendingAudioSamples.add(copy to infoCopy)
              }
            }
            codec.releaseOutputBuffer(outIdx, false)
            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
          }
        }
      }
    }

    try {
      for (frameIdx in 0 until totalFrames) {
        if (cancelled.get()) throw CancellationException("Sequence export cancelled")
        val timeSec = frameIdx.toFloat() / fps
        val activeClip = project.activeVideoClipAt(timeSec)
        val activeBmp = activeClip?.let {
          VideoSequenceEngine.extractVideoFrame(
            it.sourcePath,
            it.trimStartSec + (timeSec - it.startOnTimelineSec),
            width,
            height,
          )
        }
        val prevClip = activeClip?.let { project.previousVideoClipForTransition(it, timeSec) }
        val prevBmp = prevClip?.let {
          val prevLocal = (it.trimEndSec - 0.05f).coerceAtLeast(it.trimStartSec)
          VideoSequenceEngine.extractVideoFrame(it.sourcePath, prevLocal, width, height)
        }

        VideoSequenceEngine.renderFrameWithEffects(canvas, width, height, activeBmp, activeClip, prevBmp, timeSec)
        activeBmp?.recycle()
        prevBmp?.recycle()

        rgbaBuf.clear()
        frameBitmap.copyPixelsToBuffer(rgbaBuf)
        rgbaBuf.rewind()
        rgbaBuf.get(rgbaBytes)
        VideoExportEngine.rgbaToYuv420(rgbaBytes, width, height, semiPlanar, yuvBytes)

        val ptsUs = VideoExportEngine.presentationTimeUs(frameIdx, fps)
        var inIdx = videoCodec.dequeueInputBuffer(10_000L)
        if (inIdx < 0) {
          drainCodec(videoCodec, isVideo = true, eos = false)
          inIdx = videoCodec.dequeueInputBuffer(20_000L)
        }
        if (inIdx >= 0) {
          val inBuf = videoCodec.getInputBuffer(inIdx)
          if (inBuf != null) {
            inBuf.clear()
            inBuf.put(yuvBytes, 0, min(yuvBytes.size, inBuf.capacity()))
            videoCodec.queueInputBuffer(inIdx, 0, min(yuvBytes.size, inBuf.capacity()), ptsUs, 0)
          }
        }
        drainCodec(videoCodec, isVideo = true, eos = false)
        onProgress(frameIdx + 1, totalFrames, "Encoding frame ${frameIdx + 1}/$totalFrames")
      }

      // Queue video EOS
      val eosIdx = videoCodec.dequeueInputBuffer(20_000L)
      if (eosIdx >= 0) {
        videoCodec.queueInputBuffer(eosIdx, 0, 0, VideoExportEngine.presentationTimeUs(totalFrames, fps), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
      }
      drainCodec(videoCodec, isVideo = true, eos = true)

      // Encode and mux mixed audio track if enabled
      val ac = audioCodec
      if (ac != null && mixedPcm != null) {
        onProgress(totalFrames, totalFrames, "Encoding AAC audio…")
        var sampleCursor = 0
        val chunkSamples = 1024
        while (sampleCursor < mixedPcm.size) {
          if (cancelled.get()) throw CancellationException("Sequence export cancelled")
          val inIdx = ac.dequeueInputBuffer(10_000L)
          if (inIdx >= 0) {
            val inBuf = ac.getInputBuffer(inIdx)
            if (inBuf != null) {
              val count = min(chunkSamples, mixedPcm.size - sampleCursor)
              inBuf.clear()
              inBuf.order(ByteOrder.LITTLE_ENDIAN)
              for (k in 0 until count) inBuf.putShort(mixedPcm[sampleCursor + k])
              val ptsUs = (sampleCursor.toLong() * 1_000_000L) / sampleRate
              ac.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
              sampleCursor += count
            }
          }
          drainCodec(ac, isVideo = false, eos = false)
        }
        val aEos = ac.dequeueInputBuffer(20_000L)
        if (aEos >= 0) {
          val ptsUs = (mixedPcm.size.toLong() * 1_000_000L) / sampleRate
          ac.queueInputBuffer(aEos, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        drainCodec(ac, isVideo = false, eos = true)
      }

      if (!muxerStarted) {
        error("MediaMuxer did not receive output tracks.")
      }
      return outFile
    } catch (e: Throwable) {
      outFile.delete()
      throw e
    } finally {
      frameBitmap.recycle()
      runCatching { videoCodec.stop() }
      runCatching { videoCodec.release() }
      runCatching { audioCodec?.stop() }
      runCatching { audioCodec?.release() }
      if (muxerStarted) runCatching { muxer.stop() }
      runCatching { muxer.release() }
    }
  }

  private fun mixAudioTracksToMonoPcm(
    clips: List<MediaClip>,
    totalDurationSec: Float,
    targetSampleRate: Int,
    cancelled: AtomicBoolean,
  ): ShortArray {
    // Cap memory safely for mobile (max 90 seconds mono 16-bit = ~7.9 MB)
    val clampedDur = totalDurationSec.coerceAtMost(90f)
    val totalSamples = max(1, (clampedDur * targetSampleRate).roundToInt())
    val mixFloat = FloatArray(totalSamples)

    for (clip in clips) {
      if (cancelled.get()) break
      val decoded = decodeClipAudioToMonoFloat(clip, targetSampleRate, cancelled) ?: continue
      val dstStart = (clip.startOnTimelineSec * targetSampleRate).roundToInt().coerceAtLeast(0)
      val trimSamples = (clip.durationSec * targetSampleRate).roundToInt()
      val count = min(min(decoded.size, trimSamples), totalSamples - dstStart)
      for (i in 0 until count) {
        val localSec = i.toFloat() / targetSampleRate
        val gain = VideoSequenceEngine.computeAudioGain(clip, localSec)
        mixFloat[dstStart + i] += decoded[i] * gain
      }
    }

    val out = ShortArray(totalSamples)
    for (i in 0 until totalSamples) {
      val clamped = mixFloat[i].coerceIn(-1f, 1f)
      out[i] = (clamped * 32767f).roundToInt().toShort()
    }
    return out
  }

  private fun decodeClipAudioToMonoFloat(
    clip: MediaClip,
    targetRate: Int,
    cancelled: AtomicBoolean,
  ): FloatArray? {
    val file = File(clip.sourcePath)
    if (!file.exists()) return null
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
      extractor.setDataSource(file.absolutePath)
      val audioTrack = (0 until extractor.trackCount).firstOrNull { idx ->
        extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
      } ?: return null
      extractor.selectTrack(audioTrack)
      val format = extractor.getTrackFormat(audioTrack)
      val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
      val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
      val srcCh = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

      if (clip.trimStartSec > 0.05f) {
        extractor.seekTo((clip.trimStartSec * 1_000_000f).toLong(), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
      }

      codec = MediaCodec.createDecoderByType(mime)
      codec.configure(format, null, null, 0)
      codec.start()

      val maxOutSamples = (clip.durationSec * targetRate).roundToInt().coerceIn(1, targetRate * 90)
      val out = FloatArray(maxOutSamples)
      var outCursor = 0
      val info = MediaCodec.BufferInfo()
      var inputDone = false
      var outputDone = false
      val ratio = srcRate.toFloat() / targetRate.toFloat()
      var srcFracCursor = 0f

      while (!outputDone && outCursor < maxOutSamples && !cancelled.get()) {
        if (!inputDone) {
          val inIdx = codec.dequeueInputBuffer(5_000L)
          if (inIdx >= 0) {
            val buf = codec.getInputBuffer(inIdx)
            if (buf != null) {
              val sz = extractor.readSampleData(buf, 0)
              if (sz < 0) {
                codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                inputDone = true
              } else {
                val pts = extractor.sampleTime
                codec.queueInputBuffer(inIdx, 0, sz, pts, 0)
                extractor.advance()
                if (pts > (clip.trimEndSec * 1_000_000f).toLong()) {
                  inputDone = true
                }
              }
            }
          }
        }
        val outIdx = codec.dequeueOutputBuffer(info, 5_000L)
        if (outIdx >= 0) {
          val buf = codec.getOutputBuffer(outIdx)
          if (buf != null && info.size > 0) {
            buf.position(info.offset)
            buf.limit(info.offset + info.size)
            val sb = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val frames = sb.remaining() / srcCh
            var f = srcFracCursor.toInt()
            while (f < frames && outCursor < maxOutSamples) {
              var sum = 0f
              for (ch in 0 until srcCh) sum += sb.get(f * srcCh + ch) / 32768f
              out[outCursor++] = sum / srcCh
              srcFracCursor += ratio
              f = srcFracCursor.toInt()
            }
            srcFracCursor -= frames
            if (srcFracCursor < 0f) srcFracCursor = 0f
          }
          codec.releaseOutputBuffer(outIdx, false)
          if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
        }
      }
      out.copyOf(outCursor)
    } catch (_: Throwable) {
      null
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor.release() }
    }
  }

  private fun pickYuvColorFormat(): Int {
    val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
    for (info in list.codecInfos) {
      if (!info.isEncoder) continue
      if (MediaFormat.MIMETYPE_VIDEO_AVC !in info.supportedTypes) continue
      val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
      for (fmt in caps.colorFormats) {
        if (fmt == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar ||
          fmt == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
        ) return fmt
      }
    }
    return MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
  }
}

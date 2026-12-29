package com.example.engine.render

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Step 48 – Render Quality Profiles, Edge-Preserving Denoiser, and Persisted Render Queue with Recovery.
 *
 * Uses only Android OpenGL ES 2.0 & native MediaCodec capabilities detected on-device.
 * Hardware ray-traced GI / refraction / path-tracing are NOT available on standard GLES 2.0 GPUs;
 * High quality combines multi-sample Halton AA, PCF shadows, ambient occlusion, HDRI reflections,
 * DoF approximation, and edge-preserving bilateral denoising.
 */
enum class RenderQualityProfile(
  val label: String,
  val samples: Int,
  val shadows: Boolean,
  val ao: Boolean,
  val aa: Boolean,
  val denoiseStrength: Float,
  val recommendedRes: RenderResolution,
) {
  LOW("Low", samples = 1, shadows = false, ao = false, aa = false, denoiseStrength = 0f, recommendedRes = RenderResolution.HD_720),
  MEDIUM("Medium", samples = 2, shadows = true, ao = true, aa = true, denoiseStrength = 0.35f, recommendedRes = RenderResolution.HD_720),
  HIGH("High", samples = 4, shadows = true, ao = true, aa = true, denoiseStrength = 0.65f, recommendedRes = RenderResolution.FHD_1080),
}

enum class RenderJobStatus(val label: String) {
  QUEUED("Queued"),
  RENDERING("Rendering"),
  COMPLETED("Completed"),
  FAILED("Failed"),
  CANCELLED("Cancelled"),
  INTERRUPTED("Interrupted"),
}

data class RenderQueueJob(
  val id: String = "rjob_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val isVideo: Boolean = false,
  val profile: RenderQualityProfile = RenderQualityProfile.MEDIUM,
  val resolution: RenderResolution = RenderResolution.HD_720,
  val startFrame: Int = 0,
  val endFrame: Int = 0,
  val samples: Int = 2,
  val status: RenderJobStatus = RenderJobStatus.QUEUED,
  val progress: Float = 0f,
  val outputPath: String? = null,
  val errorMessage: String? = null,
  val createdAt: Long = System.currentTimeMillis(),
)

object RenderQueueEngine {

  private const val QUEUE_FILE = "render_queue.json"

  /** Applies a Low/Medium/High quality profile to a RenderConfig. */
  fun applyProfile(base: RenderConfig, profile: RenderQualityProfile): RenderConfig = base.copy(
    mode = if (profile == RenderQualityProfile.LOW) RenderMode.PREVIEW else RenderMode.HIGH_QUALITY,
    resolution = profile.recommendedRes,
    samples = profile.samples,
    enableShadows = profile.shadows,
    enableAo = profile.ao,
    enableAntiAliasing = profile.aa,
  )

  /** Honest backend capability report grounded strictly in probed device metrics. */
  fun backendCapabilitySummary(caps: DeviceRenderCapabilities): String {
    val enc = when {
      caps.supportsAvc4k -> "H.264 up to 4K"
      caps.supportsAvc1080p -> "H.264 up to 1080p"
      else -> "H.264 up to 720p"
    }
    return "OpenGL ES 2.0 PBR • Max Texture ${caps.maxTextureSize}px • $enc • HDRI sky reflection + PCF shadows + AO (hardware ray-traced GI/refraction not supported on GLES 2.0)."
  }

  /**
   * Pure-Kotlin edge-preserving bilateral denoiser operating on ARGB IntArray buffers.
   * Smooths flat shading noise while preserving sharp geometry/texture edges.
   */
  fun denoiseArgb(pixels: IntArray, width: Int, height: Int, strength: Float): IntArray {
    val s = strength.coerceIn(0f, 1f)
    if (s <= 0.01f || width < 3 || height < 3) return pixels.copyOf()
    val out = IntArray(pixels.size)
    val sigmaColor = 18f + s * 46f
    val invTwoSigma2 = 1f / (2f * sigmaColor * sigmaColor)

    for (y in 0 until height) {
      val row = y * width
      for (x in 0 until width) {
        val c0 = pixels[row + x]
        val a0 = (c0 ushr 24) and 0xFF
        val r0 = (c0 ushr 16) and 0xFF
        val g0 = (c0 ushr 8) and 0xFF
        val b0 = c0 and 0xFF

        var sr = 0f; var sg = 0f; var sb = 0f; var wSum = 0f
        for (dy in -1..1) {
          val ny = (y + dy).coerceIn(0, height - 1) * width
          for (dx in -1..1) {
            val nx = (x + dx).coerceIn(0, width - 1)
            val cn = pixels[ny + nx]
            val rn = (cn ushr 16) and 0xFF
            val gn = (cn ushr 8) and 0xFF
            val bn = cn and 0xFF
            val diffSq = ((rn - r0) * (rn - r0) + (gn - g0) * (gn - g0) + (bn - b0) * (bn - b0)).toFloat()
            val spatial = if (dx == 0 && dy == 0) 1.5f else if (abs(dx) + abs(dy) == 1) 1.0f else 0.7f
            val w = spatial * exp(-diffSq * invTwoSigma2)
            sr += rn * w; sg += gn * w; sb += bn * w; wSum += w
          }
        }
        val fr = (r0 + ((sr / max(1e-4f, wSum)) - r0) * s).roundToInt().coerceIn(0, 255)
        val fg = (g0 + ((sg / max(1e-4f, wSum)) - g0) * s).roundToInt().coerceIn(0, 255)
        val fb = (b0 + ((sb / max(1e-4f, wSum)) - b0) * s).roundToInt().coerceIn(0, 255)
        out[row + x] = (a0 shl 24) or (fr shl 16) or (fg shl 8) or fb
      }
    }
    return out
  }

  /** Applies bilateral denoising to a rendered Android Bitmap without mutating the source. */
  fun denoiseBitmap(bitmap: Bitmap, strength: Float): Bitmap {
    if (strength <= 0.01f || bitmap.isRecycled) return bitmap
    val w = bitmap.width
    val h = bitmap.height
    val src = IntArray(w * h)
    bitmap.getPixels(src, 0, w, 0, 0, w, h)
    val dst = denoiseArgb(src, w, h, strength)
    return Bitmap.createBitmap(dst, w, h, Bitmap.Config.ARGB_8888)
  }

  /** Persists the render queue so interrupted jobs can be recovered after restart. */
  fun saveQueue(context: Context, jobs: List<RenderQueueJob>) {
    runCatching {
      File(context.filesDir, QUEUE_FILE).writeText(serializeQueue(jobs))
    }
  }

  /** Loads persisted render queue and marks any previously RENDERING jobs as INTERRUPTED for safe recovery. */
  fun loadQueue(context: Context): List<RenderQueueJob> {
    val file = File(context.filesDir, QUEUE_FILE)
    if (!file.exists()) return emptyList()
    return deserializeQueue(runCatching { file.readText() }.getOrDefault("[]"))
      .map { if (it.status == RenderJobStatus.RENDERING) it.copy(status = RenderJobStatus.INTERRUPTED, errorMessage = "App closed during render. Tap Retry to recover.") else it }
  }

  fun serializeQueue(jobs: List<RenderQueueJob>): String {
    val arr = JSONArray()
    jobs.forEach { j ->
      arr.put(
        JSONObject().apply {
          put("id", j.id); put("name", j.name); put("isVideo", j.isVideo)
          put("profile", j.profile.name); put("resolution", j.resolution.name)
          put("startFrame", j.startFrame); put("endFrame", j.endFrame); put("samples", j.samples)
          put("status", j.status.name); put("progress", j.progress.toDouble())
          put("outputPath", j.outputPath ?: JSONObject.NULL)
          put("errorMessage", j.errorMessage ?: JSONObject.NULL)
          put("createdAt", j.createdAt)
        },
      )
    }
    return arr.toString(2)
  }

  fun deserializeQueue(json: String): List<RenderQueueJob> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { i ->
      val o = arr.getJSONObject(i)
      RenderQueueJob(
        id = o.optString("id", "rjob_$i"),
        name = o.optString("name", "Render Job ${i + 1}"),
        isVideo = o.optBoolean("isVideo", false),
        profile = RenderQualityProfile.entries.firstOrNull { it.name == o.optString("profile") } ?: RenderQualityProfile.MEDIUM,
        resolution = RenderResolution.entries.firstOrNull { it.name == o.optString("resolution") } ?: RenderResolution.HD_720,
        startFrame = o.optInt("startFrame", 0),
        endFrame = o.optInt("endFrame", 0),
        samples = o.optInt("samples", 2).coerceIn(1, 8),
        status = RenderJobStatus.entries.firstOrNull { it.name == o.optString("status") } ?: RenderJobStatus.QUEUED,
        progress = o.optDouble("progress", 0.0).toFloat(),
        outputPath = if (o.isNull("outputPath")) null else o.optString("outputPath"),
        errorMessage = if (o.isNull("errorMessage")) null else o.optString("errorMessage"),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
      )
    }
  }.getOrDefault(emptyList())
}

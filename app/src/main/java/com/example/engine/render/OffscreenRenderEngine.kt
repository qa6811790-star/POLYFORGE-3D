package com.example.engine.render

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecList
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.engine.gl.ViewportRenderer
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.ObjectType
import com.example.engine.scene.OrbitCameraState
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneEvaluator
import com.example.engine.scene.ViewportSettings
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class RenderResolution(val label: String, val shortLabel: String, val width: Int, val height: Int, val minRamMb: Long) {
  HD_720("1280 × 720 (720p HD)", "720p", 1280, 720, 0L),
  FHD_1080("1920 × 1080 (1080p FHD)", "1080p", 1920, 1080, 1500L),
  UHD_4K("3840 × 2160 (4K UHD)", "4K", 3840, 2160, 3600L),
}

enum class RenderMode(val label: String) {
  PREVIEW("Real-time Preview"),
  HIGH_QUALITY("High Quality"),
}

data class DeviceRenderCapabilities(
  val totalRamMb: Long,
  val availableRamMb: Long,
  val maxTextureSize: Int,
  val supportsAvc1080p: Boolean,
  val supportsAvc4k: Boolean,
  val isLowMemory: Boolean,
) {
  fun isResolutionSupported(res: RenderResolution, forVideo: Boolean = false): Boolean {
    if (res.width > maxTextureSize || res.height > maxTextureSize) return false
    if (res == RenderResolution.UHD_4K) {
      if (isLowMemory || totalRamMb < res.minRamMb) return false
      if (forVideo && !supportsAvc4k) return false
    }
    if (res == RenderResolution.FHD_1080 && forVideo && !supportsAvc1080p) return false
    return true
  }

  fun supportMessage(res: RenderResolution, forVideo: Boolean = false): String? {
    if (isResolutionSupported(res, forVideo)) return null
    return when {
      res.width > maxTextureSize || res.height > maxTextureSize ->
        "GPU max texture size ($maxTextureSize px) is below ${res.width}×${res.height}."
      res == RenderResolution.UHD_4K && forVideo && !supportsAvc4k ->
        "Hardware H.264 encoder does not advertise 4K support on this device."
      res == RenderResolution.UHD_4K ->
        "4K requires more memory than available (${availableRamMb} MB free). Try 1080p or 720p."
      else -> "Not supported on current device encoder."
    }
  }

  companion object {
    fun probe(context: Context, maxGlTexSize: Int = 4096): DeviceRenderCapabilities {
      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val memInfo = ActivityManager.MemoryInfo()
      am?.getMemoryInfo(memInfo)
      val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1024L)
      val availMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(256L)

      var has1080 = false
      var has4k = false
      try {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (info in list.codecInfos) {
          if (!info.isEncoder) continue
          if (info.supportedTypes.any { it.equals("video/avc", ignoreCase = true) }) {
            val caps = info.getCapabilitiesForType("video/avc")?.videoCapabilities ?: continue
            if (caps.isSizeSupported(1920, 1080)) has1080 = true
            if (caps.isSizeSupported(3840, 2160)) has4k = true
          }
        }
      } catch (_: Throwable) {
        has1080 = true
      }

      return DeviceRenderCapabilities(
        totalRamMb = totalMb,
        availableRamMb = availMb,
        maxTextureSize = maxGlTexSize.coerceAtLeast(1024),
        supportsAvc1080p = has1080,
        supportsAvc4k = has4k,
        isLowMemory = memInfo.lowMemory || availMb < 450L,
      )
    }
  }
}

data class RenderConfig(
  val mode: RenderMode = RenderMode.HIGH_QUALITY,
  val resolution: RenderResolution = RenderResolution.HD_720,
  val samples: Int = 4,
  val useSceneCamera: Boolean = false,
  val enableShadows: Boolean = true,
  val enableAo: Boolean = true,
  val enableAntiAliasing: Boolean = true,
  val enableDof: Boolean = true,
  val cloudEndpointUrl: String = "",
) {
  /** Estimates peak RGBA working memory in MB for one accumulation pass. */
  fun estimatedMemoryMb(): Int {
    val bytes = resolution.width.toLong() * resolution.height.toLong() * 4L * 3L // FBO + readback + accum
    return ((bytes / (1024L * 1024L)).toInt()).coerceAtLeast(1)
  }
}

data class RenderProgress(
  val currentSample: Int,
  val totalSamples: Int,
  val elapsedMs: Long,
  val previewBitmap: Bitmap?,
)

/**
 * Real offscreen EGL Pbuffer OpenGL ES 2.0 renderer for High-Quality multi-sample
 * still rendering and frame-accurate animation video export.
 * Reuses ViewportRenderer so shading, PBR, shadows, HDRI, and skeletal skinning match 1:1.
 */
class OffscreenEglSession(val width: Int, val height: Int) : AutoCloseable {
  private var egl: EGL10? = null
  private var display: EGLDisplay = EGL10.EGL_NO_DISPLAY
  private var context: EGLContext = EGL10.EGL_NO_CONTEXT
  private var surface: EGLSurface = EGL10.EGL_NO_SURFACE
  val renderer = ViewportRenderer(onCameraChanged = {}, onFpsUpdated = {})
  private var pixelBuf: ByteBuffer? = null
  private var rowFlipBuf: ByteArray? = null

  fun init(): Boolean {
    return try {
      val e = EGLContext.getEGL() as EGL10
      egl = e
      val d = e.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
      if (d == EGL10.EGL_NO_DISPLAY) return false
      display = d
      if (!e.eglInitialize(d, IntArray(2))) return false

      val cfgSpec = intArrayOf(
        EGL10.EGL_SURFACE_TYPE, EGL10.EGL_PBUFFER_BIT,
        EGL10.EGL_RENDERABLE_TYPE, 4,
        EGL10.EGL_RED_SIZE, 8,
        EGL10.EGL_GREEN_SIZE, 8,
        EGL10.EGL_BLUE_SIZE, 8,
        EGL10.EGL_ALPHA_SIZE, 8,
        EGL10.EGL_DEPTH_SIZE, 16,
        EGL10.EGL_NONE,
      )
      val cfgs = arrayOfNulls<EGLConfig>(1)
      val num = IntArray(1)
      if (!e.eglChooseConfig(d, cfgSpec, cfgs, 1, num) || num[0] <= 0) return false
      val cfg = cfgs[0] ?: return false

      val ctxAttr = intArrayOf(0x3098, 2, EGL10.EGL_NONE)
      val ctx = e.eglCreateContext(d, cfg, EGL10.EGL_NO_CONTEXT, ctxAttr)
      if (ctx == null || ctx == EGL10.EGL_NO_CONTEXT) return false
      context = ctx

      val surfAttr = intArrayOf(EGL10.EGL_WIDTH, width, EGL10.EGL_HEIGHT, height, EGL10.EGL_NONE)
      val surf = e.eglCreatePbufferSurface(d, cfg, surfAttr)
      if (surf == null || surf == EGL10.EGL_NO_SURFACE) return false
      surface = surf

      if (!e.eglMakeCurrent(d, surf, surf, ctx)) return false
      renderer.onSurfaceCreated(ctx.gl as? GL10, cfg)
      renderer.onSurfaceChanged(ctx.gl as? GL10, width, height)
      pixelBuf = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
      rowFlipBuf = ByteArray(width * 4)
      true
    } catch (_: Throwable) {
      close()
      false
    }
  }

  /** Renders directly into an upright RGBA byte array (for direct MediaCodec YUV conversion). */
  fun renderToRgbaBytes(
    scene: SceneData,
    settings: ViewportSettings,
    orbitCamera: OrbitCameraState,
    useSceneCamera: Boolean,
    jitterX: Float = 0f,
    jitterY: Float = 0f,
    outRgbaTopDown: ByteArray,
  ) {
    renderer.renderCleanFrame(width, height, scene, settings, orbitCamera, useSceneCamera, jitterX, jitterY)
    GLES20.glFinish()
    val buf = pixelBuf ?: return
    buf.position(0)
    GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
    // Flip vertically (OpenGL bottom-left origin -> standard top-left origin)
    val rowBytes = width * 4
    buf.position(0)
    for (y in 0 until height) {
      val dstRow = (height - 1 - y) * rowBytes
      buf.get(outRgbaTopDown, dstRow, rowBytes)
    }
  }

  fun renderToBitmap(
    scene: SceneData,
    settings: ViewportSettings,
    orbitCamera: OrbitCameraState,
    useSceneCamera: Boolean,
    jitterX: Float = 0f,
    jitterY: Float = 0f,
  ): Bitmap {
    val rgba = ByteArray(width * height * 4)
    renderToRgbaBytes(scene, settings, orbitCamera, useSceneCamera, jitterX, jitterY, rgba)
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
    return bmp
  }

  override fun close() {
    try {
      renderer.releaseResources()
    } catch (_: Throwable) {
    }
    val e = egl ?: return
    try {
      if (display != EGL10.EGL_NO_DISPLAY) {
        e.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
        if (surface != EGL10.EGL_NO_SURFACE) e.eglDestroySurface(display, surface)
        if (context != EGL10.EGL_NO_CONTEXT) e.eglDestroyContext(display, context)
        // Do NOT call eglTerminate(EGL_DEFAULT_DISPLAY); it is shared process-wide with HardwareRenderer and TextureView.
      }
    } catch (_: Throwable) {
    } finally {
      egl = null
      display = EGL10.EGL_NO_DISPLAY
      surface = EGL10.EGL_NO_SURFACE
      context = EGL10.EGL_NO_CONTEXT
      pixelBuf = null
      rowFlipBuf = null
    }
  }
}

object OffscreenRenderEngine {

  /**
   * Computes Halton / golden-angle sub-pixel jitter offsets in pixel space for AA sample accumulation.
   */
  fun sampleJitterOffset(sampleIndex: Int, totalSamples: Int, antiAliasing: Boolean): Pair<Float, Float> {
    if (!antiAliasing || totalSamples <= 1 || sampleIndex == 0) return 0f to 0f
    val angle = sampleIndex * 2.3999632f // Golden angle
    val radius = 0.45f * kotlin.math.sqrt((sampleIndex.toFloat() / totalSamples.toFloat()))
    return (cos(angle) * radius) to (sin(angle) * radius)
  }

  /**
   * Applies optical vignette + gentle radial Depth-of-Field simulation matching the active camera aperture.
   */
  fun applyCameraDofIfEnabled(bitmap: Bitmap, focusDistance: Float, fStop: Float): Bitmap {
    val blurStrength = ((4.0f - fStop.coerceIn(1.2f, 16f)) / 2.8f).coerceIn(0f, 1f)
    if (blurStrength < 0.08f) return bitmap
    if (bitmap.isRecycled) return bitmap
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 4 || h <= 4) return bitmap
    val radius = (blurStrength * (min(w, h) / 260f)).toInt().coerceIn(1, 5)
    val src = try {
      IntArray(w * h)
    } catch (_: OutOfMemoryError) {
      return bitmap
    }
    bitmap.getPixels(src, 0, w, 0, 0, w, h)
    val dst = src.copyOf()
    val cx = w * 0.5f
    val cy = h * 0.5f
    val maxR = kotlin.math.sqrt(cx * cx + cy * cy)
    val focusBand = (0.32f + (focusDistance / 18f).coerceIn(0f, 0.35f))

    for (y in radius until (h - radius) step 1) {
      val dy = y - cy
      for (x in radius until (w - radius) step 1) {
        val dx = x - cx
        val distNorm = kotlin.math.sqrt(dx * dx + dy * dy) / maxR
        val amt = ((distNorm - focusBand) / (1f - focusBand)).coerceIn(0f, 1f)
        if (amt <= 0.05f) continue
        var rSum = 0; var gSum = 0; var bSum = 0; var cnt = 0
        val step = if (amt > 0.5f) radius else max(1, radius / 2)
        val o0 = y * w + x
        val offsets = intArrayOf(o0, o0 - step, o0 + step, o0 - step * w, o0 + step * w)
        for (idx in offsets) {
          val p = src[idx]
          rSum += (p shr 16) and 0xFF
          gSum += (p shr 8) and 0xFF
          bSum += p and 0xFF
          cnt++
        }
        val orig = src[o0]
        val or = (orig shr 16) and 0xFF
        val og = (orig shr 8) and 0xFF
        val ob = orig and 0xFF
        val fr = (or + ((rSum / cnt) - or) * amt).toInt().coerceIn(0, 255)
        val fg = (og + ((gSum / cnt) - og) * amt).toInt().coerceIn(0, 255)
        val fb = (ob + ((bSum / cnt) - ob) * amt).toInt().coerceIn(0, 255)
        dst[o0] = (0xFF shl 24) or (fr shl 16) or (fg shl 8) or fb
      }
    }
    bitmap.setPixels(dst, 0, w, 0, 0, w, h)
    return bitmap
  }

  /**
   * Executes a multi-sample accumulated offscreen render with live progress callbacks and cancellation.
   */
  fun renderStill(
    scene: SceneData,
    activeClip: AnimationClip?,
    frame: Float,
    fps: Int,
    baseSettings: ViewportSettings,
    orbitCamera: OrbitCameraState,
    config: RenderConfig,
    isCancelled: () -> Boolean,
    onProgress: (RenderProgress) -> Unit,
  ): Result<Bitmap> {
    val startMs = System.currentTimeMillis()
    val evalScene = SceneEvaluator.evaluateAtFrame(scene, activeClip, frame, fps)
    val renderSettings = baseSettings.copy(
      shadowsEnabled = config.enableShadows,
      aoEnabled = config.enableAo,
      antiAliasing = config.enableAntiAliasing,
      useSceneCamera = config.useSceneCamera,
    )
    val totalSamples = if (config.mode == RenderMode.PREVIEW) 1 else config.samples.coerceIn(1, 8)
    val w = config.resolution.width
    val h = config.resolution.height

    val session = OffscreenEglSession(w, h)
    if (!session.init()) {
      return Result.failure(IllegalStateException("Could not create offscreen OpenGL ES 2.0 context at ${w}×${h}. Try a lower resolution."))
    }

    var accumR: FloatArray? = null
    var accumG: FloatArray? = null
    var accumB: FloatArray? = null
    var finalBitmap: Bitmap? = null

    return try {
      val pixelCount = w * h
      if (totalSamples > 1) {
        accumR = FloatArray(pixelCount)
        accumG = FloatArray(pixelCount)
        accumB = FloatArray(pixelCount)
      }
      val tmpPixels = IntArray(pixelCount)

      for (s in 0 until totalSamples) {
        if (isCancelled()) throw CancellationException("Render cancelled")
        val (jx, jy) = sampleJitterOffset(s, totalSamples, config.enableAntiAliasing)
        val sampleBmp = session.renderToBitmap(evalScene, renderSettings, orbitCamera, config.useSceneCamera, jx, jy)

        if (totalSamples == 1) {
          finalBitmap = sampleBmp
        } else {
          sampleBmp.getPixels(tmpPixels, 0, w, 0, 0, w, h)
          sampleBmp.recycle()
          val ar = accumR ?: continue
          val ag = accumG ?: continue
          val ab = accumB ?: continue
          for (i in 0 until pixelCount) {
            val c = tmpPixels[i]
            ar[i] += ((c shr 16) and 0xFF).toFloat()
            ag[i] += ((c shr 8) and 0xFF).toFloat()
            ab[i] += (c and 0xFF).toFloat()
          }
          val inv = 1f / (s + 1).toFloat()
          for (i in 0 until pixelCount) {
            val r = (ar[i] * inv).toInt().coerceIn(0, 255)
            val g = (ag[i] * inv).toInt().coerceIn(0, 255)
            val b = (ab[i] * inv).toInt().coerceIn(0, 255)
            tmpPixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
          }
          val previewBmp = Bitmap.createBitmap(tmpPixels, w, h, Bitmap.Config.ARGB_8888)
          finalBitmap?.recycle()
          finalBitmap = previewBmp
        }

        val previewCopy = finalBitmap?.copy(Bitmap.Config.ARGB_8888, false)
        onProgress(RenderProgress(s + 1, totalSamples, System.currentTimeMillis() - startMs, previewCopy))
      }

      val out = finalBitmap ?: throw IllegalStateException("No frame rendered")
      if (config.enableDof && config.mode == RenderMode.HIGH_QUALITY) {
        val activeCam = evalScene.findObject(renderSettings.activeCameraId)?.takeIf { it.type == ObjectType.CAMERA }
          ?: evalScene.cameras().firstOrNull()
        val cs = activeCam?.effectiveCamera
        if (cs != null && cs.dofEnabled) {
          applyCameraDofIfEnabled(out, cs.focusDistance, cs.apertureFStop)
        }
      }
      Result.success(out)
    } catch (c: CancellationException) {
      finalBitmap?.recycle()
      Result.failure(c)
    } catch (oom: OutOfMemoryError) {
      finalBitmap?.recycle()
      Result.failure(IllegalStateException("Out of memory rendering ${w}×${h}. Please choose 720p or lower samples."))
    } catch (t: Throwable) {
      finalBitmap?.recycle()
      Result.failure(t)
    } finally {
      accumR = null; accumG = null; accumB = null
      session.close()
    }
  }

  /**
   * Saves a rendered still image to the Android Pictures/POLYFORGE 3D gallery using MediaStore.
   */
  fun saveBitmapToGallery(context: Context, bitmap: Bitmap, projectName: String): Result<String> {
    return try {
      val safeName = projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "polyforge" }
      val fileName = "${safeName}_${System.currentTimeMillis()}.png"
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
          put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
          put(MediaStore.Images.Media.MIME_TYPE, "image/png")
          put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/POLYFORGE 3D")
          put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
          ?: return Result.failure(IllegalStateException("Could not create MediaStore entry"))
        context.contentResolver.openOutputStream(uri)?.use { out ->
          bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        Result.success("Saved to Pictures/POLYFORGE 3D/$fileName")
      } else {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "POLYFORGE 3D")
        dir.mkdirs()
        val file = File(dir, fileName)
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        Result.success("Saved to ${file.absolutePath}")
      }
    } catch (t: Throwable) {
      Result.failure(t)
    }
  }
}

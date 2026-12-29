package com.example.engine.universal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.example.engine.gltf.GltfLoader
import com.example.engine.math.Vec3
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.ImageImportMode
import com.example.engine.scene.ImagePlaneSettings
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneObject
import com.example.engine.scene.TextureAsset
import com.example.engine.scene.Transform
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

data class RecentImportEntry(
  val id: String = UUID.randomUUID().toString(),
  val fileName: String,
  val formatLabel: String,
  val kind: String, // "IMAGE_PLANE", "IMAGE_REFERENCE", "MODEL_3D"
  val fileSizeBytes: Long,
  val uriString: String? = null,
  val timestampMs: Long = System.currentTimeMillis(),
)

data class ImageImportOptions(
  val mode: ImageImportMode = ImageImportMode.PLANE,
  val maxResolution: Int = 2048,
  val maxFileBytes: Long = 40L * 1024L * 1024L,
  val opacity: Float = 1.0f,
  val planeLongEdgeMeters: Float = 2.4f,
  val placeAtOffset: Vec3 = Vec3.ZERO,
)

sealed class ImageImportResult {
  data class Success(
    val sceneObject: SceneObject,
    val material: MaterialData,
    val texture: TextureAsset,
    val detectedFormat: SupportedImageFormat,
    val fileName: String,
    val fileSizeBytes: Long,
    val originalWidth: Int,
    val originalHeight: Int,
    val decodedWidth: Int,
    val decodedHeight: Int,
    val hasAlpha: Boolean,
    val warnings: List<String> = emptyList(),
  ) : ImageImportResult()

  data class Error(
    val message: String,
    val fileName: String = "",
    val detectedFormat: SupportedImageFormat? = null,
  ) : ImageImportResult()
}

/**
 * Blender-style Image Import Engine supporting JPG/JPEG, PNG, WEBP, BMP, GIF, and TIFF
 * with bounded decoding, dimension validation, EXIF orientation, OOM protection,
 * aspect-ratio-preserving upright 3D plane generation, and recent-imports tracking.
 */
object ImageImportEngine {
  const val MAX_INPUT_DIMENSION = 16_384
  const val MAX_RECENT_IMPORTS = 20
  private const val RECENT_IMPORTS_FILE = "recent_imports.json"

  val SUPPORTED_RESOLUTIONS = listOf(512, 1024, 2048, 4096)

  fun importFromUri(
    context: Context,
    uri: Uri,
    options: ImageImportOptions = ImageImportOptions(),
    isCancelled: () -> Boolean = { false },
    onProgress: ((String, Float) -> Unit)? = null,
  ): ImageImportResult {
    val fileName = try {
      GltfLoader.queryDisplayName(context, uri)
    } catch (_: Exception) {
      uri.lastPathSegment?.substringAfterLast('/') ?: "image"
    }

    return try {
      if (isCancelled()) throw CancellationException("Image import cancelled")
      val declaredSize = GltfLoader.queryFileSize(context, uri)
      if (declaredSize == 0L) {
        return ImageImportResult.Error("Selected file \"$fileName\" is empty (0 bytes).", fileName)
      }
      if (declaredSize > options.maxFileBytes) {
        return ImageImportResult.Error(
          "\"$fileName\" (${GltfLoader.formatMb(declaredSize)}) exceeds the ${GltfLoader.formatMb(options.maxFileBytes)} mobile image limit.",
          fileName,
        )
      }

      onProgress?.invoke("Reading $fileName…", 0.15f)
      val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
        ImportValidationEngine.readStreamBounded(
          stream = stream,
          maxBytes = options.maxFileBytes,
          expectedTotalBytes = declaredSize,
          isCancelled = isCancelled,
          onBytesRead = { read, total ->
            val f = if (total > 0L) (read.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.35f
            onProgress?.invoke("Reading $fileName…", 0.1f + f * 0.35f)
          },
        )
      } ?: return ImageImportResult.Error("Unable to open \"$fileName\". Check storage permissions.", fileName)

      if (isCancelled()) throw CancellationException("Image import cancelled")
      importFromBytes(
        bytes = bytes,
        fileName = fileName,
        sourceUriString = uri.toString(),
        options = options,
        isCancelled = isCancelled,
        onProgress = onProgress,
      )
    } catch (ce: CancellationException) {
      throw ce
    } catch (oom: OutOfMemoryError) {
      ImageImportResult.Error("Not enough memory to decode \"$fileName\". Try a lower resolution (512 or 1024px).", fileName)
    } catch (se: SecurityException) {
      ImageImportResult.Error("Permission denied while reading \"$fileName\". Please pick the image again.", fileName)
    } catch (e: Exception) {
      ImageImportResult.Error("Failed to import \"$fileName\": ${e.message ?: "Unexpected decode error."}", fileName)
    }
  }

  fun importFromBytes(
    bytes: ByteArray,
    fileName: String,
    sourceUriString: String? = null,
    options: ImageImportOptions = ImageImportOptions(),
    isCancelled: () -> Boolean = { false },
    onProgress: ((String, Float) -> Unit)? = null,
  ): ImageImportResult {
    if (isCancelled()) throw CancellationException("Image import cancelled")
    if (bytes.isEmpty()) {
      return ImageImportResult.Error("File \"$fileName\" is empty (0 bytes).", fileName)
    }
    if (bytes.size.toLong() > options.maxFileBytes) {
      return ImageImportResult.Error(
        "\"$fileName\" exceeds the ${GltfLoader.formatMb(options.maxFileBytes)} mobile image limit.",
        fileName,
      )
    }

    ImageFormatDetector.isBlockedExecutable(bytes, fileName)?.let { blockedMsg ->
      return ImageImportResult.Error(blockedMsg, fileName)
    }

    val format = ImageFormatDetector.detectImageFormat(bytes, fileName)
      ?: return ImageImportResult.Error(
        "\"$fileName\" is not a valid JPG, PNG, WEBP, BMP, GIF, or TIFF image.",
        fileName,
      )

    onProgress?.invoke("Validating ${format.displayName}…", 0.5f)
    val warnings = mutableListOf<String>()

    // 1. Validate dimensions without allocating pixel memory
    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
    var rawW = boundsOpts.outWidth
    var rawH = boundsOpts.outHeight

    val decoded = try {
      decodeBoundedBitmap(
        bytes = bytes,
        format = format,
        knownW = rawW,
        knownH = rawH,
        maxResolution = options.maxResolution.coerceIn(128, 4096),
      )
    } catch (oom: OutOfMemoryError) {
      return ImageImportResult.Error("Out of memory decoding \"$fileName\". Select a smaller image or lower target resolution.", fileName, format)
    } catch (e: Exception) {
      return ImageImportResult.Error("Corrupted or unsupported ${format.displayName} \"$fileName\": ${e.message ?: "decode error."}", fileName, format)
    } ?: return ImageImportResult.Error(
      "Android decoder could not decode \"$fileName\" (${format.displayName}). The file may be corrupted or use an unsupported codec.",
      fileName,
      format,
    )

    if (isCancelled()) {
      if (!decoded.isRecycled) decoded.recycle()
      throw CancellationException("Image import cancelled")
    }

    if (rawW <= 0 || rawH <= 0) {
      rawW = decoded.width
      rawH = decoded.height
    }

    if (rawW > MAX_INPUT_DIMENSION || rawH > MAX_INPUT_DIMENSION) {
      if (!decoded.isRecycled) decoded.recycle()
      return ImageImportResult.Error(
        "Image dimensions (${rawW}x${rawH}) exceed the safe mobile limit (${MAX_INPUT_DIMENSION}px).",
        fileName,
        format,
      )
    }

    onProgress?.invoke("Applying orientation & generating 3D plane…", 0.78f)
    val oriented = if (format == SupportedImageFormat.JPEG || format == SupportedImageFormat.TIFF) {
      applyExifOrientation(decoded, bytes)
    } else {
      decoded
    }
    if (oriented !== decoded && !decoded.isRecycled) decoded.recycle()

    val finalBitmap = ensureMaxDimension(oriented, options.maxResolution.coerceIn(128, 4096))
    if (finalBitmap !== oriented && !oriented.isRecycled) oriented.recycle()

    if (rawW > finalBitmap.width || rawH > finalBitmap.height) {
      warnings.add("Downscaled from ${rawW}×${rawH} to ${finalBitmap.width}×${finalBitmap.height} to protect GPU memory.")
    }

    val hasAlpha = detectActualAlpha(finalBitmap, format)
    val safeName = fileName.substringBeforeLast('.').ifBlank { "Image" }
    val texId = "tex_img_${UUID.randomUUID().toString().take(8)}"
    val matId = "mat_img_${UUID.randomUUID().toString().take(8)}"
    val objId = "obj_img_${UUID.randomUUID().toString().take(8)}"

    val texture = TextureAsset(
      id = texId,
      name = fileName,
      bitmap = finalBitmap,
      version = 0,
      isEditableCopy = true,
    )

    val opacity = options.opacity.coerceIn(0.05f, 1.0f)
    val isRef = options.mode == ImageImportMode.REFERENCE
    val material = MaterialData(
      id = matId,
      name = "${safeName} Mat",
      baseColor = floatArrayOf(1f, 1f, 1f, opacity),
      metallic = 0.0f,
      roughness = if (isRef) 1.0f else 0.75f,
      baseColorTextureId = texId,
      doubleSided = true,
      alphaMode = if (hasAlpha || opacity < 0.99f) AlphaMode.BLEND else AlphaMode.OPAQUE,
      unlit = isRef,
    )

    val (planeW, planeH) = computeAspectPlaneSize(finalBitmap.width, finalBitmap.height, options.planeLongEdgeMeters)
    val primitive = createUprightImagePlane(planeW, planeH, matId)
    val settings = ImagePlaneSettings(
      mode = options.mode,
      sourceName = fileName,
      mimeType = format.mimeTypes.first(),
      originalWidth = rawW,
      originalHeight = rawH,
      decodedWidth = finalBitmap.width,
      decodedHeight = finalBitmap.height,
      maxResolution = options.maxResolution.coerceIn(128, 4096),
      sourceUriString = sourceUriString,
      opacity = opacity,
      preserveAspectRatio = true,
      doubleSided = true,
      hasAlpha = hasAlpha,
    )

    val basePos = Vec3(
      x = options.placeAtOffset.x,
      y = planeH * 0.5f + options.placeAtOffset.y,
      z = if (isRef) -0.8f + options.placeAtOffset.z else options.placeAtOffset.z,
    )

    val sceneObj = SceneObject(
      id = objId,
      name = if (isRef) "Ref: $safeName" else safeName,
      type = ObjectType.MESH,
      transform = Transform(position = basePos),
      primitives = listOf(primitive),
      visible = true,
      locked = false,
      isImported = true,
      sourceFileName = fileName,
      materialId = matId,
      imagePlaneSettings = settings,
    )

    onProgress?.invoke("Done", 1.0f)
    return ImageImportResult.Success(
      sceneObject = sceneObj,
      material = material,
      texture = texture,
      detectedFormat = format,
      fileName = fileName,
      fileSizeBytes = bytes.size.toLong(),
      originalWidth = rawW,
      originalHeight = rawH,
      decodedWidth = finalBitmap.width,
      decodedHeight = finalBitmap.height,
      hasAlpha = hasAlpha,
      warnings = warnings,
    )
  }

  /**
   * Computes plane width & height in world meters preserving the exact image aspect ratio.
   */
  fun computeAspectPlaneSize(pixelW: Int, pixelH: Int, longEdgeMeters: Float = 2.4f): Pair<Float, Float> {
    val safeW = pixelW.coerceAtLeast(1).toFloat()
    val safeH = pixelH.coerceAtLeast(1).toFloat()
    val longEdge = longEdgeMeters.coerceIn(0.2f, 20f)
    return if (safeW >= safeH) {
      longEdge to (longEdge * (safeH / safeW)).coerceAtLeast(0.05f)
    } else {
      (longEdge * (safeW / safeH)).coerceAtLeast(0.05f) to longEdge
    }
  }

  /**
   * Creates an upright editable 3D quad facing +Z with right-side-up UVs
   * so photographs and reference sheets appear naturally oriented in front view.
   */
  fun createUprightImagePlane(width: Float, height: Float, materialId: String? = null): MeshPrimitive {
    val hw = width.coerceAtLeast(0.05f) * 0.5f
    val hh = height.coerceAtLeast(0.05f) * 0.5f
    return MeshPrimitive(
      positions = floatArrayOf(
        -hw, -hh, 0f, // bottom-left
         hw, -hh, 0f, // bottom-right
         hw,  hh, 0f, // top-right
        -hw,  hh, 0f, // top-left
      ),
      normals = floatArrayOf(
        0f, 0f, 1f,
        0f, 0f, 1f,
        0f, 0f, 1f,
        0f, 0f, 1f,
      ),
      // Standard OpenGL image upload (top-left pixel at V=0):
      // bottom-left -> (0,1), bottom-right -> (1,1), top-right -> (1,0), top-left -> (0,0)
      uvs = floatArrayOf(
        0f, 1f,
        1f, 1f,
        1f, 0f,
        0f, 0f,
      ),
      indices = intArrayOf(0, 1, 2, 0, 2, 3),
      materialId = materialId,
    )
  }

  fun resampleBitmap(source: Bitmap, maxDimension: Int): Bitmap {
    val clamped = maxDimension.coerceIn(128, 4096)
    return ensureMaxDimension(source, clamped)
  }

  fun decodeFromUriForResolution(
    context: Context,
    uriString: String,
    targetResolution: Int,
  ): Bitmap? = runCatching {
    val uri = Uri.parse(uriString)
    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
      ImportValidationEngine.readStreamBounded(stream, maxBytes = 40L * 1024L * 1024L)
    } ?: return null
    val fmt = ImageFormatDetector.detectImageFormat(bytes, uri.lastPathSegment ?: "image") ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val raw = decodeBoundedBitmap(bytes, fmt, bounds.outWidth, bounds.outHeight, targetResolution.coerceIn(128, 4096)) ?: return null
    val oriented = if (fmt == SupportedImageFormat.JPEG || fmt == SupportedImageFormat.TIFF) applyExifOrientation(raw, bytes) else raw
    if (oriented !== raw && !raw.isRecycled) raw.recycle()
    val finalBmp = ensureMaxDimension(oriented, targetResolution.coerceIn(128, 4096))
    if (finalBmp !== oriented && !oriented.isRecycled) oriented.recycle()
    finalBmp
  }.getOrNull()

  private fun decodeBoundedBitmap(
    bytes: ByteArray,
    format: SupportedImageFormat,
    knownW: Int,
    knownH: Int,
    maxResolution: Int,
  ): Bitmap? {
    // Reject absurdly huge headers before allocating pixels
    if (knownW > MAX_INPUT_DIMENSION || knownH > MAX_INPUT_DIMENSION) {
      throw IllegalArgumentException("Image dimensions ${knownW}x${knownH} exceed safe mobile limit.")
    }

    // API 28+ ImageDecoder handles WebP, GIF, TIFF, PNG, JPEG, BMP robustly
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
      (format == SupportedImageFormat.TIFF || format == SupportedImageFormat.WEBP || format == SupportedImageFormat.GIF)
    ) {
      val imageDecoderBmp = runCatching {
        val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          decoder.isMutableRequired = true
          val iw = info.size.width
          val ih = info.size.height
          val maxDim = max(iw, ih)
          if (maxDim > maxResolution) {
            val scale = maxResolution.toFloat() / maxDim.toFloat()
            decoder.setTargetSize(
              (iw * scale).toInt().coerceAtLeast(1),
              (ih * scale).toInt().coerceAtLeast(1),
            )
          }
        }
      }.getOrNull()
      if (imageDecoderBmp != null) return imageDecoderBmp
    }

    val sampleSize = calculateInSampleSize(knownW, knownH, maxResolution)
    val opts = BitmapFactory.Options().apply {
      inSampleSize = sampleSize
      inMutable = true
      inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
  }

  fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
    if (width <= 0 || height <= 0) return 1
    var sample = 1
    var curMax = max(width, height)
    while (curMax / (sample * 2) >= maxDim) {
      sample *= 2
    }
    return sample.coerceAtLeast(1)
  }

  private fun ensureMaxDimension(bitmap: Bitmap, maxDim: Int): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    val longest = max(w, h)
    if (longest <= maxDim) return bitmap
    val scale = maxDim.toFloat() / longest.toFloat()
    val targetW = (w * scale).toInt().coerceAtLeast(1)
    val targetH = (h * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
  }

  private fun applyExifOrientation(bitmap: Bitmap, bytes: ByteArray): Bitmap {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return bitmap
    return runCatching {
      val exif = ExifInterface(ByteArrayInputStream(bytes))
      val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
      val matrix = Matrix()
      when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        else -> return bitmap
      }
      Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }.getOrDefault(bitmap)
  }

  private fun detectActualAlpha(bitmap: Bitmap, format: SupportedImageFormat): Boolean {
    if (format == SupportedImageFormat.JPEG || format == SupportedImageFormat.BMP) return false
    if (!bitmap.hasAlpha()) return false
    // Sample grid across bitmap to confirm real transparency without scanning millions of pixels
    val stepX = max(1, bitmap.width / 24)
    val stepY = max(1, bitmap.height / 24)
    var y = 0
    while (y < bitmap.height) {
      var x = 0
      while (x < bitmap.width) {
        val alpha = (bitmap.getPixel(x, y) ushr 24) and 0xFF
        if (alpha < 250) return true
        x += stepX
      }
      y += stepY
    }
    return false
  }

  // ---- Recent Imports Persistence ----

  fun loadRecentImports(context: Context): List<RecentImportEntry> = runCatching {
    val file = File(context.filesDir, RECENT_IMPORTS_FILE)
    if (!file.exists()) return emptyList()
    val arr = JSONArray(file.readText(Charsets.UTF_8))
    buildList {
      for (i in 0 until min(arr.length(), MAX_RECENT_IMPORTS)) {
        val o = arr.optJSONObject(i) ?: continue
        add(
          RecentImportEntry(
            id = o.optString("id", UUID.randomUUID().toString()),
            fileName = o.optString("fileName", "Asset"),
            formatLabel = o.optString("formatLabel", "FILE"),
            kind = o.optString("kind", "MODEL_3D"),
            fileSizeBytes = o.optLong("fileSizeBytes", 0L),
            uriString = o.optString("uriString").takeIf { it.isNotBlank() && it != "null" },
            timestampMs = o.optLong("timestampMs", System.currentTimeMillis()),
          )
        )
      }
    }
  }.getOrDefault(emptyList())

  fun recordRecentImport(context: Context, entry: RecentImportEntry): List<RecentImportEntry> {
    val existing = loadRecentImports(context)
    val deduped = existing.filterNot {
      it.fileName == entry.fileName && it.kind == entry.kind && it.uriString == entry.uriString
    }
    val next = (listOf(entry) + deduped).take(MAX_RECENT_IMPORTS)
    runCatching {
      val arr = JSONArray()
      next.forEach { e ->
        arr.put(
          JSONObject().apply {
            put("id", e.id)
            put("fileName", e.fileName)
            put("formatLabel", e.formatLabel)
            put("kind", e.kind)
            put("fileSizeBytes", e.fileSizeBytes)
            put("uriString", e.uriString ?: JSONObject.NULL)
            put("timestampMs", e.timestampMs)
          }
        )
      }
      File(context.filesDir, RECENT_IMPORTS_FILE).writeText(arr.toString(), Charsets.UTF_8)
    }
    return next
  }

  fun clearRecentImports(context: Context): List<RecentImportEntry> {
    runCatching { File(context.filesDir, RECENT_IMPORTS_FILE).delete() }
    return emptyList()
  }
}

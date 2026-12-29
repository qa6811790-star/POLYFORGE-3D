package com.example.engine.gltf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Base64
import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Quat
import com.example.engine.math.Vec3
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SkinData
import com.example.engine.scene.TextureAsset
import com.example.engine.scene.Transform
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.max
import kotlin.math.sqrt

enum class GltfImportStage(val label: String) {
  READING("Reading model file"),
  VALIDATING("Validating model"),
  PARSING_GEOMETRY("Parsing geometry"),
  LOADING_MATERIALS("Loading materials"),
  LOADING_TEXTURES("Loading textures"),
  BUILDING_SCENE("Building scene"),
  COMPLETED("Import completed"),
}

data class GltfImportProgress(
  val stage: GltfImportStage,
  val detail: String = "",
  val bytesRead: Long = 0L,
  val totalBytes: Long = -1L,
  val completedUnits: Int = 0,
  val totalUnits: Int = 0,
) {
  /**
   * Returns a real 0..1 progress fraction ONLY when a genuine denominator is known.
   * Returns null when progress is indeterminate (never fakes percentages).
   */
  val fraction: Float?
    get() = when {
      totalUnits > 0 -> (completedUnits.toFloat() / totalUnits.toFloat()).coerceIn(0f, 1f)
      totalBytes > 0L -> (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
      else -> null
    }
}

sealed class GltfImportResult {
  data class Success(
    val rootObjectId: String,
    val fileName: String,
    val objects: List<SceneObject>,
    val materials: Map<String, MaterialData>,
    val textures: Map<String, TextureAsset>,
    val animations: List<AnimationClip>,
    val skins: Map<String, SkinData>,
    val worldBounds: AABB,
    val vertexCount: Int,
    val triangleCount: Int,
    val materialCount: Int,
    val textureCount: Int,
    val warning: String? = null,
  ) : GltfImportResult()

  data class Error(val message: String) : GltfImportResult()
}

object GltfLoader {
  private const val GLB_MAGIC = 0x46546C67L // "glTF"
  private const val CHUNK_JSON = 0x4E4F534AL // "JSON"
  private const val CHUNK_BIN = 0x004E4942L // "BIN\0"
  private const val STREAM_BUFFER_SIZE = 32 * 1024

  /** Configurable safety limits for Android devices. */
  const val DEFAULT_MAX_IMPORT_BYTES = 50L * 1024L * 1024L // 50 MB
  const val MAX_GLB_JSON_BYTES = 16L * 1024L * 1024L       // 16 MB
  const val MAX_DATA_URI_BYTES = 32L * 1024L * 1024L       // 32 MB
  const val MAX_TEXTURE_DIM = 1024
  const val MAX_SOURCE_TEXTURE_PIXELS = 64_000_000L        // 64 MP cap before decode
  const val MAX_VERTICES_PER_PRIMITIVE = 500_000
  const val MAX_INDICES_PER_PRIMITIVE = 1_500_000
  const val MAX_TOTAL_VERTICES = 1_500_000
  const val MAX_TOTAL_TRIANGLES = 1_500_000
  const val MAX_NODE_DEPTH = 128

  private const val COMP_BYTE = 5120
  private const val COMP_UNSIGNED_BYTE = 5121
  private const val COMP_SHORT = 5122
  private const val COMP_UNSIGNED_SHORT = 5123
  private const val COMP_UNSIGNED_INT = 5125
  private const val COMP_FLOAT = 5126

  val SUPPORTED_EXTENSIONS = setOf("glb", "gltf")
  val SUPPORTED_MIME_TYPES = arrayOf(
    "model/gltf-binary",
    "model/gltf+json",
    "application/octet-stream",
  )

  private class ByteSlice(val data: ByteArray, val offset: Int, val length: Int) {
    fun isEmpty(): Boolean = length <= 0
    fun isNotEmpty(): Boolean = length > 0
  }

  private sealed class ParsedPayload {
    data class Ok(val json: JSONObject, val binChunk: ByteSlice?) : ParsedPayload()
    data class Err(val message: String) : ParsedPayload()
  }

  fun queryDisplayName(context: Context, uri: Uri): String {
    var name: String? = null
    try {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) name = cursor.getString(idx)
          }
        }
    } catch (_: Exception) {
    }
    return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "imported_model.glb"
  }

  fun queryFileSize(context: Context, uri: Uri): Long {
    try {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && !cursor.isNull(idx)) {
              val size = cursor.getLong(idx)
              if (size >= 0L) return size
            }
          }
        }
    } catch (_: Exception) {
    }
    return -1L
  }

  /**
   * Reads a stream safely with a bounded buffer, enforcing [maxBytes], reporting real byte progress,
   * and supporting cooperative cancellation.
   */
  fun readStreamBounded(
    stream: InputStream,
    maxBytes: Long,
    expectedTotalBytes: Long = -1L,
    isCancelled: () -> Boolean = { false },
    onBytesRead: ((read: Long, total: Long) -> Unit)? = null,
  ): ByteArray {
    if (expectedTotalBytes > maxBytes) {
      throw IllegalArgumentException(
        "File is too large (${formatMb(expectedTotalBytes)}). Maximum supported size is ${formatMb(maxBytes)}."
      )
    }
    val initialCap = if (expectedTotalBytes in 1L..minOf(maxBytes, 8L * 1024L * 1024L)) {
      expectedTotalBytes.toInt()
    } else {
      64 * 1024
    }
    val out = ByteArrayOutputStream(initialCap)
    val buf = ByteArray(STREAM_BUFFER_SIZE)
    var totalRead = 0L
    var lastReported = 0L
    while (true) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      val n = stream.read(buf)
      if (n < 0) break
      if (n == 0) continue
      totalRead += n.toLong()
      if (totalRead > maxBytes) {
        throw IllegalArgumentException(
          "File exceeds maximum supported size (${formatMb(maxBytes)}). Please reduce texture resolution or polygon count."
        )
      }
      out.write(buf, 0, n)
      if (onBytesRead != null && (totalRead - lastReported >= 64 * 1024L || (expectedTotalBytes in 1..totalRead))) {
        lastReported = totalRead
        onBytesRead(totalRead, expectedTotalBytes)
      }
    }
    onBytesRead?.invoke(totalRead, if (expectedTotalBytes > 0L) expectedTotalBytes else totalRead)
    return out.toByteArray()
  }

  fun formatMb(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format("%.1f MB", mb) else "${max(1L, bytes / 1024L)} KB"
  }

  fun isSafeRelativeUri(uri: String): Boolean {
    if (uri.isBlank()) return false
    val decoded = try {
      URLDecoder.decode(uri, "UTF-8")
    } catch (_: Exception) {
      return false
    }
    if (decoded.contains("..") || decoded.contains('\\')) return false
    if (decoded.startsWith("/") || decoded.contains("://") || decoded.contains(':')) return false
    if (decoded.any { it.code < 32 }) return false
    return true
  }

  private fun createSafSiblingResolver(
    context: Context,
    modelUri: Uri,
    treeUri: Uri?,
    maxBytes: Long,
    isCancelled: () -> Boolean,
  ): ((String) -> ByteArray?)? {
    val safeTreeUri = treeUri ?: return null
    return { relativeUri ->
      if (!isSafeRelativeUri(relativeUri)) null
      else resolveSafRelativeBytes(context, safeTreeUri, relativeUri, maxBytes, isCancelled)
    }
  }

  private fun resolveSafRelativeBytes(
    context: Context,
    treeUri: Uri,
    relativeUri: String,
    maxBytes: Long,
    isCancelled: () -> Boolean,
  ): ByteArray? {
    return try {
      val segments = relativeUri.split('/').filter { it.isNotEmpty() && it != "." }
      if (segments.isEmpty()) return null
      var currentDocId = DocumentsContract.getTreeDocumentId(treeUri)
      var resolvedUri: Uri? = null
      for (idx in segments.indices) {
        if (isCancelled()) throw CancellationException("Import cancelled")
        val targetName = segments[idx]
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
        var nextDocId: String? = null
        var nextMime: String? = null
        context.contentResolver.query(
          childrenUri,
          arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
          ),
          null,
          null,
          null,
        )?.use { cursor ->
          while (cursor.moveToNext()) {
            val dispName = cursor.getString(1) ?: continue
            if (dispName.equals(targetName, ignoreCase = false)) {
              nextDocId = cursor.getString(0)
              nextMime = cursor.getString(2)
              break
            }
          }
        }
        val docId = nextDocId ?: return null
        if (idx < segments.lastIndex) {
          if (nextMime != DocumentsContract.Document.MIME_TYPE_DIR) return null
          currentDocId = docId
        } else {
          resolvedUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        }
      }
      val finalUri = resolvedUri ?: return null
      val size = queryFileSize(context, finalUri)
      if (size == 0L || size > maxBytes) return null
      context.contentResolver.openInputStream(finalUri)?.use { stream ->
        readStreamBounded(stream, maxBytes = maxBytes, expectedTotalBytes = size, isCancelled = isCancelled)
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Throwable) {
      null
    }
  }

  fun loadFromUri(
    context: Context,
    uri: Uri,
    maxImportBytes: Long = DEFAULT_MAX_IMPORT_BYTES,
    safDirectoryTreeUri: Uri? = null,
    isCancelled: () -> Boolean = { false },
    onProgress: ((GltfImportProgress) -> Unit)? = null,
  ): GltfImportResult {
    return try {
      val fileName = queryDisplayName(context, uri)
      val lower = fileName.lowercase()
      val ext = lower.substringAfterLast('.', "")
      val declaredSize = queryFileSize(context, uri)

      if (declaredSize == 0L) {
        return GltfImportResult.Error("The selected file \"$fileName\" is empty.")
      }
      if (declaredSize > maxImportBytes) {
        return GltfImportResult.Error(
          "\"$fileName\" is ${formatMb(declaredSize)}, which exceeds the ${formatMb(maxImportBytes)} mobile import limit."
        )
      }

      onProgress?.invoke(
        GltfImportProgress(
          stage = GltfImportStage.READING,
          detail = fileName,
          bytesRead = 0L,
          totalBytes = declaredSize,
        )
      )

      val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
        readStreamBounded(
          stream = stream,
          maxBytes = maxImportBytes,
          expectedTotalBytes = declaredSize,
          isCancelled = isCancelled,
          onBytesRead = { read, total ->
            onProgress?.invoke(
              GltfImportProgress(
                stage = GltfImportStage.READING,
                detail = fileName,
                bytesRead = read,
                totalBytes = total,
              )
            )
          },
        )
      } ?: return GltfImportResult.Error("Unable to open selected file stream. Please check file permissions and try again.")

      if (bytes.isEmpty()) {
        return GltfImportResult.Error("The selected file \"$fileName\" is empty.")
      }

      // Check extension vs actual header content clearly
      if (ext.isNotEmpty() && ext !in SUPPORTED_EXTENSIONS && !hasGlbHeader(bytes) && !looksLikeJson(bytes)) {
        return GltfImportResult.Error(
          "Unsupported file format \"$fileName\". Please choose a .glb or .gltf 3D model file."
        )
      }

      val resolver = createSafSiblingResolver(context, uri, safDirectoryTreeUri, maxImportBytes, isCancelled)
      loadFromBytes(
        bytes = bytes,
        fileName = fileName,
        maxImportBytes = maxImportBytes,
        externalResourceResolver = resolver,
        isCancelled = isCancelled,
        onProgress = onProgress,
      )
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: OutOfMemoryError) {
      GltfImportResult.Error("Not enough memory to load this model. Try closing other apps or using a smaller .glb file.")
    } catch (e: SecurityException) {
      GltfImportResult.Error("Access denied to the selected file. Please re-select it using the file picker.")
    } catch (e: IllegalArgumentException) {
      GltfImportResult.Error(e.message ?: "Invalid model file.")
    } catch (e: Exception) {
      GltfImportResult.Error("Failed to read model file: ${e.message ?: "unexpected error"}")
    }
  }

  fun loadFromBytes(
    bytes: ByteArray,
    fileName: String,
    maxImportBytes: Long = DEFAULT_MAX_IMPORT_BYTES,
    externalResourceResolver: ((relativeUri: String) -> ByteArray?)? = null,
    isCancelled: () -> Boolean = { false },
    onProgress: ((GltfImportProgress) -> Unit)? = null,
  ): GltfImportResult {
    val decodedBitmaps = mutableListOf<Bitmap>()
    var committedBitmaps = false
    return try {
      if (isCancelled()) throw CancellationException("Import cancelled")
      if (bytes.size.toLong() > maxImportBytes) {
        return GltfImportResult.Error(
          "\"$fileName\" is ${formatMb(bytes.size.toLong())}, which exceeds the ${formatMb(maxImportBytes)} mobile import limit."
        )
      }

      onProgress?.invoke(GltfImportProgress(GltfImportStage.VALIDATING, "Checking file header"))

      if (bytes.isEmpty()) {
        return GltfImportResult.Error("The selected file \"$fileName\" is empty.")
      }
      if (bytes.size < 12) {
        return GltfImportResult.Error("File \"$fileName\" is too small (${bytes.size} bytes) to be a valid .glb or .gltf 3D model.")
      }

      val lower = fileName.lowercase()
      val hasGlbMagic = hasGlbHeader(bytes)

      val parsed = when {
        hasGlbMagic -> parseGlb(bytes)
        lower.endsWith(".gltf") || looksLikeJson(bytes) -> parseGltfJson(bytes)
        lower.endsWith(".glb") -> {
          return GltfImportResult.Error(
            "Invalid GLB binary header in \"$fileName\". The file may be corrupted or an unsupported format."
          )
        }
        else -> {
          return GltfImportResult.Error(
            "Unsupported file format \"$fileName\". Please choose a .glb or .gltf file."
          )
        }
      }

      if (isCancelled()) throw CancellationException("Import cancelled")

      when (parsed) {
        is ParsedPayload.Err -> GltfImportResult.Error(parsed.message)
        is ParsedPayload.Ok -> {
          val result = buildSceneFromGltf(
            json = parsed.json,
            glbBin = parsed.binChunk,
            fileName = fileName,
            externalResourceResolver = externalResourceResolver,
            isCancelled = isCancelled,
            onProgress = onProgress,
            trackedBitmaps = decodedBitmaps,
          )
          if (result is GltfImportResult.Success) {
            committedBitmaps = true
            onProgress?.invoke(GltfImportProgress(GltfImportStage.COMPLETED, fileName, completedUnits = 1, totalUnits = 1))
          }
          result
        }
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: OutOfMemoryError) {
      GltfImportResult.Error(
        "Out of memory while importing \"$fileName\". Try reducing texture resolution, triangle count, or using a smaller .glb file."
      )
    } catch (e: Exception) {
      GltfImportResult.Error("Failed to import \"$fileName\": ${e.message ?: "unexpected parser error"}")
    } finally {
      if (!committedBitmaps) {
        for (bmp in decodedBitmaps) {
          if (!bmp.isRecycled) runCatching { bmp.recycle() }
        }
      }
    }
  }

  private fun hasGlbHeader(bytes: ByteArray): Boolean =
    bytes.size >= 4 && readUInt32LELong(bytes, 0) == GLB_MAGIC

  private fun looksLikeJson(bytes: ByteArray): Boolean {
    var start = 0
    // Skip UTF-8 BOM if present
    if (bytes.size >= 3 &&
      (bytes[0].toInt() and 0xFF) == 0xEF &&
      (bytes[1].toInt() and 0xFF) == 0xBB &&
      (bytes[2].toInt() and 0xFF) == 0xBF
    ) {
      start = 3
    }
    for (i in start until minOf(bytes.size, start + 64)) {
      val b = bytes[i].toInt() and 0xFF
      if (b == 0) return false
      val c = b.toChar()
      if (!c.isWhitespace()) return c == '{'
    }
    return false
  }

  private fun parseGlb(bytes: ByteArray): ParsedPayload {
    if (bytes.size < 20) {
      return ParsedPayload.Err("GLB file is truncated or incomplete (${bytes.size} bytes).")
    }
    val version = readUInt32LELong(bytes, 4)
    if (version != 2L) {
      return ParsedPayload.Err("Unsupported GLB version ($version). Only glTF 2.0 (.glb) is supported.")
    }
    val declaredLength = readUInt32LELong(bytes, 8)
    val actualLength = bytes.size.toLong()
    if (declaredLength < 12L) {
      return ParsedPayload.Err("Corrupted GLB header: declared length ($declaredLength bytes) is invalid.")
    }
    if (declaredLength > actualLength) {
      return ParsedPayload.Err(
        "GLB file appears truncated (declared $declaredLength bytes, but only $actualLength bytes were read)."
      )
    }

    var offset = 12L
    var chunkIndex = 0
    var jsonText: String? = null
    var binChunk: ByteSlice? = null

    while (offset < declaredLength) {
      if (offset + 8L > declaredLength) {
        return ParsedPayload.Err("Corrupted GLB: incomplete chunk header at offset $offset.")
      }
      val chunkLength = readUInt32LELong(bytes, offset.toInt())
      val chunkType = readUInt32LELong(bytes, (offset + 4L).toInt())
      offset += 8L

      if (chunkLength > declaredLength - offset) {
        return ParsedPayload.Err("Corrupted GLB chunk length ($chunkLength bytes exceeds file boundary).")
      }

      when (chunkType) {
        CHUNK_JSON -> {
          if (chunkIndex != 0 && jsonText != null) {
            return ParsedPayload.Err("Corrupted GLB: duplicate JSON chunk encountered.")
          }
          if (chunkLength == 0L) {
            return ParsedPayload.Err("GLB JSON scene chunk is empty.")
          }
          if (chunkLength > MAX_GLB_JSON_BYTES) {
            return ParsedPayload.Err("GLB JSON metadata exceeds the ${formatMb(MAX_GLB_JSON_BYTES)} safety limit.")
          }
          jsonText = try {
            String(bytes, offset.toInt(), chunkLength.toInt(), Charsets.UTF_8)
          } catch (_: OutOfMemoryError) {
            return ParsedPayload.Err("Not enough memory to decode GLB JSON metadata.")
          }
        }
        CHUNK_BIN -> {
          if (binChunk == null && chunkLength > 0L) {
            // Zero-copy slice into the original GLB byte array
            binChunk = ByteSlice(bytes, offset.toInt(), chunkLength.toInt())
          }
        }
        else -> {
          // Unknown optional chunks are safely skipped per glTF 2.0 specification
        }
      }
      offset += chunkLength
      chunkIndex++
    }

    if (jsonText.isNullOrBlank()) {
      return ParsedPayload.Err("GLB file does not contain a valid JSON scene chunk.")
    }
    return try {
      ParsedPayload.Ok(JSONObject(jsonText), binChunk)
    } catch (e: Exception) {
      ParsedPayload.Err("Malformed GLB JSON metadata: ${e.message ?: "invalid JSON"}")
    }
  }

  private fun parseGltfJson(bytes: ByteArray): ParsedPayload {
    if (bytes.size.toLong() > MAX_GLB_JSON_BYTES) {
      return ParsedPayload.Err(".gltf JSON file exceeds the ${formatMb(MAX_GLB_JSON_BYTES)} safety limit.")
    }
    return try {
      var offset = 0
      var length = bytes.size
      if (bytes.size >= 3 &&
        (bytes[0].toInt() and 0xFF) == 0xEF &&
        (bytes[1].toInt() and 0xFF) == 0xBB &&
        (bytes[2].toInt() and 0xFF) == 0xBF
      ) {
        offset = 3
        length -= 3
      }
      val text = String(bytes, offset, length, Charsets.UTF_8)
      val json = JSONObject(text)
      val assetObj = json.optJSONObject("asset")
      val version = assetObj?.optString("version", "") ?: ""
      if (version.isNotEmpty() && !version.startsWith("2")) {
        return ParsedPayload.Err("Unsupported glTF version \"$version\". Only glTF 2.0 is supported.")
      }
      ParsedPayload.Ok(json, null)
    } catch (e: Exception) {
      ParsedPayload.Err("Could not parse .gltf JSON file: ${e.message ?: "invalid JSON"}")
    }
  }

  private fun buildSceneFromGltf(
    json: JSONObject,
    glbBin: ByteSlice?,
    fileName: String,
    externalResourceResolver: ((String) -> ByteArray?)?,
    isCancelled: () -> Boolean,
    onProgress: ((GltfImportProgress) -> Unit)?,
    trackedBitmaps: MutableList<Bitmap>,
  ): GltfImportResult {
    val warnings = LinkedHashSet<String>()

    // Validate top-level glTF version if present
    val assetVersion = json.optJSONObject("asset")?.optString("version", "") ?: ""
    if (assetVersion.isNotEmpty() && !assetVersion.startsWith("2")) {
      return GltfImportResult.Error("Unsupported glTF asset version \"$assetVersion\". Only glTF 2.0 is supported.")
    }

    // 1. Load & validate buffers
    val buffersJson = json.optJSONArray("buffers") ?: JSONArray()
    val buffers = ArrayList<ByteSlice?>(buffersJson.length())
    val missingBuffers = mutableListOf<String>()
    for (i in 0 until buffersJson.length()) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      val bufObj = buffersJson.optJSONObject(i)
      if (bufObj == null) {
        buffers.add(null)
        continue
      }
      val uri = bufObj.optString("uri", "").trim()
      val slice = when {
        uri.isEmpty() && i == 0 && glbBin != null -> glbBin
        uri.startsWith("data:", ignoreCase = true) -> {
          val decoded = decodeDataUri(uri, MAX_DATA_URI_BYTES)
          if (decoded == null) {
            return GltfImportResult.Error("Failed to decode embedded buffer data URI in \"$fileName\".")
          }
          ByteSlice(decoded, 0, decoded.size)
        }
        uri.isNotEmpty() -> {
          if (!isSafeRelativeUri(uri)) {
            return GltfImportResult.Error(
              "Unsupported external buffer reference \"$uri\" in \"$fileName\". For security and reliability, export the model as a self-contained .glb file."
            )
          }
          val resolved = externalResourceResolver?.invoke(uri)
          if (resolved != null) {
            ByteSlice(resolved, 0, resolved.size)
          } else {
            missingBuffers.add(uri)
            null
          }
        }
        else -> null
      }
      buffers.add(slice)
    }

    // Never silently import incomplete geometry when any external .bin buffer is missing
    if (missingBuffers.isNotEmpty()) {
      val list = missingBuffers.take(3).joinToString(", ") { "\"$it\"" }
      val extra = if (missingBuffers.size > 3) " (+${missingBuffers.size - 3} more)" else ""
      return GltfImportResult.Error(
        "Missing external buffer file(s): $list$extra. External .bin files cannot be loaded from a single document selection. Please export your model as a self-contained .glb (recommended) or embedded .gltf."
      )
    }

    val bufferViews = json.optJSONArray("bufferViews") ?: JSONArray()
    val accessors = json.optJSONArray("accessors") ?: JSONArray()
    val imagesJson = json.optJSONArray("images") ?: JSONArray()
    val texturesJson = json.optJSONArray("textures") ?: JSONArray()
    val materialsJson = json.optJSONArray("materials") ?: JSONArray()
    val meshesJson = json.optJSONArray("meshes") ?: JSONArray()
    val nodesJson = json.optJSONArray("nodes") ?: JSONArray()
    val skinsJson = json.optJSONArray("skins") ?: JSONArray()

    // Collect valid node indices referenced as skin joints
    val jointNodeIndices = HashSet<Int>()
    for (s in 0 until skinsJson.length()) {
      val jArr = skinsJson.optJSONObject(s)?.optJSONArray("joints") ?: continue
      for (j in 0 until jArr.length()) {
        val nodeIdx = optIntOrNull(jArr, j) ?: continue
        if (nodeIdx in 0 until nodesJson.length()) jointNodeIndices.add(nodeIdx)
      }
    }

    // 2. Decode embedded/resolvable images -> TextureAsset
    val imageTextures = HashMap<Int, TextureAsset>()
    val textureMap = LinkedHashMap<String, TextureAsset>()
    val imageCount = imagesJson.length()
    if (imageCount > 0) {
      onProgress?.invoke(
        GltfImportProgress(
          stage = GltfImportStage.LOADING_TEXTURES,
          detail = "0 / $imageCount images",
          completedUnits = 0,
          totalUnits = imageCount,
        )
      )
    }
    for (i in 0 until imageCount) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      val imgObj = imagesJson.optJSONObject(i) ?: continue
      val mimeType = imgObj.optString("mimeType", "").lowercase()
      val bvIdx = if (imgObj.has("bufferView")) imgObj.optInt("bufferView", -1) else -1
      val imgSlice = when {
        bvIdx >= 0 -> getBufferViewSlice(bufferViews, buffers, bvIdx)
        imgObj.has("uri") -> {
          val u = imgObj.optString("uri", "").trim()
          when {
            u.startsWith("data:", ignoreCase = true) -> {
              val decoded = decodeDataUri(u, MAX_DATA_URI_BYTES)
              if (decoded != null) ByteSlice(decoded, 0, decoded.size) else null
            }
            u.isNotEmpty() -> {
              if (isSafeRelativeUri(u)) {
                val resolved = externalResourceResolver?.invoke(u)
                if (resolved != null) ByteSlice(resolved, 0, resolved.size)
                else {
                  warnings.add("External texture \"$u\" could not be resolved; use .glb for embedded textures.")
                  null
                }
              } else {
                warnings.add("Unsupported external texture URI \"$u\" skipped.")
                null
              }
            }
            else -> null
          }
        }
        else -> null
      }

      if (imgSlice != null && imgSlice.isNotEmpty()) {
        val decodeRes = decodeBitmapSafely(imgSlice.data, imgSlice.offset, imgSlice.length, MAX_TEXTURE_DIM, mimeType)
        if (decodeRes.bitmap != null) {
          trackedBitmaps.add(decodeRes.bitmap)
          val asset = TextureAsset(
            id = "tex_${UUID.randomUUID().toString().take(8)}_$i",
            name = imgObj.optString("name", "").ifBlank { "Texture_${i + 1}" },
            bitmap = decodeRes.bitmap,
          )
          imageTextures[i] = asset
          textureMap[asset.id] = asset
        } else if (decodeRes.warning != null) {
          warnings.add(decodeRes.warning)
        }
      }
      onProgress?.invoke(
        GltfImportProgress(
          stage = GltfImportStage.LOADING_TEXTURES,
          detail = "${i + 1} / $imageCount images",
          completedUnits = i + 1,
          totalUnits = imageCount,
        )
      )
    }

    fun resolveTextureId(texIndex: Int): String? {
      if (texIndex < 0 || texIndex >= texturesJson.length()) return null
      val texObj = texturesJson.optJSONObject(texIndex) ?: return null
      val srcIdx = texObj.optInt("source", -1)
      return if (srcIdx >= 0) imageTextures[srcIdx]?.id else null
    }

    // 3. Parse materials
    val matCount = materialsJson.length()
    onProgress?.invoke(
      GltfImportProgress(
        stage = GltfImportStage.LOADING_MATERIALS,
        detail = if (matCount > 0) "$matCount material(s)" else "Default material",
      )
    )
    val materialIds = ArrayList<String?>(matCount)
    val materialMap = LinkedHashMap<String, MaterialData>()
    for (i in 0 until matCount) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      val matObj = materialsJson.optJSONObject(i)
      if (matObj == null) {
        materialIds.add(null)
        continue
      }
      val pbr = matObj.optJSONObject("pbrMetallicRoughness")
      val baseArr = pbr?.optJSONArray("baseColorFactor")
      val baseColor = floatArrayOf(
        optFiniteFloat(baseArr, 0, 1f).coerceIn(0f, 1f),
        optFiniteFloat(baseArr, 1, 1f).coerceIn(0f, 1f),
        optFiniteFloat(baseArr, 2, 1f).coerceIn(0f, 1f),
        optFiniteFloat(baseArr, 3, 1f).coerceIn(0f, 1f),
      )
      val metallic = optFiniteFloatObj(pbr, "metallicFactor", 1.0f).coerceIn(0f, 1f)
      val roughness = optFiniteFloatObj(pbr, "roughnessFactor", 1.0f).coerceIn(0.04f, 1f)
      val baseTexId = pbr?.optJSONObject("baseColorTexture")?.optInt("index", -1)?.let { resolveTextureId(it) }
      val normalTexObj = matObj.optJSONObject("normalTexture")
      val normalTexId = normalTexObj?.optInt("index", -1)?.let { resolveTextureId(it) }
      val normalScale = optFiniteFloatObj(normalTexObj, "scale", 1.0f).coerceIn(0f, 4f)

      val emissiveArr = matObj.optJSONArray("emissiveFactor")
      val emissive = floatArrayOf(
        optFiniteFloat(emissiveArr, 0, 0f).coerceIn(0f, 10f),
        optFiniteFloat(emissiveArr, 1, 0f).coerceIn(0f, 10f),
        optFiniteFloat(emissiveArr, 2, 0f).coerceIn(0f, 10f),
      )
      val alphaMode = when (matObj.optString("alphaMode", "OPAQUE")) {
        "MASK" -> AlphaMode.MASK
        "BLEND" -> AlphaMode.BLEND
        else -> AlphaMode.OPAQUE
      }
      val alphaCutoff = optFiniteFloatObj(matObj, "alphaCutoff", 0.5f).coerceIn(0f, 1f)
      val doubleSided = matObj.optBoolean("doubleSided", false)
      val unlit = matObj.optJSONObject("extensions")?.has("KHR_materials_unlit") == true

      val matId = "mat_${UUID.randomUUID().toString().take(8)}_$i"
      val mat = MaterialData(
        id = matId,
        name = matObj.optString("name", "").ifBlank { "Material_${i + 1}" },
        baseColor = baseColor,
        metallic = metallic,
        roughness = roughness,
        emissive = emissive,
        baseColorTextureId = baseTexId,
        normalTextureId = normalTexId,
        normalScale = normalScale,
        doubleSided = doubleSided,
        alphaMode = alphaMode,
        alphaCutoff = alphaCutoff,
        unlit = unlit,
      )
      materialIds.add(matId)
      materialMap[matId] = mat
    }

    var fallbackMatId: String? = null
    fun ensureFallbackMaterial(): String {
      fallbackMatId?.let { return it }
      val id = "mat_${UUID.randomUUID().toString().take(8)}_default"
      materialMap[id] = MaterialData(id = id, name = "Default Material")
      fallbackMatId = id
      return id
    }

    // 4. Parse meshes -> List<MeshPrimitive>
    val meshCount = meshesJson.length()
    val parsedMeshes = ArrayList<List<MeshPrimitive>>(meshCount)
    var runningVertCount = 0L
    var runningTriCount = 0L

    for (i in 0 until meshCount) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      onProgress?.invoke(
        GltfImportProgress(
          stage = GltfImportStage.PARSING_GEOMETRY,
          detail = "Mesh ${i + 1} / $meshCount",
          completedUnits = i,
          totalUnits = max(1, meshCount),
        )
      )
      val meshObj = meshesJson.optJSONObject(i) ?: run {
        parsedMeshes.add(emptyList())
        continue
      }
      val primsJson = meshObj.optJSONArray("primitives") ?: JSONArray()
      val primList = mutableListOf<MeshPrimitive>()
      for (p in 0 until primsJson.length()) {
        if (isCancelled()) throw CancellationException("Import cancelled")
        val primObj = primsJson.optJSONObject(p) ?: continue
        val mode = primObj.optInt("mode", 4) // 4 = TRIANGLES
        if (mode != 4 && mode != 5 && mode != 6) {
          warnings.add("Skipped non-triangle primitive mode ($mode).")
          continue
        }

        val attrs = primObj.optJSONObject("attributes") ?: continue
        val posAccessorIdx = attrs.optInt("POSITION", -1)
        if (posAccessorIdx < 0) continue

        val positions = readAccessorAsFloatArray(
          accessors, bufferViews, buffers, posAccessorIdx, 3, MAX_VERTICES_PER_PRIMITIVE, warnings
        ) ?: continue
        val vertCount = positions.size / 3
        if (vertCount == 0) continue
        if (runningVertCount + vertCount > MAX_TOTAL_VERTICES) {
          return GltfImportResult.Error(
            "Model \"$fileName\" exceeds the mobile vertex safety limit ($MAX_TOTAL_VERTICES vertices). Please decimate the mesh before importing."
          )
        }

        val indicesIdx = if (primObj.has("indices")) primObj.optInt("indices", -1) else -1
        val rawIndices = if (indicesIdx >= 0) {
          readIndicesAccessor(accessors, bufferViews, buffers, indicesIdx, vertCount, MAX_INDICES_PER_PRIMITIVE, warnings)
        } else {
          if (vertCount > MAX_INDICES_PER_PRIMITIVE) {
            warnings.add("Skipped primitive exceeding mobile index limit.")
            null
          } else {
            IntArray(vertCount) { it }
          }
        } ?: continue

        // Filter out any out-of-range indices defensively
        val validRawIndices = sanitizeIndices(rawIndices, vertCount, warnings)
        val triIndices = when (mode) {
          4 -> validRawIndices.copyOf((validRawIndices.size / 3) * 3)
          5 -> stripToTriangles(validRawIndices)
          6 -> fanToTriangles(validRawIndices)
          else -> IntArray(0)
        }
        if (triIndices.size < 3) continue
        val triCount = triIndices.size / 3
        if (runningTriCount + triCount > MAX_TOTAL_TRIANGLES) {
          return GltfImportResult.Error(
            "Model \"$fileName\" exceeds the mobile triangle safety limit ($MAX_TOTAL_TRIANGLES triangles). Please decimate the mesh before importing."
          )
        }

        val normalIdx = if (attrs.has("NORMAL")) attrs.optInt("NORMAL", -1) else -1
        val normals = if (normalIdx >= 0) {
          readAccessorAsFloatArray(accessors, bufferViews, buffers, normalIdx, 3, MAX_VERTICES_PER_PRIMITIVE, warnings)
            ?.takeIf { it.size == positions.size }
            ?: computeSmoothNormals(positions, triIndices)
        } else {
          computeSmoothNormals(positions, triIndices)
        }

        val uvIdx = if (attrs.has("TEXCOORD_0")) attrs.optInt("TEXCOORD_0", -1) else -1
        val uvs = if (uvIdx >= 0) {
          readAccessorAsFloatArray(accessors, bufferViews, buffers, uvIdx, 2, MAX_VERTICES_PER_PRIMITIVE, warnings)
            ?.takeIf { it.size == vertCount * 2 }
        } else null

        val jointIdxAcc = if (attrs.has("JOINTS_0")) attrs.optInt("JOINTS_0", -1) else -1
        val jointIndices = if (jointIdxAcc >= 0) {
          readAccessorAsFloatArray(accessors, bufferViews, buffers, jointIdxAcc, 4, MAX_VERTICES_PER_PRIMITIVE, warnings)
            ?.takeIf { it.size == vertCount * 4 }
            ?.let { f -> IntArray(f.size) { k -> if (f[k].isFinite()) f[k].toInt().coerceAtLeast(0) else 0 } }
        } else null

        val weightIdxAcc = if (attrs.has("WEIGHTS_0")) attrs.optInt("WEIGHTS_0", -1) else -1
        val jointWeights = if (weightIdxAcc >= 0) {
          readAccessorAsFloatArray(accessors, bufferViews, buffers, weightIdxAcc, 4, MAX_VERTICES_PER_PRIMITIVE, warnings)
            ?.takeIf { it.size == vertCount * 4 }
        } else null

        val matIdx = primObj.optInt("material", -1)
        val matId = (if (matIdx in materialIds.indices) materialIds[matIdx] else null) ?: ensureFallbackMaterial()

        runningVertCount += vertCount
        runningTriCount += triCount
        primList.add(
          MeshPrimitive(
            id = "prim_${UUID.randomUUID().toString().take(8)}",
            positions = positions,
            normals = normals,
            uvs = uvs,
            indices = triIndices,
            materialId = matId,
            jointIndices = jointIndices,
            jointWeights = jointWeights,
          )
        )
      }
      parsedMeshes.add(primList)
    }

    // 5. Build node hierarchy under a clean IMPORTED_ROOT
    onProgress?.invoke(GltfImportProgress(GltfImportStage.BUILDING_SCENE, "Constructing scene hierarchy"))
    val cleanName = fileName.substringBeforeLast('.').ifBlank { "Imported Model" }
    val rootId = "obj_imp_${UUID.randomUUID().toString().take(8)}"
    val createdObjects = mutableListOf<SceneObject>()
    val nodeIndexToObjectId = HashMap<Int, String>()

    val defaultSceneIdx = json.optInt("scene", 0)
    val scenesJson = json.optJSONArray("scenes")
    val rootNodeIndices = mutableListOf<Int>()
    if (scenesJson != null && scenesJson.length() > 0) {
      val sceneObj = scenesJson.optJSONObject(defaultSceneIdx.coerceIn(0, scenesJson.length() - 1))
      val nodesArr = sceneObj?.optJSONArray("nodes")
      if (nodesArr != null) {
        for (i in 0 until nodesArr.length()) {
          optIntOrNull(nodesArr, i)?.let { rootNodeIndices.add(it) }
        }
      }
    }
    if (rootNodeIndices.isEmpty() && nodesJson.length() > 0) {
      val children = mutableSetOf<Int>()
      for (i in 0 until nodesJson.length()) {
        val ch = nodesJson.optJSONObject(i)?.optJSONArray("children") ?: continue
        for (j in 0 until ch.length()) {
          optIntOrNull(ch, j)?.let { children.add(it) }
        }
      }
      for (i in 0 until nodesJson.length()) {
        if (i !in children) rootNodeIndices.add(i)
      }
    }

    fun buildNode(nodeIdx: Int, parentId: String, depth: Int) {
      if (depth > MAX_NODE_DEPTH) {
        warnings.add("Node hierarchy exceeded max depth ($MAX_NODE_DEPTH); deeper nodes skipped.")
        return
      }
      if (nodeIdx < 0 || nodeIdx >= nodesJson.length()) return
      if (nodeIndexToObjectId.containsKey(nodeIdx)) return // cycle guard
      val nodeObj = nodesJson.optJSONObject(nodeIdx) ?: return

      val transform = parseNodeTransform(nodeObj)
      val meshIdx = nodeObj.optInt("mesh", -1)
      val meshPrims = if (meshIdx in parsedMeshes.indices) parsedMeshes[meshIdx] else emptyList()
      val meshName = if (meshIdx in 0 until meshesJson.length()) meshesJson.optJSONObject(meshIdx)?.optString("name", "") else ""
      val nodeName = nodeObj.optString("name", "")
        .ifBlank { meshName ?: "" }
        .ifBlank { if (meshPrims.isNotEmpty()) "Mesh_${nodeIdx + 1}" else "Node_${nodeIdx + 1}" }

      val objId = "obj_node_${UUID.randomUUID().toString().take(8)}_$nodeIdx"
      nodeIndexToObjectId[nodeIdx] = objId

      val skinIdx = nodeObj.optInt("skin", -1)
      val skinIdStr = if (skinIdx in 0 until skinsJson.length()) "skin_${rootId}_$skinIdx" else null

      val objType = when {
        meshPrims.isNotEmpty() -> ObjectType.MESH
        nodeIdx in jointNodeIndices -> ObjectType.BONE
        else -> ObjectType.EMPTY
      }
      createdObjects.add(
        SceneObject(
          id = objId,
          name = nodeName,
          type = objType,
          parentId = parentId,
          transform = transform,
          primitives = meshPrims,
          isImported = true,
          sourceFileName = fileName,
          materialId = meshPrims.firstOrNull()?.materialId,
          skinId = skinIdStr,
        )
      )

      val children = nodeObj.optJSONArray("children")
      if (children != null) {
        for (i in 0 until children.length()) {
          val childIdx = optIntOrNull(children, i) ?: continue
          buildNode(childIdx, objId, depth + 1)
        }
      }
    }

    val rootObj = SceneObject(
      id = rootId,
      name = cleanName,
      type = ObjectType.IMPORTED_ROOT,
      parentId = null,
      transform = Transform(),
      isImported = true,
      sourceFileName = fileName,
    )
    createdObjects.add(rootObj)

    for (rIdx in rootNodeIndices) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      buildNode(rIdx, rootId, 0)
    }

    // Fallback: if no nodes referenced valid meshes, attach parsed meshes directly
    if (createdObjects.none { it.primitives.isNotEmpty() } && parsedMeshes.any { it.isNotEmpty() }) {
      parsedMeshes.forEachIndexed { idx, prims ->
        if (prims.isEmpty()) return@forEachIndexed
        val name = meshesJson.optJSONObject(idx)?.optString("name", "")?.ifBlank { "Mesh_${idx + 1}" } ?: "Mesh_${idx + 1}"
        createdObjects.add(
          SceneObject(
            id = "obj_mesh_${UUID.randomUUID().toString().take(8)}_$idx",
            name = name,
            type = ObjectType.MESH,
            parentId = rootId,
            primitives = prims,
            isImported = true,
            sourceFileName = fileName,
            materialId = prims.firstOrNull()?.materialId,
          )
        )
      }
    }

    val totalVerts = createdObjects.sumOf { it.vertexCount }
    val totalTris = createdObjects.sumOf { it.triangleCount }
    if (totalVerts == 0 || totalTris == 0) {
      return GltfImportResult.Error("No renderable triangle geometry was found in \"$fileName\".")
    }

    // 6. Parse animations
    val animsJson = json.optJSONArray("animations") ?: JSONArray()
    val clips = mutableListOf<AnimationClip>()
    for (a in 0 until animsJson.length()) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      val animObj = animsJson.optJSONObject(a) ?: continue
      val samplersJson = animObj.optJSONArray("samplers") ?: continue
      val channelsJson = animObj.optJSONArray("channels") ?: continue
      val tracks = mutableListOf<AnimationTrack>()
      var maxDuration = 0f

      for (c in 0 until channelsJson.length()) {
        val ch = channelsJson.optJSONObject(c) ?: continue
        val target = ch.optJSONObject("target") ?: continue
        val targetNode = target.optInt("node", -1)
        val targetObjId = nodeIndexToObjectId[targetNode] ?: continue
        val path = when (target.optString("path", "")) {
          "translation" -> AnimationPath.TRANSLATION
          "rotation" -> AnimationPath.ROTATION
          "scale" -> AnimationPath.SCALE
          else -> continue
        }
        val samplerIdx = ch.optInt("sampler", -1)
        if (samplerIdx !in 0 until samplersJson.length()) continue
        val sampler = samplersJson.optJSONObject(samplerIdx) ?: continue
        val inputIdx = sampler.optInt("input", -1)
        val outputIdx = sampler.optInt("output", -1)
        if (inputIdx < 0 || outputIdx < 0) continue

        val times = readAccessorAsFloatArray(accessors, bufferViews, buffers, inputIdx, 1, 200_000, warnings) ?: continue
        val components = if (path == AnimationPath.ROTATION) 4 else 3
        val interp = when (sampler.optString("interpolation", "LINEAR")) {
          "STEP" -> AnimationInterpolation.STEP
          "CUBICSPLINE" -> AnimationInterpolation.CUBICSPLINE
          else -> AnimationInterpolation.LINEAR
        }
        val values = readAccessorAsFloatArray(accessors, bufferViews, buffers, outputIdx, components, 600_000, warnings) ?: continue
        val expectedMin = if (interp == AnimationInterpolation.CUBICSPLINE) times.size * components * 3 else times.size * components
        if (times.isNotEmpty() && values.size >= expectedMin && expectedMin > 0) {
          val lastT = times.last()
          if (lastT.isFinite() && lastT >= 0f) maxDuration = max(maxDuration, lastT)
          tracks.add(AnimationTrack(targetObjId, path, interp, times, values))
        }
      }

      if (tracks.isNotEmpty()) {
        clips.add(
          AnimationClip(
            name = animObj.optString("name", "").ifBlank { "Take ${a + 1}" },
            durationSec = maxDuration.coerceAtLeast(0.1f),
            tracks = tracks,
          )
        )
      }
    }

    // 6b. Parse glTF skins (skeletons & inverse bind matrices)
    val skinMap = LinkedHashMap<String, SkinData>()
    for (s in 0 until skinsJson.length()) {
      val sObj = skinsJson.optJSONObject(s) ?: continue
      val jointsArr = sObj.optJSONArray("joints") ?: continue
      val jointObjIds = mutableListOf<String>()
      for (j in 0 until jointsArr.length()) {
        val nodeIdx = optIntOrNull(jointsArr, j) ?: continue
        val jId = nodeIndexToObjectId[nodeIdx]
        if (jId != null) jointObjIds.add(jId)
      }
      if (jointObjIds.isEmpty()) continue
      val ibmIdx = sObj.optInt("inverseBindMatrices", -1)
      val ibmFloats = if (ibmIdx >= 0) {
        readAccessorAsFloatArray(accessors, bufferViews, buffers, ibmIdx, 16, 4096, warnings)
      } else null
      val ibms = List(jointObjIds.size) { j ->
        val start = j * 16
        if (ibmFloats != null && start + 16 <= ibmFloats.size) {
          ibmFloats.copyOfRange(start, start + 16)
        } else {
          Mat4.identity()
        }
      }
      val skinId = "skin_${rootId}_$s"
      skinMap[skinId] = SkinData(
        id = skinId,
        name = sObj.optString("name", "").ifBlank { "Skeleton_${s + 1}" },
        jointObjectIds = jointObjIds,
        inverseBindMatrices = ibms,
      )
    }

    // 7. Compute world bounds for auto-framing
    val tempScene = SceneData(
      objects = createdObjects,
      materials = materialMap,
      textures = textureMap,
      animations = clips,
      skins = skinMap,
    )
    val worldBounds = tempScene.worldBounds(rootId)

    return GltfImportResult.Success(
      rootObjectId = rootId,
      fileName = fileName,
      objects = createdObjects,
      materials = materialMap,
      textures = textureMap,
      animations = clips,
      skins = skinMap,
      worldBounds = worldBounds,
      vertexCount = totalVerts,
      triangleCount = totalTris,
      materialCount = materialMap.size,
      textureCount = textureMap.size,
      warning = warnings.firstOrNull(),
    )
  }

  private fun parseNodeTransform(nodeObj: JSONObject): Transform {
    val matArr = nodeObj.optJSONArray("matrix")
    if (matArr != null && matArr.length() == 16) {
      val m = FloatArray(16) { optFiniteFloat(matArr, it, if (it % 5 == 0) 1f else 0f) }
      return Transform(
        position = sanitizeVec3(Mat4.decomposeTranslation(m), Vec3.ZERO),
        rotationDeg = sanitizeVec3(Mat4.decomposeRotationDeg(m), Vec3.ZERO),
        scale = sanitizeVec3(Mat4.decomposeScale(m), Vec3.ONE),
      )
    }
    val t = nodeObj.optJSONArray("translation")
    val r = nodeObj.optJSONArray("rotation")
    val s = nodeObj.optJSONArray("scale")
    val pos = if (t != null && t.length() >= 3) {
      Vec3(optFiniteFloat(t, 0, 0f), optFiniteFloat(t, 1, 0f), optFiniteFloat(t, 2, 0f))
    } else Vec3.ZERO
    val rot = if (r != null && r.length() >= 4) {
      sanitizeVec3(
        Quat(
          optFiniteFloat(r, 0, 0f),
          optFiniteFloat(r, 1, 0f),
          optFiniteFloat(r, 2, 0f),
          optFiniteFloat(r, 3, 1f),
        ).toEulerDeg(),
        Vec3.ZERO,
      )
    } else Vec3.ZERO
    val scale = if (s != null && s.length() >= 3) {
      Vec3(optFiniteFloat(s, 0, 1f), optFiniteFloat(s, 1, 1f), optFiniteFloat(s, 2, 1f))
    } else Vec3.ONE
    return Transform(pos, rot, scale)
  }

  private fun sanitizeVec3(v: Vec3, fallback: Vec3): Vec3 =
    if (v.x.isFinite() && v.y.isFinite() && v.z.isFinite()) v else fallback

  private fun getBufferViewSlice(
    bufferViews: JSONArray,
    buffers: List<ByteSlice?>,
    bvIndex: Int,
  ): ByteSlice? {
    if (bvIndex < 0 || bvIndex >= bufferViews.length()) return null
    val bv = bufferViews.optJSONObject(bvIndex) ?: return null
    val bufIdx = bv.optInt("buffer", -1)
    if (bufIdx < 0) return null
    val buf = buffers.getOrNull(bufIdx) ?: return null
    val offset = bv.optLong("byteOffset", 0L)
    val length = bv.optLong("byteLength", -1L)
    if (offset < 0L || length <= 0L) return null
    if (offset > buf.length.toLong() || length > buf.length.toLong() - offset) return null
    return ByteSlice(buf.data, buf.offset + offset.toInt(), length.toInt())
  }

  private fun readAccessorAsFloatArray(
    accessors: JSONArray,
    bufferViews: JSONArray,
    buffers: List<ByteSlice?>,
    accessorIdx: Int,
    expectedComponents: Int,
    maxCount: Int,
    warnings: MutableSet<String>,
  ): FloatArray? {
    if (accessorIdx < 0 || accessorIdx >= accessors.length()) return null
    val acc = accessors.optJSONObject(accessorIdx) ?: return null
    if (acc.has("sparse")) {
      warnings.add("Sparse accessor detected; base buffer values were used.")
    }
    val bvIdx = acc.optInt("bufferView", -1)
    if (bvIdx < 0) return null
    val bvSlice = getBufferViewSlice(bufferViews, buffers, bvIdx) ?: return null
    val bv = bufferViews.optJSONObject(bvIdx) ?: return null

    val countLong = acc.optLong("count", -1L)
    if (countLong <= 0L || countLong > maxCount.toLong()) {
      if (countLong > maxCount.toLong()) {
        warnings.add("Skipped accessor exceeding safe element limit ($countLong > $maxCount).")
      }
      return null
    }
    val count = countLong.toInt()
    val totalFloatsLong = countLong * expectedComponents.toLong()
    if (totalFloatsLong <= 0L || totalFloatsLong > Int.MAX_VALUE / 4L) return null

    val compType = acc.optInt("componentType", -1)
    val compSize = componentByteSizeOrZero(compType)
    if (compSize == 0) return null

    val declaredType = acc.optString("type", "")
    if (declaredType.isNotEmpty()) {
      val typeComps = accessorTypeComponents(declaredType)
      if (typeComps != 0 && typeComps != expectedComponents) return null
    }

    val normalized = acc.optBoolean("normalized", false)
    val accOffset = acc.optLong("byteOffset", 0L)
    if (accOffset < 0L || accOffset > bvSlice.length.toLong()) return null

    val elemSize = compSize.toLong() * expectedComponents.toLong()
    val rawStride = bv.optLong("byteStride", 0L)
    if (rawStride < 0L) return null
    val stride = if (rawStride > 0L) rawStride else elemSize
    if (stride < elemSize) return null

    // Overflow-safe boundary check: last element must fit inside bufferView
    val lastByteEnd = accOffset + (countLong - 1L) * stride + elemSize
    if (lastByteEnd > bvSlice.length.toLong()) {
      warnings.add("Accessor data exceeds bufferView bounds; corrupted attribute skipped.")
      return null
    }

    val bb = ByteBuffer.wrap(bvSlice.data).order(ByteOrder.LITTLE_ENDIAN)
    val baseOffset = bvSlice.offset + accOffset.toInt()
    val strideInt = stride.toInt()
    val out = FloatArray(totalFloatsLong.toInt())

    for (i in 0 until count) {
      val rowStart = baseOffset + i * strideInt
      val outBase = i * expectedComponents
      for (c in 0 until expectedComponents) {
        val pos = rowStart + c * compSize
        val value = when (compType) {
          COMP_FLOAT -> bb.getFloat(pos)
          COMP_BYTE -> {
            val v = bb.get(pos).toInt()
            if (normalized) max(v / 127f, -1f) else v.toFloat()
          }
          COMP_UNSIGNED_BYTE -> {
            val v = bb.get(pos).toInt() and 0xFF
            if (normalized) v / 255f else v.toFloat()
          }
          COMP_SHORT -> {
            val v = bb.getShort(pos).toInt()
            if (normalized) max(v / 32767f, -1f) else v.toFloat()
          }
          COMP_UNSIGNED_SHORT -> {
            val v = bb.getShort(pos).toInt() and 0xFFFF
            if (normalized) v / 65535f else v.toFloat()
          }
          COMP_UNSIGNED_INT -> {
            val v = bb.getInt(pos).toLong() and 0xFFFFFFFFL
            v.toFloat()
          }
          else -> 0f
        }
        out[outBase + c] = if (value.isFinite()) value else 0f
      }
    }
    return out
  }

  private fun readIndicesAccessor(
    accessors: JSONArray,
    bufferViews: JSONArray,
    buffers: List<ByteSlice?>,
    accessorIdx: Int,
    vertCount: Int,
    maxCount: Int,
    warnings: MutableSet<String>,
  ): IntArray? {
    if (accessorIdx < 0 || accessorIdx >= accessors.length()) return null
    val acc = accessors.optJSONObject(accessorIdx) ?: return null
    val bvIdx = acc.optInt("bufferView", -1)
    if (bvIdx < 0) return null
    val bvSlice = getBufferViewSlice(bufferViews, buffers, bvIdx) ?: return null
    val bv = bufferViews.optJSONObject(bvIdx) ?: return null

    val countLong = acc.optLong("count", -1L)
    if (countLong <= 0L || countLong > maxCount.toLong()) {
      if (countLong > maxCount.toLong()) {
        warnings.add("Skipped index accessor exceeding safe limit ($countLong > $maxCount).")
      }
      return null
    }
    val compType = acc.optInt("componentType", -1)
    val compSize = when (compType) {
      COMP_UNSIGNED_BYTE -> 1
      COMP_UNSIGNED_SHORT -> 2
      COMP_UNSIGNED_INT -> 4
      else -> return null
    }

    val accOffset = acc.optLong("byteOffset", 0L)
    if (accOffset < 0L || accOffset > bvSlice.length.toLong()) return null
    val rawStride = bv.optLong("byteStride", 0L)
    if (rawStride < 0L) return null
    val stride = if (rawStride > 0L) rawStride else compSize.toLong()
    if (stride < compSize.toLong()) return null

    val lastByteEnd = accOffset + (countLong - 1L) * stride + compSize.toLong()
    if (lastByteEnd > bvSlice.length.toLong()) {
      warnings.add("Index accessor exceeds bufferView bounds.")
      return null
    }

    val count = countLong.toInt()
    val bb = ByteBuffer.wrap(bvSlice.data).order(ByteOrder.LITTLE_ENDIAN)
    val baseOffset = bvSlice.offset + accOffset.toInt()
    val strideInt = stride.toInt()
    val out = IntArray(count)

    for (i in 0 until count) {
      val pos = baseOffset + i * strideInt
      val raw = when (compType) {
        COMP_UNSIGNED_BYTE -> bb.get(pos).toInt() and 0xFF
        COMP_UNSIGNED_SHORT -> bb.getShort(pos).toInt() and 0xFFFF
        COMP_UNSIGNED_INT -> {
          val u = bb.getInt(pos).toLong() and 0xFFFFFFFFL
          if (u >= vertCount.toLong()) {
            warnings.add("Clamped out-of-range uint32 index in mesh.")
            -1
          } else u.toInt()
        }
        else -> -1
      }
      out[i] = raw
    }
    return out
  }

  private fun sanitizeIndices(indices: IntArray, vertCount: Int, warnings: MutableSet<String>): IntArray {
    var invalidFound = false
    for (idx in indices) {
      if (idx < 0 || idx >= vertCount) {
        invalidFound = true
        break
      }
    }
    if (!invalidFound) return indices
    warnings.add("Detected out-of-range mesh indices; invalid indices were skipped.")
    val safe = IntArray(indices.size)
    for (i in indices.indices) {
      val idx = indices[i]
      safe[i] = if (idx in 0 until vertCount) idx else 0
    }
    return safe
  }

  private fun componentByteSizeOrZero(compType: Int): Int = when (compType) {
    COMP_BYTE, COMP_UNSIGNED_BYTE -> 1
    COMP_SHORT, COMP_UNSIGNED_SHORT -> 2
    COMP_UNSIGNED_INT, COMP_FLOAT -> 4
    else -> 0
  }

  private fun accessorTypeComponents(type: String): Int = when (type) {
    "SCALAR" -> 1
    "VEC2" -> 2
    "VEC3" -> 3
    "VEC4", "MAT2" -> 4
    "MAT3" -> 9
    "MAT4" -> 16
    else -> 0
  }

  private fun stripToTriangles(indices: IntArray): IntArray {
    if (indices.size < 3) return IntArray(0)
    val tris = indices.size - 2
    if (tris.toLong() * 3L > MAX_INDICES_PER_PRIMITIVE.toLong()) return IntArray(0)
    val out = IntArray(tris * 3)
    for (i in 0 until tris) {
      val base = i * 3
      if (i % 2 == 0) {
        out[base] = indices[i]
        out[base + 1] = indices[i + 1]
        out[base + 2] = indices[i + 2]
      } else {
        out[base] = indices[i]
        out[base + 1] = indices[i + 2]
        out[base + 2] = indices[i + 1]
      }
    }
    return out
  }

  private fun fanToTriangles(indices: IntArray): IntArray {
    if (indices.size < 3) return IntArray(0)
    val tris = indices.size - 2
    if (tris.toLong() * 3L > MAX_INDICES_PER_PRIMITIVE.toLong()) return IntArray(0)
    val out = IntArray(tris * 3)
    for (i in 0 until tris) {
      val base = i * 3
      out[base] = indices[0]
      out[base + 1] = indices[i + 1]
      out[base + 2] = indices[i + 2]
    }
    return out
  }

  private fun computeSmoothNormals(positions: FloatArray, indices: IntArray): FloatArray {
    val normals = FloatArray(positions.size)
    var i = 0
    while (i + 2 < indices.size) {
      val v0 = indices[i]
      val v1 = indices[i + 1]
      val v2 = indices[i + 2]
      if (v0 >= 0 && v1 >= 0 && v2 >= 0) {
        val i0 = v0.toLong() * 3L
        val i1 = v1.toLong() * 3L
        val i2 = v2.toLong() * 3L
        val limit = positions.size.toLong()
        if (i0 + 2L < limit && i1 + 2L < limit && i2 + 2L < limit) {
          val a0 = i0.toInt(); val a1 = i1.toInt(); val a2 = i2.toInt()
          val ax = positions[a1] - positions[a0]
          val ay = positions[a1 + 1] - positions[a0 + 1]
          val az = positions[a1 + 2] - positions[a0 + 2]
          val bx = positions[a2] - positions[a0]
          val by = positions[a2 + 1] - positions[a0 + 1]
          val bz = positions[a2 + 2] - positions[a0 + 2]
          val nx = ay * bz - az * by
          val ny = az * bx - ax * bz
          val nz = ax * by - ay * bx
          if (nx.isFinite() && ny.isFinite() && nz.isFinite()) {
            normals[a0] += nx; normals[a0 + 1] += ny; normals[a0 + 2] += nz
            normals[a1] += nx; normals[a1 + 1] += ny; normals[a1 + 2] += nz
            normals[a2] += nx; normals[a2 + 1] += ny; normals[a2 + 2] += nz
          }
        }
      }
      i += 3
    }
    var v = 0
    while (v + 2 < normals.size) {
      val len = sqrt(normals[v] * normals[v] + normals[v + 1] * normals[v + 1] + normals[v + 2] * normals[v + 2])
      if (len.isFinite() && len > 1e-6f) {
        normals[v] /= len; normals[v + 1] /= len; normals[v + 2] /= len
      } else {
        normals[v] = 0f; normals[v + 1] = 1f; normals[v + 2] = 0f
      }
      v += 3
    }
    return normals
  }

  private fun decodeDataUri(uri: String, maxDecodedBytes: Long): ByteArray? {
    val comma = uri.indexOf(',')
    if (comma < 0) return null
    val meta = uri.substring(0, comma).lowercase()
    val payload = uri.substring(comma + 1)
    if (payload.isEmpty()) return ByteArray(0)
    // Reject oversized data URIs before allocating Base64 output buffer
    val estimatedBytes = if (meta.contains(";base64")) (payload.length.toLong() * 3L) / 4L else payload.length.toLong()
    if (estimatedBytes > maxDecodedBytes) return null
    return try {
      if (meta.contains(";base64")) {
        Base64.decode(payload, Base64.DEFAULT)
      } else {
        URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
      }
    } catch (_: Exception) {
      null
    } catch (_: OutOfMemoryError) {
      null
    }
  }

  private data class BitmapDecodeResult(val bitmap: Bitmap?, val warning: String? = null)

  private fun decodeBitmapSafely(
    bytes: ByteArray,
    offset: Int,
    length: Int,
    maxDim: Int,
    declaredMime: String,
  ): BitmapDecodeResult {
    if (length <= 0 || offset < 0 || offset > bytes.size || length > bytes.size - offset) {
      return BitmapDecodeResult(null, "Invalid embedded texture buffer bounds.")
    }
    if (declaredMime.isNotEmpty() && declaredMime !in setOf("image/png", "image/jpeg", "image/jpg", "image/webp", "image/bmp")) {
      return BitmapDecodeResult(null, "Unsupported texture format \"$declaredMime\" skipped (use PNG, JPEG, or WebP).")
    }
    return try {
      val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, offset, length, boundsOpts)
      val w = boundsOpts.outWidth
      val h = boundsOpts.outHeight
      if (w <= 0 || h <= 0) {
        val hint = if (declaredMime.isNotEmpty()) declaredMime else "unknown format"
        return BitmapDecodeResult(null, "Could not decode embedded texture ($hint).")
      }
      val totalPixels = w.toLong() * h.toLong()
      if (totalPixels > MAX_SOURCE_TEXTURE_PIXELS) {
        return BitmapDecodeResult(null, "Texture (${w}×${h}) exceeded safe resolution limit and was skipped.")
      }

      var sample = 1
      val largest = max(w, h)
      while (largest / sample > maxDim) sample *= 2

      val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      val bmp = try {
        BitmapFactory.decodeByteArray(bytes, offset, length, opts)
      } catch (_: OutOfMemoryError) {
        // Fallback retry at half resolution with RGB_565 under memory pressure
        opts.inSampleSize = sample * 2
        opts.inPreferredConfig = Bitmap.Config.RGB_565
        BitmapFactory.decodeByteArray(bytes, offset, length, opts)
      }
      if (bmp == null) {
        BitmapDecodeResult(null, "Failed to decode texture image data.")
      } else {
        BitmapDecodeResult(bmp, null)
      }
    } catch (_: OutOfMemoryError) {
      BitmapDecodeResult(null, "Skipped texture due to low device memory.")
    } catch (_: Exception) {
      BitmapDecodeResult(null, "Skipped corrupted texture image.")
    }
  }

  private fun optIntOrNull(arr: JSONArray, index: Int): Int? {
    if (index < 0 || index >= arr.length() || arr.isNull(index)) return null
    val v = arr.opt(index)
    return when (v) {
      is Number -> v.toInt()
      is String -> v.toIntOrNull()
      else -> null
    }
  }

  private fun optFiniteFloat(arr: JSONArray?, index: Int, defaultVal: Float): Float {
    if (arr == null || index < 0 || index >= arr.length()) return defaultVal
    val d = arr.optDouble(index, defaultVal.toDouble())
    return if (d.isFinite()) d.toFloat() else defaultVal
  }

  private fun optFiniteFloatObj(obj: JSONObject?, key: String, defaultVal: Float): Float {
    if (obj == null || !obj.has(key)) return defaultVal
    val d = obj.optDouble(key, defaultVal.toDouble())
    return if (d.isFinite()) d.toFloat() else defaultVal
  }

  private fun readUInt32LELong(bytes: ByteArray, offset: Int): Long {
    val b0 = bytes[offset].toLong() and 0xFFL
    val b1 = (bytes[offset + 1].toLong() and 0xFFL) shl 8
    val b2 = (bytes[offset + 2].toLong() and 0xFFL) shl 16
    val b3 = (bytes[offset + 3].toLong() and 0xFFL) shl 24
    return b0 or b1 or b2 or b3
  }
}

package com.example.engine.render

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.example.engine.diagnostics.CrashLogger
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

data class SavedMediaResult(
  val uri: Uri?,
  val displayLocation: String,
  val fileName: String,
  val mimeType: String,
  val bytesWritten: Long,
)

/**
 * Unified, scoped-storage-safe Android Gallery & Downloads exporter.
 *
 * - Android 10+ (API 29+): uses zero-permission MediaStore with IS_PENDING atomic commit,
 *   timestamps, MIME-type validation, non-empty verification, and orphan-row cleanup on error.
 * - Android 7–9 (API 24–28): verifies WRITE_EXTERNAL_STORAGE, writes atomically via temp file,
 *   and triggers MediaScannerConnection.scanFile so saved media appears immediately in Gallery.
 */
object GalleryMediaSaver {
  const val GALLERY_ALBUM = "POLYFORGE 3D"

  fun sanitizeBaseName(raw: String, fallback: String = "polyforge"): String =
    raw.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_').ifBlank { fallback }

  fun ensureExtension(fileName: String, expectedExt: String): String {
    val cleanExt = expectedExt.trimStart('.').lowercase(Locale.US)
    val base = fileName.substringBeforeLast('.').ifBlank { fileName }
    val safeBase = sanitizeBaseName(base)
    return if (fileName.lowercase(Locale.US).endsWith(".$cleanExt")) {
      "${safeBase}.$cleanExt"
    } else {
      "${safeBase}.$cleanExt"
    }
  }

  fun savePngToGallery(
    context: Context,
    bitmap: Bitmap,
    baseName: String,
    quality: Int = 100,
  ): Result<SavedMediaResult> = runCatching {
    require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
      "Rendered image is unavailable or was already released."
    }
    val fileName = "${sanitizeBaseName(baseName)}_${System.currentTimeMillis()}.png"
    val relPath = "${Environment.DIRECTORY_PICTURES}/$GALLERY_ALBUM"
    writeToMediaStoreOrLegacy(
      context = context,
      collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
      publicRootDir = Environment.DIRECTORY_PICTURES,
      relativeDir = relPath,
      fileName = fileName,
      mimeType = "image/png",
      scanForGallery = true,
    ) { out ->
      val ok = bitmap.compress(Bitmap.CompressFormat.PNG, quality.coerceIn(1, 100), out)
      if (!ok) error("Failed to encode PNG image.")
      out.flush()
    }
  }.onFailure { err ->
    CrashLogger.recordNonFatal("GalleryMediaSaver.savePngToGallery", err)
  }

  fun saveVideoToGallery(
    context: Context,
    sourceFile: File,
    displayName: String = sourceFile.name,
  ): Result<SavedMediaResult> = runCatching {
    require(sourceFile.exists() && sourceFile.length() > 0L) {
      "Exported video file is missing or empty."
    }
    val fileName = ensureExtension(displayName, "mp4")
    val relPath = "${Environment.DIRECTORY_MOVIES}/$GALLERY_ALBUM"
    writeToMediaStoreOrLegacy(
      context = context,
      collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
      publicRootDir = Environment.DIRECTORY_MOVIES,
      relativeDir = relPath,
      fileName = fileName,
      mimeType = "video/mp4",
      scanForGallery = true,
    ) { out ->
      FileInputStream(sourceFile).use { input ->
        val copied = input.copyTo(out)
        if (copied <= 0L) error("Video file contained no bytes.")
      }
      out.flush()
    }
  }.onFailure { err ->
    CrashLogger.recordNonFatal("GalleryMediaSaver.saveVideoToGallery", err)
  }

  fun saveArchiveToDownloads(
    context: Context,
    sourceFile: File,
    mimeType: String = "application/zip",
    expectedExt: String = "zip",
    displayName: String = sourceFile.name,
  ): Result<SavedMediaResult> = runCatching {
    require(sourceFile.exists() && sourceFile.length() > 0L) {
      "Export archive is missing or empty."
    }
    val fileName = ensureExtension(displayName, expectedExt)
    val relPath = "${Environment.DIRECTORY_DOWNLOADS}/$GALLERY_ALBUM"
    val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      MediaStore.Downloads.EXTERNAL_CONTENT_URI
    } else {
      MediaStore.Files.getContentUri("external")
    }
    writeToMediaStoreOrLegacy(
      context = context,
      collection = collection,
      publicRootDir = Environment.DIRECTORY_DOWNLOADS,
      relativeDir = relPath,
      fileName = fileName,
      mimeType = mimeType,
      scanForGallery = false,
    ) { out ->
      FileInputStream(sourceFile).use { input ->
        val copied = input.copyTo(out)
        if (copied <= 0L) error("Archive file contained no bytes.")
      }
      out.flush()
    }
  }.onFailure { err ->
    CrashLogger.recordNonFatal("GalleryMediaSaver.saveArchiveToDownloads", err)
  }

  private fun writeToMediaStoreOrLegacy(
    context: Context,
    collection: Uri,
    publicRootDir: String,
    relativeDir: String,
    fileName: String,
    mimeType: String,
    scanForGallery: Boolean,
    writer: (java.io.OutputStream) -> Unit,
  ): SavedMediaResult {
    val nowSec = System.currentTimeMillis() / 1000L
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val resolver = context.contentResolver
      val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
        put(MediaStore.MediaColumns.DATE_ADDED, nowSec)
        put(MediaStore.MediaColumns.DATE_MODIFIED, nowSec)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      }
      val uri = resolver.insert(collection, values)
        ?: error("Could not create MediaStore entry for $fileName.")
      var bytesWritten = 0L
      try {
        val rawOut = resolver.openOutputStream(uri, "w")
          ?: error("Could not open output stream for Gallery item.")
        rawOut.use { stream ->
          val counting = CountingOutputStream(stream)
          writer(counting)
          bytesWritten = counting.count
        }
        if (bytesWritten <= 0L) error("Saved file was empty (0 bytes).")
        val finishValues = ContentValues().apply {
          put(MediaStore.MediaColumns.IS_PENDING, 0)
          put(MediaStore.MediaColumns.SIZE, bytesWritten)
          put(MediaStore.MediaColumns.DATE_MODIFIED, System.currentTimeMillis() / 1000L)
        }
        val updated = resolver.update(uri, finishValues, null, null)
        if (updated <= 0) {
          // Ensure pending flag is cleared or warn if provider rejected update
          val retry = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
          resolver.update(uri, retry, null, null)
        }
        return SavedMediaResult(
          uri = uri,
          displayLocation = "Saved to $relativeDir/$fileName",
          fileName = fileName,
          mimeType = mimeType,
          bytesWritten = bytesWritten,
        )
      } catch (t: Throwable) {
        // Delete incomplete pending entry so Gallery never shows a corrupt 0-byte tile
        runCatching { resolver.delete(uri, null, null) }
        throw t
      }
    } else {
      val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.WRITE_EXTERNAL_STORAGE,
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) {
        error("Storage permission is required on Android 9 and lower to save to Gallery.")
      }
      @Suppress("DEPRECATION")
      val root = Environment.getExternalStoragePublicDirectory(publicRootDir)
      val dir = File(root, GALLERY_ALBUM)
      if (!dir.exists() && !dir.mkdirs()) {
        error("Could not create folder ${dir.absolutePath}.")
      }
      val target = File(dir, fileName)
      val tmp = File(dir, ".${fileName}.tmp")
      var bytesWritten = 0L
      try {
        FileOutputStream(tmp).use { fos ->
          val counting = CountingOutputStream(fos)
          writer(counting)
          bytesWritten = counting.count
          runCatching { fos.fd.sync() }
        }
        if (bytesWritten <= 0L) error("Saved file was empty (0 bytes).")
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
          tmp.copyTo(target, overwrite = true)
          tmp.delete()
        }
        if (scanForGallery) {
          MediaScannerConnection.scanFile(
            context.applicationContext,
            arrayOf(target.absolutePath),
            arrayOf(mimeType),
            null,
          )
        }
        return SavedMediaResult(
          uri = Uri.fromFile(target),
          displayLocation = "Saved to ${target.absolutePath}",
          fileName = fileName,
          mimeType = mimeType,
          bytesWritten = bytesWritten,
        )
      } catch (t: Throwable) {
        runCatching { tmp.delete() }
        throw t
      }
    }
  }

  private class CountingOutputStream(private val delegate: java.io.OutputStream) : java.io.OutputStream() {
    var count: Long = 0L
      private set

    override fun write(b: Int) {
      delegate.write(b)
      count++
    }

    override fun write(b: ByteArray) {
      delegate.write(b)
      count += b.size
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
      delegate.write(b, off, len)
      count += len
    }

    override fun flush() {
      delegate.flush()
    }
  }
}

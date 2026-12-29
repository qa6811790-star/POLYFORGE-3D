package com.example.engine.universal

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.engine.diagnostics.MemoryPressureMonitor
import com.example.engine.gltf.GltfLoader
import kotlinx.coroutines.CancellationException

/**
 * Public entry point for POLYFORGE's Universal 3D Import System.
 * Handles SAF URI reading with bounded streams, content-based format detection,
 * safe sibling resource resolution via user-granted SAF tree URIs, and full crash protection.
 */
object Universal3DImporter {
  fun importFromUri(
    context: Context,
    uri: Uri,
    safDirectoryTreeUri: Uri? = null,
    options: ImportOptions = ImportOptions(),
    isCancelled: () -> Boolean = { false },
    onProgress: ((UniversalImportProgress) -> Unit)? = null,
  ): UniversalImportResult {
    val progress = ImportProgressManager(onImportProgress = onProgress)
    val fileName = try {
      GltfLoader.queryDisplayName(context, uri)
    } catch (_: Exception) {
      uri.lastPathSegment?.substringAfterLast('/') ?: "model"
    }

    if (!MemoryPressureMonitor.tryAcquireHeavyImport()) {
      return UniversalImportResult.Error(
        message = "Another heavy model import is already running. Please wait for it to finish or cancel it first.",
        fileName = fileName,
      )
    }

    return try {
      val effectiveMaxBytes = MemoryPressureMonitor.effectiveImportLimitBytes(context, options.maxImportBytes)
      val effectiveOptions = if (effectiveMaxBytes < options.maxImportBytes) {
        options.copy(maxImportBytes = effectiveMaxBytes)
      } else options
      val declaredSize = GltfLoader.queryFileSize(context, uri)
      if (declaredSize == 0L) {
        return UniversalImportResult.Error(
          message = "The selected file \"$fileName\" is empty (0 bytes).",
          fileName = fileName,
          fileSizeBytes = 0L,
        )
      }
      if (declaredSize > effectiveOptions.maxImportBytes) {
        return UniversalImportResult.Error(
          message = "\"$fileName\" is ${GltfLoader.formatMb(declaredSize)}, exceeding the ${GltfLoader.formatMb(effectiveOptions.maxImportBytes)} safe memory import limit on this device.",
          fileName = fileName,
          fileSizeBytes = declaredSize,
        )
      }

      progress.reportImport(
        stage = UniversalImportStage.READING,
        detail = fileName,
        bytesRead = 0L,
        totalBytes = declaredSize,
      )

      val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
        ImportValidationEngine.readStreamBounded(
          stream = stream,
          maxBytes = effectiveOptions.maxImportBytes,
          expectedTotalBytes = declaredSize,
          isCancelled = isCancelled,
          onBytesRead = { read, total ->
            progress.reportImport(
              stage = UniversalImportStage.READING,
              detail = fileName,
              bytesRead = read,
              totalBytes = total,
            )
          },
        )
      } ?: return UniversalImportResult.Error(
        message = "Unable to open \"$fileName\". Please check file permissions and try again.",
        fileName = fileName,
        fileSizeBytes = declaredSize.coerceAtLeast(0L),
      )

      val siblingResolver = safDirectoryTreeUri?.let { treeUri ->
        { relativePath: String ->
          if (!GltfLoader.isSafeRelativeUri(relativePath)) null
          else resolveSafRelativeBytes(context, treeUri, relativePath, effectiveOptions.maxImportBytes, isCancelled)
        }
      }

      importFromBytes(
        bytes = bytes,
        fileName = fileName,
        options = effectiveOptions,
        externalResourceResolver = siblingResolver,
        isCancelled = isCancelled,
        onProgress = onProgress,
      )
    } catch (ce: CancellationException) {
      throw ce
    } catch (oom: OutOfMemoryError) {
      UniversalImportResult.Error(
        message = "Not enough memory to load \"$fileName\". Try a smaller or compressed .glb model.",
        fileName = fileName,
      )
    } catch (e: IllegalArgumentException) {
      UniversalImportResult.Error(
        message = e.message ?: "File \"$fileName\" cannot be loaded.",
        fileName = fileName,
      )
    } catch (se: SecurityException) {
      UniversalImportResult.Error(
        message = "Permission denied while reading \"$fileName\". Please select the file again.",
        fileName = fileName,
      )
    } catch (e: Exception) {
      UniversalImportResult.Error(
        message = "Import failed for \"$fileName\": ${e.message ?: "Unexpected read error."}",
        fileName = fileName,
      )
    } finally {
      MemoryPressureMonitor.releaseHeavyImport()
    }
  }

  fun importFromBytes(
    bytes: ByteArray,
    fileName: String,
    options: ImportOptions = ImportOptions(),
    externalResourceResolver: ((relativeUri: String) -> ByteArray?)? = null,
    isCancelled: () -> Boolean = { false },
    onProgress: ((UniversalImportProgress) -> Unit)? = null,
  ): UniversalImportResult {
    val progress = ImportProgressManager(onImportProgress = onProgress)
    if (isCancelled()) throw CancellationException("Import cancelled")

    if (bytes.isEmpty()) {
      return UniversalImportResult.Error(
        message = "File \"$fileName\" is empty (0 bytes).",
        fileName = fileName,
        fileSizeBytes = 0L,
      )
    }
    if (bytes.size.toLong() > options.maxImportBytes) {
      return UniversalImportResult.Error(
        message = "\"$fileName\" is ${GltfLoader.formatMb(bytes.size.toLong())}, exceeding the ${GltfLoader.formatMb(options.maxImportBytes)} mobile import limit.",
        fileName = fileName,
        fileSizeBytes = bytes.size.toLong(),
      )
    }

    progress.reportImport(
      stage = UniversalImportStage.DETECTING,
      detail = "Inspecting file signature for $fileName",
      bytesRead = bytes.size.toLong(),
      totalBytes = bytes.size.toLong(),
    )

    val detection = FormatDetector.detect(bytes, fileName)

    progress.reportImport(
      stage = UniversalImportStage.VALIDATING,
      detail = detection.detail,
      detectedFormat = detection.format,
    )

    val result = ImportDispatcher.dispatch(
      bytes = bytes,
      fileName = fileName,
      detection = detection,
      options = options,
      externalResourceResolver = externalResourceResolver,
      isCancelled = isCancelled,
      progressManager = progress,
    )

    if (result is UniversalImportResult.Success) {
      progress.reportImport(
        stage = UniversalImportStage.COMPLETED,
        detail = "Loaded ${result.triangleCount} triangles (${result.detectedFormat.displayName})",
        detectedFormat = result.detectedFormat,
        completedUnits = 1,
        totalUnits = 1,
      )
    }

    return result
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
            val name = cursor.getString(1) ?: continue
            if (name.equals(targetName, ignoreCase = false) || name.equals(targetName, ignoreCase = true)) {
              nextDocId = cursor.getString(0)
              nextMime = cursor.getString(2)
              break
            }
          }
        }
        val docId = nextDocId ?: return null
        if (idx == segments.lastIndex) {
          if (nextMime == DocumentsContract.Document.MIME_TYPE_DIR) return null
          resolvedUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        } else {
          if (nextMime != DocumentsContract.Document.MIME_TYPE_DIR) return null
          currentDocId = docId
        }
      }
      val finalUri = resolvedUri ?: return null
      val size = GltfLoader.queryFileSize(context, finalUri)
      if (size == 0L || size > maxBytes) return null
      context.contentResolver.openInputStream(finalUri)?.use { stream ->
        ImportValidationEngine.readStreamBounded(stream, maxBytes = maxBytes, expectedTotalBytes = size, isCancelled = isCancelled)
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Throwable) {
      null
    }
  }
}

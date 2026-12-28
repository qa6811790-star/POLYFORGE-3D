package com.example.engine.universal

import android.content.Context
import android.net.Uri
import com.example.engine.scene.SceneData

/**
 * Public entry point for POLYFORGE's Universal 3D Export System.
 * Exports the current scene (or selected object subtree) into real, validated 3D formats
 * and streams bytes safely through Android Storage Access Framework (SAF).
 */
object Universal3DExporter {
  fun exportToBytes(
    scene: SceneData,
    baseName: String,
    format: ModelFormat,
    options: ExportOptions = ExportOptions(),
    onProgress: ((UniversalExportProgress) -> Unit)? = null,
  ): UniversalExportResult {
    val progress = ImportProgressManager(onExportProgress = onProgress)
    progress.reportExport(
      UniversalExportProgress(
        stage = UniversalExportStage.PREPARING,
        detail = "Collecting scene geometry for ${format.displayName}...",
        format = format,
      )
    )
    val result = ExportDispatcher.dispatch(scene, baseName, format, options, progress)
    if (result is UniversalExportResult.Success) {
      progress.reportExport(
        UniversalExportProgress(
          stage = UniversalExportStage.COMPLETED,
          detail = "Exported ${result.triangleCount} triangles (${result.fileName})",
          format = format,
          completedUnits = 1,
          totalUnits = 1,
        )
      )
    }
    return result
  }

  fun exportToUri(
    context: Context,
    uri: Uri,
    scene: SceneData,
    baseName: String,
    format: ModelFormat,
    options: ExportOptions = ExportOptions(),
    onProgress: ((UniversalExportProgress) -> Unit)? = null,
  ): UniversalExportResult {
    val progress = ImportProgressManager(onExportProgress = onProgress)
    val result = exportToBytes(scene, baseName, format, options, onProgress)
    if (result is UniversalExportResult.Error) return result

    val success = result as UniversalExportResult.Success
    progress.reportExport(
      UniversalExportProgress(
        stage = UniversalExportStage.WRITING,
        detail = "Saving ${success.fileName}...",
        format = format,
        completedUnits = 0,
        totalUnits = 1,
      )
    )

    return try {
      val stream = context.contentResolver.openOutputStream(uri, "wt")
        ?: return UniversalExportResult.Error(
          "Could not open destination file for writing. Please pick a writable folder.",
          format,
        )
      stream.use { out ->
        out.write(success.bytes)
        out.flush()
      }
      val extraWarnings = if (success.companionFiles.isNotEmpty()) {
        listOf(
          "Note: Companion file(s) (${success.companionFiles.keys.joinToString(", ")}) are not auto-saved via single-file SAF picker. Use .glb or .gltf for self-contained materials & textures."
        )
      } else {
        emptyList()
      }
      progress.reportExport(
        UniversalExportProgress(
          stage = UniversalExportStage.COMPLETED,
          detail = "Saved ${success.fileName}",
          format = format,
          completedUnits = 1,
          totalUnits = 1,
        )
      )
      success.copy(warnings = success.warnings + extraWarnings)
    } catch (se: SecurityException) {
      UniversalExportResult.Error("Write permission denied for the selected destination.", format)
    } catch (e: Exception) {
      UniversalExportResult.Error("Failed to write exported file: ${e.message ?: "I/O error"}", format)
    }
  }
}

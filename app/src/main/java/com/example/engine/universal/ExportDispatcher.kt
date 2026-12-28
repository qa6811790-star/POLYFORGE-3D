package com.example.engine.universal

import com.example.engine.scene.SceneData
import com.example.engine.universal.exporters.DaeExporter
import com.example.engine.universal.exporters.FbxAsciiExporter
import com.example.engine.universal.exporters.GltfExporter
import com.example.engine.universal.exporters.ObjExporter
import com.example.engine.universal.exporters.PlyExporter
import com.example.engine.universal.exporters.StlExporter
import com.example.engine.universal.exporters.ThreeMfExporter
import com.example.engine.universal.exporters.UsdaExporter
import com.example.engine.universal.exporters.X3dExporter

/**
 * Routes export requests strictly to real, tested exporter implementations.
 * Refuses to emit fake output for non-exportable formats.
 */
object ExportDispatcher {
  fun dispatch(
    scene: SceneData,
    baseName: String,
    format: ModelFormat,
    options: ExportOptions,
    progressManager: ImportProgressManager? = null,
  ): UniversalExportResult {
    if (!format.canExport) {
      val hint = format.externalConversionHint.takeIf { it.isNotBlank() }
      val msg = "${format.displayName} export is not supported natively." +
        if (hint != null) " $hint" else " Please export as GLB, GLTF, OBJ, STL, PLY, DAE, 3MF, X3D, USDA, or ASCII FBX."
      return UniversalExportResult.Error(msg, format)
    }

    val safeBase = baseName.trim().substringBeforeLast('.').ifBlank { "polyforge_scene" }
      .replace(Regex("[^A-Za-z0-9_.-]"), "_")

    progressManager?.reportExport(
      UniversalExportProgress(
        stage = UniversalExportStage.SERIALIZING,
        detail = "Encoding ${format.displayName}...",
        format = format,
      )
    )

    return try {
      when (format) {
        ModelFormat.GLB -> GltfExporter.export(scene, safeBase, binary = true, options = options)
        ModelFormat.GLTF -> GltfExporter.export(scene, safeBase, binary = false, options = options)
        ModelFormat.OBJ -> ObjExporter.export(scene, safeBase, options)
        ModelFormat.STL -> StlExporter.export(scene, safeBase, options)
        ModelFormat.PLY -> PlyExporter.export(scene, safeBase, options)
        ModelFormat.DAE -> DaeExporter.export(scene, safeBase, options)
        ModelFormat.THREE_MF -> ThreeMfExporter.export(scene, safeBase, options)
        ModelFormat.X3D -> X3dExporter.export(scene, safeBase, options)
        ModelFormat.USDA -> UsdaExporter.export(scene, safeBase, options)
        ModelFormat.FBX -> FbxAsciiExporter.export(scene, safeBase, options)
        else -> UniversalExportResult.Error("No exporter registered for ${format.displayName}.", format)
      }
    } catch (oom: OutOfMemoryError) {
      UniversalExportResult.Error(
        "Out of memory while exporting ${format.displayName}. Try exporting selected objects only or using binary .glb/.stl.",
        format,
      )
    } catch (e: Exception) {
      UniversalExportResult.Error(
        "Export failed for ${format.displayName}: ${e.message ?: "Unexpected error"}",
        format,
      )
    }
  }
}

package com.example.engine.universal

import com.example.engine.gltf.GltfImportResult
import com.example.engine.gltf.GltfImportStage
import com.example.engine.gltf.GltfLoader
import com.example.engine.universal.importers.DaeImporter
import com.example.engine.universal.importers.DxfImporter
import com.example.engine.universal.importers.FbxAsciiImporter
import com.example.engine.universal.importers.ObjImporter
import com.example.engine.universal.importers.OffImporter
import com.example.engine.universal.importers.PlyImporter
import com.example.engine.universal.importers.StlImporter
import com.example.engine.universal.importers.ThreeMfImporter
import com.example.engine.universal.importers.UsdaImporter
import com.example.engine.universal.importers.VoxImporter
import com.example.engine.universal.importers.X3dImporter
import kotlinx.coroutines.CancellationException

/**
 * Routes a validated, format-detected 3D payload to the real importer implementation
 * and converts intermediate representations into POLYFORGE's SceneData format.
 */
object ImportDispatcher {
  fun dispatch(
    bytes: ByteArray,
    fileName: String,
    detection: FormatDetectionResult,
    options: ImportOptions,
    externalResourceResolver: ((relativeUri: String) -> ByteArray?)? = null,
    isCancelled: () -> Boolean = { false },
    progressManager: ImportProgressManager? = null,
  ): UniversalImportResult {
    if (isCancelled()) throw CancellationException("Import cancelled")

    val format = detection.format
    if (!detection.isSupportedForImport) {
      val hint = buildUnsupportedMessage(fileName, detection)
      return UniversalImportResult.Error(
        message = hint,
        detectedFormat = format,
        fileName = fileName,
        fileSizeBytes = bytes.size.toLong(),
      )
    }

    progressManager?.reportImport(
      stage = UniversalImportStage.PARSING,
      detail = "Parsing ${format.displayName}...",
      detectedFormat = format,
    )

    // Preserve 100% of existing GLB/GLTF engine behavior including PBR textures, skins, and animations
    if (format == ModelFormat.GLB || format == ModelFormat.GLTF) {
      val res = GltfLoader.loadFromBytes(
        bytes = bytes,
        fileName = fileName,
        maxImportBytes = options.maxImportBytes,
        externalResourceResolver = externalResourceResolver,
        isCancelled = isCancelled,
        onProgress = { gp ->
          val stage = when (gp.stage) {
            GltfImportStage.READING -> UniversalImportStage.READING
            GltfImportStage.VALIDATING -> UniversalImportStage.VALIDATING
            GltfImportStage.PARSING_GEOMETRY -> UniversalImportStage.PARSING
            GltfImportStage.LOADING_MATERIALS -> UniversalImportStage.CONVERTING
            GltfImportStage.LOADING_TEXTURES -> UniversalImportStage.LOADING_TEXTURES
            GltfImportStage.BUILDING_SCENE -> UniversalImportStage.BUILDING_SCENE
            GltfImportStage.COMPLETED -> UniversalImportStage.COMPLETED
          }
          progressManager?.reportImport(
            stage = stage,
            detail = gp.detail,
            detectedFormat = format,
            bytesRead = gp.bytesRead,
            totalBytes = gp.totalBytes,
            completedUnits = gp.completedUnits,
            totalUnits = gp.totalUnits,
          )
        },
      )
      return when (res) {
        is GltfImportResult.Success -> {
          val warnings = if (!res.warning.isNullOrBlank()) listOf(res.warning) else emptyList()
          UniversalImportResult.Success(
            rootObjectId = res.rootObjectId,
            fileName = res.fileName,
            fileSizeBytes = bytes.size.toLong(),
            detectedFormat = format,
            detectionDetail = detection.detail,
            objects = res.objects,
            materials = res.materials,
            textures = res.textures,
            animations = res.animations,
            skins = res.skins,
            worldBounds = res.worldBounds,
            vertexCount = res.vertexCount,
            triangleCount = res.triangleCount,
            warnings = warnings,
          )
        }
        is GltfImportResult.Error -> UniversalImportResult.Error(
          message = res.message,
          detectedFormat = format,
          fileName = fileName,
          fileSizeBytes = bytes.size.toLong(),
        )
      }
    }

    val intermediate = try {
      when (format) {
        ModelFormat.OBJ -> ObjImporter.parse(bytes, options, externalResourceResolver, isCancelled)
        ModelFormat.STL -> StlImporter.parse(bytes, options, isCancelled)
        ModelFormat.PLY -> PlyImporter.parse(bytes, options, isCancelled)
        ModelFormat.OFF -> OffImporter.parse(bytes, options, isCancelled)
        ModelFormat.VOX -> VoxImporter.parse(bytes, options, isCancelled)
        ModelFormat.DXF -> DxfImporter.parse(bytes, options, isCancelled)
        ModelFormat.THREE_MF -> ThreeMfImporter.parse(bytes, options, isCancelled)
        ModelFormat.DAE -> DaeImporter.parse(bytes, options, isCancelled)
        ModelFormat.X3D -> X3dImporter.parse(bytes, options, isCancelled)
        ModelFormat.USDA -> UsdaImporter.parse(bytes, options, isCancelled)
        ModelFormat.FBX -> FbxAsciiImporter.parse(bytes, options, isCancelled)
        else -> return UniversalImportResult.Error(
          message = buildUnsupportedMessage(fileName, detection),
          detectedFormat = format,
          fileName = fileName,
          fileSizeBytes = bytes.size.toLong(),
        )
      }
    } catch (ce: CancellationException) {
      throw ce
    } catch (oom: OutOfMemoryError) {
      return UniversalImportResult.Error(
        message = "Out of memory while parsing ${format.displayName} \"$fileName\". Try reducing polygon count or using .glb.",
        detectedFormat = format,
        fileName = fileName,
        fileSizeBytes = bytes.size.toLong(),
      )
    } catch (e: Exception) {
      return UniversalImportResult.Error(
        message = "Failed to parse ${format.displayName} \"$fileName\": ${e.message ?: "Invalid or corrupted file structure."}",
        detectedFormat = format,
        fileName = fileName,
        fileSizeBytes = bytes.size.toLong(),
      )
    }

    if (isCancelled()) throw CancellationException("Import cancelled")

    progressManager?.reportImport(
      stage = UniversalImportStage.CONVERTING,
      detail = "Converting ${intermediate.meshes.size} mesh(es) into scene...",
      detectedFormat = format,
    )

    return ModelConversionEngine.convertToImportResult(
      intermediate = intermediate,
      fileName = fileName,
      fileSizeBytes = bytes.size.toLong(),
      detection = detection,
      options = options,
    )
  }

  private fun buildUnsupportedMessage(fileName: String, detection: FormatDetectionResult): String {
    val fmt = detection.format
    val base = if (fmt == ModelFormat.UNKNOWN) {
      "Unsupported file \"$fileName\". ${detection.detail}"
    } else {
      "${fmt.displayName} (\"$fileName\") cannot be imported natively on this device. ${detection.detail}"
    }
    val hint = fmt.externalConversionHint.takeIf { it.isNotBlank() }
    return if (hint != null) "$base\n\nRecommended: $hint" else base
  }
}

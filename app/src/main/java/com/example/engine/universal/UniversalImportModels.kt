package com.example.engine.universal

import com.example.engine.math.AABB
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.MaterialData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SkinData
import com.example.engine.scene.TextureAsset

data class FormatDetectionResult(
  val format: ModelFormat,
  val isBinaryVariant: Boolean = false,
  val confidence: String,
  val detail: String,
  val isSupportedForImport: Boolean,
)

data class ConversionWarning(
  val code: String,
  val message: String,
)

data class ImportOptions(
  val maxImportBytes: Long = 50L * 1024L * 1024L,
  val maxVerticesPerMesh: Int = 500_000,
  val maxTotalVertices: Int = 1_500_000,
  val maxTotalTriangles: Int = 1_500_000,
  val generateMissingNormals: Boolean = true,
  val centerOnOrigin: Boolean = false,
)

data class ExportOptions(
  val selectedObjectOnly: Boolean = false,
  val selectedObjectId: String? = null,
  val embedTextures: Boolean = true,
  val applyWorldTransforms: Boolean = false,
)

data class UniversalImportSummary(
  val fileName: String,
  val fileSizeBytes: Long,
  val detectedFormat: ModelFormat,
  val detectionDetail: String,
  val vertexCount: Int,
  val triangleCount: Int,
  val meshCount: Int,
  val materialCount: Int,
  val textureCount: Int,
  val cameraCount: Int,
  val lightCount: Int,
  val skinCount: Int,
  val animationCount: Int,
  val warnings: List<String>,
)

sealed class UniversalImportResult {
  data class Success(
    val rootObjectId: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val detectedFormat: ModelFormat,
    val detectionDetail: String,
    val objects: List<SceneObject>,
    val materials: Map<String, MaterialData>,
    val textures: Map<String, TextureAsset>,
    val animations: List<AnimationClip>,
    val skins: Map<String, SkinData>,
    val worldBounds: AABB,
    val vertexCount: Int,
    val triangleCount: Int,
    val warnings: List<String> = emptyList(),
  ) : UniversalImportResult() {
    fun toSummary(): UniversalImportSummary = UniversalImportSummary(
      fileName = fileName,
      fileSizeBytes = fileSizeBytes,
      detectedFormat = detectedFormat,
      detectionDetail = detectionDetail,
      vertexCount = vertexCount,
      triangleCount = triangleCount,
      meshCount = objects.count { it.primitives.isNotEmpty() },
      materialCount = materials.size,
      textureCount = textures.size,
      cameraCount = objects.count { it.cameraSettings != null },
      lightCount = objects.count { it.lightSettings != null },
      skinCount = skins.size,
      animationCount = animations.size,
      warnings = warnings,
    )
  }

  data class Error(
    val message: String,
    val detectedFormat: ModelFormat? = null,
    val fileName: String = "",
    val fileSizeBytes: Long = 0L,
    val warnings: List<String> = emptyList(),
  ) : UniversalImportResult()
}

sealed class UniversalExportResult {
  data class Success(
    val format: ModelFormat,
    val fileName: String,
    val bytes: ByteArray,
    val companionFiles: Map<String, ByteArray> = emptyMap(),
    val triangleCount: Int,
    val objectCount: Int,
    val warnings: List<String> = emptyList(),
  ) : UniversalExportResult()

  data class Error(
    val message: String,
    val format: ModelFormat,
  ) : UniversalExportResult()
}

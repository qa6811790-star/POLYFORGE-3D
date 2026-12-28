package com.example.engine.universal

enum class UniversalImportStage(val label: String) {
  READING("Reading file"),
  DETECTING("Detecting format"),
  VALIDATING("Validating structure"),
  PARSING("Parsing 3D data"),
  CONVERTING("Converting to scene"),
  LOADING_TEXTURES("Loading textures"),
  BUILDING_SCENE("Building scene"),
  COMPLETED("Import completed"),
}

data class UniversalImportProgress(
  val stage: UniversalImportStage,
  val detail: String = "",
  val detectedFormat: ModelFormat? = null,
  val bytesRead: Long = 0L,
  val totalBytes: Long = -1L,
  val completedUnits: Int = 0,
  val totalUnits: Int = 0,
) {
  /** Real 0..1 progress ONLY when a genuine denominator exists. Never fakes percentages. */
  val fraction: Float?
    get() = when {
      totalUnits > 0 -> (completedUnits.toFloat() / totalUnits.toFloat()).coerceIn(0f, 1f)
      totalBytes > 0L -> (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
      else -> null
    }
}

enum class UniversalExportStage(val label: String) {
  PREPARING("Preparing scene"),
  SERIALIZING("Serializing format"),
  EMBEDDING_TEXTURES("Embedding textures"),
  WRITING("Writing file"),
  COMPLETED("Export completed"),
}

data class UniversalExportProgress(
  val stage: UniversalExportStage,
  val detail: String = "",
  val format: ModelFormat? = null,
  val completedUnits: Int = 0,
  val totalUnits: Int = 0,
) {
  val fraction: Float?
    get() = if (totalUnits > 0) (completedUnits.toFloat() / totalUnits.toFloat()).coerceIn(0f, 1f) else null
}

class ImportProgressManager(
  private val onImportProgress: ((UniversalImportProgress) -> Unit)? = null,
  private val onExportProgress: ((UniversalExportProgress) -> Unit)? = null,
) {
  @Volatile
  var lastImportProgress: UniversalImportProgress? = null
    private set

  @Volatile
  var lastExportProgress: UniversalExportProgress? = null
    private set

  fun reportImport(progress: UniversalImportProgress) {
    lastImportProgress = progress
    onImportProgress?.invoke(progress)
  }

  fun reportImport(
    stage: UniversalImportStage,
    detail: String = "",
    detectedFormat: ModelFormat? = null,
    bytesRead: Long = 0L,
    totalBytes: Long = -1L,
    completedUnits: Int = 0,
    totalUnits: Int = 0,
  ) {
    reportImport(
      UniversalImportProgress(
        stage = stage,
        detail = detail,
        detectedFormat = detectedFormat,
        bytesRead = bytesRead,
        totalBytes = totalBytes,
        completedUnits = completedUnits,
        totalUnits = totalUnits,
      )
    )
  }

  fun reportExport(progress: UniversalExportProgress) {
    lastExportProgress = progress
    onExportProgress?.invoke(progress)
  }
}

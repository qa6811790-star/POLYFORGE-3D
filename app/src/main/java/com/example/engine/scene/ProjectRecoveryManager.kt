package com.example.engine.scene

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class AutoSaveInterval(val label: String, val intervalMs: Long) {
  OFF("Off", 0L),
  ONE_MIN("1m", 60_000L),
  TWO_MIN("2m", 120_000L),
  FIVE_MIN("5m", 300_000L),
  TEN_MIN("10m", 600_000L),
}

data class IntegrityReport(
  val valid: Boolean,
  val projectName: String,
  val objectCount: Int,
  val triangleCount: Int,
  val checksumMatched: Boolean,
  val message: String,
)

data class ProjectVersionMeta(
  val fileName: String,
  val projectName: String,
  val savedAt: Long,
  val sizeBytes: Long,
  val isAutoSave: Boolean,
  val objectCount: Int,
  val triangleCount: Int,
  val sha256Short: String,
)

data class RecoverySnapshotInfo(
  val fileName: String,
  val projectName: String,
  val savedAt: Long,
  val objectCount: Int,
  val triangleCount: Int,
  val wasUncleanExit: Boolean,
)

data class StorageUsageSummary(
  val projectsBytes: Long,
  val versionsBytes: Long,
  val recoveryBytes: Long,
  val versionCount: Int,
) {
  val totalBytes: Long get() = projectsBytes + versionsBytes + recoveryBytes
}

/**
 * Step 22 — Advanced Save, Auto-Save, Versioning, Integrity Verification & Crash Recovery.
 *
 * All writes use atomic safe-write semantics:
 *  1) Write envelope JSON to `<target>.tmp`
 *  2) Flush + fsync file descriptor
 *  3) Re-read & verify JSON structure + SHA-256 checksum
 *  4) Rename `<target>.tmp` over `<target>` so the previous valid file is never corrupted
 */
object ProjectRecoveryManager {
  private const val PROJECTS_DIR = "projects"
  private const val VERSIONS_DIR = "project_versions"
  private const val RECOVERY_DIR = "recovery"
  private const val AUTOSAVE_FILE = "autosave.polyforge.json"
  private const val SESSION_FLAG = "session_active.flag"
  private const val ENVELOPE_FORMAT = "polyforge_project_v2"
  private const val MAX_PROJECT_IMPORT_BYTES = 80L * 1024L * 1024L // 80 MB safety cap

  private fun projectsDir(context: Context): File = File(context.filesDir, PROJECTS_DIR).apply { mkdirs() }
  private fun versionsDir(context: Context): File = File(context.filesDir, VERSIONS_DIR).apply { mkdirs() }
  private fun recoveryDir(context: Context): File = File(context.filesDir, RECOVERY_DIR).apply { mkdirs() }
  private fun autosaveFile(context: Context): File = File(recoveryDir(context), AUTOSAVE_FILE)
  private fun sessionFlagFile(context: Context): File = File(recoveryDir(context), SESSION_FLAG)

  fun sha256Hex(content: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
    val sb = StringBuilder(digest.size * 2)
    for (b in digest) sb.append(String.format(Locale.US, "%02x", b))
    return sb.toString()
  }

  /**
   * Wraps SceneManager's lossless bundle JSON in an integrity-checked v2 envelope.
   */
  fun wrapBundleEnvelope(bundle: SceneProjectBundle, isAutoSave: Boolean): String {
    val payload = SceneManager.serializeBundle(bundle)
    val checksum = sha256Hex(payload)
    val objCount = bundle.scenes.sumOf { it.sceneData.objects.size }
    val triCount = bundle.scenes.sumOf { it.sceneData.totalTriangles() }
    return JSONObject().apply {
      put("format", ENVELOPE_FORMAT)
      put("projectName", bundle.projectName)
      put("savedAt", bundle.savedAt)
      put("isAutoSave", isAutoSave)
      put("objectCount", objCount)
      put("triangleCount", triCount)
      put("sha256", checksum)
      put("payload", payload)
    }.toString()
  }

  /**
   * Verifies integrity of either a v2 checksummed envelope or a legacy v1 SceneManager bundle JSON.
   */
  fun validateIntegrity(rawJson: String): IntegrityReport {
    return runCatching {
      val root = JSONObject(rawJson)
      if (root.optString("format") == ENVELOPE_FORMAT) {
        val expectedHash = root.getString("sha256")
        val payload = root.getString("payload")
        val actualHash = sha256Hex(payload)
        val matched = expectedHash.equals(actualHash, ignoreCase = true)
        val parsed = if (matched) SceneManager.deserializeBundle(payload) else null
        val objCount = parsed?.scenes?.sumOf { it.sceneData.objects.size } ?: root.optInt("objectCount", 0)
        val triCount = parsed?.scenes?.sumOf { it.sceneData.totalTriangles() } ?: root.optInt("triangleCount", 0)
        val name = root.optString("projectName", "Untitled")
        when {
          !matched -> IntegrityReport(false, name, objCount, triCount, false, "SHA-256 checksum mismatch (file corrupted or modified)")
          parsed == null -> IntegrityReport(false, name, objCount, triCount, true, "Payload scene schema could not be parsed")
          else -> IntegrityReport(true, name, objCount, triCount, true, "Verified intact ($objCount objects, $triCount tris)")
        }
      } else {
        // Legacy v1 bundle format support
        val parsed = SceneManager.deserializeBundle(rawJson)
          ?: return IntegrityReport(false, "Unknown", 0, 0, false, "Not a valid POLYFORGE project file")
        val objCount = parsed.scenes.sumOf { it.sceneData.objects.size }
        val triCount = parsed.scenes.sumOf { it.sceneData.totalTriangles() }
        IntegrityReport(true, parsed.projectName, objCount, triCount, true, "Legacy v1 project valid ($objCount objects, $triCount tris)")
      }
    }.getOrElse { err ->
      IntegrityReport(false, "Unknown", 0, 0, false, "Invalid JSON: ${err.message}")
    }
  }

  /**
   * Decodes either a v2 envelope (verifying SHA-256 first) or legacy v1 bundle.
   */
  fun unwrapBundle(rawJson: String): Result<SceneProjectBundle> = runCatching {
    val root = JSONObject(rawJson)
    if (root.optString("format") == ENVELOPE_FORMAT) {
      val expected = root.getString("sha256")
      val payload = root.getString("payload")
      val actual = sha256Hex(payload)
      require(expected.equals(actual, ignoreCase = true)) { "Integrity check failed: SHA-256 checksum mismatch" }
      SceneManager.deserializeBundle(payload) ?: error("Could not parse project payload")
    } else {
      SceneManager.deserializeBundle(rawJson) ?: error("Corrupt or unsupported project file")
    }
  }

  /**
   * Atomic write with fsync + read-back checksum verification before replacing target.
   */
  fun atomicWriteVerified(target: File, content: String): Result<File> = runCatching {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, "${target.name}.${UUID.randomUUID().toString().take(6)}.tmp")
    try {
      FileOutputStream(tmp).use { fos ->
        fos.write(content.toByteArray(Charsets.UTF_8))
        fos.flush()
        try {
          fos.fd.sync()
        } catch (_: Exception) {
          // Some virtualized/test filesystems don't support fsync; continue with read-back verify
        }
      }
      val readBack = tmp.readText(Charsets.UTF_8)
      val report = validateIntegrity(readBack)
      require(report.valid) { "Post-write verification failed: ${report.message}" }
      if (target.exists()) {
        if (!tmp.renameTo(target)) {
          // Cross-filesystem or locked fallback: copy verified bytes then remove tmp
          tmp.copyTo(target, overwrite = true)
          tmp.delete()
        }
      } else {
        if (!tmp.renameTo(target)) {
          tmp.copyTo(target, overwrite = true)
          tmp.delete()
        }
      }
      target
    } catch (e: Throwable) {
      tmp.delete()
      throw e
    }
  }

  private fun sanitizeName(name: String): String =
    name.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_').ifBlank { "project" }

  /**
   * Manual Save / Save As: writes primary project file atomically AND creates a version snapshot.
   */
  fun saveProjectWithBackup(context: Context, bundle: SceneProjectBundle, createVersion: Boolean = true): Result<File> = runCatching {
    val safeName = sanitizeName(bundle.projectName)
    val mainFile = File(projectsDir(context), "${safeName}.polyforge.json")
    val envelope = wrapBundleEnvelope(bundle, isAutoSave = false)
    atomicWriteVerified(mainFile, envelope).getOrThrow()
    if (createVersion) {
      val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(bundle.savedAt))
      val verFile = File(versionsDir(context), "${safeName}_${stamp}.ver.json")
      atomicWriteVerified(verFile, envelope).getOrThrow()
    }
    markSessionClean(context)
    mainFile
  }

  /**
   * Auto-save snapshot written atomically to recovery/autosave.polyforge.json.
   */
  fun writeAutoSave(context: Context, bundle: SceneProjectBundle, keepVersionCopy: Boolean = false): Result<File> = runCatching {
    val envelope = wrapBundleEnvelope(bundle, isAutoSave = true)
    val auto = autosaveFile(context)
    atomicWriteVerified(auto, envelope).getOrThrow()
    if (keepVersionCopy) {
      val safeName = sanitizeName(bundle.projectName)
      val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(bundle.savedAt))
      val verFile = File(versionsDir(context), "${safeName}_auto_${stamp}.ver.json")
      atomicWriteVerified(verFile, envelope).getOrThrow()
    }
    auto
  }

  /** Marks that the user currently has unsaved changes / an active dirty session. */
  fun markSessionDirty(context: Context) {
    runCatching {
      sessionFlagFile(context).writeText(System.currentTimeMillis().toString())
    }
  }

  /** Clears the dirty flag after clean save or discard. */
  fun markSessionClean(context: Context) {
    runCatching {
      if (sessionFlagFile(context).exists()) sessionFlagFile(context).delete()
    }
  }

  /** Checks if an unrecovered auto-save exists on startup. */
  fun checkRecoverySnapshot(context: Context): RecoverySnapshotInfo? {
    val auto = autosaveFile(context)
    if (!auto.exists() || auto.length() == 0L) return null
    val wasUnclean = sessionFlagFile(context).exists()
    if (!wasUnclean) return null
    return runCatching {
      require(auto.length() <= MAX_PROJECT_IMPORT_BYTES) { "Autosave exceeds safety limit" }
      val raw = auto.readText(Charsets.UTF_8)
      val report = validateIntegrity(raw)
      if (!report.valid) return null
      val root = JSONObject(raw)
      RecoverySnapshotInfo(
        fileName = auto.name,
        projectName = report.projectName,
        savedAt = root.optLong("savedAt", auto.lastModified()),
        objectCount = report.objectCount,
        triangleCount = report.triangleCount,
        wasUncleanExit = wasUnclean,
      )
    }.getOrNull()
  }

  fun restoreAutoSave(context: Context): Result<SceneProjectBundle> = runCatching {
    val auto = autosaveFile(context)
    require(auto.exists()) { "No auto-save snapshot found" }
    require(auto.length() <= MAX_PROJECT_IMPORT_BYTES) { "Auto-save snapshot exceeds 80 MB safety limit" }
    unwrapBundle(auto.readText(Charsets.UTF_8)).getOrThrow()
  }

  fun discardAutoSave(context: Context) {
    runCatching {
      autosaveFile(context).delete()
      markSessionClean(context)
    }
  }

  private fun readVersionMetadataSafely(file: File): ProjectVersionMeta? = runCatching {
    val len = file.length()
    if (len <= 0L) return@runCatching null
    if (len <= 2L * 1024L * 1024L) {
      val root = JSONObject(file.readText(Charsets.UTF_8))
      return@runCatching ProjectVersionMeta(
        fileName = file.name,
        projectName = root.optString("projectName", file.nameWithoutExtension),
        savedAt = root.optLong("savedAt", file.lastModified()),
        sizeBytes = len,
        isAutoSave = root.optBoolean("isAutoSave", false),
        objectCount = root.optInt("objectCount", 0),
        triangleCount = root.optInt("triangleCount", 0),
        sha256Short = root.optString("sha256", "").take(8),
      )
    }
    // For large snapshots, scan only the v2 envelope header prefix before "payload" to avoid OOM.
    val prefix = file.inputStream().use { ins ->
      val buf = ByteArray(4096)
      val n = ins.read(buf)
      if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
    }
    val payloadIdx = prefix.indexOf("\"payload\"")
    val headerJson = if (payloadIdx > 0) prefix.substring(0, payloadIdx).trimEnd().trimEnd(',') + "}" else prefix
    val root = runCatching { JSONObject(headerJson) }.getOrNull()
    ProjectVersionMeta(
      fileName = file.name,
      projectName = root?.optString("projectName", file.nameWithoutExtension) ?: file.nameWithoutExtension,
      savedAt = root?.optLong("savedAt", file.lastModified()) ?: file.lastModified(),
      sizeBytes = len,
      isAutoSave = root?.optBoolean("isAutoSave", false) ?: file.name.contains("_auto_"),
      objectCount = root?.optInt("objectCount", 0) ?: 0,
      triangleCount = root?.optInt("triangleCount", 0) ?: 0,
      sha256Short = root?.optString("sha256", "")?.take(8) ?: "",
    )
  }.getOrNull()

  fun listVersions(context: Context): List<ProjectVersionMeta> =
    versionsDir(context).listFiles { f -> f.name.endsWith(".ver.json") }
      ?.mapNotNull { file -> readVersionMetadataSafely(file) }
      ?.sortedByDescending { it.savedAt }
      ?: emptyList()

  fun restoreVersion(context: Context, fileName: String): Result<SceneProjectBundle> = runCatching {
    val dir = versionsDir(context).canonicalFile
    val target = File(dir, File(fileName).name).canonicalFile
    require(target.path.startsWith(dir.path + File.separator)) { "Invalid version path" }
    require(target.exists()) { "Version snapshot not found" }
    require(target.length() <= MAX_PROJECT_IMPORT_BYTES) { "Version snapshot exceeds 80 MB safety limit" }
    unwrapBundle(target.readText(Charsets.UTF_8)).getOrThrow()
  }

  fun verifyVersionFile(context: Context, fileName: String): IntegrityReport {
    val dir = versionsDir(context).canonicalFile
    val target = File(dir, File(fileName).name).canonicalFile
    if (!target.path.startsWith(dir.path + File.separator) || !target.exists()) {
      return IntegrityReport(false, fileName, 0, 0, false, "Version file missing")
    }
    if (target.length() > MAX_PROJECT_IMPORT_BYTES) {
      return IntegrityReport(false, fileName, 0, 0, false, "Version file exceeds 80 MB safety limit")
    }
    return try {
      validateIntegrity(target.readText(Charsets.UTF_8))
    } catch (_: OutOfMemoryError) {
      IntegrityReport(false, fileName, 0, 0, false, "Not enough memory to verify this snapshot")
    }
  }

  fun deleteVersion(context: Context, fileName: String): Boolean {
    val dir = versionsDir(context).canonicalFile
    val target = File(dir, File(fileName).name).canonicalFile
    if (!target.path.startsWith(dir.path + File.separator)) return false
    return target.delete()
  }

  fun pruneOldVersions(context: Context, keepLatest: Int = 5): Int {
    val all = listVersions(context)
    if (all.size <= keepLatest) return 0
    var deleted = 0
    all.drop(keepLatest).forEach { meta ->
      if (deleteVersion(context, meta.fileName)) deleted++
    }
    return deleted
  }

  fun computeStorageUsage(context: Context): StorageUsageSummary {
    fun dirSize(d: File): Long = d.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
    val vDir = versionsDir(context)
    val count = vDir.listFiles { f -> f.name.endsWith(".ver.json") }?.size ?: 0
    return StorageUsageSummary(
      projectsBytes = dirSize(projectsDir(context)),
      versionsBytes = dirSize(vDir),
      recoveryBytes = dirSize(recoveryDir(context)),
      versionCount = count,
    )
  }

  fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
  }

  /** Zero-permission SAF project export */
  fun exportProjectToUri(context: Context, uri: Uri, bundle: SceneProjectBundle): Result<Unit> = runCatching {
    val envelope = wrapBundleEnvelope(bundle, isAutoSave = false)
    val out = context.contentResolver.openOutputStream(uri) ?: error("Unable to open destination file")
    out.use {
      it.write(envelope.toByteArray(Charsets.UTF_8))
      it.flush()
    }
  }

  /** Zero-permission SAF project import with size cap & checksum verification */
  fun importProjectFromUri(context: Context, uri: Uri): Result<SceneProjectBundle> = runCatching {
    val declaredSize = com.example.engine.gltf.GltfLoader.queryFileSize(context, uri)
    require(declaredSize != 0L) { "Selected project file is empty" }
    require(declaredSize <= MAX_PROJECT_IMPORT_BYTES) { "Project file exceeds 80 MB safety limit" }
    val input = context.contentResolver.openInputStream(uri) ?: error("Unable to read selected file")
    val bytes = input.use { stream ->
      val out = java.io.ByteArrayOutputStream()
      val buf = ByteArray(16 * 1024)
      var total = 0L
      while (true) {
        val read = stream.read(buf)
        if (read < 0) break
        if (read == 0) continue
        total += read
        require(total <= MAX_PROJECT_IMPORT_BYTES) { "Project file exceeds 80 MB safety limit" }
        out.write(buf, 0, read)
      }
      out.toByteArray()
    }
    unwrapBundle(String(bytes, Charsets.UTF_8)).getOrThrow()
  }
}

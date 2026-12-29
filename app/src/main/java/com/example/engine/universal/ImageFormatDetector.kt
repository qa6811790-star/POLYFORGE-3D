package com.example.engine.universal

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

enum class FileKindClassification {
  IMAGE,
  MODEL_3D,
  EXECUTABLE_BLOCKED,
  UNSUPPORTED,
}

enum class SupportedImageFormat(
  val id: String,
  val displayName: String,
  val extensions: List<String>,
  val primaryExtension: String,
  val mimeTypes: List<String>,
) {
  JPEG("jpeg", "JPEG Image", listOf("jpg", "jpeg", "jpe"), "jpg", listOf("image/jpeg")),
  PNG("png", "PNG Image", listOf("png"), "png", listOf("image/png")),
  WEBP("webp", "WebP Image", listOf("webp"), "webp", listOf("image/webp")),
  BMP("bmp", "Bitmap Image", listOf("bmp", "dib"), "bmp", listOf("image/bmp", "image/x-ms-bmp")),
  GIF("gif", "GIF Image", listOf("gif"), "gif", listOf("image/gif")),
  TIFF("tiff", "TIFF Image", listOf("tif", "tiff"), "tiff", listOf("image/tiff"));

  companion object {
    val allExtensions: Set<String>
      get() = entries.flatMap { it.extensions }.toSet()

    val safMimeTypes: Array<String>
      get() = arrayOf(
        "image/jpeg",
        "image/png",
        "image/webp",
        "image/bmp",
        "image/x-ms-bmp",
        "image/gif",
        "image/tiff",
      )

    fun fromExtension(ext: String): SupportedImageFormat? {
      val clean = ext.trim().trimStart('.').lowercase()
      if (clean.isEmpty()) return null
      return entries.firstOrNull { clean in it.extensions }
    }
  }
}

data class UnifiedFileDetection(
  val classification: FileKindClassification,
  val fileName: String,
  val imageFormat: SupportedImageFormat? = null,
  val modelDetection: FormatDetectionResult? = null,
  val detail: String,
  val isSupported: Boolean,
)

/**
 * Signature-based file detector that routes images, 3D models, and explicitly blocks
 * executable binaries (APK, EXE, DLL, ELF, DEX, scripts) so they are never treated as assets.
 */
object ImageFormatDetector {
  private val BLOCKED_EXTENSIONS = setOf(
    "apk", "aab", "apks", "xapk", "dex", "jar", "so",
    "exe", "dll", "msi", "bat", "cmd", "ps1", "vbs", "sh", "com", "scr",
  )

  fun isBlockedExecutable(bytes: ByteArray, fileName: String): String? {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    if (ext in BLOCKED_EXTENSIONS) {
      return "Blocked unsafe executable/package file (.$ext). POLYFORGE never executes or imports binaries as 3D assets."
    }
    // Windows PE / DOS MZ executable
    if (bytes.size >= 2 && bytes[0] == 'M'.code.toByte() && bytes[1] == 'Z'.code.toByte()) {
      return "Blocked Windows executable (MZ/PE header). Executables cannot be imported as images or 3D assets."
    }
    // Linux / Android ELF native binary
    if (bytes.size >= 4 &&
      bytes[0] == 0x7F.toByte() &&
      bytes[1] == 'E'.code.toByte() &&
      bytes[2] == 'L'.code.toByte() &&
      bytes[3] == 'F'.code.toByte()
    ) {
      return "Blocked native ELF binary. Binaries cannot be imported as images or 3D assets."
    }
    // Dalvik DEX header ("dex\n")
    if (bytes.size >= 4 &&
      bytes[0] == 'd'.code.toByte() &&
      bytes[1] == 'e'.code.toByte() &&
      bytes[2] == 'x'.code.toByte() &&
      bytes[3] == 0x0A.toByte()
    ) {
      return "Blocked Android DEX bytecode file."
    }
    // APK/JAR ZIP archive check
    if (isZipHeader(bytes) && isApkOrJarZip(bytes)) {
      return "Blocked Android APK/JAR archive. Application packages cannot be imported as 3D assets."
    }
    return null
  }

  fun detectImageFormat(bytes: ByteArray, fileName: String): SupportedImageFormat? {
    if (bytes.isEmpty()) return null

    // JPEG: FF D8 FF
    if (bytes.size >= 3 &&
      bytes[0] == 0xFF.toByte() &&
      bytes[1] == 0xD8.toByte() &&
      bytes[2] == 0xFF.toByte()
    ) {
      return SupportedImageFormat.JPEG
    }

    // PNG: 89 50 4E 47 0D 0A 1A 0A
    if (bytes.size >= 8 &&
      bytes[0] == 0x89.toByte() &&
      bytes[1] == 0x50.toByte() &&
      bytes[2] == 0x4E.toByte() &&
      bytes[3] == 0x47.toByte() &&
      bytes[4] == 0x0D.toByte() &&
      bytes[5] == 0x0A.toByte() &&
      bytes[6] == 0x1A.toByte() &&
      bytes[7] == 0x0A.toByte()
    ) {
      return SupportedImageFormat.PNG
    }

    // WEBP: RIFF....WEBP
    if (bytes.size >= 12 &&
      bytes[0] == 'R'.code.toByte() &&
      bytes[1] == 'I'.code.toByte() &&
      bytes[2] == 'F'.code.toByte() &&
      bytes[3] == 'F'.code.toByte() &&
      bytes[8] == 'W'.code.toByte() &&
      bytes[9] == 'E'.code.toByte() &&
      bytes[10] == 'B'.code.toByte() &&
      bytes[11] == 'P'.code.toByte()
    ) {
      return SupportedImageFormat.WEBP
    }

    // GIF: GIF87a or GIF89a
    if (bytes.size >= 6 &&
      bytes[0] == 'G'.code.toByte() &&
      bytes[1] == 'I'.code.toByte() &&
      bytes[2] == 'F'.code.toByte() &&
      bytes[3] == '8'.code.toByte() &&
      (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
      bytes[5] == 'a'.code.toByte()
    ) {
      return SupportedImageFormat.GIF
    }

    // BMP: BM
    if (bytes.size >= 2 &&
      bytes[0] == 'B'.code.toByte() &&
      bytes[1] == 'M'.code.toByte()
    ) {
      return SupportedImageFormat.BMP
    }

    // TIFF: II*\0 (little-endian) or MM\0* (big-endian)
    if (bytes.size >= 4 &&
      ((bytes[0] == 'I'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 42.toByte() && bytes[3] == 0.toByte()) ||
        (bytes[0] == 'M'.code.toByte() && bytes[1] == 'M'.code.toByte() && bytes[2] == 0.toByte() && bytes[3] == 42.toByte()))
    ) {
      return SupportedImageFormat.TIFF
    }

    // No reliable fallback to extension for random garbage bytes
    return null
  }

  fun classifyFile(bytes: ByteArray, fileName: String): UnifiedFileDetection {
    if (bytes.isEmpty()) {
      return UnifiedFileDetection(
        classification = FileKindClassification.UNSUPPORTED,
        fileName = fileName,
        detail = "File \"$fileName\" is empty (0 bytes).",
        isSupported = false,
      )
    }

    val blockedReason = isBlockedExecutable(bytes, fileName)
    if (blockedReason != null) {
      return UnifiedFileDetection(
        classification = FileKindClassification.EXECUTABLE_BLOCKED,
        fileName = fileName,
        detail = blockedReason,
        isSupported = false,
      )
    }

    val imgFmt = detectImageFormat(bytes, fileName)
    if (imgFmt != null) {
      return UnifiedFileDetection(
        classification = FileKindClassification.IMAGE,
        fileName = fileName,
        imageFormat = imgFmt,
        detail = "Detected ${imgFmt.displayName} via binary signature.",
        isSupported = true,
      )
    }

    val modelDet = FormatDetector.detect(bytes, fileName)
    if (modelDet.format != ModelFormat.UNKNOWN) {
      return UnifiedFileDetection(
        classification = if (modelDet.isSupportedForImport) FileKindClassification.MODEL_3D else FileKindClassification.UNSUPPORTED,
        fileName = fileName,
        modelDetection = modelDet,
        detail = if (modelDet.isSupportedForImport) {
          modelDet.detail
        } else {
          buildString {
            append(modelDet.detail)
            val hint = modelDet.format.externalConversionHint
            if (hint.isNotBlank()) append(" ").append(hint)
          }
        },
        isSupported = modelDet.isSupportedForImport,
      )
    }

    val ext = fileName.substringAfterLast('.', "").lowercase()
    val extHint = if (SupportedImageFormat.fromExtension(ext) != null) {
      "File has an image extension (.$ext) but its header is corrupted or not a valid image."
    } else if (ext.isNotEmpty()) {
      "Unsupported file type (.$ext). Supported: JPG, PNG, WEBP, BMP, GIF, TIFF, GLB, GLTF, OBJ, STL, PLY, OFF, DAE, 3MF, X3D, USDA, ASCII FBX, VOX, ASCII DXF."
    } else {
      "Unrecognized file signature. Please select a valid image or supported 3D model."
    }

    return UnifiedFileDetection(
      classification = FileKindClassification.UNSUPPORTED,
      fileName = fileName,
      detail = extHint,
      isSupported = false,
    )
  }

  val unifiedSafMimeTypes: Array<String>
    get() = arrayOf(
      "image/*",
      "model/gltf-binary",
      "model/gltf+json",
      "model/obj",
      "model/stl",
      "model/3mf",
      "model/x3d+xml",
      "model/vnd.collada+xml",
      "application/xml",
      "text/xml",
      "text/plain",
      "application/zip",
      "application/octet-stream",
      "*/*",
    )

  private fun isZipHeader(bytes: ByteArray): Boolean =
    bytes.size >= 4 &&
      bytes[0] == 'P'.code.toByte() &&
      bytes[1] == 'K'.code.toByte() &&
      bytes[2] == 0x03.toByte() &&
      bytes[3] == 0x04.toByte()

  private fun isApkOrJarZip(bytes: ByteArray): Boolean {
    return try {
      ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
        var checked = 0
        while (checked++ < 64) {
          val entry = zis.nextEntry ?: break
          val n = entry.name.lowercase()
          if (n == "androidmanifest.xml" || n == "classes.dex" || n == "meta-inf/manifest.mf") {
            return true
          }
        }
        false
      }
    } catch (_: Exception) {
      false
    }
  }
}

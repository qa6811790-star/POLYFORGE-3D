package com.example.engine.universal

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import java.io.ByteArrayInputStream

/**
 * Detects real 3D file format via binary magic bytes and structural content signatures,
 * falling back to extension only when content is ambiguous.
 */
object FormatDetector {
  private const val GLB_MAGIC = 0x46546C67 // "glTF" little-endian
  private const val VOX_MAGIC = 0x20584F56 // "VOX " little-endian

  fun detect(bytes: ByteArray, fileName: String): FormatDetectionResult {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    val extFormat = ModelFormat.fromExtension(ext)

    if (bytes.isEmpty()) {
      return FormatDetectionResult(
        format = extFormat ?: ModelFormat.UNKNOWN,
        confidence = "empty",
        detail = "File is empty (0 bytes).",
        isSupportedForImport = false,
      )
    }

    // 0. Block executable/application packages immediately (never treat as 3D assets)
    ImageFormatDetector.isBlockedExecutable(bytes, fileName)?.let { blocked ->
      return FormatDetectionResult(
        format = ModelFormat.UNKNOWN,
        confidence = "blocked",
        detail = blocked,
        isSupportedForImport = false,
      )
    }

    // 1. Binary magic byte signatures (authoritative)
    if (bytes.size >= 4) {
      val magicLE = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
      if (magicLE == GLB_MAGIC) {
        return FormatDetectionResult(
          format = ModelFormat.GLB,
          isBinaryVariant = true,
          confidence = "signature",
          detail = "Matched binary glTF (GLB) magic header.",
          isSupportedForImport = true,
        )
      }
      if (magicLE == VOX_MAGIC) {
        return FormatDetectionResult(
          format = ModelFormat.VOX,
          isBinaryVariant = true,
          confidence = "signature",
          detail = "Matched MagicaVoxel VOX magic header.",
          isSupportedForImport = true,
        )
      }
    }

    // Proprietary Kaydara FBX Binary
    if (startsWithAscii(bytes, "Kaydara FBX Binary")) {
      return FormatDetectionResult(
        format = ModelFormat.FBX,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected proprietary Kaydara Binary FBX (only ASCII FBX 7.x is supported natively).",
        isSupportedForImport = false,
      )
    }

    // OpenUSD Crate Binary
    if (startsWithAscii(bytes, "PXR-USDC")) {
      return FormatDetectionResult(
        format = ModelFormat.USD_BINARY,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected OpenUSD binary Crate (PXR-USDC) header.",
        isSupportedForImport = false,
      )
    }

    // Alembic (Ogawa or HDF5)
    if (startsWithAscii(bytes, "Ogawa") ||
      (bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 'H'.code.toByte() &&
        bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte())
    ) {
      return FormatDetectionResult(
        format = ModelFormat.ABC,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected Alembic binary container.",
        isSupportedForImport = false,
      )
    }

    // Blender
    if (startsWithAscii(bytes, "BLENDER")) {
      return FormatDetectionResult(
        format = ModelFormat.BLEND,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected Blender native .blend header.",
        isSupportedForImport = false,
      )
    }

    // ASPRS LAS / LAZ
    if (startsWithAscii(bytes, "LASF")) {
      val isLaz = ext == "laz" || (bytes.size > 104 && (bytes[104].toInt() and 0x80) != 0)
      return FormatDetectionResult(
        format = if (isLaz) ModelFormat.LAZ else ModelFormat.LAS,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected ASPRS LASF point cloud header.",
        isSupportedForImport = false,
      )
    }

    // ASTM E57
    if (startsWithAscii(bytes, "ASTM-E57")) {
      return FormatDetectionResult(
        format = ModelFormat.E57,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected ASTM-E57 point cloud container.",
        isSupportedForImport = false,
      )
    }

    // AutoCAD DWG (AC10xx)
    if (bytes.size >= 6 && startsWithAscii(bytes, "AC10")) {
      return FormatDetectionResult(
        format = ModelFormat.DWG,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected AutoCAD binary DWG header.",
        isSupportedForImport = false,
      )
    }

    // OpenVDB binary magic (0x56444220)
    if (bytes.size >= 4 &&
      (bytes[0] == 0x20.toByte() && bytes[1] == 0x42.toByte() && bytes[2] == 0x44.toByte() && bytes[3] == 0x56.toByte())
    ) {
      return FormatDetectionResult(
        format = ModelFormat.VDB,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected OpenVDB sparse volume header.",
        isSupportedForImport = false,
      )
    }

    // Rhino 3DM
    if (startsWithAscii(bytes, "3D Geometry File Format")) {
      return FormatDetectionResult(
        format = ModelFormat.RHINO_3DM,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected Rhino OpenNURBS 3DM header.",
        isSupportedForImport = false,
      )
    }

    // Autodesk 3DS (main chunk 0x4D4D)
    if (bytes.size >= 6 && (bytes[0] == 0x4D.toByte() && bytes[1] == 0x4D.toByte()) && ext == "3ds") {
      return FormatDetectionResult(
        format = ModelFormat.THREE_DS,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Detected legacy Autodesk 3DS main chunk (0x4D4D).",
        isSupportedForImport = false,
      )
    }

    // ZIP container: check for 3MF package or USDZ
    if (bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() &&
      bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
    ) {
      val zipKind = inspectZipContainer(bytes)
      if (zipKind == ModelFormat.THREE_MF || ext == "3mf") {
        return FormatDetectionResult(
          format = ModelFormat.THREE_MF,
          isBinaryVariant = true,
          confidence = "container",
          detail = "Detected 3MF OPC/ZIP model package.",
          isSupportedForImport = true,
        )
      }
      if (zipKind == ModelFormat.USD_BINARY || ext == "usdz") {
        return FormatDetectionResult(
          format = ModelFormat.USD_BINARY,
          isBinaryVariant = true,
          confidence = "container",
          detail = "Detected USDZ archive container.",
          isSupportedForImport = false,
        )
      }
    }

    // Inspect leading text sample (skip UTF-8 BOM if present)
    val startIdx = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
    val sampleLen = minOf(bytes.size - startIdx, 4096)
    val sample = String(bytes, startIdx, sampleLen, Charsets.UTF_8)
    val trimmed = sample.trimStart()

    // Check Binary STL carefully (exact 80 + 4 + N*50 byte size match, even if header says "solid ")
    if (isBinaryStl(bytes)) {
      return FormatDetectionResult(
        format = ModelFormat.STL,
        isBinaryVariant = true,
        confidence = "signature",
        detail = "Matched binary STL header and triangle record length.",
        isSupportedForImport = true,
      )
    }

    // ASCII STL
    if (trimmed.startsWith("solid", ignoreCase = true) &&
      (sample.contains("facet", ignoreCase = true) || sample.contains("endsolid", ignoreCase = true) || ext == "stl")
    ) {
      return FormatDetectionResult(
        format = ModelFormat.STL,
        isBinaryVariant = false,
        confidence = "content",
        detail = "Matched ASCII STL solid/facet keywords.",
        isSupportedForImport = true,
      )
    }

    // glTF JSON
    if (trimmed.startsWith("{") && (sample.contains("\"asset\"") || ext == "gltf")) {
      return FormatDetectionResult(
        format = ModelFormat.GLTF,
        isBinaryVariant = false,
        confidence = "content",
        detail = "Matched glTF 2.0 JSON structure.",
        isSupportedForImport = true,
      )
    }

    // PLY (ASCII or binary with ASCII header)
    if (trimmed.startsWith("ply\n") || trimmed.startsWith("ply\r\n")) {
      val isBinary = sample.contains("format binary_", ignoreCase = true)
      return FormatDetectionResult(
        format = ModelFormat.PLY,
        isBinaryVariant = isBinary,
        confidence = "signature",
        detail = if (isBinary) "Matched binary PLY header." else "Matched ASCII PLY header.",
        isSupportedForImport = true,
      )
    }

    // OFF / COFF / NOFF / CNOFF
    val firstLine = trimmed.lineSequence().firstOrNull()?.trim() ?: ""
    if (firstLine in setOf("OFF", "COFF", "NOFF", "CNOFF", "STOFF") ||
      firstLine.startsWith("OFF ") || firstLine.startsWith("COFF ") || firstLine.startsWith("NOFF ")
    ) {
      return FormatDetectionResult(
        format = ModelFormat.OFF,
        isBinaryVariant = false,
        confidence = "signature",
        detail = "Matched ASCII OFF header ($firstLine).",
        isSupportedForImport = true,
      )
    }

    // OpenUSD ASCII
    if (trimmed.startsWith("#usda")) {
      return FormatDetectionResult(
        format = ModelFormat.USDA,
        isBinaryVariant = false,
        confidence = "signature",
        detail = "Matched OpenUSD ASCII (#usda) header.",
        isSupportedForImport = true,
      )
    }

    // ASCII FBX
    if (sample.contains("FBXHeaderExtension") || (trimmed.startsWith("; FBX") && sample.contains("Objects:"))) {
      return FormatDetectionResult(
        format = ModelFormat.FBX,
        isBinaryVariant = false,
        confidence = "content",
        detail = "Matched ASCII FBX 7.x text structure.",
        isSupportedForImport = true,
      )
    }

    // XML formats: COLLADA (.dae), X3D (.x3d)
    if (trimmed.startsWith("<")) {
      val lowerSample = sample.lowercase()
      if (lowerSample.contains("<collada") || ext == "dae") {
        return FormatDetectionResult(
          format = ModelFormat.DAE,
          isBinaryVariant = false,
          confidence = "content",
          detail = "Matched COLLADA XML root element.",
          isSupportedForImport = true,
        )
      }
      if (lowerSample.contains("<x3d") || ext == "x3d") {
        return FormatDetectionResult(
          format = ModelFormat.X3D,
          isBinaryVariant = false,
          confidence = "content",
          detail = "Matched X3D XML root element.",
          isSupportedForImport = true,
        )
      }
    }

    // CAD ASCII signatures
    if (trimmed.startsWith("ISO-10303-21")) {
      return FormatDetectionResult(
        format = ModelFormat.STEP,
        isBinaryVariant = false,
        confidence = "signature",
        detail = "Matched STEP ISO-10303-21 B-Rep header.",
        isSupportedForImport = false,
      )
    }
    if (isIgesHeader(sample)) {
      return FormatDetectionResult(
        format = ModelFormat.IGES,
        isBinaryVariant = false,
        confidence = "signature",
        detail = "Matched IGES column-73 'S' start section header.",
        isSupportedForImport = false,
      )
    }
    if (startsWithAscii(bytes, "CASCADE Topology")) {
      return FormatDetectionResult(
        format = ModelFormat.BREP,
        isBinaryVariant = false,
        confidence = "signature",
        detail = "Matched OpenCASCADE BREP header.",
        isSupportedForImport = false,
      )
    }
    if (ext == "sat" || sample.contains("End-of-ACIS-data")) {
      return FormatDetectionResult(
        format = ModelFormat.SAT,
        isBinaryVariant = false,
        confidence = "content",
        detail = "Matched ACIS SAT solid text.",
        isSupportedForImport = false,
      )
    }

    // AutoCAD ASCII DXF
    if (isAsciiDxf(sample, ext)) {
      val isBinaryDxf = startsWithAscii(bytes, "AutoCAD Binary DXF")
      return FormatDetectionResult(
        format = ModelFormat.DXF,
        isBinaryVariant = isBinaryDxf,
        confidence = if (isBinaryDxf) "signature" else "content",
        detail = if (isBinaryDxf) "Detected binary DXF (only ASCII DXF is supported natively)." else "Matched ASCII DXF group-code structure.",
        isSupportedForImport = !isBinaryDxf,
      )
    }

    // Wavefront OBJ content check (works even with wrong/missing extension!)
    if (looksLikeObj(sample, ext)) {
      return FormatDetectionResult(
        format = ModelFormat.OBJ,
        isBinaryVariant = false,
        confidence = if (ext == "obj") "extension+content" else "content",
        detail = "Matched Wavefront OBJ vertex/face directives.",
        isSupportedForImport = true,
      )
    }

    // Extension fallback for known formats
    if (extFormat != null) {
      return FormatDetectionResult(
        format = extFormat,
        isBinaryVariant = false,
        confidence = "extension",
        detail = "Matched by file extension .$ext (content signature could not be verified).",
        isSupportedForImport = extFormat.canImport,
      )
    }

    return FormatDetectionResult(
      format = ModelFormat.UNKNOWN,
      confidence = "none",
      detail = "Unrecognized file header and extension.",
      isSupportedForImport = false,
    )
  }

  private fun startsWithAscii(bytes: ByteArray, prefix: String): Boolean {
    if (bytes.size < prefix.length) return false
    for (i in prefix.indices) {
      if (bytes[i] != prefix[i].code.toByte()) return false
    }
    return true
  }

  private fun isBinaryStl(bytes: ByteArray): Boolean {
    if (bytes.size < 84) return false
    val triCount = ByteBuffer.wrap(bytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    val expectedLen = 84L + triCount * 50L
    return triCount in 1L..20_000_000L && expectedLen == bytes.size.toLong()
  }

  private fun isIgesHeader(sample: String): Boolean {
    val firstLine = sample.lineSequence().firstOrNull() ?: return false
    return firstLine.length >= 73 && firstLine[72] == 'S'
  }

  private fun isAsciiDxf(sample: String, ext: String): Boolean {
    val lines = sample.lineSequence().take(12).map { it.trim() }.toList()
    val hasHeaderSection = lines.size >= 4 && lines[0] == "0" && lines[1] == "SECTION" && lines[2] == "2"
    if (hasHeaderSection) return true
    if (ext == "dxf" && sample.contains("ENTITIES")) return true
    return false
  }

  private fun looksLikeObj(sample: String, ext: String): Boolean {
    var hasV = false
    var hasF = false
    var linesChecked = 0
    for (raw in sample.lineSequence()) {
      val line = raw.trim()
      if (line.isEmpty() || line.startsWith("#")) continue
      if (line.startsWith("v ") && line.split(Regex("\\s+")).size >= 4) hasV = true
      if (line.startsWith("f ") && line.split(Regex("\\s+")).size >= 4) hasF = true
      if (hasV && hasF) return true
      if (++linesChecked > 120) break
    }
    return ext == "obj" && hasV
  }

  private fun inspectZipContainer(bytes: ByteArray): ModelFormat? {
    return try {
      ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
        var checked = 0
        while (checked++ < 64) {
          val entry = zis.nextEntry ?: break
          val n = entry.name.lowercase()
          if (n.endsWith(".model") || n.contains("3dmodel.model")) return ModelFormat.THREE_MF
          if (n.endsWith(".usd") || n.endsWith(".usda") || n.endsWith(".usdc")) return ModelFormat.USD_BINARY
        }
        null
      }
    } catch (_: Exception) {
      null
    }
  }
}

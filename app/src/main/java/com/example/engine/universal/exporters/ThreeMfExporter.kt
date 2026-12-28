package com.example.engine.universal.exporters

import com.example.engine.scene.SceneData
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Real 3D Manufacturing Format (.3mf) OPC/ZIP exporter.
 * Writes [Content_Types].xml, _rels/.rels, and 3D/3dmodel.model with
 * base material colors, multi-object meshes, and build item 3x4 affine transforms.
 * Note: 3MF uses Z-up coordinates, so Y-up scene coordinates are converted cleanly.
 */
object ThreeMfExporter {
  fun export(scene: SceneData, baseName: String, options: ExportOptions): UniversalExportResult {
    val objects = ExportSceneHelper.collectExportObjects(scene, options)
      .filter { it.primitives.isNotEmpty() }
    if (objects.isEmpty()) {
      return UniversalExportResult.Error("No mesh objects available to export as 3MF.", ModelFormat.THREE_MF)
    }

    val matList = scene.materials.entries.toList()
    val matIndexMap = matList.mapIndexed { idx, (id, _) -> id to idx }.toMap()

    val resourcesSb = StringBuilder()
    if (matList.isNotEmpty()) {
      resourcesSb.append("    <basematerials id=\"1\">\n")
      for ((_, mat) in matList) {
        val r = ((mat.baseColor.getOrElse(0) { 0.8f }).coerceIn(0f, 1f) * 255f).toInt()
        val g = ((mat.baseColor.getOrElse(1) { 0.8f }).coerceIn(0f, 1f) * 255f).toInt()
        val b = ((mat.baseColor.getOrElse(2) { 0.8f }).coerceIn(0f, 1f) * 255f).toInt()
        val a = ((mat.baseColor.getOrElse(3) { 1f }).coerceIn(0f, 1f) * 255f).toInt()
        val hex = String.format(Locale.US, "#%02X%02X%02X%02X", r, g, b, a)
        resourcesSb.append("      <base name=\"${ExportSceneHelper.xmlEscape(mat.name)}\" displaycolor=\"$hex\"/>\n")
      }
      resourcesSb.append("    </basematerials>\n")
    }

    val buildSb = StringBuilder()
    var nextObjId = 2
    var totalTris = 0
    val warnings = ArrayList<String>()

    for (obj in objects) {
      val objId = nextObjId++
      val meshPos = ArrayList<Float>()
      val trianglesSb = StringBuilder()
      var baseVertex = 0

      for (prim in obj.primitives) {
        if (prim.positions.size < 9 || prim.indices.size < 3) continue
        val matIdx = (prim.materialId ?: obj.materialId)?.let { matIndexMap[it] }
        val pAttr = if (matIdx != null) " pid=\"1\" p1=\"$matIdx\"" else ""

        // Convert Y-up (POLYFORGE) to Z-up (3MF): (x, y, z) -> (x, -z, y)
        var i = 0
        while (i + 2 < prim.positions.size) {
          val x = prim.positions[i]
          val y = prim.positions[i + 1]
          val z = prim.positions[i + 2]
          meshPos.add(x)
          meshPos.add(-z)
          meshPos.add(y)
          i += 3
        }

        val vc = prim.vertexCount
        var t = 0
        while (t + 2 < prim.indices.size) {
          val a = prim.indices[t]
          val b = prim.indices[t + 1]
          val c = prim.indices[t + 2]
          if (a in 0 until vc && b in 0 until vc && c in 0 until vc && a != b && b != c && a != c) {
            trianglesSb.append("          <triangle v1=\"${baseVertex + a}\" v2=\"${baseVertex + b}\" v3=\"${baseVertex + c}\"$pAttr/>\n")
            totalTris++
          }
          t += 3
        }
        baseVertex += vc
      }

      if (baseVertex == 0 || trianglesSb.isEmpty()) continue

      resourcesSb.append("    <object id=\"$objId\" name=\"${ExportSceneHelper.xmlEscape(obj.name)}\" type=\"model\">\n")
      resourcesSb.append("      <mesh>\n")
      resourcesSb.append("        <vertices>\n")
      var vi = 0
      while (vi + 2 < meshPos.size) {
        resourcesSb.append("          <vertex x=\"${fmt(meshPos[vi])}\" y=\"${fmt(meshPos[vi + 1])}\" z=\"${fmt(meshPos[vi + 2])}\"/>\n")
        vi += 3
      }
      resourcesSb.append("        </vertices>\n")
      resourcesSb.append("        <triangles>\n")
      resourcesSb.append(trianglesSb)
      resourcesSb.append("        </triangles>\n")
      resourcesSb.append("      </mesh>\n")
      resourcesSb.append("    </object>\n")

      val m = scene.worldMatrix(obj.id)
      // Conjugate matrix by basis change C (Y-up -> Z-up): M_z = C * M_y * C^-1
      // C maps (x,y,z) -> (x,-z,y), C^-1 maps (x,y,z) -> (x,z,-y)
      val m00 = m[0]; val m01 = m[4]; val m02 = m[8]; val m03 = m[12]
      val m10 = m[1]; val m11 = m[5]; val m12 = m[9]; val m13 = m[13]
      val m20 = m[2]; val m21 = m[6]; val m22 = m[10]; val m23 = m[14]

      // 3MF transform is 12 numbers: m00 m10 m20 m01 m11 m21 m02 m12 m22 m03 m13 m23 (row-vector convention)
      val z00 = m00; val z01 = m02; val z02 = -m01; val z03 = m03
      val z10 = -m20; val z11 = -m22; val z12 = m21; val z13 = -m23
      val z20 = m10; val z21 = m12; val z22 = -m11; val z23 = m13

      val tf = "${fmt(z00)} ${fmt(z10)} ${fmt(z20)} ${fmt(z01)} ${fmt(z11)} ${fmt(z21)} ${fmt(z02)} ${fmt(z12)} ${fmt(z22)} ${fmt(z03)} ${fmt(z13)} ${fmt(z23)}"
      buildSb.append("    <item objectid=\"$objId\" transform=\"$tf\"/>\n")
    }

    if (totalTris == 0) {
      return UniversalExportResult.Error("No valid triangles found to export as 3MF.", ModelFormat.THREE_MF)
    }

    warnings.add(ModelFormat.THREE_MF.exportLimitation)

    val contentTypesXml = """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/>
</Types>"""

    val relsXml = """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Target="/3D/3dmodel.model" Id="rel0" Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/>
</Relationships>"""

    val modelXml = """<?xml version="1.0" encoding="UTF-8"?>
<model unit="meter" xml:lang="en-US" xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">
  <metadata name="Application">POLYFORGE Universal 3D Exporter</metadata>
  <metadata name="Title">${ExportSceneHelper.xmlEscape(baseName)}</metadata>
  <resources>
$resourcesSb  </resources>
  <build>
$buildSb  </build>
</model>"""

    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zos ->
      fun writeEntry(name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }
      writeEntry("[Content_Types].xml", contentTypesXml)
      writeEntry("_rels/.rels", relsXml)
      writeEntry("3D/3dmodel.model", modelXml)
    }

    return UniversalExportResult.Success(
      format = ModelFormat.THREE_MF,
      fileName = "${baseName}.3mf",
      bytes = baos.toByteArray(),
      triangleCount = totalTris,
      objectCount = objects.size,
      warnings = warnings,
    )
  }

  private fun fmt(v: Float): String = String.format(Locale.US, "%.5f", if (v.isFinite()) v else 0f)
}

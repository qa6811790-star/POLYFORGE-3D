package com.example.engine.universal.exporters

import com.example.engine.math.Quat
import com.example.engine.scene.SceneData
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import java.util.Locale
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.sqrt

/**
 * Real X3D 3.3 XML exporter preserving Transform hierarchy, IndexedFaceSet meshes,
 * normals, UV coordinates, and PBR-approximated Material appearances.
 */
object X3dExporter {
  fun export(scene: SceneData, baseName: String, options: ExportOptions): UniversalExportResult {
    val objects = ExportSceneHelper.collectExportObjects(scene, options)
    if (objects.isEmpty()) {
      return UniversalExportResult.Error("No objects available to export as X3D.", ModelFormat.X3D)
    }

    val objById = objects.associateBy { it.id }
    val childrenMap = objects.groupBy { if (it.parentId != null && it.parentId in objById) it.parentId else "__root__" }
    var totalTris = 0
    val sceneSb = StringBuilder()

    fun writeNode(objId: String, indent: String) {
      val obj = objById[objId] ?: return
      val t = obj.transform
      val safeDef = ExportSceneHelper.sanitizeName(obj.name)
      val q = Quat.fromEulerDeg(t.rotationDeg)
      val qw = q.w.coerceIn(-1f, 1f)
      val angle = (2.0 * acos(qw.toDouble())).toFloat()
      val s = sqrt((1f - qw * qw).coerceAtLeast(0f))
      val ax = if (s > 1e-5f) q.x / s else 0f
      val ay = if (s > 1e-5f) q.y / s else 1f
      val az = if (s > 1e-5f) q.z / s else 0f

      sceneSb.append("$indent<Transform DEF=\"$safeDef\" translation=\"${fmt(t.position.x)} ${fmt(t.position.y)} ${fmt(t.position.z)}\" rotation=\"${fmt(ax)} ${fmt(ay)} ${fmt(az)} ${fmt(angle)}\" scale=\"${fmt(t.scale.x)} ${fmt(t.scale.y)} ${fmt(t.scale.z)}\">\n")

      for (prim in obj.primitives) {
        if (prim.positions.size < 9 || prim.indices.size < 3) continue
        val mat = (prim.materialId ?: obj.materialId)?.let { scene.materials[it] }
        sceneSb.append("$indent  <Shape>\n")
        if (mat != null) {
          val dr = fmt(mat.baseColor.getOrElse(0) { 0.8f })
          val dg = fmt(mat.baseColor.getOrElse(1) { 0.8f })
          val db = fmt(mat.baseColor.getOrElse(2) { 0.8f })
          val er = fmt(mat.emissive.getOrElse(0) { 0f })
          val eg = fmt(mat.emissive.getOrElse(1) { 0f })
          val eb = fmt(mat.emissive.getOrElse(2) { 0f })
          val trans = fmt((1f - mat.baseColor.getOrElse(3) { 1f }).coerceIn(0f, 1f))
          val shin = fmt((1f - mat.roughness).coerceIn(0f, 1f))
          sceneSb.append("$indent    <Appearance><Material diffuseColor=\"$dr $dg $db\" emissiveColor=\"$er $eg $eb\" shininess=\"$shin\" transparency=\"$trans\"/></Appearance>\n")
        }

        val vc = prim.vertexCount
        val coordIdx = StringBuilder()
        var ti = 0
        while (ti + 2 < prim.indices.size) {
          val a = prim.indices[ti]
          val b = prim.indices[ti + 1]
          val c = prim.indices[ti + 2]
          if (a in 0 until vc && b in 0 until vc && c in 0 until vc && a != b && b != c && a != c) {
            coordIdx.append("$a $b $c -1 ")
            totalTris++
          }
          ti += 3
        }

        val hasNormals = prim.normals.size == prim.positions.size
        val hasUvs = prim.uvs != null && prim.uvs.size == vc * 2

        sceneSb.append("$indent    <IndexedFaceSet solid=\"false\" coordIndex=\"${coordIdx.toString().trim()}\">\n")
        val pts = buildString {
          var i = 0
          while (i + 2 < prim.positions.size) {
            if (isNotEmpty()) append(' ')
            append("${fmt(prim.positions[i])} ${fmt(prim.positions[i + 1])} ${fmt(prim.positions[i + 2])}")
            i += 3
          }
        }
        sceneSb.append("$indent      <Coordinate point=\"$pts\"/>\n")

        if (hasNormals) {
          val nrms = buildString {
            var i = 0
            while (i + 2 < prim.normals.size) {
              if (isNotEmpty()) append(' ')
              append("${fmt(prim.normals[i])} ${fmt(prim.normals[i + 1])} ${fmt(prim.normals[i + 2])}")
              i += 3
            }
          }
          sceneSb.append("$indent      <Normal vector=\"$nrms\"/>\n")
        }
        if (hasUvs) {
          val uvs = prim.uvs ?: FloatArray(0)
          val tc = buildString {
            var i = 0
            while (i + 1 < uvs.size) {
              if (isNotEmpty()) append(' ')
              append("${fmt(uvs[i])} ${fmt(1f - uvs[i + 1])}")
              i += 2
            }
          }
          sceneSb.append("$indent      <TextureCoordinate point=\"$tc\"/>\n")
        }
        sceneSb.append("$indent    </IndexedFaceSet>\n")
        sceneSb.append("$indent  </Shape>\n")
      }

      childrenMap[objId]?.forEach { writeNode(it.id, "$indent  ") }
      sceneSb.append("$indent</Transform>\n")
    }

    childrenMap["__root__"]?.forEach { writeNode(it.id, "    ") }

    val xml = """<?xml version="1.0" encoding="UTF-8"?>
<X3D profile="Interchange" version="3.3">
  <head>
    <meta name="generator" content="POLYFORGE Universal 3D Exporter"/>
    <meta name="title" content="${ExportSceneHelper.xmlEscape(baseName)}"/>
  </head>
  <Scene>
$sceneSb  </Scene>
</X3D>
"""
    return UniversalExportResult.Success(
      format = ModelFormat.X3D,
      fileName = "${baseName}.x3d",
      bytes = xml.toByteArray(Charsets.UTF_8),
      triangleCount = totalTris,
      objectCount = objects.size,
      warnings = listOf(ModelFormat.X3D.exportLimitation),
    )
  }

  private fun fmt(v: Float): String = String.format(Locale.US, "%.5f", if (v.isFinite()) v else 0f)
}

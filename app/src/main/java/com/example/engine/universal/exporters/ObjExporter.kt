package com.example.engine.universal.exporters

import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.SceneData
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import java.util.Locale

/**
 * Real Wavefront OBJ (+ companion .mtl text) exporter.
 */
object ObjExporter {
  fun export(scene: SceneData, baseName: String, options: ExportOptions): UniversalExportResult {
    val objects = ExportSceneHelper.collectExportObjects(scene, options)
    val meshObjs = objects.filter { it.primitives.isNotEmpty() }
    if (meshObjs.isEmpty()) {
      return UniversalExportResult.Error("No mesh geometry found to export as OBJ.", ModelFormat.OBJ)
    }

    val objSb = StringBuilder()
    val mtlSb = StringBuilder()
    val mtlFileName = "${baseName}.mtl"

    objSb.append("# Exported by POLYFORGE Universal 3D Exporter\n")
    if (scene.materials.isNotEmpty()) {
      objSb.append("mtllib $mtlFileName\n")
    }
    mtlSb.append("# POLYFORGE Material Library\n")
    val matNames = HashMap<String, String>()
    for ((id, mat) in scene.materials) {
      val safe = ExportSceneHelper.sanitizeName(mat.name)
      matNames[id] = safe
      mtlSb.append("\nnewmtl $safe\n")
      mtlSb.append(String.format(Locale.US, "Kd %.4f %.4f %.4f\n", mat.baseColor.getOrElse(0) { 0.8f }, mat.baseColor.getOrElse(1) { 0.8f }, mat.baseColor.getOrElse(2) { 0.8f }))
      mtlSb.append(String.format(Locale.US, "Ke %.4f %.4f %.4f\n", mat.emissive.getOrElse(0) { 0f }, mat.emissive.getOrElse(1) { 0f }, mat.emissive.getOrElse(2) { 0f }))
      mtlSb.append(String.format(Locale.US, "Pm %.4f\nPr %.4f\nd %.4f\n", mat.metallic, mat.roughness, mat.opacity))
    }

    val worldCache = mutableMapOf<String, FloatArray>()
    var vOffset = 1
    var vtOffset = 1
    var vnOffset = 1
    var totalTris = 0

    for (obj in meshObjs) {
      val world = scene.worldMatrix(obj.id, worldCache)
      objSb.append("\no ${ExportSceneHelper.sanitizeName(obj.name)}\n")
      for (prim in obj.primitives) {
        if (prim.positions.size < 9 || prim.indices.size < 3) continue
        val vCount = prim.vertexCount
        for (v in 0 until vCount) {
          val p = Mat4.transformPoint(world, Vec3(prim.positions[v * 3], prim.positions[v * 3 + 1], prim.positions[v * 3 + 2]))
          objSb.append(String.format(Locale.US, "v %.6f %.6f %.6f\n", p.x, p.y, p.z))
        }
        val hasUv = prim.uvs != null && prim.uvs.size == vCount * 2
        if (hasUv) {
          val uvs = prim.uvs!!
          for (v in 0 until vCount) {
            objSb.append(String.format(Locale.US, "vt %.6f %.6f\n", uvs[v * 2], 1f - uvs[v * 2 + 1]))
          }
        }
        val hasNorm = prim.normals.size == prim.positions.size
        if (hasNorm) {
          for (v in 0 until vCount) {
            val n = Mat4.transformDirection(world, Vec3(prim.normals[v * 3], prim.normals[v * 3 + 1], prim.normals[v * 3 + 2])).normalized()
            objSb.append(String.format(Locale.US, "vn %.6f %.6f %.6f\n", n.x, n.y, n.z))
          }
        }
        val matKey = prim.materialId ?: obj.materialId
        matKey?.let { matNames[it] }?.let { objSb.append("usemtl $it\n") }

        var t = 0
        while (t + 2 < prim.indices.size) {
          val i0 = prim.indices[t]; val i1 = prim.indices[t + 1]; val i2 = prim.indices[t + 2]
          if (i0 in 0 until vCount && i1 in 0 until vCount && i2 in 0 until vCount) {
            when {
              hasUv && hasNorm -> objSb.append("f ${vOffset + i0}/${vtOffset + i0}/${vnOffset + i0} ${vOffset + i1}/${vtOffset + i1}/${vnOffset + i1} ${vOffset + i2}/${vtOffset + i2}/${vnOffset + i2}\n")
              hasNorm -> objSb.append("f ${vOffset + i0}//${vnOffset + i0} ${vOffset + i1}//${vnOffset + i1} ${vOffset + i2}//${vnOffset + i2}\n")
              hasUv -> objSb.append("f ${vOffset + i0}/${vtOffset + i0} ${vOffset + i1}/${vtOffset + i1} ${vOffset + i2}/${vtOffset + i2}\n")
              else -> objSb.append("f ${vOffset + i0} ${vOffset + i1} ${vOffset + i2}\n")
            }
            totalTris++
          }
          t += 3
        }
        vOffset += vCount
        if (hasUv) vtOffset += vCount
        if (hasNorm) vnOffset += vCount
      }
    }

    val warnings = mutableListOf(ModelFormat.OBJ.exportLimitation)
    val companions = if (scene.materials.isNotEmpty()) mapOf(mtlFileName to mtlSb.toString().toByteArray(Charsets.UTF_8)) else emptyMap()
    return UniversalExportResult.Success(
      format = ModelFormat.OBJ,
      fileName = "${baseName}.obj",
      bytes = objSb.toString().toByteArray(Charsets.UTF_8),
      companionFiles = companions,
      triangleCount = totalTris,
      objectCount = meshObjs.size,
      warnings = warnings,
    )
  }
}

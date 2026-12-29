package com.example.engine.universal.exporters

import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.SceneData
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import java.util.Locale

/**
 * Real ASCII PLY 1.0 exporter with positions, normals, UVs, and material-derived vertex colors.
 */
object PlyExporter {
  fun export(scene: SceneData, baseName: String, options: ExportOptions): UniversalExportResult {
    val meshObjs = ExportSceneHelper.collectExportObjects(scene, options).filter { it.primitives.isNotEmpty() }
    val totalVerts = meshObjs.sumOf { o -> o.primitives.sumOf { it.vertexCount } }
    val totalTris = meshObjs.sumOf { o -> o.primitives.sumOf { it.triangleCount } }
    if (totalVerts < 3 || totalTris < 1) {
      return UniversalExportResult.Error("No mesh geometry available to export as PLY.", ModelFormat.PLY)
    }

    val bodyVerts = StringBuilder()
    val bodyFaces = StringBuilder()
    val worldCache = mutableMapOf<String, FloatArray>()
    var vBase = 0
    var writtenTris = 0

    for (obj in meshObjs) {
      val world = scene.worldMatrix(obj.id, worldCache)
      for (prim in obj.primitives) {
        val mat = (prim.materialId ?: obj.materialId)?.let { scene.materials[it] }
        val r = ((mat?.baseColor?.getOrElse(0) { 0.8f } ?: 0.8f) * 255f).toInt().coerceIn(0, 255)
        val g = ((mat?.baseColor?.getOrElse(1) { 0.8f } ?: 0.8f) * 255f).toInt().coerceIn(0, 255)
        val b = ((mat?.baseColor?.getOrElse(2) { 0.8f } ?: 0.8f) * 255f).toInt().coerceIn(0, 255)
        val vc = prim.vertexCount
        val hasNorm = prim.normals.size == prim.positions.size
        val uvArr = prim.uvs?.takeIf { it.size == vc * 2 }

        for (v in 0 until vc) {
          val p = Mat4.transformPoint(world, Vec3(prim.positions[v * 3], prim.positions[v * 3 + 1], prim.positions[v * 3 + 2]))
          val n = if (hasNorm) {
            Mat4.transformDirection(world, Vec3(prim.normals[v * 3], prim.normals[v * 3 + 1], prim.normals[v * 3 + 2])).normalized()
          } else Vec3.UP
          val u = if (uvArr != null) uvArr[v * 2] else 0f
          val vv = if (uvArr != null) 1f - uvArr[v * 2 + 1] else 0f
          bodyVerts.append(String.format(Locale.US, "%.6f %.6f %.6f %.6f %.6f %.6f %.5f %.5f %d %d %d\n", p.x, p.y, p.z, n.x, n.y, n.z, u, vv, r, g, b))
        }
        var t = 0
        while (t + 2 < prim.indices.size) {
          val i0 = prim.indices[t]; val i1 = prim.indices[t + 1]; val i2 = prim.indices[t + 2]
          if (i0 in 0 until vc && i1 in 0 until vc && i2 in 0 until vc) {
            bodyFaces.append("3 ${vBase + i0} ${vBase + i1} ${vBase + i2}\n")
            writtenTris++
          }
          t += 3
        }
        vBase += vc
      }
    }

    val header = buildString {
      append("ply\n")
      append("format ascii 1.0\n")
      append("comment Exported by POLYFORGE Universal 3D Exporter\n")
      append("element vertex $vBase\n")
      append("property float x\nproperty float y\nproperty float z\n")
      append("property float nx\nproperty float ny\nproperty float nz\n")
      append("property float s\nproperty float t\n")
      append("property uchar red\nproperty uchar green\nproperty uchar blue\n")
      append("element face $writtenTris\n")
      append("property list uchar int vertex_indices\n")
      append("end_header\n")
    }
    return UniversalExportResult.Success(
      format = ModelFormat.PLY,
      fileName = "${baseName}.ply",
      bytes = (header + bodyVerts + bodyFaces).toByteArray(Charsets.UTF_8),
      triangleCount = writtenTris,
      objectCount = meshObjs.size,
      warnings = listOf(ModelFormat.PLY.exportLimitation),
    )
  }
}

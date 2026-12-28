package com.example.engine.universal.exporters

import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.SceneData
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Real Binary STL exporter with world-space triangle baking and computed facet normals.
 */
object StlExporter {
  fun export(scene: SceneData, baseName: String, options: ExportOptions): UniversalExportResult {
    val meshObjs = ExportSceneHelper.collectExportObjects(scene, options).filter { it.primitives.isNotEmpty() }
    val totalTris = meshObjs.sumOf { o -> o.primitives.sumOf { it.triangleCount } }
    if (totalTris <= 0) {
      return UniversalExportResult.Error("No triangles available to export as STL.", ModelFormat.STL)
    }

    val buf = ByteBuffer.allocate(84 + totalTris * 50).order(ByteOrder.LITTLE_ENDIAN)
    val header = "POLYFORGE Binary STL".toByteArray(Charsets.US_ASCII)
    buf.put(header)
    repeat(80 - header.size) { buf.put(0) }
    buf.putInt(totalTris)

    val worldCache = mutableMapOf<String, FloatArray>()
    var writtenTris = 0
    for (obj in meshObjs) {
      val world = scene.worldMatrix(obj.id, worldCache)
      for (prim in obj.primitives) {
        val vc = prim.vertexCount
        var t = 0
        while (t + 2 < prim.indices.size && writtenTris < totalTris) {
          val i0 = prim.indices[t]; val i1 = prim.indices[t + 1]; val i2 = prim.indices[t + 2]
          if (i0 in 0 until vc && i1 in 0 until vc && i2 in 0 until vc) {
            val p0 = Mat4.transformPoint(world, Vec3(prim.positions[i0 * 3], prim.positions[i0 * 3 + 1], prim.positions[i0 * 3 + 2]))
            val p1 = Mat4.transformPoint(world, Vec3(prim.positions[i1 * 3], prim.positions[i1 * 3 + 1], prim.positions[i1 * 3 + 2]))
            val p2 = Mat4.transformPoint(world, Vec3(prim.positions[i2 * 3], prim.positions[i2 * 3 + 1], prim.positions[i2 * 3 + 2]))
            val n = (p1 - p0).cross(p2 - p0).normalized()
            buf.putFloat(n.x); buf.putFloat(n.y); buf.putFloat(n.z)
            buf.putFloat(p0.x); buf.putFloat(p0.y); buf.putFloat(p0.z)
            buf.putFloat(p1.x); buf.putFloat(p1.y); buf.putFloat(p1.z)
            buf.putFloat(p2.x); buf.putFloat(p2.y); buf.putFloat(p2.z)
            buf.putShort(0)
            writtenTris++
          }
          t += 3
        }
      }
    }

    val outBytes = buf.array().copyOf(84 + writtenTris * 50)
    return UniversalExportResult.Success(
      format = ModelFormat.STL,
      fileName = "${baseName}.stl",
      bytes = outBytes,
      triangleCount = writtenTris,
      objectCount = meshObjs.size,
      warnings = listOf(ModelFormat.STL.exportLimitation),
    )
  }
}

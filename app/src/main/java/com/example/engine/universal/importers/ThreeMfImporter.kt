package com.example.engine.universal.importers

import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.Transform
import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.IntermediateMaterial
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Real 3MF (3D Manufacturing Format OPC/ZIP) importer with zip-bomb bounds and XXE-safe XML.
 */
object ThreeMfImporter {
  private data class ModelObject(
    val id: String,
    val name: String,
    val positions: FloatArray,
    val indices: IntArray,
    val matKey: String?,
  )

  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    var modelXml: ByteArray? = null
    ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
      var count = 0
      while (count++ < ImportValidationEngine.MAX_ZIP_ENTRIES) {
        if (isCancelled()) throw CancellationException("Import cancelled")
        val entry = zis.nextEntry ?: break
        val lower = entry.name.lowercase()
        if (lower.endsWith(".model") || lower == "3d/3dmodel.model") {
          modelXml = ImportValidationEngine.readZipEntryBounded(zis, isCancelled = isCancelled)
          break
        }
      }
    }
    val xmlBytes = modelXml ?: return IntermediateScene(emptyList(), warnings = listOf("3MF archive does not contain a .model file."))

    val parser = ImportValidationEngine.createSafeXmlPullParser()
    parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

    val materials = LinkedHashMap<String, IntermediateMaterial>()
    val objects = LinkedHashMap<String, ModelObject>()
    val buildItems = ArrayList<Pair<String, Transform>>()

    var curBaseMatGroupId = ""
    var curBaseMatIdx = 0
    var curObjId = ""
    var curObjName = "Object"
    var curObjPid: String? = null
    var curObjPindex = 0
    val curPos = ArrayList<Float>()
    val curIdx = ArrayList<Int>()
    var curTriMat: String? = null

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      if (event == XmlPullParser.START_TAG) {
        when (parser.name.substringAfter(':')) {
          "basematerials" -> {
            curBaseMatGroupId = parser.getAttributeValue(null, "id") ?: "1"
            curBaseMatIdx = 0
          }
          "base" -> {
            val matName = parser.getAttributeValue(null, "name") ?: "Mat_${curBaseMatGroupId}_$curBaseMatIdx"
            val hex = parser.getAttributeValue(null, "displaycolor") ?: "#C4C8D0FF"
            val key = "$curBaseMatGroupId:$curBaseMatIdx"
            materials[key] = IntermediateMaterial(
              key = key,
              name = matName,
              baseColor = parseHexColor(hex),
              metallic = 0.1f,
              roughness = 0.5f,
            )
            curBaseMatIdx++
          }
          "object" -> {
            curObjId = parser.getAttributeValue(null, "id") ?: ""
            curObjName = parser.getAttributeValue(null, "name") ?: "Object_$curObjId"
            curObjPid = parser.getAttributeValue(null, "pid")
            curObjPindex = parser.getAttributeValue(null, "pindex")?.toIntOrNull() ?: 0
            curPos.clear()
            curIdx.clear()
            curTriMat = if (curObjPid != null) "$curObjPid:$curObjPindex" else null
          }
          "vertex" -> {
            if (curPos.size / 3 < options.maxVerticesPerMesh) {
              val x = ImportValidationEngine.parseFiniteFloat(parser.getAttributeValue(null, "x") ?: "0")
              val y = ImportValidationEngine.parseFiniteFloat(parser.getAttributeValue(null, "y") ?: "0")
              val z = ImportValidationEngine.parseFiniteFloat(parser.getAttributeValue(null, "z") ?: "0")
              // 3MF uses Z-up; convert to POLYFORGE Y-up
              curPos.add(x); curPos.add(z); curPos.add(-y)
            }
          }
          "triangle" -> {
            val v1 = parser.getAttributeValue(null, "v1")?.toIntOrNull() ?: -1
            val v2 = parser.getAttributeValue(null, "v2")?.toIntOrNull() ?: -1
            val v3 = parser.getAttributeValue(null, "v3")?.toIntOrNull() ?: -1
            if (v1 >= 0 && v2 >= 0 && v3 >= 0) {
              curIdx.add(v1); curIdx.add(v2); curIdx.add(v3)
            }
            val pid = parser.getAttributeValue(null, "pid")
            val p1 = parser.getAttributeValue(null, "p1")?.toIntOrNull()
            if (pid != null && p1 != null && curTriMat == null) curTriMat = "$pid:$p1"
          }
          "item" -> {
            val objId = parser.getAttributeValue(null, "objectid") ?: ""
            val trStr = parser.getAttributeValue(null, "transform")
            val tr = if (!trStr.isNullOrBlank()) parse3mfTransform(trStr) else Transform()
            if (objId.isNotEmpty()) buildItems.add(objId to tr)
          }
        }
      } else if (event == XmlPullParser.END_TAG && parser.name.substringAfter(':') == "object") {
        if (curObjId.isNotEmpty() && curPos.size >= 9 && curIdx.size >= 3) {
          objects[curObjId] = ModelObject(
            id = curObjId,
            name = curObjName,
            positions = curPos.toFloatArray(),
            indices = curIdx.toIntArray(),
            matKey = curTriMat?.takeIf { it in materials },
          )
        }
      }
      event = parser.next()
    }

    val meshes = ArrayList<IntermediateMesh>()
    if (buildItems.isNotEmpty()) {
      for ((oid, tr) in buildItems) {
        val obj = objects[oid] ?: continue
        meshes.add(
          IntermediateMesh(
            name = obj.name,
            positions = obj.positions,
            indices = obj.indices,
            materialKey = obj.matKey,
            transform = tr,
          )
        )
      }
    } else {
      for (obj in objects.values) {
        meshes.add(
          IntermediateMesh(
            name = obj.name,
            positions = obj.positions,
            indices = obj.indices,
            materialKey = obj.matKey,
          )
        )
      }
    }

    return IntermediateScene(
      meshes = meshes,
      materials = materials,
      warnings = listOf("3MF core format does not store UVs, textures, skeletons, or animations."),
    )
  }

  private fun parseHexColor(raw: String): FloatArray {
    val hex = raw.trim().removePrefix("#")
    return try {
      val r = hex.substring(0, 2).toInt(16) / 255f
      val g = hex.substring(2, 4).toInt(16) / 255f
      val b = hex.substring(4, 6).toInt(16) / 255f
      val a = if (hex.length >= 8) hex.substring(6, 8).toInt(16) / 255f else 1f
      floatArrayOf(r, g, b, a)
    } catch (_: Exception) {
      floatArrayOf(0.76f, 0.78f, 0.82f, 1f)
    }
  }

  private fun parse3mfTransform(raw: String): Transform {
    val m = ImportValidationEngine.parseFloatList(raw, 12)
    if (m.size < 12) return Transform()
    // 3MF 3x4 affine row-major -> translation mapped Z-up -> Y-up
    val mat = FloatArray(16).apply {
      this[0] = m[0]; this[1] = m[2]; this[2] = -m[1]; this[3] = 0f
      this[4] = m[6]; this[5] = m[8]; this[6] = -m[7]; this[7] = 0f
      this[8] = -m[3]; this[9] = -m[5]; this[10] = m[4]; this[11] = 0f
      this[12] = m[9]; this[13] = m[11]; this[14] = -m[10]; this[15] = 1f
    }
    return Transform(
      position = Mat4.decomposeTranslation(mat),
      rotationDeg = Mat4.decomposeRotationDeg(mat),
      scale = Mat4.decomposeScale(mat).let { Vec3(it.x.coerceAtLeast(1e-4f), it.y.coerceAtLeast(1e-4f), it.z.coerceAtLeast(1e-4f)) },
    )
  }
}

package com.example.engine.universal.exporters

import com.example.engine.scene.SceneData
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import java.util.Locale

/**
 * Real ASCII FBX 7.4 exporter preserving multi-object Geometry, normals, UVs,
 * Materials, Model transform hierarchy, and OO Connections.
 * Note: Binary FBX, skin weights, embedded textures, and animation curves are not emitted.
 */
object FbxAsciiExporter {
  fun export(scene: SceneData, baseName: String, options: ExportOptions): UniversalExportResult {
    val objects = ExportSceneHelper.collectExportObjects(scene, options)
    if (objects.isEmpty()) {
      return UniversalExportResult.Error("No objects available to export as ASCII FBX.", ModelFormat.FBX)
    }

    var nextId = 1000L
    val modelIds = HashMap<String, Long>()
    val matIds = HashMap<String, Long>()
    val geoEntries = ArrayList<Pair<Long, Long>>() // geoId -> modelId
    val matLinks = ArrayList<Pair<Long, Long>>() // matId -> modelId

    val objectsSb = StringBuilder()
    var totalTris = 0

    for ((id, mat) in scene.materials) {
      val mId = nextId++
      matIds[id] = mId
      val r = fmt(mat.baseColor.getOrElse(0) { 0.8f })
      val g = fmt(mat.baseColor.getOrElse(1) { 0.8f })
      val b = fmt(mat.baseColor.getOrElse(2) { 0.8f })
      val er = fmt(mat.emissive.getOrElse(0) { 0f })
      val eg = fmt(mat.emissive.getOrElse(1) { 0f })
      val eb = fmt(mat.emissive.getOrElse(2) { 0f })
      val shin = fmt(((1f - mat.roughness) * 100f).coerceIn(0f, 100f))
      val safeName = ExportSceneHelper.sanitizeName(mat.name)
      objectsSb.append(
        """
	Material: $mId, "Material::$safeName", "" {
		Version: 102
		ShadingModel: "phong"
		Properties70:  {
			P: "EmissiveColor", "Color", "", "A",$er,$eg,$eb
			P: "DiffuseColor", "Color", "", "A",$r,$g,$b
			P: "Shininess", "Number", "", "A",$shin
		}
	}
"""
      )
    }

    for (obj in objects) {
      val modelId = nextId++
      modelIds[obj.id] = modelId
      val safeName = ExportSceneHelper.sanitizeName(obj.name)
      val t = obj.transform
      val kind = if (obj.primitives.isNotEmpty()) "Mesh" else "Null"
      objectsSb.append(
        """
	Model: $modelId, "Model::$safeName", "$kind" {
		Version: 232
		Properties70:  {
			P: "Lcl Translation", "Lcl Translation", "", "A",${fmt(t.position.x)},${fmt(t.position.y)},${fmt(t.position.z)}
			P: "Lcl Rotation", "Lcl Rotation", "", "A",${fmt(t.rotationDeg.x)},${fmt(t.rotationDeg.y)},${fmt(t.rotationDeg.z)}
			P: "Lcl Scaling", "Lcl Scaling", "", "A",${fmt(t.scale.x)},${fmt(t.scale.y)},${fmt(t.scale.z)}
		}
	}
"""
      )

      if (obj.primitives.isNotEmpty()) {
        val allPos = ArrayList<Float>()
        val allNorm = ArrayList<Float>()
        val allUv = ArrayList<Float>()
        val polyIdx = ArrayList<Int>()
        var baseVert = 0
        var boundMatId: Long? = null

        for (prim in obj.primitives) {
          if (prim.positions.size < 9 || prim.indices.size < 3) continue
          if (boundMatId == null) {
            boundMatId = (prim.materialId ?: obj.materialId)?.let { matIds[it] }
          }
          val vc = prim.vertexCount
          prim.positions.forEach { allPos.add(it) }
          if (prim.normals.size == prim.positions.size) {
            prim.normals.forEach { allNorm.add(it) }
          } else {
            repeat(vc) { allNorm.add(0f); allNorm.add(1f); allNorm.add(0f) }
          }
          if (prim.uvs != null && prim.uvs.size == vc * 2) {
            for (k in prim.uvs.indices) allUv.add(if (k % 2 == 1) 1f - prim.uvs[k] else prim.uvs[k])
          } else {
            repeat(vc * 2) { allUv.add(0f) }
          }

          var ti = 0
          while (ti + 2 < prim.indices.size) {
            val a = prim.indices[ti]
            val b = prim.indices[ti + 1]
            val c = prim.indices[ti + 2]
            if (a in 0 until vc && b in 0 until vc && c in 0 until vc && a != b && b != c && a != c) {
              polyIdx.add(baseVert + a)
              polyIdx.add(baseVert + b)
              polyIdx.add(-(baseVert + c) - 1)
              totalTris++
            }
            ti += 3
          }
          baseVert += vc
        }

        if (polyIdx.isNotEmpty()) {
          val geoId = nextId++
          geoEntries.add(geoId to modelId)
          if (boundMatId != null) matLinks.add(boundMatId to modelId)

          val uvIndices = (0 until polyIdx.size).joinToString(",")
          objectsSb.append(
            """
	Geometry: $geoId, "Geometry::$safeName", "Mesh" {
		Vertices: *${allPos.size} {
			a: ${allPos.joinToString(",") { fmt(it) }}
		}
		PolygonVertexIndex: *${polyIdx.size} {
			a: ${polyIdx.joinToString(",")}
		}
		LayerElementNormal: 0 {
			Version: 101
			Name: ""
			MappingInformationType: "ByVertice"
			ReferenceInformationType: "Direct"
			Normals: *${allNorm.size} {
				a: ${allNorm.joinToString(",") { fmt(it) }}
			}
		}
		LayerElementUV: 0 {
			Version: 101
			Name: "UVMap"
			MappingInformationType: "ByVertice"
			ReferenceInformationType: "Direct"
			UV: *${allUv.size} {
				a: ${allUv.joinToString(",") { fmt(it) }}
			}
		}
		GeometryVersion: 124
	}
"""
          )
        }
      }
    }

    val connsSb = StringBuilder()
    val objById = objects.associateBy { it.id }
    for (obj in objects) {
      val mId = modelIds[obj.id] ?: continue
      val pId = obj.parentId?.takeIf { it in objById }?.let { modelIds[it] } ?: 0L
      connsSb.append("\tC: \"OO\",$mId,$pId\n")
    }
    for ((geoId, mId) in geoEntries) {
      connsSb.append("\tC: \"OO\",$geoId,$mId\n")
    }
    for ((matId, mId) in matLinks) {
      connsSb.append("\tC: \"OO\",$matId,$mId\n")
    }

    val doc = """; FBX 7.4.0 project file
; Exported by POLYFORGE Universal 3D Exporter
FBXHeaderExtension:  {
	FBXHeaderVersion: 1003
	FBXVersion: 7400
	Creator: "POLYFORGE Universal 3D Exporter"
}
Objects:  {
$objectsSb}
Connections:  {
$connsSb}
"""
    return UniversalExportResult.Success(
      format = ModelFormat.FBX,
      fileName = "${baseName}.fbx",
      bytes = doc.toByteArray(Charsets.UTF_8),
      triangleCount = totalTris,
      objectCount = objects.size,
      warnings = listOf(ModelFormat.FBX.exportLimitation),
    )
  }

  private fun fmt(v: Float): String = String.format(Locale.US, "%.5f", if (v.isFinite()) v else 0f)
}

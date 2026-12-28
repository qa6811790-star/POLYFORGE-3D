package com.example.engine.universal.importers

import com.example.engine.math.Vec3
import com.example.engine.scene.ObjectType
import com.example.engine.scene.Transform
import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.IntermediateMaterial
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateNode
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

/**
 * Real XXE-safe X3D (.x3d) XML importer supporting Transform hierarchy, Shape,
 * IndexedFaceSet / IndexedTriangleSet, Coordinate, Normal, TextureCoordinate, and Material.
 */
object X3dImporter {
  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    val parser = ImportValidationEngine.createSafeXmlPullParser()
    parser.setInput(ByteArrayInputStream(bytes), "UTF-8")

    val meshes = ArrayList<IntermediateMesh>()
    val materials = LinkedHashMap<String, IntermediateMaterial>()
    val extraNodes = ArrayList<IntermediateNode>()

    val nodeStack = ArrayList<String>()
    var counter = 0

    var inShape = false
    var curShapeName = "X3D_Mesh"
    var curShapeMatKey: String? = null
    var curPositions: FloatArray? = null
    var curNormals: FloatArray? = null
    var curUvs: FloatArray? = null
    var curIndices: IntArray? = null
    var curCoordIndex: IntArray? = null

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      when (event) {
        XmlPullParser.START_TAG -> {
          val tag = parser.name.substringAfter(':')
          when (tag) {
            "Transform", "Group" -> {
              val key = "x3d_node_${counter++}"
              val defName = parser.getAttributeValue(null, "DEF") ?: "${tag}_$counter"
              val trStr = parser.getAttributeValue(null, "translation")
              val scStr = parser.getAttributeValue(null, "scale")
              val trVec = if (!trStr.isNullOrBlank()) ImportValidationEngine.parseFloatList(trStr, 3) else floatArrayOf(0f, 0f, 0f)
              val scVec = if (!scStr.isNullOrBlank()) ImportValidationEngine.parseFloatList(scStr, 3) else floatArrayOf(1f, 1f, 1f)
              val tr = Transform(
                position = Vec3(trVec.getOrElse(0) { 0f }, trVec.getOrElse(1) { 0f }, trVec.getOrElse(2) { 0f }),
                scale = Vec3(scVec.getOrElse(0) { 1f }, scVec.getOrElse(1) { 1f }, scVec.getOrElse(2) { 1f }),
              )
              extraNodes.add(IntermediateNode(key, defName, ObjectType.EMPTY, nodeStack.lastOrNull(), tr))
              nodeStack.add(key)
            }
            "Shape" -> {
              inShape = true
              curShapeName = parser.getAttributeValue(null, "DEF") ?: "X3D_Shape_${counter++}"
              curShapeMatKey = null
              curPositions = null
              curNormals = null
              curUvs = null
              curIndices = null
              curCoordIndex = null
            }
            "Material" -> if (inShape) {
              val key = parser.getAttributeValue(null, "DEF") ?: "x3d_mat_${materials.size}"
              val diff = parser.getAttributeValue(null, "diffuseColor")?.let { ImportValidationEngine.parseFloatList(it, 3) }
              val em = parser.getAttributeValue(null, "emissiveColor")?.let { ImportValidationEngine.parseFloatList(it, 3) }
              val transp = ImportValidationEngine.parseFiniteFloat(parser.getAttributeValue(null, "transparency") ?: "0", 0f).coerceIn(0f, 1f)
              val shininess = ImportValidationEngine.parseFiniteFloat(parser.getAttributeValue(null, "shininess") ?: "0.2", 0.2f).coerceIn(0f, 1f)
              val base = floatArrayOf(
                diff?.getOrElse(0) { 0.76f } ?: 0.76f,
                diff?.getOrElse(1) { 0.78f } ?: 0.78f,
                diff?.getOrElse(2) { 0.82f } ?: 0.82f,
                (1f - transp).coerceIn(0f, 1f),
              )
              val emissive = floatArrayOf(
                em?.getOrElse(0) { 0f } ?: 0f,
                em?.getOrElse(1) { 0f } ?: 0f,
                em?.getOrElse(2) { 0f } ?: 0f,
              )
              materials[key] = IntermediateMaterial(key, key, base, 0.1f, (1f - shininess).coerceIn(0.08f, 1f), emissive)
              curShapeMatKey = key
            }
            "IndexedFaceSet" -> if (inShape) {
              val ci = parser.getAttributeValue(null, "coordIndex")
              if (!ci.isNullOrBlank()) curCoordIndex = ImportValidationEngine.parseIntList(ci)
            }
            "IndexedTriangleSet" -> if (inShape) {
              val ci = parser.getAttributeValue(null, "index")
              if (!ci.isNullOrBlank()) curIndices = ImportValidationEngine.parseIntList(ci)
            }
            "Coordinate" -> if (inShape) {
              val pt = parser.getAttributeValue(null, "point")
              if (!pt.isNullOrBlank()) curPositions = ImportValidationEngine.parseFloatList(pt, options.maxVerticesPerMesh * 3)
            }
            "Normal" -> if (inShape) {
              val vec = parser.getAttributeValue(null, "vector")
              if (!vec.isNullOrBlank()) curNormals = ImportValidationEngine.parseFloatList(vec, options.maxVerticesPerMesh * 3)
            }
            "TextureCoordinate" -> if (inShape) {
              val pt = parser.getAttributeValue(null, "point")
              if (!pt.isNullOrBlank()) {
                val raw = ImportValidationEngine.parseFloatList(pt, options.maxVerticesPerMesh * 2)
                for (i in 1 until raw.size step 2) raw[i] = 1f - raw[i]
                curUvs = raw
              }
            }
          }
        }
        XmlPullParser.END_TAG -> {
          val tag = parser.name.substringAfter(':')
          if (tag == "Transform" || tag == "Group") {
            if (nodeStack.isNotEmpty()) nodeStack.removeAt(nodeStack.size - 1)
          } else if (tag == "Shape" && inShape) {
            val pos = curPositions
            val idx = curIndices ?: curCoordIndex?.let { fanTriangulateCoordIndex(it) }
            if (pos != null && pos.size >= 9 && idx != null && idx.size >= 3) {
              meshes.add(
                IntermediateMesh(
                  name = curShapeName,
                  positions = pos,
                  normals = curNormals?.takeIf { it.size == pos.size },
                  uvs = curUvs?.takeIf { it.size == (pos.size / 3) * 2 },
                  indices = idx,
                  materialKey = curShapeMatKey,
                  parentKey = nodeStack.lastOrNull(),
                )
              )
            }
            inShape = false
          }
        }
      }
      event = parser.next()
    }

    return IntermediateScene(
      meshes = meshes,
      materials = materials,
      extraNodes = extraNodes,
      warnings = listOf("X3D importer preserves geometry, normals, UVs, materials, and Transform hierarchy."),
    )
  }

  private fun fanTriangulateCoordIndex(coordIndex: IntArray): IntArray {
    val out = ArrayList<Int>(coordIndex.size)
    val poly = ArrayList<Int>(8)
    for (v in coordIndex) {
      if (v < 0) {
        if (poly.size >= 3) {
          val v0 = poly[0]
          for (k in 1 until poly.size - 1) {
            out.add(v0); out.add(poly[k]); out.add(poly[k + 1])
          }
        }
        poly.clear()
      } else {
        poly.add(v)
      }
    }
    if (poly.size >= 3) {
      val v0 = poly[0]
      for (k in 1 until poly.size - 1) {
        out.add(v0); out.add(poly[k]); out.add(poly[k + 1])
      }
    }
    return out.toIntArray()
  }
}

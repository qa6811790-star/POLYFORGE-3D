package com.example.engine.universal.exporters

import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import java.util.Locale

/**
 * Real OpenUSD ASCII (.usda) exporter writing #usda 1.0 stage with Y-up axis,
 * Xform hierarchy, Mesh geometry, UsdPreviewSurface Materials, and Cameras.
 */
object UsdaExporter {
  fun export(scene: SceneData, baseName: String, options: ExportOptions): UniversalExportResult {
    val objects = ExportSceneHelper.collectExportObjects(scene, options)
    if (objects.isEmpty()) {
      return UniversalExportResult.Error("No objects available to export as USDA.", ModelFormat.USDA)
    }

    val sb = StringBuilder()
    sb.append(
      """#usda 1.0
(
    defaultPrim = "Scene"
    metersPerUnit = 1
    upAxis = "Y"
    doc = "Exported from POLYFORGE Universal 3D Exporter"
)

def Xform "Scene"
{
"""
    )

    val matPrimMap = HashMap<String, String>()
    if (scene.materials.isNotEmpty()) {
      sb.append("    def Scope \"Looks\"\n    {\n")
      val usedMatNames = HashSet<String>()
      for ((id, mat) in scene.materials) {
        val base = uniquePrimName(mat.name, usedMatNames)
        matPrimMap[id] = "/Scene/Looks/$base"
        val dr = fmt(mat.baseColor.getOrElse(0) { 0.8f })
        val dg = fmt(mat.baseColor.getOrElse(1) { 0.8f })
        val db = fmt(mat.baseColor.getOrElse(2) { 0.8f })
        val op = fmt(mat.baseColor.getOrElse(3) { 1f })
        val er = fmt(mat.emissive.getOrElse(0) { 0f })
        val eg = fmt(mat.emissive.getOrElse(1) { 0f })
        val eb = fmt(mat.emissive.getOrElse(2) { 0f })
        val met = fmt(mat.metallic.coerceIn(0f, 1f))
        val rgh = fmt(mat.roughness.coerceIn(0f, 1f))
        sb.append(
          """        def Material "$base"
        {
            token outputs:surface.connect = </Scene/Looks/$base/PreviewSurface.outputs:surface>
            def Shader "PreviewSurface"
            {
                uniform token info:id = "UsdPreviewSurface"
                color3f inputs:diffuseColor = ($dr, $dg, $db)
                color3f inputs:emissiveColor = ($er, $eg, $eb)
                float inputs:metallic = $met
                float inputs:roughness = $rgh
                float inputs:opacity = $op
                token outputs:surface
            }
        }
"""
        )
      }
      sb.append("    }\n\n")
    }

    val objById = objects.associateBy { it.id }
    val childrenMap = objects.groupBy { if (it.parentId != null && it.parentId in objById) it.parentId else "__root__" }
    var totalTris = 0

    fun writeXformOps(t: com.example.engine.scene.Transform, indent: String) {
      sb.append("${indent}double3 xformOp:translate = (${fmt(t.position.x)}, ${fmt(t.position.y)}, ${fmt(t.position.z)})\n")
      sb.append("${indent}float3 xformOp:rotateXYZ = (${fmt(t.rotationDeg.x)}, ${fmt(t.rotationDeg.y)}, ${fmt(t.rotationDeg.z)})\n")
      sb.append("${indent}float3 xformOp:scale = (${fmt(t.scale.x)}, ${fmt(t.scale.y)}, ${fmt(t.scale.z)})\n")
      sb.append("${indent}uniform token[] xformOpOrder = [\"xformOp:translate\", \"xformOp:rotateXYZ\", \"xformOp:scale\"]\n")
    }

    fun writeObj(objId: String, indent: String, siblingUsed: HashSet<String>) {
      val obj = objById[objId] ?: return
      val primName = uniquePrimName(obj.name, siblingUsed)
      val childUsed = HashSet<String>()

      when {
        obj.type == ObjectType.CAMERA -> {
          val cs = obj.effectiveCamera
          sb.append("${indent}def Camera \"$primName\"\n${indent}{\n")
          writeXformOps(obj.transform, "$indent    ")
          sb.append("${indent}    float2 clippingRange = (${fmt(cs.nearClip)}, ${fmt(cs.farClip)})\n")
          childrenMap[objId]?.forEach { writeObj(it.id, "$indent    ", childUsed) }
          sb.append("${indent}}\n")
        }
        obj.primitives.size == 1 && childrenMap[objId].isNullOrEmpty() -> {
          val prim = obj.primitives.first()
          totalTris += writeMeshPrim(sb, primName, indent, obj.transform, prim, (prim.materialId ?: obj.materialId)?.let { matPrimMap[it] }, ::writeXformOps)
        }
        else -> {
          sb.append("${indent}def Xform \"$primName\"\n${indent}{\n")
          writeXformOps(obj.transform, "$indent    ")
          for ((pi, prim) in obj.primitives.withIndex()) {
            val mpName = uniquePrimName("Mesh_$pi", childUsed)
            totalTris += writeMeshPrim(sb, mpName, "$indent    ", null, prim, (prim.materialId ?: obj.materialId)?.let { matPrimMap[it] }, ::writeXformOps)
          }
          childrenMap[objId]?.forEach { writeObj(it.id, "$indent    ", childUsed) }
          sb.append("${indent}}\n")
        }
      }
    }

    val rootUsed = HashSet<String>()
    childrenMap["__root__"]?.forEach { writeObj(it.id, "    ", rootUsed) }
    sb.append("}\n")

    return UniversalExportResult.Success(
      format = ModelFormat.USDA,
      fileName = "${baseName}.usda",
      bytes = sb.toString().toByteArray(Charsets.UTF_8),
      triangleCount = totalTris,
      objectCount = objects.size,
      warnings = listOf(ModelFormat.USDA.exportLimitation),
    )
  }

  private fun writeMeshPrim(
    sb: StringBuilder,
    primName: String,
    indent: String,
    transform: com.example.engine.scene.Transform?,
    prim: com.example.engine.scene.MeshPrimitive,
    matPath: String?,
    writeXformOps: (com.example.engine.scene.Transform, String) -> Unit,
  ): Int {
    if (prim.positions.size < 9 || prim.indices.size < 3) return 0
    val vc = prim.vertexCount
    val triIndices = ArrayList<Int>(prim.indices.size)
    var tris = 0
    var ti = 0
    while (ti + 2 < prim.indices.size) {
      val a = prim.indices[ti]
      val b = prim.indices[ti + 1]
      val c = prim.indices[ti + 2]
      if (a in 0 until vc && b in 0 until vc && c in 0 until vc && a != b && b != c && a != c) {
        triIndices.add(a); triIndices.add(b); triIndices.add(c)
        tris++
      }
      ti += 3
    }
    if (tris == 0) return 0

    sb.append("${indent}def Mesh \"$primName\"\n${indent}{\n")
    if (transform != null) writeXformOps(transform, "$indent    ")

    sb.append("${indent}    int[] faceVertexCounts = [${(0 until tris).joinToString(", ") { "3" }}]\n")
    sb.append("${indent}    int[] faceVertexIndices = [${triIndices.joinToString(", ")}]\n")

    val pts = buildString {
      var i = 0
      while (i + 2 < prim.positions.size) {
        if (isNotEmpty()) append(", ")
        append("(${fmt(prim.positions[i])}, ${fmt(prim.positions[i + 1])}, ${fmt(prim.positions[i + 2])})")
        i += 3
      }
    }
    sb.append("${indent}    point3f[] points = [$pts]\n")

    if (prim.normals.size == prim.positions.size) {
      val nrms = buildString {
        var i = 0
        while (i + 2 < prim.normals.size) {
          if (isNotEmpty()) append(", ")
          append("(${fmt(prim.normals[i])}, ${fmt(prim.normals[i + 1])}, ${fmt(prim.normals[i + 2])})")
          i += 3
        }
      }
      sb.append("${indent}    normal3f[] normals = [$nrms] (interpolation = \"vertex\")\n")
    }

    if (prim.uvs != null && prim.uvs.size == vc * 2) {
      val uvs = prim.uvs
      val st = buildString {
        var i = 0
        while (i + 1 < uvs.size) {
          if (isNotEmpty()) append(", ")
          append("(${fmt(uvs[i])}, ${fmt(1f - uvs[i + 1])})")
          i += 2
        }
      }
      sb.append("${indent}    texCoord2f[] primvars:st = [$st] (interpolation = \"vertex\")\n")
    }

    if (matPath != null) {
      sb.append("${indent}    prepend apiSchemas = [\"MaterialBindingAPI\"]\n")
      sb.append("${indent}    rel material:binding = <$matPath>\n")
    }

    sb.append("${indent}}\n")
    return tris
  }

  private fun uniquePrimName(raw: String, used: MutableSet<String>): String {
    var clean = raw.trim().replace(Regex("[^A-Za-z0-9_]"), "_").ifBlank { "Prim" }
    if (clean.first().isDigit()) clean = "_$clean"
    var candidate = clean
    var n = 1
    while (!used.add(candidate)) {
      candidate = "${clean}_$n"
      n++
    }
    return candidate
  }

  private fun fmt(v: Float): String = String.format(Locale.US, "%.5f", if (v.isFinite()) v else 0f)
}

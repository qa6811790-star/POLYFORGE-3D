package com.example.engine.universal.exporters

import com.example.engine.scene.LightType
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.UniversalExportResult
import java.util.Locale

/**
 * Real COLLADA 1.4.1 (.dae) XML exporter preserving meshes, normals, UVs, materials,
 * node hierarchy, transforms, cameras, and lights.
 */
object DaeExporter {
  fun export(scene: SceneData, baseName: String, options: ExportOptions): UniversalExportResult {
    val objects = ExportSceneHelper.collectExportObjects(scene, options)
    if (objects.isEmpty()) {
      return UniversalExportResult.Error("No objects to export as COLLADA.", ModelFormat.DAE)
    }

    val effectsSb = StringBuilder()
    val matsSb = StringBuilder()
    val camsSb = StringBuilder()
    val lightsSb = StringBuilder()
    val geosSb = StringBuilder()
    val nodesSb = StringBuilder()

    val matIdMap = HashMap<String, String>()
    for ((id, mat) in scene.materials) {
      val safeId = ExportSceneHelper.sanitizeName(id)
      matIdMap[id] = safeId
      effectsSb.append(
        """
        <effect id="eff_$safeId">
          <profile_COMMON>
            <technique sid="common">
              <phong>
                <emission><color>${fmt(mat.emissive.getOrElse(0) { 0f })} ${fmt(mat.emissive.getOrElse(1) { 0f })} ${fmt(mat.emissive.getOrElse(2) { 0f })} 1</color></emission>
                <diffuse><color>${fmt(mat.baseColor.getOrElse(0) { 0.8f })} ${fmt(mat.baseColor.getOrElse(1) { 0.8f })} ${fmt(mat.baseColor.getOrElse(2) { 0.8f })} ${fmt(mat.baseColor.getOrElse(3) { 1f })}</color></diffuse>
                <shininess><float>${fmt(((1f - mat.roughness) * 128f).coerceIn(1f, 128f))}</float></shininess>
              </phong>
            </technique>
          </profile_COMMON>
        </effect>
        """.trimIndent()
      ).append('\n')
      matsSb.append("""<material id="mat_$safeId" name="${ExportSceneHelper.xmlEscape(mat.name)}"><instance_effect url="#eff_$safeId"/></material>""").append('\n')
    }

    var totalTris = 0
    val objById = objects.associateBy { it.id }
    val childrenMap = objects.groupBy { if (it.parentId != null && it.parentId in objById) it.parentId else "__root__" }

    fun writeNode(objId: String, indent: String) {
      val obj = objById[objId] ?: return
      val safeId = ExportSceneHelper.sanitizeName(obj.id)
      val m = obj.transform.toMatrix()
      // Convert column-major GL matrix to COLLADA row-major
      val rowMajor = buildString {
        for (r in 0 until 4) for (c in 0 until 4) {
          if (isNotEmpty()) append(' ')
          append(fmt(m[c * 4 + r]))
        }
      }
      nodesSb.append("$indent<node id=\"node_$safeId\" name=\"${ExportSceneHelper.xmlEscape(obj.name)}\">\n")
      nodesSb.append("$indent  <matrix sid=\"transform\">$rowMajor</matrix>\n")

      when {
        obj.type == ObjectType.CAMERA -> {
          val cs = obj.effectiveCamera
          camsSb.append("""<camera id="cam_$safeId" name="${ExportSceneHelper.xmlEscape(obj.name)}"><optics><technique_common><perspective><yfov>${fmt(cs.fovDeg)}</yfov><aspect_ratio>1.7778</aspect_ratio><znear>${fmt(cs.nearClip)}</znear><zfar>${fmt(cs.farClip)}</zfar></perspective></technique_common></optics></camera>""").append('\n')
          nodesSb.append("$indent  <instance_camera url=\"#cam_$safeId\"/>\n")
        }
        obj.type == ObjectType.LIGHT -> {
          val ls = obj.effectiveLight
          val tag = when (ls.type) {
            LightType.DIRECTIONAL -> "directional"
            LightType.SPOT -> "spot"
            else -> "point"
          }
          lightsSb.append("""<light id="light_$safeId" name="${ExportSceneHelper.xmlEscape(obj.name)}"><technique_common><$tag><color>${fmt(ls.colorRgb.getOrElse(0) { 1f })} ${fmt(ls.colorRgb.getOrElse(1) { 1f })} ${fmt(ls.colorRgb.getOrElse(2) { 1f })}</color></$tag></technique_common></light>""").append('\n')
          nodesSb.append("$indent  <instance_light url=\"#light_$safeId\"/>\n")
        }
        obj.primitives.isNotEmpty() -> {
          val geoId = "geo_$safeId"
          geosSb.append("""<geometry id="$geoId" name="${ExportSceneHelper.xmlEscape(obj.name)}"><mesh>""").append('\n')
          // Use first primitive for vertex source; emit each primitive as triangles block
          val allPos = ArrayList<Float>()
          val allNorm = ArrayList<Float>()
          val allUv = ArrayList<Float>()
          val primXml = StringBuilder()
          val boundMats = LinkedHashSet<String>()
          var vBase = 0
          for ((pi, prim) in obj.primitives.withIndex()) {
            if (prim.positions.size < 9 || prim.indices.size < 3) continue
            prim.positions.forEach { allPos.add(it) }
            if (prim.normals.size == prim.positions.size) prim.normals.forEach { allNorm.add(it) } else repeat(prim.positions.size) { allNorm.add(if (it % 3 == 1) 1f else 0f) }
            if (prim.uvs != null && prim.uvs.size == prim.vertexCount * 2) {
              for (k in prim.uvs.indices) allUv.add(if (k % 2 == 1) 1f - prim.uvs[k] else prim.uvs[k])
            } else {
              repeat(prim.vertexCount * 2) { allUv.add(0f) }
            }
            val matKey = (prim.materialId ?: obj.materialId)?.let { matIdMap[it] }
            val matAttr = if (matKey != null) { boundMats.add(matKey); " material=\"mat_$matKey\"" } else ""
            val tris = prim.triangleCount
            totalTris += tris
            primXml.append("""<triangles count="$tris"$matAttr><input semantic="VERTEX" source="#${geoId}_verts" offset="0"/><input semantic="NORMAL" source="#${geoId}_norm" offset="1"/><input semantic="TEXCOORD" source="#${geoId}_uv" offset="2" set="0"/><p>""")
            var t = 0
            while (t + 2 < prim.indices.size) {
              val a = vBase + prim.indices[t]
              val b = vBase + prim.indices[t + 1]
              val c = vBase + prim.indices[t + 2]
              primXml.append("$a $a $a $b $b $b $c $c $c ")
              t += 3
            }
            primXml.append("</p></triangles>\n")
            vBase += prim.vertexCount
          }
          val posCount = allPos.size / 3
          geosSb.append("""<source id="${geoId}_pos"><float_array id="${geoId}_pos_arr" count="${allPos.size}">${allPos.joinToString(" ") { fmt(it) }}</float_array><technique_common><accessor source="#${geoId}_pos_arr" count="$posCount" stride="3"><param name="X" type="float"/><param name="Y" type="float"/><param name="Z" type="float"/></accessor></technique_common></source>""").append('\n')
          geosSb.append("""<source id="${geoId}_norm"><float_array id="${geoId}_norm_arr" count="${allNorm.size}">${allNorm.joinToString(" ") { fmt(it) }}</float_array><technique_common><accessor source="#${geoId}_norm_arr" count="$posCount" stride="3"><param name="X" type="float"/><param name="Y" type="float"/><param name="Z" type="float"/></accessor></technique_common></source>""").append('\n')
          geosSb.append("""<source id="${geoId}_uv"><float_array id="${geoId}_uv_arr" count="${allUv.size}">${allUv.joinToString(" ") { fmt(it) }}</float_array><technique_common><accessor source="#${geoId}_uv_arr" count="$posCount" stride="2"><param name="S" type="float"/><param name="T" type="float"/></accessor></technique_common></source>""").append('\n')
          geosSb.append("""<vertices id="${geoId}_verts"><input semantic="POSITION" source="#${geoId}_pos"/></vertices>""").append('\n')
          geosSb.append(primXml)
          geosSb.append("</mesh></geometry>\n")

          nodesSb.append("$indent  <instance_geometry url=\"#$geoId\">\n")
          if (boundMats.isNotEmpty()) {
            nodesSb.append("$indent    <bind_material><technique_common>\n")
            for (mk in boundMats) {
              nodesSb.append("$indent      <instance_material symbol=\"mat_$mk\" target=\"#mat_$mk\"/>\n")
            }
            nodesSb.append("$indent    </technique_common></bind_material>\n")
          }
          nodesSb.append("$indent  </instance_geometry>\n")
        }
      }

      childrenMap[objId]?.forEach { child -> writeNode(child.id, "$indent  ") }
      nodesSb.append("$indent</node>\n")
    }

    childrenMap["__root__"]?.forEach { writeNode(it.id, "      ") }

    val xml = """<?xml version="1.0" encoding="utf-8"?>
      <COLLADA xmlns="http://www.collada.org/2005/11/COLLADASchema" version="1.4.1">
        <asset>
          <contributor><authoring_tool>POLYFORGE Universal 3D Exporter</authoring_tool></contributor>
          <up_axis>Y_UP</up_axis>
        </asset>
        <library_cameras>
          $camsSb
        </library_cameras>
        <library_lights>
          $lightsSb
        </library_lights>
        <library_effects>
          $effectsSb
        </library_effects>
        <library_materials>
          $matsSb
        </library_materials>
        <library_geometries>
          $geosSb
        </library_geometries>
        <library_visual_scenes>
          <visual_scene id="Scene" name="Scene">
            $nodesSb
          </visual_scene>
        </library_visual_scenes>
        <scene><instance_visual_scene url="#Scene"/></scene>
      </COLLADA>""".trimIndent()

    return UniversalExportResult.Success(
      format = ModelFormat.DAE,
      fileName = "${baseName}.dae",
      bytes = xml.toByteArray(Charsets.UTF_8),
      triangleCount = totalTris,
      objectCount = objects.size,
      warnings = listOf(ModelFormat.DAE.exportLimitation),
    )
  }

  private fun fmt(v: Float): String = String.format(Locale.US, "%.5f", if (v.isFinite()) v else 0f)
}

package com.example.engine.universal.importers

import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.LightSettings
import com.example.engine.scene.LightType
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
 * Real COLLADA (.dae) XML importer supporting geometries (triangles, polylist, polygons),
 * materials/effects, visual scene node hierarchy, transforms, cameras, and lights.
 */
object DaeImporter {
  private data class DaePrim(
    val matSymbol: String?,
    val vcount: IntArray?,
    val p: IntArray,
    val stride: Int,
    val posOffset: Int,
    val normOffset: Int,
    val uvOffset: Int,
    val posSourceId: String,
    val normSourceId: String?,
    val uvSourceId: String?,
  )

  private data class DaeGeo(
    val id: String,
    val name: String,
    val sources: Map<String, FloatArray>,
    val vertexPosSourceId: String?,
    val prims: List<DaePrim>,
  )

  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    val parser = ImportValidationEngine.createSafeXmlPullParser()
    parser.setInput(ByteArrayInputStream(bytes), "UTF-8")

    val effects = HashMap<String, IntermediateMaterial>()
    val matToEffect = HashMap<String, String>()
    val matNames = HashMap<String, String>()
    val geometries = LinkedHashMap<String, DaeGeo>()
    val cameras = HashMap<String, CameraSettings>()
    val lights = HashMap<String, LightSettings>()
    val extraNodes = ArrayList<IntermediateNode>()
    val placedMeshes = ArrayList<IntermediateMesh>()
    val warnings = LinkedHashSet<String>()

    // Parsing cursors
    var tagStack = ArrayList<String>()
    var textBuf = StringBuilder()

    var curEffectId: String? = null
    var curEffectColor = floatArrayOf(0.76f, 0.78f, 0.82f, 1f)
    var curEffectEmissive = floatArrayOf(0f, 0f, 0f)
    var curEffectShininess = 32f
    var inDiffuse = false
    var inEmission = false
    var inShininess = false

    var curGeoId: String? = null
    var curGeoName = "Mesh"
    var curSourceId: String? = null
    val curSources = HashMap<String, FloatArray>()
    var curVertPosSource: String? = null
    val curPrims = ArrayList<DaePrim>()
    var curPrimMat: String? = null
    var curPrimVcount: IntArray? = null
    var curPrimP: IntArray? = null
    var curPrimPosOff = 0
    var curPrimNormOff = -1
    var curPrimUvOff = -1
    var curPrimNormSrc: String? = null
    var curPrimUvSrc: String? = null
    var curPrimPosSrc: String? = null
    var curPrimStride = 1
    var curPrimTag: String? = null

    var curCamId: String? = null
    var curLightId: String? = null
    var curLightType = LightType.POINT
    var curLightColor = floatArrayOf(1f, 0.96f, 0.9f)

    data class NodeState(
      val key: String,
      val name: String,
      val parentKey: String?,
      var transform: Transform = Transform(),
      var geoUrl: String? = null,
      var camUrl: String? = null,
      var lightUrl: String? = null,
      val matBindings: HashMap<String, String> = HashMap(),
      var lastMatSym: String? = null,
    )
    val nodeStack = ArrayList<NodeState>()
    var nodeCounter = 0

    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (isCancelled()) throw CancellationException("Import cancelled")
      when (event) {
        XmlPullParser.START_TAG -> {
          val tag = parser.name.substringAfter(':').lowercase()
          tagStack.add(tag)
          textBuf.setLength(0)

          when (tag) {
            "effect" -> {
              curEffectId = parser.getAttributeValue(null, "id")
              curEffectColor = floatArrayOf(0.76f, 0.78f, 0.82f, 1f)
              curEffectEmissive = floatArrayOf(0f, 0f, 0f)
              curEffectShininess = 32f
            }
            "diffuse" -> inDiffuse = true
            "emission" -> inEmission = true
            "shininess" -> inShininess = true
            "material" -> {
              val id = parser.getAttributeValue(null, "id")
              val name = parser.getAttributeValue(null, "name") ?: id ?: "Material"
              if (id != null) matNames[id] = name
              nodeStack.lastOrNull()?.lastMatSym = id
            }
            "instance_effect" -> {
              val mid = matNames.keys.lastOrNull()
              val url = parser.getAttributeValue(null, "url")?.removePrefix("#")
              if (mid != null && url != null) matToEffect[mid] = url
            }
            "geometry" -> {
              curGeoId = parser.getAttributeValue(null, "id")
              curGeoName = parser.getAttributeValue(null, "name") ?: curGeoId ?: "Mesh"
              curSources.clear()
              curVertPosSource = null
              curPrims.clear()
            }
            "source" -> curSourceId = parser.getAttributeValue(null, "id")
            "triangles", "polylist", "polygons" -> {
              curPrimTag = tag
              curPrimMat = parser.getAttributeValue(null, "material")
              curPrimVcount = null
              curPrimP = null
              curPrimPosOff = 0; curPrimNormOff = -1; curPrimUvOff = -1
              curPrimPosSrc = null; curPrimNormSrc = null; curPrimUvSrc = null
              curPrimStride = 1
            }
            "input" -> {
              val sem = parser.getAttributeValue(null, "semantic")?.uppercase() ?: ""
              val src = parser.getAttributeValue(null, "source")?.removePrefix("#")
              val off = parser.getAttributeValue(null, "offset")?.toIntOrNull() ?: 0
              if (curPrimTag != null) {
                if (off + 1 > curPrimStride) curPrimStride = off + 1
                when (sem) {
                  "VERTEX" -> curPrimPosOff = off
                  "POSITION" -> { curPrimPosOff = off; curPrimPosSrc = src }
                  "NORMAL" -> { curPrimNormOff = off; curPrimNormSrc = src }
                  "TEXCOORD" -> if (curPrimUvOff < 0) { curPrimUvOff = off; curPrimUvSrc = src }
                }
              } else if (tagStack.contains("vertices") && sem == "POSITION") {
                curVertPosSource = src
              }
            }
            "camera" -> curCamId = parser.getAttributeValue(null, "id")
            "light" -> {
              curLightId = parser.getAttributeValue(null, "id")
              curLightType = LightType.POINT
              curLightColor = floatArrayOf(1f, 0.96f, 0.9f)
            }
            "directional" -> if (curLightId != null) curLightType = LightType.DIRECTIONAL
            "spot" -> if (curLightId != null) curLightType = LightType.SPOT
            "point" -> if (curLightId != null) curLightType = LightType.POINT
            "node" -> {
              val id = parser.getAttributeValue(null, "id") ?: "dae_node_${nodeCounter++}"
              val name = parser.getAttributeValue(null, "name") ?: id
              val parentKey = nodeStack.lastOrNull()?.key
              nodeStack.add(NodeState(id, name, parentKey))
            }
            "instance_geometry" -> {
              val url = parser.getAttributeValue(null, "url")?.removePrefix("#")
              nodeStack.lastOrNull()?.geoUrl = url
            }
            "instance_material" -> {
              val sym = parser.getAttributeValue(null, "symbol")
              val target = parser.getAttributeValue(null, "target")?.removePrefix("#")
              if (sym != null && target != null) {
                nodeStack.lastOrNull()?.matBindings?.put(sym, target)
              }
            }
            "instance_camera" -> nodeStack.lastOrNull()?.camUrl = parser.getAttributeValue(null, "url")?.removePrefix("#")
            "instance_light" -> nodeStack.lastOrNull()?.lightUrl = parser.getAttributeValue(null, "url")?.removePrefix("#")
          }
        }
        XmlPullParser.TEXT -> textBuf.append(parser.text ?: "")
        XmlPullParser.END_TAG -> {
          val tag = parser.name.substringAfter(':').lowercase()
          val text = textBuf.toString().trim()
          when (tag) {
            "color" -> if (text.isNotEmpty()) {
              val vals = ImportValidationEngine.parseFloatList(text, 4)
              if (vals.size >= 3) {
                if (inDiffuse) {
                  curEffectColor = floatArrayOf(vals[0].coerceIn(0f, 1f), vals[1].coerceIn(0f, 1f), vals[2].coerceIn(0f, 1f), if (vals.size >= 4) vals[3].coerceIn(0f, 1f) else 1f)
                } else if (inEmission) {
                  curEffectEmissive = floatArrayOf(vals[0].coerceIn(0f, 4f), vals[1].coerceIn(0f, 4f), vals[2].coerceIn(0f, 4f))
                } else if (curLightId != null) {
                  curLightColor = floatArrayOf(vals[0].coerceIn(0f, 1f), vals[1].coerceIn(0f, 1f), vals[2].coerceIn(0f, 1f))
                }
              }
            }
            "float" -> if (inShininess && text.isNotEmpty()) {
              curEffectShininess = ImportValidationEngine.parseFiniteFloat(text, 32f).coerceIn(1f, 512f)
            }
            "diffuse" -> inDiffuse = false
            "emission" -> inEmission = false
            "shininess" -> inShininess = false
            "effect" -> {
              val id = curEffectId
              if (id != null) {
                val rough = (1f - kotlin.math.sqrt(curEffectShininess / 512f)).coerceIn(0.08f, 1f)
                effects[id] = IntermediateMaterial(id, id, curEffectColor.copyOf(), 0.1f, rough, curEffectEmissive.copyOf())
              }
              curEffectId = null
            }
            "float_array" -> {
              val sid = curSourceId
              if (sid != null && text.isNotEmpty()) {
                curSources[sid] = ImportValidationEngine.parseFloatList(text)
              }
            }
            "vcount" -> if (curPrimTag != null && text.isNotEmpty()) {
              curPrimVcount = ImportValidationEngine.parseIntList(text)
            }
            "p" -> if (curPrimTag != null && text.isNotEmpty()) {
              val chunk = ImportValidationEngine.parseIntList(text)
              val prev = curPrimP
              curPrimP = if (prev == null) chunk else (prev + chunk)
            }
            "triangles", "polylist", "polygons" -> {
              val pArr = curPrimP
              val posSrc = curPrimPosSrc ?: curVertPosSource
              if (pArr != null && posSrc != null) {
                curPrims.add(
                  DaePrim(
                    matSymbol = curPrimMat,
                    vcount = curPrimVcount,
                    p = pArr,
                    stride = curPrimStride.coerceAtLeast(1),
                    posOffset = curPrimPosOff,
                    normOffset = curPrimNormOff,
                    uvOffset = curPrimUvOff,
                    posSourceId = posSrc,
                    normSourceId = curPrimNormSrc,
                    uvSourceId = curPrimUvSrc,
                  )
                )
              }
              curPrimTag = null
            }
            "geometry" -> {
              val id = curGeoId
              if (id != null && curPrims.isNotEmpty()) {
                geometries[id] = DaeGeo(id, curGeoName, curSources.toMap(), curVertPosSource, curPrims.toList())
              }
              curGeoId = null
            }
            "yfov" -> curCamId?.let { camId ->
              if (text.isNotEmpty()) {
                val fov = ImportValidationEngine.parseFiniteFloat(text, 37.8f).coerceIn(8f, 110f)
                cameras[camId] = CameraSettings(fovDeg = fov, focalLengthMm = CameraSettings.focalLengthFromFov(fov))
              }
            }
            "camera" -> {
              curCamId?.let { cameras.putIfAbsent(it, CameraSettings()) }
              curCamId = null
            }
            "light" -> {
              curLightId?.let { lights[it] = LightSettings(type = curLightType, colorRgb = curLightColor.copyOf()) }
              curLightId = null
            }
            "matrix" -> if (nodeStack.isNotEmpty() && text.isNotEmpty()) {
              val m = ImportValidationEngine.parseFloatList(text, 16)
              if (m.size == 16) {
                // COLLADA matrix is row-major; transpose to OpenGL column-major
                val col = FloatArray(16) { idx ->
                  val r = idx % 4; val c = idx / 4
                  m[r * 4 + c]
                }
                nodeStack.last().transform = Transform(
                  position = Mat4.decomposeTranslation(col),
                  rotationDeg = Mat4.decomposeRotationDeg(col),
                  scale = Mat4.decomposeScale(col).let { Vec3(it.x.coerceAtLeast(1e-4f), it.y.coerceAtLeast(1e-4f), it.z.coerceAtLeast(1e-4f)) },
                )
              }
            }
            "translate" -> if (nodeStack.isNotEmpty() && text.isNotEmpty()) {
              val v = ImportValidationEngine.parseFloatList(text, 3)
              if (v.size == 3) {
                val cur = nodeStack.last().transform
                nodeStack.last().transform = cur.copy(position = Vec3(v[0], v[1], v[2]))
              }
            }
            "scale" -> if (nodeStack.isNotEmpty() && text.isNotEmpty()) {
              val v = ImportValidationEngine.parseFloatList(text, 3)
              if (v.size == 3) {
                val cur = nodeStack.last().transform
                nodeStack.last().transform = cur.copy(scale = Vec3(v[0], v[1], v[2]))
              }
            }
            "node" -> {
              val ns = nodeStack.removeAt(nodeStack.size - 1)
              val geo = ns.geoUrl?.let { geometries[it] }
              when {
                geo != null -> {
                  for ((pi, prim) in geo.prims.withIndex()) {
                    val mesh = buildDaeMesh(
                      name = if (geo.prims.size == 1) ns.name else "${ns.name}_$pi",
                      geo = geo,
                      prim = prim,
                      nodeKey = if (pi == 0) ns.key else null,
                      parentKey = ns.parentKey,
                      transform = ns.transform,
                      matKey = prim.matSymbol?.let { ns.matBindings[it] ?: it },
                      options = options,
                    )
                    if (mesh != null) placedMeshes.add(mesh)
                  }
                }
                ns.camUrl != null -> {
                  extraNodes.add(IntermediateNode(ns.key, ns.name, ObjectType.CAMERA, ns.parentKey, ns.transform, cameraSettings = cameras[ns.camUrl] ?: CameraSettings()))
                }
                ns.lightUrl != null -> {
                  extraNodes.add(IntermediateNode(ns.key, ns.name, ObjectType.LIGHT, ns.parentKey, ns.transform, lightSettings = lights[ns.lightUrl] ?: LightSettings()))
                }
                else -> {
                  extraNodes.add(IntermediateNode(ns.key, ns.name, ObjectType.EMPTY, ns.parentKey, ns.transform))
                }
              }
            }
          }
          if (tagStack.isNotEmpty()) tagStack.removeAt(tagStack.size - 1)
          textBuf.setLength(0)
        }
      }
      event = parser.next()
    }

    // If geometry library existed without visual_scene nodes, emit raw geometries directly
    if (placedMeshes.isEmpty() && geometries.isNotEmpty()) {
      for (geo in geometries.values) {
        for ((pi, prim) in geo.prims.withIndex()) {
          val mesh = buildDaeMesh(
            name = if (geo.prims.size == 1) geo.name else "${geo.name}_$pi",
            geo = geo,
            prim = prim,
            nodeKey = null,
            parentKey = null,
            transform = Transform(),
            matKey = prim.matSymbol,
            options = options,
          )
          if (mesh != null) placedMeshes.add(mesh)
        }
      }
    }

    val materialsOut = LinkedHashMap<String, IntermediateMaterial>()
    for ((matId, matName) in matNames) {
      val effId = matToEffect[matId]
      val eff = effId?.let { effects[it] }
      materialsOut[matId] = eff?.copy(key = matId, name = matName)
        ?: IntermediateMaterial(matId, matName)
    }

    warnings.add("COLLADA textures and skeletal skin/animation controllers are not decoded by the pure Kotlin importer.")
    return IntermediateScene(
      meshes = placedMeshes,
      materials = materialsOut,
      extraNodes = extraNodes,
      warnings = warnings.toList(),
    )
  }

  private fun buildDaeMesh(
    name: String,
    geo: DaeGeo,
    prim: DaePrim,
    nodeKey: String?,
    parentKey: String?,
    transform: Transform,
    matKey: String?,
    options: ImportOptions,
  ): IntermediateMesh? {
    val posSrc = geo.sources[prim.posSourceId] ?: return null
    val normSrc = prim.normSourceId?.let { geo.sources[it] }
    val uvSrc = prim.uvSourceId?.let { geo.sources[it] }

    val outPos = ArrayList<Float>()
    val outNorm = ArrayList<Float>()
    val outUv = ArrayList<Float>()
    val outIdx = ArrayList<Int>()
    val cache = HashMap<String, Int>()
    val vTotal = prim.p.size / prim.stride
    if (vTotal < 3) return null

    fun emitVertex(tupleIdx: Int): Int {
      val base = tupleIdx * prim.stride
      val pi = prim.p.getOrElse(base + prim.posOffset) { -1 }
      val ni = if (prim.normOffset >= 0) prim.p.getOrElse(base + prim.normOffset) { -1 } else -1
      val ui = if (prim.uvOffset >= 0) prim.p.getOrElse(base + prim.uvOffset) { -1 } else -1
      if (pi < 0 || pi * 3 + 2 >= posSrc.size) return -1
      val key = "$pi/$ni/$ui"
      cache[key]?.let { return it }
      val idx = outPos.size / 3
      if (idx >= options.maxVerticesPerMesh) return -1
      outPos.add(posSrc[pi * 3]); outPos.add(posSrc[pi * 3 + 1]); outPos.add(posSrc[pi * 3 + 2])
      if (normSrc != null && ni >= 0 && ni * 3 + 2 < normSrc.size) {
        outNorm.add(normSrc[ni * 3]); outNorm.add(normSrc[ni * 3 + 1]); outNorm.add(normSrc[ni * 3 + 2])
      } else {
        outNorm.add(0f); outNorm.add(1f); outNorm.add(0f)
      }
      if (uvSrc != null && ui >= 0 && ui * 2 + 1 < uvSrc.size) {
        outUv.add(uvSrc[ui * 2]); outUv.add(1f - uvSrc[ui * 2 + 1])
      } else {
        outUv.add(0f); outUv.add(0f)
      }
      cache[key] = idx
      return idx
    }

    val vcount = prim.vcount
    if (vcount != null && vcount.isNotEmpty()) {
      var cursor = 0
      for (fc in vcount) {
        val n = fc.coerceIn(0, 64)
        if (cursor + n > vTotal) break
        if (n >= 3) {
          val v0 = emitVertex(cursor)
          for (k in 1 until n - 1) {
            val v1 = emitVertex(cursor + k)
            val v2 = emitVertex(cursor + k + 1)
            if (v0 >= 0 && v1 >= 0 && v2 >= 0) {
              outIdx.add(v0); outIdx.add(v1); outIdx.add(v2)
            }
          }
        }
        cursor += fc.coerceAtLeast(0)
      }
    } else {
      var cursor = 0
      while (cursor + 2 < vTotal) {
        val v0 = emitVertex(cursor)
        val v1 = emitVertex(cursor + 1)
        val v2 = emitVertex(cursor + 2)
        if (v0 >= 0 && v1 >= 0 && v2 >= 0) {
          outIdx.add(v0); outIdx.add(v1); outIdx.add(v2)
        }
        cursor += 3
      }
    }

    if (outIdx.size < 3 || outPos.size < 9) return null
    return IntermediateMesh(
      name = name,
      positions = outPos.toFloatArray(),
      normals = if (normSrc != null) outNorm.toFloatArray() else null,
      uvs = if (uvSrc != null) outUv.toFloatArray() else null,
      indices = outIdx.toIntArray(),
      materialKey = matKey,
      transform = transform,
      parentKey = parentKey,
      nodeKey = nodeKey,
    )
  }
}

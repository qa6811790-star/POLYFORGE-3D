package com.example.engine.nodes

import android.graphics.Bitmap
import com.example.engine.math.AABB
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.sculpt.SculptEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.sin

enum class NodeCategory(val label: String) {
  SHADER("Shader"),
  TEXTURE("Texture"),
  INPUT("Input"),
  COLOR("Color"),
  MATH("Math"),
  VECTOR("Vector"),
  GEOMETRY("Geometry"),
  OUTPUT("Output"),
  GROUP("Group"),
}

enum class NodeType(
  val title: String,
  val category: NodeCategory,
  val inputs: List<String>,
  val outputs: List<String>,
  val backendNote: String? = null,
) {
  // Shader BSDF nodes (mapped onto GLES 2.0 single PBR/Unlit/Alpha uber-shader)
  PRINCIPLED_PBR("Principled PBR", NodeCategory.SHADER, listOf("Base Color", "Metallic", "Roughness", "Alpha", "Emission", "Normal"), listOf("BSDF")),
  DIFFUSE_BSDF("Diffuse BSDF", NodeCategory.SHADER, listOf("Color", "Roughness", "Normal"), listOf("BSDF")),
  GLOSSY_BSDF(
    "Glossy BSDF",
    NodeCategory.SHADER,
    listOf("Color", "Roughness", "Normal"),
    listOf("BSDF"),
    backendNote = "Mapped to high-metallic PBR reflection on GLES 2.0",
  ),
  EMISSION_SHADER("Emission", NodeCategory.SHADER, listOf("Color", "Strength"), listOf("BSDF")),
  TRANSPARENT_BSDF(
    "Transparent",
    NodeCategory.SHADER,
    listOf("Color", "Alpha"),
    listOf("BSDF"),
    backendNote = "Mapped to alpha-blend opacity on GLES 2.0",
  ),

  // Texture nodes (Image + CPU-baked procedural bitmaps)
  TEXTURE_INPUT("Image Texture", NodeCategory.TEXTURE, listOf("Vector"), listOf("Color")),
  NOISE_TEXTURE("Noise Texture", NodeCategory.TEXTURE, listOf("Vector", "Scale"), listOf("Color", "Fac")),
  VORONOI_TEXTURE("Voronoi Texture", NodeCategory.TEXTURE, listOf("Vector", "Scale"), listOf("Color", "Dist")),
  GRADIENT_TEXTURE("Gradient Texture", NodeCategory.TEXTURE, listOf("Vector"), listOf("Color", "Fac")),

  // Inputs, Color, Math
  COLOR_INPUT("RGB Color", NodeCategory.COLOR, emptyList(), listOf("Color")),
  VALUE_INPUT("Value", NodeCategory.INPUT, emptyList(), listOf("Val")),
  COLOR_MIX("Mix Color", NodeCategory.COLOR, listOf("A", "B", "Fac"), listOf("Color")),
  MATH_NODE("Math", NodeCategory.MATH, listOf("A", "B"), listOf("Out")),

  // Vector & Coordinate nodes
  NORMAL_MAP("Normal Map", NodeCategory.VECTOR, listOf("Color", "Strength"), listOf("Normal")),
  BUMP("Bump", NodeCategory.VECTOR, listOf("Height", "Strength"), listOf("Normal")),
  MAPPING("Mapping", NodeCategory.VECTOR, listOf("Vector", "Scale"), listOf("Vector")),
  TEXTURE_COORD("Texture Coord", NodeCategory.VECTOR, emptyList(), listOf("UV", "Object")),

  // Geometry & Output & Groups
  GEOMETRY_DISPLACE("Geo Displace", NodeCategory.GEOMETRY, listOf("Strength", "Freq"), listOf("Geo")),
  MATERIAL_OUTPUT(
    "Material Out",
    NodeCategory.OUTPUT,
    listOf("Surface", "Base Color", "Metallic", "Roughness", "Opacity", "Emission", "Normal", "Geo"),
    emptyList(),
  ),
  GROUP_FRAME("Node Group", NodeCategory.GROUP, emptyList(), emptyList()),
}

enum class MathOp(val label: String) {
  ADD("Add"),
  MULTIPLY("Mul"),
  SUBTRACT("Sub"),
  CLAMP("Clamp"),
  SIN("Sin"),
}

data class ShaderNode(
  val id: String = "node_${UUID.randomUUID().toString().take(8)}",
  val type: NodeType,
  val title: String = type.title,
  val x: Float = 0f,
  val y: Float = 0f,
  val value: Float = 0.5f,
  val colorRgb: FloatArray = floatArrayOf(0.85f, 0.45f, 0.22f),
  val mathOp: MathOp = MathOp.MULTIPLY,
  val textureId: String? = null,
  val groupName: String? = null,
  val secondaryValue: Float = 0.0f,
  val secondaryColorRgb: FloatArray = floatArrayOf(0.14f, 0.17f, 0.24f),
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is ShaderNode) return false
    return id == other.id &&
      type == other.type &&
      title == other.title &&
      x == other.x &&
      y == other.y &&
      value == other.value &&
      secondaryValue == other.secondaryValue &&
      colorRgb.contentEquals(other.colorRgb) &&
      secondaryColorRgb.contentEquals(other.secondaryColorRgb) &&
      mathOp == other.mathOp &&
      textureId == other.textureId &&
      groupName == other.groupName
  }

  override fun hashCode(): Int = id.hashCode()
}

data class NodeConnection(
  val id: String = "conn_${UUID.randomUUID().toString().take(8)}",
  val fromNodeId: String,
  val fromSocket: String,
  val toNodeId: String,
  val toSocket: String,
)

data class NodeGraph(
  val name: String = "Default Shader",
  val nodes: List<ShaderNode> = defaultNodes(),
  val connections: List<NodeConnection> = defaultConnections(),
) {
  companion object {
    const val ID_COLOR = "node_base_color"
    const val ID_METAL = "node_metal_val"
    const val ID_ROUGH = "node_rough_val"
    const val ID_BSDF = "node_principled"
    const val ID_DISPLACE = "node_geo_disp"
    const val ID_OUTPUT = "node_mat_out"

    fun defaultNodes(): List<ShaderNode> = listOf(
      ShaderNode(id = ID_COLOR, type = NodeType.COLOR_INPUT, title = "Base Albedo", x = 30f, y = 40f, colorRgb = floatArrayOf(0.78f, 0.80f, 0.84f)),
      ShaderNode(id = ID_METAL, type = NodeType.VALUE_INPUT, title = "Metallic", x = 30f, y = 190f, value = 0.22f),
      ShaderNode(id = ID_ROUGH, type = NodeType.VALUE_INPUT, title = "Roughness", x = 30f, y = 310f, value = 0.42f),
      ShaderNode(id = ID_BSDF, type = NodeType.PRINCIPLED_PBR, title = "Principled PBR", x = 270f, y = 80f),
      ShaderNode(id = ID_DISPLACE, type = NodeType.GEOMETRY_DISPLACE, title = "Wave Displace", x = 270f, y = 320f, value = 0.0f),
      ShaderNode(id = ID_OUTPUT, type = NodeType.MATERIAL_OUTPUT, title = "Material Output", x = 520f, y = 120f),
    )

    fun defaultConnections(): List<NodeConnection> = listOf(
      NodeConnection(id = "c_col", fromNodeId = ID_COLOR, fromSocket = "Color", toNodeId = ID_BSDF, toSocket = "Base Color"),
      NodeConnection(id = "c_met", fromNodeId = ID_METAL, fromSocket = "Val", toNodeId = ID_BSDF, toSocket = "Metallic"),
      NodeConnection(id = "c_rgh", fromNodeId = ID_ROUGH, fromSocket = "Val", toNodeId = ID_BSDF, toSocket = "Roughness"),
      NodeConnection(id = "c_surf", fromNodeId = ID_BSDF, fromSocket = "BSDF", toNodeId = ID_OUTPUT, toSocket = "Surface"),
    )
  }
}

data class NodeEvalResult(
  val baseColor: FloatArray,
  val metallic: Float,
  val roughness: Float,
  val opacity: Float,
  val emissive: FloatArray,
  val textureId: String?,
  val normalTextureId: String? = null,
  val normalScale: Float = 1.0f,
  val unlit: Boolean = false,
  val displaceStrength: Float = 0f,
  val displaceFrequency: Float = 2.5f,
  val bakedColorBitmap: Bitmap? = null,
  val bakedNormalBitmap: Bitmap? = null,
  val backendWarnings: List<String> = emptyList(),
)

/**
 * Step 35: Cycle-safe DAG evaluator for all 18 shader node types (+ Geo Displace & Group Frame).
 * Procedural textures (Noise, Voronoi, Gradient, Bump) bake into real Bitmap assets for GLES 2.0.
 */
object NodeGraphEngine {

  fun evaluate(
    graph: NodeGraph,
    baseMaterial: MaterialData,
    bakeProceduralBitmaps: Boolean = false,
  ): NodeEvalResult {
    val nodeMap = graph.nodes.associateBy { it.id }
    val outNode = graph.nodes.firstOrNull { it.type == NodeType.MATERIAL_OUTPUT }
      ?: return NodeEvalResult(
        baseColor = baseMaterial.baseColor.copyOf(),
        metallic = baseMaterial.metallic,
        roughness = baseMaterial.roughness,
        opacity = baseMaterial.opacity,
        emissive = baseMaterial.emissive.copyOf(),
        textureId = baseMaterial.baseColorTextureId,
        normalTextureId = baseMaterial.normalTextureId,
        normalScale = baseMaterial.normalScale,
      )

    val warnings = LinkedHashSet<String>()
    fun incoming(nodeId: String, socket: String): NodeConnection? =
      graph.connections.lastOrNull { it.toNodeId == nodeId && it.toSocket == socket }

    fun evalMapping(nodeId: String, visiting: MutableSet<String>): Triple<Float, Float, Float> {
      val mapConn = incoming(nodeId, "Vector") ?: return Triple(1f, 0f, 0f)
      val mNode = nodeMap[mapConn.fromNodeId] ?: return Triple(1f, 0f, 0f)
      if (!visiting.add(mNode.id)) return Triple(1f, 0f, 0f)
      val out = when (mNode.type) {
        NodeType.MAPPING -> {
          val scale = incoming(mNode.id, "Scale")?.let { evalFloatSimple(it.fromNodeId, nodeMap, graph, mutableSetOf()) } ?: mNode.value.coerceIn(0.25f, 8f)
          Triple(scale.coerceIn(0.25f, 8f), mNode.secondaryValue, 0f)
        }
        else -> Triple(1f, 0f, 0f)
      }
      visiting.remove(mNode.id)
      return out
    }

    fun evalFloat(nodeId: String, visiting: MutableSet<String>): Float {
      if (!visiting.add(nodeId)) return 0f
      val node = nodeMap[nodeId] ?: run { visiting.remove(nodeId); return 0f }
      val res = when (node.type) {
        NodeType.VALUE_INPUT, NodeType.GEOMETRY_DISPLACE,
        NodeType.NOISE_TEXTURE, NodeType.VORONOI_TEXTURE, NodeType.GRADIENT_TEXTURE -> node.value
        NodeType.COLOR_INPUT -> (node.colorRgb.getOrElse(0) { 0f } + node.colorRgb.getOrElse(1) { 0f } + node.colorRgb.getOrElse(2) { 0f }) / 3f
        NodeType.MATH_NODE -> {
          val a = incoming(nodeId, "A")?.let { evalFloat(it.fromNodeId, visiting) } ?: node.value
          val b = incoming(nodeId, "B")?.let { evalFloat(it.fromNodeId, visiting) } ?: 0.5f
          when (node.mathOp) {
            MathOp.ADD -> a + b
            MathOp.SUBTRACT -> a - b
            MathOp.MULTIPLY -> a * b
            MathOp.CLAMP -> a.coerceIn(0f, 1f)
            MathOp.SIN -> (sin(a * Math.PI * 2.0) * 0.5 + 0.5).toFloat()
          }
        }
        else -> node.value
      }
      visiting.remove(nodeId)
      return res
    }

    fun evalColor(nodeId: String, visiting: MutableSet<String>): FloatArray {
      if (!visiting.add(nodeId)) return floatArrayOf(0.5f, 0.5f, 0.5f)
      val node = nodeMap[nodeId] ?: run { visiting.remove(nodeId); return floatArrayOf(0.5f, 0.5f, 0.5f) }
      val res = when (node.type) {
        NodeType.COLOR_INPUT -> node.colorRgb.copyOf()
        NodeType.VALUE_INPUT -> floatArrayOf(node.value, node.value, node.value)
        NodeType.NOISE_TEXTURE, NodeType.VORONOI_TEXTURE, NodeType.GRADIENT_TEXTURE -> floatArrayOf(
          (node.colorRgb.getOrElse(0) { 0.5f } + node.secondaryColorRgb.getOrElse(0) { 0.5f }) * 0.5f,
          (node.colorRgb.getOrElse(1) { 0.5f } + node.secondaryColorRgb.getOrElse(1) { 0.5f }) * 0.5f,
          (node.colorRgb.getOrElse(2) { 0.5f } + node.secondaryColorRgb.getOrElse(2) { 0.5f }) * 0.5f,
        )
        NodeType.COLOR_MIX -> {
          val a = incoming(nodeId, "A")?.let { evalColor(it.fromNodeId, visiting) } ?: floatArrayOf(0.2f, 0.25f, 0.35f)
          val b = incoming(nodeId, "B")?.let { evalColor(it.fromNodeId, visiting) } ?: node.colorRgb
          val fac = (incoming(nodeId, "Fac")?.let { evalFloat(it.fromNodeId, visiting) } ?: node.value).coerceIn(0f, 1f)
          floatArrayOf(
            a.getOrElse(0) { 0f } + (b.getOrElse(0) { 0f } - a.getOrElse(0) { 0f }) * fac,
            a.getOrElse(1) { 0f } + (b.getOrElse(1) { 0f } - a.getOrElse(1) { 0f }) * fac,
            a.getOrElse(2) { 0f } + (b.getOrElse(2) { 0f } - a.getOrElse(2) { 0f }) * fac,
          )
        }
        NodeType.MATH_NODE -> {
          val v = evalFloat(nodeId, visiting).coerceIn(0f, 1f)
          floatArrayOf(v, v, v)
        }
        else -> node.colorRgb.copyOf()
      }
      visiting.remove(nodeId)
      return res
    }

    fun findSourceTextureNode(nodeId: String, visiting: MutableSet<String> = mutableSetOf(), depth: Int = 0): ShaderNode? {
      if (depth > 8 || !visiting.add(nodeId)) return null
      val node = nodeMap[nodeId] ?: return null
      if (node.type == NodeType.TEXTURE_INPUT ||
        node.type == NodeType.NOISE_TEXTURE ||
        node.type == NodeType.VORONOI_TEXTURE ||
        node.type == NodeType.GRADIENT_TEXTURE
      ) return node
      for (c in graph.connections) {
        if (c.toNodeId == nodeId) {
          findSourceTextureNode(c.fromNodeId, visiting, depth + 1)?.let { return it }
        }
      }
      return null
    }

    var rgb = floatArrayOf(
      baseMaterial.baseColor.getOrElse(0) { 0.76f },
      baseMaterial.baseColor.getOrElse(1) { 0.78f },
      baseMaterial.baseColor.getOrElse(2) { 0.82f },
    )
    var metal = baseMaterial.metallic
    var rough = baseMaterial.roughness
    var opacity = baseMaterial.opacity
    var emission = baseMaterial.emissive.copyOf()
    var unlit = false
    var texId = baseMaterial.baseColorTextureId
    var normTexId = baseMaterial.normalTextureId
    var normScale = baseMaterial.normalScale
    var bakedColorBmp: Bitmap? = null
    var bakedNormalBmp: Bitmap? = null

    fun resolveTextureNode(node: ShaderNode?) {
      if (node == null) return
      when (node.type) {
        NodeType.TEXTURE_INPUT -> texId = node.textureId ?: texId
        NodeType.NOISE_TEXTURE -> if (bakeProceduralBitmaps) {
          val (uvScale, offU, offV) = evalMapping(node.id, mutableSetOf())
          val scale = incoming(node.id, "Scale")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: (node.value * 10f).coerceIn(1f, 20f)
          bakedColorBmp = ProceduralTextureBaker.bakeNoise(scale = scale, colorA = node.secondaryColorRgb, colorB = node.colorRgb, uvScale = uvScale, uvOffsetU = offU, uvOffsetV = offV)
        }
        NodeType.VORONOI_TEXTURE -> if (bakeProceduralBitmaps) {
          val (uvScale, offU, offV) = evalMapping(node.id, mutableSetOf())
          val scale = incoming(node.id, "Scale")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: (node.value * 10f).coerceIn(1f, 16f)
          bakedColorBmp = ProceduralTextureBaker.bakeVoronoi(scale = scale, colorA = node.secondaryColorRgb, colorB = node.colorRgb, uvScale = uvScale, uvOffsetU = offU, uvOffsetV = offV)
        }
        NodeType.GRADIENT_TEXTURE -> if (bakeProceduralBitmaps) {
          val (uvScale, offU, offV) = evalMapping(node.id, mutableSetOf())
          bakedColorBmp = ProceduralTextureBaker.bakeGradient(colorA = node.secondaryColorRgb, colorB = node.colorRgb, radial = node.value >= 0.5f, uvScale = uvScale, uvOffsetU = offU, uvOffsetV = offV)
        }
        else -> Unit
      }
    }

    fun resolveNormalSocket(nodeId: String) {
      val nConn = incoming(nodeId, "Normal") ?: return
      val nNode = nodeMap[nConn.fromNodeId] ?: return
      nNode.type.backendNote?.let { warnings.add(it) }
      when (nNode.type) {
        NodeType.NORMAL_MAP -> {
          normScale = (incoming(nNode.id, "Strength")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: nNode.value).coerceIn(0f, 3f)
          val src = incoming(nNode.id, "Color")?.let { findSourceTextureNode(it.fromNodeId) }
          if (src?.type == NodeType.TEXTURE_INPUT && src.textureId != null) normTexId = src.textureId
        }
        NodeType.BUMP -> {
          normScale = (incoming(nNode.id, "Strength")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: nNode.value).coerceIn(0f, 3f)
          if (bakeProceduralBitmaps) {
            val hSrc = incoming(nNode.id, "Height")?.let { findSourceTextureNode(it.fromNodeId) }
            val heightBmp = when (hSrc?.type) {
              NodeType.VORONOI_TEXTURE -> ProceduralTextureBaker.bakeVoronoi(scale = (hSrc.value * 10f).coerceIn(1f, 16f))
              NodeType.GRADIENT_TEXTURE -> ProceduralTextureBaker.bakeGradient(radial = hSrc.value >= 0.5f)
              else -> ProceduralTextureBaker.bakeNoise(scale = ((hSrc?.value ?: 0.5f) * 10f).coerceIn(1f, 18f))
            }
            bakedNormalBmp = ProceduralTextureBaker.bakeBumpNormalMap(heightBmp, normScale)
          }
        }
        else -> Unit
      }
    }

    // Evaluate Surface BSDF connection first when present.
    val surfNode = incoming(outNode.id, "Surface")?.let { nodeMap[it.fromNodeId] }
    if (surfNode != null) {
      surfNode.type.backendNote?.let { warnings.add(it) }
      when (surfNode.type) {
        NodeType.PRINCIPLED_PBR -> {
          incoming(surfNode.id, "Base Color")?.let {
            rgb = evalColor(it.fromNodeId, mutableSetOf())
            resolveTextureNode(findSourceTextureNode(it.fromNodeId))
          }
          incoming(surfNode.id, "Metallic")?.let { metal = evalFloat(it.fromNodeId, mutableSetOf()) }
          incoming(surfNode.id, "Roughness")?.let { rough = evalFloat(it.fromNodeId, mutableSetOf()) }
          incoming(surfNode.id, "Alpha")?.let { opacity = evalFloat(it.fromNodeId, mutableSetOf()) }
          incoming(surfNode.id, "Emission")?.let { emission = evalColor(it.fromNodeId, mutableSetOf()) }
          resolveNormalSocket(surfNode.id)
        }
        NodeType.DIFFUSE_BSDF -> {
          incoming(surfNode.id, "Color")?.let {
            rgb = evalColor(it.fromNodeId, mutableSetOf())
            resolveTextureNode(findSourceTextureNode(it.fromNodeId))
          } ?: run { rgb = surfNode.colorRgb.copyOf() }
          metal = 0.0f
          rough = incoming(surfNode.id, "Roughness")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: 0.85f
          resolveNormalSocket(surfNode.id)
        }
        NodeType.GLOSSY_BSDF -> {
          incoming(surfNode.id, "Color")?.let {
            rgb = evalColor(it.fromNodeId, mutableSetOf())
            resolveTextureNode(findSourceTextureNode(it.fromNodeId))
          } ?: run { rgb = surfNode.colorRgb.copyOf() }
          metal = 0.96f
          rough = incoming(surfNode.id, "Roughness")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: 0.14f
          resolveNormalSocket(surfNode.id)
        }
        NodeType.EMISSION_SHADER -> {
          val eCol = incoming(surfNode.id, "Color")?.let { evalColor(it.fromNodeId, mutableSetOf()) } ?: surfNode.colorRgb
          val eStr = incoming(surfNode.id, "Strength")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: surfNode.value.coerceIn(0.2f, 2f)
          emission = floatArrayOf(eCol[0] * eStr, eCol[1] * eStr, eCol[2] * eStr)
          rgb = eCol.copyOf()
          unlit = true
        }
        NodeType.TRANSPARENT_BSDF -> {
          incoming(surfNode.id, "Color")?.let { rgb = evalColor(it.fromNodeId, mutableSetOf()) } ?: run { rgb = surfNode.colorRgb.copyOf() }
          opacity = incoming(surfNode.id, "Alpha")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: surfNode.value.coerceIn(0.05f, 0.85f)
        }
        else -> Unit
      }
    }

    // Legacy / direct Material Output overrides (keeps older graphs 100% compatible).
    incoming(outNode.id, "Base Color")?.let {
      rgb = evalColor(it.fromNodeId, mutableSetOf())
      resolveTextureNode(findSourceTextureNode(it.fromNodeId))
    }
    incoming(outNode.id, "Metallic")?.let { metal = evalFloat(it.fromNodeId, mutableSetOf()) }
    incoming(outNode.id, "Roughness")?.let { rough = evalFloat(it.fromNodeId, mutableSetOf()) }
    incoming(outNode.id, "Opacity")?.let { opacity = evalFloat(it.fromNodeId, mutableSetOf()) }
    incoming(outNode.id, "Emission")?.let { emission = evalColor(it.fromNodeId, mutableSetOf()) }
    resolveNormalSocket(outNode.id)

    val geoNode = incoming(outNode.id, "Geo")?.let { nodeMap[it.fromNodeId] }?.takeIf { it.type == NodeType.GEOMETRY_DISPLACE }
    val dispStrength = if (geoNode != null) {
      incoming(geoNode.id, "Strength")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: geoNode.value
    } else 0f
    val dispFreq = if (geoNode != null) {
      (incoming(geoNode.id, "Freq")?.let { evalFloat(it.fromNodeId, mutableSetOf()) } ?: 2.8f).coerceIn(0.5f, 12f)
    } else 2.8f

    return NodeEvalResult(
      baseColor = floatArrayOf(
        rgb.getOrElse(0) { 0.76f }.coerceIn(0f, 1f),
        rgb.getOrElse(1) { 0.78f }.coerceIn(0f, 1f),
        rgb.getOrElse(2) { 0.82f }.coerceIn(0f, 1f),
        opacity.coerceIn(0.05f, 1f),
      ),
      metallic = metal.coerceIn(0f, 1f),
      roughness = rough.coerceIn(0.06f, 1f),
      opacity = opacity.coerceIn(0.05f, 1f),
      emissive = floatArrayOf(
        emission.getOrElse(0) { 0f }.coerceIn(0f, 2f),
        emission.getOrElse(1) { 0f }.coerceIn(0f, 2f),
        emission.getOrElse(2) { 0f }.coerceIn(0f, 2f),
      ),
      textureId = texId,
      normalTextureId = normTexId,
      normalScale = normScale,
      unlit = unlit,
      displaceStrength = dispStrength.coerceIn(-0.6f, 0.6f),
      displaceFrequency = dispFreq,
      bakedColorBitmap = bakedColorBmp,
      bakedNormalBitmap = bakedNormalBmp,
      backendWarnings = warnings.toList(),
    )
  }

  private fun evalFloatSimple(
    nodeId: String,
    nodeMap: Map<String, ShaderNode>,
    graph: NodeGraph,
    visiting: MutableSet<String>,
  ): Float {
    if (!visiting.add(nodeId)) return 1f
    val n = nodeMap[nodeId] ?: return 1f
    val v = if (n.type == NodeType.VALUE_INPUT) n.value else 1f
    visiting.remove(nodeId)
    return v
  }

  fun duplicateNodes(graph: NodeGraph, nodeIds: Set<String>): Pair<NodeGraph, Set<String>> {
    if (nodeIds.isEmpty()) return graph to emptySet()
    val newNodes = graph.nodes.toMutableList()
    val addedIds = linkedSetOf<String>()
    val idMap = HashMap<String, String>()
    for (n in graph.nodes) {
      if (n.id !in nodeIds || n.type == NodeType.MATERIAL_OUTPUT) continue
      val newId = "node_${UUID.randomUUID().toString().take(8)}"
      idMap[n.id] = newId
      addedIds.add(newId)
      newNodes.add(n.copy(id = newId, title = "${n.title} Copy", x = n.x + 36f, y = n.y + 36f))
    }
    val newConns = graph.connections.toMutableList()
    for (c in graph.connections) {
      val f = idMap[c.fromNodeId]
      val t = idMap[c.toNodeId]
      if (f != null && t != null) {
        newConns.add(c.copy(id = "conn_${UUID.randomUUID().toString().take(8)}", fromNodeId = f, toNodeId = t))
      }
    }
    return graph.copy(nodes = newNodes, connections = newConns) to addedIds
  }

  enum class SocketType {
    SHADER,
    COLOR,
    FLOAT,
    VECTOR,
    GEOMETRY,
  }

  fun socketTypeForName(name: String): SocketType = when (name) {
    "BSDF", "Surface" -> SocketType.SHADER
    "Color", "Base Color", "Emission", "A", "B" -> SocketType.COLOR
    "Val", "Fac", "Dist", "Metallic", "Roughness", "Alpha", "Opacity", "Strength", "Scale", "Height", "Freq", "Out" -> SocketType.FLOAT
    "Vector", "Normal", "UV", "Object" -> SocketType.VECTOR
    "Geo" -> SocketType.GEOMETRY
    else -> SocketType.FLOAT
  }

  /**
   * Compatible shader socket pairs (allows scalar<->color implicit conversion matching Blender).
   */
  fun areSocketsCompatible(fromSocket: String, toSocket: String, fromType: NodeType? = null, toType: NodeType? = null): Boolean {
    if (fromType == NodeType.MATH_NODE && fromSocket == "Out") {
      return toSocket != "Surface" && toSocket != "Geo"
    }
    if (toType == NodeType.MATH_NODE && (toSocket == "A" || toSocket == "B")) {
      val ft = socketTypeForName(fromSocket)
      return ft == SocketType.FLOAT || ft == SocketType.COLOR
    }
    val f = socketTypeForName(fromSocket)
    val t = socketTypeForName(toSocket)
    return when {
      f == t -> true
      f == SocketType.FLOAT && t == SocketType.COLOR -> true
      f == SocketType.COLOR && t == SocketType.FLOAT -> true
      f == SocketType.COLOR && t == SocketType.VECTOR -> true
      f == SocketType.VECTOR && t == SocketType.COLOR -> true
      else -> false
    }
  }

  /** Returns true if adding edge (fromNodeId -> toNodeId) would introduce a cycle. */
  fun wouldCreateCycle(graph: NodeGraph, fromNodeId: String, toNodeId: String): Boolean {
    if (fromNodeId == toNodeId) return true
    val adjacency = graph.connections.groupBy({ it.fromNodeId }, { it.toNodeId })
    val visited = mutableSetOf<String>()
    val stack = ArrayDeque<String>()
    stack.add(toNodeId)
    while (stack.isNotEmpty()) {
      val cur = stack.removeLast()
      if (cur == fromNodeId) return true
      if (!visited.add(cur)) continue
      adjacency[cur]?.forEach { stack.add(it) }
    }
    return false
  }

  /**
   * Validates socket compatibility & cycle safety before inserting a connection.
   * Returns (updatedGraph, errorMessageOrNull).
   */
  fun connectSockets(
    graph: NodeGraph,
    fromNodeId: String,
    fromSocket: String,
    toNodeId: String,
    toSocket: String,
  ): Pair<NodeGraph, String?> {
    val fromNode = graph.nodes.firstOrNull { it.id == fromNodeId } ?: return graph to "Source node missing"
    val toNode = graph.nodes.firstOrNull { it.id == toNodeId } ?: return graph to "Target node missing"
    if (fromSocket !in fromNode.type.outputs) return graph to "Invalid output socket '$fromSocket'"
    if (toSocket !in toNode.type.inputs) return graph to "Invalid input socket '$toSocket'"
    if (wouldCreateCycle(graph, fromNodeId, toNodeId)) return graph to "Connection would create a cycle"
    if (!areSocketsCompatible(fromSocket, toSocket, fromNode.type, toNode.type)) {
      return graph to "Incompatible sockets: $fromSocket → $toSocket"
    }
    val cleaned = graph.connections.filterNot { it.toNodeId == toNodeId && it.toSocket == toSocket }
    val next = cleaned + NodeConnection(
      fromNodeId = fromNodeId,
      fromSocket = fromSocket,
      toNodeId = toNodeId,
      toSocket = toSocket,
    )
    return graph.copy(connections = next) to null
  }

  /** Wraps selected nodes inside a named group frame by setting their groupName and adding a GROUP_FRAME marker. */
  fun groupNodes(graph: NodeGraph, nodeIds: Set<String>, groupName: String): Pair<NodeGraph, String?> {
    val cleanIds = nodeIds.filter { id -> graph.nodes.any { it.id == id && it.type != NodeType.GROUP_FRAME } }.toSet()
    if (cleanIds.isEmpty()) return graph to null
    val label = groupName.trim().ifBlank { "Group ${graph.nodes.count { it.type == NodeType.GROUP_FRAME } + 1}" }
    val targets = graph.nodes.filter { it.id in cleanIds }
    val minX = targets.minOf { it.x } - 22f
    val minY = targets.minOf { it.y } - 34f
    val frameId = "node_grp_${UUID.randomUUID().toString().take(8)}"
    val frame = ShaderNode(
      id = frameId,
      type = NodeType.GROUP_FRAME,
      title = label,
      x = minX,
      y = minY,
      groupName = label,
    )
    val updated = graph.nodes.map { n ->
      if (n.id in cleanIds) n.copy(groupName = label) else n
    }
    return graph.copy(nodes = listOf(frame) + updated) to frameId
  }

  fun ungroupNodes(graph: NodeGraph, groupName: String): NodeGraph {
    val kept = graph.nodes.filterNot { it.type == NodeType.GROUP_FRAME && (it.groupName == groupName || it.title == groupName) }
      .map { n -> if (n.groupName == groupName) n.copy(groupName = null) else n }
    return graph.copy(nodes = kept)
  }

  /**
   * Assigns a materialId to specific triangle face indices of a mesh by splitting those faces
   * into a dedicated MeshPrimitive slot so the live GLES 2.0 viewport renders multi-material faces.
   */
  fun splitFacesToMaterial(
    primitives: List<MeshPrimitive>,
    selectedFaces: Set<Int>,
    targetMaterialId: String,
    primaryMaterialId: String? = null,
  ): List<MeshPrimitive> {
    if (primitives.isEmpty() || selectedFaces.isEmpty()) return primitives
    val out = mutableListOf<MeshPrimitive>()
    var faceOffset = 0
    for (prim in primitives) {
      val triCount = prim.triangleCount
      val localSelected = ArrayList<Int>()
      val localRemaining = ArrayList<Int>()
      for (t in 0 until triCount) {
        val globalFace = faceOffset + t
        val i0 = prim.indices[t * 3]
        val i1 = prim.indices[t * 3 + 1]
        val i2 = prim.indices[t * 3 + 2]
        if (globalFace in selectedFaces) {
          localSelected.add(i0); localSelected.add(i1); localSelected.add(i2)
        } else {
          localRemaining.add(i0); localRemaining.add(i1); localRemaining.add(i2)
        }
      }
      faceOffset += triCount
      if (localSelected.isEmpty()) {
        out.add(prim)
      } else if (localRemaining.isEmpty()) {
        out.add(prim.copy(materialId = targetMaterialId))
      } else {
        out.add(
          prim.copy(
            id = "prim_${UUID.randomUUID().toString().take(8)}",
            indices = localRemaining.toIntArray(),
            materialId = prim.materialId ?: primaryMaterialId,
          )
        )
        out.add(
          prim.copy(
            id = "prim_mat_${UUID.randomUUID().toString().take(8)}",
            indices = localSelected.toIntArray(),
            materialId = targetMaterialId,
          )
        )
      }
    }
    return out
  }

  fun applyGeometryDisplacement(prim: MeshPrimitive, strength: Float, freq: Float): MeshPrimitive {
    if (kotlin.math.abs(strength) < 0.002f) return prim
    val pos = prim.positions.copyOf()
    val norm = prim.normals
    if (norm.size < pos.size) return prim
    for (i in 0 until prim.vertexCount) {
      val b = i * 3
      val x = pos[b]; val y = pos[b + 1]; val z = pos[b + 2]
      val wave = sin((x * freq + z * freq * 0.7f).toDouble()).toFloat() * strength
      pos[b] = x + norm[b] * wave
      pos[b + 1] = y + norm[b + 1] * wave
      pos[b + 2] = z + norm[b + 2] * wave
    }
    return prim.copy(
      id = "prim_node_geo_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = SculptEngine.recomputeVertexNormals(pos, prim.indices, prim.vertexCount),
      bounds = AABB.fromPositions(pos),
    )
  }

  fun serializeToJson(graph: NodeGraph): String {
    val root = JSONObject()
    root.put("name", graph.name)
    val nodesArr = JSONArray()
    for (n in graph.nodes) {
      val o = JSONObject()
      o.put("id", n.id)
      o.put("type", n.type.name)
      o.put("title", n.title)
      o.put("x", n.x.toDouble())
      o.put("y", n.y.toDouble())
      o.put("value", n.value.toDouble())
      o.put("secondaryValue", n.secondaryValue.toDouble())
      o.put("color", JSONArray(listOf(n.colorRgb[0], n.colorRgb[1], n.colorRgb[2])))
      o.put("colorB", JSONArray(listOf(n.secondaryColorRgb[0], n.secondaryColorRgb[1], n.secondaryColorRgb[2])))
      o.put("mathOp", n.mathOp.name)
      if (n.textureId != null) o.put("textureId", n.textureId)
      if (n.groupName != null) o.put("groupName", n.groupName)
      nodesArr.put(o)
    }
    root.put("nodes", nodesArr)
    val connsArr = JSONArray()
    for (c in graph.connections) {
      val o = JSONObject()
      o.put("id", c.id)
      o.put("fromNodeId", c.fromNodeId)
      o.put("fromSocket", c.fromSocket)
      o.put("toNodeId", c.toNodeId)
      o.put("toSocket", c.toSocket)
      connsArr.put(o)
    }
    root.put("connections", connsArr)
    return root.toString(2)
  }

  fun deserializeFromJson(jsonStr: String): NodeGraph? {
    return try {
      val root = JSONObject(jsonStr)
      val nodesArr = root.getJSONArray("nodes")
      val nodes = mutableListOf<ShaderNode>()
      for (i in 0 until nodesArr.length()) {
        val o = nodesArr.getJSONObject(i)
        val col = o.optJSONArray("color")
        val rgb = if (col != null && col.length() >= 3) {
          floatArrayOf(col.getDouble(0).toFloat(), col.getDouble(1).toFloat(), col.getDouble(2).toFloat())
        } else floatArrayOf(0.8f, 0.8f, 0.8f)
        val colB = o.optJSONArray("colorB")
        val rgbB = if (colB != null && colB.length() >= 3) {
          floatArrayOf(colB.getDouble(0).toFloat(), colB.getDouble(1).toFloat(), colB.getDouble(2).toFloat())
        } else floatArrayOf(0.14f, 0.17f, 0.24f)
        nodes.add(
          ShaderNode(
            id = o.getString("id"),
            type = NodeType.valueOf(o.getString("type")),
            title = o.optString("title", "Node"),
            x = o.optDouble("x", 0.0).toFloat(),
            y = o.optDouble("y", 0.0).toFloat(),
            value = o.optDouble("value", 0.5).toFloat(),
            secondaryValue = o.optDouble("secondaryValue", 0.0).toFloat(),
            colorRgb = rgb,
            secondaryColorRgb = rgbB,
            mathOp = runCatching { MathOp.valueOf(o.optString("mathOp", MathOp.MULTIPLY.name)) }.getOrDefault(MathOp.MULTIPLY),
            textureId = if (o.has("textureId") && !o.isNull("textureId")) o.getString("textureId") else null,
            groupName = if (o.has("groupName") && !o.isNull("groupName")) o.getString("groupName") else null,
          )
        )
      }
      val connsArr = root.getJSONArray("connections")
      val conns = mutableListOf<NodeConnection>()
      for (i in 0 until connsArr.length()) {
        val o = connsArr.getJSONObject(i)
        conns.add(
          NodeConnection(
            id = o.optString("id", "c_$i"),
            fromNodeId = o.getString("fromNodeId"),
            fromSocket = o.getString("fromSocket"),
            toNodeId = o.getString("toNodeId"),
            toSocket = o.getString("toSocket"),
          )
        )
      }
      NodeGraph(name = root.optString("name", "Loaded Graph"), nodes = nodes, connections = conns)
    } catch (_: Throwable) {
      null
    }
  }
}

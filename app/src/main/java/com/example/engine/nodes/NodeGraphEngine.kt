package com.example.engine.nodes

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.sculpt.SculptEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.sin

enum class NodeCategory(val label: String) {
  INPUT("Input"),
  COLOR("Color"),
  MATH("Math"),
  GEOMETRY("Geometry"),
  OUTPUT("Output"),
  GROUP("Group"),
}

enum class NodeType(
  val title: String,
  val category: NodeCategory,
  val inputs: List<String>,
  val outputs: List<String>,
) {
  COLOR_INPUT("Color", NodeCategory.COLOR, emptyList(), listOf("Color")),
  VALUE_INPUT("Value", NodeCategory.INPUT, emptyList(), listOf("Val")),
  TEXTURE_INPUT("Texture", NodeCategory.INPUT, emptyList(), listOf("Color")),
  MATH_NODE("Math", NodeCategory.MATH, listOf("A", "B"), listOf("Out")),
  COLOR_MIX("Mix Color", NodeCategory.COLOR, listOf("A", "B", "Fac"), listOf("Color")),
  GEOMETRY_DISPLACE("Geo Displace", NodeCategory.GEOMETRY, listOf("Strength", "Freq"), listOf("Geo")),
  MATERIAL_OUTPUT("Material Out", NodeCategory.OUTPUT, listOf("Base Color", "Metallic", "Roughness", "Opacity", "Emission", "Geo"), emptyList()),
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
      colorRgb.contentEquals(other.colorRgb) &&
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
    const val ID_DISPLACE = "node_geo_disp"
    const val ID_OUTPUT = "node_mat_out"

    fun defaultNodes(): List<ShaderNode> = listOf(
      ShaderNode(id = ID_COLOR, type = NodeType.COLOR_INPUT, title = "Base Albedo", x = 30f, y = 40f, colorRgb = floatArrayOf(0.78f, 0.80f, 0.84f)),
      ShaderNode(id = ID_METAL, type = NodeType.VALUE_INPUT, title = "Metallic", x = 30f, y = 190f, value = 0.22f),
      ShaderNode(id = ID_ROUGH, type = NodeType.VALUE_INPUT, title = "Roughness", x = 30f, y = 310f, value = 0.42f),
      ShaderNode(id = ID_DISPLACE, type = NodeType.GEOMETRY_DISPLACE, title = "Wave Displace", x = 280f, y = 310f, value = 0.0f),
      ShaderNode(id = ID_OUTPUT, type = NodeType.MATERIAL_OUTPUT, title = "Material Output", x = 520f, y = 120f),
    )

    fun defaultConnections(): List<NodeConnection> = listOf(
      NodeConnection(id = "c_col", fromNodeId = ID_COLOR, fromSocket = "Color", toNodeId = ID_OUTPUT, toSocket = "Base Color"),
      NodeConnection(id = "c_met", fromNodeId = ID_METAL, fromSocket = "Val", toNodeId = ID_OUTPUT, toSocket = "Metallic"),
      NodeConnection(id = "c_rgh", fromNodeId = ID_ROUGH, fromSocket = "Val", toNodeId = ID_OUTPUT, toSocket = "Roughness"),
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
  val displaceStrength: Float,
  val displaceFrequency: Float,
)

/**
 * Cycle-safe DAG evaluator for Shader, Material, Texture, Color, Math, and Geometry nodes.
 */
object NodeGraphEngine {

  fun evaluate(graph: NodeGraph, baseMaterial: MaterialData): NodeEvalResult {
    val nodeMap = graph.nodes.associateBy { it.id }
    val outNode = graph.nodes.firstOrNull { it.type == NodeType.MATERIAL_OUTPUT }
      ?: return NodeEvalResult(
        baseColor = baseMaterial.baseColor.copyOf(),
        metallic = baseMaterial.metallic,
        roughness = baseMaterial.roughness,
        opacity = baseMaterial.opacity,
        emissive = baseMaterial.emissive.copyOf(),
        textureId = baseMaterial.baseColorTextureId,
        displaceStrength = 0f,
        displaceFrequency = 2.5f,
      )

    fun incoming(nodeId: String, socket: String): NodeConnection? =
      graph.connections.lastOrNull { it.toNodeId == nodeId && it.toSocket == socket }

    fun evalFloat(nodeId: String, visiting: MutableSet<String>): Float {
      if (!visiting.add(nodeId)) return 0f
      val node = nodeMap[nodeId] ?: return 0f
      val res = when (node.type) {
        NodeType.VALUE_INPUT, NodeType.GEOMETRY_DISPLACE -> node.value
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
      val node = nodeMap[nodeId] ?: return floatArrayOf(0.5f, 0.5f, 0.5f)
      val res = when (node.type) {
        NodeType.COLOR_INPUT -> node.colorRgb.copyOf()
        NodeType.VALUE_INPUT -> floatArrayOf(node.value, node.value, node.value)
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

    fun findTextureId(nodeId: String, depth: Int = 0): String? {
      if (depth > 8) return null
      val node = nodeMap[nodeId] ?: return null
      if (node.type == NodeType.TEXTURE_INPUT) return node.textureId
      return graph.connections.firstOrNull { it.toNodeId == nodeId }?.let { findTextureId(it.fromNodeId, depth + 1) }
    }

    val colConn = incoming(outNode.id, "Base Color")
    val rgb = colConn?.let { evalColor(it.fromNodeId, mutableSetOf()) } ?: floatArrayOf(
      baseMaterial.baseColor.getOrElse(0) { 0.76f },
      baseMaterial.baseColor.getOrElse(1) { 0.78f },
      baseMaterial.baseColor.getOrElse(2) { 0.82f },
    )
    val texId = colConn?.let { findTextureId(it.fromNodeId) } ?: baseMaterial.baseColorTextureId
    val metal = incoming(outNode.id, "Metallic")?.let { evalFloat(it.fromNodeId, mutableSetOf()) }?.coerceIn(0f, 1f) ?: baseMaterial.metallic
    val rough = incoming(outNode.id, "Roughness")?.let { evalFloat(it.fromNodeId, mutableSetOf()) }?.coerceIn(0.06f, 1f) ?: baseMaterial.roughness
    val opacity = incoming(outNode.id, "Opacity")?.let { evalFloat(it.fromNodeId, mutableSetOf()) }?.coerceIn(0.05f, 1f) ?: baseMaterial.opacity
    val emission = incoming(outNode.id, "Emission")?.let { evalColor(it.fromNodeId, mutableSetOf()) } ?: baseMaterial.emissive.copyOf()

    val geoConn = incoming(outNode.id, "Geo")
    val geoNode = geoConn?.let { nodeMap[it.fromNodeId] }?.takeIf { it.type == NodeType.GEOMETRY_DISPLACE }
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
        opacity,
      ),
      metallic = metal,
      roughness = rough,
      opacity = opacity,
      emissive = floatArrayOf(
        emission.getOrElse(0) { 0f }.coerceIn(0f, 2f),
        emission.getOrElse(1) { 0f }.coerceIn(0f, 2f),
        emission.getOrElse(2) { 0f }.coerceIn(0f, 2f),
      ),
      textureId = texId,
      displaceStrength = dispStrength.coerceIn(-0.6f, 0.6f),
      displaceFrequency = dispFreq,
    )
  }

  /** Applies procedural Geometry Displace node output to an object's mesh vertices. */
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
      o.put("color", JSONArray(listOf(n.colorRgb[0], n.colorRgb[1], n.colorRgb[2])))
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
        nodes.add(
          ShaderNode(
            id = o.getString("id"),
            type = NodeType.valueOf(o.getString("type")),
            title = o.optString("title", "Node"),
            x = o.optDouble("x", 0.0).toFloat(),
            y = o.optDouble("y", 0.0).toFloat(),
            value = o.optDouble("value", 0.5).toFloat(),
            colorRgb = rgb,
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

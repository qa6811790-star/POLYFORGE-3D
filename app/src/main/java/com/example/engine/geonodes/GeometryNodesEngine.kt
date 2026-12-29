package com.example.engine.geonodes

import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.PrimitiveKind
import com.example.engine.sculpt.SculptEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class GeoNodeCategory(val label: String) {
  IO("Input/Output"),
  PRIMITIVE("Primitive"),
  GEOMETRY("Geometry"),
  INSTANCE("Instances"),
  MESH("Mesh Ops"),
  CURVE("Curve"),
  ATTRIBUTE("Attributes"),
  GROUP("Group"),
}

enum class GeoSocketType {
  GEOMETRY,
  POINTS,
  INSTANCES,
  CURVE,
  FLOAT,
  VECTOR,
  STRING,
}

enum class GeoNodeType(
  val title: String,
  val category: GeoNodeCategory,
  val inputs: List<Pair<String, GeoSocketType>>,
  val outputs: List<Pair<String, GeoSocketType>>,
  val supportNote: String? = null,
) {
  GROUP_INPUT(
    "Group Input",
    GeoNodeCategory.IO,
    emptyList(),
    listOf("Geometry" to GeoSocketType.GEOMETRY),
  ),
  GROUP_OUTPUT(
    "Group Output",
    GeoNodeCategory.IO,
    listOf("Geometry" to GeoSocketType.GEOMETRY),
    emptyList(),
  ),
  MESH_PRIMITIVE(
    "Mesh Primitive",
    GeoNodeCategory.PRIMITIVE,
    listOf("Size" to GeoSocketType.FLOAT),
    listOf("Mesh" to GeoSocketType.GEOMETRY),
  ),
  TRANSFORM_GEOMETRY(
    "Transform Geo",
    GeoNodeCategory.GEOMETRY,
    listOf("Geometry" to GeoSocketType.GEOMETRY, "Translation" to GeoSocketType.VECTOR, "Scale" to GeoSocketType.FLOAT),
    listOf("Geometry" to GeoSocketType.GEOMETRY),
  ),
  JOIN_GEOMETRY(
    "Join Geometry",
    GeoNodeCategory.GEOMETRY,
    listOf("Geo A" to GeoSocketType.GEOMETRY, "Geo B" to GeoSocketType.GEOMETRY),
    listOf("Geometry" to GeoSocketType.GEOMETRY),
  ),
  SEPARATE_GEOMETRY(
    "Separate Geo",
    GeoNodeCategory.GEOMETRY,
    listOf("Geometry" to GeoSocketType.GEOMETRY, "Threshold" to GeoSocketType.FLOAT),
    listOf("Selection" to GeoSocketType.GEOMETRY, "Inverted" to GeoSocketType.GEOMETRY),
  ),
  DISTRIBUTE_POINTS_ON_FACES(
    "Distribute Points",
    GeoNodeCategory.INSTANCE,
    listOf("Mesh" to GeoSocketType.GEOMETRY, "Density" to GeoSocketType.FLOAT),
    listOf("Points" to GeoSocketType.POINTS),
  ),
  INSTANCE_ON_POINTS(
    "Instance on Points",
    GeoNodeCategory.INSTANCE,
    listOf("Points" to GeoSocketType.POINTS, "Instance" to GeoSocketType.GEOMETRY, "Scale" to GeoSocketType.FLOAT),
    listOf("Instances" to GeoSocketType.INSTANCES),
  ),
  REALIZE_INSTANCES(
    "Realize Instances",
    GeoNodeCategory.INSTANCE,
    listOf("Instances" to GeoSocketType.INSTANCES),
    listOf("Geometry" to GeoSocketType.GEOMETRY),
  ),
  DELETE_GEOMETRY(
    "Delete Geo",
    GeoNodeCategory.MESH,
    listOf("Geometry" to GeoSocketType.GEOMETRY, "Threshold" to GeoSocketType.FLOAT),
    listOf("Geometry" to GeoSocketType.GEOMETRY),
  ),
  SUBDIVIDE_MESH(
    "Subdivide Mesh",
    GeoNodeCategory.MESH,
    listOf("Mesh" to GeoSocketType.GEOMETRY, "Level" to GeoSocketType.FLOAT),
    listOf("Mesh" to GeoSocketType.GEOMETRY),
  ),
  SET_POSITION(
    "Set Position",
    GeoNodeCategory.MESH,
    listOf("Geometry" to GeoSocketType.GEOMETRY, "Offset" to GeoSocketType.VECTOR, "Amplitude" to GeoSocketType.FLOAT),
    listOf("Geometry" to GeoSocketType.GEOMETRY),
  ),
  SET_MATERIAL(
    "Set Material",
    GeoNodeCategory.MESH,
    listOf("Geometry" to GeoSocketType.GEOMETRY),
    listOf("Geometry" to GeoSocketType.GEOMETRY),
  ),
  MESH_TO_CURVE(
    "Mesh to Curve",
    GeoNodeCategory.CURVE,
    listOf("Mesh" to GeoSocketType.GEOMETRY),
    listOf("Curve" to GeoSocketType.CURVE),
    supportNote = "Extracts unique edge polylines from mesh topology",
  ),
  CURVE_TO_MESH(
    "Curve to Mesh",
    GeoNodeCategory.CURVE,
    listOf("Curve" to GeoSocketType.CURVE, "Radius" to GeoSocketType.FLOAT),
    listOf("Mesh" to GeoSocketType.GEOMETRY),
    supportNote = "Sweeps a radial tube profile along polyline segments",
  ),
  MATH_FIELD(
    "Math Field",
    GeoNodeCategory.ATTRIBUTE,
    listOf("A" to GeoSocketType.FLOAT, "B" to GeoSocketType.FLOAT),
    listOf("Value" to GeoSocketType.FLOAT),
  ),
  ATTRIBUTE_RANDOMIZE(
    "Random Field",
    GeoNodeCategory.ATTRIBUTE,
    listOf("Min" to GeoSocketType.FLOAT, "Max" to GeoSocketType.FLOAT),
    listOf("Value" to GeoSocketType.FLOAT),
  ),
  GROUP_NODE(
    "Node Group",
    GeoNodeCategory.GROUP,
    listOf("Geometry" to GeoSocketType.GEOMETRY),
    listOf("Geometry" to GeoSocketType.GEOMETRY),
    supportNote = "Applies a saved reusable Geometry Node group",
  ),
}

enum class GeoMathOp(val label: String) {
  ADD("Add"),
  SUB("Sub"),
  MUL("Mul"),
  SIN("Sin"),
  CLAMP("Clamp"),
}

enum class GeoSeparateAxis(val label: String) {
  X("X"),
  Y("Y"),
  Z("Z"),
  NORMAL_Y("Normal Y"),
}

data class GeoNode(
  val id: String = "gnode_${UUID.randomUUID().toString().take(8)}",
  val type: GeoNodeType,
  val title: String = type.title,
  val x: Float = 0f,
  val y: Float = 0f,
  val value: Float = 1.0f,
  val secondaryValue: Float = 0.0f,
  val vector: Vec3 = Vec3.ZERO,
  val rotationDeg: Vec3 = Vec3.ZERO,
  val seed: Int = 42,
  val primitiveKind: PrimitiveKind = PrimitiveKind.CUBE,
  val materialId: String? = null,
  val mathOp: GeoMathOp = GeoMathOp.ADD,
  val separateAxis: GeoSeparateAxis = GeoSeparateAxis.Y,
  val groupName: String? = null,
)

data class GeoConnection(
  val id: String = "gconn_${UUID.randomUUID().toString().take(8)}",
  val fromNodeId: String,
  val fromSocket: String,
  val toNodeId: String,
  val toSocket: String,
)

data class GeoNodeGraph(
  val name: String = "Geometry Nodes",
  val nodes: List<GeoNode> = defaultNodes(),
  val connections: List<GeoConnection> = defaultConnections(),
) {
  companion object {
    const val ID_IN = "gnode_input"
    const val ID_OUT = "gnode_output"

    fun defaultNodes(): List<GeoNode> = listOf(
      GeoNode(id = ID_IN, type = GeoNodeType.GROUP_INPUT, title = "Group Input", x = 30f, y = 120f),
      GeoNode(id = ID_OUT, type = GeoNodeType.GROUP_OUTPUT, title = "Group Output", x = 490f, y = 120f),
    )

    fun defaultConnections(): List<GeoConnection> = listOf(
      GeoConnection(id = "gc_default", fromNodeId = ID_IN, fromSocket = "Geometry", toNodeId = ID_OUT, toSocket = "Geometry"),
    )

    fun scatterPreset(): GeoNodeGraph {
      val nIn = GeoNode(id = ID_IN, type = GeoNodeType.GROUP_INPUT, title = "Group Input", x = 20f, y = 80f)
      val nDist = GeoNode(id = "g_dist", type = GeoNodeType.DISTRIBUTE_POINTS_ON_FACES, title = "Distribute Points", x = 210f, y = 40f, value = 12f, seed = 7)
      val nPrim = GeoNode(id = "g_prim", type = GeoNodeType.MESH_PRIMITIVE, title = "Cone Instance", x = 210f, y = 210f, value = 0.28f, primitiveKind = PrimitiveKind.CONE)
      val nInst = GeoNode(id = "g_inst", type = GeoNodeType.INSTANCE_ON_POINTS, title = "Instance on Points", x = 410f, y = 90f, value = 0.35f)
      val nReal = GeoNode(id = "g_real", type = GeoNodeType.REALIZE_INSTANCES, title = "Realize Instances", x = 610f, y = 90f)
      val nJoin = GeoNode(id = "g_join", type = GeoNodeType.JOIN_GEOMETRY, title = "Join Geometry", x = 800f, y = 140f)
      val nOut = GeoNode(id = ID_OUT, type = GeoNodeType.GROUP_OUTPUT, title = "Group Output", x = 990f, y = 140f)
      return GeoNodeGraph(
        name = "Face Scatter",
        nodes = listOf(nIn, nDist, nPrim, nInst, nReal, nJoin, nOut),
        connections = listOf(
          GeoConnection("c1", nIn.id, "Geometry", nDist.id, "Mesh"),
          GeoConnection("c2", nDist.id, "Points", nInst.id, "Points"),
          GeoConnection("c3", nPrim.id, "Mesh", nInst.id, "Instance"),
          GeoConnection("c4", nInst.id, "Instances", nReal.id, "Instances"),
          GeoConnection("c5", nIn.id, "Geometry", nJoin.id, "Geo A"),
          GeoConnection("c6", nReal.id, "Geometry", nJoin.id, "Geo B"),
          GeoConnection("c7", nJoin.id, "Geometry", nOut.id, "Geometry"),
        ),
      )
    }
  }
}

data class GeoNodeGroup(
  val id: String = "ggrp_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val graph: GeoNodeGraph,
)

data class GeoPoint(
  val position: Vec3,
  val normal: Vec3,
  val scale: Float = 1f,
)

data class GeoInstanceBatch(
  val prototype: List<MeshPrimitive>,
  val matrices: List<FloatArray>,
)

data class GeoCurve(
  val polylines: List<List<Vec3>>,
)

sealed class GeometryValue {
  data class MeshVal(val primitives: List<MeshPrimitive>) : GeometryValue()
  data class PointsVal(val points: List<GeoPoint>) : GeometryValue()
  data class InstancesVal(val batch: GeoInstanceBatch) : GeometryValue()
  data class CurveVal(val curve: GeoCurve) : GeometryValue()
  data class FloatVal(val value: Float) : GeometryValue()
  data class VectorVal(val value: Vec3) : GeometryValue()
  data object Empty : GeometryValue()
}

data class GeoEvalStats(
  val vertexCount: Int,
  val triangleCount: Int,
  val pointCount: Int,
  val instanceCount: Int,
  val curveSegments: Int,
)

data class GeoEvalResult(
  val primitives: List<MeshPrimitive>,
  val points: List<GeoPoint>,
  val instances: Int,
  val curveSegments: Int,
  val warnings: List<String>,
  val stats: GeoEvalStats,
)

/**
 * Step 36: Modular, cycle-safe Geometry Nodes DAG evaluator generating real editable MeshPrimitives.
 * Enforces vertex/triangle/instance budgets to prevent OOM on mobile devices.
 */
object GeometryNodesEngine {
  const val MAX_TRIANGLES = 48_000
  const val MAX_POINTS = 500
  const val MAX_INSTANCES = 180
  const val MAX_CURVE_SEGMENTS = 600
  private const val MAX_DEPTH = 20

  fun wouldCreateCycle(graph: GeoNodeGraph, fromNodeId: String, toNodeId: String): Boolean {
    if (fromNodeId == toNodeId) return true
    val adj = graph.connections.groupBy({ it.fromNodeId }, { it.toNodeId })
    val visited = mutableSetOf<String>()
    val stack = ArrayDeque<String>()
    stack.add(toNodeId)
    while (stack.isNotEmpty()) {
      val cur = stack.removeLast()
      if (cur == fromNodeId) return true
      if (!visited.add(cur)) continue
      adj[cur]?.forEach { stack.add(it) }
    }
    return false
  }

  fun areSocketsCompatible(fromType: GeoSocketType, toType: GeoSocketType): Boolean = when {
    fromType == toType -> true
    fromType == GeoSocketType.INSTANCES && toType == GeoSocketType.GEOMETRY -> true
    fromType == GeoSocketType.CURVE && toType == GeoSocketType.GEOMETRY -> true
    fromType == GeoSocketType.FLOAT && toType == GeoSocketType.VECTOR -> true
    else -> false
  }

  fun connectSockets(
    graph: GeoNodeGraph,
    fromNodeId: String,
    fromSocket: String,
    toNodeId: String,
    toSocket: String,
  ): Pair<GeoNodeGraph, String?> {
    val from = graph.nodes.firstOrNull { it.id == fromNodeId } ?: return graph to "Source node not found"
    val to = graph.nodes.firstOrNull { it.id == toNodeId } ?: return graph to "Target node not found"
    val fSock = from.type.outputs.firstOrNull { it.first == fromSocket } ?: return graph to "Invalid output socket"
    val tSock = to.type.inputs.firstOrNull { it.first == toSocket } ?: return graph to "Invalid input socket"
    if (wouldCreateCycle(graph, fromNodeId, toNodeId)) return graph to "Cycle rejected"
    if (!areSocketsCompatible(fSock.second, tSock.second)) {
      return graph to "Incompatible socket types (${fSock.second.name} → ${tSock.second.name})"
    }
    val next = graph.connections.filterNot { it.toNodeId == toNodeId && it.toSocket == toSocket } +
      GeoConnection(fromNodeId = fromNodeId, fromSocket = fromSocket, toNodeId = toNodeId, toSocket = toSocket)
    return graph.copy(connections = next) to null
  }

  fun duplicateNode(graph: GeoNodeGraph, nodeId: String): Pair<GeoNodeGraph, String?> {
    val target = graph.nodes.firstOrNull { it.id == nodeId } ?: return graph to null
    if (target.type == GeoNodeType.GROUP_INPUT || target.type == GeoNodeType.GROUP_OUTPUT) return graph to null
    val copy = target.copy(
      id = "gnode_${UUID.randomUUID().toString().take(8)}",
      title = "${target.title} Copy",
      x = target.x + 36f,
      y = target.y + 36f,
    )
    return graph.copy(nodes = graph.nodes + copy) to copy.id
  }

  fun evaluate(
    graph: GeoNodeGraph,
    inputPrimitives: List<MeshPrimitive>,
    savedGroups: Map<String, GeoNodeGroup> = emptyMap(),
  ): GeoEvalResult {
    val nodeMap = graph.nodes.associateBy { it.id }
    val outNode = graph.nodes.firstOrNull { it.type == GeoNodeType.GROUP_OUTPUT }
      ?: return GeoEvalResult(
        primitives = inputPrimitives,
        points = emptyList(),
        instances = 0,
        curveSegments = 0,
        warnings = listOf("No Group Output node present; returning input geometry unchanged."),
        stats = statsOf(inputPrimitives, 0, 0, 0),
      )

    val warnings = LinkedHashSet<String>()
    var lastPoints: List<GeoPoint> = emptyList()
    var lastInstanceCount = 0
    var lastCurveSegs = 0

    fun incoming(nodeId: String, socket: String): GeoConnection? =
      graph.connections.lastOrNull { it.toNodeId == nodeId && it.toSocket == socket }

    fun asMesh(v: GeometryValue): List<MeshPrimitive> = when (v) {
      is GeometryValue.MeshVal -> v.primitives
      is GeometryValue.InstancesVal -> {
        warnings.add("Instances auto-realized for mesh output")
        realizeInstances(v.batch, warnings)
      }
      is GeometryValue.CurveVal -> {
        warnings.add("Curve auto-converted to mesh tube (radius 0.03)")
        curveToMesh(v.curve, 0.03f, warnings)
      }
      else -> emptyList()
    }

    fun evalNode(
      nodeId: String,
      outputSocket: String,
      visiting: MutableSet<String>,
      depth: Int,
    ): GeometryValue {
      if (depth > MAX_DEPTH || !visiting.add(nodeId)) {
        warnings.add("Cycle or max depth hit at node '$nodeId'")
        return GeometryValue.Empty
      }
      val node = nodeMap[nodeId] ?: run {
        visiting.remove(nodeId)
        return GeometryValue.Empty
      }
      node.type.supportNote?.let { warnings.add(it) }

      val result: GeometryValue = when (node.type) {
        GeoNodeType.GROUP_INPUT -> GeometryValue.MeshVal(inputPrimitives)
        GeoNodeType.GROUP_OUTPUT -> {
          val c = incoming(node.id, "Geometry")
          if (c != null) evalNode(c.fromNodeId, c.fromSocket, visiting, depth + 1) else GeometryValue.MeshVal(inputPrimitives)
        }
        GeoNodeType.MESH_PRIMITIVE -> {
          val size = incoming(node.id, "Size")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value
          val safeSize = size.coerceIn(0.05f, 12f)
          val raw = PrimitiveGeometry.createPrimitive(node.primitiveKind, node.materialId)
          GeometryValue.MeshVal(listOf(scalePrimitive(raw, safeSize)))
        }
        GeoNodeType.TRANSFORM_GEOMETRY -> {
          val geo = incoming(node.id, "Geometry")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val trans = incoming(node.id, "Translation")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.VectorVal)?.value }
            ?: node.vector
          val scale = incoming(node.id, "Scale")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value.coerceIn(0.05f, 10f)
          val mat = Mat4.fromTRS(trans, node.rotationDeg, Vec3(scale, scale, scale))
          GeometryValue.MeshVal(geo.map { transformPrimitive(it, mat) })
        }
        GeoNodeType.JOIN_GEOMETRY -> {
          val a = incoming(node.id, "Geo A")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val b = incoming(node.id, "Geo B")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          GeometryValue.MeshVal(capTriangles(a + b, warnings))
        }
        GeoNodeType.SEPARATE_GEOMETRY -> {
          val geo = incoming(node.id, "Geometry")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val thresh = incoming(node.id, "Threshold")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value
          val keepSelected = outputSocket != "Inverted"
          GeometryValue.MeshVal(filterFaces(geo, node.separateAxis, thresh, keepSelected))
        }
        GeoNodeType.DISTRIBUTE_POINTS_ON_FACES -> {
          val mesh = incoming(node.id, "Mesh")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val density = incoming(node.id, "Density")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value
          val pts = distributePointsOnFaces(mesh, density.coerceIn(0.1f, 80f), node.seed, warnings)
          lastPoints = pts
          GeometryValue.PointsVal(pts)
        }
        GeoNodeType.INSTANCE_ON_POINTS -> {
          val pts = incoming(node.id, "Points")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.PointsVal)?.points }
            ?: emptyList()
          val proto = incoming(node.id, "Instance")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: listOf(PrimitiveGeometry.createCube(0.25f))
          val scale = incoming(node.id, "Scale")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value.coerceIn(0.05f, 5f)
          val capped = if (pts.size > MAX_INSTANCES) {
            warnings.add("Instance count capped to $MAX_INSTANCES (requested ${pts.size})")
            pts.take(MAX_INSTANCES)
          } else pts
          val rng = Random(node.seed.toLong())
          val mats = capped.map { p ->
            val rotY = rng.nextFloat() * 360f
            val s = scale * (0.75f + rng.nextFloat() * 0.5f) * p.scale
            Mat4.fromTRS(p.position, Vec3(0f, rotY, 0f), Vec3(s, s, s))
          }
          lastInstanceCount = mats.size
          GeometryValue.InstancesVal(GeoInstanceBatch(proto, mats))
        }
        GeoNodeType.REALIZE_INSTANCES -> {
          val instVal = incoming(node.id, "Instances")
            ?.let { evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) }
          when (instVal) {
            is GeometryValue.InstancesVal -> GeometryValue.MeshVal(realizeInstances(instVal.batch, warnings))
            is GeometryValue.MeshVal -> instVal
            else -> GeometryValue.MeshVal(emptyList())
          }
        }
        GeoNodeType.DELETE_GEOMETRY -> {
          val geo = incoming(node.id, "Geometry")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val thresh = incoming(node.id, "Threshold")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value
          // Delete faces matching predicate (keep inverted set).
          GeometryValue.MeshVal(filterFaces(geo, node.separateAxis, thresh, keepMatching = false))
        }
        GeoNodeType.SUBDIVIDE_MESH -> {
          val geo = incoming(node.id, "Mesh")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val lvl = (incoming(node.id, "Level")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value).toInt().coerceIn(1, 2)
          var out = geo
          repeat(lvl) {
            val projected = out.sumOf { it.triangleCount * 4 }
            if (projected > MAX_TRIANGLES) {
              warnings.add("Subdivide stopped: $projected tris exceeds budget ($MAX_TRIANGLES)")
              return@repeat
            }
            out = out.map { SculptEngine.subdivideUniform(it) }
          }
          GeometryValue.MeshVal(out)
        }
        GeoNodeType.SET_POSITION -> {
          val geo = incoming(node.id, "Geometry")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val offset = incoming(node.id, "Offset")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.VectorVal)?.value }
            ?: node.vector
          val amp = incoming(node.id, "Amplitude")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.secondaryValue
          GeometryValue.MeshVal(geo.map { displacePrimitive(it, offset, amp, node.value.coerceIn(0.5f, 12f)) })
        }
        GeoNodeType.SET_MATERIAL -> {
          val geo = incoming(node.id, "Geometry")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          if (node.materialId == null) {
            warnings.add("Set Material has no material assigned")
            GeometryValue.MeshVal(geo)
          } else {
            GeometryValue.MeshVal(geo.map { it.copy(materialId = node.materialId) })
          }
        }
        GeoNodeType.MESH_TO_CURVE -> {
          val geo = incoming(node.id, "Mesh")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val curve = meshToCurve(geo, warnings)
          lastCurveSegs = curve.polylines.size
          GeometryValue.CurveVal(curve)
        }
        GeoNodeType.CURVE_TO_MESH -> {
          val curveVal = incoming(node.id, "Curve")
            ?.let { evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) } as? GeometryValue.CurveVal
          val radius = (incoming(node.id, "Radius")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value).coerceIn(0.005f, 0.4f)
          val mesh = if (curveVal != null) curveToMesh(curveVal.curve, radius, warnings) else emptyList()
          GeometryValue.MeshVal(mesh)
        }
        GeoNodeType.MATH_FIELD -> {
          val a = incoming(node.id, "A")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value
          val b = incoming(node.id, "B")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.secondaryValue
          val v = when (node.mathOp) {
            GeoMathOp.ADD -> a + b
            GeoMathOp.SUB -> a - b
            GeoMathOp.MUL -> a * b
            GeoMathOp.SIN -> sin(a.toDouble()).toFloat()
            GeoMathOp.CLAMP -> a.coerceIn(0f, 1f)
          }
          GeometryValue.FloatVal(v)
        }
        GeoNodeType.ATTRIBUTE_RANDOMIZE -> {
          val lo = incoming(node.id, "Min")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.value
          val hi = incoming(node.id, "Max")
            ?.let { (evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1) as? GeometryValue.FloatVal)?.value }
            ?: node.secondaryValue.coerceAtLeast(lo + 0.01f)
          val rng = Random(node.seed.toLong())
          GeometryValue.FloatVal(lo + rng.nextFloat() * (hi - lo))
        }
        GeoNodeType.GROUP_NODE -> {
          val geo = incoming(node.id, "Geometry")
            ?.let { asMesh(evalNode(it.fromNodeId, it.fromSocket, visiting, depth + 1)) }
            ?: emptyList()
          val grp = node.groupName?.let { savedGroups[it] }
          if (grp == null) {
            warnings.add("Node Group '${node.groupName ?: "(unset)"}' not found; passing geometry through")
            GeometryValue.MeshVal(geo)
          } else {
            val sub = evaluate(grp.graph, geo, savedGroups - grp.name)
            warnings.addAll(sub.warnings)
            GeometryValue.MeshVal(sub.primitives)
          }
        }
      }
      visiting.remove(nodeId)
      return result
    }

    val outConn = incoming(outNode.id, "Geometry")
    val outVal = if (outConn != null) {
      evalNode(outConn.fromNodeId, outConn.fromSocket, mutableSetOf(), 0)
    } else {
      GeometryValue.MeshVal(inputPrimitives)
    }
    val outPrims = capTriangles(asMesh(outVal), warnings)
    return GeoEvalResult(
      primitives = outPrims,
      points = lastPoints,
      instances = lastInstanceCount,
      curveSegments = lastCurveSegs,
      warnings = warnings.toList(),
      stats = statsOf(outPrims, lastPoints.size, lastInstanceCount, lastCurveSegs),
    )
  }

  private fun statsOf(prims: List<MeshPrimitive>, pts: Int, inst: Int, segs: Int) = GeoEvalStats(
    vertexCount = prims.sumOf { it.vertexCount },
    triangleCount = prims.sumOf { it.triangleCount },
    pointCount = pts,
    instanceCount = inst,
    curveSegments = segs,
  )

  private fun capTriangles(prims: List<MeshPrimitive>, warnings: MutableSet<String>): List<MeshPrimitive> {
    var total = 0
    val out = mutableListOf<MeshPrimitive>()
    for (p in prims) {
      if (total + p.triangleCount > MAX_TRIANGLES) {
        warnings.add("Geometry output capped at $MAX_TRIANGLES triangles")
        break
      }
      out.add(p)
      total += p.triangleCount
    }
    return out
  }

  private fun scalePrimitive(prim: MeshPrimitive, s: Float): MeshPrimitive {
    val pos = FloatArray(prim.positions.size) { prim.positions[it] * s }
    return prim.copy(id = "prim_gp_${UUID.randomUUID().toString().take(8)}", positions = pos, bounds = AABB.fromPositions(pos))
  }

  fun transformPrimitive(prim: MeshPrimitive, mat: FloatArray): MeshPrimitive {
    val vCount = prim.vertexCount
    val pos = FloatArray(prim.positions.size)
    val norm = FloatArray(prim.normals.size)
    for (i in 0 until vCount) {
      val b = i * 3
      val p = Mat4.transformPoint(mat, Vec3(prim.positions[b], prim.positions[b + 1], prim.positions[b + 2]))
      pos[b] = p.x; pos[b + 1] = p.y; pos[b + 2] = p.z
      val nx = prim.normals.getOrElse(b) { 0f }
      val ny = prim.normals.getOrElse(b + 1) { 1f }
      val nz = prim.normals.getOrElse(b + 2) { 0f }
      val rx = mat[0] * nx + mat[4] * ny + mat[8] * nz
      val ry = mat[1] * nx + mat[5] * ny + mat[9] * nz
      val rz = mat[2] * nx + mat[6] * ny + mat[10] * nz
      val len = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-5f)
      norm[b] = rx / len; norm[b + 1] = ry / len; norm[b + 2] = rz / len
    }
    return prim.copy(
      id = "prim_gt_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = norm,
      bounds = AABB.fromPositions(pos),
    )
  }

  private fun displacePrimitive(prim: MeshPrimitive, offset: Vec3, amp: Float, freq: Float): MeshPrimitive {
    val pos = prim.positions.copyOf()
    val norm = prim.normals
    for (i in 0 until prim.vertexCount) {
      val b = i * 3
      var x = pos[b] + offset.x
      var y = pos[b + 1] + offset.y
      var z = pos[b + 2] + offset.z
      if (kotlin.math.abs(amp) > 1e-4f && b + 2 < norm.size) {
        val wave = sin((x * freq + z * freq * 0.7f).toDouble()).toFloat() * amp
        x += norm[b] * wave
        y += norm[b + 1] * wave
        z += norm[b + 2] * wave
      }
      pos[b] = x; pos[b + 1] = y; pos[b + 2] = z
    }
    return prim.copy(
      id = "prim_gd_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = if (kotlin.math.abs(amp) > 1e-4f) SculptEngine.recomputeVertexNormals(pos, prim.indices, prim.vertexCount) else prim.normals,
      bounds = AABB.fromPositions(pos),
    )
  }

  private fun filterFaces(
    prims: List<MeshPrimitive>,
    axis: GeoSeparateAxis,
    threshold: Float,
    keepMatching: Boolean,
  ): List<MeshPrimitive> = prims.mapNotNull { prim ->
    val newIdx = ArrayList<Int>()
    for (t in 0 until prim.triangleCount) {
      val i0 = prim.indices[t * 3]
      val i1 = prim.indices[t * 3 + 1]
      val i2 = prim.indices[t * 3 + 2]
      val metric = when (axis) {
        GeoSeparateAxis.X -> (prim.positions[i0 * 3] + prim.positions[i1 * 3] + prim.positions[i2 * 3]) / 3f
        GeoSeparateAxis.Y -> (prim.positions[i0 * 3 + 1] + prim.positions[i1 * 3 + 1] + prim.positions[i2 * 3 + 1]) / 3f
        GeoSeparateAxis.Z -> (prim.positions[i0 * 3 + 2] + prim.positions[i1 * 3 + 2] + prim.positions[i2 * 3 + 2]) / 3f
        GeoSeparateAxis.NORMAL_Y -> (prim.normals.getOrElse(i0 * 3 + 1) { 0f } + prim.normals.getOrElse(i1 * 3 + 1) { 0f } + prim.normals.getOrElse(i2 * 3 + 1) { 0f }) / 3f
      }
      val matches = metric >= threshold
      if (matches == keepMatching) {
        newIdx.add(i0); newIdx.add(i1); newIdx.add(i2)
      }
    }
    if (newIdx.isEmpty()) null
    else prim.copy(id = "prim_gsep_${UUID.randomUUID().toString().take(8)}", indices = newIdx.toIntArray())
  }

  fun distributePointsOnFaces(
    prims: List<MeshPrimitive>,
    density: Float,
    seed: Int,
    warnings: MutableSet<String> = mutableSetOf(),
  ): List<GeoPoint> {
    if (prims.isEmpty()) return emptyList()
    val rng = Random(seed.toLong())
    val pts = ArrayList<GeoPoint>()
    for (p in prims) {
      for (t in 0 until p.triangleCount) {
        if (pts.size >= MAX_POINTS) {
          warnings.add("Point distribution capped at $MAX_POINTS points")
          return pts
        }
        val i0 = p.indices[t * 3]; val i1 = p.indices[t * 3 + 1]; val i2 = p.indices[t * 3 + 2]
        val v0 = Vec3(p.positions[i0 * 3], p.positions[i0 * 3 + 1], p.positions[i0 * 3 + 2])
        val v1 = Vec3(p.positions[i1 * 3], p.positions[i1 * 3 + 1], p.positions[i1 * 3 + 2])
        val v2 = Vec3(p.positions[i2 * 3], p.positions[i2 * 3 + 1], p.positions[i2 * 3 + 2])
        val cross = (v1 - v0).cross(v2 - v0)
        val area = cross.length() * 0.5f
        val normal = if (area > 1e-5f) cross.normalized() else Vec3.UP
        val expected = area * density
        val count = expected.toInt() + if (rng.nextFloat() < (expected - expected.toInt())) 1 else 0
        repeat(count.coerceAtMost(MAX_POINTS - pts.size)) {
          var r1 = rng.nextFloat()
          var r2 = rng.nextFloat()
          if (r1 + r2 > 1f) { r1 = 1f - r1; r2 = 1f - r2 }
          val w0 = 1f - r1 - r2
          val pos = v0 * w0 + v1 * r1 + v2 * r2
          pts.add(GeoPoint(pos, normal, scale = 0.85f + rng.nextFloat() * 0.3f))
        }
      }
    }
    return pts
  }

  private fun realizeInstances(batch: GeoInstanceBatch, warnings: MutableSet<String>): List<MeshPrimitive> {
    if (batch.prototype.isEmpty() || batch.matrices.isEmpty()) return emptyList()
    val pos = ArrayList<Float>()
    val norm = ArrayList<Float>()
    val uv = ArrayList<Float>()
    val idx = ArrayList<Int>()
    var vOffset = 0
    var triTotal = 0
    val matId = batch.prototype.firstOrNull()?.materialId

    for (mat in batch.matrices) {
      for (proto in batch.prototype) {
        if (triTotal + proto.triangleCount > MAX_TRIANGLES) {
          warnings.add("Realize Instances hit $MAX_TRIANGLES triangle cap")
          return if (idx.isEmpty()) emptyList() else listOf(buildPrim(pos, norm, uv, idx, matId))
        }
        val transformed = transformPrimitive(proto, mat)
        for (f in transformed.positions) pos.add(f)
        for (f in transformed.normals) norm.add(f)
        val pUv = transformed.uvs
        if (pUv != null && pUv.size >= transformed.vertexCount * 2) {
          for (u in 0 until transformed.vertexCount * 2) uv.add(pUv[u])
        } else {
          repeat(transformed.vertexCount * 2) { uv.add(0f) }
        }
        for (i in transformed.indices) idx.add(vOffset + i)
        vOffset += transformed.vertexCount
        triTotal += transformed.triangleCount
      }
    }
    return listOf(buildPrim(pos, norm, uv, idx, matId))
  }

  private fun meshToCurve(prims: List<MeshPrimitive>, warnings: MutableSet<String>): GeoCurve {
    val lines = ArrayList<List<Vec3>>()
    for (p in prims) {
      val edges = p.uniqueEdges(MAX_CURVE_SEGMENTS - lines.size)
      for (e in edges) {
        if (lines.size >= MAX_CURVE_SEGMENTS) {
          warnings.add("Mesh to Curve capped at $MAX_CURVE_SEGMENTS segments")
          return GeoCurve(lines)
        }
        val a = Vec3(p.positions[e.a * 3], p.positions[e.a * 3 + 1], p.positions[e.a * 3 + 2])
        val b = Vec3(p.positions[e.b * 3], p.positions[e.b * 3 + 1], p.positions[e.b * 3 + 2])
        lines.add(listOf(a, b))
      }
    }
    return GeoCurve(lines)
  }

  private fun curveToMesh(curve: GeoCurve, radius: Float, warnings: MutableSet<String>): List<MeshPrimitive> {
    if (curve.polylines.isEmpty()) return emptyList()
    val sides = 6
    val pos = ArrayList<Float>()
    val norm = ArrayList<Float>()
    val uv = ArrayList<Float>()
    val idx = ArrayList<Int>()
    var triCount = 0

    for (line in curve.polylines) {
      if (line.size < 2) continue
      for (s in 0 until line.lastIndex) {
        if (triCount + sides * 2 > MAX_TRIANGLES) {
          warnings.add("Curve to Mesh hit $MAX_TRIANGLES triangle cap")
          return if (idx.isEmpty()) emptyList() else listOf(buildPrim(pos, norm, uv, idx, null))
        }
        val p0 = line[s]
        val p1 = line[s + 1]
        val dir = (p1 - p0).let { if (it.lengthSq() > 1e-6f) it.normalized() else Vec3.UP }
        val ref = if (kotlin.math.abs(dir.y) < 0.9f) Vec3.UP else Vec3.RIGHT
        val uAxis = dir.cross(ref).normalized()
        val vAxis = dir.cross(uAxis).normalized()
        val base = pos.size / 3
        for (k in 0 until sides) {
          val ang = (k.toFloat() / sides) * (2f * PI.toFloat())
          val radial = uAxis * cos(ang) + vAxis * sin(ang)
          val a = p0 + radial * radius
          val b = p1 + radial * radius
          pos.add(a.x); pos.add(a.y); pos.add(a.z)
          norm.add(radial.x); norm.add(radial.y); norm.add(radial.z)
          uv.add(k.toFloat() / sides); uv.add(0f)
          pos.add(b.x); pos.add(b.y); pos.add(b.z)
          norm.add(radial.x); norm.add(radial.y); norm.add(radial.z)
          uv.add(k.toFloat() / sides); uv.add(1f)
        }
        for (k in 0 until sides) {
          val next = (k + 1) % sides
          val a0 = base + k * 2
          val a1 = base + k * 2 + 1
          val b0 = base + next * 2
          val b1 = base + next * 2 + 1
          idx.add(a0); idx.add(b0); idx.add(b1)
          idx.add(a0); idx.add(b1); idx.add(a1)
          triCount += 2
        }
      }
    }
    return if (idx.isEmpty()) emptyList() else listOf(buildPrim(pos, norm, uv, idx, null))
  }

  private fun buildPrim(
    pos: List<Float>,
    norm: List<Float>,
    uv: List<Float>,
    idx: List<Int>,
    materialId: String?,
  ): MeshPrimitive {
    val pa = pos.toFloatArray()
    val na = norm.toFloatArray()
    return MeshPrimitive(
      id = "prim_geo_${UUID.randomUUID().toString().take(8)}",
      positions = pa,
      normals = na,
      uvs = uv.toFloatArray(),
      indices = idx.toIntArray(),
      materialId = materialId,
      bounds = AABB.fromPositions(pa),
    )
  }

  fun serializeGraphToJson(graph: GeoNodeGraph): String {
    val root = JSONObject()
    root.put("name", graph.name)
    val nodesArr = JSONArray()
    for (n in graph.nodes) {
      nodesArr.put(
        JSONObject().apply {
          put("id", n.id)
          put("type", n.type.name)
          put("title", n.title)
          put("x", n.x.toDouble())
          put("y", n.y.toDouble())
          put("value", n.value.toDouble())
          put("secondaryValue", n.secondaryValue.toDouble())
          put("vx", n.vector.x.toDouble())
          put("vy", n.vector.y.toDouble())
          put("vz", n.vector.z.toDouble())
          put("rx", n.rotationDeg.x.toDouble())
          put("ry", n.rotationDeg.y.toDouble())
          put("rz", n.rotationDeg.z.toDouble())
          put("seed", n.seed)
          put("primitiveKind", n.primitiveKind.name)
          if (n.materialId != null) put("materialId", n.materialId)
          put("mathOp", n.mathOp.name)
          put("separateAxis", n.separateAxis.name)
          if (n.groupName != null) put("groupName", n.groupName)
        }
      )
    }
    root.put("nodes", nodesArr)
    val connsArr = JSONArray()
    for (c in graph.connections) {
      connsArr.put(
        JSONObject().apply {
          put("id", c.id)
          put("fromNodeId", c.fromNodeId)
          put("fromSocket", c.fromSocket)
          put("toNodeId", c.toNodeId)
          put("toSocket", c.toSocket)
        }
      )
    }
    root.put("connections", connsArr)
    return root.toString(2)
  }

  fun deserializeGraphFromJson(jsonStr: String): GeoNodeGraph? = runCatching {
    val root = JSONObject(jsonStr)
    val nodesArr = root.getJSONArray("nodes")
    val nodes = (0 until nodesArr.length()).map { i ->
      val o = nodesArr.getJSONObject(i)
      GeoNode(
        id = o.getString("id"),
        type = GeoNodeType.valueOf(o.getString("type")),
        title = o.optString("title", "Node"),
        x = o.optDouble("x", 0.0).toFloat(),
        y = o.optDouble("y", 0.0).toFloat(),
        value = o.optDouble("value", 1.0).toFloat(),
        secondaryValue = o.optDouble("secondaryValue", 0.0).toFloat(),
        vector = Vec3(
          o.optDouble("vx", 0.0).toFloat(),
          o.optDouble("vy", 0.0).toFloat(),
          o.optDouble("vz", 0.0).toFloat(),
        ),
        rotationDeg = Vec3(
          o.optDouble("rx", 0.0).toFloat(),
          o.optDouble("ry", 0.0).toFloat(),
          o.optDouble("rz", 0.0).toFloat(),
        ),
        seed = o.optInt("seed", 42),
        primitiveKind = runCatching { PrimitiveKind.valueOf(o.optString("primitiveKind")) }.getOrDefault(PrimitiveKind.CUBE),
        materialId = if (o.has("materialId") && !o.isNull("materialId")) o.getString("materialId") else null,
        mathOp = runCatching { GeoMathOp.valueOf(o.optString("mathOp")) }.getOrDefault(GeoMathOp.ADD),
        separateAxis = runCatching { GeoSeparateAxis.valueOf(o.optString("separateAxis")) }.getOrDefault(GeoSeparateAxis.Y),
        groupName = if (o.has("groupName") && !o.isNull("groupName")) o.getString("groupName") else null,
      )
    }
    val connsArr = root.getJSONArray("connections")
    val conns = (0 until connsArr.length()).map { i ->
      val o = connsArr.getJSONObject(i)
      GeoConnection(
        id = o.optString("id", "gc_$i"),
        fromNodeId = o.getString("fromNodeId"),
        fromSocket = o.getString("fromSocket"),
        toNodeId = o.getString("toNodeId"),
        toSocket = o.getString("toSocket"),
      )
    }
    GeoNodeGraph(name = root.optString("name", "Geometry Nodes"), nodes = nodes, connections = conns)
  }.getOrNull()

  fun serializeGroupsToJson(groups: Map<String, GeoNodeGroup>): String {
    val root = JSONObject()
    val arr = JSONArray()
    groups.values.forEach { g ->
      arr.put(
        JSONObject().apply {
          put("id", g.id)
          put("name", g.name)
          put("graph", JSONObject(serializeGraphToJson(g.graph)))
        }
      )
    }
    root.put("groups", arr)
    return root.toString(2)
  }

  fun deserializeGroupsFromJson(jsonStr: String): Map<String, GeoNodeGroup> = runCatching {
    val root = JSONObject(jsonStr)
    val arr = root.getJSONArray("groups")
    val out = LinkedHashMap<String, GeoNodeGroup>()
    for (i in 0 until arr.length()) {
      val o = arr.getJSONObject(i)
      val name = o.getString("name")
      val graph = deserializeGraphFromJson(o.getJSONObject("graph").toString()) ?: continue
      out[name] = GeoNodeGroup(id = o.optString("id", "ggrp_$i"), name = name, graph = graph)
    }
    out
  }.getOrDefault(emptyMap())
}

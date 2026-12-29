package com.example.engine.procedural

import com.example.engine.geonodes.GeometryNodesEngine
import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.sculpt.SculptEngine
import java.util.Random
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class ProceduralCategory(val label: String) {
  NATURE("Nature"),
  ARCHITECTURE("Arch"),
  LAYOUT("Layout"),
  SHAPES("Shapes"),
}

enum class ProceduralKind(val label: String, val category: ProceduralCategory, val defaultColor: FloatArray, val defaultRough: Float) {
  TERRAIN("Terrain", ProceduralCategory.NATURE, floatArrayOf(0.30f, 0.48f, 0.28f, 1f), 0.88f),
  MOUNTAIN("Mountain", ProceduralCategory.NATURE, floatArrayOf(0.45f, 0.43f, 0.42f, 1f), 0.90f),
  TREE("Tree", ProceduralCategory.NATURE, floatArrayOf(0.24f, 0.46f, 0.22f, 1f), 0.84f),
  ROCK("Rock", ProceduralCategory.NATURE, floatArrayOf(0.48f, 0.47f, 0.45f, 1f), 0.92f),
  BUILDING("Building", ProceduralCategory.ARCHITECTURE, floatArrayOf(0.68f, 0.70f, 0.74f, 1f), 0.72f),
  STAIRS("Stairs", ProceduralCategory.ARCHITECTURE, floatArrayOf(0.62f, 0.59f, 0.55f, 1f), 0.78f),
  WALL("Wall", ProceduralCategory.ARCHITECTURE, floatArrayOf(0.66f, 0.63f, 0.58f, 1f), 0.85f),
  FLOOR("Floor", ProceduralCategory.ARCHITECTURE, floatArrayOf(0.50f, 0.50f, 0.52f, 1f), 0.68f),
  ROAD("Road", ProceduralCategory.LAYOUT, floatArrayOf(0.22f, 0.23f, 0.26f, 1f), 0.90f),
  CITY_LAYOUT("City Block", ProceduralCategory.LAYOUT, floatArrayOf(0.62f, 0.66f, 0.72f, 1f), 0.65f),
  SCATTER("Scatter Pack", ProceduralCategory.LAYOUT, floatArrayOf(0.54f, 0.49f, 0.42f, 1f), 0.82f),
  ARRAY_PATTERN("Array Pattern", ProceduralCategory.LAYOUT, floatArrayOf(0.74f, 0.52f, 0.34f, 1f), 0.52f),
  CURVE_SHAPE("Spiral Curve", ProceduralCategory.SHAPES, floatArrayOf(0.32f, 0.70f, 0.86f, 1f), 0.38f),
  CUSTOM_PARAMETRIC("Parametric Knot", ProceduralCategory.SHAPES, floatArrayOf(0.84f, 0.52f, 0.26f, 1f), 0.35f),
}

enum class DistributionMode(val label: String) {
  GRID("Grid"),
  RANDOM("Random"),
  CIRCULAR("Circular"),
  SPIRAL("Spiral"),
}

data class ProceduralParams(
  val seed: Int = 101,
  val density: Float = 0.6f,
  val scale: Float = 1.0f,
  val height: Float = 1.5f,
  val width: Float = 3.0f,
  val resolution: Int = 16,
  val randomness: Float = 0.45f,
  val rotationDeg: Float = 0f,
  val distribution: DistributionMode = DistributionMode.RANDOM,
  val detailLevel: Int = 3,
)

data class ProceduralResult(
  val name: String,
  val primitives: List<MeshPrimitive>,
  val material: MaterialData,
  val triangleCount: Int,
  val vertexCount: Int,
)

/**
 * Step 37: Deterministic procedural 3D generator engine for terrain, mountains, trees, rocks,
 * buildings, stairs, walls, floors, roads, city layouts, scatter packs, arrays, curves, and parametric knots.
 */
object ProceduralGeneratorEngine {
  const val MAX_TRIS = 45_000

  fun generate(kind: ProceduralKind, params: ProceduralParams): ProceduralResult {
    val safeRes = params.resolution.coerceIn(4, 48)
    val safeDetail = params.detailLevel.coerceIn(1, 5)
    val safeScale = params.scale.coerceIn(0.2f, 6f)
    val safeHeight = params.height.coerceIn(0.2f, 12f)
    val safeWidth = params.width.coerceIn(0.5f, 16f)
    val safeDensity = params.density.coerceIn(0.1f, 1f)
    val safeRand = params.randomness.coerceIn(0f, 1f)
    val p = params.copy(
      resolution = safeRes,
      detailLevel = safeDetail,
      scale = safeScale,
      height = safeHeight,
      width = safeWidth,
      density = safeDensity,
      randomness = safeRand,
    )

    val mat = MaterialData(
      id = "mat_proc_${kind.name.lowercase()}_${p.seed}",
      name = "${kind.label} Mat",
      baseColor = kind.defaultColor.copyOf(),
      metallic = if (kind == ProceduralKind.CUSTOM_PARAMETRIC || kind == ProceduralKind.CURVE_SHAPE) 0.45f else 0.05f,
      roughness = kind.defaultRough,
      category = when (kind.category) {
        ProceduralCategory.NATURE -> "Stone"
        ProceduralCategory.ARCHITECTURE -> "Concrete"
        else -> "Custom"
      },
    )

    val rawPrims = when (kind) {
      ProceduralKind.TERRAIN -> listOf(buildHeightfield(p, mountainBias = false, mat.id))
      ProceduralKind.MOUNTAIN -> listOf(buildHeightfield(p, mountainBias = true, mat.id))
      ProceduralKind.TREE -> buildTree(p, mat.id)
      ProceduralKind.ROCK -> listOf(buildRock(p, mat.id))
      ProceduralKind.BUILDING -> buildBuilding(p, mat.id)
      ProceduralKind.STAIRS -> listOf(buildStairs(p, mat.id))
      ProceduralKind.WALL -> listOf(buildWall(p, mat.id))
      ProceduralKind.FLOOR -> listOf(buildFloor(p, mat.id))
      ProceduralKind.ROAD -> listOf(buildRoad(p, mat.id))
      ProceduralKind.CITY_LAYOUT -> listOf(buildCityLayout(p, mat.id))
      ProceduralKind.SCATTER -> listOf(buildScatterPack(p, mat.id))
      ProceduralKind.ARRAY_PATTERN -> listOf(buildArrayPattern(p, mat.id))
      ProceduralKind.CURVE_SHAPE -> listOf(buildCurveShape(p, mat.id))
      ProceduralKind.CUSTOM_PARAMETRIC -> listOf(buildParametricKnot(p, mat.id))
    }

    val finalPrims = if (abs(p.rotationDeg) > 0.1f || abs(p.scale - 1f) > 0.01f) {
      val xform = Mat4.fromTRS(Vec3.ZERO, Vec3(0f, p.rotationDeg, 0f), Vec3(p.scale, p.scale, p.scale))
      rawPrims.map { GeometryNodesEngine.transformPrimitive(it, xform) }
    } else rawPrims

    return ProceduralResult(
      name = "${kind.label}_${p.seed}",
      primitives = finalPrims,
      material = mat,
      triangleCount = finalPrims.sumOf { it.triangleCount },
      vertexCount = finalPrims.sumOf { it.vertexCount },
    )
  }

  private fun buildHeightfield(p: ProceduralParams, mountainBias: Boolean, matId: String): MeshPrimitive {
    val segs = p.resolution.coerceIn(6, 44)
    val rows = segs + 1
    val pos = FloatArray(rows * rows * 3)
    val uv = FloatArray(rows * rows * 2)
    val idx = IntArray(segs * segs * 6)
    val halfW = p.width * 0.5f

    for (z in 0..segs) {
      val vz = z.toFloat() / segs
      val wz = (vz - 0.5f) * p.width
      for (x in 0..segs) {
        val ux = x.toFloat() / segs
        val wx = (ux - 0.5f) * p.width
        val n = fbm(ux * (2.5f + p.detailLevel * 0.6f), vz * (2.5f + p.detailLevel * 0.6f), p.detailLevel, p.seed)
        val distNorm = (sqrt(wx * wx + wz * wz) / halfW.coerceAtLeast(0.1f)).coerceIn(0f, 1.5f)
        val h = if (mountainBias) {
          val ridge = (1f - abs(n * 2f - 1f)).pow(1.4f)
          val falloff = (1f - distNorm * 0.85f).coerceIn(0f, 1f).pow(1.5f)
          (ridge * 0.75f + n * 0.25f) * falloff * p.height * (0.7f + p.randomness * 0.6f)
        } else {
          (n - 0.35f) * p.height * (0.5f + p.randomness * 0.8f)
        }
        val vi = z * rows + x
        pos[vi * 3] = wx
        pos[vi * 3 + 1] = h
        pos[vi * 3 + 2] = wz
        uv[vi * 2] = ux
        uv[vi * 2 + 1] = vz
      }
    }

    var o = 0
    for (z in 0 until segs) {
      for (x in 0 until segs) {
        val a = z * rows + x
        val b = a + 1
        val c = a + rows
        val d = c + 1
        idx[o++] = a; idx[o++] = c; idx[o++] = b
        idx[o++] = b; idx[o++] = c; idx[o++] = d
      }
    }
    val norm = SculptEngine.recomputeVertexNormals(pos, idx, rows * rows)
    return MeshPrimitive(
      id = "prim_terr_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = norm,
      uvs = uv,
      indices = idx,
      materialId = matId,
      bounds = AABB.fromPositions(pos),
    )
  }

  private fun buildTree(p: ProceduralParams, matId: String): List<MeshPrimitive> {
    val rng = Random(p.seed.toLong())
    val builder = MeshBuilder(matId)
    val trunkH = p.height * 0.55f
    val trunkR = (p.width * 0.045f).coerceIn(0.05f, 0.35f)
    val segs = (p.resolution / 2).coerceIn(6, 16)

    // Trunk
    builder.addCylinder(Vec3(0f, trunkH * 0.5f, 0f), trunkR * 1.3f, trunkR * 0.7f, trunkH, segs)

    // Main branches + layered canopy cones/spheres
    val branchCount = (2 + p.detailLevel).coerceIn(2, 6)
    for (i in 0 until branchCount) {
      val ang = (i.toFloat() / branchCount) * 2f * PI.toFloat() + (rng.nextFloat() - 0.5f) * p.randomness
      val len = trunkH * (0.45f + rng.nextFloat() * 0.3f)
      val yStart = trunkH * (0.55f + (i.toFloat() / branchCount) * 0.35f)
      val end = Vec3(cos(ang) * len * 0.85f, yStart + len * 0.55f, sin(ang) * len * 0.85f)
      builder.addBox(
        Mat4.fromTRS(
          Vec3(end.x * 0.5f, (yStart + end.y) * 0.5f, end.z * 0.5f),
          Vec3(sin(ang) * 42f, -Math.toDegrees(ang.toDouble()).toFloat(), 0f),
          Vec3(trunkR * 0.55f, len * 0.65f, trunkR * 0.55f),
        )
      )
      val leafR = p.width * (0.18f + rng.nextFloat() * 0.10f * p.randomness)
      builder.addPrimitive(PrimitiveGeometry.createSphere(leafR, 6, 8, matId), Mat4.fromTRS(end, Vec3.ZERO, Vec3(1f, 0.78f, 1f)))
    }
    // Crown foliage
    val crownR = p.width * (0.28f + p.density * 0.12f)
    builder.addPrimitive(
      PrimitiveGeometry.createCone(crownR, p.height * 0.55f, segs, matId),
      Mat4.fromTRS(Vec3(0f, trunkH + p.height * 0.18f, 0f), Vec3.ZERO, Vec3.ONE),
    )
    return listOf(builder.build())
  }

  private fun buildRock(p: ProceduralParams, matId: String): MeshPrimitive {
    val rings = (p.resolution / 2).coerceIn(6, 18)
    val sectors = (p.resolution * 3 / 4).coerceIn(8, 24)
    val sphere = PrimitiveGeometry.createSphere(p.width * 0.32f, rings, sectors, matId)
    val pos = sphere.positions.copyOf()
    val scaleY = (p.height / p.width.coerceAtLeast(0.5f)).coerceIn(0.45f, 1.8f)
    for (i in 0 until sphere.vertexCount) {
      val b = i * 3
      val x = pos[b]; val y = pos[b + 1]; val z = pos[b + 2]
      val n = fbm(x * 1.4f + 3f, z * 1.4f + y * 0.9f, p.detailLevel, p.seed)
      val disp = 0.72f + n * (0.35f + p.randomness * 0.65f)
      pos[b] = x * disp
      pos[b + 1] = (y * disp * scaleY).coerceAtLeast(-p.height * 0.25f)
      pos[b + 2] = z * disp
    }
    return sphere.copy(
      id = "prim_rock_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = SculptEngine.recomputeVertexNormals(pos, sphere.indices, sphere.vertexCount),
      bounds = AABB.fromPositions(pos),
    )
  }

  private fun buildBuilding(p: ProceduralParams, matId: String): List<MeshPrimitive> {
    val builder = MeshBuilder(matId)
    val w = p.width * 0.65f
    val d = p.width * 0.52f
    val floors = (p.height * 1.5f).toInt().coerceIn(1, 14)
    val floorH = p.height / floors
    // Main core volume
    builder.addBox(Mat4.fromTRS(Vec3(0f, p.height * 0.5f, 0f), Vec3.ZERO, Vec3(w, p.height, d)))
    // Floor ledges / cornices
    for (f in 1..floors) {
      val y = f * floorH
      val inset = if (f == floors) 0.14f else 0.06f
      builder.addBox(Mat4.fromTRS(Vec3(0f, y, 0f), Vec3.ZERO, Vec3(w + inset, 0.06f, d + inset)))
    }
    // Roof penthouse / mechanical box
    val rng = Random(p.seed.toLong())
    if (p.detailLevel >= 2) {
      val pw = w * (0.35f + rng.nextFloat() * 0.2f)
      val pd = d * (0.35f + rng.nextFloat() * 0.2f)
      val ph = (floorH * (0.7f + p.randomness * 0.8f)).coerceAtLeast(0.25f)
      builder.addBox(
        Mat4.fromTRS(
          Vec3((rng.nextFloat() - 0.5f) * w * 0.25f, p.height + ph * 0.5f, (rng.nextFloat() - 0.5f) * d * 0.25f),
          Vec3.ZERO,
          Vec3(pw, ph, pd),
        )
      )
    }
    // Column pilasters along front/back
    if (p.detailLevel >= 3) {
      val cols = (p.resolution / 4).coerceIn(2, 6)
      for (c in 0..cols) {
        val u = c.toFloat() / cols - 0.5f
        val x = u * (w - 0.08f)
        builder.addBox(Mat4.fromTRS(Vec3(x, p.height * 0.5f, d * 0.5f + 0.03f), Vec3.ZERO, Vec3(0.08f, p.height, 0.06f)))
        builder.addBox(Mat4.fromTRS(Vec3(x, p.height * 0.5f, -d * 0.5f - 0.03f), Vec3.ZERO, Vec3(0.08f, p.height, 0.06f)))
      }
    }
    return listOf(builder.build())
  }

  private fun buildStairs(p: ProceduralParams, matId: String): MeshPrimitive {
    val builder = MeshBuilder(matId)
    val steps = (p.resolution / 2).coerceIn(4, 24)
    val stepH = p.height / steps
    val stepD = (p.width * 0.85f) / steps
    val stairW = p.width * 0.55f
    for (i in 0 until steps) {
      val h = (i + 1) * stepH
      val z = (i - steps * 0.5f + 0.5f) * stepD
      builder.addBox(Mat4.fromTRS(Vec3(0f, h * 0.5f, z), Vec3.ZERO, Vec3(stairW, h, stepD)))
    }
    return builder.build()
  }

  private fun buildWall(p: ProceduralParams, matId: String): MeshPrimitive {
    val builder = MeshBuilder(matId)
    val thick = (p.width * 0.09f).coerceIn(0.12f, 0.45f)
    builder.addBox(Mat4.fromTRS(Vec3(0f, p.height * 0.5f, 0f), Vec3.ZERO, Vec3(p.width, p.height, thick)))
    // Coping cap & pillars
    builder.addBox(Mat4.fromTRS(Vec3(0f, p.height + 0.05f, 0f), Vec3.ZERO, Vec3(p.width + 0.1f, 0.10f, thick + 0.12f)))
    val pillars = (p.detailLevel + 1).coerceIn(2, 6)
    for (i in 0 until pillars) {
      val u = if (pillars == 1) 0f else i.toFloat() / (pillars - 1) - 0.5f
      val x = u * p.width
      builder.addBox(Mat4.fromTRS(Vec3(x, p.height * 0.52f, 0f), Vec3.ZERO, Vec3(thick * 1.6f, p.height * 1.04f, thick * 1.6f)))
    }
    return builder.build()
  }

  private fun buildFloor(p: ProceduralParams, matId: String): MeshPrimitive {
    val builder = MeshBuilder(matId)
    val tiles = (p.resolution / 4).coerceIn(2, 10)
    val tileSize = p.width / tiles
    val gap = tileSize * 0.04f
    val rng = Random(p.seed.toLong())
    for (z in 0 until tiles) {
      for (x in 0 until tiles) {
        val wx = (x - tiles * 0.5f + 0.5f) * tileSize
        val wz = (z - tiles * 0.5f + 0.5f) * tileSize
        val hVar = (rng.nextFloat() - 0.5f) * 0.04f * p.randomness
        builder.addBox(Mat4.fromTRS(Vec3(wx, 0.05f + hVar * 0.5f, wz), Vec3.ZERO, Vec3(tileSize - gap, 0.10f + abs(hVar), tileSize - gap)))
      }
    }
    return builder.build()
  }

  private fun buildRoad(p: ProceduralParams, matId: String): MeshPrimitive {
    val segs = p.resolution.coerceIn(6, 36)
    val rows = segs + 1
    val pos = FloatArray(rows * 2 * 3)
    val uv = FloatArray(rows * 2 * 2)
    val idx = IntArray(segs * 6)
    val roadW = (p.width * 0.38f).coerceIn(0.6f, 4f)
    val roadLen = p.width * 1.8f

    for (i in 0..segs) {
      val t = i.toFloat() / segs
      val z = (t - 0.5f) * roadLen
      val curveX = sin(t * PI * 2.0 + p.seed).toFloat() * p.randomness * p.width * 0.35f
      val dx = cos(t * PI * 2.0 + p.seed).toFloat() * p.randomness * p.width * 0.35f * (2f * PI.toFloat() / roadLen)
      val right = Vec3(1f, 0f, -dx).normalized()
      val y = 0.04f + sin(t * PI).toFloat() * (p.height * 0.08f)
      val l = Vec3(curveX, y, z) - right * (roadW * 0.5f)
      val r = Vec3(curveX, y, z) + right * (roadW * 0.5f)
      val li = i * 2
      pos[li * 3] = l.x; pos[li * 3 + 1] = l.y; pos[li * 3 + 2] = l.z
      uv[li * 2] = 0f; uv[li * 2 + 1] = t * 4f
      val ri = li + 1
      pos[ri * 3] = r.x; pos[ri * 3 + 1] = r.y; pos[ri * 3 + 2] = r.z
      uv[ri * 2] = 1f; uv[ri * 2 + 1] = t * 4f
    }
    var o = 0
    for (i in 0 until segs) {
      val a = i * 2; val b = a + 1; val c = a + 2; val d = a + 3
      idx[o++] = a; idx[o++] = c; idx[o++] = b
      idx[o++] = b; idx[o++] = c; idx[o++] = d
    }
    val norm = SculptEngine.recomputeVertexNormals(pos, idx, rows * 2)
    return MeshPrimitive(
      id = "prim_road_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = norm,
      uvs = uv,
      indices = idx,
      materialId = matId,
      bounds = AABB.fromPositions(pos),
    )
  }

  private fun buildCityLayout(p: ProceduralParams, matId: String): MeshPrimitive {
    val builder = MeshBuilder(matId)
    val rng = Random(p.seed.toLong())
    val grid = (2 + (p.density * 4f).toInt()).coerceIn(2, 6)
    val cell = p.width / grid
    val roadGap = cell * 0.22f
    // Ground plate
    builder.addBox(Mat4.fromTRS(Vec3(0f, -0.04f, 0f), Vec3.ZERO, Vec3(p.width + 0.4f, 0.08f, p.width + 0.4f)))
    for (gz in 0 until grid) {
      for (gx in 0 until grid) {
        if (rng.nextFloat() > 0.35f + p.density * 0.65f) continue
        val cx = (gx - grid * 0.5f + 0.5f) * cell
        val cz = (gz - grid * 0.5f + 0.5f) * cell
        val bw = (cell - roadGap) * (0.65f + rng.nextFloat() * 0.3f)
        val bd = (cell - roadGap) * (0.65f + rng.nextFloat() * 0.3f)
        val distCenter = 1f - (sqrt(cx * cx + cz * cz) / (p.width * 0.7f)).coerceIn(0f, 0.8f)
        val bh = (0.35f + rng.nextFloat() * p.height * (0.5f + p.randomness * 0.8f)) * (0.55f + distCenter * 0.85f)
        builder.addBox(Mat4.fromTRS(Vec3(cx, bh * 0.5f, cz), Vec3.ZERO, Vec3(bw, bh, bd)))
      }
    }
    return builder.build()
  }

  private fun buildScatterPack(p: ProceduralParams, matId: String): MeshPrimitive {
    val builder = MeshBuilder(matId)
    val count = (4 + (p.density * 32f).toInt()).coerceIn(4, 36)
    val rng = Random(p.seed.toLong())
    val positions = distribute(count, p.width, p.distribution, p.randomness, rng)
    for (pos in positions) {
      val s = (0.14f + rng.nextFloat() * 0.24f) * (p.height * 0.5f).coerceIn(0.4f, 2f)
      val yaw = rng.nextFloat() * 360f
      val prim = when (rng.nextInt(3)) {
        0 -> PrimitiveGeometry.createCube(s, matId)
        1 -> PrimitiveGeometry.createCone(s * 0.65f, s * 1.4f, 8, matId)
        else -> PrimitiveGeometry.createSphere(s * 0.58f, 6, 8, matId)
      }
      builder.addPrimitive(prim, Mat4.fromTRS(Vec3(pos.x, s * 0.4f, pos.z), Vec3(0f, yaw, 0f), Vec3.ONE))
    }
    return builder.build()
  }

  private fun buildArrayPattern(p: ProceduralParams, matId: String): MeshPrimitive {
    val builder = MeshBuilder(matId)
    val count = (3 + (p.density * 24f).toInt()).coerceIn(3, 28)
    val rng = Random(p.seed.toLong())
    val positions = distribute(count, p.width, p.distribution, p.randomness * 0.2f, rng)
    val elemSize = (p.width / sqrt(count.toFloat()).coerceAtLeast(2f) * 0.52f).coerceIn(0.15f, 0.9f)
    positions.forEachIndexed { idx, pos ->
      val h = (p.height * 0.35f) * (0.65f + (idx.toFloat() / count) * 0.55f)
      builder.addBox(Mat4.fromTRS(Vec3(pos.x, h * 0.5f, pos.z), Vec3(0f, idx * (p.randomness * 20f), 0f), Vec3(elemSize, h, elemSize)))
    }
    return builder.build()
  }

  private fun buildCurveShape(p: ProceduralParams, matId: String): MeshPrimitive {
    val segs = (p.resolution * 3).coerceIn(18, 96)
    val sides = 8
    val turns = 1.5f + p.detailLevel * 0.5f
    val tubeR = (p.width * 0.04f).coerceIn(0.04f, 0.28f)
    val maxR = p.width * 0.42f
    return sweepTube(segs, sides, tubeR, matId) { t ->
      val ang = t * turns * 2f * PI.toFloat()
      val r = maxR * (0.18f + t * 0.82f)
      val y = t * p.height + sin(ang * 2f) * p.randomness * 0.22f
      Vec3(cos(ang) * r, y, sin(ang) * r)
    }
  }

  private fun buildParametricKnot(p: ProceduralParams, matId: String): MeshPrimitive {
    val segs = (p.resolution * 4).coerceIn(32, 128)
    val sides = 8
    val tubeR = (p.width * 0.05f).coerceIn(0.05f, 0.30f)
    val scale = p.width * 0.22f
    val pMul = 2
    val qMul = 2 + (p.detailLevel % 3)
    return sweepTube(segs, sides, tubeR, matId, closed = true) { t ->
      val a = t * 2f * PI.toFloat()
      val r = (2f + cos(qMul * a)) * scale
      Vec3(
        r * cos(pMul * a),
        sin(qMul * a) * p.height * 0.35f + p.height * 0.55f,
        r * sin(pMul * a),
      )
    }
  }

  private fun sweepTube(
    segs: Int,
    sides: Int,
    radius: Float,
    matId: String,
    closed: Boolean = false,
    curveFn: (Float) -> Vec3,
  ): MeshPrimitive {
    val pts = (0..segs).map { i -> curveFn(i.toFloat() / segs) }
    val pos = ArrayList<Float>((segs + 1) * sides * 3)
    val norm = ArrayList<Float>((segs + 1) * sides * 3)
    val uv = ArrayList<Float>((segs + 1) * sides * 2)
    val idx = ArrayList<Int>(segs * sides * 6)

    for (i in 0..segs) {
      val prev = pts[if (i == 0) (if (closed) segs - 1 else 0) else i - 1]
      val next = pts[if (i == segs) (if (closed) 1 else segs) else i + 1]
      val tangent = (next - prev).let { if (it.lengthSq() > 1e-6f) it.normalized() else Vec3.UP }
      val ref = if (abs(tangent.y) < 0.9f) Vec3.UP else Vec3.RIGHT
      val uAxis = tangent.cross(ref).normalized()
      val vAxis = tangent.cross(uAxis).normalized()
      val c = pts[i]
      for (k in 0 until sides) {
        val ang = (k.toFloat() / sides) * 2f * PI.toFloat()
        val n = uAxis * cos(ang) + vAxis * sin(ang)
        val v = c + n * radius
        pos.add(v.x); pos.add(v.y); pos.add(v.z)
        norm.add(n.x); norm.add(n.y); norm.add(n.z)
        uv.add(k.toFloat() / sides); uv.add(i.toFloat() / segs)
      }
    }
    for (i in 0 until segs) {
      for (k in 0 until sides) {
        val kn = (k + 1) % sides
        val a = i * sides + k
        val b = i * sides + kn
        val c = (i + 1) * sides + k
        val d = (i + 1) * sides + kn
        idx.add(a); idx.add(c); idx.add(b)
        idx.add(b); idx.add(c); idx.add(d)
      }
    }
    val pa = pos.toFloatArray()
    return MeshPrimitive(
      id = "prim_tube_${UUID.randomUUID().toString().take(8)}",
      positions = pa,
      normals = norm.toFloatArray(),
      uvs = uv.toFloatArray(),
      indices = idx.toIntArray(),
      materialId = matId,
      bounds = AABB.fromPositions(pa),
    )
  }

  private fun distribute(
    count: Int,
    width: Float,
    mode: DistributionMode,
    randomness: Float,
    rng: Random,
  ): List<Vec3> = when (mode) {
    DistributionMode.GRID -> {
      val side = maxOf(1, kotlin.math.ceil(sqrt(count.toDouble())).toInt())
      val step = width / side
      (0 until count).map { i ->
        val gx = i % side
        val gz = i / side
        val jx = (rng.nextFloat() - 0.5f) * step * randomness * 0.7f
        val jz = (rng.nextFloat() - 0.5f) * step * randomness * 0.7f
        Vec3((gx - side * 0.5f + 0.5f) * step + jx, 0f, (gz - side * 0.5f + 0.5f) * step + jz)
      }
    }
    DistributionMode.RANDOM -> (0 until count).map {
      Vec3((rng.nextFloat() - 0.5f) * width, 0f, (rng.nextFloat() - 0.5f) * width)
    }
    DistributionMode.CIRCULAR -> (0 until count).map { i ->
      val ang = (i.toFloat() / count) * 2f * PI.toFloat() + (rng.nextFloat() - 0.5f) * randomness * 0.5f
      val r = width * 0.42f * (1f - randomness * 0.25f * rng.nextFloat())
      Vec3(cos(ang) * r, 0f, sin(ang) * r)
    }
    DistributionMode.SPIRAL -> (0 until count).map { i ->
      val t = i.toFloat() / count.coerceAtLeast(1)
      val ang = t * 4f * PI.toFloat()
      val r = width * 0.46f * sqrt(t)
      Vec3(cos(ang) * r, 0f, sin(ang) * r)
    }
  }

  private fun fbm(x: Float, y: Float, octaves: Int, seed: Int): Float {
    var sum = 0f; var amp = 0.5f; var norm = 0f; var freq = 1f
    repeat(octaves) {
      sum += valueNoise(x * freq, y * freq, seed + it * 17) * amp
      norm += amp; amp *= 0.5f; freq *= 2f
    }
    return (sum / norm.coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
  }

  private fun valueNoise(x: Float, y: Float, seed: Int): Float {
    val xi = floor(x.toDouble()).toInt(); val yi = floor(y.toDouble()).toInt()
    val xf = x - xi; val yf = y - yi
    val u = xf * xf * (3f - 2f * xf); val v = yf * yf * (3f - 2f * yf)
    val a = hash(xi, yi, seed); val b = hash(xi + 1, yi, seed)
    val c = hash(xi, yi + 1, seed); val d = hash(xi + 1, yi + 1, seed)
    return (a + (b - a) * u) + ((c + (d - c) * u) - (a + (b - a) * u)) * v
  }

  private fun hash(x: Int, y: Int, seed: Int): Float {
    var h = x * 374761393 + y * 668265263 + seed * 1442695041
    h = (h xor (h shr 13)) * 1274126177
    h = h xor (h shr 16)
    return ((h and 0x7FFFFFFF) % 10000) / 10000f
  }

  private class MeshBuilder(private val matId: String) {
    private val pos = ArrayList<Float>()
    private val norm = ArrayList<Float>()
    private val uv = ArrayList<Float>()
    private val idx = ArrayList<Int>()
    private val unitCube = PrimitiveGeometry.createCube(1f, matId)

    fun addBox(mat: FloatArray) = addPrimitive(unitCube, mat)

    fun addCylinder(center: Vec3, rBot: Float, rTop: Float, height: Float, segs: Int) {
      val half = height * 0.5f
      val base = pos.size / 3
      for (i in 0..segs) {
        val u = i.toFloat() / segs
        val a = u * 2f * PI.toFloat()
        val ca = cos(a); val sa = sin(a)
        pos.add(center.x + ca * rBot); pos.add(center.y - half); pos.add(center.z + sa * rBot)
        norm.add(ca); norm.add(0f); norm.add(sa)
        uv.add(u); uv.add(0f)
        pos.add(center.x + ca * rTop); pos.add(center.y + half); pos.add(center.z + sa * rTop)
        norm.add(ca); norm.add(0f); norm.add(sa)
        uv.add(u); uv.add(1f)
      }
      for (i in 0 until segs) {
        val a = base + i * 2; val b = a + 1; val c = a + 2; val d = a + 3
        idx.add(a); idx.add(c); idx.add(b)
        idx.add(b); idx.add(c); idx.add(d)
      }
    }

    fun addPrimitive(prim: MeshPrimitive, mat: FloatArray) {
      if (idx.size / 3 + prim.triangleCount > MAX_TRIS) return
      val t = GeometryNodesEngine.transformPrimitive(prim, mat)
      val base = pos.size / 3
      for (f in t.positions) pos.add(f)
      for (f in t.normals) norm.add(f)
      val pUv = t.uvs
      if (pUv != null && pUv.size >= t.vertexCount * 2) {
        for (i in 0 until t.vertexCount * 2) uv.add(pUv[i])
      } else {
        repeat(t.vertexCount * 2) { uv.add(0f) }
      }
      for (i in t.indices) idx.add(base + i)
    }

    fun build(): MeshPrimitive {
      val pa = pos.toFloatArray()
      return MeshPrimitive(
        id = "prim_proc_${UUID.randomUUID().toString().take(8)}",
        positions = pa,
        normals = norm.toFloatArray(),
        uvs = uv.toFloatArray(),
        indices = idx.toIntArray(),
        materialId = matId,
        bounds = AABB.fromPositions(pa),
      )
    }
  }
}

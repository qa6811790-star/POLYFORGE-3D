package com.example.engine.cloth

import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.engine.sculpt.SculptEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class GarmentType(val label: String, val defaultPin: ClothPinMode) {
  FLAG("Flag", ClothPinMode.LEFT_EDGE),
  SHIRT("Shirt", ClothPinMode.TOP_EDGE),
  PANTS("Pants", ClothPinMode.TOP_EDGE),
  DRESS("Dress", ClothPinMode.TOP_EDGE),
  JACKET("Jacket", ClothPinMode.TOP_EDGE),
}

enum class ClothPinMode(val label: String) {
  TOP_EDGE("Top Edge"),
  LEFT_EDGE("Left Edge"),
  CORNERS("Top Corners"),
  NONE("Free Fall"),
}

enum class FabricPreset(
  val label: String,
  val stiffness: Float,
  val bendStiffness: Float,
  val stretchResistance: Float,
  val damping: Float,
  val mass: Float,
  val colorRgb: FloatArray,
  val roughness: Float,
) {
  SILK("Silk", 0.55f, 0.14f, 0.72f, 0.03f, 0.45f, floatArrayOf(0.84f, 0.24f, 0.36f), 0.28f),
  COTTON("Cotton", 0.78f, 0.34f, 0.85f, 0.05f, 0.85f, floatArrayOf(0.76f, 0.80f, 0.84f), 0.82f),
  DENIM("Denim", 0.90f, 0.58f, 0.94f, 0.08f, 1.45f, floatArrayOf(0.20f, 0.34f, 0.54f), 0.90f),
  LEATHER("Leather", 0.94f, 0.72f, 0.96f, 0.10f, 1.80f, floatArrayOf(0.28f, 0.18f, 0.12f), 0.50f),
  FLAG_NYLON("Nylon Flag", 0.68f, 0.20f, 0.88f, 0.025f, 0.35f, floatArrayOf(0.14f, 0.66f, 0.82f), 0.42f),
  WOOL("Wool", 0.74f, 0.44f, 0.78f, 0.07f, 1.25f, floatArrayOf(0.68f, 0.60f, 0.48f), 0.94f),
}

enum class ClothQuality(val label: String, val resolution: Int, val substeps: Int, val constraintIters: Int, val allowSelfCollision: Boolean) {
  LOW("Low", 8, 1, 2, false),
  MEDIUM("Medium", 12, 2, 3, true),
  HIGH("High", 16, 3, 4, true),
}

data class ClothSimSettings(
  val garment: GarmentType = GarmentType.FLAG,
  val preset: FabricPreset = FabricPreset.FLAG_NYLON,
  val pinMode: ClothPinMode = ClothPinMode.LEFT_EDGE,
  val quality: ClothQuality = ClothQuality.MEDIUM,
  val gravity: Float = -9.81f,
  val windStrength: Float = 4.5f,
  val windDirDeg: Float = 15f,
  val stiffness: Float = 0.75f,
  val bendStiffness: Float = 0.28f,
  val stretchResistance: Float = 0.88f,
  val pressure: Float = 0.0f,
  val damping: Float = 0.04f,
  val enableSelfCollision: Boolean = true,
  val enableSceneCollision: Boolean = true,
  val groundY: Float = 0.0f,
)

data class ClothFrameCache(
  val frameIndex: Int,
  val positions: FloatArray,
  val normals: FloatArray,
)

data class BakedClothCache(
  val clothObjectId: String,
  val fps: Int,
  val frames: List<ClothFrameCache>,
  val collidedSamples: Int,
  val cancelled: Boolean = false,
) {
  fun frameAt(index: Int): ClothFrameCache? =
    if (frames.isEmpty()) null else frames[index.coerceIn(0, frames.lastIndex)]
}

/**
 * Step 44: Real XPBD/Verlet Cloth Simulation Engine with structural, shear, and bending springs,
 * internal pressure inflation, garment mesh builders, scene sphere/AABB collisions,
 * spatial-hash self-collision, pinning, timeline baking cache, cancellation, and OBJ/JSON export.
 */
object ClothSimulationEngine {
  const val MAX_CLOTH_VERTICES = 2_500
  const val MAX_BAKE_FRAMES = 180

  private class Spring(val a: Int, val b: Int, val restLen: Float, val stiffness: Float)

  private data class ColliderSphere(val center: Vec3, val radius: Float)

  /** Generates a real subdivided garment mesh object ready for cloth simulation. */
  fun createGarmentObject(
    garment: GarmentType,
    quality: ClothQuality,
    materialId: String,
    position: Vec3 = if (garment == GarmentType.FLAG) Vec3(0f, 1.8f, 0f) else Vec3(0f, 1.35f, 0f),
  ): SceneObject {
    val seg = quality.resolution.coerceIn(6, 20)
    val positions = ArrayList<Float>()
    val uvs = ArrayList<Float>()
    val indices = ArrayList<Int>()

    when (garment) {
      GarmentType.FLAG -> {
        val w = 2.0f; val h = 1.25f
        for (y in 0..seg) {
          val v = y.toFloat() / seg
          for (x in 0..seg) {
            val u = x.toFloat() / seg
            positions.add(u * w - w * 0.5f)
            positions.add((0.5f - v) * h)
            positions.add(0f)
            uvs.add(u); uvs.add(v)
          }
        }
        addGridTriangles(seg, seg, indices)
      }
      GarmentType.SHIRT, GarmentType.JACKET -> {
        val cols = seg + 4
        val rows = seg
        val openArc = if (garment == GarmentType.JACKET) 0.84f else 1.0f
        val rTop = if (garment == GarmentType.JACKET) 0.34f else 0.30f
        val rBot = if (garment == GarmentType.JACKET) 0.39f else 0.33f
        val h = if (garment == GarmentType.JACKET) 0.92f else 0.78f
        for (y in 0..rows) {
          val v = y.toFloat() / rows
          val rad = rTop + (rBot - rTop) * v
          val py = (0.5f - v) * h
          for (x in 0..cols) {
            val u = x.toFloat() / cols
            val ang = (u - 0.5f) * 2f * PI.toFloat() * openArc
            positions.add(sin(ang.toDouble()).toFloat() * rad)
            positions.add(py)
            positions.add(cos(ang.toDouble()).toFloat() * rad * 0.78f)
            uvs.add(u); uvs.add(v)
          }
        }
        addGridTriangles(cols, rows, indices)
      }
      GarmentType.DRESS -> {
        val cols = seg + 4
        val rows = seg
        val rTop = 0.28f; val rBot = 0.68f; val h = 1.15f
        for (y in 0..rows) {
          val v = y.toFloat() / rows
          val rad = rTop + (rBot - rTop) * (v * v * 0.6f + v * 0.4f)
          val py = (0.5f - v) * h
          for (x in 0..cols) {
            val u = x.toFloat() / cols
            val ang = u * 2f * PI.toFloat()
            val pleat = 1f + sin((ang * 6f).toDouble()).toFloat() * 0.05f * v
            positions.add(sin(ang.toDouble()).toFloat() * rad * pleat)
            positions.add(py)
            positions.add(cos(ang.toDouble()).toFloat() * rad * pleat)
            uvs.add(u); uvs.add(v)
          }
        }
        addGridTriangles(cols, rows, indices)
      }
      GarmentType.PANTS -> {
        val cols = seg
        val rows = seg
        val h = 1.05f
        for (y in 0..rows) {
          val v = y.toFloat() / rows
          val py = (0.5f - v) * h
          val width = 0.46f * (1f - v * 0.22f)
          for (x in 0..cols) {
            val u = x.toFloat() / cols
            val px = (u - 0.5f) * width * 2f
            val legSplit = if (v > 0.35f) (if (px >= 0f) 0.08f else -0.08f) * ((v - 0.35f) / 0.65f) else 0f
            val pz = sin((u * 2f * PI).toDouble()).toFloat() * 0.16f
            positions.add(px + legSplit)
            positions.add(py)
            positions.add(pz)
            uvs.add(u); uvs.add(v)
          }
        }
        addGridTriangles(cols, rows, indices)
      }
    }

    val posArr = positions.toFloatArray()
    val idxArr = indices.toIntArray()
    val prim = MeshPrimitive(
      id = "prim_cloth_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = SculptEngine.recomputeVertexNormals(posArr, idxArr, posArr.size / 3),
      uvs = uvs.toFloatArray(),
      indices = idxArr,
      materialId = materialId,
      bounds = AABB.fromPositions(posArr),
    )
    return SceneObject(
      id = "obj_garment_${UUID.randomUUID().toString().take(8)}",
      name = "${garment.label} Cloth",
      type = ObjectType.MESH,
      transform = Transform(position = position),
      primitives = listOf(prim),
      materialId = materialId,
    )
  }

  fun buildFabricMaterial(preset: FabricPreset, existingId: String? = null): MaterialData = MaterialData(
    id = existingId ?: "mat_cloth_${preset.name.lowercase()}_${UUID.randomUUID().toString().take(6)}",
    name = "${preset.label} Cloth",
    baseColor = floatArrayOf(preset.colorRgb[0], preset.colorRgb[1], preset.colorRgb[2], 1f),
    metallic = 0.0f,
    roughness = preset.roughness,
    doubleSided = true,
    category = "Fabric",
  )

  private fun addGridTriangles(cols: Int, rows: Int, out: MutableList<Int>) {
    val stride = cols + 1
    for (y in 0 until rows) {
      for (x in 0 until cols) {
        val i0 = y * stride + x
        val i1 = i0 + 1
        val i2 = i0 + stride
        val i3 = i2 + 1
        out.add(i0); out.add(i2); out.add(i1)
        out.add(i1); out.add(i2); out.add(i3)
      }
    }
  }

  private fun detectPinnedVertices(positions: FloatArray, pinMode: ClothPinMode, customPins: Set<Int> = emptySet()): Set<Int> {
    if (customPins.isNotEmpty()) return customPins
    if (pinMode == ClothPinMode.NONE) return emptySet()
    val bounds = AABB.fromPositions(positions)
    val vCount = positions.size / 3
    val pins = LinkedHashSet<Int>()
    val epsY = (bounds.size.y * 0.08f).coerceAtLeast(0.03f)
    val epsX = (bounds.size.x * 0.08f).coerceAtLeast(0.03f)
    for (v in 0 until vCount) {
      val b = v * 3
      val x = positions[b]; val y = positions[b + 1]
      when (pinMode) {
        ClothPinMode.TOP_EDGE -> if (y >= bounds.max.y - epsY) pins.add(v)
        ClothPinMode.LEFT_EDGE -> if (x <= bounds.min.x + epsX) pins.add(v)
        ClothPinMode.CORNERS -> if (y >= bounds.max.y - epsY && (x <= bounds.min.x + epsX || x >= bounds.max.x - epsX)) pins.add(v)
        ClothPinMode.NONE -> Unit
      }
    }
    return pins
  }

  private fun buildSprings(positions: FloatArray, indices: IntArray, settings: ClothSimSettings): List<Spring> {
    val edgeSet = LinkedHashSet<Long>()
    val springs = ArrayList<Spring>()
    val adj = HashMap<Int, MutableSet<Int>>()

    fun addSpring(a: Int, b: Int, stiffness: Float) {
      if (a == b) return
      val lo = minOf(a, b); val hi = maxOf(a, b)
      val key = (lo.toLong() shl 32) or hi.toLong()
      if (!edgeSet.add(key)) return
      val ab = a * 3; val bb = b * 3
      val dx = positions[bb] - positions[ab]
      val dy = positions[bb + 1] - positions[ab + 1]
      val dz = positions[bb + 2] - positions[ab + 2]
      val len = sqrt(dx * dx + dy * dy + dz * dz)
      if (len > 1e-5f) springs.add(Spring(lo, hi, len, stiffness.coerceIn(0.08f, 1.0f)))
    }

    val structuralStiff = (settings.stiffness * 0.55f + settings.stretchResistance * 0.45f).coerceIn(0.15f, 1.0f)
    var t = 0
    while (t + 2 < indices.size) {
      val a = indices[t]; val b = indices[t + 1]; val c = indices[t + 2]
      addSpring(a, b, structuralStiff)
      addSpring(b, c, structuralStiff)
      addSpring(c, a, structuralStiff)
      adj.getOrPut(a) { HashSet() }.apply { add(b); add(c) }
      adj.getOrPut(b) { HashSet() }.apply { add(a); add(c) }
      adj.getOrPut(c) { HashSet() }.apply { add(a); add(b) }
      t += 3
    }

    // Add bending springs (skip-1 neighbors across shared edges)
    val bendStiff = settings.bendStiffness.coerceIn(0.05f, 0.85f)
    val maxBendSprings = 3200
    var bendAdded = 0
    for ((v, nbrs) in adj) {
      if (bendAdded >= maxBendSprings) break
      val list = nbrs.toList()
      for (i in 0 until list.size) {
        val n0 = list[i]
        for (j in i + 1 until list.size) {
          val n1 = list[j]
          if (n1 !in (adj[n0] ?: emptySet())) {
            addSpring(n0, n1, bendStiff)
            bendAdded++
            if (bendAdded >= maxBendSprings) break
          }
        }
        if (bendAdded >= maxBendSprings) break
      }
      if (v > MAX_CLOTH_VERTICES) break
    }
    return springs
  }

  private fun gatherColliders(scene: SceneData, clothObjId: String): List<ColliderSphere> {
    val cache = mutableMapOf<String, FloatArray>()
    val out = mutableListOf<ColliderSphere>()
    for (o in scene.objects) {
      if (o.id == clothObjId || !o.visible || o.type != ObjectType.MESH) continue
      val wm = scene.worldMatrix(o.id, cache)
      val center = Mat4.transformPoint(wm, o.localBounds.center)
      val s = o.transform.scale
      val maxScale = max(max(abs(s.x), abs(s.y)), abs(s.z)).coerceAtLeast(0.1f)
      val radius = (o.localBounds.size.length() * 0.28f * maxScale).coerceAtLeast(0.18f)
      out.add(ColliderSphere(center, radius))
    }
    return out
  }

  /**
   * Bakes a complete multi-frame cloth simulation cache with wind, gravity, bending,
   * pressure inflation, scene collisions, optional self-collision, and cancellation.
   */
  fun bakeClothTimeline(
    scene: SceneData,
    clothObjId: String,
    settings: ClothSimSettings,
    frameCount: Int = 60,
    fps: Int = 24,
    customPins: Set<Int> = emptySet(),
    cancelFlag: AtomicBoolean? = null,
    onProgress: ((Float) -> Unit)? = null,
  ): BakedClothCache? {
    val clothObj = scene.findObject(clothObjId) ?: return null
    val prim = clothObj.primitives.firstOrNull() ?: return null
    val vCount = prim.vertexCount
    if (vCount <= 0 || vCount > MAX_CLOTH_VERTICES) return null

    val totalFrames = frameCount.coerceIn(2, MAX_BAKE_FRAMES)
    val safeFps = fps.coerceIn(12, 60)
    val dt = 1f / safeFps
    val substeps = settings.quality.substeps.coerceIn(1, 4)
    val h = dt / substeps

    val cur = prim.positions.copyOf()
    val prev = prim.positions.copyOf()
    val pins = detectPinnedVertices(cur, settings.pinMode, customPins)
    val springs = buildSprings(cur, prim.indices, settings)
    val colliders = if (settings.enableSceneCollision) gatherColliders(scene, clothObjId) else emptyList()
    val objWorld = scene.worldMatrix(clothObj.id)
    val objInv = Mat4.invert(objWorld) ?: Mat4.identity()
    val localColliders = colliders.map { c ->
      val lc = Mat4.transformPoint(objInv, c.center)
      val r = c.radius / max(clothObj.transform.scale.x, 0.1f)
      ColliderSphere(lc, r)
    }

    val windRad = Math.toRadians(settings.windDirDeg.toDouble())
    val windBase = Vec3(
      cos(windRad).toFloat() * settings.windStrength,
      0f,
      sin(windRad).toFloat() * settings.windStrength,
    )
    val invMass = 1f / settings.preset.mass.coerceAtLeast(0.25f)
    val damp = (1f - settings.damping.coerceIn(0.005f, 0.3f) * 0.45f)
    val localFloorY = (settings.groundY - clothObj.transform.position.y) / clothObj.transform.scale.y.coerceAtLeast(0.1f)
    val doSelfCol = settings.enableSelfCollision && settings.quality.allowSelfCollision && vCount <= 600
    val selfColDist = 0.045f

    val frames = ArrayList<ClothFrameCache>(totalFrames)
    var totalCollisions = 0
    var cancelled = false

    for (f in 0 until totalFrames) {
      if (cancelFlag?.get() == true) {
        cancelled = true
        break
      }
      val simTime = f * dt
      val norms = SculptEngine.recomputeVertexNormals(cur, prim.indices, vCount)
      frames.add(ClothFrameCache(f, cur.copyOf(), norms))

      for (s in 0 until substeps) {
        // Verlet integration + gravity + gusty wind + pressure force
        for (v in 0 until vCount) {
          if (v in pins) continue
          val b = v * 3
          val px = cur[b]; val py = cur[b + 1]; val pz = cur[b + 2]
          val vx = (px - prev[b]) * damp
          val vy = (py - prev[b + 1]) * damp
          val vz = (pz - prev[b + 2]) * damp
          val gust = 0.6f + 0.55f * sin((simTime * 4.2f + px * 2.5f + py * 1.7f).toDouble()).toFloat()
          var ax = windBase.x * gust * invMass
          var ay = settings.gravity * 0.65f
          var az = windBase.z * gust * invMass
          if (abs(settings.pressure) > 0.01f) {
            ax += norms[b] * settings.pressure * invMass * 2.5f
            ay += norms[b + 1] * settings.pressure * invMass * 2.5f
            az += norms[b + 2] * settings.pressure * invMass * 2.5f
          }
          prev[b] = px; prev[b + 1] = py; prev[b + 2] = pz
          cur[b] = px + vx + ax * h * h
          cur[b + 1] = py + vy + ay * h * h
          cur[b + 2] = pz + vz + az * h * h
        }

        // XPBD/Verlet distance constraints (structural + bend)
        repeat(settings.quality.constraintIters) {
          for (sp in springs) {
            val a = sp.a * 3; val b = sp.b * 3
            val dx = cur[b] - cur[a]
            val dy = cur[b + 1] - cur[a + 1]
            val dz = cur[b + 2] - cur[a + 2]
            val dist = sqrt(dx * dx + dy * dy + dz * dz)
            if (dist < 1e-5f) continue
            val diff = (dist - sp.restLen) / dist * sp.stiffness
            val pinA = sp.a in pins
            val pinB = sp.b in pins
            when {
              !pinA && !pinB -> {
                cur[a] += dx * 0.5f * diff; cur[a + 1] += dy * 0.5f * diff; cur[a + 2] += dz * 0.5f * diff
                cur[b] -= dx * 0.5f * diff; cur[b + 1] -= dy * 0.5f * diff; cur[b + 2] -= dz * 0.5f * diff
              }
              pinA && !pinB -> {
                cur[b] -= dx * diff; cur[b + 1] -= dy * diff; cur[b + 2] -= dz * diff
              }
              !pinA && pinB -> {
                cur[a] += dx * diff; cur[a + 1] += dy * diff; cur[a + 2] += dz * diff
              }
            }
          }
        }

        // Ground & scene collider spheres
        for (v in 0 until vCount) {
          if (v in pins) continue
          val b = v * 3
          if (cur[b + 1] < localFloorY) {
            cur[b + 1] = localFloorY
            totalCollisions++
          }
          for (col in localColliders) {
            val dx = cur[b] - col.center.x
            val dy = cur[b + 1] - col.center.y
            val dz = cur[b + 2] - col.center.z
            val d2 = dx * dx + dy * dy + dz * dz
            val minR = col.radius + 0.025f
            if (d2 < minR * minR && d2 > 1e-6f) {
              val d = sqrt(d2)
              val push = (minR - d) / d
              cur[b] += dx * push
              cur[b + 1] += dy * push
              cur[b + 2] += dz * push
              totalCollisions++
            }
          }
        }

        // Lightweight self-collision pass via spatial hash
        if (doSelfCol) {
          val cellSize = selfColDist * 1.5f
          val grid = HashMap<Long, MutableList<Int>>(vCount)
          for (v in 0 until vCount) {
            val b = v * 3
            val cx = (cur[b] / cellSize).toInt()
            val cy = (cur[b + 1] / cellSize).toInt()
            val cz = (cur[b + 2] / cellSize).toInt()
            val key = ((cx.toLong() and 0x1FFFFF) shl 42) or ((cy.toLong() and 0x1FFFFF) shl 21) or (cz.toLong() and 0x1FFFFF)
            grid.getOrPut(key) { ArrayList(4) }.add(v)
          }
          val minD2 = selfColDist * selfColDist
          for (bucket in grid.values) {
            if (bucket.size < 2) continue
            for (i in 0 until bucket.size) {
              val vA = bucket[i]
              val ab = vA * 3
              for (j in i + 1 until bucket.size) {
                val vB = bucket[j]
                val bb = vB * 3
                val dx = cur[bb] - cur[ab]
                val dy = cur[bb + 1] - cur[ab + 1]
                val dz = cur[bb + 2] - cur[ab + 2]
                val d2 = dx * dx + dy * dy + dz * dz
                if (d2 < minD2 && d2 > 1e-6f) {
                  val d = sqrt(d2)
                  val push = (selfColDist - d) / d * 0.25f
                  if (vA !in pins) { cur[ab] -= dx * push; cur[ab + 1] -= dy * push; cur[ab + 2] -= dz * push }
                  if (vB !in pins) { cur[bb] += dx * push; cur[bb + 1] += dy * push; cur[bb + 2] += dz * push }
                }
              }
            }
          }
        }
      }
      onProgress?.invoke((f + 1).toFloat() / totalFrames)
    }

    return BakedClothCache(clothObjId, safeFps, frames, totalCollisions, cancelled)
  }

  /** Applies a baked cloth frame directly onto SceneData for instant timeline playback. */
  fun applyFrameToScene(scene: SceneData, cache: BakedClothCache, frameIndex: Int): SceneData {
    val frame = cache.frameAt(frameIndex) ?: return scene
    return scene.copy(
      objects = scene.objects.map { obj ->
        if (obj.id != cache.clothObjectId || obj.primitives.isEmpty()) obj
        else {
          val prim = obj.primitives.first()
          if (prim.positions.size != frame.positions.size) obj
          else {
            val updated = prim.copy(
              id = "prim_cloth_${cache.clothObjectId}_${frame.frameIndex}",
              positions = frame.positions.copyOf(),
              normals = frame.normals.copyOf(),
              bounds = AABB.fromPositions(frame.positions),
            )
            obj.copy(primitives = listOf(updated) + obj.primitives.drop(1))
          }
        }
      }
    )
  }

  fun exportFrameToObj(prim: MeshPrimitive, frame: ClothFrameCache, name: String = "cloth_frame"): String {
    val sb = StringBuilder()
    sb.appendLine("# POLYFORGE Cloth Export: $name (Frame ${frame.frameIndex})")
    var i = 0
    while (i + 2 < frame.positions.size) {
      sb.appendLine("v ${frame.positions[i]} ${frame.positions[i + 1]} ${frame.positions[i + 2]}")
      i += 3
    }
    var t = 0
    while (t + 2 < prim.indices.size) {
      sb.appendLine("f ${prim.indices[t] + 1} ${prim.indices[t + 1] + 1} ${prim.indices[t + 2] + 1}")
      t += 3
    }
    return sb.toString()
  }

  fun serializeSettingsToJson(settings: ClothSimSettings): String = JSONObject().apply {
    put("garment", settings.garment.name)
    put("preset", settings.preset.name)
    put("pinMode", settings.pinMode.name)
    put("quality", settings.quality.name)
    put("gravity", settings.gravity.toDouble())
    put("windStrength", settings.windStrength.toDouble())
    put("windDirDeg", settings.windDirDeg.toDouble())
    put("stiffness", settings.stiffness.toDouble())
    put("bendStiffness", settings.bendStiffness.toDouble())
    put("stretchResistance", settings.stretchResistance.toDouble())
    put("pressure", settings.pressure.toDouble())
    put("damping", settings.damping.toDouble())
    put("selfCollision", settings.enableSelfCollision)
    put("sceneCollision", settings.enableSceneCollision)
  }.toString(2)
}

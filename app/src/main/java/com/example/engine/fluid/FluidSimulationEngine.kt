package com.example.engine.fluid

import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Vec3
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.engine.sculpt.SculptEngine
import java.util.Random
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class FluidSimMode(val label: String) {
  LIQUID("Liquid"),
  SMOKE("Smoke / Gas"),
}

enum class FluidEmitterKind(val label: String) {
  POUR_STREAM("Pour"),
  SPLASH_DROP("Splash"),
  DAM_BREAK("Dam Break"),
  FOUNTAIN("Fountain"),
}

enum class FluidQuality(val label: String, val maxParticles: Int, val meshRes: Int, val smokeRes: Int) {
  LOW("Low", 96, 12, 10),
  MEDIUM("Medium", 180, 16, 14),
  HIGH("High", 320, 20, 18),
}

data class FluidSimSettings(
  val mode: FluidSimMode = FluidSimMode.LIQUID,
  val emitter: FluidEmitterKind = FluidEmitterKind.POUR_STREAM,
  val quality: FluidQuality = FluidQuality.MEDIUM,
  val viscosity: Float = 0.25f,
  val flowSpeed: Float = 1.4f,
  val density: Float = 1.0f,
  val gravity: Float = -9.81f,
  val windStrength: Float = 0.6f,
  val containerSize: Float = 2.6f,
  val enableFoam: Boolean = true,
  val enableSceneCollision: Boolean = true,
  val colorRgb: FloatArray = floatArrayOf(0.14f, 0.62f, 0.88f),
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FluidSimSettings) return false
    return mode == other.mode && emitter == other.emitter && quality == other.quality &&
      viscosity == other.viscosity && flowSpeed == other.flowSpeed && density == other.density &&
      gravity == other.gravity && windStrength == other.windStrength && containerSize == other.containerSize &&
      enableFoam == other.enableFoam && enableSceneCollision == other.enableSceneCollision &&
      colorRgb.contentEquals(other.colorRgb)
  }

  override fun hashCode(): Int = mode.hashCode() * 31 + emitter.hashCode()
}

data class FluidParticle(
  var x: Float,
  var y: Float,
  var z: Float,
  var vx: Float = 0f,
  var vy: Float = 0f,
  var vz: Float = 0f,
  var isFoam: Boolean = false,
)

data class FluidFrameCache(
  val frameIndex: Int,
  val primitive: MeshPrimitive,
  val particleCount: Int,
  val foamCount: Int,
)

data class BakedFluidCache(
  val fluidObjectId: String,
  val mode: FluidSimMode,
  val fps: Int,
  val frames: List<FluidFrameCache>,
  val cancelled: Boolean = false,
) {
  fun frameAt(index: Int): FluidFrameCache? =
    if (frames.isEmpty()) null else frames[index.coerceIn(0, frames.lastIndex)]
}

/**
 * Step 45: Mobile-safe SPH-lite Liquid & Smoke/Gas simulation engine.
 * - Liquid mode: Real particle simulation with pressure repulsion, viscosity damping,
 *   gravity, container bounds, scene-object sphere collision, splash foam tracking,
 *   and real editable 3D liquid surface mesh generation.
 * - Smoke/Gas mode: Advected buoyancy density field producing layered volumetric shell geometry.
 * Runs off the main thread with cancellation, memory caps, caching, and OBJ export.
 */
object FluidSimulationEngine {
  const val MAX_BAKE_FRAMES = 96

  fun buildFluidMaterial(settings: FluidSimSettings, existingId: String? = null): MaterialData =
    if (settings.mode == FluidSimMode.LIQUID) {
      MaterialData(
        id = existingId ?: "mat_fluid_${UUID.randomUUID().toString().take(6)}",
        name = "Liquid Surface",
        baseColor = floatArrayOf(settings.colorRgb[0], settings.colorRgb[1], settings.colorRgb[2], 0.78f),
        metallic = 0.08f,
        roughness = 0.08f,
        specular = 0.95f,
        doubleSided = true,
        alphaMode = AlphaMode.BLEND,
        category = "Glass",
      )
    } else {
      MaterialData(
        id = existingId ?: "mat_smoke_${UUID.randomUUID().toString().take(6)}",
        name = "Smoke Volume",
        baseColor = floatArrayOf(0.74f, 0.78f, 0.82f, 0.42f),
        metallic = 0.0f,
        roughness = 0.96f,
        doubleSided = true,
        alphaMode = AlphaMode.BLEND,
        category = "Custom",
      )
    }

  private data class Collider(val center: Vec3, val radius: Float)

  private fun gatherColliders(scene: SceneData, excludeId: String): List<Collider> {
    val cache = mutableMapOf<String, FloatArray>()
    val list = mutableListOf<Collider>()
    for (o in scene.objects) {
      if (o.id == excludeId || !o.visible || o.type != ObjectType.MESH) continue
      val center = Mat4.transformPoint(scene.worldMatrix(o.id, cache), o.localBounds.center)
      val maxS = max(max(abs(o.transform.scale.x), abs(o.transform.scale.y)), abs(o.transform.scale.z)).coerceAtLeast(0.1f)
      val r = (o.localBounds.size.length() * 0.28f * maxS).coerceAtLeast(0.2f)
      list.add(Collider(center, r))
    }
    return list
  }

  /**
   * Bakes a complete fluid or smoke simulation cache for instant timeline scrubbing.
   */
  fun bakeSimulation(
    scene: SceneData,
    fluidObjectId: String,
    materialId: String,
    settings: FluidSimSettings,
    frameCount: Int = 40,
    fps: Int = 20,
    cancelFlag: AtomicBoolean? = null,
    onProgress: ((Float) -> Unit)? = null,
  ): BakedFluidCache {
    val totalFrames = frameCount.coerceIn(2, MAX_BAKE_FRAMES)
    val safeFps = fps.coerceIn(10, 48)
    return if (settings.mode == FluidSimMode.LIQUID) {
      bakeLiquid(scene, fluidObjectId, materialId, settings, totalFrames, safeFps, cancelFlag, onProgress)
    } else {
      bakeSmoke(fluidObjectId, materialId, settings, totalFrames, safeFps, cancelFlag, onProgress)
    }
  }

  private fun bakeLiquid(
    scene: SceneData,
    fluidObjectId: String,
    materialId: String,
    settings: FluidSimSettings,
    totalFrames: Int,
    fps: Int,
    cancelFlag: AtomicBoolean?,
    onProgress: ((Float) -> Unit)?,
  ): BakedFluidCache {
    val dt = 1f / fps
    val halfBox = (settings.containerSize * 0.5f).coerceIn(0.8f, 3.0f)
    val maxP = settings.quality.maxParticles
    val meshRes = settings.quality.meshRes
    val rng = Random(1337L)
    val particles = ArrayList<FluidParticle>(maxP)
    val colliders = if (settings.enableSceneCollision) gatherColliders(scene, fluidObjectId) else emptyList()

    // Seed initial particles based on emitter mode
    when (settings.emitter) {
      FluidEmitterKind.DAM_BREAK -> {
        for (i in 0 until maxP) {
          particles.add(
            FluidParticle(
              x = -halfBox * 0.88f + rng.nextFloat() * halfBox * 0.72f,
              y = 0.12f + rng.nextFloat() * 1.1f,
              z = (rng.nextFloat() - 0.5f) * halfBox * 1.4f,
              vx = settings.flowSpeed * 0.45f,
            )
          )
        }
      }
      FluidEmitterKind.SPLASH_DROP -> {
        for (i in 0 until maxP / 2) {
          val a = rng.nextFloat() * 6.283f
          val r = rng.nextFloat() * 0.42f
          particles.add(
            FluidParticle(
              x = cos(a.toDouble()).toFloat() * r,
              y = 1.4f + rng.nextFloat() * 0.5f,
              z = sin(a.toDouble()).toFloat() * r,
              vy = -settings.flowSpeed * 0.8f,
            )
          )
        }
        // Pool at bottom
        while (particles.size < maxP) {
          particles.add(
            FluidParticle(
              x = (rng.nextFloat() - 0.5f) * halfBox * 1.7f,
              y = 0.08f + rng.nextFloat() * 0.18f,
              z = (rng.nextFloat() - 0.5f) * halfBox * 1.7f,
            )
          )
        }
      }
      FluidEmitterKind.POUR_STREAM, FluidEmitterKind.FOUNTAIN -> {
        repeat(maxP / 4) {
          particles.add(spawnEmitterParticle(settings, rng))
        }
      }
    }

    val radius = 0.24f
    val restDistSq = radius * radius
    val visc = settings.viscosity.coerceIn(0.02f, 0.95f)
    val frames = ArrayList<FluidFrameCache>(totalFrames)
    var cancelled = false

    for (f in 0 until totalFrames) {
      if (cancelFlag?.get() == true) {
        cancelled = true
        break
      }

      // Emit continuous stream particles
      if ((settings.emitter == FluidEmitterKind.POUR_STREAM || settings.emitter == FluidEmitterKind.FOUNTAIN) && particles.size < maxP) {
        val addCount = min(6, maxP - particles.size)
        repeat(addCount) { particles.add(spawnEmitterParticle(settings, rng)) }
      }

      // Two light substeps for stable liquid flow & splashes
      repeat(2) {
        val h = dt * 0.5f
        // Pairwise SPH-like pressure & viscosity
        for (i in 0 until particles.size) {
          val pi = particles[i]
          var fx = 0f; var fy = 0f; var fz = 0f
          var neighbors = 0
          for (j in i + 1 until particles.size) {
            val pj = particles[j]
            val dx = pj.x - pi.x
            val dy = pj.y - pi.y
            val dz = pj.z - pi.z
            val d2 = dx * dx + dy * dy + dz * dz
            if (d2 < restDistSq && d2 > 1e-6f) {
              val d = sqrt(d2)
              val q = 1f - d / radius
              val press = q * 9.5f * settings.density.coerceIn(0.3f, 2.5f)
              val nx = dx / d; val ny = dy / d; val nz = dz / d
              fx -= nx * press; fy -= ny * press; fz -= nz * press
              pj.vx += nx * press * h; pj.vy += ny * press * h; pj.vz += nz * press * h
              // Viscosity velocity blending
              val vMix = visc * q * 0.25f
              val dvx = pj.vx - pi.vx; val dvy = pj.vy - pi.vy; val dvz = pj.vz - pi.vz
              pi.vx += dvx * vMix; pi.vy += dvy * vMix; pi.vz += dvz * vMix
              pj.vx -= dvx * vMix; pj.vy -= dvy * vMix; pj.vz -= dvz * vMix
              neighbors++
            }
          }
          pi.vx += fx * h
          pi.vy += (fy + settings.gravity) * h
          pi.vz += fz * h
          pi.x += pi.vx * h
          pi.y += pi.vy * h
          pi.z += pi.vz * h

          // Container wall & floor collisions
          if (pi.y < 0.04f) {
            pi.y = 0.04f
            if (pi.vy < -1.1f && settings.enableFoam) pi.isFoam = true
            pi.vy = -pi.vy * 0.25f
            pi.vx *= (1f - visc * 0.12f)
            pi.vz *= (1f - visc * 0.12f)
          }
          if (pi.x < -halfBox) { pi.x = -halfBox; pi.vx = abs(pi.vx) * 0.3f }
          if (pi.x > halfBox) { pi.x = halfBox; pi.vx = -abs(pi.vx) * 0.3f }
          if (pi.z < -halfBox) { pi.z = -halfBox; pi.vz = abs(pi.vz) * 0.3f }
          if (pi.z > halfBox) { pi.z = halfBox; pi.vz = -abs(pi.vz) * 0.3f }

          // Scene object sphere collision
          for (col in colliders) {
            val dx = pi.x - col.center.x
            val dy = pi.y - col.center.y
            val dz = pi.z - col.center.z
            val d2 = dx * dx + dy * dy + dz * dz
            val minR = col.radius + 0.08f
            if (d2 < minR * minR && d2 > 1e-6f) {
              val d = sqrt(d2)
              val nx = dx / d; val ny = dy / d; val nz = dz / d
              pi.x = col.center.x + nx * minR
              pi.y = col.center.y + ny * minR
              pi.z = col.center.z + nz * minR
              val vn = pi.vx * nx + pi.vy * ny + pi.vz * nz
              if (vn < 0f) {
                pi.vx -= 1.4f * vn * nx
                pi.vy -= 1.4f * vn * ny
                pi.vz -= 1.4f * vn * nz
                if (settings.enableFoam) pi.isFoam = true
              }
            }
          }

          val speed2 = pi.vx * pi.vx + pi.vy * pi.vy + pi.vz * pi.vz
          if (settings.enableFoam && speed2 > 5.2f && neighbors <= 2) pi.isFoam = true
          else if (speed2 < 1.2f) pi.isFoam = false
        }
      }

      val foamCount = particles.count { it.isFoam }
      val mesh = buildLiquidSurfaceMesh(particles, halfBox, meshRes, materialId, f)
      frames.add(FluidFrameCache(f, mesh, particles.size, foamCount))
      onProgress?.invoke((f + 1).toFloat() / totalFrames)
    }

    return BakedFluidCache(fluidObjectId, FluidSimMode.LIQUID, fps, frames, cancelled)
  }

  private fun spawnEmitterParticle(settings: FluidSimSettings, rng: Random): FluidParticle {
    val jitterX = (rng.nextFloat() - 0.5f) * 0.16f
    val jitterZ = (rng.nextFloat() - 0.5f) * 0.16f
    return if (settings.emitter == FluidEmitterKind.FOUNTAIN) {
      val a = rng.nextFloat() * 6.283f
      val r = 0.25f + rng.nextFloat() * 0.35f
      FluidParticle(
        x = jitterX,
        y = 0.25f,
        z = jitterZ,
        vx = cos(a.toDouble()).toFloat() * r * settings.flowSpeed,
        vy = (2.4f + rng.nextFloat() * 0.8f) * settings.flowSpeed,
        vz = sin(a.toDouble()).toFloat() * r * settings.flowSpeed,
      )
    } else {
      FluidParticle(
        x = -0.35f + jitterX,
        y = 1.65f,
        z = jitterZ,
        vx = settings.flowSpeed * 0.65f,
        vy = -0.35f,
        vz = (rng.nextFloat() - 0.5f) * 0.25f,
      )
    }
  }

  /** Builds a real 3D heightfield liquid surface mesh from simulated SPH particles. */
  private fun buildLiquidSurfaceMesh(
    particles: List<FluidParticle>,
    halfBox: Float,
    res: Int,
    materialId: String,
    frameIdx: Int,
  ): MeshPrimitive {
    val n = res.coerceIn(8, 24)
    val count = (n + 1) * (n + 1)
    val positions = FloatArray(count * 3)
    val uvs = FloatArray(count * 2)
    val influence = FloatArray(count)
    val span = halfBox * 2f
    val sigma2 = (span / n * 1.9f).let { it * it }

    for (gz in 0..n) {
      val vz = gz.toFloat() / n
      val pz = -halfBox + vz * span
      for (gx in 0..n) {
        val vx = gx.toFloat() / n
        val px = -halfBox + vx * span
        var hMax = 0.02f
        var sumW = 0f
        var sumY = 0f
        for (p in particles) {
          val dx = p.x - px
          val dz = p.z - pz
          val d2 = dx * dx + dz * dz
          if (d2 < sigma2 * 3.5f) {
            val w = kotlin.math.exp((-d2 / sigma2).toDouble()).toFloat()
            sumW += w
            sumY += p.y * w
            if (p.y * w > hMax) hMax = p.y * w
          }
        }
        val idx = gz * (n + 1) + gx
        val height = if (sumW > 0.04f) (sumY / sumW).coerceIn(0.02f, 2.2f) else 0.02f
        influence[idx] = sumW
        positions[idx * 3] = px
        positions[idx * 3 + 1] = height
        positions[idx * 3 + 2] = pz
        uvs[idx * 2] = vx
        uvs[idx * 2 + 1] = vz
      }
    }

    val indices = ArrayList<Int>(n * n * 6)
    for (gz in 0 until n) {
      for (gx in 0 until n) {
        val i0 = gz * (n + 1) + gx
        val i1 = i0 + 1
        val i2 = i0 + (n + 1)
        val i3 = i2 + 1
        if (influence[i0] > 0.03f || influence[i1] > 0.03f || influence[i2] > 0.03f || influence[i3] > 0.03f) {
          indices.add(i0); indices.add(i2); indices.add(i1)
          indices.add(i1); indices.add(i2); indices.add(i3)
        }
      }
    }
    if (indices.isEmpty()) {
      indices.addAll(listOf(0, n + 1, 1))
    }
    val idxArr = indices.toIntArray()
    val normals = SculptEngine.recomputeVertexNormals(positions, idxArr, count)
    return MeshPrimitive(
      id = "prim_fluid_${frameIdx}_${UUID.randomUUID().toString().take(4)}",
      positions = positions,
      normals = normals,
      uvs = uvs,
      indices = idxArr,
      materialId = materialId,
      bounds = AABB.fromPositions(positions),
    )
  }

  /** Lightweight Eulerian smoke/gas plume simulation producing layered volumetric shell geometry. */
  private fun bakeSmoke(
    fluidObjectId: String,
    materialId: String,
    settings: FluidSimSettings,
    totalFrames: Int,
    fps: Int,
    cancelFlag: AtomicBoolean?,
    onProgress: ((Float) -> Unit)?,
  ): BakedFluidCache {
    val g = settings.quality.smokeRes.coerceIn(8, 20)
    val densityField = FloatArray(g * g)
    val nextField = FloatArray(g * g)
    val frames = ArrayList<FluidFrameCache>(totalFrames)
    var cancelled = false
    val wind = settings.windStrength.coerceIn(-3f, 3f)

    for (f in 0 until totalFrames) {
      if (cancelFlag?.get() == true) {
        cancelled = true
        break
      }
      // Inject smoke source at bottom center
      val mid = g / 2
      for (dx in -1..1) {
        val sx = (mid + dx).coerceIn(1, g - 2)
        densityField[1 * g + sx] = min(1.0f, densityField[1 * g + sx] + 0.65f * settings.density.coerceIn(0.4f, 2f))
      }
      // Advect upward with buoyancy + horizontal curl wind + dissipation
      for (y in 1 until g - 1) {
        for (x in 1 until g - 1) {
          val sway = sin((f * 0.25f + y * 0.55f).toDouble()).toFloat() * 0.35f + wind * 0.15f
          val srcX = (x - sway).coerceIn(1f, (g - 2).toFloat()).toInt()
          val srcY = (y - 1).coerceIn(0, g - 1)
          val avg = (densityField[srcY * g + srcX] * 0.65f +
            densityField[srcY * g + (srcX - 1).coerceAtLeast(0)] * 0.175f +
            densityField[srcY * g + (srcX + 1).coerceAtMost(g - 1)] * 0.175f)
          nextField[y * g + x] = (avg * (0.94f - settings.viscosity * 0.04f)).coerceIn(0f, 1f)
        }
      }
      System.arraycopy(nextField, 0, densityField, 0, densityField.size)

      // Convert active smoke cells to stacked shell quads
      val pos = ArrayList<Float>()
      val uv = ArrayList<Float>()
      val idx = ArrayList<Int>()
      var activeCells = 0
      val cellW = (settings.containerSize * 0.85f) / g
      for (y in 0 until g) {
        for (x in 0 until g) {
          val d = densityField[y * g + x]
          if (d < 0.08f) continue
          activeCells++
          val cx = (x - g * 0.5f) * cellW
          val cy = y * cellW
          val r = cellW * (0.45f + d * 0.55f)
          val base = pos.size / 3
          pos.addAll(listOf(cx - r, cy - r, 0f, cx + r, cy - r, 0f, cx + r, cy + r, 0f, cx - r, cy + r, 0f))
          uv.addAll(listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))
          idx.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
        }
      }
      if (pos.isEmpty()) {
        pos.addAll(listOf(-0.1f, 0f, 0f, 0.1f, 0f, 0f, 0f, 0.2f, 0f))
        uv.addAll(listOf(0f, 0f, 1f, 0f, 0.5f, 1f))
        idx.addAll(listOf(0, 1, 2))
      }
      val posArr = pos.toFloatArray()
      val idxArr = idx.toIntArray()
      val prim = MeshPrimitive(
        id = "prim_smoke_${f}_${UUID.randomUUID().toString().take(4)}",
        positions = posArr,
        normals = SculptEngine.recomputeVertexNormals(posArr, idxArr, posArr.size / 3),
        uvs = uv.toFloatArray(),
        indices = idxArr,
        materialId = materialId,
        bounds = AABB.fromPositions(posArr),
      )
      frames.add(FluidFrameCache(f, prim, activeCells, 0))
      onProgress?.invoke((f + 1).toFloat() / totalFrames)
    }

    return BakedFluidCache(fluidObjectId, FluidSimMode.SMOKE, fps, frames, cancelled)
  }

  /** Applies a baked fluid/smoke frame directly into SceneData for live viewport preview & scrubbing. */
  fun applyFrameToScene(scene: SceneData, cache: BakedFluidCache, frameIndex: Int, materialId: String): SceneData {
    val frame = cache.frameAt(frameIndex) ?: return scene
    val existing = scene.findObject(cache.fluidObjectId)
    return if (existing != null) {
      scene.copy(
        objects = scene.objects.map { o ->
          if (o.id == cache.fluidObjectId) o.copy(primitives = listOf(frame.primitive)) else o
        }
      )
    } else {
      val obj = SceneObject(
        id = cache.fluidObjectId,
        name = if (cache.mode == FluidSimMode.LIQUID) "Liquid Domain" else "Smoke Plume",
        type = ObjectType.MESH,
        transform = Transform(),
        primitives = listOf(frame.primitive),
        materialId = materialId,
      )
      scene.copy(objects = scene.objects + obj)
    }
  }

  fun exportFrameToObj(frame: FluidFrameCache, name: String = "fluid_surface"): String {
    val sb = StringBuilder()
    sb.appendLine("# POLYFORGE Fluid Export: $name (Frame ${frame.frameIndex})")
    var i = 0
    while (i + 2 < frame.primitive.positions.size) {
      sb.appendLine("v ${frame.primitive.positions[i]} ${frame.primitive.positions[i + 1]} ${frame.primitive.positions[i + 2]}")
      i += 3
    }
    var t = 0
    while (t + 2 < frame.primitive.indices.size) {
      sb.appendLine("f ${frame.primitive.indices[t] + 1} ${frame.primitive.indices[t + 1] + 1} ${frame.primitive.indices[t + 2] + 1}")
      t += 3
    }
    return sb.toString()
  }
}

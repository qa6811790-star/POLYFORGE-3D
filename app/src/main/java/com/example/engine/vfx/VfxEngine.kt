package com.example.engine.vfx

import com.example.engine.math.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class VfxPreset(val label: String) {
  SMOKE("Smoke"),
  FIRE("Fire"),
  WATER("Water"),
  FLUID_SWIRL("Fluid"),
  EXPLOSION("Explosion"),
}

data class VfxSettings(
  val enabled: Boolean = false,
  val playing: Boolean = true,
  val preset: VfxPreset = VfxPreset.FIRE,
  val origin: Vec3 = Vec3(0f, 0.2f, 0f),
  val particleCount: Int = 240,
  val speed: Float = 1.0f,
  val particleSize: Float = 1.0f,
  val smokeDensity: Float = 0.72f,
  val fireIntensity: Float = 1.0f,
  val windStrength: Float = 0.6f,
  val windDirDeg: Float = 20f,
  val cloudVolumeEndpointUrl: String = "",
)

/**
 * Snapshot buffer consumed directly by ViewportRenderer's GPU point-sprite shader.
 */
class VfxRenderBuffer(
  val positions: FloatArray,
  val colors: FloatArray,
  val sizes: FloatArray,
  val count: Int,
  val additiveBlend: Boolean,
)

/**
 * Real-time GPU-rendered particle & curl-advected fluid VFX simulator for Android.
 * NOTE: Provides mobile-optimized particle/swirl approximations (smoke, fire, water,
 * fluid vortex, explosion). Full volumetric Navier-Stokes / OpenVDB fluid sims exceed
 * mobile GPU budgets and should use an optional external cloud rendering endpoint.
 */
class VfxSystem {

  private class Particle(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var age: Float = 0f,
    var life: Float = 1f,
    var seed: Float = 0f,
  )

  private val particles = ArrayList<Particle>()
  private var posBuf = FloatArray(0)
  private var colBuf = FloatArray(0)
  private var sizeBuf = FloatArray(0)
  private var rng = Random(1337)
  private var simTime = 0f
  private var lastPreset: VfxPreset? = null

  @Volatile var latestBuffer: VfxRenderBuffer? = null
    private set

  fun reset(settings: VfxSettings) {
    particles.clear()
    simTime = 0f
    lastPreset = settings.preset
    ensureCount(settings.particleCount.coerceIn(32, 800))
    for (p in particles) {
      respawn(p, settings, prewarm = true)
    }
    publishBuffer(settings)
  }

  fun triggerExplosion(settings: VfxSettings) {
    ensureCount(settings.particleCount.coerceIn(64, 800))
    for (p in particles) {
      respawn(p, settings.copy(preset = VfxPreset.EXPLOSION), prewarm = false)
    }
    lastPreset = VfxPreset.EXPLOSION
    publishBuffer(settings.copy(preset = VfxPreset.EXPLOSION))
  }

  fun step(settings: VfxSettings, dtSec: Float) {
    if (!settings.enabled) {
      latestBuffer = null
      return
    }
    if (lastPreset != settings.preset || particles.size != settings.particleCount.coerceIn(32, 800)) {
      reset(settings)
    }
    if (!settings.playing) {
      publishBuffer(settings)
      return
    }

    val dt = dtSec.coerceIn(0.004f, 0.05f)
    simTime += dt
    val windRad = Math.toRadians(settings.windDirDeg.toDouble())
    val wx = (cos(windRad) * settings.windStrength).toFloat()
    val wz = (sin(windRad) * settings.windStrength).toFloat()
    val spd = settings.speed.coerceIn(0.1f, 3.0f)

    for (p in particles) {
      p.age += dt * spd
      if (p.age >= p.life) {
        respawn(p, settings, prewarm = false)
        continue
      }

      when (settings.preset) {
        VfxPreset.SMOKE -> {
          val curlX = sin(simTime * 1.4f + p.y * 2.1f + p.seed * 6.28f) * 0.45f
          val curlZ = cos(simTime * 1.2f + p.y * 1.8f + p.seed * 6.28f) * 0.45f
          p.vx += (wx * 0.7f + curlX - p.vx * 0.8f) * dt
          p.vz += (wz * 0.7f + curlZ - p.vz * 0.8f) * dt
          p.vy += (0.55f - p.vy * 0.4f) * dt
        }

        VfxPreset.FIRE -> {
          val flickX = sin(simTime * 6.2f + p.y * 5.0f + p.seed * 12f) * 0.85f
          val flickZ = cos(simTime * 5.4f + p.y * 4.5f + p.seed * 12f) * 0.85f
          p.vx += (wx * 0.55f + flickX - p.vx * 2.1f) * dt
          p.vz += (wz * 0.55f + flickZ - p.vz * 2.1f) * dt
          p.vy += (2.4f * settings.fireIntensity - p.vy * 1.1f) * dt
        }

        VfxPreset.WATER -> {
          p.vy -= 7.2f * dt
          p.vx += wx * 0.3f * dt
          p.vz += wz * 0.3f * dt
          if (p.y + p.vy * dt * spd < 0.02f && p.vy < 0f) {
            p.y = 0.02f
            p.vy = -p.vy * 0.38f
            p.vx *= 0.72f
            p.vz *= 0.72f
          }
        }

        VfxPreset.FLUID_SWIRL -> {
          // Divergence-free helical vortex approximation around emitter origin
          val rx = p.x - settings.origin.x
          val rz = p.z - settings.origin.z
          val dist = sqrt(rx * rx + rz * rz).coerceAtLeast(0.08f)
          val tx = -rz / dist
          val tz = rx / dist
          val pull = (1.1f - dist) * 1.4f
          p.vx += (tx * 2.2f + (rx / dist) * pull + wx * 0.4f - p.vx * 1.6f) * dt
          p.vz += (tz * 2.2f + (rz / dist) * pull + wz * 0.4f - p.vz * 1.6f) * dt
          p.vy += (sin(simTime * 2.2f + dist * 3.0f + p.seed * 6.28f) * 1.2f - (p.y - (settings.origin.y + 0.8f)) * 1.2f - p.vy * 1.2f) * dt
        }

        VfxPreset.EXPLOSION -> {
          p.vx *= (1f - 1.35f * dt).coerceIn(0f, 1f)
          p.vz *= (1f - 1.35f * dt).coerceIn(0f, 1f)
          p.vy = (p.vy - 1.6f * dt) * (1f - 0.8f * dt).coerceIn(0f, 1f)
          p.vx += wx * 0.2f * dt
          p.vz += wz * 0.2f * dt
        }
      }

      p.x += p.vx * dt * spd
      p.y += p.vy * dt * spd
      p.z += p.vz * dt * spd
    }

    publishBuffer(settings)
  }

  private fun ensureCount(target: Int) {
    while (particles.size < target) particles.add(Particle())
    while (particles.size > target) particles.removeAt(particles.lastIndex)
    if (posBuf.size != target * 3) posBuf = FloatArray(target * 3)
    if (colBuf.size != target * 4) colBuf = FloatArray(target * 4)
    if (sizeBuf.size != target) sizeBuf = FloatArray(target)
  }

  private fun respawn(p: Particle, settings: VfxSettings, prewarm: Boolean) {
    val ox = settings.origin.x
    val oy = settings.origin.y
    val oz = settings.origin.z
    p.seed = rng.nextFloat()
    val angle = rng.nextFloat() * 2f * PI.toFloat()

    when (settings.preset) {
      VfxPreset.SMOKE -> {
        val r = rng.nextFloat() * 0.35f
        p.x = ox + cos(angle) * r
        p.y = oy + (if (prewarm) rng.nextFloat() * 2.8f else 0f)
        p.z = oz + sin(angle) * r
        p.vx = (rng.nextFloat() - 0.5f) * 0.35f
        p.vy = 0.6f + rng.nextFloat() * 0.7f
        p.vz = (rng.nextFloat() - 0.5f) * 0.35f
        p.life = 2.6f + rng.nextFloat() * 1.8f
      }

      VfxPreset.FIRE -> {
        val r = rng.nextFloat() * 0.28f
        p.x = ox + cos(angle) * r
        p.y = oy + (if (prewarm) rng.nextFloat() * 1.1f else 0f)
        p.z = oz + sin(angle) * r
        p.vx = (rng.nextFloat() - 0.5f) * 0.4f
        p.vy = 1.2f + rng.nextFloat() * 1.4f
        p.vz = (rng.nextFloat() - 0.5f) * 0.4f
        p.life = 0.75f + rng.nextFloat() * 0.85f
      }

      VfxPreset.WATER -> {
        val r = rng.nextFloat() * 0.14f
        p.x = ox + cos(angle) * r
        p.y = oy + 0.1f + (if (prewarm) rng.nextFloat() * 1.4f else 0f)
        p.z = oz + sin(angle) * r
        val spread = 0.4f + rng.nextFloat() * 1.15f
        p.vx = cos(angle) * spread
        p.vy = 2.8f + rng.nextFloat() * 1.8f
        p.vz = sin(angle) * spread
        p.life = 1.5f + rng.nextFloat() * 0.9f
      }

      VfxPreset.FLUID_SWIRL -> {
        val r = 0.4f + rng.nextFloat() * 0.9f
        p.x = ox + cos(angle) * r
        p.y = oy + 0.25f + rng.nextFloat() * 1.4f
        p.z = oz + sin(angle) * r
        p.vx = -sin(angle) * 1.4f
        p.vy = (rng.nextFloat() - 0.5f) * 0.4f
        p.vz = cos(angle) * 1.4f
        p.life = 3.0f + rng.nextFloat() * 2.0f
      }

      VfxPreset.EXPLOSION -> {
        val elev = (rng.nextFloat() - 0.2f) * PI.toFloat() * 0.8f
        val burst = 1.6f + rng.nextFloat() * 3.8f
        p.x = ox
        p.y = oy + 0.35f
        p.z = oz
        p.vx = cos(angle) * cos(elev) * burst
        p.vy = sin(elev).coerceAtLeast(-0.15f) * burst + 1.1f
        p.vz = sin(angle) * cos(elev) * burst
        p.life = 0.9f + rng.nextFloat() * 1.2f
      }
    }
    p.age = if (prewarm) rng.nextFloat() * p.life * 0.85f else 0f
  }

  private fun publishBuffer(settings: VfxSettings) {
    val count = particles.size
    val szScale = settings.particleSize.coerceIn(0.3f, 2.8f)
    val density = settings.smokeDensity.coerceIn(0.1f, 1.5f)
    val fireInt = settings.fireIntensity.coerceIn(0.2f, 2.0f)

    for (i in 0 until count) {
      val p = particles[i]
      val t = (p.age / p.life.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
      val b3 = i * 3
      val b4 = i * 4
      posBuf[b3] = p.x
      posBuf[b3 + 1] = p.y
      posBuf[b3 + 2] = p.z

      when (settings.preset) {
        VfxPreset.SMOKE -> {
          val grey = 0.42f - t * 0.22f
          colBuf[b4] = grey
          colBuf[b4 + 1] = grey + 0.01f
          colBuf[b4 + 2] = grey + 0.03f
          colBuf[b4 + 3] = (sin(t * PI).toFloat() * 0.52f * density).coerceIn(0f, 0.9f)
          sizeBuf[i] = (20f + t * 52f) * szScale
        }

        VfxPreset.FIRE -> {
          // Blackbody ramp: bright white-yellow -> orange -> deep red -> smoke fade
          val r = (1.0f * fireInt).coerceIn(0f, 1f)
          val g = ((1.0f - t * 1.25f).coerceIn(0f, 1f) * fireInt).coerceIn(0f, 1f)
          val b = ((0.55f - t * 1.9f).coerceIn(0f, 1f) * fireInt).coerceIn(0f, 1f)
          colBuf[b4] = r; colBuf[b4 + 1] = g; colBuf[b4 + 2] = b
          colBuf[b4 + 3] = ((1f - t) * 0.85f).coerceIn(0f, 1f)
          sizeBuf[i] = (34f - t * 18f).coerceAtLeast(8f) * szScale
        }

        VfxPreset.WATER -> {
          colBuf[b4] = 0.36f + t * 0.28f
          colBuf[b4 + 1] = 0.72f + t * 0.16f
          colBuf[b4 + 2] = 0.98f
          colBuf[b4 + 3] = ((1f - t * 0.75f) * 0.78f).coerceIn(0f, 1f)
          sizeBuf[i] = (18f + t * 10f) * szScale
        }

        VfxPreset.FLUID_SWIRL -> {
          val pulse = 0.5f + 0.5f * sin(t * PI.toFloat() * 2f + p.seed * 6f)
          colBuf[b4] = 0.18f + pulse * 0.26f
          colBuf[b4 + 1] = 0.78f - pulse * 0.12f
          colBuf[b4 + 2] = 0.98f
          colBuf[b4 + 3] = (sin(t * PI).toFloat() * 0.72f * density).coerceIn(0f, 0.95f)
          sizeBuf[i] = (24f + pulse * 14f) * szScale
        }

        VfxPreset.EXPLOSION -> {
          val r = (1.0f - t * 0.55f).coerceIn(0.2f, 1f)
          val g = ((0.95f - t * 1.45f).coerceIn(0.08f, 1f))
          val b = ((0.45f - t * 1.8f).coerceIn(0.04f, 1f))
          colBuf[b4] = r; colBuf[b4 + 1] = g; colBuf[b4 + 2] = b
          colBuf[b4 + 3] = ((1f - t * t) * 0.92f * fireInt).coerceIn(0f, 1f)
          sizeBuf[i] = (22f + t * 56f) * szScale
        }
      }
    }

    latestBuffer = VfxRenderBuffer(
      positions = posBuf,
      colors = colBuf,
      sizes = sizeBuf,
      count = count,
      additiveBlend = settings.preset == VfxPreset.FIRE || settings.preset == VfxPreset.EXPLOSION,
    )
  }
}

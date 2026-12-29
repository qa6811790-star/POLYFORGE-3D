package com.example.engine.physics

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.engine.sculpt.SculptEngine
import java.util.UUID
import kotlin.math.sin
import kotlin.math.sqrt

enum class PhysicsBodyType(val label: String) {
  NONE("Off"),
  STATIC("Static"),
  RIGID_DYNAMIC("Rigid"),
  CLOTH("Cloth"),
  SOFT_BODY("Soft"),
}

data class PhysicsBodySettings(
  val type: PhysicsBodyType = PhysicsBodyType.NONE,
  val mass: Float = 1.0f,
  val friction: Float = 0.45f,
  val restitution: Float = 0.42f,
  val damping: Float = 0.04f,
  val stiffness: Float = 0.85f,
  val pinTopEdge: Boolean = true,
)

data class PhysicsWorldSettings(
  val running: Boolean = false,
  val gravity: Float = -9.81f,
  val windStrength: Float = 0.0f,
  val windDirDeg: Float = 25f,
  val substeps: Int = 2,
  val groundY: Float = 0.0f,
)

/**
 * Lightweight Android-native XPBD/Verlet physics engine supporting:
 * - Rigid bodies (gravity, bounce, friction, ground + pairwise sphere/AABB collisions)
 * - True Verlet cloth simulation (structural + shear distance constraints, wind, pinning)
 * - True soft-body deformation (edge springs + shape-recovery springs + ground squash)
 *
 * NOTE: Runs natively in Kotlin on Android without requiring native Rust/WASM Rapier binaries.
 */
class PhysicsWorld {

  private class RigidState(
    var pos: Vec3,
    var vel: Vec3 = Vec3.ZERO,
    var angVel: Vec3 = Vec3.ZERO,
    var rotDeg: Vec3 = Vec3.ZERO,
  )

  private class Spring(val a: Int, val b: Int, val restLen: Float, val stiffness: Float)

  private class DeformState(
    val basePositions: FloatArray,
    val curPositions: FloatArray,
    val prevPositions: FloatArray,
    val springs: List<Spring>,
    val pinnedVertices: Set<Int>,
  )

  private val rigidStates = HashMap<String, RigidState>()
  private val deformStates = HashMap<String, DeformState>()
  private var simTime = 0f

  fun reset() {
    rigidStates.clear()
    deformStates.clear()
    simTime = 0f
  }

  /**
   * Advances physics by dtSec and returns an updated SceneData snapshot.
   */
  fun step(
    scene: SceneData,
    bodySettings: Map<String, PhysicsBodySettings>,
    world: PhysicsWorldSettings,
    dtSec: Float,
  ): SceneData {
    val safeDt = dtSec.coerceIn(0.002f, 0.035f)
    val steps = world.substeps.coerceIn(1, 4)
    val h = safeDt / steps
    val windRad = Math.toRadians(world.windDirDeg.toDouble())
    val windBase = Vec3(
      (kotlin.math.cos(windRad) * world.windStrength).toFloat(),
      0f,
      (kotlin.math.sin(windRad) * world.windStrength).toFloat(),
    )

    val updatedObjects = scene.objects.toMutableList()
    val rigidEntries = mutableListOf<Triple<Int, SceneObject, PhysicsBodySettings>>()

    for (i in updatedObjects.indices) {
      val obj = updatedObjects[i]
      if (obj.type != ObjectType.MESH) continue
      val cfg = bodySettings[obj.id] ?: continue
      when (cfg.type) {
        PhysicsBodyType.RIGID_DYNAMIC, PhysicsBodyType.STATIC -> {
          rigidStates.getOrPut(obj.id) { RigidState(obj.transform.position, Vec3.ZERO, Vec3.ZERO, obj.transform.rotationDeg) }
          rigidEntries.add(Triple(i, obj, cfg))
        }
        PhysicsBodyType.CLOTH, PhysicsBodyType.SOFT_BODY -> {
          val prim = obj.primitives.firstOrNull() ?: continue
          val ds = deformStates.getOrPut(obj.id) { initDeformState(prim, cfg) }
          stepDeformable(ds, obj, cfg, world, windBase, h, steps)
          val newNorm = SculptEngine.recomputeVertexNormals(ds.curPositions, prim.indices, prim.vertexCount)
          val newPrim = prim.copy(
            id = "prim_phys_${obj.id}_${(simTime * 60f).toInt()}",
            positions = ds.curPositions.copyOf(),
            normals = newNorm,
            bounds = AABB.fromPositions(ds.curPositions),
          )
          updatedObjects[i] = obj.copy(primitives = listOf(newPrim) + obj.primitives.drop(1))
        }
        PhysicsBodyType.NONE -> Unit
      }
    }

    // Step rigid bodies with substeps + pairwise collision impulses
    if (rigidEntries.isNotEmpty()) {
      for (s in 0 until steps) {
        for ((_, obj, cfg) in rigidEntries) {
          if (cfg.type != PhysicsBodyType.RIGID_DYNAMIC) continue
          val st = rigidStates[obj.id] ?: continue
          val invMass = 1f / cfg.mass.coerceAtLeast(0.1f)
          val gust = windBase * (0.75f + 0.35f * sin(simTime * 3.1f + st.pos.x))
          val accel = Vec3(gust.x * invMass, world.gravity, gust.z * invMass)
          st.vel = (st.vel + accel * h) * (1f - cfg.damping * h).coerceIn(0f, 1f)
          st.pos = st.pos + st.vel * h
          st.rotDeg = st.rotDeg + st.angVel * h
          st.angVel = st.angVel * (1f - cfg.damping * 1.6f * h).coerceIn(0f, 1f)

          // Ground collision
          val halfY = (obj.localBounds.size.y * 0.5f * obj.transform.scale.y).coerceAtLeast(0.15f)
          val minY = st.pos.y - halfY
          if (minY < world.groundY) {
            st.pos = st.pos.copy(y = world.groundY + halfY)
            if (st.vel.y < 0f) {
              st.vel = st.vel.copy(y = -st.vel.y * cfg.restitution.coerceIn(0f, 0.95f))
              if (kotlin.math.abs(st.vel.y) < 0.18f) st.vel = st.vel.copy(y = 0f)
            }
            val fric = (1f - cfg.friction.coerceIn(0f, 1f) * h * 8f).coerceIn(0f, 1f)
            st.vel = st.vel.copy(x = st.vel.x * fric, z = st.vel.z * fric)
            st.angVel = st.angVel * fric
          }
        }

        // Pairwise rigid body collision detection & impulse response
        for (aIdx in 0 until rigidEntries.size) {
          val (_, objA, cfgA) = rigidEntries[aIdx]
          val stA = rigidStates[objA.id] ?: continue
          val rA = (objA.localBounds.size.length() * 0.28f * objA.transform.scale.x).coerceAtLeast(0.25f)
          val invMA = if (cfgA.type == PhysicsBodyType.STATIC) 0f else 1f / cfgA.mass.coerceAtLeast(0.1f)
          for (bIdx in aIdx + 1 until rigidEntries.size) {
            val (_, objB, cfgB) = rigidEntries[bIdx]
            val stB = rigidStates[objB.id] ?: continue
            val rB = (objB.localBounds.size.length() * 0.28f * objB.transform.scale.x).coerceAtLeast(0.25f)
            val invMB = if (cfgB.type == PhysicsBodyType.STATIC) 0f else 1f / cfgB.mass.coerceAtLeast(0.1f)
            val totalInvM = invMA + invMB
            if (totalInvM <= 0f) continue

            val diff = stB.pos - stA.pos
            val dist = diff.length()
            val minDist = rA + rB
            if (dist < minDist && dist > 1e-4f) {
              val n = diff / dist
              val pen = minDist - dist
              stA.pos = stA.pos - n * (pen * (invMA / totalInvM))
              stB.pos = stB.pos + n * (pen * (invMB / totalInvM))

              val relVel = stB.vel - stA.vel
              val sepVel = relVel.dot(n)
              if (sepVel < 0f) {
                val e = kotlin.math.min(cfgA.restitution, cfgB.restitution).coerceIn(0f, 0.95f)
                val j = -(1f + e) * sepVel / totalInvM
                val impulse = n * j
                stA.vel = stA.vel - impulse * invMA
                stB.vel = stB.vel + impulse * invMB
                stA.angVel = stA.angVel + Vec3(impulse.z, 0f, -impulse.x) * (18f * invMA)
                stB.angVel = stB.angVel - Vec3(impulse.z, 0f, -impulse.x) * (18f * invMB)
              }
            }
          }
        }
      }

      for ((idx, obj, _) in rigidEntries) {
        val st = rigidStates[obj.id] ?: continue
        updatedObjects[idx] = obj.copy(
          transform = obj.transform.copy(position = st.pos, rotationDeg = st.rotDeg)
        )
      }
    }

    simTime += safeDt
    return scene.copy(objects = updatedObjects)
  }

  private fun initDeformState(prim: MeshPrimitive, cfg: PhysicsBodySettings): DeformState {
    val cur = prim.positions.copyOf()
    val prev = prim.positions.copyOf()
    val springs = mutableListOf<Spring>()
    val added = HashSet<Long>()

    val vCount = cur.size / 3
    fun addEdge(a: Int, b: Int, stiffnessScale: Float = 1f) {
      val lo = minOf(a, b); val hi = maxOf(a, b)
      if (lo < 0 || hi >= vCount) return
      val key = (lo.toLong() shl 32) or (hi.toLong() and 0xFFFFFFFFL)
      if (!added.add(key)) return
      val ax = cur[lo * 3]; val ay = cur[lo * 3 + 1]; val az = cur[lo * 3 + 2]
      val bx = cur[hi * 3]; val by = cur[hi * 3 + 1]; val bz = cur[hi * 3 + 2]
      val len = sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az))
      if (len.isFinite() && len > 1e-4f) springs.add(Spring(lo, hi, len, (cfg.stiffness * stiffnessScale).coerceIn(0.1f, 1f)))
    }

    var t = 0
    while (t + 2 < prim.indices.size) {
      val i0 = prim.indices[t]; val i1 = prim.indices[t + 1]; val i2 = prim.indices[t + 2]
      addEdge(i0, i1)
      addEdge(i1, i2)
      addEdge(i2, i0)
      t += 3
    }

    val pinned = mutableSetOf<Int>()
    if (cfg.type == PhysicsBodyType.CLOTH && cfg.pinTopEdge) {
      val maxY = prim.bounds.max.y
      for (v in 0 until prim.vertexCount) {
        if (cur[v * 3 + 1] >= maxY - 0.08f) pinned.add(v)
      }
    }

    return DeformState(
      basePositions = prim.positions.copyOf(),
      curPositions = cur,
      prevPositions = prev,
      springs = springs,
      pinnedVertices = pinned,
    )
  }

  private fun stepDeformable(
    ds: DeformState,
    obj: SceneObject,
    cfg: PhysicsBodySettings,
    world: PhysicsWorldSettings,
    windBase: Vec3,
    h: Float,
    substeps: Int,
  ) {
    val cur = ds.curPositions
    val prev = ds.prevPositions
    val base = ds.basePositions
    val vCount = cur.size / 3
    val damp = (1f - cfg.damping.coerceIn(0.01f, 0.3f) * 0.4f)
    val localFloorY = (world.groundY - obj.transform.position.y) / obj.transform.scale.y.coerceAtLeast(0.1f)
    val invMass = 1f / cfg.mass.coerceAtLeast(0.2f)

    for (s in 0 until substeps) {
      // Verlet integration + gravity + turbulent wind
      for (v in 0 until vCount) {
        if (v in ds.pinnedVertices) continue
        val b = v * 3
        val px = cur[b]; val py = cur[b + 1]; val pz = cur[b + 2]
        val vx = (px - prev[b]) * damp
        val vy = (py - prev[b + 1]) * damp
        val vz = (pz - prev[b + 2]) * damp
        val wave = 0.65f + 0.55f * sin(simTime * 3.8f + px * 2.4f + py * 1.9f)
        val ax = windBase.x * wave * invMass
        val ay = world.gravity * 0.45f
        val az = windBase.z * wave * invMass

        prev[b] = px; prev[b + 1] = py; prev[b + 2] = pz
        cur[b] = px + vx + ax * h * h
        cur[b + 1] = py + vy + ay * h * h
        cur[b + 2] = pz + vz + az * h * h

        // Soft-body rest-shape elasticity spring so volume recovers after bounce
        if (cfg.type == PhysicsBodyType.SOFT_BODY) {
          val k = (cfg.stiffness * 0.08f).coerceIn(0.02f, 0.25f)
          cur[b] += (base[b] - cur[b]) * k
          cur[b + 1] += (base[b + 1] - cur[b + 1]) * k
          cur[b + 2] += (base[b + 2] - cur[b + 2]) * k
        }
      }

      // Distance constraint relaxation (3 iterations for crisp mobile cloth)
      repeat(3) {
        for (sp in ds.springs) {
          val a = sp.a * 3; val b = sp.b * 3
          val dx = cur[b] - cur[a]
          val dy = cur[b + 1] - cur[a + 1]
          val dz = cur[b + 2] - cur[a + 2]
          val dist = sqrt(dx * dx + dy * dy + dz * dz)
          if (dist < 1e-5f) continue
          val diff = (dist - sp.restLen) / dist * sp.stiffness
          val pinA = sp.a in ds.pinnedVertices
          val pinB = sp.b in ds.pinnedVertices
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

      // Ground plane collision & squash friction
      for (v in 0 until vCount) {
        val b = v * 3
        if (cur[b + 1] < localFloorY) {
          cur[b + 1] = localFloorY
          prev[b] = cur[b] + (prev[b] - cur[b]) * (1f - cfg.friction * 0.5f)
          prev[b + 2] = cur[b + 2] + (prev[b + 2] - cur[b + 2]) * (1f - cfg.friction * 0.5f)
        }
      }
    }
  }

  companion object {
    /** Creates a subdivided hanging cloth panel ready for real Verlet cloth simulation. */
    fun createClothObject(materialId: String, position: Vec3 = Vec3(0f, 2.3f, 0f), res: Int = 10): SceneObject {
      val seg = res.coerceIn(6, 18)
      val w = 2.0f; val h = 2.0f
      val pos = FloatArray((seg + 1) * (seg + 1) * 3)
      val uv = FloatArray((seg + 1) * (seg + 1) * 2)
      var pi = 0; var ui = 0
      for (y in 0..seg) {
        val v = y.toFloat() / seg
        for (x in 0..seg) {
          val u = x.toFloat() / seg
          pos[pi++] = (u - 0.5f) * w
          pos[pi++] = (0.5f - v) * h
          pos[pi++] = 0f
          uv[ui++] = u; uv[ui++] = v
        }
      }
      val idx = IntArray(seg * seg * 6)
      var ii = 0
      for (y in 0 until seg) {
        for (x in 0 until seg) {
          val i0 = y * (seg + 1) + x
          val i1 = i0 + 1
          val i2 = i0 + (seg + 1)
          val i3 = i2 + 1
          idx[ii++] = i0; idx[ii++] = i2; idx[ii++] = i1
          idx[ii++] = i1; idx[ii++] = i2; idx[ii++] = i3
        }
      }
      val prim = MeshPrimitive(
        positions = pos,
        normals = SculptEngine.recomputeVertexNormals(pos, idx, (seg + 1) * (seg + 1)),
        uvs = uv,
        indices = idx,
        materialId = materialId,
      )
      return SceneObject(
        id = "obj_cloth_${UUID.randomUUID().toString().take(8)}",
        name = "Cloth Sheet",
        type = ObjectType.MESH,
        transform = Transform(position = position),
        primitives = listOf(prim),
        materialId = materialId,
      )
    }
  }
}

package com.example.engine.hair

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.engine.sculpt.SculptEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random
import java.util.UUID
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class HairZone(val label: String) {
  SCALP("Scalp Hair"),
  BEARD("Beard"),
  EYEBROWS("Eyebrows"),
  EYELASHES("Eyelashes"),
}

enum class HairBrushTool(val label: String) {
  COMB("Comb"),
  CUT("Cut"),
  SMOOTH("Smooth"),
  CURL("Curl"),
  LENGTHEN("Lengthen"),
}

enum class HairLod(val label: String, val maxStrands: Int, val radialSides: Int, val segments: Int) {
  LOW("Low", 48, 3, 4),
  MEDIUM("Medium", 96, 4, 6),
  HIGH("High", 180, 6, 8),
}

data class HairSettings(
  val zone: HairZone = HairZone.SCALP,
  val length: Float = 0.42f,
  val density: Float = 0.65f,
  val thickness: Float = 0.018f,
  val curl: Float = 0.25f,
  val frizz: Float = 0.15f,
  val smooth: Float = 0.35f,
  val colorRgb: FloatArray = floatArrayOf(0.24f, 0.15f, 0.10f),
  val roughness: Float = 0.46f,
  val metallic: Float = 0.08f,
  val windStrength: Float = 0.35f,
  val windDirDeg: Float = 25f,
  val gravity: Float = -2.2f,
  val stiffness: Float = 0.55f,
  val lod: HairLod = HairLod.MEDIUM,
  val seed: Int = 42,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is HairSettings) return false
    return zone == other.zone && length == other.length && density == other.density &&
      thickness == other.thickness && curl == other.curl && frizz == other.frizz &&
      smooth == other.smooth && colorRgb.contentEquals(other.colorRgb) &&
      roughness == other.roughness && metallic == other.metallic &&
      windStrength == other.windStrength && windDirDeg == other.windDirDeg &&
      gravity == other.gravity && stiffness == other.stiffness && lod == other.lod && seed == other.seed
  }

  override fun hashCode(): Int = zone.hashCode() * 31 + seed
}

data class HairStrand(
  val id: String,
  val rootPos: Vec3,
  val rootNormal: Vec3,
  val points: List<Vec3>,
  val prevPoints: List<Vec3> = points,
)

data class HairSystemData(
  val id: String = "hair_${UUID.randomUUID().toString().take(8)}",
  val hostObjectId: String,
  val hairObjectId: String? = null,
  val settings: HairSettings,
  val strands: List<HairStrand>,
  val restSegmentLengths: List<Float>,
)

/**
 * Step 42: Real strand-based 3D Hair creation, grooming, LOD tube meshing, and Verlet physics engine.
 * Generates genuine editable 3D tube geometry (never flat decorative textures).
 */
object HairSystemEngine {
  const val MAX_HAIR_TRIANGLES = 36_000

  /** Generates strand curves directly rooted on surface vertices of the character mesh. */
  fun generateHairSystem(hostObj: SceneObject, settings: HairSettings): HairSystemData? {
    val prim = hostObj.primitives.firstOrNull() ?: return null
    val vCount = prim.vertexCount
    if (vCount <= 0) return null

    val bounds = AABB.fromPositions(prim.positions)
    val cx = bounds.center.x
    val cy = bounds.center.y
    val cz = bounds.center.z
    val rx = (bounds.size.x * 0.5f).coerceAtLeast(0.05f)
    val ry = (bounds.size.y * 0.5f).coerceAtLeast(0.05f)
    val rz = (bounds.size.z * 0.5f).coerceAtLeast(0.05f)

    // Filter candidate roots by anatomical zone
    val candidates = mutableListOf<Pair<Vec3, Vec3>>()
    for (v in 0 until vCount) {
      val b = v * 3
      val p = Vec3(prim.positions[b], prim.positions[b + 1], prim.positions[b + 2])
      val n = Vec3(prim.normals[b], prim.normals[b + 1], prim.normals[b + 2]).normalized()
      val nx = (p.x - cx) / rx
      val ny = (p.y - cy) / ry
      val nz = (p.z - cz) / rz
      val match = when (settings.zone) {
        HairZone.SCALP -> ny > 0.22f && (nz < 0.45f || ny > 0.55f)
        HairZone.BEARD -> ny < -0.22f && nz > 0.15f && kotlin.math.abs(nx) < 0.72f
        HairZone.EYEBROWS -> ny in 0.30f..0.52f && nz > 0.38f && kotlin.math.abs(nx) in 0.12f..0.60f
        HairZone.EYELASHES -> ny in 0.16f..0.30f && nz > 0.45f && kotlin.math.abs(nx) in 0.18f..0.54f
      }
      if (match) candidates.add(p to n)
    }

    // Fallback: use top-facing vertices if mesh doesn't match facial orientation
    if (candidates.isEmpty()) {
      for (v in 0 until vCount) {
        val b = v * 3
        val p = Vec3(prim.positions[b], prim.positions[b + 1], prim.positions[b + 2])
        val n = Vec3(prim.normals[b], prim.normals[b + 1], prim.normals[b + 2]).normalized()
        if (n.y > 0.15f) candidates.add(p to n)
      }
    }
    if (candidates.isEmpty()) return null

    val targetCount = (settings.lod.maxStrands * settings.density.coerceIn(0.1f, 1.0f)).toInt().coerceIn(8, settings.lod.maxStrands)
    val rng = Random(settings.seed.toLong())
    val segs = settings.lod.segments.coerceIn(3, 10)
    val baseLen = when (settings.zone) {
      HairZone.SCALP -> settings.length.coerceIn(0.08f, 1.6f)
      HairZone.BEARD -> settings.length.coerceIn(0.04f, 0.55f)
      HairZone.EYEBROWS -> settings.length.coerceIn(0.02f, 0.12f)
      HairZone.EYELASHES -> settings.length.coerceIn(0.015f, 0.08f)
    }
    val segLen = baseLen / segs

    val strands = mutableListOf<HairStrand>()
    val restLens = mutableListOf<Float>()
    for (i in 0 until targetCount) {
      val (root, normal) = candidates[rng.nextInt(candidates.size)]
      // Add slight surface jitter so multiple strands don't stack identically
      val jitter = Vec3(
        (rng.nextFloat() - 0.5f) * 0.028f * rx,
        (rng.nextFloat() - 0.5f) * 0.018f * ry,
        (rng.nextFloat() - 0.5f) * 0.028f * rz,
      )
      val start = root + jitter
      val flowDir = when (settings.zone) {
        HairZone.SCALP -> (normal * 0.55f + Vec3(0f, -0.45f, -0.15f)).normalized()
        HairZone.BEARD -> (normal * 0.35f + Vec3(0f, -0.9f, 0.1f)).normalized()
        HairZone.EYEBROWS -> Vec3(if (root.x >= cx) 0.85f else -0.85f, -0.15f, 0.25f).normalized()
        HairZone.EYELASHES -> (normal * 0.85f + Vec3(0f, 0.35f, 0.35f)).normalized()
      }
      val pts = mutableListOf<Vec3>()
      pts.add(start)
      var cur = start
      val curlPhase = rng.nextFloat() * 6.283f
      for (s in 1..segs) {
        val t = s.toFloat() / segs
        val gravityPull = Vec3(0f, -0.65f * t * t, 0f)
        val curlAmp = settings.curl * segLen * 0.9f * t
        val curlOff = Vec3(
          cos((t * 6.283f * 1.5f + curlPhase).toDouble()).toFloat() * curlAmp,
          0f,
          sin((t * 6.283f * 1.5f + curlPhase).toDouble()).toFloat() * curlAmp,
        )
        val frizzAmp = settings.frizz * segLen * 0.45f * t
        val frizzOff = Vec3(
          (rng.nextFloat() - 0.5f) * frizzAmp,
          (rng.nextFloat() - 0.5f) * frizzAmp,
          (rng.nextFloat() - 0.5f) * frizzAmp,
        )
        val stepDir = (flowDir + gravityPull * 0.6f).normalized()
        cur = cur + stepDir * segLen + curlOff + frizzOff
        pts.add(cur)
      }
      strands.add(HairStrand(id = "st_$i", rootPos = start, rootNormal = normal, points = pts, prevPoints = pts))
      restLens.add(segLen)
    }
    return HairSystemData(hostObjectId = hostObj.id, settings = settings, strands = strands, restSegmentLengths = restLens)
  }

  /** Applies an interactive grooming brush (COMB, CUT, SMOOTH, CURL, LENGTHEN) on strand curves. */
  fun applyBrush(
    system: HairSystemData,
    tool: HairBrushTool,
    brushDir: Vec3,
    strength: Float = 0.5f,
    centerFilter: Vec3? = null,
    radius: Float = 10f,
  ): HairSystemData {
    val s = strength.coerceIn(0.05f, 1.0f)
    val dirN = if (brushDir.lengthSq() > 1e-5f) brushDir.normalized() else Vec3(1f, 0f, 0f)
    val updated = system.strands.mapIndexed { idx, strand ->
      val pts = strand.points
      if (pts.size < 2) return@mapIndexed strand
      if (centerFilter != null && (strand.rootPos - centerFilter).length() > radius) return@mapIndexed strand
      val segLen = system.restSegmentLengths.getOrElse(idx) { 0.08f }

      val nextPts: List<Vec3> = when (tool) {
        HairBrushTool.COMB -> {
          val out = ArrayList<Vec3>(pts.size)
          out.add(pts[0])
          for (i in 1 until pts.size) {
            val t = i.toFloat() / (pts.size - 1)
            val target = out[i - 1] + ((pts[i] - out[i - 1]).normalized() + dirN * (s * 1.1f * t)).normalized() * segLen
            out.add(target)
          }
          out
        }
        HairBrushTool.CUT -> {
          val keep = max(2, (pts.size * (1f - s * 0.35f)).toInt())
          pts.take(keep)
        }
        HairBrushTool.SMOOTH -> {
          val out = ArrayList<Vec3>(pts.size)
          out.add(pts[0])
          for (i in 1 until pts.size - 1) {
            val avg = (pts[i - 1] + pts[i] * 2f + pts[i + 1]) * 0.25f
            out.add(Vec3.lerp(pts[i], avg, s * 0.85f))
          }
          out.add(pts.last())
          out
        }
        HairBrushTool.CURL -> {
          val out = ArrayList<Vec3>(pts.size)
          out.add(pts[0])
          for (i in 1 until pts.size) {
            val ang = i * 1.6f
            val amp = s * segLen * 0.45f
            val off = Vec3(cos(ang.toDouble()).toFloat() * amp, 0f, sin(ang.toDouble()).toFloat() * amp)
            out.add(pts[i] + off)
          }
          out
        }
        HairBrushTool.LENGTHEN -> {
          val scale = 1f + s * 0.25f
          val out = ArrayList<Vec3>(pts.size)
          out.add(pts[0])
          for (i in 1 until pts.size) {
            val seg = pts[i] - pts[i - 1]
            out.add(out[i - 1] + seg * scale)
          }
          out
        }
      }
      strand.copy(points = nextPts, prevPoints = nextPts)
    }
    return system.copy(strands = updated)
  }

  /** Steps Verlet hair strand physics with root pinning, gravity, stiffness, and turbulent wind. */
  fun stepHairPhysics(system: HairSystemData, dtSec: Float, simTime: Float): HairSystemData {
    val h = dtSec.coerceIn(0.004f, 0.033f)
    val damp = 0.92f
    val wRad = Math.toRadians(system.settings.windDirDeg.toDouble())
    val windBase = Vec3(
      cos(wRad).toFloat() * system.settings.windStrength,
      0f,
      sin(wRad).toFloat() * system.settings.windStrength,
    )
    val stiff = system.settings.stiffness.coerceIn(0.05f, 0.98f)

    val stepped = system.strands.mapIndexed { idx, strand ->
      val pts = strand.points
      if (pts.size < 2) return@mapIndexed strand
      val segLen = system.restSegmentLengths.getOrElse(idx) { (pts[1] - pts[0]).length().coerceAtLeast(0.01f) }
      val cur = pts.toMutableList()
      val prev = if (strand.prevPoints.size == pts.size) strand.prevPoints else pts

      // Verlet integration (index 0 pinned to root)
      for (i in 1 until cur.size) {
        val p = cur[i]
        val pv = prev[i]
        val vel = (p - pv) * damp
        val gust = 0.65f + 0.5f * sin((simTime * 3.5f + idx * 0.43f + i * 0.6f).toDouble()).toFloat()
        val acc = Vec3(windBase.x * gust, system.settings.gravity, windBase.z * gust)
        cur[i] = p + vel + acc * (h * h)
      }

      // Distance & stiffness constraints (2 iterations)
      repeat(2) {
        cur[0] = strand.rootPos
        for (i in 1 until cur.size) {
          val delta = cur[i] - cur[i - 1]
          val dist = delta.length()
          if (dist < 1e-5f) continue
          val correction = (dist - segLen) / dist * (0.4f + stiff * 0.6f)
          if (i == 1) {
            cur[i] = cur[i] - delta * correction
          } else {
            cur[i - 1] = cur[i - 1] + delta * (correction * 0.25f)
            cur[i] = cur[i] - delta * (correction * 0.75f)
          }
        }
      }
      strand.copy(points = cur, prevPoints = pts)
    }
    return system.copy(strands = stepped)
  }

  /** Builds real editable 3D tube geometry for all strands respecting the selected LOD cap. */
  fun buildHairMesh(system: HairSystemData, materialId: String): MeshPrimitive {
    val lod = system.settings.lod
    val sides = lod.radialSides.coerceIn(3, 8)
    val baseRadius = (system.settings.thickness * 0.5f).coerceIn(0.004f, 0.06f)

    val positions = ArrayList<Float>()
    val normals = ArrayList<Float>()
    val uvs = ArrayList<Float>()
    val indices = ArrayList<Int>()
    var vBase = 0
    var triCount = 0

    for (strand in system.strands) {
      val pts = strand.points
      if (pts.size < 2) continue
      val expectedTris = (pts.size - 1) * sides * 2
      if (triCount + expectedTris > MAX_HAIR_TRIANGLES) break

      val ringCount = pts.size
      for (i in 0 until ringCount) {
        val t = i.toFloat() / max(1, ringCount - 1)
        val r = baseRadius * (1f - t * 0.72f).coerceAtLeast(0.18f) // natural strand taper
        val tangent = when (i) {
          0 -> (pts[1] - pts[0]).normalized()
          ringCount - 1 -> (pts[i] - pts[i - 1]).normalized()
          else -> (pts[i + 1] - pts[i - 1]).normalized()
        }.let { if (it.lengthSq() < 1e-6f) Vec3(0f, -1f, 0f) else it }
        val ref = if (kotlin.math.abs(tangent.y) < 0.9f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
        val uAxis = tangent.cross(ref).normalized()
        val vAxis = tangent.cross(uAxis).normalized()

        for (s in 0 until sides) {
          val ang = (2.0 * PI * s / sides).toFloat()
          val radial = uAxis * cos(ang.toDouble()).toFloat() + vAxis * sin(ang.toDouble()).toFloat()
          val p = pts[i] + radial * r
          positions.add(p.x); positions.add(p.y); positions.add(p.z)
          normals.add(radial.x); normals.add(radial.y); normals.add(radial.z)
          uvs.add(s.toFloat() / sides); uvs.add(t)
        }
      }

      for (i in 0 until ringCount - 1) {
        val r0 = vBase + i * sides
        val r1 = r0 + sides
        for (s in 0 until sides) {
          val sn = (s + 1) % sides
          indices.add(r0 + s); indices.add(r1 + s); indices.add(r0 + sn)
          indices.add(r0 + sn); indices.add(r1 + s); indices.add(r1 + sn)
        }
        triCount += sides * 2
      }
      vBase += ringCount * sides
    }

    if (positions.isEmpty()) {
      positions.addAll(listOf(0f, 0f, 0f, 0.01f, 0f, 0f, 0f, 0.01f, 0f))
      normals.addAll(listOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f))
      uvs.addAll(listOf(0f, 0f, 1f, 0f, 0f, 1f))
      indices.addAll(listOf(0, 1, 2))
    }

    val posArr = positions.toFloatArray()
    val normArr = normals.toFloatArray()
    val idxArr = indices.toIntArray()
    return MeshPrimitive(
      id = "prim_hair_${UUID.randomUUID().toString().take(8)}",
      positions = posArr,
      normals = if (normArr.size == posArr.size) normArr else SculptEngine.recomputeVertexNormals(posArr, idxArr, posArr.size / 3),
      uvs = uvs.toFloatArray(),
      indices = idxArr,
      materialId = materialId,
      bounds = AABB.fromPositions(posArr),
    )
  }

  fun buildHairMaterial(settings: HairSettings, existingId: String? = null): MaterialData = MaterialData(
    id = existingId ?: "mat_hair_${settings.zone.name.lowercase()}_${UUID.randomUUID().toString().take(6)}",
    name = "${settings.zone.label} Mat",
    baseColor = floatArrayOf(settings.colorRgb[0], settings.colorRgb[1], settings.colorRgb[2], 1f),
    metallic = settings.metallic.coerceIn(0f, 1f),
    roughness = settings.roughness.coerceIn(0.08f, 1f),
    specular = 0.72f,
    doubleSided = true,
    category = "Hair",
  )

  fun createHairSceneObject(system: HairSystemData, hostObj: SceneObject, matId: String): SceneObject {
    val prim = buildHairMesh(system, matId)
    return SceneObject(
      id = system.hairObjectId ?: "obj_hair_${UUID.randomUUID().toString().take(8)}",
      name = "${hostObj.name} ${system.settings.zone.label}",
      type = ObjectType.MESH,
      parentId = hostObj.id,
      transform = Transform(),
      primitives = listOf(prim),
      materialId = matId,
    )
  }

  fun serializeToJson(system: HairSystemData): String {
    val root = JSONObject()
    root.put("format", "polyforge_hair_v1")
    root.put("id", system.id)
    root.put("hostObjectId", system.hostObjectId)
    if (system.hairObjectId != null) root.put("hairObjectId", system.hairObjectId)
    val s = system.settings
    root.put("settings", JSONObject().apply {
      put("zone", s.zone.name)
      put("length", s.length.toDouble())
      put("density", s.density.toDouble())
      put("thickness", s.thickness.toDouble())
      put("curl", s.curl.toDouble())
      put("frizz", s.frizz.toDouble())
      put("smooth", s.smooth.toDouble())
      put("color", JSONArray(listOf(s.colorRgb[0], s.colorRgb[1], s.colorRgb[2])))
      put("roughness", s.roughness.toDouble())
      put("metallic", s.metallic.toDouble())
      put("windStrength", s.windStrength.toDouble())
      put("windDirDeg", s.windDirDeg.toDouble())
      put("gravity", s.gravity.toDouble())
      put("stiffness", s.stiffness.toDouble())
      put("lod", s.lod.name)
      put("seed", s.seed)
    })
    val strandsArr = JSONArray()
    for (st in system.strands) {
      val ptsArr = JSONArray()
      st.points.forEach { p -> ptsArr.put(JSONArray(listOf(p.x, p.y, p.z))) }
      strandsArr.put(JSONObject().apply {
        put("id", st.id)
        put("root", JSONArray(listOf(st.rootPos.x, st.rootPos.y, st.rootPos.z)))
        put("normal", JSONArray(listOf(st.rootNormal.x, st.rootNormal.y, st.rootNormal.z)))
        put("points", ptsArr)
      })
    }
    root.put("strands", strandsArr)
    root.put("restLens", JSONArray(system.restSegmentLengths.map { it.toDouble() }))
    return root.toString(2)
  }

  fun deserializeFromJson(jsonStr: String): HairSystemData? = runCatching {
    val root = JSONObject(jsonStr)
    val so = root.getJSONObject("settings")
    val cArr = so.getJSONArray("color")
    val settings = HairSettings(
      zone = HairZone.valueOf(so.optString("zone", "SCALP")),
      length = so.optDouble("length", 0.42).toFloat(),
      density = so.optDouble("density", 0.65).toFloat(),
      thickness = so.optDouble("thickness", 0.018).toFloat(),
      curl = so.optDouble("curl", 0.25).toFloat(),
      frizz = so.optDouble("frizz", 0.15).toFloat(),
      smooth = so.optDouble("smooth", 0.35).toFloat(),
      colorRgb = floatArrayOf(cArr.getDouble(0).toFloat(), cArr.getDouble(1).toFloat(), cArr.getDouble(2).toFloat()),
      roughness = so.optDouble("roughness", 0.46).toFloat(),
      metallic = so.optDouble("metallic", 0.08).toFloat(),
      windStrength = so.optDouble("windStrength", 0.35).toFloat(),
      windDirDeg = so.optDouble("windDirDeg", 25.0).toFloat(),
      gravity = so.optDouble("gravity", -2.2).toFloat(),
      stiffness = so.optDouble("stiffness", 0.55).toFloat(),
      lod = HairLod.valueOf(so.optString("lod", "MEDIUM")),
      seed = so.optInt("seed", 42),
    )
    val sArr = root.getJSONArray("strands")
    val strands = (0 until sArr.length()).map { i ->
      val o = sArr.getJSONObject(i)
      val r = o.getJSONArray("root")
      val n = o.getJSONArray("normal")
      val pa = o.getJSONArray("points")
      val pts = (0 until pa.length()).map { j ->
        val p = pa.getJSONArray(j)
        Vec3(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.getDouble(2).toFloat())
      }
      HairStrand(
        id = o.optString("id", "st_$i"),
        rootPos = Vec3(r.getDouble(0).toFloat(), r.getDouble(1).toFloat(), r.getDouble(2).toFloat()),
        rootNormal = Vec3(n.getDouble(0).toFloat(), n.getDouble(1).toFloat(), n.getDouble(2).toFloat()),
        points = pts,
      )
    }
    val rl = root.optJSONArray("restLens")
    val lens = if (rl != null) (0 until rl.length()).map { rl.getDouble(it).toFloat() } else List(strands.size) { 0.08f }
    HairSystemData(
      id = root.optString("id", "hair_imp"),
      hostObjectId = root.getString("hostObjectId"),
      hairObjectId = if (root.has("hairObjectId") && !root.isNull("hairObjectId")) root.getString("hairObjectId") else null,
      settings = settings,
      strands = strands,
      restSegmentLengths = lens,
    )
  }.getOrNull()
}

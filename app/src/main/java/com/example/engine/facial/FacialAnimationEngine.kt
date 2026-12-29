package com.example.engine.facial

import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.engine.sculpt.SculptEngine
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class ShapeKeyCategory(val label: String) {
  EYES("Eyes"),
  BROWS("Brows"),
  MOUTH("Mouth"),
  CHEEKS("Cheeks"),
}

enum class FacialExpressionPreset(val label: String, val weights: Map<String, Float>) {
  NEUTRAL("Neutral", emptyMap()),
  SMILE("Smile", mapOf("mouth_smile" to 0.9f, "cheek_puff" to 0.25f, "brow_raise_l" to 0.15f, "brow_raise_r" to 0.15f)),
  SADNESS("Sadness", mapOf("mouth_frown" to 0.85f, "brow_raise_l" to 0.35f, "brow_raise_r" to 0.35f, "brow_furrow" to 0.45f, "blink_l" to 0.25f, "blink_r" to 0.25f)),
  ANGER("Anger", mapOf("brow_furrow" to 0.95f, "mouth_snarl" to 0.7f, "jaw_open" to 0.2f, "blink_l" to 0.18f, "blink_r" to 0.18f)),
  FEAR("Fear", mapOf("brow_raise_l" to 0.8f, "brow_raise_r" to 0.8f, "jaw_open" to 0.55f, "mouth_wide" to 0.6f, "eye_look_up" to 0.2f)),
  SURPRISE("Surprise", mapOf("brow_raise_l" to 1.0f, "brow_raise_r" to 1.0f, "jaw_open" to 0.8f, "mouth_pucker" to 0.35f)),
  WINK("Wink", mapOf("blink_l" to 1.0f, "mouth_smile" to 0.65f, "cheek_puff" to 0.2f)),
  BLINK("Blink", mapOf("blink_l" to 1.0f, "blink_r" to 1.0f)),
}

enum class PhonemeViseme(val label: String, val weights: Map<String, Float>) {
  REST("Rest", emptyMap()),
  A("A / AH", mapOf("jaw_open" to 0.72f, "mouth_wide" to 0.3f)),
  E("E / EH", mapOf("jaw_open" to 0.35f, "mouth_wide" to 0.65f, "mouth_smile" to 0.25f)),
  I("I / EE", mapOf("jaw_open" to 0.18f, "mouth_wide" to 0.82f, "mouth_smile" to 0.4f)),
  O("O / OH", mapOf("jaw_open" to 0.58f, "mouth_pucker" to 0.78f)),
  U("U / OO", mapOf("jaw_open" to 0.28f, "mouth_pucker" to 0.95f)),
  M_B_P("M / B / P", mapOf("jaw_open" to 0.0f, "mouth_pucker" to 0.25f, "mouth_frown" to 0.1f)),
  F_V("F / V", mapOf("jaw_open" to 0.12f, "mouth_snarl" to 0.35f, "mouth_wide" to 0.22f)),
  L("L", mapOf("jaw_open" to 0.36f, "mouth_wide" to 0.2f)),
  TH("TH", mapOf("jaw_open" to 0.24f, "mouth_wide" to 0.28f)),
  S_Z("S / Z", mapOf("jaw_open" to 0.14f, "mouth_wide" to 0.58f, "mouth_smile" to 0.2f)),
}

data class FacialShapeKey(
  val id: String,
  val name: String,
  val category: ShapeKeyCategory,
  val deltas: FloatArray, // length == vertexCount * 3
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FacialShapeKey) return false
    return id == other.id && name == other.name && category == other.category && deltas.contentEquals(other.deltas)
  }

  override fun hashCode(): Int = id.hashCode() * 31 + deltas.contentHashCode()
}

data class FacialKeyframe(
  val timeSec: Float,
  val weights: Map<String, Float>,
  val phoneme: PhonemeViseme? = null,
)

data class FacialClip(
  val id: String = "fclip_${UUID.randomUUID().toString().take(8)}",
  val name: String = "Facial Performance",
  val durationSec: Float = 3.0f,
  val keyframes: List<FacialKeyframe> = emptyList(),
)

data class FacialRigData(
  val objectId: String,
  val headBoneId: String? = null,
  val basePositions: FloatArray,
  val shapeKeys: List<FacialShapeKey>,
  val currentWeights: Map<String, Float> = emptyMap(),
  val clip: FacialClip = FacialClip(),
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FacialRigData) return false
    return objectId == other.objectId &&
      headBoneId == other.headBoneId &&
      basePositions.contentEquals(other.basePositions) &&
      shapeKeys == other.shapeKeys &&
      currentWeights == other.currentWeights &&
      clip == other.clip
  }

  override fun hashCode(): Int = objectId.hashCode()
}

/**
 * Step 41: Real Shape-Key / Blend-Shape facial animation engine.
 * Generates genuine vertex delta arrays from mesh bounds & front-face anatomy,
 * deforms MeshPrimitive positions directly, supports lip-sync phonemes,
 * expression presets, facial keyframes, head-bone attachment, and JSON persistence.
 */
object FacialAnimationEngine {
  const val MAX_DEFORM_VERTICES = 25_000

  val standardShapeKeyIds: List<Triple<String, String, ShapeKeyCategory>> = listOf(
    Triple("blink_l", "Blink L", ShapeKeyCategory.EYES),
    Triple("blink_r", "Blink R", ShapeKeyCategory.EYES),
    Triple("eye_look_left", "Look Left", ShapeKeyCategory.EYES),
    Triple("eye_look_right", "Look Right", ShapeKeyCategory.EYES),
    Triple("eye_look_up", "Look Up", ShapeKeyCategory.EYES),
    Triple("eye_look_down", "Look Down", ShapeKeyCategory.EYES),
    Triple("brow_raise_l", "Brow Raise L", ShapeKeyCategory.BROWS),
    Triple("brow_raise_r", "Brow Raise R", ShapeKeyCategory.BROWS),
    Triple("brow_furrow", "Brow Furrow", ShapeKeyCategory.BROWS),
    Triple("jaw_open", "Jaw Open", ShapeKeyCategory.MOUTH),
    Triple("mouth_smile", "Smile", ShapeKeyCategory.MOUTH),
    Triple("mouth_frown", "Frown", ShapeKeyCategory.MOUTH),
    Triple("mouth_wide", "Mouth Wide", ShapeKeyCategory.MOUTH),
    Triple("mouth_pucker", "Pucker / O", ShapeKeyCategory.MOUTH),
    Triple("mouth_snarl", "Snarl", ShapeKeyCategory.MOUTH),
    Triple("cheek_puff", "Cheek Puff", ShapeKeyCategory.CHEEKS),
  )

  /** Creates a subdivided character head mesh sized for crisp facial blend-shape deformation. */
  fun createCharacterHeadObject(materialId: String? = null, position: Vec3 = Vec3(0f, 1.62f, 0f)): SceneObject {
    val sphere = PrimitiveGeometry.createSphere(radius = 0.42f, rings = 20, sectors = 24, materialId = materialId)
    val pos = sphere.positions.copyOf()
    val vCount = sphere.vertexCount
    for (v in 0 until vCount) {
      val b = v * 3
      var x = pos[b]
      var y = pos[b + 1]
      var z = pos[b + 2]
      // Elongate into a natural head silhouette (+Z front face)
      y *= 1.18f
      x *= 0.88f
      if (y < 0f) {
        // Taper chin
        val chinT = (-y / 0.50f).coerceIn(0f, 1f)
        x *= (1f - chinT * 0.24f)
        if (z > 0f) z *= (1f + chinT * 0.08f)
      }
      // Subtle nose bridge bump on +Z midline
      if (z > 0.1f) {
        val noseW = gaussian(x, 0f, 0.055f) * gaussian(y, -0.02f, 0.095f)
        z += noseW * 0.085f
      }
      // Subtle brow ridge & eye sockets
      if (z > 0.1f) {
        val eyeL = gaussian(x, 0.13f, 0.06f) * gaussian(y, 0.09f, 0.05f)
        val eyeR = gaussian(x, -0.13f, 0.06f) * gaussian(y, 0.09f, 0.05f)
        z -= (eyeL + eyeR) * 0.032f
        val brow = gaussian(x, 0f, 0.22f) * gaussian(y, 0.19f, 0.045f)
        z += brow * 0.026f
      }
      // Subtle lip bulge
      if (z > 0.1f) {
        val lips = gaussian(x, 0f, 0.12f) * gaussian(y, -0.20f, 0.04f)
        z += lips * 0.028f
      }
      pos[b] = x
      pos[b + 1] = y
      pos[b + 2] = z
    }
    val normals = SculptEngine.recomputeVertexNormals(pos, sphere.indices, vCount)
    val prim = sphere.copy(
      id = "prim_head_${UUID.randomUUID().toString().take(8)}",
      positions = pos,
      normals = normals,
      bounds = AABB.fromPositions(pos),
    )
    return SceneObject(
      id = "obj_head_${UUID.randomUUID().toString().take(8)}",
      name = "Character Head",
      type = ObjectType.MESH,
      transform = Transform(position = position),
      primitives = listOf(prim),
      materialId = materialId,
    )
  }

  /** Builds a complete set of 16 real vertex-displacement shape keys for any mesh object. */
  fun buildFacialRig(meshObj: SceneObject, headBoneId: String? = null): FacialRigData? {
    val prim = meshObj.primitives.firstOrNull() ?: return null
    val vCount = prim.vertexCount
    if (vCount <= 0 || vCount > MAX_DEFORM_VERTICES) return null

    val base = prim.positions.copyOf()
    val bounds = AABB.fromPositions(base)
    val cx = bounds.center.x
    val cy = bounds.center.y
    val cz = bounds.center.z
    val rx = (bounds.size.x * 0.5f).coerceAtLeast(0.05f)
    val ry = (bounds.size.y * 0.5f).coerceAtLeast(0.05f)
    val rz = (bounds.size.z * 0.5f).coerceAtLeast(0.05f)

    // Normalized local coords: nx in [-1,1], ny in [-1,1], nz in [-1,1] (+Z front face)
    fun computeKey(id: String, name: String, category: ShapeKeyCategory): FacialShapeKey {
      val deltas = FloatArray(vCount * 3)
      for (v in 0 until vCount) {
        val b = v * 3
        val nx = (base[b] - cx) / rx
        val ny = (base[b + 1] - cy) / ry
        val nz = (base[b + 2] - cz) / rz
        val frontMask = ((nz + 0.10f) / 0.65f).coerceIn(0f, 1f)
        if (frontMask <= 0f) continue

        var dx = 0f
        var dy = 0f
        var dz = 0f
        when (id) {
          "blink_l" -> {
            val w = gaussian(nx, 0.36f, 0.22f) * gaussian(ny, 0.20f, 0.17f) * frontMask
            dy = -w * ry * 0.16f
            dz = w * rz * 0.04f
          }
          "blink_r" -> {
            val w = gaussian(nx, -0.36f, 0.22f) * gaussian(ny, 0.20f, 0.17f) * frontMask
            dy = -w * ry * 0.16f
            dz = w * rz * 0.04f
          }
          "eye_look_left" -> {
            val w = (gaussian(nx, 0.36f, 0.18f) + gaussian(nx, -0.36f, 0.18f)) * gaussian(ny, 0.20f, 0.14f) * frontMask
            dx = w * rx * 0.10f
          }
          "eye_look_right" -> {
            val w = (gaussian(nx, 0.36f, 0.18f) + gaussian(nx, -0.36f, 0.18f)) * gaussian(ny, 0.20f, 0.14f) * frontMask
            dx = -w * rx * 0.10f
          }
          "eye_look_up" -> {
            val w = (gaussian(nx, 0.36f, 0.18f) + gaussian(nx, -0.36f, 0.18f)) * gaussian(ny, 0.20f, 0.14f) * frontMask
            dy = w * ry * 0.09f
          }
          "eye_look_down" -> {
            val w = (gaussian(nx, 0.36f, 0.18f) + gaussian(nx, -0.36f, 0.18f)) * gaussian(ny, 0.20f, 0.14f) * frontMask
            dy = -w * ry * 0.09f
          }
          "brow_raise_l" -> {
            val w = gaussian(nx, 0.36f, 0.26f) * gaussian(ny, 0.42f, 0.16f) * frontMask
            dy = w * ry * 0.14f
            dz = w * rz * 0.03f
          }
          "brow_raise_r" -> {
            val w = gaussian(nx, -0.36f, 0.26f) * gaussian(ny, 0.42f, 0.16f) * frontMask
            dy = w * ry * 0.14f
            dz = w * rz * 0.03f
          }
          "brow_furrow" -> {
            val w = gaussian(nx, 0f, 0.34f) * gaussian(ny, 0.38f, 0.15f) * frontMask
            dy = -w * ry * 0.12f
            dx = -nx.coerceIn(-1f, 1f) * w * rx * 0.11f
            dz = w * rz * 0.05f
          }
          "jaw_open" -> {
            val jawW = ((-ny - 0.18f) / 0.72f).coerceIn(0f, 1f) * gaussian(nx, 0f, 0.65f) * frontMask
            dy = -jawW * ry * 0.28f
            dz = -jawW * rz * 0.08f
          }
          "mouth_smile" -> {
            val corners = (gaussian(nx, 0.34f, 0.20f) + gaussian(nx, -0.34f, 0.20f)) * gaussian(ny, -0.36f, 0.16f) * frontMask
            dy = corners * ry * 0.14f
            dx = (if (nx >= 0f) 1f else -1f) * corners * rx * 0.09f
            dz = corners * rz * 0.05f
          }
          "mouth_frown" -> {
            val corners = (gaussian(nx, 0.32f, 0.20f) + gaussian(nx, -0.32f, 0.20f)) * gaussian(ny, -0.36f, 0.16f) * frontMask
            dy = -corners * ry * 0.13f
            dz = -corners * rz * 0.02f
          }
          "mouth_wide" -> {
            val w = gaussian(nx, 0f, 0.45f) * gaussian(ny, -0.36f, 0.18f) * frontMask
            dx = nx.coerceIn(-1f, 1f) * w * rx * 0.18f
            dz = -w * rz * 0.03f
          }
          "mouth_pucker" -> {
            val w = gaussian(nx, 0f, 0.30f) * gaussian(ny, -0.36f, 0.16f) * frontMask
            dx = -nx.coerceIn(-1f, 1f) * w * rx * 0.24f
            dz = w * rz * 0.16f
          }
          "mouth_snarl" -> {
            val upperLip = gaussian(nx, 0.20f, 0.22f) * gaussian(ny, -0.26f, 0.14f) * frontMask
            dy = upperLip * ry * 0.13f
            dz = upperLip * rz * 0.07f
          }
          "cheek_puff" -> {
            val cheeks = (gaussian(nx, 0.50f, 0.25f) + gaussian(nx, -0.50f, 0.25f)) * gaussian(ny, -0.10f, 0.22f) * frontMask
            dx = (if (nx >= 0f) 1f else -1f) * cheeks * rx * 0.14f
            dz = cheeks * rz * 0.10f
          }
        }
        deltas[b] = dx
        deltas[b + 1] = dy
        deltas[b + 2] = dz
      }
      return FacialShapeKey(id = id, name = name, category = category, deltas = deltas)
    }

    val keys = standardShapeKeyIds.map { (id, name, cat) -> computeKey(id, name, cat) }
    return FacialRigData(
      objectId = meshObj.id,
      headBoneId = headBoneId,
      basePositions = base,
      shapeKeys = keys,
    )
  }

  /** Applies weighted shape-key blend shapes to produce a genuinely deformed MeshPrimitive. */
  fun evaluateMesh(basePrim: MeshPrimitive, rig: FacialRigData, weights: Map<String, Float>): MeshPrimitive {
    val base = rig.basePositions
    if (base.size != basePrim.positions.size) return basePrim
    val out = base.copyOf()
    for (sk in rig.shapeKeys) {
      val w = (weights[sk.id] ?: 0f).coerceIn(0f, 1.5f)
      if (abs(w) < 1e-4f) continue
      val d = sk.deltas
      for (i in out.indices) {
        out[i] += d[i] * w
      }
    }
    val normals = SculptEngine.recomputeVertexNormals(out, basePrim.indices, out.size / 3)
    return basePrim.copy(
      id = "prim_face_${UUID.randomUUID().toString().take(6)}",
      positions = out,
      normals = normals,
      bounds = AABB.fromPositions(out),
    )
  }

  /** Applies facial weights directly onto the matching object in SceneData. */
  fun applyWeightsToScene(scene: SceneData, rig: FacialRigData, weights: Map<String, Float>): SceneData {
    return scene.copy(
      objects = scene.objects.map { obj ->
        if (obj.id != rig.objectId || obj.primitives.isEmpty()) obj
        else {
          val deformed = evaluateMesh(obj.primitives.first(), rig, weights)
          obj.copy(primitives = listOf(deformed) + obj.primitives.drop(1))
        }
      }
    )
  }

  /** Parents the facial mesh object to the character armature's Head bone. */
  fun attachToHeadBone(scene: SceneData, facialObjectId: String, headBoneId: String): SceneData {
    if (scene.findObject(headBoneId) == null) return scene
    return scene.copy(
      objects = scene.objects.map { o ->
        if (o.id == facialObjectId) o.copy(parentId = headBoneId) else o
      }
    )
  }

  /** Generates phoneme-based lip-sync keyframes from spoken text. */
  fun generateLipSyncKeyframes(text: String, startSec: Float = 0f, syllableDurationSec: Float = 0.16f): List<FacialKeyframe> {
    val clean = text.lowercase().trim()
    if (clean.isEmpty()) return listOf(FacialKeyframe(startSec, PhonemeViseme.REST.weights, PhonemeViseme.REST))
    val frames = mutableListOf<FacialKeyframe>()
    var t = startSec.coerceAtLeast(0f)
    frames.add(FacialKeyframe(t, PhonemeViseme.REST.weights, PhonemeViseme.REST))
    var i = 0
    while (i < clean.length) {
      val two = if (i + 1 < clean.length) clean.substring(i, i + 2) else ""
      val phoneme = when {
        two == "th" -> { i += 2; PhonemeViseme.TH }
        two == "oo" -> { i += 2; PhonemeViseme.U }
        two == "ee" -> { i += 2; PhonemeViseme.I }
        else -> {
          val ch = clean[i++]
          when (ch) {
            'a' -> PhonemeViseme.A
            'e' -> PhonemeViseme.E
            'i', 'y' -> PhonemeViseme.I
            'o' -> PhonemeViseme.O
            'u', 'w' -> PhonemeViseme.U
            'm', 'b', 'p' -> PhonemeViseme.M_B_P
            'f', 'v' -> PhonemeViseme.F_V
            'l', 'n', 'r' -> PhonemeViseme.L
            's', 'z', 'c' -> PhonemeViseme.S_Z
            ' ', ',', '.', '!', '?' -> PhonemeViseme.REST
            else -> continue
          }
        }
      }
      t += syllableDurationSec.coerceIn(0.06f, 0.5f)
      frames.add(FacialKeyframe(t, phoneme.weights, phoneme))
    }
    frames.add(FacialKeyframe(t + syllableDurationSec, PhonemeViseme.REST.weights, PhonemeViseme.REST))
    return frames
  }

  /** Inserts or replaces a facial keyframe at timeSec inside a FacialClip. */
  fun upsertKeyframe(clip: FacialClip, timeSec: Float, weights: Map<String, Float>, phoneme: PhonemeViseme? = null): FacialClip {
    val t = timeSec.coerceAtLeast(0f)
    val clean = weights.filterValues { abs(it) > 1e-3f }
    val next = clip.keyframes.filterNot { abs(it.timeSec - t) < 0.015f }.toMutableList()
    next.add(FacialKeyframe(t, clean, phoneme))
    next.sortBy { it.timeSec }
    return clip.copy(durationSec = max(clip.durationSec, t + 0.1f), keyframes = next)
  }

  /** Smoothly interpolates shape-key weights at timeSec along a FacialClip. */
  fun sampleFacialClip(clip: FacialClip, timeSec: Float): Map<String, Float> {
    val kfs = clip.keyframes
    if (kfs.isEmpty()) return emptyMap()
    if (timeSec <= kfs.first().timeSec) return kfs.first().weights
    if (timeSec >= kfs.last().timeSec) return kfs.last().weights
    var idx = 0
    for (i in 0 until kfs.size - 1) {
      if (timeSec >= kfs[i].timeSec && timeSec <= kfs[i + 1].timeSec) {
        idx = i
        break
      }
    }
    val a = kfs[idx]
    val b = kfs[idx + 1]
    val dt = (b.timeSec - a.timeSec).coerceAtLeast(1e-5f)
    val u = ((timeSec - a.timeSec) / dt).coerceIn(0f, 1f)
    val smooth = u * u * (3f - 2f * u)
    val keys = a.weights.keys + b.weights.keys
    val out = LinkedHashMap<String, Float>()
    for (k in keys) {
      val va = a.weights[k] ?: 0f
      val vb = b.weights[k] ?: 0f
      val v = va + (vb - va) * smooth
      if (abs(v) > 1e-3f) out[k] = v
    }
    return out
  }

  /** Verifies that applying an expression actually moves vertices on the mesh. */
  fun verifyDeformation(rig: FacialRigData, basePrim: MeshPrimitive, preset: FacialExpressionPreset): Pair<Int, Float> {
    val deformed = evaluateMesh(basePrim, rig, preset.weights)
    var moved = 0
    var maxDisp = 0f
    val vCount = min(rig.basePositions.size, deformed.positions.size) / 3
    for (v in 0 until vCount) {
      val b = v * 3
      val dx = deformed.positions[b] - rig.basePositions[b]
      val dy = deformed.positions[b + 1] - rig.basePositions[b + 1]
      val dz = deformed.positions[b + 2] - rig.basePositions[b + 2]
      val d = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
      if (d > 1e-4f) moved++
      if (d > maxDisp) maxDisp = d
    }
    return moved to maxDisp
  }

  fun serializeRigToJson(rig: FacialRigData): String {
    val root = JSONObject()
    root.put("format", "polyforge_facial_rig_v1")
    root.put("objectId", rig.objectId)
    if (rig.headBoneId != null) root.put("headBoneId", rig.headBoneId)
    val weightsObj = JSONObject()
    rig.currentWeights.forEach { (k, v) -> weightsObj.put(k, v.toDouble()) }
    root.put("currentWeights", weightsObj)

    val clipObj = JSONObject()
    clipObj.put("id", rig.clip.id)
    clipObj.put("name", rig.clip.name)
    clipObj.put("durationSec", rig.clip.durationSec.toDouble())
    val kfArr = JSONArray()
    for (kf in rig.clip.keyframes) {
      val wObj = JSONObject()
      kf.weights.forEach { (k, v) -> wObj.put(k, v.toDouble()) }
      kfArr.put(
        JSONObject().apply {
          put("timeSec", kf.timeSec.toDouble())
          put("weights", wObj)
          if (kf.phoneme != null) put("phoneme", kf.phoneme.name)
        }
      )
    }
    clipObj.put("keyframes", kfArr)
    root.put("clip", clipObj)
    return root.toString(2)
  }

  fun deserializeFacialStateFromJson(jsonStr: String, targetRig: FacialRigData): FacialRigData? = runCatching {
    val root = JSONObject(jsonStr)
    val curW = LinkedHashMap<String, Float>()
    root.optJSONObject("currentWeights")?.let { wo ->
      wo.keys().forEach { k -> curW[k] = wo.getDouble(k).toFloat() }
    }
    val clipObj = root.optJSONObject("clip")
    val clip = if (clipObj != null) {
      val kfArr = clipObj.optJSONArray("keyframes") ?: JSONArray()
      val kfs = (0 until kfArr.length()).map { i ->
        val ko = kfArr.getJSONObject(i)
        val wObj = ko.optJSONObject("weights") ?: JSONObject()
        val wm = LinkedHashMap<String, Float>()
        wObj.keys().forEach { k -> wm[k] = wObj.getDouble(k).toFloat() }
        val ph = ko.optString("phoneme").takeIf { it.isNotBlank() }?.let {
          runCatching { PhonemeViseme.valueOf(it) }.getOrNull()
        }
        FacialKeyframe(ko.getDouble("timeSec").toFloat(), wm, ph)
      }
      FacialClip(
        id = clipObj.optString("id", targetRig.clip.id),
        name = clipObj.optString("name", "Facial Performance"),
        durationSec = clipObj.optDouble("durationSec", 3.0).toFloat(),
        keyframes = kfs,
      )
    } else targetRig.clip
    targetRig.copy(
      headBoneId = if (root.has("headBoneId") && !root.isNull("headBoneId")) root.getString("headBoneId") else targetRig.headBoneId,
      currentWeights = curW,
      clip = clip,
    )
  }.getOrNull()

  private fun gaussian(x: Float, mean: Float, sigma: Float): Float {
    val d = (x - mean) / sigma
    return exp(-0.5f * d * d)
  }

  /** Helper returning natural blink pulse wave for live preview. */
  fun periodicBlinkWeight(timeSec: Float, periodSec: Float = 3.2f): Float {
    val phase = timeSec % periodSec
    return if (phase < 0.14f) sin((phase / 0.14f) * PI).toFloat().coerceIn(0f, 1f) else 0f
  }
}

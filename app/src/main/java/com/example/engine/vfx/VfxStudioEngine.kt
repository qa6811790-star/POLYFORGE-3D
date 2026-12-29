package com.example.engine.vfx

import com.example.engine.compositor.PixelBuffer
import com.example.engine.math.Vec3
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneEvaluator
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Step 46 – Professional VFX Studio Engine.
 *
 * Provides:
 * - Multi-emitter VFX attached to real animated SceneObjects
 * - Deterministic VFX timeline cache / baking with cancellation
 * - Chroma Key (green/blue screen) with spill suppression
 * - Masking & Rotoscoping (polygon & ellipse soft-feathered mattes, keyframeable)
 * - 2D Motion Tracking (SAD block matching) & estimated camera pan/tilt/zoom motion
 * - Lens effects (chromatic aberration, lens flare streak, film grain)
 *
 * Limitations (explicitly surfaced in UI):
 * - Full 3D SfM camera solving / optical flow / OpenVDB volumetric path tracing require
 *   desktop/offline compute; mobile runs real-time particle proxies + 2D SAD tracking.
 */
data class VfxEmitter(
  val id: String = "em_${UUID.randomUUID().toString().take(8)}",
  val name: String = "Emitter",
  val preset: VfxPreset = VfxPreset.SPARKS,
  val attachedObjectId: String? = null,
  val localOffset: Vec3 = Vec3(0f, 0.25f, 0f),
  val particleCount: Int = 120,
  val speed: Float = 1.0f,
  val particleSize: Float = 1.0f,
  val intensity: Float = 1.0f,
  val windStrength: Float = 0.4f,
  val windDirDeg: Float = 0f,
  val startFrame: Int = 0,
  val endFrame: Int = 120,
  val enabled: Boolean = true,
)

data class VfxCachedFrame(
  val frameIndex: Int,
  val positions: FloatArray,
  val colors: FloatArray,
  val sizes: FloatArray,
  val count: Int,
  val additiveBlend: Boolean,
)

data class VfxCache(
  val emitterId: String,
  val startFrame: Int,
  val fps: Int,
  val frames: List<VfxCachedFrame>,
  val cancelled: Boolean = false,
) {
  val estimatedBytes: Long
    get() = frames.sumOf { (it.positions.size + it.colors.size + it.sizes.size) * 4L }

  fun frameAt(sceneFrame: Int): VfxCachedFrame? {
    if (frames.isEmpty()) return null
    val idx = (sceneFrame - startFrame).coerceIn(0, frames.lastIndex)
    return frames[idx]
  }
}

data class ChromaKeySettings(
  val keyR: Float = 0.08f,
  val keyG: Float = 0.78f,
  val keyB: Float = 0.14f,
  val similarity: Float = 0.34f,
  val smoothness: Float = 0.12f,
  val spillReduction: Float = 0.65f,
  val replaceBackdrop: Boolean = false,
  val backdropHex: Int = 0xFF0E1116.toInt(),
)

enum class MaskShapeType(val label: String) {
  ELLIPSE("Ellipse"),
  POLYGON("Polygon"),
}

data class MaskPoint(val x: Float, val y: Float)

data class MaskKeyframe(
  val frame: Int,
  val points: List<MaskPoint>,
  val centerX: Float = 0.5f,
  val centerY: Float = 0.5f,
  val radiusX: Float = 0.32f,
  val radiusY: Float = 0.32f,
)

data class RotoMask(
  val id: String = "mask_${UUID.randomUUID().toString().take(8)}",
  val name: String = "Mask 1",
  val shapeType: MaskShapeType = MaskShapeType.ELLIPSE,
  val invert: Boolean = false,
  val feather: Float = 0.06f,
  val keyframes: List<MaskKeyframe> = listOf(
    MaskKeyframe(
      frame = 0,
      points = listOf(
        MaskPoint(0.25f, 0.25f),
        MaskPoint(0.75f, 0.25f),
        MaskPoint(0.75f, 0.75f),
        MaskPoint(0.25f, 0.75f),
      ),
    ),
  ),
)

data class TrackPoint(
  val frame: Int,
  val x: Float,
  val y: Float,
  val confidence: Float,
)

data class MotionTrackResult(
  val trackName: String,
  val points: List<TrackPoint>,
  val estimatedPanX: List<Float>,
  val estimatedPanY: List<Float>,
  val requiresOffline3DSolve: Boolean = true,
  val note: String = "2D SAD block-matching complete. Full 3D camera bundle adjustment requires offline compute.",
)

data class LensEffectsSettings(
  val chromaticAberration: Float = 0.008f,
  val flareIntensity: Float = 0.25f,
  val flareThreshold: Float = 0.78f,
  val filmGrain: Float = 0.04f,
)

object VfxStudioEngine {

  const val MAX_CACHE_FRAMES = 240
  const val MAX_TOTAL_EMITTER_PARTICLES = 1200

  /** Resolves emitter world position following its attached animated SceneObject (if any). */
  fun resolveEmitterOrigin(
    emitter: VfxEmitter,
    scene: SceneData,
    clip: AnimationClip?,
    frame: Float,
    fps: Int,
  ): Vec3 {
    val objId = emitter.attachedObjectId ?: return emitter.localOffset
    val evalScene = if (clip != null) SceneEvaluator.evaluateAtFrame(scene, clip, frame, fps) else scene
    if (evalScene.findObject(objId) == null) return emitter.localOffset
    val wm = evalScene.worldMatrix(objId)
    val lx = emitter.localOffset.x
    val ly = emitter.localOffset.y
    val lz = emitter.localOffset.z
    return Vec3(
      x = wm[0] * lx + wm[4] * ly + wm[8] * lz + wm[12],
      y = wm[1] * lx + wm[5] * ly + wm[9] * lz + wm[13],
      z = wm[2] * lx + wm[6] * ly + wm[10] * lz + wm[14],
    )
  }

  /** Merges multiple active emitters into a single VfxRenderBuffer for the GLES 2.0 viewport. */
  fun mergeBuffers(buffers: List<VfxRenderBuffer>): VfxRenderBuffer? {
    val active = buffers.filter { it.count > 0 }
    if (active.isEmpty()) return null
    if (active.size == 1) return active.first()
    val totalCount = active.sumOf { it.count }.coerceAtMost(MAX_TOTAL_EMITTER_PARTICLES)
    val pos = FloatArray(totalCount * 3)
    val col = FloatArray(totalCount * 4)
    val sz = FloatArray(totalCount)
    var dst = 0
    for (b in active) {
      val take = min(b.count, totalCount - dst)
      if (take <= 0) break
      System.arraycopy(b.positions, 0, pos, dst * 3, take * 3)
      System.arraycopy(b.colors, 0, col, dst * 4, take * 4)
      System.arraycopy(b.sizes, 0, sz, dst, take)
      dst += take
    }
    return VfxRenderBuffer(
      positions = pos,
      colors = col,
      sizes = sz,
      count = dst,
      additiveBlend = active.any { it.additiveBlend },
    )
  }

  /** Deterministic bake of an emitter over a frame range into a scrubbable VfxCache. */
  fun bakeEmitterTimeline(
    emitter: VfxEmitter,
    scene: SceneData,
    clip: AnimationClip?,
    startFrame: Int,
    endFrame: Int,
    fps: Int = 24,
    cancelFlag: AtomicBoolean? = null,
    onProgress: (Float) -> Unit = {},
  ): VfxCache {
    val safeStart = startFrame.coerceAtLeast(0)
    val safeEnd = endFrame.coerceIn(safeStart, safeStart + MAX_CACHE_FRAMES - 1)
    val safeFps = fps.coerceIn(12, 60)
    val dt = 1f / safeFps.toFloat()
    val sim = VfxSystem()
    val count = emitter.particleCount.coerceIn(32, 600)
    val frames = ArrayList<VfxCachedFrame>(safeEnd - safeStart + 1)
    var cancelled = false

    val initialOrigin = resolveEmitterOrigin(emitter, scene, clip, safeStart.toFloat(), safeFps)
    sim.reset(
      VfxSettings(
        enabled = true,
        playing = true,
        preset = emitter.preset,
        origin = initialOrigin,
        particleCount = count,
        speed = emitter.speed,
        particleSize = emitter.particleSize,
        fireIntensity = emitter.intensity,
        smokeDensity = emitter.intensity,
        windStrength = emitter.windStrength,
        windDirDeg = emitter.windDirDeg,
      ),
    )

    val total = (safeEnd - safeStart + 1).coerceAtLeast(1)
    for (f in safeStart..safeEnd) {
      if (cancelFlag?.get() == true) {
        cancelled = true
        break
      }
      val origin = resolveEmitterOrigin(emitter, scene, clip, f.toFloat(), safeFps)
      val active = f in emitter.startFrame..emitter.endFrame && emitter.enabled
      sim.step(
        VfxSettings(
          enabled = active,
          playing = active,
          preset = emitter.preset,
          origin = origin,
          particleCount = count,
          speed = emitter.speed,
          particleSize = emitter.particleSize,
          fireIntensity = emitter.intensity,
          smokeDensity = emitter.intensity,
          windStrength = emitter.windStrength,
          windDirDeg = emitter.windDirDeg,
        ),
        dt,
      )
      val buf = sim.latestBuffer
      if (buf != null && buf.count > 0) {
        frames.add(
          VfxCachedFrame(
            frameIndex = f,
            positions = buf.positions.copyOf(buf.count * 3),
            colors = buf.colors.copyOf(buf.count * 4),
            sizes = buf.sizes.copyOf(buf.count),
            count = buf.count,
            additiveBlend = buf.additiveBlend,
          ),
        )
      } else {
        frames.add(VfxCachedFrame(f, FloatArray(0), FloatArray(0), FloatArray(0), 0, false))
      }
      onProgress((f - safeStart + 1).toFloat() / total.toFloat())
    }
    return VfxCache(emitter.id, safeStart, safeFps, frames, cancelled)
  }

  /** Chroma Key / Green Screen keying with smooth matte ramp and color spill suppression. */
  fun applyChromaKey(src: PixelBuffer, settings: ChromaKeySettings): PixelBuffer {
    val out = IntArray(src.pixels.size)
    val kr = settings.keyR.coerceIn(0f, 1f)
    val kg = settings.keyG.coerceIn(0f, 1f)
    val kb = settings.keyB.coerceIn(0f, 1f)
    val sim = settings.similarity.coerceIn(0.02f, 0.95f)
    val smooth = settings.smoothness.coerceIn(0.01f, 0.6f)
    val spill = settings.spillReduction.coerceIn(0f, 1f)
    val greenDominant = kg >= kr && kg >= kb
    val br = ((settings.backdropHex ushr 16) and 0xFF) / 255f
    val bg = ((settings.backdropHex ushr 8) and 0xFF) / 255f
    val bb = (settings.backdropHex and 0xFF) / 255f

    for (i in src.pixels.indices) {
      val c = src.pixels[i]
      val origA = ((c ushr 24) and 0xFF) / 255f
      var r = ((c ushr 16) and 0xFF) / 255f
      var g = ((c ushr 8) and 0xFF) / 255f
      var b = (c and 0xFF) / 255f

      val dr = r - kr
      val dg = g - kg
      val db = b - kb
      val dist = sqrt(dr * dr + dg * dg + db * db) / 1.73205f
      val mask = ((dist - sim) / smooth).coerceIn(0f, 1f)
      val outA = origA * mask

      if (spill > 0f) {
        if (greenDominant) {
          val avgRB = (r + b) * 0.5f
          if (g > avgRB) g -= (g - avgRB) * spill * (1f - mask * 0.5f)
        } else {
          val avgRG = (r + g) * 0.5f
          if (b > avgRG) b -= (b - avgRG) * spill * (1f - mask * 0.5f)
        }
      }

      if (settings.replaceBackdrop) {
        r = r * outA + br * (1f - outA)
        g = g * outA + bg * (1f - outA)
        b = b * outA + bb * (1f - outA)
        out[i] = packArgb(255, r, g, b)
      } else {
        out[i] = packArgb((outA * 255f).roundToInt(), r, g, b)
      }
    }
    return PixelBuffer(src.width, src.height, out)
  }

  /** Interpolates a mask keyframe at a given timeline frame. */
  fun sampleMaskKeyframe(mask: RotoMask, frame: Int): MaskKeyframe {
    val sorted = mask.keyframes.sortedBy { it.frame }
    if (sorted.isEmpty()) {
      return MaskKeyframe(frame, emptyList(), 0.5f, 0.5f, 0.3f, 0.3f)
    }
    if (frame <= sorted.first().frame) return sorted.first()
    if (frame >= sorted.last().frame) return sorted.last()
    val nextIdx = sorted.indexOfFirst { it.frame >= frame }.coerceAtLeast(1)
    val a = sorted[nextIdx - 1]
    val b = sorted[nextIdx]
    val t = ((frame - a.frame).toFloat() / max(1, b.frame - a.frame)).coerceIn(0f, 1f)
    val pts = if (a.points.size == b.points.size) {
      a.points.zip(b.points) { pa, pb ->
        MaskPoint(pa.x + (pb.x - pa.x) * t, pa.y + (pb.y - pa.y) * t)
      }
    } else a.points
    return MaskKeyframe(
      frame = frame,
      points = pts,
      centerX = a.centerX + (b.centerX - a.centerX) * t,
      centerY = a.centerY + (b.centerY - a.centerY) * t,
      radiusX = a.radiusX + (b.radiusX - a.radiusX) * t,
      radiusY = a.radiusY + (b.radiusY - a.radiusY) * t,
    )
  }

  /** Applies a soft-feathered ellipse or polygon rotoscoping alpha mask onto a PixelBuffer. */
  fun applyRotoMask(src: PixelBuffer, mask: RotoMask, frame: Int = 0): PixelBuffer {
    val w = src.width
    val h = src.height
    val out = IntArray(src.pixels.size)
    val kf = sampleMaskKeyframe(mask, frame)
    val feather = mask.feather.coerceIn(0.005f, 0.4f)

    for (y in 0 until h) {
      val ny = y.toFloat() / max(1, h - 1)
      val row = y * w
      for (x in 0 until w) {
        val nx = x.toFloat() / max(1, w - 1)
        var m = when (mask.shapeType) {
          MaskShapeType.ELLIPSE -> {
            val dx = (nx - kf.centerX) / kf.radiusX.coerceAtLeast(0.02f)
            val dy = (ny - kf.centerY) / kf.radiusY.coerceAtLeast(0.02f)
            val d = sqrt(dx * dx + dy * dy)
            (1f - ((d - (1f - feather)) / max(0.01f, feather * 2f))).coerceIn(0f, 1f)
          }
          MaskShapeType.POLYGON -> {
            val inside = pointInPolygon(nx, ny, kf.points)
            if (inside) 1f else {
              val dist = minDistanceToPolygonEdges(nx, ny, kf.points)
              (1f - (dist / feather)).coerceIn(0f, 1f)
            }
          }
        }
        if (mask.invert) m = 1f - m
        val c = src.pixels[row + x]
        val a = (((c ushr 24) and 0xFF) * m).roundToInt().coerceIn(0, 255)
        out[row + x] = (a shl 24) or (c and 0x00FFFFFF)
      }
    }
    return PixelBuffer(w, h, out)
  }

  /**
   * Real 2D Sum-of-Absolute-Differences (SAD) block-matching motion tracker across frames.
   * Returns tracked normalized coordinates and estimated camera pan deltas.
   */
  fun trackFeatureAcrossFrames(
    frames: List<PixelBuffer>,
    initialNormX: Float,
    initialNormY: Float,
    patchRadius: Int = 5,
    searchRadius: Int = 14,
    trackName: String = "Track 1",
  ): MotionTrackResult {
    if (frames.isEmpty()) return MotionTrackResult(trackName, emptyList(), emptyList(), emptyList())
    val f0 = frames.first()
    var cx = (initialNormX.coerceIn(0.05f, 0.95f) * (f0.width - 1)).roundToInt()
    var cy = (initialNormY.coerceIn(0.05f, 0.95f) * (f0.height - 1)).roundToInt()
    val points = ArrayList<TrackPoint>(frames.size)
    val panX = ArrayList<Float>(frames.size)
    val panY = ArrayList<Float>(frames.size)
    val baseX = cx
    val baseY = cy
    points.add(TrackPoint(0, cx.toFloat() / max(1, f0.width - 1), cy.toFloat() / max(1, f0.height - 1), 1f))
    panX.add(0f); panY.add(0f)

    for (idx in 1 until frames.size) {
      val prev = frames[idx - 1]
      val curr = frames[idx]
      val w = min(prev.width, curr.width)
      val h = min(prev.height, curr.height)
      var bestSad = Long.MAX_VALUE
      var bestX = cx
      var bestY = cy
      val pr = patchRadius.coerceIn(2, 10)
      val sr = searchRadius.coerceIn(4, 28)

      for (dy in -sr..sr) {
        val ty = cy + dy
        if (ty - pr < 0 || ty + pr >= h) continue
        for (dx in -sr..sr) {
          val tx = cx + dx
          if (tx - pr < 0 || tx + pr >= w) continue
          var sad = 0L
          for (py in -pr..pr) {
            val pRow = (cy + py).coerceIn(0, h - 1) * prev.width
            val tRow = (ty + py) * curr.width
            for (px in -pr..pr) {
              val c0 = prev.pixels[pRow + (cx + px).coerceIn(0, w - 1)]
              val c1 = curr.pixels[tRow + (tx + px)]
              val l0 = ((c0 ushr 16) and 0xFF) * 3 + ((c0 ushr 8) and 0xFF) * 6 + (c0 and 0xFF)
              val l1 = ((c1 ushr 16) and 0xFF) * 3 + ((c1 ushr 8) and 0xFF) * 6 + (c1 and 0xFF)
              sad += abs(l0 - l1)
            }
          }
          if (sad < bestSad) {
            bestSad = sad
            bestX = tx
            bestY = ty
          }
        }
      }
      val samples = (pr * 2 + 1) * (pr * 2 + 1)
      val avgDiff = bestSad.toFloat() / max(1, samples * 2550)
      val conf = (1f - avgDiff * 2.2f).coerceIn(0.05f, 1f)
      cx = bestX; cy = bestY
      points.add(TrackPoint(idx, cx.toFloat() / max(1, w - 1), cy.toFloat() / max(1, h - 1), conf))
      panX.add((cx - baseX).toFloat() / max(1, w))
      panY.add((cy - baseY).toFloat() / max(1, h))
    }
    return MotionTrackResult(trackName, points, panX, panY)
  }

  /** Applies chromatic aberration, horizontal flare streak, and deterministic film grain. */
  fun applyLensEffects(src: PixelBuffer, settings: LensEffectsSettings): PixelBuffer {
    val w = src.width
    val h = src.height
    val out = IntArray(src.pixels.size)
    val caPx = (settings.chromaticAberration.coerceIn(0f, 0.04f) * w)
    val grainAmt = settings.filmGrain.coerceIn(0f, 0.25f)
    val flareInt = settings.flareIntensity.coerceIn(0f, 1.5f)
    val flareThr = settings.flareThreshold.coerceIn(0.3f, 0.98f)
    val cx = w * 0.5f
    val cy = h * 0.5f

    // Precompute bright row energy for lightweight horizontal anamorphic flare streaks
    val rowFlare = FloatArray(h)
    if (flareInt > 0.01f) {
      for (y in 0 until h) {
        val row = y * w
        var bright = 0f
        var cnt = 0
        for (x in 0 until w step 4) {
          val c = src.pixels[row + x]
          val l = (0.2126f * ((c ushr 16) and 0xFF) + 0.7152f * ((c ushr 8) and 0xFF) + 0.0722f * (c and 0xFF)) / 255f
          if (l > flareThr) bright += (l - flareThr) / max(0.05f, 1f - flareThr)
          cnt++
        }
        rowFlare[y] = (bright / max(1, cnt)) * flareInt * 1.4f
      }
    }

    for (y in 0 until h) {
      val row = y * w
      val streak = rowFlare[y]
      for (x in 0 until w) {
        val dirX = if (cx > 1f) (x - cx) / cx else 0f
        val rx = (x + dirX * caPx).roundToInt().coerceIn(0, w - 1)
        val bx = (x - dirX * caPx).roundToInt().coerceIn(0, w - 1)
        val sc = src.pixels[row + x]
        val sr = src.pixels[row + rx]
        val sb = src.pixels[row + bx]
        val a = (sc ushr 24) and 0xFF
        var r = ((sr ushr 16) and 0xFF) / 255f + streak * 0.65f
        var g = ((sc ushr 8) and 0xFF) / 255f + streak * 0.85f
        var b = (sb and 0xFF) / 255f + streak * 1.1f
        if (grainAmt > 0.001f) {
          val hash = ((x * 374761393 + y * 668265263) xor ((x + y) * 1274126177)) and 0xFF
          val noise = (hash / 255f - 0.5f) * grainAmt
          r += noise; g += noise; b += noise
        }
        out[row + x] = packArgb(a, r, g, b)
      }
    }
    return PixelBuffer(w, h, out)
  }

  private fun pointInPolygon(px: Float, py: Float, poly: List<MaskPoint>): Boolean {
    if (poly.size < 3) return false
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
      val xi = poly[i].x; val yi = poly[i].y
      val xj = poly[j].x; val yj = poly[j].y
      val intersect = ((yi > py) != (yj > py)) &&
        (px < (xj - xi) * (py - yi) / ((yj - yi).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + xi)
      if (intersect) inside = !inside
      j = i
    }
    return inside
  }

  private fun minDistanceToPolygonEdges(px: Float, py: Float, poly: List<MaskPoint>): Float {
    if (poly.isEmpty()) return 1f
    var best = Float.MAX_VALUE
    for (i in poly.indices) {
      val a = poly[i]
      val b = poly[(i + 1) % poly.size]
      val dx = b.x - a.x
      val dy = b.y - a.y
      val lenSq = dx * dx + dy * dy
      val t = if (lenSq < 1e-6f) 0f else (((px - a.x) * dx + (py - a.y) * dy) / lenSq).coerceIn(0f, 1f)
      val d = hypot(px - (a.x + dx * t), py - (a.y + dy * t))
      if (d < best) best = d
    }
    return best
  }

  private fun packArgb(a: Int, r: Float, g: Float, b: Float): Int {
    val ca = a.coerceIn(0, 255)
    val cr = (r.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    val cg = (g.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    val cb = (b.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    return (ca shl 24) or (cr shl 16) or (cg shl 8) or cb
  }

  fun serializeEmitters(emitters: List<VfxEmitter>): String {
    val arr = JSONArray()
    emitters.forEach { e ->
      arr.put(
        JSONObject().apply {
          put("id", e.id); put("name", e.name); put("preset", e.preset.name)
          put("attachedObjectId", e.attachedObjectId ?: JSONObject.NULL)
          put("ox", e.localOffset.x.toDouble()); put("oy", e.localOffset.y.toDouble()); put("oz", e.localOffset.z.toDouble())
          put("count", e.particleCount); put("speed", e.speed.toDouble())
          put("size", e.particleSize.toDouble()); put("intensity", e.intensity.toDouble())
          put("wind", e.windStrength.toDouble()); put("windDir", e.windDirDeg.toDouble())
          put("startFrame", e.startFrame); put("endFrame", e.endFrame); put("enabled", e.enabled)
        },
      )
    }
    return arr.toString(2)
  }

  fun deserializeEmitters(json: String): List<VfxEmitter> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { i ->
      val o = arr.getJSONObject(i)
      VfxEmitter(
        id = o.optString("id", "em_${i}"),
        name = o.optString("name", "Emitter ${i + 1}"),
        preset = VfxPreset.entries.firstOrNull { it.name == o.optString("preset") } ?: VfxPreset.FIRE,
        attachedObjectId = if (o.isNull("attachedObjectId")) null else o.optString("attachedObjectId"),
        localOffset = Vec3(
          o.optDouble("ox", 0.0).toFloat(),
          o.optDouble("oy", 0.25).toFloat(),
          o.optDouble("oz", 0.0).toFloat(),
        ),
        particleCount = o.optInt("count", 120).coerceIn(32, 600),
        speed = o.optDouble("speed", 1.0).toFloat(),
        particleSize = o.optDouble("size", 1.0).toFloat(),
        intensity = o.optDouble("intensity", 1.0).toFloat(),
        windStrength = o.optDouble("wind", 0.4).toFloat(),
        windDirDeg = o.optDouble("windDir", 0.0).toFloat(),
        startFrame = o.optInt("startFrame", 0),
        endFrame = o.optInt("endFrame", 120),
        enabled = o.optBoolean("enabled", true),
      )
    }
  }.getOrDefault(emptyList())
}

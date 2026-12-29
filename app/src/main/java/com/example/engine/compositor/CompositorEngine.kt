package com.example.engine.compositor

import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class CompNodeType(val label: String, val inputs: List<String>, val outputs: List<String>) {
  RENDER_LAYER("Render Layer", emptyList(), listOf("Image")),
  COLOR_CORRECT("Color Correct", listOf("Image"), listOf("Image")),
  GLOW_BLOOM("Glow / Bloom", listOf("Image"), listOf("Image")),
  BLUR("Blur", listOf("Image"), listOf("Image")),
  SHARPEN("Sharpen", listOf("Image"), listOf("Image")),
  VIGNETTE("Vignette", listOf("Image"), listOf("Image")),
  ALPHA_CONTROL("Alpha Control", listOf("Image"), listOf("Image")),
  CHROMA_KEY("Chroma Key", listOf("Image"), listOf("Image")),
  ROTO_MASK("Roto Mask", listOf("Image"), listOf("Image")),
  LENS_EFFECTS("Lens FX", listOf("Image"), listOf("Image")),
  COMPOSITE_OUTPUT("Composite Out", listOf("Image"), emptyList()),
}

data class CompNode(
  val id: String = "cn_${UUID.randomUUID().toString().take(8)}",
  val type: CompNodeType,
  val x: Float = 40f,
  val y: Float = 40f,
  // Color correction
  val exposure: Float = 0f,     // -2..2 EV
  val contrast: Float = 1f,     // 0.2..2.2
  val saturation: Float = 1f,   // 0..2.2
  val balanceR: Float = 1f,     // 0.5..1.5
  val balanceG: Float = 1f,
  val balanceB: Float = 1f,
  // Glow / Bloom
  val threshold: Float = 0.65f, // 0..1
  val intensity: Float = 0.6f,  // 0..2
  val radius: Int = 4,          // 1..16
  // Vignette
  val vignetteStrength: Float = 0.55f,
  val vignetteSoftness: Float = 0.5f,
  // Alpha
  val alphaScale: Float = 1f,
  val invertAlpha: Boolean = false,
  val backdropColorHex: Int = 0xFF0E1116.toInt(),
  // Step 46: Chroma Key, Roto Mask & Lens FX
  val keySimilarity: Float = 0.34f,
  val keySmoothness: Float = 0.12f,
  val keySpill: Float = 0.65f,
  val maskRadius: Float = 0.34f,
  val maskFeather: Float = 0.08f,
  val maskInvert: Boolean = false,
  val lensAberration: Float = 0.008f,
  val lensFlare: Float = 0.25f,
  val lensGrain: Float = 0.04f,
)

data class CompConnection(
  val id: String = "cc_${UUID.randomUUID().toString().take(8)}",
  val fromNodeId: String,
  val toNodeId: String,
)

data class CompGraph(
  val name: String = "Studio Composite",
  val nodes: List<CompNode> = defaultNodes(),
  val connections: List<CompConnection> = defaultConnections(),
) {
  companion object {
    fun defaultNodes(): List<CompNode> = listOf(
      CompNode(id = "cn_render", type = CompNodeType.RENDER_LAYER, x = 20f, y = 90f),
      CompNode(id = "cn_color", type = CompNodeType.COLOR_CORRECT, x = 220f, y = 40f, exposure = 0.08f, contrast = 1.08f, saturation = 1.05f),
      CompNode(id = "cn_bloom", type = CompNodeType.GLOW_BLOOM, x = 420f, y = 90f, threshold = 0.68f, intensity = 0.45f, radius = 4),
      CompNode(id = "cn_out", type = CompNodeType.COMPOSITE_OUTPUT, x = 620f, y = 90f),
    )

    fun defaultConnections(): List<CompConnection> = listOf(
      CompConnection(id = "cc_1", fromNodeId = "cn_render", toNodeId = "cn_color"),
      CompConnection(id = "cc_2", fromNodeId = "cn_color", toNodeId = "cn_bloom"),
      CompConnection(id = "cc_3", fromNodeId = "cn_bloom", toNodeId = "cn_out"),
    )
  }
}

data class PixelBuffer(val width: Int, val height: Int, val pixels: IntArray)

object CompositorEngine {

  /**
   * Evaluates a compositing node graph on a raw ARGB IntArray pixel buffer (cycle-safe).
   */
  fun evaluatePixels(graph: CompGraph, source: PixelBuffer): PixelBuffer {
    val nodeMap = graph.nodes.associateBy { it.id }
    val outNode = graph.nodes.firstOrNull { it.type == CompNodeType.COMPOSITE_OUTPUT } ?: return source
    val cache = HashMap<String, PixelBuffer>()
    val visiting = HashSet<String>()

    fun evalNode(id: String): PixelBuffer {
      cache[id]?.let { return it }
      val node = nodeMap[id] ?: return source
      if (!visiting.add(id)) return source // cycle guard

      val incoming = graph.connections.lastOrNull { it.toNodeId == id }
      val inputBuf = if (node.type == CompNodeType.RENDER_LAYER) {
        source
      } else if (incoming != null) {
        evalNode(incoming.fromNodeId)
      } else {
        source
      }

      val res = when (node.type) {
        CompNodeType.RENDER_LAYER, CompNodeType.COMPOSITE_OUTPUT -> inputBuf
        CompNodeType.COLOR_CORRECT -> applyColorCorrect(inputBuf, node)
        CompNodeType.GLOW_BLOOM -> applyGlowBloom(inputBuf, node.threshold, node.intensity, node.radius)
        CompNodeType.BLUR -> applyBoxBlur(inputBuf, node.radius.coerceIn(1, 14))
        CompNodeType.SHARPEN -> applySharpen(inputBuf, node.intensity.coerceIn(0f, 2f))
        CompNodeType.VIGNETTE -> applyVignette(inputBuf, node.vignetteStrength, node.vignetteSoftness)
        CompNodeType.ALPHA_CONTROL -> applyAlphaControl(inputBuf, node.alphaScale, node.invertAlpha, node.backdropColorHex)
        CompNodeType.CHROMA_KEY -> com.example.engine.vfx.VfxStudioEngine.applyChromaKey(
          inputBuf,
          com.example.engine.vfx.ChromaKeySettings(
            similarity = node.keySimilarity,
            smoothness = node.keySmoothness,
            spillReduction = node.keySpill,
            backdropHex = node.backdropColorHex,
          ),
        )
        CompNodeType.ROTO_MASK -> com.example.engine.vfx.VfxStudioEngine.applyRotoMask(
          inputBuf,
          com.example.engine.vfx.RotoMask(
            invert = node.maskInvert,
            feather = node.maskFeather,
            keyframes = listOf(
              com.example.engine.vfx.MaskKeyframe(
                frame = 0,
                points = emptyList(),
                centerX = 0.5f,
                centerY = 0.5f,
                radiusX = node.maskRadius,
                radiusY = node.maskRadius,
              ),
            ),
          ),
        )
        CompNodeType.LENS_EFFECTS -> com.example.engine.vfx.VfxStudioEngine.applyLensEffects(
          inputBuf,
          com.example.engine.vfx.LensEffectsSettings(
            chromaticAberration = node.lensAberration,
            flareIntensity = node.lensFlare,
            filmGrain = node.lensGrain,
          ),
        )
      }
      visiting.remove(id)
      cache[id] = res
      return res
    }

    return evalNode(outNode.id)
  }

  fun evaluateBitmap(graph: CompGraph, source: Bitmap, maxPreviewWidth: Int = 512): Bitmap {
    val scale = if (source.width > maxPreviewWidth) maxPreviewWidth.toFloat() / source.width else 1f
    val w = max(1, (source.width * scale).roundToInt())
    val h = max(1, (source.height * scale).roundToInt())
    val scaled = if (w == source.width && h == source.height) source else Bitmap.createScaledBitmap(source, w, h, true)
    val px = IntArray(w * h)
    scaled.getPixels(px, 0, w, 0, 0, w, h)
    if (scaled !== source) scaled.recycle()

    val outBuf = evaluatePixels(graph, PixelBuffer(w, h, px))
    val outBmp = Bitmap.createBitmap(outBuf.width, outBuf.height, Bitmap.Config.ARGB_8888)
    outBmp.setPixels(outBuf.pixels, 0, outBuf.width, 0, 0, outBuf.width, outBuf.height)
    return outBmp
  }

  fun applyColorCorrect(src: PixelBuffer, node: CompNode): PixelBuffer {
    val out = IntArray(src.pixels.size)
    val expMul = 2f.pow(node.exposure.coerceIn(-2.5f, 2.5f))
    val contrast = node.contrast.coerceIn(0.1f, 3f)
    val sat = node.saturation.coerceIn(0f, 2.5f)
    val br = node.balanceR.coerceIn(0.2f, 2f)
    val bg = node.balanceG.coerceIn(0.2f, 2f)
    val bb = node.balanceB.coerceIn(0.2f, 2f)

    for (i in src.pixels.indices) {
      val c = src.pixels[i]
      val a = (c ushr 24) and 0xFF
      var r = ((c ushr 16) and 0xFF) / 255f * expMul * br
      var g = ((c ushr 8) and 0xFF) / 255f * expMul * bg
      var b = (c and 0xFF) / 255f * expMul * bb

      r = (r - 0.5f) * contrast + 0.5f
      g = (g - 0.5f) * contrast + 0.5f
      b = (b - 0.5f) * contrast + 0.5f

      val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
      r = luma + (r - luma) * sat
      g = luma + (g - luma) * sat
      b = luma + (b - luma) * sat

      out[i] = packArgb(a, r, g, b)
    }
    return PixelBuffer(src.width, src.height, out)
  }

  fun applyBoxBlur(src: PixelBuffer, radius: Int): PixelBuffer {
    val w = src.width; val h = src.height
    val r = radius.coerceIn(1, 14)
    val temp = IntArray(w * h)
    val out = IntArray(w * h)
    val diam = r * 2 + 1

    // Horizontal pass
    for (y in 0 until h) {
      val row = y * w
      var sr = 0; var sg = 0; var sb = 0; var sa = 0
      for (dx in -r..r) {
        val c = src.pixels[row + dx.coerceIn(0, w - 1)]
        sa += (c ushr 24) and 0xFF; sr += (c ushr 16) and 0xFF; sg += (c ushr 8) and 0xFF; sb += c and 0xFF
      }
      for (x in 0 until w) {
        temp[row + x] = ((sa / diam) shl 24) or ((sr / diam) shl 16) or ((sg / diam) shl 8) or (sb / diam)
        val rem = src.pixels[row + (x - r).coerceIn(0, w - 1)]
        val add = src.pixels[row + (x + r + 1).coerceIn(0, w - 1)]
        sa += ((add ushr 24) and 0xFF) - ((rem ushr 24) and 0xFF)
        sr += ((add ushr 16) and 0xFF) - ((rem ushr 16) and 0xFF)
        sg += ((add ushr 8) and 0xFF) - ((rem ushr 8) and 0xFF)
        sb += (add and 0xFF) - (rem and 0xFF)
      }
    }

    // Vertical pass
    for (x in 0 until w) {
      var sr = 0; var sg = 0; var sb = 0; var sa = 0
      for (dy in -r..r) {
        val c = temp[dy.coerceIn(0, h - 1) * w + x]
        sa += (c ushr 24) and 0xFF; sr += (c ushr 16) and 0xFF; sg += (c ushr 8) and 0xFF; sb += c and 0xFF
      }
      for (y in 0 until h) {
        out[y * w + x] = ((sa / diam) shl 24) or ((sr / diam) shl 16) or ((sg / diam) shl 8) or (sb / diam)
        val rem = temp[(y - r).coerceIn(0, h - 1) * w + x]
        val add = temp[(y + r + 1).coerceIn(0, h - 1) * w + x]
        sa += ((add ushr 24) and 0xFF) - ((rem ushr 24) and 0xFF)
        sr += ((add ushr 16) and 0xFF) - ((rem ushr 16) and 0xFF)
        sg += ((add ushr 8) and 0xFF) - ((rem ushr 8) and 0xFF)
        sb += (add and 0xFF) - (rem and 0xFF)
      }
    }
    return PixelBuffer(w, h, out)
  }

  fun applyGlowBloom(src: PixelBuffer, threshold: Float, intensity: Float, radius: Int): PixelBuffer {
    val thr = threshold.coerceIn(0.05f, 0.99f)
    val bright = IntArray(src.pixels.size)
    for (i in src.pixels.indices) {
      val c = src.pixels[i]
      val r = ((c ushr 16) and 0xFF) / 255f
      val g = ((c ushr 8) and 0xFF) / 255f
      val b = (c and 0xFF) / 255f
      val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
      if (luma > thr) {
        val k = ((luma - thr) / max(0.01f, 1f - thr)).coerceIn(0f, 1f)
        bright[i] = packArgb(255, r * k, g * k, b * k)
      } else {
        bright[i] = 0xFF000000.toInt()
      }
    }
    val blurred = applyBoxBlur(PixelBuffer(src.width, src.height, bright), radius.coerceIn(2, 12))
    val out = IntArray(src.pixels.size)
    val gain = intensity.coerceIn(0f, 2.5f)
    for (i in src.pixels.indices) {
      val s = src.pixels[i]
      val bl = blurred.pixels[i]
      val a = (s ushr 24) and 0xFF
      val r = ((s ushr 16) and 0xFF) / 255f + ((bl ushr 16) and 0xFF) / 255f * gain
      val g = ((s ushr 8) and 0xFF) / 255f + ((bl ushr 8) and 0xFF) / 255f * gain
      val b = (s and 0xFF) / 255f + (bl and 0xFF) / 255f * gain
      out[i] = packArgb(a, r, g, b)
    }
    return PixelBuffer(src.width, src.height, out)
  }

  fun applySharpen(src: PixelBuffer, amount: Float): PixelBuffer {
    val blurred = applyBoxBlur(src, 1)
    val out = IntArray(src.pixels.size)
    val k = amount.coerceIn(0f, 2.5f)
    for (i in src.pixels.indices) {
      val s = src.pixels[i]
      val b = blurred.pixels[i]
      val a = (s ushr 24) and 0xFF
      val sr = ((s ushr 16) and 0xFF) / 255f
      val sg = ((s ushr 8) and 0xFF) / 255f
      val sb = (s and 0xFF) / 255f
      val br = ((b ushr 16) and 0xFF) / 255f
      val bg = ((b ushr 8) and 0xFF) / 255f
      val bb = (b and 0xFF) / 255f
      out[i] = packArgb(a, sr + (sr - br) * k, sg + (sg - bg) * k, sb + (sb - bb) * k)
    }
    return PixelBuffer(src.width, src.height, out)
  }

  fun applyVignette(src: PixelBuffer, strength: Float, softness: Float): PixelBuffer {
    val w = src.width; val h = src.height
    val out = IntArray(src.pixels.size)
    val str = strength.coerceIn(0f, 1f)
    val inner = (0.35f + (1f - softness.coerceIn(0.05f, 1f)) * 0.45f)
    val cx = w * 0.5f; val cy = h * 0.5f
    val invMax = 1f / sqrt(cx * cx + cy * cy).coerceAtLeast(1f)
    for (y in 0 until h) {
      val dy = y - cy
      val row = y * w
      for (x in 0 until w) {
        val dx = x - cx
        val dist = sqrt(dx * dx + dy * dy) * invMax
        val t = ((dist - inner) / max(0.05f, 1f - inner)).coerceIn(0f, 1f)
        val mul = 1f - str * t * t
        val c = src.pixels[row + x]
        val a = (c ushr 24) and 0xFF
        val r = ((c ushr 16) and 0xFF) / 255f * mul
        val g = ((c ushr 8) and 0xFF) / 255f * mul
        val b = (c and 0xFF) / 255f * mul
        out[row + x] = packArgb(a, r, g, b)
      }
    }
    return PixelBuffer(w, h, out)
  }

  fun applyAlphaControl(src: PixelBuffer, alphaScale: Float, invertAlpha: Boolean, backdropHex: Int): PixelBuffer {
    val out = IntArray(src.pixels.size)
    val br = Color.red(backdropHex) / 255f
    val bg = Color.green(backdropHex) / 255f
    val bb = Color.blue(backdropHex) / 255f
    val scale = alphaScale.coerceIn(0f, 1f)
    for (i in src.pixels.indices) {
      val c = src.pixels[i]
      var a = ((c ushr 24) and 0xFF) / 255f
      if (invertAlpha) a = 1f - a
      a = (a * scale).coerceIn(0f, 1f)
      val r = ((c ushr 16) and 0xFF) / 255f * a + br * (1f - a)
      val g = ((c ushr 8) and 0xFF) / 255f * a + bg * (1f - a)
      val b = (c and 0xFF) / 255f * a + bb * (1f - a)
      out[i] = packArgb((a * 255f).roundToInt(), r, g, b)
    }
    return PixelBuffer(src.width, src.height, out)
  }

  private fun packArgb(a: Int, r: Float, g: Float, b: Float): Int {
    val ca = a.coerceIn(0, 255)
    val cr = (r.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    val cg = (g.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    val cb = (b.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
    return (ca shl 24) or (cr shl 16) or (cg shl 8) or cb
  }

  fun serializeToJson(graph: CompGraph): String {
    val root = JSONObject()
    root.put("name", graph.name)
    val nodesArr = JSONArray()
    graph.nodes.forEach { n ->
      nodesArr.put(
        JSONObject().apply {
          put("id", n.id); put("type", n.type.name)
          put("x", n.x.toDouble()); put("y", n.y.toDouble())
          put("exposure", n.exposure.toDouble()); put("contrast", n.contrast.toDouble()); put("saturation", n.saturation.toDouble())
          put("balanceR", n.balanceR.toDouble()); put("balanceG", n.balanceG.toDouble()); put("balanceB", n.balanceB.toDouble())
          put("threshold", n.threshold.toDouble()); put("intensity", n.intensity.toDouble()); put("radius", n.radius)
          put("vignetteStrength", n.vignetteStrength.toDouble()); put("vignetteSoftness", n.vignetteSoftness.toDouble())
          put("alphaScale", n.alphaScale.toDouble()); put("invertAlpha", n.invertAlpha); put("backdropColorHex", n.backdropColorHex)
          put("keySimilarity", n.keySimilarity.toDouble()); put("keySmoothness", n.keySmoothness.toDouble()); put("keySpill", n.keySpill.toDouble())
          put("maskRadius", n.maskRadius.toDouble()); put("maskFeather", n.maskFeather.toDouble()); put("maskInvert", n.maskInvert)
          put("lensAberration", n.lensAberration.toDouble()); put("lensFlare", n.lensFlare.toDouble()); put("lensGrain", n.lensGrain.toDouble())
        }
      )
    }
    root.put("nodes", nodesArr)
    val connArr = JSONArray()
    graph.connections.forEach { c ->
      connArr.put(JSONObject().apply { put("id", c.id); put("from", c.fromNodeId); put("to", c.toNodeId) })
    }
    root.put("connections", connArr)
    return root.toString(2)
  }

  fun deserializeFromJson(json: String): CompGraph? = runCatching {
    val root = JSONObject(json)
    val na = root.getJSONArray("nodes")
    val nodes = (0 until na.length()).map { i ->
      val o = na.getJSONObject(i)
      CompNode(
        id = o.getString("id"),
        type = CompNodeType.valueOf(o.getString("type")),
        x = o.optDouble("x", 40.0).toFloat(),
        y = o.optDouble("y", 40.0).toFloat(),
        exposure = o.optDouble("exposure", 0.0).toFloat(),
        contrast = o.optDouble("contrast", 1.0).toFloat(),
        saturation = o.optDouble("saturation", 1.0).toFloat(),
        balanceR = o.optDouble("balanceR", 1.0).toFloat(),
        balanceG = o.optDouble("balanceG", 1.0).toFloat(),
        balanceB = o.optDouble("balanceB", 1.0).toFloat(),
        threshold = o.optDouble("threshold", 0.65).toFloat(),
        intensity = o.optDouble("intensity", 0.6).toFloat(),
        radius = o.optInt("radius", 4),
        vignetteStrength = o.optDouble("vignetteStrength", 0.55).toFloat(),
        vignetteSoftness = o.optDouble("vignetteSoftness", 0.5).toFloat(),
        alphaScale = o.optDouble("alphaScale", 1.0).toFloat(),
        invertAlpha = o.optBoolean("invertAlpha", false),
        backdropColorHex = o.optInt("backdropColorHex", 0xFF0E1116.toInt()),
        keySimilarity = o.optDouble("keySimilarity", 0.34).toFloat(),
        keySmoothness = o.optDouble("keySmoothness", 0.12).toFloat(),
        keySpill = o.optDouble("keySpill", 0.65).toFloat(),
        maskRadius = o.optDouble("maskRadius", 0.34).toFloat(),
        maskFeather = o.optDouble("maskFeather", 0.08).toFloat(),
        maskInvert = o.optBoolean("maskInvert", false),
        lensAberration = o.optDouble("lensAberration", 0.008).toFloat(),
        lensFlare = o.optDouble("lensFlare", 0.25).toFloat(),
        lensGrain = o.optDouble("lensGrain", 0.04).toFloat(),
      )
    }
    val ca = root.getJSONArray("connections")
    val conns = (0 until ca.length()).map { i ->
      val o = ca.getJSONObject(i)
      CompConnection(id = o.getString("id"), fromNodeId = o.getString("from"), toNodeId = o.getString("to"))
    }
    CompGraph(name = root.optString("name", "Studio Composite"), nodes = nodes, connections = conns)
  }.getOrNull()
}

package com.example.engine.modeling

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

enum class PaintBrushTool(val label: String) {
  ROUND("Brush"),
  SOFT("Soft"),
  ERASER("Eraser"),
  SMUDGE("Smudge"),
  BLUR("Blur"),
  NOISE("Noise"),
  SPECKLE("Speckle"),
  EYEDROPPER("Picker"),
}

data class PaintBrushSettings(
  val tool: PaintBrushTool = PaintBrushTool.ROUND,
  val colorArgb: Int = Color.rgb(232, 114, 52),
  val sizePx: Float = 24f,
  val strength: Float = 0.85f,
  val hardness: Float = 0.75f,
  val opacity: Float = 1.0f,
)

data class PaintLayer(
  val id: String = "layer_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val bitmap: Bitmap,
  val opacity: Float = 1.0f,
  val visible: Boolean = true,
)

/**
 * Step 33: Professional Texture Painting Engine supporting multi-layer compositing,
 * hardness/strength/opacity brushes, Eraser, Smudge, Blur, procedural texture brushes,
 * Eyedropper, resolution resize, and UV-aware bitmap painting.
 */
object TexturePaintEngine {
  val SUPPORTED_RESOLUTIONS = listOf(256, 512, 1024)
  const val MAX_UNDO_SNAPSHOTS = 10

  val DEFAULT_PALETTE = listOf(
    Color.rgb(232, 114, 52),
    Color.rgb(240, 240, 244),
    Color.rgb(34, 38, 46),
    Color.rgb(74, 144, 226),
    Color.rgb(72, 187, 120),
    Color.rgb(236, 194, 70),
    Color.rgb(212, 72, 78),
    Color.rgb(156, 98, 224),
    Color.rgb(164, 116, 82),
    Color.rgb(108, 122, 138),
  )

  fun createLayer(name: String, width: Int, height: Int, fillArgb: Int = Color.TRANSPARENT): PaintLayer {
    val w = width.coerceIn(64, 2048)
    val h = height.coerceIn(64, 2048)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    if (fillArgb != Color.TRANSPARENT) bmp.eraseColor(fillArgb)
    return PaintLayer(name = name, bitmap = bmp)
  }

  /**
   * Composites all visible layers bottom-to-top onto a single ARGB_8888 bitmap.
   */
  fun compositeLayers(layers: List<PaintLayer>, width: Int, height: Int): Bitmap {
    val w = width.coerceIn(64, 2048)
    val h = height.coerceIn(64, 2048)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    for (layer in layers) {
      if (!layer.visible) continue
      paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).roundToInt()
      canvas.drawBitmap(layer.bitmap, 0f, 0f, paint)
    }
    return out
  }

  fun sampleColor(bitmap: Bitmap, xNorm: Float, yNorm: Float): Int {
    val x = (xNorm.coerceIn(0f, 1f) * (bitmap.width - 1)).roundToInt()
    val y = (yNorm.coerceIn(0f, 1f) * (bitmap.height - 1)).roundToInt()
    return bitmap.getPixel(x, y)
  }

  /**
   * Applies a brush dab at pixel coordinates `(cx, cy)` directly onto `target`.
   * Returns sampled color when tool is EYEDROPPER, otherwise returns null.
   */
  fun applyDab(
    target: Bitmap,
    cx: Float,
    cy: Float,
    prevX: Float,
    prevY: Float,
    settings: PaintBrushSettings,
  ): Int? {
    if (!target.isMutable || target.width <= 0 || target.height <= 0) return null
    val r = (settings.sizePx * 0.5f).coerceIn(1f, min(target.width, target.height) * 0.35f)
    val xInt = cx.roundToInt().coerceIn(0, target.width - 1)
    val yInt = cy.roundToInt().coerceIn(0, target.height - 1)

    if (settings.tool == PaintBrushTool.EYEDROPPER) {
      return target.getPixel(xInt, yInt)
    }

    val effectiveAlpha = (settings.opacity * settings.strength).coerceIn(0.02f, 1f)
    when (settings.tool) {
      PaintBrushTool.ROUND, PaintBrushTool.SOFT -> {
        val hard = if (settings.tool == PaintBrushTool.SOFT) settings.hardness * 0.3f else settings.hardness
        drawRadialDab(target, cx, cy, r, settings.colorArgb, effectiveAlpha, hard)
      }
      PaintBrushTool.ERASER -> {
        val canvas = Canvas(target)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
          xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
          alpha = (effectiveAlpha * 255f).roundToInt()
        }
        canvas.drawCircle(cx, cy, r, paint)
      }
      PaintBrushTool.SMUDGE -> applySmudge(target, prevX, prevY, cx, cy, r.roundToInt(), effectiveAlpha)
      PaintBrushTool.BLUR -> applyBlur(target, xInt, yInt, r.roundToInt(), effectiveAlpha)
      PaintBrushTool.NOISE, PaintBrushTool.SPECKLE -> applyNoiseDab(
        target,
        cx,
        cy,
        r,
        settings.colorArgb,
        effectiveAlpha,
        sparse = settings.tool == PaintBrushTool.SPECKLE,
      )
      PaintBrushTool.EYEDROPPER -> Unit
    }
    return null
  }

  /**
   * UV-aware paint entry point: maps normalized UV `(u, v)` directly to bitmap space.
   */
  fun paintAtUv(target: Bitmap, u: Float, v: Float, settings: PaintBrushSettings) {
    if (!u.isFinite() || !v.isFinite()) return
    val uu = u - floorUv(u)
    val vv = 1f - (v - floorUv(v))
    val px = (uu * (target.width - 1)).coerceIn(0f, (target.width - 1).toFloat())
    val py = (vv * (target.height - 1)).coerceIn(0f, (target.height - 1).toFloat())
    applyDab(target, px, py, px, py, settings)
  }

  fun resizeLayerBitmap(src: Bitmap, newSize: Int): Bitmap {
    val safe = newSize.coerceIn(64, 2048)
    if (src.width == safe && src.height == safe) return src.copy(Bitmap.Config.ARGB_8888, true)
    return Bitmap.createScaledBitmap(src, safe, safe, true).let { scaled ->
      if (scaled.isMutable) scaled else scaled.copy(Bitmap.Config.ARGB_8888, true)
    }
  }

  private fun drawRadialDab(
    target: Bitmap,
    cx: Float,
    cy: Float,
    r: Float,
    colorArgb: Int,
    alpha: Float,
    hardness: Float,
  ) {
    val w = target.width
    val h = target.height
    val x0 = max(0, (cx - r).toInt())
    val x1 = min(w - 1, (cx + r).toInt())
    val y0 = max(0, (cy - r).toInt())
    val y1 = min(h - 1, (cy + r).toInt())
    val r2 = (r * r).coerceAtLeast(1f)
    val hard = hardness.coerceIn(0.05f, 1f)
    val red = Color.red(colorArgb)
    val green = Color.green(colorArgb)
    val blue = Color.blue(colorArgb)
    val srcFull = Color.argb(255, red, green, blue)

    for (y in y0..y1) {
      val dy = y - cy
      for (x in x0..x1) {
        val dx = x - cx
        val d2 = dx * dx + dy * dy
        if (d2 > r2) continue
        val distNorm = sqrt(d2 / r2)
        val edge = if (distNorm <= hard) 1f else ((1f - distNorm) / (1f - hard).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
        val mix = (alpha * edge).coerceIn(0f, 1f)
        if (mix <= 0.001f) continue
        val dst = target.getPixel(x, y)
        target.setPixel(x, y, if (mix >= 0.995f) srcFull else blendArgb(dst, srcFull, mix))
      }
    }
  }

  private fun applySmudge(bmp: Bitmap, fromX: Float, fromY: Float, toX: Float, toY: Float, radius: Int, strength: Float) {
    val w = bmp.width; val h = bmp.height
    val r = radius.coerceIn(2, 48)
    val sx0 = fromX.roundToInt(); val sy0 = fromY.roundToInt()
    val dx0 = toX.roundToInt(); val dy0 = toY.roundToInt()
    val r2 = r * r
    val mix = strength.coerceIn(0.05f, 0.75f)
    for (dy in -r..r) {
      val ty = dy0 + dy
      val sy = sy0 + dy
      if (ty !in 0 until h || sy !in 0 until h) continue
      for (dx in -r..r) {
        if (dx * dx + dy * dy > r2) continue
        val tx = dx0 + dx
        val sx = sx0 + dx
        if (tx !in 0 until w || sx !in 0 until w) continue
        val src = bmp.getPixel(sx, sy)
        val dst = bmp.getPixel(tx, ty)
        bmp.setPixel(tx, ty, blendArgb(dst, src, mix))
      }
    }
  }

  private fun applyBlur(bmp: Bitmap, cx: Int, cy: Int, radius: Int, strength: Float) {
    val w = bmp.width; val h = bmp.height
    val r = radius.coerceIn(2, 32)
    val x0 = max(1, cx - r); val x1 = min(w - 2, cx + r)
    val y0 = max(1, cy - r); val y1 = min(h - 2, cy + r)
    val r2 = r * r
    val mix = strength.coerceIn(0.1f, 0.85f)
    for (y in y0..y1) {
      for (x in x0..x1) {
        val dx = x - cx; val dy = y - cy
        if (dx * dx + dy * dy > r2) continue
        val c0 = bmp.getPixel(x, y)
        val c1 = bmp.getPixel(x - 1, y)
        val c2 = bmp.getPixel(x + 1, y)
        val c3 = bmp.getPixel(x, y - 1)
        val c4 = bmp.getPixel(x, y + 1)
        val avgR = (Color.red(c0) + Color.red(c1) + Color.red(c2) + Color.red(c3) + Color.red(c4)) / 5
        val avgG = (Color.green(c0) + Color.green(c1) + Color.green(c2) + Color.green(c3) + Color.green(c4)) / 5
        val avgB = (Color.blue(c0) + Color.blue(c1) + Color.blue(c2) + Color.blue(c3) + Color.blue(c4)) / 5
        val avgA = (Color.alpha(c0) + Color.alpha(c1) + Color.alpha(c2) + Color.alpha(c3) + Color.alpha(c4)) / 5
        bmp.setPixel(x, y, blendArgb(c0, Color.argb(avgA, avgR, avgG, avgB), mix))
      }
    }
  }

  private fun applyNoiseDab(
    bmp: Bitmap,
    cx: Float,
    cy: Float,
    r: Float,
    colorArgb: Int,
    alpha: Float,
    sparse: Boolean,
  ) {
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val dots = if (sparse) 14 else 28
    val red = Color.red(colorArgb)
    val green = Color.green(colorArgb)
    val blue = Color.blue(colorArgb)
    repeat(dots) {
      val ang = Random.nextFloat() * 6.283185f
      val dist = sqrt(Random.nextFloat()) * r
      val px = cx + kotlin.math.cos(ang.toDouble()).toFloat() * dist
      val py = cy + kotlin.math.sin(ang.toDouble()).toFloat() * dist
      val dotR = if (sparse) (r * 0.14f).coerceAtLeast(1.2f) else (r * 0.22f).coerceAtLeast(1.5f)
      val jitter = (Random.nextFloat() * 0.7f + 0.3f)
      paint.color = Color.argb((alpha * jitter * 255f).roundToInt().coerceIn(8, 255), red, green, blue)
      canvas.drawCircle(px, py, dotR, paint)
    }
  }

  private fun blendArgb(dst: Int, src: Int, t: Float): Int {
    val inv = 1f - t
    val a = (Color.alpha(dst) * inv + Color.alpha(src) * t).roundToInt().coerceIn(0, 255)
    val r = (Color.red(dst) * inv + Color.red(src) * t).roundToInt().coerceIn(0, 255)
    val g = (Color.green(dst) * inv + Color.green(src) * t).roundToInt().coerceIn(0, 255)
    val b = (Color.blue(dst) * inv + Color.blue(src) * t).roundToInt().coerceIn(0, 255)
    return Color.argb(a, r, g, b)
  }

  private fun floorUv(v: Float): Float = kotlin.math.floor(v.toDouble()).toFloat()
}

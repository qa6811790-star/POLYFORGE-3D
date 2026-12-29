package com.example.engine.nodes

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Step 35: Generates real CPU-baked Bitmap textures for procedural shader nodes
 * (Noise, Voronoi, Gradient, Bump-to-Normal) so they render directly in the GLES 2.0 viewport.
 */
object ProceduralTextureBaker {
  const val DEFAULT_SIZE = 128

  fun bakeNoise(
    size: Int = DEFAULT_SIZE,
    scale: Float = 6f,
    detail: Int = 3,
    colorA: FloatArray = floatArrayOf(0.12f, 0.14f, 0.18f),
    colorB: FloatArray = floatArrayOf(0.92f, 0.94f, 0.98f),
    uvScale: Float = 1f,
    uvOffsetU: Float = 0f,
    uvOffsetV: Float = 0f,
  ): Bitmap {
    val s = size.coerceIn(32, 256)
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(s * s)
    val octaves = detail.coerceIn(1, 5)
    val freq = (scale * uvScale).coerceIn(0.5f, 32f)

    for (y in 0 until s) {
      val v = (y.toFloat() / s) + uvOffsetV
      for (x in 0 until s) {
        val u = (x.toFloat() / s) + uvOffsetU
        var sum = 0f
        var amp = 0.5f
        var norm = 0f
        var f = freq
        repeat(octaves) {
          sum += valueNoise2D(u * f, v * f) * amp
          norm += amp
          amp *= 0.5f
          f *= 2f
        }
        val t = (sum / norm.coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
        pixels[y * s + x] = lerpColor(colorA, colorB, t)
      }
    }
    bmp.setPixels(pixels, 0, s, 0, 0, s, s)
    return bmp
  }

  fun bakeVoronoi(
    size: Int = DEFAULT_SIZE,
    scale: Float = 6f,
    colorA: FloatArray = floatArrayOf(0.08f, 0.10f, 0.14f),
    colorB: FloatArray = floatArrayOf(0.88f, 0.90f, 0.95f),
    uvScale: Float = 1f,
    uvOffsetU: Float = 0f,
    uvOffsetV: Float = 0f,
  ): Bitmap {
    val s = size.coerceIn(32, 256)
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(s * s)
    val freq = (scale * uvScale).coerceIn(1f, 24f)

    for (y in 0 until s) {
      val py = ((y.toFloat() / s) + uvOffsetV) * freq
      val iy = floor(py.toDouble()).toInt()
      for (x in 0 until s) {
        val px = ((x.toFloat() / s) + uvOffsetU) * freq
        val ix = floor(px.toDouble()).toInt()
        var minDist = 10f
        for (oy in -1..1) {
          for (ox in -1..1) {
            val cx = ix + ox
            val cy = iy + oy
            val fx = cx + hash2(cx, cy, 17)
            val fy = cy + hash2(cx, cy, 53)
            val dx = px - fx
            val dy = py - fy
            val d = sqrt(dx * dx + dy * dy)
            if (d < minDist) minDist = d
          }
        }
        val t = minDist.coerceIn(0f, 1f)
        pixels[y * s + x] = lerpColor(colorA, colorB, t)
      }
    }
    bmp.setPixels(pixels, 0, s, 0, 0, s, s)
    return bmp
  }

  fun bakeGradient(
    size: Int = DEFAULT_SIZE,
    colorA: FloatArray = floatArrayOf(0.10f, 0.16f, 0.30f),
    colorB: FloatArray = floatArrayOf(0.95f, 0.62f, 0.25f),
    radial: Boolean = false,
    uvScale: Float = 1f,
    uvOffsetU: Float = 0f,
    uvOffsetV: Float = 0f,
  ): Bitmap {
    val s = size.coerceIn(32, 256)
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(s * s)
    for (y in 0 until s) {
      val v = ((y.toFloat() / (s - 1).coerceAtLeast(1)) + uvOffsetV) * uvScale
      for (x in 0 until s) {
        val u = ((x.toFloat() / (s - 1).coerceAtLeast(1)) + uvOffsetU) * uvScale
        val t = if (radial) {
          val dx = u - 0.5f; val dy = v - 0.5f
          (sqrt(dx * dx + dy * dy) * 2f).coerceIn(0f, 1f)
        } else {
          u.coerceIn(0f, 1f)
        }
        pixels[y * s + x] = lerpColor(colorA, colorB, t)
      }
    }
    bmp.setPixels(pixels, 0, s, 0, 0, s, s)
    return bmp
  }

  /**
   * Converts a grayscale/color height bitmap into a tangent-space normal map via Sobel filter.
   */
  fun bakeBumpNormalMap(heightBitmap: Bitmap, strength: Float = 1.0f): Bitmap {
    val w = heightBitmap.width.coerceIn(16, 256)
    val h = heightBitmap.height.coerceIn(16, 256)
    val src = if (heightBitmap.width == w && heightBitmap.height == h) heightBitmap
    else Bitmap.createScaledBitmap(heightBitmap, w, h, true)
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val k = strength.coerceIn(0.1f, 5.0f)

    fun luma(x: Int, y: Int): Float {
      val cx = ((x % w) + w) % w
      val cy = ((y % h) + h) % h
      val c = src.getPixel(cx, cy)
      return (Color.red(c) * 0.299f + Color.green(c) * 0.587f + Color.blue(c) * 0.114f) / 255f
    }

    val pixels = IntArray(w * h)
    for (y in 0 until h) {
      for (x in 0 until w) {
        val dx = (luma(x + 1, y) - luma(x - 1, y)) * k * 2.5f
        val dy = (luma(x, y + 1) - luma(x, y - 1)) * k * 2.5f
        val dz = 1f
        val inv = 1f / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
        val r = (((-dx * inv) * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255)
        val g = (((-dy * inv) * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255)
        val b = (((dz * inv) * 0.5f + 0.5f) * 255f).roundToInt().coerceIn(0, 255)
        pixels[y * w + x] = Color.rgb(r, g, b)
      }
    }
    out.setPixels(pixels, 0, w, 0, 0, w, h)
    return out
  }

  private fun valueNoise2D(x: Float, y: Float): Float {
    val xi = floor(x.toDouble()).toInt()
    val yi = floor(y.toDouble()).toInt()
    val xf = x - xi
    val yf = y - yi
    val u = xf * xf * (3f - 2f * xf)
    val v = yf * yf * (3f - 2f * yf)
    val a = hash2(xi, yi, 11)
    val b = hash2(xi + 1, yi, 11)
    val c = hash2(xi, yi + 1, 11)
    val d = hash2(xi + 1, yi + 1, 11)
    val top = a + (b - a) * u
    val bot = c + (d - c) * u
    return top + (bot - top) * v
  }

  private fun hash2(x: Int, y: Int, seed: Int): Float {
    var h = x * 374761393 + y * 668265263 + seed * 1442695041
    h = (h xor (h shr 13)) * 1274126177
    h = h xor (h shr 16)
    return ((h and 0x7FFFFFFF) % 10000) / 10000f
  }

  private fun lerpColor(a: FloatArray, b: FloatArray, t: Float): Int {
    val r = ((a.getOrElse(0) { 0f } + (b.getOrElse(0) { 1f } - a.getOrElse(0) { 0f }) * t) * 255f).roundToInt().coerceIn(0, 255)
    val g = ((a.getOrElse(1) { 0f } + (b.getOrElse(1) { 1f } - a.getOrElse(1) { 0f }) * t) * 255f).roundToInt().coerceIn(0, 255)
    val bl = ((a.getOrElse(2) { 0f } + (b.getOrElse(2) { 1f } - a.getOrElse(2) { 0f }) * t) * 255f).roundToInt().coerceIn(0, 255)
    return Color.rgb(r, g, bl)
  }
}

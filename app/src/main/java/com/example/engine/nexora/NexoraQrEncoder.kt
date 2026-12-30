package com.example.engine.nexora

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code matrix encoder (Byte mode, EC Level M, Versions 1..10).
 * Produces genuinely scannable QR codes on Compose Canvas with zero external Gradle dependencies.
 */
data class NexoraQrMatrix(
  val version: Int,
  val size: Int,
  val modules: BooleanArray, // row-major: true = dark module
) {
  fun get(x: Int, y: Int): Boolean =
    if (x in 0 until size && y in 0 until size) modules[y * size + x] else false

  override fun equals(other: Any?): Boolean =
    other is NexoraQrMatrix && version == other.version && size == other.size && modules.contentEquals(other.modules)

  override fun hashCode(): Int = 31 * (31 * version + size) + modules.contentHashCode()
}

object NexoraQrEncoder {

  // Version tables for EC Level M (single-block or equal-block structure, ISO/IEC 18004 Table 9)
  private data class VersionSpec(
    val version: Int,
    val totalDataCodewords: Int,
    val ecCodewordsPerBlock: Int,
    val numBlocksGroup1: Int,
    val dataCodewordsGroup1: Int,
    val numBlocksGroup2: Int,
    val dataCodewordsGroup2: Int,
    val alignmentCenters: IntArray,
  )

  private val VERSIONS_M = listOf(
    VersionSpec(1, 16, 10, 1, 16, 0, 0, intArrayOf()),
    VersionSpec(2, 28, 16, 1, 28, 0, 0, intArrayOf(6, 18)),
    VersionSpec(3, 44, 26, 1, 44, 0, 0, intArrayOf(6, 22)),
    VersionSpec(4, 64, 18, 2, 32, 0, 0, intArrayOf(6, 26)),
    VersionSpec(5, 86, 24, 2, 43, 0, 0, intArrayOf(6, 30)),
    VersionSpec(6, 108, 16, 4, 27, 0, 0, intArrayOf(6, 34)),
    VersionSpec(7, 124, 18, 4, 31, 0, 0, intArrayOf(6, 22, 38)),
    VersionSpec(8, 154, 22, 2, 38, 2, 39, intArrayOf(6, 24, 42)),
    VersionSpec(9, 182, 22, 3, 36, 2, 37, intArrayOf(6, 26, 46)),
    VersionSpec(10, 216, 26, 4, 43, 1, 44, intArrayOf(6, 28, 50)),
    VersionSpec(11, 254, 30, 1, 50, 4, 51, intArrayOf(6, 30, 54)),
    VersionSpec(12, 290, 22, 6, 36, 2, 37, intArrayOf(6, 32, 58)),
  )

  // GF(256) with primitive polynomial 0x11D
  private val gfExp = IntArray(512)
  private val gfLog = IntArray(256)

  init {
    var x = 1
    for (i in 0 until 255) {
      gfExp[i] = x
      gfLog[x] = i
      x = x shl 1
      if (x and 0x100 != 0) x = x xor 0x11D
    }
    for (i in 255 until 512) {
      gfExp[i] = gfExp[i - 255]
    }
  }

  private fun gfMul(a: Int, b: Int): Int {
    if (a == 0 || b == 0) return 0
    return gfExp[gfLog[a] + gfLog[b]]
  }

  fun encode(text: String): NexoraQrMatrix {
    val payload = text.toByteArray(Charsets.UTF_8)
    val spec = VERSIONS_M.firstOrNull { v ->
      val countBits = if (v.version <= 9) 8 else 16
      val neededBits = 4 + countBits + payload.size * 8
      neededBits <= v.totalDataCodewords * 8
    } ?: throw IllegalArgumentException("QR payload too long (${payload.size} bytes, max ~287 bytes at EC-M)")

    val dataCodewords = buildDataCodewords(payload, spec)
    val interleaved = interleaveWithReedSolomon(dataCodewords, spec)
    val size = 17 + spec.version * 4

    val baseModules = BooleanArray(size * size)
    val isFunction = BooleanArray(size * size)
    drawFunctionPatterns(spec, size, baseModules, isFunction)
    drawCodewords(interleaved, size, baseModules, isFunction)

    // Pick lowest-penalty mask (0..7)
    var bestMask = 0
    var bestPenalty = Int.MAX_VALUE
    var bestModules = baseModules
    for (mask in 0..7) {
      val candidate = baseModules.copyOf()
      applyMask(mask, size, candidate, isFunction)
      drawFormatBits(mask, size, candidate, isFunction)
      val penalty = computePenalty(candidate, size)
      if (penalty < bestPenalty) {
        bestPenalty = penalty
        bestMask = mask
        bestModules = candidate
      }
    }
    // Format bits already drawn for bestMask inside loop
    return NexoraQrMatrix(version = spec.version, size = size, modules = bestModules)
  }

  private fun buildDataCodewords(payload: ByteArray, spec: VersionSpec): IntArray {
    val capacityBits = spec.totalDataCodewords * 8
    val bits = ArrayList<Int>(capacityBits)
    fun appendBits(value: Int, length: Int) {
      for (i in length - 1 downTo 0) bits.add((value ushr i) and 1)
    }
    // Mode indicator: Byte mode (0100)
    appendBits(0b0100, 4)
    val countBits = if (spec.version <= 9) 8 else 16
    appendBits(payload.size, countBits)
    for (b in payload) appendBits(b.toInt() and 0xFF, 8)
    // Terminator (up to 4 zeros)
    val term = minOf(4, capacityBits - bits.size)
    repeat(term) { bits.add(0) }
    // Align to byte boundary
    while (bits.size % 8 != 0) bits.add(0)

    val out = IntArray(spec.totalDataCodewords)
    var idx = 0
    var i = 0
    while (i < bits.size && idx < out.size) {
      var byteVal = 0
      for (k in 0 until 8) byteVal = (byteVal shl 1) or bits[i + k]
      out[idx++] = byteVal
      i += 8
    }
    val pads = intArrayOf(0xEC, 0x11)
    var p = 0
    while (idx < out.size) {
      out[idx++] = pads[p and 1]
      p++
    }
    return out
  }

  private fun rsGeneratorPoly(degree: Int): IntArray {
    var poly = intArrayOf(1)
    for (i in 0 until degree) {
      val factor = intArrayOf(1, gfExp[i])
      val next = IntArray(poly.size + 1)
      for (j in poly.indices) {
        next[j] = next[j] xor gfMul(poly[j], factor[0])
        next[j + 1] = next[j + 1] xor gfMul(poly[j], factor[1])
      }
      poly = next
    }
    return poly
  }

  private fun rsComputeRemainder(data: IntArray, ecLen: Int): IntArray {
    val gen = rsGeneratorPoly(ecLen)
    val rem = IntArray(ecLen)
    for (b in data) {
      val factor = b xor rem[0]
      System.arraycopy(rem, 1, rem, 0, ecLen - 1)
      rem[ecLen - 1] = 0
      for (i in 0 until ecLen) {
        rem[i] = rem[i] xor gfMul(gen[i + 1], factor)
      }
    }
    return rem
  }

  private fun interleaveWithReedSolomon(data: IntArray, spec: VersionSpec): IntArray {
    val totalBlocks = spec.numBlocksGroup1 + spec.numBlocksGroup2
    val dataBlocks = ArrayList<IntArray>(totalBlocks)
    val ecBlocks = ArrayList<IntArray>(totalBlocks)
    var offset = 0
    repeat(spec.numBlocksGroup1) {
      val block = data.copyOfRange(offset, offset + spec.dataCodewordsGroup1)
      offset += spec.dataCodewordsGroup1
      dataBlocks.add(block)
      ecBlocks.add(rsComputeRemainder(block, spec.ecCodewordsPerBlock))
    }
    repeat(spec.numBlocksGroup2) {
      val block = data.copyOfRange(offset, offset + spec.dataCodewordsGroup2)
      offset += spec.dataCodewordsGroup2
      dataBlocks.add(block)
      ecBlocks.add(rsComputeRemainder(block, spec.ecCodewordsPerBlock))
    }

    val maxDataLen = maxOf(spec.dataCodewordsGroup1, spec.dataCodewordsGroup2)
    val result = ArrayList<Int>(spec.totalDataCodewords + totalBlocks * spec.ecCodewordsPerBlock)
    for (i in 0 until maxDataLen) {
      for (b in dataBlocks) {
        if (i < b.size) result.add(b[i])
      }
    }
    for (i in 0 until spec.ecCodewordsPerBlock) {
      for (e in ecBlocks) result.add(e[i])
    }
    return result.toIntArray()
  }

  private fun setFunc(x: Int, y: Int, dark: Boolean, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
    if (x in 0 until size && y in 0 until size) {
      modules[y * size + x] = dark
      isFunc[y * size + x] = true
    }
  }

  private fun drawFunctionPatterns(spec: VersionSpec, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
    // Timing patterns
    for (i in 0 until size) {
      val dark = i % 2 == 0
      setFunc(6, i, dark, size, modules, isFunc)
      setFunc(i, 6, dark, size, modules, isFunc)
    }

    // Finder patterns + separators
    drawFinderPattern(3, 3, size, modules, isFunc)
    drawFinderPattern(size - 4, 3, size, modules, isFunc)
    drawFinderPattern(3, size - 4, size, modules, isFunc)

    // Alignment patterns
    val centers = spec.alignmentCenters
    for (cy in centers) {
      for (cx in centers) {
        val overlapsFinder =
          (cx < 9 && cy < 9) ||
            (cx < 9 && cy > size - 10) ||
            (cx > size - 10 && cy < 9)
        if (!overlapsFinder) drawAlignmentPattern(cx, cy, size, modules, isFunc)
      }
    }

    // Reserve format information areas (temporary zeros, filled per mask)
    drawFormatBits(0, size, modules, isFunc)
    // Dark module
    setFunc(8, size - 8, true, size, modules, isFunc)

    // Version information blocks for version >= 7
    if (spec.version >= 7) {
      var rem = spec.version
      repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
      val bits = (spec.version shl 12) or rem
      for (i in 0 until 18) {
        val dark = ((bits ushr i) and 1) != 0
        val a = size - 11 + (i % 3)
        val b = i / 3
        setFunc(a, b, dark, size, modules, isFunc)
        setFunc(b, a, dark, size, modules, isFunc)
      }
    }
  }

  private fun drawFinderPattern(cx: Int, cy: Int, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
    for (dy in -4..4) {
      for (dx in -4..4) {
        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
        val dark = dist != 2 && dist != 4
        setFunc(cx + dx, cy + dy, dark, size, modules, isFunc)
      }
    }
  }

  private fun drawAlignmentPattern(cx: Int, cy: Int, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
    for (dy in -2..2) {
      for (dx in -2..2) {
        val dark = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != 1
        setFunc(cx + dx, cy + dy, dark, size, modules, isFunc)
      }
    }
  }

  private fun drawFormatBits(mask: Int, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
    // EC Level M = format indicator 00
    val data = (0b00 shl 3) or mask
    var rem = data
    repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
    val bits = ((data shl 10) or rem) xor 0x5412

    // First copy (around top-left finder)
    for (i in 0..5) setFunc(8, i, ((bits ushr i) and 1) != 0, size, modules, isFunc)
    setFunc(8, 7, ((bits ushr 6) and 1) != 0, size, modules, isFunc)
    setFunc(8, 8, ((bits ushr 7) and 1) != 0, size, modules, isFunc)
    setFunc(7, 8, ((bits ushr 8) and 1) != 0, size, modules, isFunc)
    for (i in 9..14) setFunc(14 - i, 8, ((bits ushr i) and 1) != 0, size, modules, isFunc)

    // Second copy (split between bottom-left and top-right)
    for (i in 0..7) setFunc(size - 1 - i, 8, ((bits ushr i) and 1) != 0, size, modules, isFunc)
    for (i in 8..14) setFunc(8, size - 15 + i, ((bits ushr i) and 1) != 0, size, modules, isFunc)
    setFunc(8, size - 8, true, size, modules, isFunc)
  }

  private fun drawCodewords(codewords: IntArray, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
    var bitIdx = 0
    val totalBits = codewords.size * 8
    var right = size - 1
    while (right >= 1) {
      if (right == 6) right = 5 // skip vertical timing pattern
      for (vert in 0 until size) {
        for (j in 0 until 2) {
          val x = right - j
          val upward = ((right + 1) and 2) == 0
          val y = if (upward) size - 1 - vert else vert
          val pos = y * size + x
          if (!isFunc[pos] && bitIdx < totalBits) {
            val cw = codewords[bitIdx ushr 3]
            val bit = ((cw ushr (7 - (bitIdx and 7))) and 1) != 0
            modules[pos] = bit
            bitIdx++
          }
        }
      }
      right -= 2
    }
  }

  private fun applyMask(mask: Int, size: Int, modules: BooleanArray, isFunc: BooleanArray) {
    for (y in 0 until size) {
      for (x in 0 until size) {
        val pos = y * size + x
        if (isFunc[pos]) continue
        val invert = when (mask) {
          0 -> (x + y) % 2 == 0
          1 -> y % 2 == 0
          2 -> x % 3 == 0
          3 -> (x + y) % 3 == 0
          4 -> (y / 2 + x / 3) % 2 == 0
          5 -> (x * y) % 2 + (x * y) % 3 == 0
          6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
          else -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
        }
        if (invert) modules[pos] = !modules[pos]
      }
    }
  }

  private fun computePenalty(modules: BooleanArray, size: Int): Int {
    var penalty = 0
    // Rule 1: runs of 5+ identical modules in rows/cols
    for (y in 0 until size) {
      var runColor = modules[y * size]
      var runLen = 1
      for (x in 1 until size) {
        val c = modules[y * size + x]
        if (c == runColor) {
          runLen++
          if (runLen == 5) penalty += 3 else if (runLen > 5) penalty++
        } else {
          runColor = c
          runLen = 1
        }
      }
    }
    for (x in 0 until size) {
      var runColor = modules[x]
      var runLen = 1
      for (y in 1 until size) {
        val c = modules[y * size + x]
        if (c == runColor) {
          runLen++
          if (runLen == 5) penalty += 3 else if (runLen > 5) penalty++
        } else {
          runColor = c
          runLen = 1
        }
      }
    }
    // Rule 2: 2x2 blocks
    for (y in 0 until size - 1) {
      for (x in 0 until size - 1) {
        val c = modules[y * size + x]
        if (c == modules[y * size + x + 1] &&
          c == modules[(y + 1) * size + x] &&
          c == modules[(y + 1) * size + x + 1]
        ) {
          penalty += 3
        }
      }
    }
    return penalty
  }
}

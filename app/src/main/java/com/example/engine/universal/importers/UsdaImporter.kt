package com.example.engine.universal.importers

import com.example.engine.math.Vec3
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.ObjectType
import com.example.engine.scene.Transform
import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.IntermediateMaterial
import com.example.engine.universal.IntermediateMesh
import com.example.engine.universal.IntermediateNode
import com.example.engine.universal.IntermediateScene
import kotlinx.coroutines.CancellationException

/**
 * Real OpenUSD ASCII (.usda) importer supporting Xform hierarchy, Mesh geometry,
 * UsdPreviewSurface materials, transforms, and Camera prims.
 */
object UsdaImporter {
  private class PrimBlock(
    val type: String,
    val name: String,
    val parentKey: String?,
    val key: String,
    val body: StringBuilder = StringBuilder(),
  )

  fun parse(
    bytes: ByteArray,
    options: ImportOptions,
    isCancelled: () -> Boolean = { false },
  ): IntermediateScene {
    val text = String(bytes, Charsets.UTF_8)
    val meshes = ArrayList<IntermediateMesh>()
    val materials = LinkedHashMap<String, IntermediateMaterial>()
    val extraNodes = ArrayList<IntermediateNode>()
    val warnings = LinkedHashSet<String>()

    val primStack = ArrayList<PrimBlock>()
    val allPrims = ArrayList<PrimBlock>()
    val defRegex = Regex("""^\s*def\s+([A-Za-z0-9_]+)\s+"([^"]+)"(?:\s*\([^)]*\))?\s*\{?""")
    var pendingPrim: PrimBlock? = null
    var counter = 0
    var braceDepth = 0
    var lineNo = 0

    for (raw in text.lineSequence()) {
      if ((++lineNo and 0x7FF) == 0 && isCancelled()) throw CancellationException("Import cancelled")
      val line = raw.substringBefore('#')
      val defMatch = defRegex.find(line)
      if (defMatch != null) {
        val type = defMatch.groupValues[1]
        val name = defMatch.groupValues[2]
        val parent = primStack.lastOrNull()?.key
        val pb = PrimBlock(type, name, parent, "usda_${counter++}")
        allPrims.add(pb)
        if (line.contains('{')) {
          primStack.add(pb)
          braceDepth++
        } else {
          pendingPrim = pb
        }
        continue
      }

      if (pendingPrim != null && line.contains('{')) {
        primStack.add(pendingPrim)
        pendingPrim = null
        braceDepth++
        continue
      }

      val opens = line.count { it == '{' }
      val closes = line.count { it == '}' }
      if (opens == 0 && closes == 0) {
        primStack.lastOrNull()?.body?.append(line)?.append('\n')
      } else {
        braceDepth += opens - closes
        while (primStack.size > braceDepth.coerceAtLeast(0)) {
          primStack.removeAt(primStack.size - 1)
        }
      }
    }

    // Parse Material prims (UsdPreviewSurface inside Shader child or directly on Material)
    val shaderMatColors = HashMap<String, IntermediateMaterial>()
    for (p in allPrims) {
      if (p.type == "Shader") {
        val b = p.body.toString()
        val color = parseTuple3(b, "inputs:diffuseColor")
        val metallic = parseScalar(b, "inputs:metallic") ?: 0.1f
        val roughness = parseScalar(b, "inputs:roughness") ?: 0.5f
        val opacity = parseScalar(b, "inputs:opacity") ?: 1f
        if (color != null) {
          val parentKey = p.parentKey ?: p.key
          shaderMatColors[parentKey] = IntermediateMaterial(
            key = parentKey,
            name = p.name,
            baseColor = floatArrayOf(color[0].coerceIn(0f, 1f), color[1].coerceIn(0f, 1f), color[2].coerceIn(0f, 1f), opacity.coerceIn(0f, 1f)),
            metallic = metallic.coerceIn(0f, 1f),
            roughness = roughness.coerceIn(0.04f, 1f),
          )
        }
      }
    }
    val matNameToKey = HashMap<String, String>()
    for (p in allPrims) {
      if (p.type == "Material") {
        val mat = shaderMatColors[p.key]?.copy(key = p.key, name = p.name)
          ?: IntermediateMaterial(p.key, p.name)
        materials[p.key] = mat
        matNameToKey[p.name] = p.key
      }
    }

    for (p in allPrims) {
      val b = p.body.toString()
      val tr = parseXformOps(b)
      when (p.type) {
        "Xform" -> extraNodes.add(IntermediateNode(p.key, p.name, ObjectType.EMPTY, p.parentKey, tr))
        "Camera" -> {
          val focal = parseScalar(b, "focalLength") ?: 35f
          extraNodes.add(
            IntermediateNode(
              p.key, p.name, ObjectType.CAMERA, p.parentKey, tr,
              cameraSettings = CameraSettings(focalLengthMm = focal.coerceIn(12f, 200f), fovDeg = CameraSettings.fovFromFocalLength(focal)),
            )
          )
        }
        "Mesh" -> {
          val points = parseVec3Array(b, "points") ?: continue
          val faceCounts = parseIntArray(b, "faceVertexCounts") ?: continue
          val faceIdx = parseIntArray(b, "faceVertexIndices") ?: continue
          val rawNorms = parseVec3Array(b, "normals")
          val rawUvs = parseVec2Array(b, "primvars:st") ?: parseVec2Array(b, "primvars:UVMap")

          val vCount = minOf(points.size / 3, options.maxVerticesPerMesh)
          val outIdx = ArrayList<Int>(faceIdx.size)
          var cursor = 0
          for (cntRaw in faceCounts) {
            val cnt = cntRaw.coerceIn(0, 64)
            if (cursor + cnt > faceIdx.size) break
            if (cnt >= 3) {
              val v0 = faceIdx[cursor]
              for (k in 1 until cnt - 1) {
                val v1 = faceIdx[cursor + k]
                val v2 = faceIdx[cursor + k + 1]
                if (v0 in 0 until vCount && v1 in 0 until vCount && v2 in 0 until vCount) {
                  outIdx.add(v0); outIdx.add(v1); outIdx.add(v2)
                }
              }
            }
            cursor += cntRaw.coerceAtLeast(0)
          }
          if (outIdx.size < 3) continue
          val matBindMatch = Regex("""rel\s+material:binding\s*=\s*<([^>]+)>""").find(b)
          val matKey = matBindMatch?.groupValues?.get(1)?.substringAfterLast('/')?.let { matNameToKey[it] }
          val cleanPos = if (points.size == vCount * 3) points else points.copyOf(vCount * 3)
          val cleanNorm = rawNorms?.takeIf { it.size == cleanPos.size }
          val cleanUv = rawUvs?.takeIf { it.size == vCount * 2 }?.also { arr ->
            for (i in 1 until arr.size step 2) arr[i] = 1f - arr[i]
          }
          meshes.add(
            IntermediateMesh(
              name = p.name,
              positions = cleanPos,
              normals = cleanNorm,
              uvs = cleanUv,
              indices = outIdx.toIntArray(),
              materialKey = matKey,
              transform = tr,
              parentKey = p.parentKey,
              nodeKey = p.key,
            )
          )
        }
      }
    }

    if (text.contains(".timeSamples")) {
      warnings.add("OpenUSD time-sampled animations are not imported yet; static frame geometry was loaded.")
    }
    return IntermediateScene(
      meshes = meshes,
      materials = materials,
      extraNodes = extraNodes,
      warnings = warnings.toList(),
    )
  }

  private fun parseXformOps(body: String): Transform {
    val t = parseTuple3(body, "xformOp:translate")
    val r = parseTuple3(body, "xformOp:rotateXYZ")
    val s = parseTuple3(body, "xformOp:scale")
    return Transform(
      position = if (t != null) Vec3(t[0], t[1], t[2]) else Vec3.ZERO,
      rotationDeg = if (r != null) Vec3(r[0], r[1], r[2]) else Vec3.ZERO,
      scale = if (s != null) Vec3(s[0], s[1], s[2]) else Vec3.ONE,
    )
  }

  private fun parseScalar(body: String, attr: String): Float? {
    val m = Regex("""${Regex.escape(attr)}\s*=\s*([-+0-9.eE]+)""").find(body) ?: return null
    return ImportValidationEngine.parseFiniteFloat(m.groupValues[1])
  }

  private fun parseTuple3(body: String, attr: String): FloatArray? {
    val m = Regex("""${Regex.escape(attr)}\s*=\s*\(([^)]+)\)""").find(body) ?: return null
    val vals = ImportValidationEngine.parseFloatList(m.groupValues[1], 3)
    return if (vals.size == 3) vals else null
  }

  private fun parseVec3Array(body: String, attr: String): FloatArray? {
    val m = Regex("""${Regex.escape(attr)}\s*=\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(body) ?: return null
    val cleaned = m.groupValues[1].replace('(', ' ').replace(')', ' ')
    val vals = ImportValidationEngine.parseFloatList(cleaned)
    return if (vals.size >= 9 && vals.size % 3 == 0) vals else null
  }

  private fun parseVec2Array(body: String, attr: String): FloatArray? {
    val m = Regex("""${Regex.escape(attr)}\s*=\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(body) ?: return null
    val cleaned = m.groupValues[1].replace('(', ' ').replace(')', ' ')
    val vals = ImportValidationEngine.parseFloatList(cleaned)
    return if (vals.size >= 6 && vals.size % 2 == 0) vals else null
  }

  private fun parseIntArray(body: String, attr: String): IntArray? {
    val m = Regex("""${Regex.escape(attr)}\s*=\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL).find(body) ?: return null
    val vals = ImportValidationEngine.parseIntList(m.groupValues[1])
    return if (vals.isNotEmpty()) vals else null
  }
}

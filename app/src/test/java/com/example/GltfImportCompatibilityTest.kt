package com.example

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.example.engine.gltf.GltfImportProgress
import com.example.engine.gltf.GltfImportResult
import com.example.engine.gltf.GltfImportStage
import com.example.engine.gltf.GltfLoader
import com.example.engine.modeling.MeshEditor
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SkinData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GltfImportCompatibilityTest {

  private fun packGlb(json: String, bin: ByteArray?): ByteArray {
    val jsonRaw = json.toByteArray(Charsets.UTF_8)
    val jsonPad = (4 - (jsonRaw.size % 4)) % 4
    val jsonPadded = ByteArray(jsonRaw.size + jsonPad) { idx ->
      if (idx < jsonRaw.size) jsonRaw[idx] else 0x20.toByte()
    }
    val binChunkLen = if (bin != null && bin.isNotEmpty()) {
      val pad = (4 - (bin.size % 4)) % 4
      8 + bin.size + pad
    } else 0
    val totalLen = 12 + 8 + jsonPadded.size + binChunkLen
    val out = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
    out.putInt(0x46546C67) // glTF
    out.putInt(2)          // version 2
    out.putInt(totalLen)
    out.putInt(jsonPadded.size)
    out.putInt(0x4E4F534A) // JSON
    out.put(jsonPadded)
    if (bin != null && bin.isNotEmpty()) {
      val pad = (4 - (bin.size % 4)) % 4
      out.putInt(bin.size + pad)
      out.putInt(0x004E4942) // BIN\0
      out.put(bin)
      repeat(pad) { out.put(0) }
    }
    return out.array()
  }

  private fun floatsToBytes(values: FloatArray): ByteArray {
    val buf = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
    values.forEach { buf.putFloat(it) }
    return buf.array()
  }

  private fun shortsToBytes(values: ShortArray): ByteArray {
    val buf = ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    values.forEach { buf.putShort(it) }
    return buf.array()
  }

  private fun intsToBytes(values: IntArray): ByteArray {
    val buf = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
    values.forEach { buf.putInt(it) }
    return buf.array()
  }

  private fun concat(vararg arrays: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    arrays.forEach { out.write(it) }
    return out.toByteArray()
  }

  private fun buildPngBytes(width: Int = 8, height: Int = 8, color: Int = Color.RED): ByteArray {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bmp.eraseColor(color)
    val baos = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
    bmp.recycle()
    return baos.toByteArray()
  }

  private fun simpleTriangleBin(): Triple<ByteArray, Int, Int> {
    val pos = floatsToBytes(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f))
    val idx = shortsToBytes(shortArrayOf(0, 1, 2))
    val pad = ByteArray(2)
    return Triple(concat(pos, idx, pad), pos.size, idx.size)
  }

  // 1. Small GLB
  @Test
  fun test01_smallGlb_importsSuccessfully() {
    val (bin, posLen, idxLen) = simpleTriangleBin()
    val json = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size} } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": $posLen },
          { "buffer": 0, "byteOffset": $posLen, "byteLength": $idxLen }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3", "min": [0,0,0], "max": [1,1,0] },
          { "bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR" }
        ],
        "meshes": [ { "name": "SmallTri", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1 } ] } ],
        "nodes": [ { "name": "TriNode", "mesh": 0 } ],
        "scenes": [ { "nodes": [0] } ],
        "scene": 0
      }
    """.trimIndent()
    val stages = mutableListOf<GltfImportStage>()
    val result = GltfLoader.loadFromBytes(packGlb(json, bin), "small.glb", onProgress = { stages.add(it.stage) })
    assertTrue("Expected success, got: $result", result is GltfImportResult.Success)
    val ok = result as GltfImportResult.Success
    assertEquals(3, ok.vertexCount)
    assertEquals(1, ok.triangleCount)
    assertTrue(stages.contains(GltfImportStage.VALIDATING))
    assertTrue(stages.contains(GltfImportStage.PARSING_GEOMETRY))
    assertTrue(stages.contains(GltfImportStage.COMPLETED))
  }

  // 2. Large GLB + max import size limit rejection
  @Test
  fun test02_largeGlb_importsAndOversizedLimitRejects() {
    val gridN = 64 // 65*65 = 4225 verts, 8192 tris
    val vertsPerSide = gridN + 1
    val vCount = vertsPerSide * vertsPerSide
    val posArr = FloatArray(vCount * 3)
    var p = 0
    for (z in 0 until vertsPerSide) {
      for (x in 0 until vertsPerSide) {
        posArr[p++] = x * 0.1f
        posArr[p++] = 0f
        posArr[p++] = z * 0.1f
      }
    }
    val iCount = gridN * gridN * 6
    val idxArr = IntArray(iCount)
    var ii = 0
    for (z in 0 until gridN) {
      for (x in 0 until gridN) {
        val v0 = z * vertsPerSide + x
        val v1 = v0 + 1
        val v2 = v0 + vertsPerSide
        val v3 = v2 + 1
        idxArr[ii++] = v0; idxArr[ii++] = v2; idxArr[ii++] = v1
        idxArr[ii++] = v1; idxArr[ii++] = v2; idxArr[ii++] = v3
      }
    }
    val posBytes = floatsToBytes(posArr)
    val idxBytes = intsToBytes(idxArr)
    val bin = concat(posBytes, idxBytes)
    val json = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size} } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": ${posBytes.size} },
          { "buffer": 0, "byteOffset": ${posBytes.size}, "byteLength": ${idxBytes.size} }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": $vCount, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5125, "count": $iCount, "type": "SCALAR" }
        ],
        "meshes": [ { "name": "LargeGrid", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1 } ] } ],
        "nodes": [ { "name": "Grid", "mesh": 0 } ],
        "scenes": [ { "nodes": [0] } ],
        "scene": 0
      }
    """.trimIndent()
    val glb = packGlb(json, bin)
    val okRes = GltfLoader.loadFromBytes(glb, "large_grid.glb")
    assertTrue("Expected large GLB success, got: $okRes", okRes is GltfImportResult.Success)
    val ok = okRes as GltfImportResult.Success
    assertEquals(vCount, ok.vertexCount)
    assertEquals(gridN * gridN * 2, ok.triangleCount)

    // Verify configurable maxImportBytes rejects oversized payloads cleanly
    val tooBig = GltfLoader.loadFromBytes(glb, "large_grid.glb", maxImportBytes = 1024L)
    assertTrue(tooBig is GltfImportResult.Error)
  }

  // 3. Multi-mesh GLB
  @Test
  fun test03_multiMeshGlb_importsAllMeshes() {
    val (bin, posLen, idxLen) = simpleTriangleBin()
    val json = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size} } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": $posLen },
          { "buffer": 0, "byteOffset": $posLen, "byteLength": $idxLen }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR" }
        ],
        "meshes": [
          { "name": "MeshA", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1 } ] },
          { "name": "MeshB", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1 } ] }
        ],
        "nodes": [
          { "name": "NodeA", "mesh": 0, "translation": [-1, 0, 0] },
          { "name": "NodeB", "mesh": 1, "translation": [1, 0, 0] }
        ],
        "scenes": [ { "nodes": [0, 1] } ],
        "scene": 0
      }
    """.trimIndent()
    val res = GltfLoader.loadFromBytes(packGlb(json, bin), "multimesh.glb")
    assertTrue(res is GltfImportResult.Success)
    val ok = res as GltfImportResult.Success
    assertEquals(2, ok.objects.count { it.type == ObjectType.MESH })
    assertEquals(2, ok.triangleCount)
  }

  // 4. Multi-material GLB
  @Test
  fun test04_multiMaterialGlb_preservesMaterials() {
    val (bin, posLen, idxLen) = simpleTriangleBin()
    val json = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size} } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": $posLen },
          { "buffer": 0, "byteOffset": $posLen, "byteLength": $idxLen }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR" }
        ],
        "materials": [
          { "name": "Metal", "pbrMetallicRoughness": { "baseColorFactor": [0.9, 0.2, 0.1, 1.0], "metallicFactor": 0.9, "roughnessFactor": 0.2 } },
          { "name": "Glass", "alphaMode": "BLEND", "pbrMetallicRoughness": { "baseColorFactor": [0.2, 0.7, 1.0, 0.5], "metallicFactor": 0.0, "roughnessFactor": 0.05 } }
        ],
        "meshes": [
          { "name": "Part1", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1, "material": 0 } ] },
          { "name": "Part2", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1, "material": 1 } ] }
        ],
        "nodes": [ { "mesh": 0 }, { "mesh": 1 } ],
        "scenes": [ { "nodes": [0, 1] } ],
        "scene": 0
      }
    """.trimIndent()
    val res = GltfLoader.loadFromBytes(packGlb(json, bin), "multimat.glb")
    assertTrue(res is GltfImportResult.Success)
    val ok = res as GltfImportResult.Success
    assertEquals(2, ok.materialCount)
    assertEquals(2, ok.materials.size)
    assertTrue(ok.materials.values.any { it.name == "Metal" && it.metallic > 0.8f })
    assertTrue(ok.materials.values.any { it.name == "Glass" })
  }

  // 5. GLB with embedded PNG texture
  @Test
  fun test05_glbWithEmbeddedTexture_decodesTexture() {
    val pos = floatsToBytes(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f))
    val uv = floatsToBytes(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f))
    val idx = shortsToBytes(shortArrayOf(0, 1, 2))
    val pad = ByteArray(2)
    val png = buildPngBytes(16, 16, Color.CYAN)
    val uvOff = pos.size
    val idxOff = uvOff + uv.size
    val pngOff = idxOff + idx.size + pad.size
    val bin = concat(pos, uv, idx, pad, png)
    val json = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size} } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": ${pos.size} },
          { "buffer": 0, "byteOffset": $uvOff, "byteLength": ${uv.size} },
          { "buffer": 0, "byteOffset": $idxOff, "byteLength": ${idx.size} },
          { "buffer": 0, "byteOffset": $pngOff, "byteLength": ${png.size} }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5126, "count": 3, "type": "VEC2" },
          { "bufferView": 2, "componentType": 5123, "count": 3, "type": "SCALAR" }
        ],
        "images": [ { "bufferView": 3, "mimeType": "image/png", "name": "CyanTex" } ],
        "textures": [ { "source": 0 } ],
        "materials": [ { "name": "Textured", "pbrMetallicRoughness": { "baseColorTexture": { "index": 0 } } } ],
        "meshes": [ { "name": "TexMesh", "primitives": [ { "attributes": { "POSITION": 0, "TEXCOORD_0": 1 }, "indices": 2, "material": 0 } ] } ],
        "nodes": [ { "mesh": 0 } ],
        "scenes": [ { "nodes": [0] } ],
        "scene": 0
      }
    """.trimIndent()
    val res = GltfLoader.loadFromBytes(packGlb(json, bin), "textured.glb")
    assertTrue("Expected success, got: $res", res is GltfImportResult.Success)
    val ok = res as GltfImportResult.Success
    assertEquals(1, ok.textureCount)
    assertEquals(1, ok.textures.size)
    val tex = ok.textures.values.first()
    assertFalse(tex.bitmap.isRecycled)
    assertEquals(16, tex.bitmap.width)
  }

  // 6. Rigged GLB character
  @Test
  fun test06_riggedGlbCharacter_importsSkinAndJoints() {
    val pos = floatsToBytes(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f))
    val idx = shortsToBytes(shortArrayOf(0, 1, 2))
    val idxPad = ByteArray(2)
    val joints = byteArrayOf(
      0, 0, 0, 0,
      0, 0, 0, 0,
      1, 0, 0, 0,
    )
    val weights = floatsToBytes(floatArrayOf(
      1f, 0f, 0f, 0f,
      1f, 0f, 0f, 0f,
      1f, 0f, 0f, 0f,
    ))
    val identity = floatArrayOf(
      1f, 0f, 0f, 0f,
      0f, 1f, 0f, 0f,
      0f, 0f, 1f, 0f,
      0f, 0f, 0f, 1f,
    )
    val ibm = floatsToBytes(identity + identity)
    val idxOff = pos.size
    val jointsOff = idxOff + idx.size + idxPad.size
    val wOff = jointsOff + joints.size
    val ibmOff = wOff + weights.size
    val bin = concat(pos, idx, idxPad, joints, weights, ibm)
    val json = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size} } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": ${pos.size} },
          { "buffer": 0, "byteOffset": $idxOff, "byteLength": ${idx.size} },
          { "buffer": 0, "byteOffset": $jointsOff, "byteLength": ${joints.size} },
          { "buffer": 0, "byteOffset": $wOff, "byteLength": ${weights.size} },
          { "buffer": 0, "byteOffset": $ibmOff, "byteLength": ${ibm.size} }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR" },
          { "bufferView": 2, "componentType": 5121, "count": 3, "type": "VEC4" },
          { "bufferView": 3, "componentType": 5126, "count": 3, "type": "VEC4" },
          { "bufferView": 4, "componentType": 5126, "count": 2, "type": "MAT4" }
        ],
        "skins": [ { "name": "HeroSkin", "inverseBindMatrices": 4, "joints": [1, 2], "skeleton": 1 } ],
        "meshes": [ { "name": "HeroMesh", "primitives": [ { "attributes": { "POSITION": 0, "JOINTS_0": 2, "WEIGHTS_0": 3 }, "indices": 1 } ] } ],
        "nodes": [
          { "name": "Hero", "mesh": 0, "skin": 0 },
          { "name": "RootBone", "children": [2] },
          { "name": "SpineBone", "translation": [0, 1, 0] }
        ],
        "scenes": [ { "nodes": [0, 1] } ],
        "scene": 0
      }
    """.trimIndent()
    val res = GltfLoader.loadFromBytes(packGlb(json, bin), "rigged_hero.glb")
    assertTrue("Expected rigged success, got: $res", res is GltfImportResult.Success)
    val ok = res as GltfImportResult.Success
    assertEquals(1, ok.skins.size)
    assertEquals(2, ok.skins.values.first().jointObjectIds.size)
    assertEquals(2, ok.objects.count { it.type == ObjectType.BONE })
  }

  // 7. Animated GLB character
  @Test
  fun test07_animatedGlb_importsTracks() {
    val pos = floatsToBytes(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f))
    val idx = shortsToBytes(shortArrayOf(0, 1, 2))
    val pad = ByteArray(2)
    val times = floatsToBytes(floatArrayOf(0f, 1.0f))
    val trans = floatsToBytes(floatArrayOf(0f, 0f, 0f, 0f, 2f, 0f))
    val idxOff = pos.size
    val tOff = idxOff + idx.size + pad.size
    val vOff = tOff + times.size
    val bin = concat(pos, idx, pad, times, trans)
    val json = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size} } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": ${pos.size} },
          { "buffer": 0, "byteOffset": $idxOff, "byteLength": ${idx.size} },
          { "buffer": 0, "byteOffset": $tOff, "byteLength": ${times.size} },
          { "buffer": 0, "byteOffset": $vOff, "byteLength": ${trans.size} }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR" },
          { "bufferView": 2, "componentType": 5126, "count": 2, "type": "SCALAR" },
          { "bufferView": 3, "componentType": 5126, "count": 2, "type": "VEC3" }
        ],
        "meshes": [ { "name": "Mover", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1 } ] } ],
        "nodes": [ { "name": "MoverNode", "mesh": 0 } ],
        "animations": [
          {
            "name": "Bounce",
            "samplers": [ { "input": 2, "output": 3, "interpolation": "LINEAR" } ],
            "channels": [ { "sampler": 0, "target": { "node": 0, "path": "translation" } } ]
          }
        ],
        "scenes": [ { "nodes": [0] } ],
        "scene": 0
      }
    """.trimIndent()
    val res = GltfLoader.loadFromBytes(packGlb(json, bin), "animated.glb")
    assertTrue("Expected animated success, got: $res", res is GltfImportResult.Success)
    val ok = res as GltfImportResult.Success
    assertEquals(1, ok.animations.size)
    assertEquals("Bounce", ok.animations.first().name)
    assertEquals(1.0f, ok.animations.first().durationSec, 0.01f)
  }

  // 8. Embedded GLTF (data URI)
  @Test
  fun test08_embeddedGltf_importsDataUriBuffer() {
    val (bin, posLen, idxLen) = simpleTriangleBin()
    val b64 = Base64.encodeToString(bin, Base64.NO_WRAP)
    val gltf = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size}, "uri": "data:application/octet-stream;base64,$b64" } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": $posLen },
          { "buffer": 0, "byteOffset": $posLen, "byteLength": $idxLen }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR" }
        ],
        "meshes": [ { "name": "EmbeddedTri", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1 } ] } ],
        "nodes": [ { "mesh": 0 } ],
        "scenes": [ { "nodes": [0] } ],
        "scene": 0
      }
    """.trimIndent()
    val res = GltfLoader.loadFromBytes(gltf.toByteArray(Charsets.UTF_8), "embedded.gltf")
    assertTrue("Expected embedded GLTF success, got: $res", res is GltfImportResult.Success)
    val ok = res as GltfImportResult.Success
    assertEquals(1, ok.triangleCount)
  }

  // 9. External-buffer GLTF (missing fails clearly, resolved succeeds)
  @Test
  fun test09_externalBufferGltf_errorsWhenMissingAndSucceedsWhenResolved() {
    val (bin, posLen, idxLen) = simpleTriangleBin()
    val gltf = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size}, "uri": "mesh.bin" } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": $posLen },
          { "buffer": 0, "byteOffset": $posLen, "byteLength": $idxLen }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR" }
        ],
        "meshes": [ { "name": "ExtTri", "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1 } ] } ],
        "nodes": [ { "mesh": 0 } ],
        "scenes": [ { "nodes": [0] } ],
        "scene": 0
      }
    """.trimIndent().toByteArray(Charsets.UTF_8)

    val missingRes = GltfLoader.loadFromBytes(gltf, "external.gltf")
    assertTrue("Expected error when external .bin missing", missingRes is GltfImportResult.Error)
    val msg = (missingRes as GltfImportResult.Error).message
    assertTrue("Expected mention of missing external buffer or .glb recommendation: $msg", msg.contains(".glb") || msg.contains("mesh.bin"))

    val resolvedRes = GltfLoader.loadFromBytes(
      gltf,
      "external.gltf",
      externalResourceResolver = { uri -> if (uri == "mesh.bin") bin else null },
    )
    assertTrue("Expected success with resolver, got: $resolvedRes", resolvedRes is GltfImportResult.Success)
    assertEquals(1, (resolvedRes as GltfImportResult.Success).triangleCount)
  }

  // 10. Corrupted GLB variants (must return Error, never crash)
  @Test
  fun test10_corruptedGlbVariants_failSafelyWithoutCrashing() {
    // Truncated header
    assertTrue(GltfLoader.loadFromBytes(byteArrayOf(0x67, 0x6C, 0x54, 0x46, 2, 0), "trunc.glb") is GltfImportResult.Error)

    // Wrong GLB version
    val badVer = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).apply {
      putInt(0x46546C67); putInt(1); putInt(12)
    }.array()
    assertTrue(GltfLoader.loadFromBytes(badVer, "v1.glb") is GltfImportResult.Error)

    // Declared chunk length overflows payload
    val badChunk = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN).apply {
      putInt(0x46546C67); putInt(2); putInt(20)
      putInt(99999); putInt(0x4E4F534A)
    }.array()
    assertTrue(GltfLoader.loadFromBytes(badChunk, "badchunk.glb") is GltfImportResult.Error)

    // Malformed JSON inside valid GLB container
    assertTrue(GltfLoader.loadFromBytes(packGlb("{bad json", null), "badjson.glb") is GltfImportResult.Error)

    // Huge accessor count / integer overflow attempt
    val overflowJson = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": 16 } ],
        "bufferViews": [ { "buffer": 0, "byteOffset": 0, "byteLength": 16 } ],
        "accessors": [ { "bufferView": 0, "componentType": 5126, "count": 2147483640, "type": "VEC3" } ],
        "meshes": [ { "primitives": [ { "attributes": { "POSITION": 0 } } ] } ],
        "nodes": [ { "mesh": 0 } ],
        "scenes": [ { "nodes": [0] } ],
        "scene": 0
      }
    """.trimIndent()
    assertTrue(GltfLoader.loadFromBytes(packGlb(overflowJson, ByteArray(16)), "overflow.glb") is GltfImportResult.Error)
  }

  // 11. Empty GLB / empty scene
  @Test
  fun test11_emptyGlbAndEmptyScene_returnError() {
    assertTrue(GltfLoader.loadFromBytes(ByteArray(0), "empty.glb") is GltfImportResult.Error)
    val emptySceneJson = """{ "asset": { "version": "2.0" }, "scenes": [ { "nodes": [] } ], "scene": 0 }"""
    assertTrue(GltfLoader.loadFromBytes(packGlb(emptySceneJson, null), "empty_scene.glb") is GltfImportResult.Error)
  }

  // 12. Unsupported file format
  @Test
  fun test12_unsupportedFileFormat_returnsClearError() {
    val objBytes = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".toByteArray(Charsets.UTF_8)
    val res = GltfLoader.loadFromBytes(objBytes, "model.obj")
    assertTrue(res is GltfImportResult.Error)
    assertTrue((res as GltfImportResult.Error).message.lowercase().contains("glb"))
  }

  // Extra stability checks for Phase 5 fixes
  @Test
  fun extra_parentCycleInWorldMatrix_doesNotStackOverflow() {
    val a = SceneObject(id = "a", name = "A", type = ObjectType.EMPTY, parentId = "b")
    val b = SceneObject(id = "b", name = "B", type = ObjectType.EMPTY, parentId = "a")
    val scene = SceneData(objects = listOf(a, b))
    val m = scene.worldMatrix("a")
    assertEquals(16, m.size)
  }

  @Test
  fun extra_malformedSkinArrays_returnNullSafely() {
    val prim = MeshPrimitive(
      id = "p1",
      positions = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f),
      normals = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f),
      uvs = null,
      indices = intArrayOf(0, 1, 2),
      materialId = null,
      jointIndices = intArrayOf(0, 0), // intentionally truncated
      jointWeights = floatArrayOf(1f),
    )
    val skin = SkinData(id = "s1", name = "S", jointObjectIds = listOf("j0"), inverseBindMatrices = emptyList())
    val inv = FloatArray(16).apply { this[0] = 1f; this[5] = 1f; this[10] = 1f; this[15] = 1f }
    assertNull(MeshEditor.computeSkinnedArrays(prim, skin, inv, SceneData(), mutableMapOf()))
  }

  @Test
  fun extra_importCancellation_stopsSafely() {
    val (bin, posLen, idxLen) = simpleTriangleBin()
    val json = """
      {
        "asset": { "version": "2.0" },
        "buffers": [ { "byteLength": ${bin.size} } ],
        "bufferViews": [
          { "buffer": 0, "byteOffset": 0, "byteLength": $posLen },
          { "buffer": 0, "byteOffset": $posLen, "byteLength": $idxLen }
        ],
        "accessors": [
          { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
          { "bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR" }
        ],
        "meshes": [ { "primitives": [ { "attributes": { "POSITION": 0 }, "indices": 1 } ] } ],
        "nodes": [ { "mesh": 0 } ],
        "scenes": [ { "nodes": [0] } ],
        "scene": 0
      }
    """.trimIndent()
    var cancelledThrown = false
    try {
      GltfLoader.loadFromBytes(packGlb(json, bin), "cancel.glb", isCancelled = { true })
    } catch (_: kotlinx.coroutines.CancellationException) {
      cancelledThrown = true
    }
    assertTrue("Expected CancellationException when import is cancelled", cancelledThrown)
    assertNull(GltfImportProgress(stage = GltfImportStage.VALIDATING).fraction)
  }
}

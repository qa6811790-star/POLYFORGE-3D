package com.example

import android.graphics.Bitmap
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.LightSettings
import com.example.engine.scene.LightType
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SkinData
import com.example.engine.scene.TextureAsset
import com.example.engine.scene.Transform
import com.example.engine.math.Vec3
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.FormatDetector
import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.Universal3DExporter
import com.example.engine.universal.Universal3DImporter
import com.example.engine.universal.UniversalExportResult
import com.example.engine.universal.UniversalImportResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Universal3DImportExportTest {

  private fun buildRichScene(): SceneData {
    val cubePrim = PrimitiveGeometry.createCube(1.0f).copy(materialId = "mat_red")
    val texBmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
      eraseColor(0xFF3399FF.toInt())
    }
    val tex = TextureAsset(id = "tex_blue", name = "blue_albedo", bitmap = texBmp)
    val mat = MaterialData(
      id = "mat_red",
      name = "HeroRed",
      baseColor = floatArrayOf(0.9f, 0.2f, 0.15f, 1.0f),
      metallic = 0.25f,
      roughness = 0.4f,
      baseColorTextureId = "tex_blue",
    )
    val root = SceneObject(
      id = "obj_root",
      name = "HeroRoot",
      type = ObjectType.EMPTY,
      transform = Transform(position = Vec3(1f, 2f, 3f)),
    )
    val meshObj = SceneObject(
      id = "obj_cube",
      name = "HeroCube",
      type = ObjectType.MESH,
      parentId = "obj_root",
      materialId = "mat_red",
      primitives = listOf(cubePrim),
      transform = Transform(position = Vec3(0f, 0.5f, 0f)),
    )
    val camObj = SceneObject(
      id = "obj_cam",
      name = "MainCam",
      type = ObjectType.CAMERA,
      parentId = "obj_root",
      cameraSettings = CameraSettings(fovDeg = 55f, nearClip = 0.1f, farClip = 250f),
      transform = Transform(position = Vec3(0f, 1f, 5f)),
    )
    val lightObj = SceneObject(
      id = "obj_light",
      name = "KeyLight",
      type = ObjectType.LIGHT,
      parentId = "obj_root",
      lightSettings = LightSettings(type = LightType.POINT, colorRgb = floatArrayOf(1f, 0.95f, 0.85f), intensity = 2.0f),
      transform = Transform(position = Vec3(3f, 4f, 2f)),
    )
    return SceneData(
      objects = listOf(root, meshObj, camObj, lightObj),
      materials = mapOf("mat_red" to mat),
      textures = mapOf("tex_blue" to tex),
    )
  }

  private fun buildRiggedAnimatedScene(): SceneData {
    val verts = 4
    val joints = IntArray(verts * 4) { 0 }
    val weights = FloatArray(verts * 4) { i -> if (i % 4 == 0) 1f else 0f }
    val prim = MeshPrimitive(
      positions = floatArrayOf(
        0f, 0f, 0f,
        1f, 0f, 0f,
        1f, 1f, 0f,
        0f, 1f, 0f,
      ),
      normals = floatArrayOf(
        0f, 0f, 1f,
        0f, 0f, 1f,
        0f, 0f, 1f,
        0f, 0f, 1f,
      ),
      uvs = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f),
      indices = intArrayOf(0, 1, 2, 0, 2, 3),
      jointIndices = joints,
      jointWeights = weights,
      materialId = "mat_rig",
    )
    val bone = SceneObject(
      id = "bone_root",
      name = "RootBone",
      type = ObjectType.BONE,
      transform = Transform(position = Vec3(0f, 0f, 0f)),
    )
    val mesh = SceneObject(
      id = "rig_mesh",
      name = "SkinnedQuad",
      type = ObjectType.MESH,
      skinId = "skin_1",
      materialId = "mat_rig",
      primitives = listOf(prim),
    )
    val skin = SkinData(
      id = "skin_1",
      name = "HeroSkin",
      jointObjectIds = listOf("bone_root"),
      inverseBindMatrices = listOf(com.example.engine.math.Mat4.identity()),
    )
    val clip = AnimationClip(
      id = "clip_walk",
      name = "Walk",
      durationSec = 1.0f,
      tracks = listOf(
        AnimationTrack(
          targetObjectId = "bone_root",
          path = AnimationPath.TRANSLATION,
          times = floatArrayOf(0f, 1f),
          values = floatArrayOf(0f, 0f, 0f, 0f, 2f, 0f),
          interpolation = AnimationInterpolation.LINEAR,
        )
      ),
    )
    val mat = MaterialData(id = "mat_rig", name = "RigMat", baseColor = floatArrayOf(0.2f, 0.8f, 0.9f, 1f))
    return SceneData(
      objects = listOf(bone, mesh),
      materials = mapOf("mat_rig" to mat),
      skins = mapOf("skin_1" to skin),
      animations = listOf(clip),
    )
  }

  // ---- FORMAT DETECTION TESTS ----

  @Test
  fun formatDetector_identifiesSignaturesEvenWithWrongExtension() {
    val glbHeader = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
      .putInt(0x46546C67).putInt(2).putInt(16).putInt(0).array()
    assertEquals(ModelFormat.GLB, FormatDetector.detect(glbHeader, "disguised.txt").format)
    assertTrue(FormatDetector.detect(glbHeader, "disguised.txt").isSupportedForImport)

    val voxHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
      .putInt(0x20584F56).putInt(150).array()
    assertEquals(ModelFormat.VOX, FormatDetector.detect(voxHeader, "model.bin").format)
    assertTrue(FormatDetector.detect(voxHeader, "model.bin").isSupportedForImport)

    val binaryFbx = "Kaydara FBX Binary  \u0000\u001a\u0000".toByteArray(Charsets.US_ASCII)
    val fbxBinDet = FormatDetector.detect(binaryFbx, "hero.fbx")
    assertEquals(ModelFormat.FBX, fbxBinDet.format)
    assertTrue(fbxBinDet.isBinaryVariant)
    assertFalse(fbxBinDet.isSupportedForImport)

    val usdc = "PXR-USDC\u0000\u0008\u0000\u0000".toByteArray(Charsets.US_ASCII)
    assertEquals(ModelFormat.USD_BINARY, FormatDetector.detect(usdc, "scene.usd").format)
    assertFalse(FormatDetector.detect(usdc, "scene.usd").isSupportedForImport)

    val usda = "#usda 1.0\ndef Xform \"Root\" {}".toByteArray(Charsets.UTF_8)
    assertEquals(ModelFormat.USDA, FormatDetector.detect(usda, "scene.usd").format)
    assertTrue(FormatDetector.detect(usda, "scene.usd").isSupportedForImport)

    val step = "ISO-10303-21;\nHEADER;\nENDSEC;".toByteArray(Charsets.US_ASCII)
    assertEquals(ModelFormat.STEP, FormatDetector.detect(step, "part.txt").format)
    assertFalse(FormatDetector.detect(step, "part.txt").isSupportedForImport)

    val iges = "                                                                        S      1\n".toByteArray(Charsets.US_ASCII)
    assertEquals(ModelFormat.IGES, FormatDetector.detect(iges, "cad.igs").format)
    assertFalse(FormatDetector.detect(iges, "cad.igs").isSupportedForImport)

    val dwg = "AC1032\u0000\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)
    assertEquals(ModelFormat.DWG, FormatDetector.detect(dwg, "plan.dwg").format)
    assertFalse(FormatDetector.detect(dwg, "plan.dwg").isSupportedForImport)

    val blend = "BLENDER-v306".toByteArray(Charsets.US_ASCII)
    assertEquals(ModelFormat.BLEND, FormatDetector.detect(blend, "file.blend").format)
    assertFalse(FormatDetector.detect(blend, "file.blend").isSupportedForImport)

    val las = "LASF\u0000\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)
    assertEquals(ModelFormat.LAS, FormatDetector.detect(las, "scan.las").format)
    assertFalse(FormatDetector.detect(las, "scan.las").isSupportedForImport)

    val e57 = "ASTM-E57\u0000\u0000".toByteArray(Charsets.US_ASCII)
    assertEquals(ModelFormat.E57, FormatDetector.detect(e57, "scan.e57").format)
    assertFalse(FormatDetector.detect(e57, "scan.e57").isSupportedForImport)

    val abc = "Ogawa\u0000\u0001\u0000".toByteArray(Charsets.US_ASCII)
    assertEquals(ModelFormat.ABC, FormatDetector.detect(abc, "sim.abc").format)
    assertFalse(FormatDetector.detect(abc, "sim.abc").isSupportedForImport)

    val vdb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(0x56444220).putInt(1).array()
    assertEquals(ModelFormat.VDB, FormatDetector.detect(vdb, "cloud.vdb").format)
    assertFalse(FormatDetector.detect(vdb, "cloud.vdb").isSupportedForImport)
  }

  @Test
  fun unsupportedExternalFormats_returnHelpfulErrorNotFakeSuccess() {
    val external = listOf(
      "part.step" to "ISO-10303-21;\nHEADER;\nENDSEC;".toByteArray(),
      "mesh.blend" to "BLENDER-v400".toByteArray(),
      "lidar.las" to "LASF12345678".toByteArray(),
      "cache.abc" to "Ogawa\u0000\u0001\u0000".toByteArray(),
      "solid.dwg" to "AC1027\u0000\u0000".toByteArray(),
      "binary.fbx" to "Kaydara FBX Binary  \u0000\u001a\u0000".toByteArray(),
      "crate.usdc" to "PXR-USDC\u0000\u0008\u0000\u0000".toByteArray(),
      "legacy.3ds" to byteArrayOf(0x4D, 0x4D, 0x10, 0x00, 0x00, 0x00),
      "smoke.vdb" to ByteArray(16) { 0 },
      "nurbs.3dm" to "3D Geometry File Format 70".toByteArray(),
      "part.brep" to "DBRep_DrawableShape".toByteArray(),
      "solid.sat" to "700 0 1 0".toByteArray(),
      "scan.laz" to "LASF_COMP".toByteArray(),
      "scan.e57" to "ASTM-E57".toByteArray(),
    )
    for ((name, data) in external) {
      val res = Universal3DImporter.importFromBytes(data, name)
      assertTrue("Expected error for unsupported format $name", res is UniversalImportResult.Error)
      val err = res as UniversalImportResult.Error
      assertTrue("Expected non-empty message for $name", err.message.isNotBlank())
    }
  }

  // ---- ROUND-TRIP TESTS FOR ALL 10 EXPORTABLE FORMATS ----

  @Test
  fun roundTrip_allExportableFormats_preserveGeometry() {
    val scene = buildRichScene()
    val expectedCubeTris = 12

    for (fmt in ModelFormat.exportableFormats) {
      val exp = Universal3DExporter.exportToBytes(scene, "hero", fmt, ExportOptions())
      assertTrue("Export failed for ${fmt.id}: ${(exp as? UniversalExportResult.Error)?.message}", exp is UniversalExportResult.Success)
      val expOk = exp as UniversalExportResult.Success
      assertTrue("Export bytes empty for ${fmt.id}", expOk.bytes.isNotEmpty())
      assertEquals(expectedCubeTris, expOk.triangleCount)

      val imp = Universal3DImporter.importFromBytes(
        bytes = expOk.bytes,
        fileName = expOk.fileName,
        externalResourceResolver = { rel -> expOk.companionFiles[rel] },
      )
      assertTrue("Re-import failed for ${fmt.id}: ${(imp as? UniversalImportResult.Error)?.message}", imp is UniversalImportResult.Success)
      val impOk = imp as UniversalImportResult.Success
      assertEquals("Detected format mismatch for ${fmt.id}", fmt, impOk.detectedFormat)
      assertEquals("Triangle count mismatch on round-trip for ${fmt.id}", expectedCubeTris, impOk.triangleCount)
      assertTrue("Expected non-empty vertices for ${fmt.id}", impOk.vertexCount >= 8)

      when (fmt) {
        ModelFormat.GLB, ModelFormat.GLTF -> {
          assertTrue("${fmt.id} should preserve material", impOk.materials.isNotEmpty())
          assertTrue("${fmt.id} should preserve embedded texture", impOk.textures.isNotEmpty())
        }
        ModelFormat.OBJ -> {
          assertTrue("OBJ with companion .mtl should preserve material", impOk.materials.isNotEmpty())
        }
        ModelFormat.DAE -> {
          assertTrue("DAE should preserve material", impOk.materials.isNotEmpty())
          assertTrue("DAE should preserve camera", impOk.objects.any { it.cameraSettings != null })
          assertTrue("DAE should preserve light", impOk.objects.any { it.lightSettings != null })
        }
        ModelFormat.THREE_MF -> {
          assertTrue("3MF should preserve base material", impOk.materials.isNotEmpty())
        }
        ModelFormat.X3D -> {
          assertTrue("X3D should preserve material", impOk.materials.isNotEmpty())
        }
        ModelFormat.USDA -> {
          assertTrue("USDA should preserve material", impOk.materials.isNotEmpty())
          assertTrue("USDA should preserve camera", impOk.objects.any { it.cameraSettings != null })
        }
        ModelFormat.FBX -> {
          assertTrue("ASCII FBX should preserve material", impOk.materials.isNotEmpty())
        }
        else -> Unit
      }
    }
  }

  @Test
  fun roundTrip_glbRiggedAndAnimated_preservesSkinAndClip() {
    val scene = buildRiggedAnimatedScene()
    val exp = Universal3DExporter.exportToBytes(scene, "rigged", ModelFormat.GLB)
    assertTrue(exp is UniversalExportResult.Success)
    val expOk = exp as UniversalExportResult.Success

    val imp = Universal3DImporter.importFromBytes(expOk.bytes, expOk.fileName)
    assertTrue("GLB rigged re-import failed: ${(imp as? UniversalImportResult.Error)?.message}", imp is UniversalImportResult.Success)
    val impOk = imp as UniversalImportResult.Success
    assertEquals(2, impOk.triangleCount)
    assertTrue("Expected skin preserved", impOk.skins.isNotEmpty())
    assertTrue("Expected animation clip preserved", impOk.animations.isNotEmpty())
    assertEquals("Walk", impOk.animations.first().name)
  }

  // ---- IMPORT-ONLY FORMATS (OFF, VOX, DXF, ASCII STL, BINARY PLY) ----

  @Test
  fun importOnlyFormats_offVoxDxfAsciiStlBinaryPly_parseCorrectly() {
    // OFF
    val off = """
      OFF
      4 2 0
      0 0 0
      1 0 0
      1 1 0
      0 1 0
      3 0 1 2
      3 0 2 3
    """.trimIndent().toByteArray()
    val offRes = Universal3DImporter.importFromBytes(off, "quad.off")
    assertTrue("OFF failed: ${(offRes as? UniversalImportResult.Error)?.message}", offRes is UniversalImportResult.Success)
    assertEquals(2, (offRes as UniversalImportResult.Success).triangleCount)

    // ASCII STL
    val stl = """
      solid tri
        facet normal 0 0 1
          outer loop
            vertex 0 0 0
            vertex 1 0 0
            vertex 0 1 0
          endloop
        endfacet
      endsolid tri
    """.trimIndent().toByteArray()
    val stlRes = Universal3DImporter.importFromBytes(stl, "tri.stl")
    assertTrue("ASCII STL failed: ${(stlRes as? UniversalImportResult.Error)?.message}", stlRes is UniversalImportResult.Success)
    assertEquals(1, (stlRes as UniversalImportResult.Success).triangleCount)

    // ASCII DXF with 3DFACE
    val dxf = """
      0
      SECTION
      2
      ENTITIES
      0
      3DFACE
      8
      Walls
      62
      1
      10
      0.0
      20
      0.0
      30
      0.0
      11
      1.0
      21
      0.0
      31
      0.0
      12
      1.0
      22
      1.0
      32
      0.0
      13
      0.0
      23
      1.0
      33
      0.0
      0
      ENDSEC
      0
      EOF
    """.trimIndent().toByteArray()
    val dxfRes = Universal3DImporter.importFromBytes(dxf, "wall.dxf")
    assertTrue("DXF failed: ${(dxfRes as? UniversalImportResult.Error)?.message}", dxfRes is UniversalImportResult.Success)
    assertEquals(2, (dxfRes as UniversalImportResult.Success).triangleCount)

    // MagicaVoxel VOX (single voxel -> 6 faces -> 12 triangles)
    val vox = buildSingleVoxelFile()
    val voxRes = Universal3DImporter.importFromBytes(vox, "cube.vox")
    assertTrue("VOX failed: ${(voxRes as? UniversalImportResult.Error)?.message}", voxRes is UniversalImportResult.Success)
    assertEquals(12, (voxRes as UniversalImportResult.Success).triangleCount)

    // Binary LE PLY
    val plyHeader = "ply\nformat binary_little_endian 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\nelement face 1\nproperty list uchar int vertex_indices\nend_header\n".toByteArray(Charsets.US_ASCII)
    val plyBody = ByteBuffer.allocate(3 * 12 + 1 + 3 * 4).order(ByteOrder.LITTLE_ENDIAN)
      .putFloat(0f).putFloat(0f).putFloat(0f)
      .putFloat(1f).putFloat(0f).putFloat(0f)
      .putFloat(0f).putFloat(1f).putFloat(0f)
      .put(3.toByte()).putInt(0).putInt(1).putInt(2)
      .array()
    val plyRes = Universal3DImporter.importFromBytes(plyHeader + plyBody, "tri.ply")
    assertTrue("Binary PLY failed: ${(plyRes as? UniversalImportResult.Error)?.message}", plyRes is UniversalImportResult.Success)
    assertEquals(1, (plyRes as UniversalImportResult.Success).triangleCount)
  }

  // ---- ERROR HANDLING & SAFETY TESTS ----

  @Test
  fun safety_emptyCorruptedOversizedAndMissingDependencies_failGracefully() {
    assertTrue(Universal3DImporter.importFromBytes(ByteArray(0), "empty.obj") is UniversalImportResult.Error)
    assertTrue(Universal3DImporter.importFromBytes("not valid stl".toByteArray(), "bad.stl") is UniversalImportResult.Error)
    assertTrue(Universal3DImporter.importFromBytes("<COLLADA><broken".toByteArray(), "bad.dae") is UniversalImportResult.Error)

    val tinyCap = ImportOptions(maxImportBytes = 10L)
    val hugeRes = Universal3DImporter.importFromBytes("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3".toByteArray(), "over.obj", options = tinyCap)
    assertTrue("Oversized file must be rejected", hugeRes is UniversalImportResult.Error)

    // OBJ referencing missing .mtl still imports geometry and emits explicit warning
    val objMissingMtl = "mtllib missing.mtl\nusemtl Ghost\nv 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".toByteArray()
    val objRes = Universal3DImporter.importFromBytes(objMissingMtl, "ghost.obj")
    assertTrue(objRes is UniversalImportResult.Success)
    assertTrue((objRes as UniversalImportResult.Success).warnings.any { it.contains("missing.mtl") || it.contains("mtl", ignoreCase = true) })

    // Non-exportable format must fail clearly
    val expRes = Universal3DExporter.exportToBytes(buildRichScene(), "part", ModelFormat.STEP)
    assertTrue(expRes is UniversalExportResult.Error)
  }

  private fun buildSingleVoxelFile(): ByteArray {
    val sizeChunk = ByteBuffer.allocate(12 + 12).order(ByteOrder.LITTLE_ENDIAN)
      .put("SIZE".toByteArray()).putInt(12).putInt(0)
      .putInt(1).putInt(1).putInt(1)
      .array()
    val xyziChunk = ByteBuffer.allocate(12 + 8).order(ByteOrder.LITTLE_ENDIAN)
      .put("XYZI".toByteArray()).putInt(8).putInt(0)
      .putInt(1)
      .put(0).put(0).put(0).put(1)
      .array()
    val children = sizeChunk + xyziChunk
    val mainChunk = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
      .put("MAIN".toByteArray()).putInt(0).putInt(children.size)
      .array()
    val header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
      .put("VOX ".toByteArray()).putInt(150)
      .array()
    return header + mainChunk + children
  }
}

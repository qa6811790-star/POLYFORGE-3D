package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.engine.diagnostics.MemoryPressureMonitor
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.ProjectRecoveryManager
import com.example.engine.scene.SceneProjectBundle
import com.example.engine.scene.StudioSceneSlot
import com.example.engine.universal.ImportOptions
import com.example.engine.universal.ImportValidationEngine
import com.example.engine.universal.Universal3DImporter
import com.example.engine.universal.UniversalImportResult
import com.example.engine.universal.importers.ObjImporter
import com.example.engine.universal.importers.OffImporter
import com.example.engine.universal.importers.PlyImporter
import com.example.engine.universal.importers.StlImporter
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SystemStabilityStressTest {

  @Test
  fun repeatedUvSphereCreationUvEditsUndoRedoStayValid() {
    val vm = StudioViewModel()
    val uvOps = listOf("BOX_PROJECT", "ROTATE_90", "FLIP_U", "FLIP_V", "SCALE_UP", "SCALE_DOWN")
    val created = mutableListOf<String>()

    repeat(20) { i ->
      vm.addPrimitive(PrimitiveKind.SPHERE)
      assertNull(vm.uiState.value.errorDialogMessage)
      val id = vm.uiState.value.selectedObjectId!!
      created.add(id)
      vm.transformSelectedUvs(uvOps[i % uvOps.size])
      val prim = vm.uiState.value.selectedObject!!.primitives.first()
      assertTrue(prim.vertexCount > 0)
      assertTrue(prim.triangleCount > 0)
      assertTrue(prim.uvs!!.all { it.isFinite() && it in -10000f..10000f })
    }

    // Exercise undo and redo thoroughly
    repeat(15) { vm.undo() }
    repeat(10) { vm.redo() }
    assertTrue(vm.uiState.value.sceneData.objects.isNotEmpty())

    // Delete remaining created spheres cleanly
    for (id in created) {
      vm.deleteObject(id)
    }
    assertTrue(vm.uiState.value.sceneData.objects.isNotEmpty()) // default camera/light/cube remain
  }

  @Test
  fun objImporterHandlesLargeStreamingMeshNegativeIndicesMtlAndInvalidFaces() {
    val grid = 100 // 100x100 = 10,000 verts, 99x99x2 = 19,602 tris
    val sb = StringBuilder(grid * grid * 40)
    sb.appendLine("mtllib hero.mtl")
    sb.appendLine("o LargeTerrain")
    sb.appendLine("usemtl RockMat")
    for (z in 0 until grid) {
      for (x in 0 until grid) {
        sb.append("v ").append(x).append(" 0 ").append(z).append('\n')
        sb.append("vt ").append(x.toFloat() / grid).append(' ').append(z.toFloat() / grid).append('\n')
        sb.append("vn 0 1 0\n")
      }
    }
    for (z in 0 until grid - 1) {
      for (x in 0 until grid - 1) {
        val a = z * grid + x + 1
        val b = a + 1
        val c = a + grid + 1
        val d = a + grid
        sb.append("f ").append(a).append('/').append(a).append('/').append(a)
          .append(' ').append(b).append('/').append(b).append('/').append(b)
          .append(' ').append(c).append('/').append(c).append('/').append(c)
          .append(' ').append(d).append('/').append(d).append('/').append(d).append('\n')
      }
    }
    // Add an invalid out-of-range face that must be skipped with a warning
    sb.appendLine("f 1 2 9999999")
    val objBytes = sb.toString().toByteArray(Charsets.UTF_8)
    val mtlBytes = "newmtl RockMat\nKd 0.4 0.5 0.6\nPr 0.7\nPm 0.1\n".toByteArray(Charsets.UTF_8)

    val scene = ObjImporter.parseStream(
      stream = ByteArrayInputStream(objBytes),
      options = ImportOptions(),
      externalResourceResolver = { name -> if (name == "hero.mtl") mtlBytes else null },
    )
    assertEquals(1, scene.meshes.size)
    assertEquals(grid * grid, scene.meshes[0].positions.size / 3)
    assertEquals((grid - 1) * (grid - 1) * 2, scene.meshes[0].indices.size / 3)
    assertTrue("Expected MTL material to be loaded", "RockMat" in scene.materials)
    assertTrue("Expected warning for out-of-range face", scene.warnings.any { it.contains("out-of-range") })

    // Verify negative indices resolve accurately
    val negObj = """
      v 0 0 0
      v 1 0 0
      v 0 1 0
      mtllib missing.mtl
      f -3 -2 -1
    """.trimIndent().toByteArray(Charsets.UTF_8)
    val negScene = ObjImporter.parse(negObj, ImportOptions())
    assertEquals(1, negScene.meshes.size)
    assertEquals(3, negScene.meshes[0].indices.size)
    assertTrue("Expected warning for missing MTL", negScene.warnings.any { it.contains("missing.mtl") })
  }

  @Test
  fun objImporterSupportsCancellationAndEnforcesTriangleCap() {
    val lines = buildString {
      for (i in 0 until 1500) append("v ").append(i).append(" 0 0\n")
      for (i in 1..1498) append("f ").append(i).append(' ').append(i + 1).append(' ').append(i + 2).append('\n')
    }.toByteArray(Charsets.UTF_8)

    val calls = AtomicInteger(0)
    try {
      ObjImporter.parse(lines, ImportOptions(), isCancelled = { calls.incrementAndGet() >= 2 })
      fail("Expected CancellationException")
    } catch (_: CancellationException) {
      // expected
    }

    val capped = ObjImporter.parse(lines, ImportOptions(maxTotalTriangles = 50))
    assertEquals(50, capped.meshes.first().indices.size / 3)
    assertTrue(capped.warnings.any { it.contains("safety cap") })
  }

  @Test
  fun stlPlyAndOffHandleMalformedAndUnknownTypesSafely() {
    // ASCII STL with NaN vertex
    val badStl = """
      solid test
        facet normal NaN Infinity 0
          outer loop
            vertex 0 0 0
            vertex 1 NaN 0
            vertex 0 1 0
          endloop
        endfacet
      endsolid test
    """.trimIndent().toByteArray(Charsets.UTF_8)
    val stlScene = StlImporter.parse(badStl, ImportOptions())
    assertEquals(1, stlScene.meshes.size)
    assertTrue(stlScene.meshes[0].positions.all { it.isFinite() })
    assertTrue(stlScene.meshes[0].normals!!.all { it.isFinite() })

    // Binary STL with 0 max triangles budget
    val binStl = ByteBuffer.allocate(84 + 50).order(ByteOrder.LITTLE_ENDIAN).apply {
      position(80)
      putInt(1)
    }.array()
    val emptyBudgetStl = StlImporter.parse(binStl, ImportOptions(maxTotalTriangles = 0))
    assertTrue(emptyBudgetStl.meshes.isEmpty())

    // Binary PLY with unknown property type must not loop/crash
    val badPly = (
      "ply\n" +
        "format binary_little_endian 1.0\n" +
        "element vertex 3\n" +
        "property float x\n" +
        "property bogus_type foo\n" +
        "element face 1\n" +
        "property list uchar int vertex_indices\n" +
        "end_header\n" +
        "\u0000\u0000\u0000\u0000"
      ).toByteArray(Charsets.US_ASCII)
    val plyScene = PlyImporter.parse(badPly, ImportOptions())
    assertTrue(plyScene.meshes.isEmpty()) // no crash, no corrupt mesh

    // OFF with comment lines, blank lines, and invalid face index
    val offBytes = """
      OFF
      # comment
      3 2 0
      0 0 0
      1 0 0
      0 1 0
      3 0 1 2
      3 0 1 999
    """.trimIndent().toByteArray(Charsets.UTF_8)
    val offScene = OffImporter.parse(offBytes, ImportOptions())
    assertEquals(1, offScene.meshes.size)
    assertEquals(3, offScene.meshes[0].indices.size)
  }

  @Test
  fun importValidationEngineRejectsNonFiniteAndMisalignedDataAndCapsListParsing() {
    val opts = ImportOptions()
    val goodPos = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)
    val goodIdx = intArrayOf(0, 1, 2)
    assertTrue(ImportValidationEngine.validateMesh(goodPos, goodIdx, null, null, opts))
    assertFalse(ImportValidationEngine.validateMesh(floatArrayOf(Float.NaN, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f), goodIdx, null, null, opts))
    assertFalse(ImportValidationEngine.validateMesh(goodPos, intArrayOf(0, 1, 2, 0), null, null, opts))
    assertFalse(ImportValidationEngine.validateMesh(goodPos, goodIdx, floatArrayOf(0f, 1f, Float.POSITIVE_INFINITY, 0f, 1f, 0f, 0f, 1f, 0f), null, opts))
    assertFalse(ImportValidationEngine.validateMesh(goodPos, goodIdx, null, floatArrayOf(0f, 0f, Float.NaN, 0f, 0f, 1f), opts))

    val parsedFloats = ImportValidationEngine.parseFloatList("1.0 2.0 3.0 4.0 5.0 6.0", maxCount = 3)
    assertEquals(3, parsedFloats.size)
    assertEquals(3.0f, parsedFloats[2], 1e-5f)

    val parsedInts = ImportValidationEngine.parseIntList("10, 20, 30, 40", maxCount = 2)
    assertEquals(2, parsedInts.size)
    assertEquals(20, parsedInts[1])
  }

  @Test
  fun memoryPressureMonitorEnforcesConcurrencyGateAndBudgets() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    MemoryPressureMonitor.releaseHeavyImport()
    assertTrue(MemoryPressureMonitor.tryAcquireHeavyImport())
    assertTrue(MemoryPressureMonitor.isHeavyImportActive())
    assertFalse("Second concurrent heavy import must be rejected", MemoryPressureMonitor.tryAcquireHeavyImport())
    // Universal3DImporter must reject while gate is held
    val concurrentRes = Universal3DImporter.importFromUri(app, Uri.parse("content://invalid/test.glb"))
    assertTrue(concurrentRes is UniversalImportResult.Error)
    assertTrue((concurrentRes as UniversalImportResult.Error).message.contains("already running"))
    MemoryPressureMonitor.releaseHeavyImport()
    assertFalse(MemoryPressureMonitor.isHeavyImportActive())

    val normalSnap = MemoryPressureMonitor.snapshot(app)
    assertTrue(normalSnap.heapMaxMb > 0L)
    assertTrue(normalSnap.recommendedImportLimitBytes >= 8L * 1024L * 1024L)

    val observed = AtomicBoolean(false)
    val listener = MemoryPressureMonitor.Listener { critical -> observed.set(critical) }
    MemoryPressureMonitor.register(listener)
    MemoryPressureMonitor.dispatch(critical = true)
    assertTrue(observed.get())
    val pressuredLimit = MemoryPressureMonitor.effectiveImportLimitBytes(app, 64L * 1024L * 1024L)
    assertTrue(pressuredLimit <= normalSnap.recommendedImportLimitBytes)
    MemoryPressureMonitor.dispatch(critical = false)
    MemoryPressureMonitor.unregister(listener)
  }

  @Test
  fun corruptedGlbBytesFailGracefullyWithoutCrash() {
    val corruptGlb = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply {
      putInt(0x46546C67) // "glTF"
      putInt(2)          // version 2
      putInt(99999)      // truncated declared length
    }.array()
    val res = Universal3DImporter.importFromBytes(corruptGlb, "broken.glb")
    assertTrue(res is UniversalImportResult.Error)
    assertTrue((res as UniversalImportResult.Error).message.isNotBlank())
  }

  @Test
  @Suppress("DEPRECATION")
  fun mainActivityTrimMemoryTreatsUiHiddenAsNonCriticalAndModerateAsCritical() {
    val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    try {
      val activity = controller.get()
      activity.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
      assertFalse("UI_HIDDEN (20) must not be treated as critical", MemoryPressureMonitor.isLastPressureCritical())

      activity.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
      assertFalse("BACKGROUND (40) must not be treated as critical", MemoryPressureMonitor.isLastPressureCritical())

      activity.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
      assertTrue("RUNNING_CRITICAL (15) must be critical", MemoryPressureMonitor.isLastPressureCritical())

      activity.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_MODERATE)
      assertTrue("MODERATE (60) must be critical", MemoryPressureMonitor.isLastPressureCritical())

      MemoryPressureMonitor.dispatch(critical = false)
    } finally {
      controller.pause().stop().destroy()
    }
  }

  @Test
  fun recoveryManagerReadsMetadataSafelyForLargeSnapshotsAndDetectsTampering() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val scene = PrimitiveGeometry.createDefaultScene()
    val bundle = SceneProjectBundle(
      projectName = "StabilityStress",
      activeSceneId = "main",
      scenes = listOf(StudioSceneSlot(id = "main", name = "Main", sceneData = scene)),
    )
    val saved = ProjectRecoveryManager.saveProjectWithBackup(app, bundle, createVersion = true)
    assertTrue(saved.isSuccess)
    val savedFile = saved.getOrThrow()

    // Write a synthetic >2 MB v2 snapshot header to exercise the prefix metadata reader
    val versionsDir = File(app.filesDir, "project_versions").apply { mkdirs() }
    val bigVer = File(versionsDir, "big_prefix_test.ver.json")
    val header = """{"format":"polyforge_project_v2","projectName":"BigScene","savedAt":123456789,"isAutoSave":false,"objectCount":42,"triangleCount":99999,"sha256":"abcdef1234567890","payload":""""
    val pad = ByteArray(2 * 1024 * 1024 + 1024) { 'a'.code.toByte() }
    bigVer.outputStream().use { out ->
      out.write(header.toByteArray(Charsets.UTF_8))
      out.write(pad)
      out.write("\"}".toByteArray(Charsets.UTF_8))
    }

    try {
      val versions = ProjectRecoveryManager.listVersions(app)
      val bigMeta = versions.firstOrNull { it.fileName == bigVer.name }
      assertNotNull("Expected large snapshot metadata to be parsed from header prefix", bigMeta)
      assertEquals("BigScene", bigMeta!!.projectName)
      assertEquals(42, bigMeta.objectCount)
      assertEquals(99999, bigMeta.triangleCount)
      assertEquals("abcdef12", bigMeta.sha256Short)

      // Verify tamper detection on valid saved project
      val validJson = savedFile.readText(Charsets.UTF_8)
      assertTrue(ProjectRecoveryManager.validateIntegrity(validJson).valid)
      val tampered = validJson.replace("\"StabilityStress\"", "\"Tampered\"").replace("Cube", "Hack")
      assertFalse(ProjectRecoveryManager.validateIntegrity(tampered).valid)
    } finally {
      bigVer.delete()
      savedFile.delete()
    }
  }
}

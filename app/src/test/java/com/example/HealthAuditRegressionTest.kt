package com.example

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ai3d.Ai3DConfigState
import com.example.engine.ai3d.Ai3DGeneratorEngine
import com.example.engine.ai3d.Ai3DProvider
import com.example.engine.aiconnect.AiConnectVault
import com.example.engine.diagnostics.MemoryPressureMonitor
import com.example.engine.math.Vec3
import com.example.engine.render.GalleryMediaSaver
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SelectionMode
import com.example.engine.scene.Transform
import com.example.engine.universal.exporters.ObjExporter
import com.example.engine.universal.exporters.PlyExporter
import com.example.engine.universal.exporters.X3dExporter
import com.example.ui.viewmodel.StudioViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HealthAuditRegressionTest {

  @Test
  fun repeatedUvSphereAndCircularPrimitiveStressAndHistoryCap() {
    val vm = StudioViewModel()
    val kinds = listOf(
      PrimitiveKind.SPHERE,
      PrimitiveKind.CYLINDER,
      PrimitiveKind.CONE,
      PrimitiveKind.TORUS,
    )
    repeat(25) { idx ->
      val kind = kinds[idx % kinds.size]
      vm.addPrimitive(kind)
      val id = vm.uiState.value.selectedObjectId
      assertNotNull("Expected object id after adding $kind #$idx", id)
      vm.setSelectionMode(SelectionMode.EDGE)
      vm.setSelectionMode(SelectionMode.VERTEX)
      vm.setSelectionMode(SelectionMode.FACE)
      vm.setSelectionMode(SelectionMode.OBJECT)
      val obj = vm.uiState.value.selectedObject!!
      vm.updateObjectTransform(id!!, obj.transform.copy(position = Vec3(idx * 0.25f, 0.6f, 0f)))
      vm.deleteObject(id)
    }

    // Undo history is capped at 20 snapshots instead of growing indefinitely
    var undoCount = 0
    while (vm.uiState.value.canUndo && undoCount < 100) {
      vm.undo()
      undoCount++
    }
    assertTrue("Expected bounded undo stack <= 20, got $undoCount", undoCount in 1..20)
  }

  @Test
  fun memoryPressureMonitorDispatchesAndUnregistersCleanly() {
    val calls = AtomicInteger(0)
    val criticalFlags = mutableListOf<Boolean>()
    val listener = MemoryPressureMonitor.Listener { critical ->
      calls.incrementAndGet()
      criticalFlags.add(critical)
    }
    MemoryPressureMonitor.register(listener)
    MemoryPressureMonitor.dispatch(critical = false)
    MemoryPressureMonitor.dispatch(critical = true)
    assertEquals(2, calls.get())
    assertEquals(listOf(false, true), criticalFlags)

    MemoryPressureMonitor.unregister(listener)
    MemoryPressureMonitor.dispatch(critical = true)
    assertEquals(2, calls.get())
  }

  @Test
  fun galleryMediaSaverSanitizesNamesAndRejectsInvalidInputs() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    assertEquals("my_render_01", GalleryMediaSaver.sanitizeBaseName("my render/01!"))
    assertEquals("polyforge", GalleryMediaSaver.sanitizeBaseName("///"))
    assertEquals("turntable.mp4", GalleryMediaSaver.ensureExtension("turntable.avi", "mp4"))
    assertEquals("turntable.mp4", GalleryMediaSaver.ensureExtension("turntable.mp4", "mp4"))
    assertEquals("render_pack.zip", GalleryMediaSaver.ensureExtension("render pack", "zip"))

    val recycled = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { recycle() }
    val imgRes = GalleryMediaSaver.savePngToGallery(app, recycled, "test")
    assertTrue("Recycled bitmap must be rejected", imgRes.isFailure)

    val missingVideo = File(app.cacheDir, "does_not_exist_12345.mp4")
    val vidRes = GalleryMediaSaver.saveVideoToGallery(app, missingVideo)
    assertTrue("Missing video must be rejected", vidRes.isFailure)

    val emptyVideo = File(app.cacheDir, "empty_video.mp4").apply { writeBytes(ByteArray(0)) }
    val emptyVidRes = GalleryMediaSaver.saveVideoToGallery(app, emptyVideo)
    emptyVideo.delete()
    assertTrue("0-byte video must be rejected", emptyVidRes.isFailure)
  }

  @Test
  fun ai3dConfigDistinguishesMissingInvalidOfflineAndProtectsSecrets() = runTest {
    val app = ApplicationProvider.getApplicationContext<Application>()
    Ai3DGeneratorEngine.clearConfig(app)

    val empty = Ai3DGeneratorEngine.loadConfig(app)
    assertEquals(Ai3DConfigState.NOT_CONFIGURED, empty.configState)
    assertFalse(empty.hasAnyProviderConfigured)

    val (probeEmptyState, _) = Ai3DGeneratorEngine.testConnection(app, empty)
    assertEquals(Ai3DConfigState.NOT_CONFIGURED, probeEmptyState)

    val badUrlCfg = Ai3DGeneratorEngine.evaluateConfig(
      preferredProvider = Ai3DProvider.CUSTOM_PROXY,
      backendProxyUrl = "http://insecure.example.com",
      hasStoredProxyToken = false,
      hasStoredMeshyKey = false,
      hasBuildConfigMeshyKey = false,
    )
    assertEquals(Ai3DConfigState.INVALID_URL, badUrlCfg.configState)
    val (probeBadUrlState, _) = Ai3DGeneratorEngine.testConnection(app, badUrlCfg)
    assertEquals(Ai3DConfigState.INVALID_URL, probeBadUrlState)

    val fakeSecret = "msy_test_secret_1234567890"
    val fakeToken = "proxy_tok_abcdef987654"
    val saved = Ai3DGeneratorEngine.saveConfig(
      context = app,
      preferredProvider = Ai3DProvider.CUSTOM_PROXY,
      proxyUrl = "https://3d-proxy.example.com",
      newProxyToken = fakeToken,
      newMeshyKey = fakeSecret,
    )
    assertEquals(Ai3DConfigState.CONFIGURED_UNTESTED, saved.configState)
    assertTrue(saved.hasAnyProviderConfigured)
    assertEquals("https://3d-proxy.example.com", saved.backendProxyUrl)

    // Verify raw secrets are NEVER persisted in plaintext config JSON
    val configFile = File(app.filesDir, "ai3d_service_config.json")
    assertTrue(configFile.exists())
    val rawJson = configFile.readText(Charsets.UTF_8)
    assertFalse("Raw proxy token must not appear in config JSON", rawJson.contains(fakeToken))
    assertFalse("Raw API key must not appear in config JSON", rawJson.contains(fakeSecret))

    // Verify redaction strips credentials from error strings
    val redacted = AiConnectVault.redactSecrets("Auth failed with Bearer $fakeToken and key $fakeSecret", listOf(fakeToken, fakeSecret))
    assertFalse(redacted.contains(fakeToken))
    assertFalse(redacted.contains(fakeSecret))

    // Verify offline check returns OFFLINE rather than NOT_CONFIGURED in Robolectric (no validated network)
    val (probeOfflineState, offlineMsg) = Ai3DGeneratorEngine.testConnection(app, saved)
    assertEquals(Ai3DConfigState.OFFLINE, probeOfflineState)
    assertTrue(offlineMsg.contains("internet", ignoreCase = true))

    val cleared = Ai3DGeneratorEngine.clearConfig(app)
    assertEquals(Ai3DConfigState.NOT_CONFIGURED, cleared.configState)
    assertFalse(cleared.hasStoredProxyToken)
    assertFalse(cleared.hasStoredMeshyKey)
  }

  @Test
  fun exportersHandleMeshesWithoutUvsSafely() {
    val sphereNoUv = PrimitiveGeometry.createSphere(0.6f, 8, 12).copy(uvs = null)
    val scene = SceneData(
      objects = listOf(
        SceneObject(
          id = "obj_nouv",
          name = "SphereNoUv",
          type = ObjectType.MESH,
          transform = Transform(),
          primitives = listOf(sphereNoUv),
        )
      )
    )
    val opts = com.example.engine.universal.ExportOptions()
    val objOut = ObjExporter.export(scene, "sphere_nouv", opts)
    val plyOut = PlyExporter.export(scene, "sphere_nouv", opts)
    val x3dOut = X3dExporter.export(scene, "sphere_nouv", opts)
    assertTrue(objOut is com.example.engine.universal.UniversalExportResult.Success)
    assertTrue(plyOut is com.example.engine.universal.UniversalExportResult.Success)
    assertTrue(x3dOut is com.example.engine.universal.UniversalExportResult.Success)
  }

  @Test
  fun emptyAndCorruptedMeshPrimitiveHandledSafelyByExporters() {
    val emptyPrim = MeshPrimitive(
      id = "empty_prim",
      positions = FloatArray(0),
      normals = FloatArray(0),
      uvs = null,
      indices = IntArray(0),
    )
    val scene = SceneData(
      objects = listOf(
        SceneObject(id = "o_empty", name = "Empty", type = ObjectType.MESH, primitives = listOf(emptyPrim))
      )
    )
    val opts = com.example.engine.universal.ExportOptions()
    // Should not throw NPE/OOB
    assertNotNull(ObjExporter.export(scene, "empty_mesh", opts))
    assertNotNull(PlyExporter.export(scene, "empty_mesh", opts))
    assertNotNull(X3dExporter.export(scene, "empty_mesh", opts))
  }
}

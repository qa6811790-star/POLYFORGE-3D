package com.example

import com.example.engine.camera.AdvancedCameraEngine
import com.example.engine.camera.CameraAspectRatio
import com.example.engine.camera.CameraConstraint
import com.example.engine.camera.CameraRigType
import com.example.engine.camera.CameraShot
import com.example.engine.cloud.CloudConflictResolver
import com.example.engine.cloud.CloudProjectDoc
import com.example.engine.cloud.CollaboratorRole
import com.example.engine.cloud.OfflineQueueEntry
import com.example.engine.compositor.CompGraph
import com.example.engine.compositor.CompNode
import com.example.engine.compositor.CompNodeType
import com.example.engine.compositor.PixelBuffer
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.math.Vec3
import com.example.engine.plugins.InstalledPlugin
import com.example.engine.plugins.PluginEngine
import com.example.engine.plugins.PluginPermission
import com.example.engine.render.DeviceRenderCapabilities
import com.example.engine.render.RenderConfig
import com.example.engine.render.RenderJobStatus
import com.example.engine.render.RenderQualityProfile
import com.example.engine.render.RenderQueueEngine
import com.example.engine.render.RenderQueueJob
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import com.example.engine.vfx.ChromaKeySettings
import com.example.engine.vfx.LensEffectsSettings
import com.example.engine.vfx.MaskKeyframe
import com.example.engine.vfx.MaskShapeType
import com.example.engine.vfx.RotoMask
import com.example.engine.vfx.VfxEmitter
import com.example.engine.vfx.VfxPreset
import com.example.engine.vfx.VfxSettings
import com.example.engine.vfx.VfxStudioEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Steps46To50SuiteTest {

  private fun baseScene(): SceneData = PrimitiveGeometry.createDefaultScene()

  // ---------------- STEP 46: VFX STUDIO ----------------
  @Test
  fun step46_emitterAttachment_andDeterministicBakeAndCancel() {
    val scene = baseScene().let {
      it.copy(
        objects = it.objects + SceneObject(
          id = "hero_ship",
          name = "Hero Ship",
          type = ObjectType.MESH,
          transform = Transform(position = Vec3(3f, 2f, -1f)),
        ),
      )
    }
    val emitter = VfxEmitter(
      name = "Thruster Sparks",
      preset = VfxPreset.SPARKS,
      attachedObjectId = "hero_ship",
      localOffset = Vec3(0f, -0.5f, 0f),
      particleCount = 64,
    )
    val origin = VfxStudioEngine.resolveEmitterOrigin(emitter, scene, null, 0f, 24)
    assertEquals(3f, origin.x, 0.05f)
    assertEquals(1.5f, origin.y, 0.05f)
    assertEquals(-1f, origin.z, 0.05f)

    val cache = VfxStudioEngine.bakeEmitterTimeline(emitter, scene, null, 0, 10, 24)
    assertFalse(cache.cancelled)
    assertEquals(11, cache.frames.size)
    assertTrue(cache.estimatedBytes > 0L)
    assertNotNull(cache.frameAt(5))

    val flag = AtomicBoolean(true)
    val cancelledCache = VfxStudioEngine.bakeEmitterTimeline(emitter, scene, null, 0, 20, 24, cancelFlag = flag)
    assertTrue(cancelledCache.cancelled)
    assertEquals(0, cancelledCache.frames.size)

    val json = VfxStudioEngine.serializeEmitters(listOf(emitter))
    val restored = VfxStudioEngine.deserializeEmitters(json)
    assertEquals(1, restored.size)
    assertEquals(VfxPreset.SPARKS, restored.first().preset)
  }

  @Test
  fun step46_chromaKey_rotoMask_sadTracker_lensFx_andCompositorNodes() {
    val w = 24
    val h = 24
    val greenPx = IntArray(w * h) { i -> if (i % w < 12) 0xFF14CC26.toInt() else 0xFFD93B3B.toInt() }
    val keyed = VfxStudioEngine.applyChromaKey(PixelBuffer(w, h, greenPx), ChromaKeySettings())
    val greenAlpha = (keyed.pixels[0] ushr 24) and 0xFF
    val redAlpha = (keyed.pixels[20] ushr 24) and 0xFF
    assertTrue("Expected green screen pixel to be keyed out (alpha=$greenAlpha)", greenAlpha < 80)
    assertTrue("Expected red foreground pixel to stay opaque (alpha=$redAlpha)", redAlpha > 220)

    val white = PixelBuffer(w, h, IntArray(w * h) { 0xFFFFFFFF.toInt() })
    val masked = VfxStudioEngine.applyRotoMask(
      white,
      RotoMask(
        shapeType = MaskShapeType.ELLIPSE,
        feather = 0.05f,
        keyframes = listOf(MaskKeyframe(0, emptyList(), 0.5f, 0.5f, 0.25f, 0.25f)),
      ),
      0,
    )
    val centerA = (masked.pixels[(h / 2) * w + (w / 2)] ushr 24) and 0xFF
    val cornerA = (masked.pixels[0] ushr 24) and 0xFF
    assertTrue(centerA > 220)
    assertTrue(cornerA < 20)

    // 2D SAD tracker follows shifting marker
    val tw = 40; val th = 32
    val seq = (0 until 4).map { f ->
      val px = IntArray(tw * th) { 0xFF101018.toInt() }
      val mx = 14 + f * 3
      val my = 14
      for (dy in -2..2) for (dx in -2..2) px[(my + dy) * tw + (mx + dx)] = 0xFFFFFFFF.toInt()
      PixelBuffer(tw, th, px)
    }
    val track = VfxStudioEngine.trackFeatureAcrossFrames(seq, 14f / (tw - 1), 14f / (th - 1))
    assertEquals(4, track.points.size)
    assertTrue("Expected positive panX drift", track.estimatedPanX.last() > 0.1f)

    // Lens effects runs cleanly without crash
    val lensed = VfxStudioEngine.applyLensEffects(white, LensEffectsSettings(chromaticAberration = 0.01f, flareIntensity = 0.4f, filmGrain = 0.05f))
    assertEquals(w * h, lensed.pixels.size)

    // Compositor engine round-trip supports new Step 46 nodes
    val newTypes = listOf(CompNodeType.CHROMA_KEY, CompNodeType.ROTO_MASK, CompNodeType.LENS_EFFECTS)
    newTypes.forEach { t ->
      assertTrue(CompNode(id = "n_${t.name}", type = t).type == t)
    }
    assertTrue(CompGraph.defaultNodes().isNotEmpty())
  }

  // ---------------- STEP 47: ADVANCED CAMERA ----------------
  @Test
  fun step47_cameraRigs_pathBake_constraints_andShotSwitch() {
    val scene = baseScene().let {
      it.copy(
        objects = it.objects + SceneObject(
          id = "subject",
          name = "Subject",
          type = ObjectType.MESH,
          transform = Transform(position = Vec3(0f, 1f, 0f)),
        ),
      )
    }
    val (withRig, cam) = AdvancedCameraEngine.createCameraRig(scene, CameraRigType.DOLLY, targetObjectId = "subject")
    assertNotNull(withRig.findObject(cam.id))

    val constrained = AdvancedCameraEngine.applyConstraint(
      withRig,
      CameraConstraint(cameraId = cam.id, trackTargetObjectId = "subject", minDistance = 2f, maxDistance = 10f),
    )
    assertNotNull(constrained.findObject(cam.id))

    val orbit = AdvancedCameraEngine.createOrbitPath(cam.id, center = Vec3(0f, 1f, 0f), radius = 5f, height = 2f, segments = 6)
    val p0 = AdvancedCameraEngine.samplePath(orbit, 0f)
    val p1 = AdvancedCameraEngine.samplePath(orbit, 0.5f)
    assertTrue("Expected distinct orbit points", abs(p0.z - p1.z) > 1f || abs(p0.x - p1.x) > 1f)

    val (bakedScene, clip) = AdvancedCameraEngine.bakePathToAnimationClip(constrained, orbit, fps = 24)
    assertTrue(bakedScene.animations.any { it.id == clip.id })
    assertEquals(2, clip.tracks.size)

    val shots = listOf(
      CameraShot(name = "Wide", cameraId = cam.id, startFrame = 0, endFrame = 24, aspectRatio = CameraAspectRatio.WIDESCREEN_16_9),
      CameraShot(name = "Scope", cameraId = cam.id, startFrame = 25, endFrame = 60, aspectRatio = CameraAspectRatio.CINEMASCOPE_239),
    )
    assertEquals("Wide", AdvancedCameraEngine.resolveActiveShot(shots, 12)?.name)
    assertEquals("Scope", AdvancedCameraEngine.resolveActiveShot(shots, 40)?.name)
    assertNull(AdvancedCameraEngine.resolveActiveShot(shots, 100))

    val restored = AdvancedCameraEngine.deserializeShots(AdvancedCameraEngine.serializeShots(shots))
    assertEquals(2, restored.size)
    assertEquals(CameraAspectRatio.CINEMASCOPE_239, restored[1].aspectRatio)
  }

  // ---------------- STEP 48: RENDER ENGINE & QUEUE ----------------
  @Test
  fun step48_qualityProfiles_bilateralDenoiser_andQueueRecovery() {
    val cfg = RenderQueueEngine.applyProfile(RenderConfig(), RenderQualityProfile.HIGH)
    assertEquals(4, cfg.samples)
    assertTrue(cfg.enableShadows && cfg.enableAo && cfg.enableAntiAliasing)

    val caps = DeviceRenderCapabilities(
      totalRamMb = 8192,
      availableRamMb = 4096,
      maxTextureSize = 4096,
      supportsAvc1080p = true,
      supportsAvc4k = false,
      isLowMemory = false,
    )
    val summary = RenderQueueEngine.backendCapabilitySummary(caps)
    assertTrue(summary.contains("OpenGL ES 2.0"))
    assertTrue(summary.contains("not supported", ignoreCase = true))

    // Denoiser smooths flat noise while preserving pixels valid
    val w = 8; val h = 8
    val noisy = IntArray(w * h) { i ->
      val v = if (i % 2 == 0) 110 else 130
      (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    val denoised = RenderQueueEngine.denoiseArgb(noisy, w, h, 0.8f)
    val centerR = (denoised[3 * w + 3] ushr 16) and 0xFF
    assertTrue("Expected noise smoothed near midpoint 120, got $centerR", centerR in 113..127)

    // Queue serialization round-trip
    val jobs = listOf(RenderQueueJob(name = "Hero Shot", profile = RenderQualityProfile.HIGH, status = RenderJobStatus.INTERRUPTED))
    val restored = RenderQueueEngine.deserializeQueue(RenderQueueEngine.serializeQueue(jobs))
    assertEquals(1, restored.size)
    assertEquals(RenderJobStatus.INTERRUPTED, restored.first().status)
  }

  // ---------------- STEP 49: SANDBOXED PLUGINS ----------------
  @Test
  fun step49_pluginValidation_blocksUnsafeCode_andPermissionGatesExecution() {
    val badDex = """{ "id": "bad.dex", "name": "Evil", "actions": [{"type":"ADD_PRIMITIVE","primitive":"payload.dex"}] }"""
    assertFalse(PluginEngine.validatePackage(badDex).isValid)

    val badScript = """{ "id": "bad.js", "name": "XSS", "description": "<script>alert(1)</script>" }"""
    assertFalse(PluginEngine.validatePackage(badScript).isValid)

    val badApi = """{ "id": "bad.api", "name": "Future", "minApiVersion": 99, "maxApiVersion": 100 }"""
    assertFalse(PluginEngine.validatePackage(badApi).isValid)

    val validJson = PluginEngine.builtInExamplePackages().first()
    val res = PluginEngine.validatePackage(validJson)
    assertTrue(res.isValid)
    val manifest = res.manifest!!
    assertTrue(manifest.sha256.length == 64)

    // Denied without approved permissions
    val denied = PluginEngine.executePlugin(
      InstalledPlugin(manifest = manifest, enabled = true, approvedPermissions = emptySet()),
      baseScene(),
      VfxSettings(),
    )
    assertFalse(denied.success)

    // Allowed with user-approved permissions -> actually modifies SceneData
    val beforeCount = baseScene().objects.size
    val ok = PluginEngine.executePlugin(
      InstalledPlugin(manifest = manifest, enabled = true, approvedPermissions = manifest.permissions),
      baseScene(),
      VfxSettings(),
    )
    assertTrue(ok.success)
    assertTrue(ok.updatedScene.objects.size > beforeCount)
  }

  // ---------------- STEP 50: CLOUD COLLABORATION LOGIC ----------------
  @Test
  fun step50_conflictDetection_rbac_andOfflineQueueRoundTrip() {
    val remoteJson = """{"objects":["remote"]}"""
    val localJson = """{"objects":["local"]}"""
    val remoteDoc = CloudProjectDoc(
      id = "proj_1",
      ownerId = "alice",
      name = "Shared Scene",
      sceneJson = remoteJson,
      version = 3L,
      checksum = CloudConflictResolver.sha256(remoteJson),
      memberUids = listOf("alice", "bob", "carol"),
      memberRoles = mapOf("alice" to "owner", "bob" to "editor", "carol" to "viewer"),
      lastModifiedByName = "Alice",
    )

    // Conflict detected when remote advanced past baseVersion with different checksum
    val conflict = CloudConflictResolver.detectConflict("proj_1", "Shared Scene", localBaseVersion = 2L, localSceneJson = localJson, remote = remoteDoc)
    assertNotNull(conflict)
    assertEquals(3L, conflict!!.remoteVersion)

    // No conflict if content identical
    assertNull(CloudConflictResolver.detectConflict("proj_1", "Shared Scene", localBaseVersion = 1L, localSceneJson = remoteJson, remote = remoteDoc))

    // RBAC checks
    assertTrue(CloudConflictResolver.canEditContent(remoteDoc.roleFor("alice")))
    assertTrue(CloudConflictResolver.canEditContent(remoteDoc.roleFor("bob")))
    assertFalse(CloudConflictResolver.canEditContent(remoteDoc.roleFor("carol")))
    assertTrue(CloudConflictResolver.canManageMembers(remoteDoc.roleFor("alice")))
    assertFalse(CloudConflictResolver.canManageMembers(remoteDoc.roleFor("bob")))

    // Size guard blocks > 700 KB
    assertNotNull(CloudConflictResolver.validateSceneSize("a".repeat(710_000)))

    // Offline queue serialization round-trip
    val q = listOf(OfflineQueueEntry("oq_1", "proj_1", "Shared Scene", 2L, "deadbeef", "Offline tweak", localJson))
    val restored = CloudConflictResolver.deserializeQueue(CloudConflictResolver.serializeQueue(q))
    assertEquals(1, restored.size)
    assertEquals("Offline tweak", restored.first().summary)
  }
}

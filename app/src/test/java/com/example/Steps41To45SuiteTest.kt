package com.example

import com.example.engine.charanim.CharacterAnimationEngine
import com.example.engine.charanim.LocomotionAction
import com.example.engine.cloth.ClothPinMode
import com.example.engine.cloth.ClothQuality
import com.example.engine.cloth.ClothSimSettings
import com.example.engine.cloth.ClothSimulationEngine
import com.example.engine.cloth.FabricPreset
import com.example.engine.cloth.GarmentType
import com.example.engine.facial.FacialAnimationEngine
import com.example.engine.facial.FacialExpressionPreset
import com.example.engine.fluid.FluidEmitterKind
import com.example.engine.fluid.FluidQuality
import com.example.engine.fluid.FluidSimMode
import com.example.engine.fluid.FluidSimSettings
import com.example.engine.fluid.FluidSimulationEngine
import com.example.engine.hair.HairBrushTool
import com.example.engine.hair.HairLod
import com.example.engine.hair.HairSettings
import com.example.engine.hair.HairSystemEngine
import com.example.engine.hair.HairZone
import com.example.engine.math.Vec3
import com.example.engine.rig.RiggingEngine
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneEvaluator
import com.example.engine.scene.SceneManager
import com.example.engine.scene.SceneObject
import com.example.engine.scene.Transform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Steps41To45SuiteTest {

  private fun assertValidMesh(label: String, prim: MeshPrimitive) {
    assertTrue("$label must have vertices", prim.vertexCount > 0)
    assertTrue("$label must have triangles", prim.triangleCount > 0)
    for (v in prim.positions) assertTrue("$label position must be finite", v.isFinite())
    for (n in prim.normals) assertTrue("$label normal must be finite", n.isFinite())
    for (i in prim.indices) assertTrue("$label index $i out of bounds (${prim.vertexCount})", i in 0 until prim.vertexCount)
  }

  // ==================== STEP 41: FACIAL ANIMATION ====================

  @Test
  fun step41_facialAnimation_shapeKeysExpressionsLipSyncHeadBoneAndJson() {
    val head = FacialAnimationEngine.createCharacterHeadObject("mat_skin")
    assertValidMesh("head_mesh", head.primitives.first())

    val rig = FacialAnimationEngine.buildFacialRig(head)
    assertNotNull(rig)
    assertEquals(16, rig!!.shapeKeys.size)

    // Every non-neutral preset must physically deform vertices
    for (preset in FacialExpressionPreset.entries) {
      if (preset == FacialExpressionPreset.NEUTRAL) continue
      val (moved, maxDisp) = FacialAnimationEngine.verifyDeformation(rig, head.primitives.first(), preset)
      assertTrue("${preset.label} must move vertices (got $moved)", moved > 0)
      assertTrue("${preset.label} max displacement must be > 0.005 (got $maxDisp)", maxDisp > 0.005f)
    }

    // Lip sync text -> phoneme keyframes + smooth sampling
    val kfs = FacialAnimationEngine.generateLipSyncKeyframes("Hello World")
    assertTrue("Lip sync should emit multiple phoneme keyframes", kfs.size >= 6)
    val clip = rig.clip.copy(durationSec = kfs.last().timeSec, keyframes = kfs)
    val nonRestKf = kfs.first { it.phoneme != com.example.engine.facial.PhonemeViseme.REST }
    val midSample = FacialAnimationEngine.sampleFacialClip(clip, nonRestKf.timeSec)
    assertTrue("Active phoneme sample should contain mouth shape weights", midSample.isNotEmpty())

    // Upsert keyframe & head-bone attachment
    val withKf = FacialAnimationEngine.upsertKeyframe(clip, 0.5f, FacialExpressionPreset.SMILE.weights)
    assertTrue(withKf.keyframes.any { abs(it.timeSec - 0.5f) < 0.02f })
    val (bones, skin) = RiggingEngine.createHumanArmature()
    val headBoneId = bones.first { it.name == "Head" }.id
    val attached = FacialAnimationEngine.attachToHeadBone(SceneData(objects = bones + head, skins = mapOf(skin.id to skin)), head.id, headBoneId)
    assertEquals(headBoneId, attached.findObject(head.id)!!.parentId)

    // JSON round-trip
    val savedRig = rig.copy(headBoneId = headBoneId, currentWeights = FacialExpressionPreset.SMILE.weights, clip = withKf)
    val json = FacialAnimationEngine.serializeRigToJson(savedRig)
    val restored = FacialAnimationEngine.deserializeFacialStateFromJson(json, rig)
    assertNotNull(restored)
    assertEquals(headBoneId, restored!!.headBoneId)
    assertEquals(0.9f, restored.currentWeights["mouth_smile"] ?: 0f, 1e-3f)
    assertEquals(withKf.keyframes.size, restored.clip.keyframes.size)
  }

  // ==================== STEP 42: HAIR SYSTEM ====================

  @Test
  fun step42_hairSystem_zonesLodBrushesPhysicsMeshAndJson() {
    val head = FacialAnimationEngine.createCharacterHeadObject("mat_skin")

    // All 4 anatomical zones generate real 3D strand meshes
    for (zone in HairZone.entries) {
      val sys = HairSystemEngine.generateHairSystem(head, HairSettings(zone = zone, lod = HairLod.LOW, density = 0.6f))
      assertNotNull("${zone.label} should generate HairSystemData", sys)
      assertTrue("${zone.label} should have strands", sys!!.strands.isNotEmpty())
      val mesh = HairSystemEngine.buildHairMesh(sys, "mat_hair")
      assertValidMesh("hair_${zone.name}", mesh)
    }

    // All 3 LOD levels produce increasing strand detail caps
    val lowSys = HairSystemEngine.generateHairSystem(head, HairSettings(lod = HairLod.LOW, density = 1f))!!
    val medSys = HairSystemEngine.generateHairSystem(head, HairSettings(lod = HairLod.MEDIUM, density = 1f))!!
    val highSys = HairSystemEngine.generateHairSystem(head, HairSettings(lod = HairLod.HIGH, density = 1f))!!
    assertTrue(lowSys.strands.size < medSys.strands.size && medSys.strands.size < highSys.strands.size)

    // Grooming brushes edit actual strand control points
    val cut = HairSystemEngine.applyBrush(medSys, HairBrushTool.CUT, Vec3(1f, 0f, 0f), 0.8f)
    assertTrue("Cut brush should reduce segment points", cut.strands.first().points.size < medSys.strands.first().points.size)
    val combed = HairSystemEngine.applyBrush(medSys, HairBrushTool.COMB, Vec3(1f, 0f, 0f), 0.9f)
    assertTrue("Comb brush must move free tip", (combed.strands.first().points.last() - medSys.strands.first().points.last()).length() > 0.005f)
    assertNotNull(HairSystemEngine.applyBrush(medSys, HairBrushTool.SMOOTH, Vec3.ZERO, 0.5f))
    assertNotNull(HairSystemEngine.applyBrush(medSys, HairBrushTool.CURL, Vec3.ZERO, 0.5f))
    assertNotNull(HairSystemEngine.applyBrush(medSys, HairBrushTool.LENGTHEN, Vec3.ZERO, 0.5f))

    // Physics keeps root pinned while moving tip under wind + gravity
    val rootBefore = medSys.strands.first().points.first()
    val tipBefore = medSys.strands.first().points.last()
    var sim = medSys.copy(settings = medSys.settings.copy(windStrength = 6f, gravity = -9.8f))
    repeat(10) { i -> sim = HairSystemEngine.stepHairPhysics(sim, 0.025f, i * 0.025f) }
    assertTrue("Hair root must stay pinned", (sim.strands.first().points.first() - rootBefore).length() < 1e-4f)
    assertTrue("Hair tip must respond to wind/gravity", (sim.strands.first().points.last() - tipBefore).length() > 0.005f)

    // JSON round-trip
    val json = HairSystemEngine.serializeToJson(medSys)
    val restored = HairSystemEngine.deserializeFromJson(json)
    assertNotNull(restored)
    assertEquals(medSys.strands.size, restored!!.strands.size)
    assertEquals(medSys.settings.zone, restored.settings.zone)
  }

  // ==================== STEP 43: CHARACTER ANIMATION ====================

  @Test
  fun step43_characterAnimation_locomotionRootMotionBlendMotionPathRetargetAndPose() {
    val (bones, skin) = RiggingEngine.createHumanArmature("HeroRig")
    val scene = SceneData(objects = bones, skins = mapOf(skin.id to skin))

    val idle = CharacterAnimationEngine.generateLocomotionClip(scene, skin, LocomotionAction.IDLE, false)
    val walk = CharacterAnimationEngine.generateLocomotionClip(scene, skin, LocomotionAction.WALK, true)
    val run = CharacterAnimationEngine.generateLocomotionClip(scene, skin, LocomotionAction.RUN, true)
    val jump = CharacterAnimationEngine.generateLocomotionClip(scene, skin, LocomotionAction.JUMP, true)
    assertTrue(idle.tracks.isNotEmpty() && walk.tracks.size >= 10 && run.tracks.size >= 10 && jump.tracks.size >= 6)

    // Root motion forward travel vs in-place strip
    val pelvisId = bones.first { it.name == "Pelvis" }.id
    val walkPath = CharacterAnimationEngine.sampleMotionPath(scene, walk, pelvisId, 16)
    assertEquals(17, walkPath.size)
    assertTrue("Walk with root motion must advance along +Z", walkPath.last().z > walkPath.first().z + 0.5f)
    val inPlace = CharacterAnimationEngine.stripRootMotion(walk, scene, skin)
    val inPlacePath = CharacterAnimationEngine.sampleMotionPath(scene, inPlace, pelvisId, 16)
    assertEquals(inPlacePath.first().z, inPlacePath.last().z, 1e-3f)

    // Blend walk & run
    val blended = CharacterAnimationEngine.bakeBlendedClip(scene, skin, walk, run, 0.5f, samples = 12)
    assertTrue(blended.tracks.isNotEmpty())
    val eval = SceneEvaluator.evaluateAtTime(scene, blended, 0.2f)
    assertNotNull(eval.findObject(pelvisId))

    // Retarget onto second compatible rig
    val (bones2, skin2) = RiggingEngine.createHumanArmature("TargetRig")
    val scene2 = SceneData(objects = bones2, skins = mapOf(skin2.id to skin2))
    val report = CharacterAnimationEngine.retargetClip(walk, scene, skin, scene2, skin2)
    assertTrue("Retarget should map humanoid bones", report.mappedBones >= 10)
    assertTrue(report.unmappedBones.isEmpty())

    // Copy & mirror paste pose
    val armL = bones.first { it.name == "UpperArm_L" }
    val armR = bones.first { it.name == "UpperArm_R" }
    val posed = scene.copy(
      objects = scene.objects.map {
        if (it.id == armL.id) it.copy(transform = it.transform.copy(rotationDeg = Vec3(10f, 20f, 45f))) else it
      }
    )
    val cb = CharacterAnimationEngine.copyCharacterPose(posed, skin)
    val mirrored = CharacterAnimationEngine.pasteCharacterPose(scene, skin, cb, mirror = true)
    assertEquals(-45f, mirrored.findObject(armR.id)!!.transform.rotationDeg.z, 1e-3f)
  }

  // ==================== STEP 44: CLOTH SIMULATION ====================

  @Test
  fun step44_clothSimulation_garmentsPresetsCollisionsPinningCacheCancelAndObj() {
    for (g in GarmentType.entries) {
      val obj = ClothSimulationEngine.createGarmentObject(g, ClothQuality.LOW, "mat_cloth")
      assertValidMesh("garment_${g.name}", obj.primitives.first())
    }
    assertEquals(6, FabricPreset.entries.size)

    // Flag pinned on left edge moves on free right edge under wind & gravity
    val flag = ClothSimulationEngine.createGarmentObject(GarmentType.FLAG, ClothQuality.LOW, "mat_flag", Vec3(0f, 1.5f, 0f))
    val collider = SceneObject(
      id = "obj_sphere_col",
      name = "BodySphere",
      type = ObjectType.MESH,
      transform = Transform(position = Vec3(0.4f, 1.3f, 0.05f)),
      primitives = listOf(PrimitiveGeometry.createSphere(0.45f, 8, 10)),
    )
    val scene = SceneData(objects = listOf(flag, collider))
    val settings = ClothSimSettings(
      garment = GarmentType.FLAG,
      preset = FabricPreset.SILK,
      pinMode = ClothPinMode.LEFT_EDGE,
      quality = ClothQuality.LOW,
      windStrength = 6.5f,
      enableSceneCollision = true,
    )
    val cache = ClothSimulationEngine.bakeClothTimeline(scene, flag.id, settings, frameCount = 16, fps = 24)
    assertNotNull(cache)
    assertEquals(16, cache!!.frames.size)
    assertFalse(cache.cancelled)
    val f0 = cache.frameAt(0)!!
    val fLast = cache.frameAt(15)!!
    var maxDisp = 0f
    var i = 0
    while (i + 2 < f0.positions.size) {
      val d = Vec3(fLast.positions[i] - f0.positions[i], fLast.positions[i + 1] - f0.positions[i + 1], fLast.positions[i + 2] - f0.positions[i + 2]).length()
      if (d > maxDisp) maxDisp = d
      i += 3
    }
    assertTrue("Cloth must physically deform under wind & gravity (maxDisp=$maxDisp)", maxDisp > 0.05f)

    // Cancellation stops bake cleanly
    val cancel = AtomicBoolean(true)
    val cancelledCache = ClothSimulationEngine.bakeClothTimeline(scene, flag.id, settings, frameCount = 20, cancelFlag = cancel)
    assertTrue(cancelledCache!!.cancelled)
    assertTrue(cancelledCache.frames.isEmpty())

    // Timeline application & OBJ export
    val updated = ClothSimulationEngine.applyFrameToScene(scene, cache, 10)
    assertValidMesh("cloth_applied", updated.findObject(flag.id)!!.primitives.first())
    val objStr = ClothSimulationEngine.exportFrameToObj(flag.primitives.first(), fLast)
    assertTrue(objStr.contains("v ") && objStr.contains("f "))
    assertTrue(ClothSimulationEngine.serializeSettingsToJson(settings).contains("SILK"))
  }

  // ==================== STEP 45: FLUID & SMOKE SIMULATION ====================

  @Test
  fun step45_fluidSimulation_allEmittersSmokeCollisionCancelAndObj() {
    val obstacle = SceneObject(
      id = "obj_rock",
      name = "Obstacle",
      type = ObjectType.MESH,
      transform = Transform(position = Vec3(0f, 0.4f, 0f)),
      primitives = listOf(PrimitiveGeometry.createSphere(0.35f, 8, 10)),
    )
    val scene = SceneData(objects = listOf(obstacle))

    for (emitter in FluidEmitterKind.entries) {
      val cache = FluidSimulationEngine.bakeSimulation(
        scene = scene,
        fluidObjectId = "obj_fluid",
        materialId = "mat_fluid",
        settings = FluidSimSettings(mode = FluidSimMode.LIQUID, emitter = emitter, quality = FluidQuality.LOW),
        frameCount = 6,
        fps = 20,
      )
      assertEquals(6, cache.frames.size)
      assertFalse(cache.cancelled)
      assertValidMesh("fluid_${emitter.name}", cache.frames.last().primitive)
    }

    // Smoke/Gas mode produces valid volumetric shell mesh
    val smokeCache = FluidSimulationEngine.bakeSimulation(
      scene = scene,
      fluidObjectId = "obj_smoke",
      materialId = "mat_smoke",
      settings = FluidSimSettings(mode = FluidSimMode.SMOKE, quality = FluidQuality.LOW, windStrength = 1.2f),
      frameCount = 8,
      fps = 20,
    )
    assertEquals(8, smokeCache.frames.size)
    assertValidMesh("smoke_last", smokeCache.frames.last().primitive)

    // OBJ export & cancellation
    val objStr = FluidSimulationEngine.exportFrameToObj(smokeCache.frames.last())
    assertTrue(objStr.contains("v ") && objStr.contains("f "))
    val cancelled = FluidSimulationEngine.bakeSimulation(
      scene, "obj_fluid", "mat_fluid", FluidSimSettings(quality = FluidQuality.LOW), frameCount = 10, cancelFlag = AtomicBoolean(true)
    )
    assertTrue(cancelled.cancelled)
    assertTrue(cancelled.frames.isEmpty())
  }

  // ==================== INTEGRATED STABILITY & SAVE/REOPEN ====================

  @Test
  fun integrated_steps41To45_coexistAndPersistThroughSceneManager() {
    val (bones, skin) = RiggingEngine.createHumanArmature("FullChar")
    val head = FacialAnimationEngine.createCharacterHeadObject("mat_skin")
    val facialRig = FacialAnimationEngine.buildFacialRig(head)!!
    val smileHead = head.copy(primitives = listOf(FacialAnimationEngine.evaluateMesh(head.primitives.first(), facialRig, FacialExpressionPreset.SMILE.weights)))
    val hairSys = HairSystemEngine.generateHairSystem(smileHead, HairSettings(lod = HairLod.LOW))!!
    val hairObj = HairSystemEngine.createHairSceneObject(hairSys, smileHead, "mat_hair")
    val shirt = ClothSimulationEngine.createGarmentObject(GarmentType.SHIRT, ClothQuality.LOW, "mat_shirt")
    val baseScene = SceneData(objects = bones + smileHead + hairObj + shirt, skins = mapOf(skin.id to skin))
    val walk = CharacterAnimationEngine.generateLocomotionClip(baseScene, skin, LocomotionAction.WALK, true)
    val fluidCache = FluidSimulationEngine.bakeSimulation(
      baseScene, "obj_splash", "mat_water", FluidSimSettings(mode = FluidSimMode.LIQUID, emitter = FluidEmitterKind.SPLASH_DROP, quality = FluidQuality.LOW), frameCount = 4
    )
    val withFluid = FluidSimulationEngine.applyFrameToScene(baseScene.copy(animations = listOf(walk)), fluidCache, 3, "mat_water")

    // Project save & reopen round-trip
    val json = SceneManager.serializeSceneData(withFluid)
    val reopened = SceneManager.deserializeSceneData(json)
    assertEquals(withFluid.objects.size, reopened.objects.size)
    assertEquals(withFluid.animations.size, reopened.animations.size)
    assertEquals(withFluid.skins.size, reopened.skins.size)
    assertValidMesh("reopened_hair", reopened.findObject(hairObj.id)!!.primitives.first())
    assertValidMesh("reopened_shirt", reopened.findObject(shirt.id)!!.primitives.first())
    assertValidMesh("reopened_fluid", reopened.findObject("obj_splash")!!.primitives.first())
  }
}

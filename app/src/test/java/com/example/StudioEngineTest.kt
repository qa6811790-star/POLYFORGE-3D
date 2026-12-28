package com.example

import com.example.engine.gltf.GltfImportResult
import com.example.engine.gltf.GltfLoader
import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Quat
import com.example.engine.math.Ray
import com.example.engine.math.Vec3
import com.example.engine.modeling.MeshEditor
import com.example.engine.render.DeviceRenderCapabilities
import com.example.engine.render.OffscreenRenderEngine
import com.example.engine.render.RenderConfig
import com.example.engine.render.RenderResolution
import com.example.engine.render.VideoExportConfig
import com.example.engine.render.VideoExportEngine
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.CameraProjectionType
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.HdriEnvironment
import com.example.engine.scene.LightSettings
import com.example.engine.scene.LightType
import com.example.engine.scene.MaterialData
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneEvaluator
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SkinData
import com.example.engine.scene.Transform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class StudioEngineTest {

  @Test
  fun defaultSceneContainsCubeCameraAndLight() {
    val scene = PrimitiveGeometry.createDefaultScene()
    assertTrue(scene.objects.any { it.type == ObjectType.MESH && it.name == "Cube" })
    assertTrue(scene.objects.any { it.type == ObjectType.CAMERA })
    assertTrue(scene.objects.any { it.type == ObjectType.LIGHT })
    assertTrue(scene.totalTriangles() == 12)
  }

  @Test
  fun rayAabbIntersectionHitsAndMisses() {
    val box = AABB(Vec3(-1f, -1f, -1f), Vec3(1f, 1f, 1f))
    val hitRay = Ray(Vec3(0f, 0f, 5f), Vec3(0f, 0f, -1f))
    val hitDist = hitRay.intersectAABB(box)
    assertNotNull(hitDist)
    assertEquals(4f, hitDist!!, 1e-4f)

    val missRay = Ray(Vec3(5f, 5f, 5f), Vec3(0f, 0f, -1f))
    assertEquals(null, missRay.intersectAABB(box))
  }

  @Test
  fun matrixTrsDecompositionRoundtrip() {
    val pos = Vec3(2.5f, -1.25f, 4.0f)
    val scale = Vec3(1.5f, 2.0f, 0.75f)
    val mat = Mat4.fromTRS(pos, Vec3(0f, 45f, 0f), scale)
    val outPos = Mat4.decomposeTranslation(mat)
    val outScale = Mat4.decomposeScale(mat)
    assertEquals(pos.x, outPos.x, 1e-4f)
    assertEquals(pos.y, outPos.y, 1e-4f)
    assertEquals(pos.z, outPos.z, 1e-4f)
    assertEquals(scale.x, outScale.x, 1e-4f)
    assertEquals(scale.y, outScale.y, 1e-4f)
    assertEquals(scale.z, outScale.z, 1e-4f)
  }

  @Test
  fun quaternionEulerRoundtrip() {
    val euler = Vec3(15f, 35f, -20f)
    val q = Quat.fromEulerDeg(euler)
    val back = q.toEulerDeg()
    assertEquals(euler.x, back.x, 0.1f)
    assertEquals(euler.y, back.y, 0.1f)
    assertEquals(euler.z, back.z, 0.1f)
  }

  @Test
  fun allPrimitivesHaveValidBoundsAndTriangles() {
    for (kind in PrimitiveKind.entries) {
      val prim = PrimitiveGeometry.createPrimitive(kind)
      assertTrue("Expected vertices for $kind", prim.vertexCount > 0)
      assertTrue("Expected triangles for $kind", prim.triangleCount > 0)
      assertTrue("Expected valid bounds for $kind", prim.bounds.isValid)
    }
  }

  @Test
  fun meshEditorExtrudeInsetBevelExpandGeometryPreservingOriginal() {
    val cube = PrimitiveGeometry.createPrimitive(PrimitiveKind.CUBE)
    val origTris = cube.triangleCount

    val (extruded, extFaces) = MeshEditor.extrudeFaces(cube, setOf(0, 1), distance = 0.4f)
    assertTrue(extruded.id != cube.id)
    assertEquals(origTris + 12, extruded.triangleCount) // 2 faces * 6 side tris
    assertEquals(2, extFaces.size)
    assertTrue(extruded.bounds.isValid)

    val (inset, insFaces) = MeshEditor.insetFaces(cube, setOf(0), amount = 0.3f)
    assertEquals(origTris + 6, inset.triangleCount) // 1 face * 6 border tris
    assertEquals(1, insFaces.size)
    assertTrue(inset.bounds.isValid)

    val (beveled, bevFaces) = MeshEditor.bevelFaces(cube, emptySet(), insetAmount = 0.2f, liftDistance = 0.1f)
    assertTrue(beveled.triangleCount > origTris)
    assertEquals(origTris, bevFaces.size)
    assertTrue(beveled.bounds.isValid)

    // Original cube must remain completely unmodified
    assertEquals(12, cube.triangleCount)
  }

  @Test
  fun meshEditorTranslateVerticesMovesSeamTogether() {
    val cube = PrimitiveGeometry.createPrimitive(PrimitiveKind.CUBE)
    val topIdx = (0 until cube.vertexCount).maxBy { cube.positions[it * 3 + 1] }
    val px = cube.positions[topIdx * 3]
    val py = cube.positions[topIdx * 3 + 1]
    val pz = cube.positions[topIdx * 3 + 2]
    val moved = MeshEditor.translateVertices(cube, setOf(topIdx), Vec3(0f, 1f, 0f))

    var matchingMovedCount = 0
    for (v in 0 until cube.vertexCount) {
      val b = v * 3
      if (cube.positions[b] == px && cube.positions[b + 1] == py && cube.positions[b + 2] == pz) {
        assertEquals(py + 1f, moved.positions[b + 1], 1e-4f)
        matchingMovedCount++
      }
    }
    assertTrue("Expected seam vertices sharing corner to move together", matchingMovedCount >= 2)
    assertTrue(moved.bounds.max.y > cube.bounds.max.y)
  }

  @Test
  fun meshEditorCombineAndSeparateObjectsRoundtrip() {
    val cubePrim = PrimitiveGeometry.createPrimitive(PrimitiveKind.CUBE)
    val spherePrim = PrimitiveGeometry.createPrimitive(PrimitiveKind.SPHERE)
    val objA = SceneObject(
      id = "a",
      name = "CubeA",
      type = ObjectType.MESH,
      transform = Transform(position = Vec3(-1f, 0f, 0f)),
      primitives = listOf(cubePrim),
    )
    val objB = SceneObject(
      id = "b",
      name = "SphereB",
      type = ObjectType.MESH,
      transform = Transform(position = Vec3(1f, 0f, 0f)),
      primitives = listOf(spherePrim),
    )
    val scene = SceneData(objects = listOf(objA, objB), materials = mapOf("m1" to MaterialData(id = "m1", name = "Default")))

    val combinedPair = MeshEditor.combineObjects(scene, setOf("a", "b"))
    assertNotNull(combinedPair)
    val (combinedScene, combinedId) = combinedPair!!
    assertEquals(1, combinedScene.objects.size)
    assertEquals(2, combinedScene.findObject(combinedId)!!.primitives.size)

    val separatedPair = MeshEditor.separateObject(combinedScene, combinedId)
    assertNotNull(separatedPair)
    val (separatedScene, _) = separatedPair!!
    assertEquals(2, separatedScene.objects.size)

    // Face-level separation splits a single mesh into two objects
    val faceSplit = MeshEditor.separateObject(scene, "a", selectedFaces = setOf(0, 1))
    assertNotNull(faceSplit)
    val (faceSplitScene, partId) = faceSplit!!
    assertEquals(3, faceSplitScene.objects.size)
    assertEquals(2, faceSplitScene.findObject(partId)!!.primitives.first().triangleCount)
    assertEquals(10, faceSplitScene.findObject("a")!!.primitives.first().triangleCount)
  }

  @Test
  fun meshEditorPickTriangleFaceAndCpuSkinning() {
    val cube = PrimitiveGeometry.createPrimitive(PrimitiveKind.CUBE)
    val ray = Ray(Vec3(0f, 0f, 5f), Vec3(0f, 0f, -1f))
    val hit = MeshEditor.pickTriangleFace(ray, cube, Mat4.identity())
    assertNotNull(hit)
    assertTrue(hit!! in 0 until cube.triangleCount)

    val bone = SceneObject(
      id = "bone_0",
      name = "RootBone",
      type = ObjectType.BONE,
      transform = Transform(position = Vec3(0f, 2f, 0f)),
    )
    val skinnedPrim = cube.copy(
      jointIndices = IntArray(cube.vertexCount * 4) { 0 },
      jointWeights = FloatArray(cube.vertexCount * 4) { idx -> if (idx % 4 == 0) 1f else 0f },
    )
    val skin = SkinData(
      id = "skin_0",
      jointObjectIds = listOf("bone_0"),
      inverseBindMatrices = listOf(Mat4.identity()),
    )
    val scene = SceneData(objects = listOf(bone))
    val skinned = MeshEditor.computeSkinnedArrays(skinnedPrim, skin, Mat4.identity(), scene, mutableMapOf())
    assertNotNull(skinned)
    val (outPos, _) = skinned!!
    assertEquals(cube.positions[1] + 2f, outPos[1], 1e-4f)
  }

  @Test
  fun step7CameraOpticsAndLightingModels() {
    val fov35 = CameraSettings.fovFromFocalLength(35f)
    val back35 = CameraSettings.focalLengthFromFov(fov35)
    assertEquals(35f, back35, 0.25f)

    val fov85 = CameraSettings.fovFromFocalLength(85f)
    assertTrue("Telephoto 85mm should have narrower FOV than 35mm", fov85 < fov35)

    val scene = PrimitiveGeometry.createDefaultScene()
    assertEquals(1, scene.cameras().size)
    assertEquals(1, scene.lights().size)
    assertEquals(CameraProjectionType.PERSPECTIVE, scene.cameras().first().effectiveCamera.projection)
    assertEquals(LightType.DIRECTIONAL, scene.lights().first().effectiveLight.type)
    assertEquals(4, LightType.entries.size)
    assertTrue(HdriEnvironment.entries.size >= 5)

    val light = LightSettings(type = LightType.SPOT, spotAngleDeg = 35f, intensity = 2.5f)
    assertEquals(LightType.SPOT, light.type)
    assertEquals(2.5f, light.intensity, 1e-4f)
  }

  @Test
  fun step8RenderCapabilitiesAndDeterministicEvaluator() {
    val lowEnd = DeviceRenderCapabilities(
      totalRamMb = 2048L,
      availableRamMb = 300L,
      maxTextureSize = 2048,
      supportsAvc1080p = true,
      supportsAvc4k = false,
      isLowMemory = true,
    )
    assertTrue(lowEnd.isResolutionSupported(RenderResolution.HD_720, forVideo = true))
    assertFalse(lowEnd.isResolutionSupported(RenderResolution.UHD_4K, forVideo = true))
    assertNotNull(lowEnd.supportMessage(RenderResolution.UHD_4K, forVideo = true))

    val highEnd = DeviceRenderCapabilities(
      totalRamMb = 8192L,
      availableRamMb = 4096L,
      maxTextureSize = 8192,
      supportsAvc1080p = true,
      supportsAvc4k = true,
      isLowMemory = false,
    )
    assertTrue(highEnd.isResolutionSupported(RenderResolution.UHD_4K, forVideo = true))

    val cfg = RenderConfig(resolution = RenderResolution.HD_720, samples = 4)
    assertTrue(cfg.estimatedMemoryMb() > 0)
    val (jx, jy) = OffscreenRenderEngine.sampleJitterOffset(0, 4, true)
    assertEquals(0f, jx, 1e-5f)
    assertEquals(0f, jy, 1e-5f)
    val (jx1, jy1) = OffscreenRenderEngine.sampleJitterOffset(1, 4, true)
    assertTrue(jx1 != 0f || jy1 != 0f)

    // Deterministic animation evaluator test
    val baseScene = PrimitiveGeometry.createDefaultScene()
    val clip = AnimationClip(
      name = "Slide",
      durationSec = 2f,
      tracks = listOf(
        AnimationTrack(
          targetObjectId = "obj_default_cube",
          path = AnimationPath.TRANSLATION,
          interpolation = AnimationInterpolation.LINEAR,
          times = floatArrayOf(0f, 2f),
          values = floatArrayOf(0f, 0f, 0f, 10f, 0f, 0f),
        )
      ),
    )
    val midScene = SceneEvaluator.evaluateAtTime(baseScene, clip, 1f)
    assertEquals(5f, midScene.findObject("obj_default_cube")!!.transform.position.x, 1e-4f)
    val frameScene = SceneEvaluator.evaluateAtFrame(baseScene, clip, 30f, 30)
    assertEquals(5f, frameScene.findObject("obj_default_cube")!!.transform.position.x, 1e-4f)
  }

  @Test
  fun step9VideoExportValidationTimingAndYuvConversion() {
    val validCfg = VideoExportConfig(resolution = RenderResolution.HD_720, fps = 30, startFrame = 0, endFrame = 59)
    assertNull(validCfg.validate())
    assertEquals(60, validCfg.frameCount)
    assertEquals(2.0f, validCfg.durationSec, 1e-4f)

    val badRange = VideoExportConfig(startFrame = 30, endFrame = 10)
    assertNotNull(badRange.validate())

    assertEquals(0L, VideoExportEngine.presentationTimeUs(0, 30))
    assertEquals(1_000_000L, VideoExportEngine.presentationTimeUs(30, 30))
    assertEquals(500_000L, VideoExportEngine.presentationTimeUs(30, 60))
    assertEquals("My_3D_Scene", VideoExportEngine.sanitizeFileName("My 3D/Scene!"))

    // Verify RGBA -> YUV420 NV12 conversion produces studio-range white Y (~235) and neutral UV (128)
    val w = 4; val h = 4
    val rgbaWhite = ByteArray(w * h * 4) { (-1).toByte() } // 255,255,255,255
    val yuv = ByteArray(w * h * 3 / 2)
    VideoExportEngine.rgbaToYuv420(rgbaWhite, w, h, semiPlanar = true, outYuv = yuv)
    val yVal = yuv[0].toInt() and 0xFF
    val uVal = yuv[w * h].toInt() and 0xFF
    val vVal = yuv[w * h + 1].toInt() and 0xFF
    assertTrue("Expected white Y ~235, got $yVal", yVal in 230..240)
    assertTrue("Expected neutral U ~128, got $uVal", uVal in 125..131)
    assertTrue("Expected neutral V ~128, got $vVal", vVal in 125..131)
  }

  @Test
  fun gltfLoaderParsesValidBinaryGlb() {
    val glb = buildMinimalTriangleGlb()
    val result = GltfLoader.loadFromBytes(glb, "triangle_test.glb")
    assertTrue("Expected Success, got $result", result is GltfImportResult.Success)
    val ok = result as GltfImportResult.Success
    assertEquals(3, ok.vertexCount)
    assertEquals(1, ok.triangleCount)
    assertEquals(1, ok.materialCount)
    assertTrue(ok.worldBounds.isValid)
    assertTrue(ok.objects.any { it.name == "TestTriangle" })
  }

  @Test
  fun gltfLoaderParsesSkinnedGlbWithJointsAndBone() {
    val glb = buildMinimalSkinnedGlb()
    val result = GltfLoader.loadFromBytes(glb, "skinned_test.glb")
    assertTrue("Expected Success, got $result", result is GltfImportResult.Success)
    val ok = result as GltfImportResult.Success
    assertEquals(1, ok.skins.size)
    assertTrue(ok.objects.any { it.type == ObjectType.BONE && it.name == "BoneRoot" })
    val skinnedMesh = ok.objects.firstOrNull { it.skinId != null }
    assertNotNull(skinnedMesh)
    assertTrue(skinnedMesh!!.primitives.first().isSkinned)
  }

  @Test
  fun gltfLoaderRejectsUnsupportedAndCorruptFiles() {
    val badExt = GltfLoader.loadFromBytes(ByteArray(32) { 1 }, "model.obj")
    assertTrue(badExt is GltfImportResult.Error)

    val badGlb = GltfLoader.loadFromBytes(ByteArray(24) { 0 }, "broken.glb")
    assertTrue(badGlb is GltfImportResult.Error)
  }

  @Test
  fun step11SculptBrushesSubdivisionAndDyntopoDeformMesh() {
    val sphere = PrimitiveGeometry.createPrimitive(PrimitiveKind.SPHERE)
    val sub = com.example.engine.sculpt.SculptEngine.subdivideUniform(sphere)
    assertTrue("Subdivision must increase triangles", sub.triangleCount > sphere.triangleCount)

    val topHit = Vec3(0f, sphere.bounds.max.y, 0f)
    val drawRes = com.example.engine.sculpt.SculptEngine.applyStroke(
      prim = sphere,
      localHit = topHit,
      localDelta = Vec3(0f, 0.2f, 0f),
      localHitNormal = Vec3.UP,
      settings = com.example.engine.sculpt.SculptSettings(
        enabled = true,
        brush = com.example.engine.sculpt.SculptBrush.DRAW,
        radius = 0.7f,
        strength = 0.8f,
      ),
    )
    assertTrue("Draw brush must displace surface outward", drawRes.bounds.max.y > sphere.bounds.max.y)

    val dyn = com.example.engine.sculpt.SculptEngine.subdivideLocalEdges(sphere, topHit, 0.9f, maxVertices = 8000)
    assertTrue("Dynamic topology must add vertices inside brush radius", dyn.vertexCount >= sphere.vertexCount)
  }

  @Test
  fun step12RiggingArmatureBindIkWeightPaintAndJsonRoundtrip() {
    val (bones, skin) = com.example.engine.rig.RiggingEngine.createHumanArmature("HeroRig")
    assertTrue("Human rig must contain Spine, Arms, Fingers, Legs", bones.size >= 20)
    assertTrue(bones.any { it.name == "Spine" })
    assertTrue(bones.any { it.name == "Index_L" })
    assertTrue(bones.any { it.name == "Thigh_R" })

    val meshObj = SceneObject(
      id = "hero_mesh",
      name = "HeroMesh",
      type = ObjectType.MESH,
      primitives = listOf(PrimitiveGeometry.createPrimitive(PrimitiveKind.CUBE)),
    )
    val scene = SceneData(objects = bones + meshObj, skins = mapOf(skin.id to skin))
    val bound = com.example.engine.rig.RiggingEngine.bindMeshToArmature(meshObj, scene, skin)
    assertEquals(skin.id, bound.skinId)
    val weights = bound.primitives.first().jointWeights!!
    val firstSum = weights[0] + weights[1] + weights[2] + weights[3]
    assertTrue("Vertex weights must sum to 1.0, got $firstSum", kotlin.math.abs(firstSum - 1f) < 0.01f)

    val painted = com.example.engine.rig.RiggingEngine.paintBoneWeights(
      bound.primitives.first(), skin, bones.first().id, Vec3.ZERO, 2.0f, 0.5f, true,
    )
    assertNotNull(painted.jointWeights)

    val upper = bones.first { it.name == "UpperArm_L" }
    val fore = bones.first { it.name == "Forearm_L" }
    val hand = bones.first { it.name == "Hand_L" }
    val ikRots = com.example.engine.rig.RiggingEngine.solveTwoBoneIk(scene, upper.id, fore.id, hand.id, Vec3(0.45f, 1.45f, 0.3f))
    assertEquals(2, ikRots.size)

    val json = com.example.engine.rig.RiggingEngine.serializeRigToJson(scene, skin)
    val loaded = com.example.engine.rig.RiggingEngine.deserializeRigFromJson(json)
    assertNotNull(loaded)
    assertEquals(bones.size, loaded!!.first.size)
  }

  @Test
  fun step13PhysicsRigidBodyFallsAndClothDeformsUnderWind() {
    val world = com.example.engine.physics.PhysicsWorld()
    val box = SceneObject(
      id = "fall_box",
      name = "FallBox",
      type = ObjectType.MESH,
      transform = Transform(position = Vec3(0f, 4.0f, 0f)),
      primitives = listOf(PrimitiveGeometry.createPrimitive(PrimitiveKind.CUBE)),
    )
    val cloth = com.example.engine.physics.PhysicsWorld.createClothObject("mat_cloth", Vec3(0f, 2.5f, 0f), res = 6)
    val startBoxY = box.transform.position.y
    val startClothZ = cloth.primitives.first().positions.copyOf()

    var scene = SceneData(objects = listOf(box, cloth))
    val bodies = mapOf(
      box.id to com.example.engine.physics.PhysicsBodySettings(type = com.example.engine.physics.PhysicsBodyType.RIGID_DYNAMIC, mass = 1f, restitution = 0.5f),
      cloth.id to com.example.engine.physics.PhysicsBodySettings(type = com.example.engine.physics.PhysicsBodyType.CLOTH, stiffness = 0.85f, pinTopEdge = true),
    )
    val ws = com.example.engine.physics.PhysicsWorldSettings(running = true, gravity = -9.81f, windStrength = 5.0f, substeps = 2)
    repeat(10) {
      scene = world.step(scene, bodies, ws, 0.02f)
    }
    val movedBox = scene.findObject(box.id)!!
    assertTrue("Rigid body must fall under gravity", movedBox.transform.position.y < startBoxY)

    val movedCloth = scene.findObject(cloth.id)!!.primitives.first().positions
    val bottomVertexChanged = (0 until movedCloth.size / 3).any { v ->
      kotlin.math.abs(movedCloth[v * 3 + 2] - startClothZ[v * 3 + 2]) > 0.002f ||
        kotlin.math.abs(movedCloth[v * 3 + 1] - startClothZ[v * 3 + 1]) > 0.002f
    }
    assertTrue("Cloth mesh vertices must deform under gravity and wind", bottomVertexChanged)
  }

  @Test
  fun step14VfxParticlesStepAndProduceValidGpuBuffers() {
    val vfx = com.example.engine.vfx.VfxSystem()
    val settings = com.example.engine.vfx.VfxSettings(enabled = true, playing = true, preset = com.example.engine.vfx.VfxPreset.FIRE, particleCount = 128)
    vfx.step(settings, 0.016f)
    val b0 = vfx.latestBuffer!!
    assertEquals(128, b0.count)
    assertTrue(b0.additiveBlend)
    val p0 = b0.positions.copyOf()
    vfx.step(settings, 0.032f)
    val b1 = vfx.latestBuffer!!
    assertTrue("Particles must move over time", (0 until 128).any { i -> b1.positions[i * 3 + 1] != p0[i * 3 + 1] })
    assertTrue("No NaN particle positions", b1.positions.all { it.isFinite() })

    vfx.triggerExplosion(settings.copy(preset = com.example.engine.vfx.VfxPreset.EXPLOSION))
    assertEquals(128, vfx.latestBuffer!!.count)
  }

  @Test
  fun step15NodeGraphEvaluatesMathColorDisplaceAndJsonRoundtrip() {
    val baseMat = MaterialData(id = "m1", name = "TestMat")
    val cNode = com.example.engine.nodes.ShaderNode(id = "n_col", type = com.example.engine.nodes.NodeType.COLOR_INPUT, colorRgb = floatArrayOf(0.9f, 0.2f, 0.1f))
    val vA = com.example.engine.nodes.ShaderNode(id = "n_va", type = com.example.engine.nodes.NodeType.VALUE_INPUT, value = 0.8f)
    val mathNode = com.example.engine.nodes.ShaderNode(id = "n_m", type = com.example.engine.nodes.NodeType.MATH_NODE, mathOp = com.example.engine.nodes.MathOp.MULTIPLY, value = 0.5f)
    val geoNode = com.example.engine.nodes.ShaderNode(id = "n_g", type = com.example.engine.nodes.NodeType.GEOMETRY_DISPLACE, value = 0.15f)
    val outNode = com.example.engine.nodes.ShaderNode(id = "n_out", type = com.example.engine.nodes.NodeType.MATERIAL_OUTPUT)
    val graph = com.example.engine.nodes.NodeGraph(
      name = "OrangeWave",
      nodes = listOf(cNode, vA, mathNode, geoNode, outNode),
      connections = listOf(
        com.example.engine.nodes.NodeConnection("c1", "n_col", "Color", "n_out", "Base Color"),
        com.example.engine.nodes.NodeConnection("c2", "n_va", "Val", "n_m", "A"),
        com.example.engine.nodes.NodeConnection("c3", "n_m", "Out", "n_out", "Metallic"),
        com.example.engine.nodes.NodeConnection("c4", "n_g", "Geo", "n_out", "Geo"),
      ),
    )

    val eval = com.example.engine.nodes.NodeGraphEngine.evaluate(graph, baseMat)
    assertTrue("Color node must drive baseColor red", kotlin.math.abs(eval.baseColor[0] - 0.9f) < 0.01f)
    assertTrue("Math node 0.8 * 0.5 must drive metallic to 0.4, got ${eval.metallic}", kotlin.math.abs(eval.metallic - 0.4f) < 0.02f)
    assertTrue("Displace node must emit positive strength", eval.displaceStrength > 0.1f)

    val sphere = PrimitiveGeometry.createPrimitive(PrimitiveKind.SPHERE)
    val disp = com.example.engine.nodes.NodeGraphEngine.applyGeometryDisplacement(sphere, eval.displaceStrength, 3.0f)
    assertTrue("Geometry displace must deform vertex positions", !disp.positions.contentEquals(sphere.positions))

    val json = com.example.engine.nodes.NodeGraphEngine.serializeToJson(graph)
    val loaded = com.example.engine.nodes.NodeGraphEngine.deserializeFromJson(json)
    assertNotNull(loaded)
    assertEquals(graph.nodes.size, loaded!!.nodes.size)
    assertEquals(graph.connections.size, loaded.connections.size)
  }

  @Test
  fun step16VideoSequenceTrimSplitMergeOrderAndFadeEnvelope() {
    val clipA = com.example.engine.video.MediaClip(
      id = "c1",
      name = "Intro",
      trackType = com.example.engine.video.MediaTrackType.VIDEO,
      sourcePath = "/tmp/intro.mp4",
      sourceDurationSec = 10f,
      startOnTimelineSec = 0f,
      volume = 1.0f,
      fadeInSec = 2f,
      fadeOutSec = 2f,
    )
    var proj = com.example.engine.video.SequenceProject(clips = listOf(clipA))
    assertEquals(0f, com.example.engine.video.VideoSequenceEngine.computeAudioGain(clipA, 0f), 0.01f)
    assertEquals(0.5f, com.example.engine.video.VideoSequenceEngine.computeAudioGain(clipA, 1f), 0.01f)
    assertEquals(1.0f, com.example.engine.video.VideoSequenceEngine.computeAudioGain(clipA, 5f), 0.01f)
    assertEquals(0.5f, com.example.engine.video.VideoSequenceEngine.computeAudioGain(clipA, 9f), 0.01f)

    proj = com.example.engine.video.VideoSequenceEngine.splitClipAt(proj, "c1", 4f)
    assertEquals(2, proj.clips.size)
    assertEquals(4f, proj.videoClips()[0].durationSec, 0.01f)
    assertEquals(6f, proj.videoClips()[1].durationSec, 0.01f)

    val (merged, _) = com.example.engine.video.VideoSequenceEngine.mergeWithNext(proj, proj.videoClips()[0].id)
    assertEquals(1, merged.clips.size)
    assertEquals(10f, merged.clips[0].durationSec, 0.01f)

    val trimmed = com.example.engine.video.VideoSequenceEngine.trimClip(merged, merged.clips[0].id, 1f, 6f)
    assertEquals(5f, trimmed.clips[0].durationSec, 0.01f)
  }

  @Test
  fun step17AssetLibraryFilterFavoritesSerializeAndThumbnail() {
    val entries = listOf(
      com.example.engine.assets.AssetEntry(id = "a1", name = "Cyan Robot", category = com.example.engine.assets.AssetCategory.CHARACTER, isFavorite = true, lastUsedAt = 100L),
      com.example.engine.assets.AssetEntry(id = "a2", name = "Crate Prop", category = com.example.engine.assets.AssetCategory.PROP, isFavorite = false, lastUsedAt = 0L),
    )
    assertEquals(1, com.example.engine.assets.AssetLibraryEngine.filterAssets(entries, "robot", null, false, false).size)
    assertEquals(1, com.example.engine.assets.AssetLibraryEngine.filterAssets(entries, "", null, true, false).size)
    assertEquals(1, com.example.engine.assets.AssetLibraryEngine.filterAssets(entries, "", null, false, true).size)

    val json = com.example.engine.assets.AssetLibraryEngine.serializeEntry(entries[0])
    val back = com.example.engine.assets.AssetLibraryEngine.parseEntry(json)
    assertEquals(entries[0].id, back.id)
    assertTrue(back.isFavorite)

    val sphere = PrimitiveGeometry.createPrimitive(PrimitiveKind.SPHERE)
    val bmp = com.example.engine.assets.AssetLibraryEngine.renderMeshThumbnail(listOf(sphere), 0xFF00D4E6.toInt(), 96)
    assertEquals(96, bmp.width)
    assertEquals(96, bmp.height)
    bmp.recycle()
  }

  @Test
  fun step18CompositorColorBloomBlurSharpenVignetteAlphaAndJson() {
    val w = 16; val h = 16
    val px = IntArray(w * h) { android.graphics.Color.argb(255, 100, 120, 140) }
    px[8 * w + 8] = android.graphics.Color.argb(255, 255, 255, 255)
    val buf = com.example.engine.compositor.PixelBuffer(w, h, px)

    val cc = com.example.engine.compositor.CompositorEngine.applyColorCorrect(
      buf,
      com.example.engine.compositor.CompNode(type = com.example.engine.compositor.CompNodeType.COLOR_CORRECT, exposure = 1.0f),
    )
    assertTrue(android.graphics.Color.red(cc.pixels[0]) > android.graphics.Color.red(buf.pixels[0]))

    val blurred = com.example.engine.compositor.CompositorEngine.applyBoxBlur(buf, 2)
    assertTrue(android.graphics.Color.red(blurred.pixels[8 * w + 8]) < 255)

    val sharp = com.example.engine.compositor.CompositorEngine.applySharpen(blurred, 1.2f)
    assertEquals(buf.pixels.size, sharp.pixels.size)

    val bloom = com.example.engine.compositor.CompositorEngine.applyGlowBloom(buf, 0.7f, 1.0f, 2)
    assertTrue(android.graphics.Color.red(bloom.pixels[8 * w + 7]) >= android.graphics.Color.red(buf.pixels[8 * w + 7]))

    val vig = com.example.engine.compositor.CompositorEngine.applyVignette(buf, 0.8f, 0.5f)
    assertTrue(android.graphics.Color.red(vig.pixels[0]) < android.graphics.Color.red(vig.pixels[8 * w + 8]))

    val alpha = com.example.engine.compositor.CompositorEngine.applyAlphaControl(buf, 0.5f, false, 0xFF000000.toInt())
    assertTrue(android.graphics.Color.alpha(alpha.pixels[0]) in 120..135)

    val graph = com.example.engine.compositor.CompGraph()
    val back = com.example.engine.compositor.CompositorEngine.deserializeFromJson(
      com.example.engine.compositor.CompositorEngine.serializeToJson(graph),
    )
    assertNotNull(back)
    assertEquals(graph.nodes.size, back!!.nodes.size)
  }

  @Test
  fun step19SceneManagerParentingCycleGuardCollectionsAndLosslessRoundtrip() {
    val scene = PrimitiveGeometry.createDefaultScene()
    val cubeId = "obj_default_cube"
    val camId = "obj_default_camera"
    val parented = com.example.engine.scene.SceneManager.setObjectParent(scene, cubeId, camId)
    assertEquals(camId, parented.findObject(cubeId)?.parentId)
    // Cycle guard: cannot parent camera to its own child cube
    val blocked = com.example.engine.scene.SceneManager.setObjectParent(parented, camId, cubeId)
    assertNull(blocked.findObject(camId)?.parentId)

    val locked = com.example.engine.scene.SceneManager.toggleObjectLocked(parented, cubeId)
    assertTrue(locked.findObject(cubeId)!!.locked)

    val slot = com.example.engine.scene.StudioSceneSlot(id = "s1", name = "HeroShot", sceneData = locked)
    val bundle = com.example.engine.scene.SceneProjectBundle(projectName = "DemoProj", activeSceneId = "s1", scenes = listOf(slot))
    val json = com.example.engine.scene.SceneManager.serializeBundle(bundle)
    val back = com.example.engine.scene.SceneManager.deserializeBundle(json)
    assertNotNull(back)
    assertEquals("DemoProj", back!!.projectName)
    assertEquals(camId, back.scenes.first().sceneData.findObject(cubeId)?.parentId)
    assertTrue(back.scenes.first().sceneData.findObject(cubeId)!!.locked)
    assertEquals(scene.totalTriangles(), back.scenes.first().sceneData.totalTriangles())
  }

  @Test
  fun step20Ai3DUrlValidationBlocksLocalPrivateAndNonHttps() {
    assertNotNull(com.example.engine.ai3d.Ai3DGeneratorEngine.validateHttpsUrl("http://api.example.com/gen"))
    assertNotNull(com.example.engine.ai3d.Ai3DGeneratorEngine.validateHttpsUrl("https://localhost:8443/gen"))
    assertNotNull(com.example.engine.ai3d.Ai3DGeneratorEngine.validateHttpsUrl("https://127.0.0.1/gen"))
    assertNotNull(com.example.engine.ai3d.Ai3DGeneratorEngine.validateHttpsUrl("https://169.254.169.254/latest/meta-data"))
    assertNotNull(com.example.engine.ai3d.Ai3DGeneratorEngine.validateHttpsUrl("https://192.168.1.5/gen"))
    assertNull(com.example.engine.ai3d.Ai3DGeneratorEngine.validateHttpsUrl("https://api.meshy.ai/openapi/v2/text-to-3d"))
  }

  private fun buildMinimalTriangleGlb(): ByteArray {
    // Positions: 3 vertices (9 floats = 36 bytes) + indices: 3 uint16 (6 bytes + 2 pad = 8 bytes)
    val binBuf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    binBuf.putFloat(0f); binBuf.putFloat(0f); binBuf.putFloat(0f)
    binBuf.putFloat(1f); binBuf.putFloat(0f); binBuf.putFloat(0f)
    binBuf.putFloat(0f); binBuf.putFloat(1f); binBuf.putFloat(0f)
    binBuf.putShort(0); binBuf.putShort(1); binBuf.putShort(2)
    val binBytes = binBuf.array()

    val jsonStr = """
      {
        "asset": {"version": "2.0"},
        "scene": 0,
        "scenes": [{"nodes": [0]}],
        "nodes": [{"name": "TestTriangle", "mesh": 0}],
        "meshes": [{"name": "TestTriangle", "primitives": [{"attributes": {"POSITION": 0}, "indices": 1, "material": 0}]}],
        "materials": [{"name": "Amber", "pbrMetallicRoughness": {"baseColorFactor": [0.95, 0.5, 0.2, 1.0], "metallicFactor": 0.2, "roughnessFactor": 0.4}}],
        "buffers": [{"byteLength": 44}],
        "bufferViews": [
          {"buffer": 0, "byteOffset": 0, "byteLength": 36},
          {"buffer": 0, "byteOffset": 36, "byteLength": 6}
        ],
        "accessors": [
          {"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3", "min": [0, 0, 0], "max": [1, 1, 0]},
          {"bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR"}
        ]
      }
    """.trimIndent()

    return packGlb(jsonStr, binBytes)
  }

  private fun buildMinimalSkinnedGlb(): ByteArray {
    // 0..35: pos (3x VEC3 float = 36)
    // 36..43: indices (3x uint16 = 6 + 2 pad)
    // 44..55: JOINTS_0 (3x VEC4 ubyte = 12)
    // 56..103: WEIGHTS_0 (3x VEC4 float = 48)
    // 104..167: inverseBindMatrices (1x MAT4 float = 64)
    val binBuf = ByteBuffer.allocate(168).order(ByteOrder.LITTLE_ENDIAN)
    binBuf.putFloat(0f); binBuf.putFloat(0f); binBuf.putFloat(0f)
    binBuf.putFloat(1f); binBuf.putFloat(0f); binBuf.putFloat(0f)
    binBuf.putFloat(0f); binBuf.putFloat(1f); binBuf.putFloat(0f)
    binBuf.putShort(0); binBuf.putShort(1); binBuf.putShort(2); binBuf.putShort(0)
    // joints (12 bytes)
    repeat(12) { binBuf.put(0.toByte()) }
    // weights (48 bytes)
    repeat(3) {
      binBuf.putFloat(1f); binBuf.putFloat(0f); binBuf.putFloat(0f); binBuf.putFloat(0f)
    }
    // identity mat4 (64 bytes)
    Mat4.identity().forEach { binBuf.putFloat(it) }

    val jsonStr = """
      {
        "asset": {"version": "2.0"},
        "scene": 0,
        "scenes": [{"nodes": [0, 1]}],
        "nodes": [
          {"name": "BoneRoot"},
          {"name": "SkinnedTri", "mesh": 0, "skin": 0}
        ],
        "skins": [{"joints": [0], "inverseBindMatrices": 4}],
        "meshes": [{"name": "SkinnedTri", "primitives": [{"attributes": {"POSITION": 0, "JOINTS_0": 2, "WEIGHTS_0": 3}, "indices": 1}]}],
        "buffers": [{"byteLength": 168}],
        "bufferViews": [
          {"buffer": 0, "byteOffset": 0, "byteLength": 36},
          {"buffer": 0, "byteOffset": 36, "byteLength": 6},
          {"buffer": 0, "byteOffset": 44, "byteLength": 12},
          {"buffer": 0, "byteOffset": 56, "byteLength": 48},
          {"buffer": 0, "byteOffset": 104, "byteLength": 64}
        ],
        "accessors": [
          {"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3", "min": [0, 0, 0], "max": [1, 1, 0]},
          {"bufferView": 1, "componentType": 5123, "count": 3, "type": "SCALAR"},
          {"bufferView": 2, "componentType": 5121, "count": 3, "type": "VEC4"},
          {"bufferView": 3, "componentType": 5126, "count": 3, "type": "VEC4"},
          {"bufferView": 4, "componentType": 5126, "count": 1, "type": "MAT4"}
        ]
      }
    """.trimIndent()

    return packGlb(jsonStr, binBuf.array())
  }

  private fun packGlb(jsonStr: String, binBytes: ByteArray): ByteArray {
    var jsonBytes = jsonStr.toByteArray(Charsets.UTF_8)
    val jsonPad = (4 - (jsonBytes.size % 4)) % 4
    if (jsonPad > 0) {
      jsonBytes = jsonBytes + ByteArray(jsonPad) { 0x20 }
    }

    val totalLen = 12 + 8 + jsonBytes.size + 8 + binBytes.size
    val out = ByteArrayOutputStream(totalLen)
    fun writeIntLE(v: Int) {
      out.write(v and 0xFF)
      out.write((v shr 8) and 0xFF)
      out.write((v shr 16) and 0xFF)
      out.write((v shr 24) and 0xFF)
    }

    writeIntLE(0x46546C67) // glTF
    writeIntLE(2)          // version 2
    writeIntLE(totalLen)

    writeIntLE(jsonBytes.size)
    writeIntLE(0x4E4F534A) // JSON
    out.write(jsonBytes)

    writeIntLE(binBytes.size)
    writeIntLE(0x004E4942) // BIN
    out.write(binBytes)
    return out.toByteArray()
  }

  @Test
  fun step21MocapSmoothingTrimRetargetAndJsonRoundtrip() {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

    fun frameAt(t: Float, jitter: Float, vis: Float = 0.9f): com.example.engine.mocap.MocapFrame {
      val lm = mapOf(
        com.example.engine.mocap.PoseLandmarkNames.NOSE to com.example.engine.mocap.PoseLandmarkSample("nose", 0.5f, 0.2f, 0f, 1.7f + jitter, 0.1f, vis),
        com.example.engine.mocap.PoseLandmarkNames.LEFT_EAR to com.example.engine.mocap.PoseLandmarkSample("left_ear", 0.45f, 0.22f, 0.08f, 1.65f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.RIGHT_EAR to com.example.engine.mocap.PoseLandmarkSample("right_ear", 0.55f, 0.22f, -0.08f, 1.65f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.LEFT_SHOULDER to com.example.engine.mocap.PoseLandmarkSample("left_shoulder", 0.4f, 0.35f, 0.2f, 1.45f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.RIGHT_SHOULDER to com.example.engine.mocap.PoseLandmarkSample("right_shoulder", 0.6f, 0.35f, -0.2f, 1.45f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.LEFT_ELBOW to com.example.engine.mocap.PoseLandmarkSample("left_elbow", 0.32f, 0.45f, 0.45f, 1.45f + t * 0.2f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.LEFT_WRIST to com.example.engine.mocap.PoseLandmarkSample("left_wrist", 0.24f, 0.55f, 0.7f, 1.45f + t * 0.3f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.RIGHT_ELBOW to com.example.engine.mocap.PoseLandmarkSample("right_elbow", 0.68f, 0.45f, -0.45f, 1.45f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.RIGHT_WRIST to com.example.engine.mocap.PoseLandmarkSample("right_wrist", 0.76f, 0.55f, -0.7f, 1.45f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.LEFT_HIP to com.example.engine.mocap.PoseLandmarkSample("left_hip", 0.44f, 0.6f, 0.1f, 0.96f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.RIGHT_HIP to com.example.engine.mocap.PoseLandmarkSample("right_hip", 0.56f, 0.6f, -0.1f, 0.96f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.LEFT_KNEE to com.example.engine.mocap.PoseLandmarkSample("left_knee", 0.44f, 0.75f, 0.1f, 0.52f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.RIGHT_KNEE to com.example.engine.mocap.PoseLandmarkSample("right_knee", 0.56f, 0.75f, -0.1f, 0.52f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.LEFT_ANKLE to com.example.engine.mocap.PoseLandmarkSample("left_ankle", 0.44f, 0.9f, 0.1f, 0.08f, 0f, vis),
        com.example.engine.mocap.PoseLandmarkNames.RIGHT_ANKLE to com.example.engine.mocap.PoseLandmarkSample("right_ankle", 0.56f, 0.9f, -0.1f, 0.08f, 0f, vis),
      )
      return com.example.engine.mocap.MocapFrame(t, lm, trackingConfidence = vis, meanLuma = 140f)
    }

    val rawFrames = listOf(
      frameAt(0.0f, 0.00f),
      frameAt(0.1f, 0.12f),
      frameAt(0.2f, -0.10f),
      frameAt(0.3f, 0.14f),
      frameAt(0.4f, -0.08f),
    )
    val take = com.example.engine.mocap.MocapTake(name = "WaveTest", fps = 30, frames = rawFrames)
    assertEquals(com.example.engine.mocap.TrackingQuality.GOOD, com.example.engine.mocap.MotionCaptureEngine.assessTrackingQuality(rawFrames.first()))
    assertEquals(com.example.engine.mocap.TrackingQuality.NO_SUBJECT, com.example.engine.mocap.MotionCaptureEngine.assessTrackingQuality(null))

    val rawJitter = com.example.engine.mocap.MotionCaptureEngine.averageJitter(take)
    val smoothed = com.example.engine.mocap.MotionCaptureEngine.smoothTake(take, alpha = 0.25f)
    val smoothJitter = com.example.engine.mocap.MotionCaptureEngine.averageJitter(smoothed)
    assertTrue("Expected smoothing to reduce jitter ($smoothJitter < $rawJitter)", smoothJitter < rawJitter)

    val trimmed = com.example.engine.mocap.MotionCaptureEngine.trimTake(smoothed, 0.1f, 0.3f)
    assertEquals(3, trimmed.frames.size)
    assertEquals(0f, trimmed.frames.first().timestampSec, 1e-4f)

    // Retarget onto POLYFORGE HumanArmature
    val (bones, skin) = com.example.engine.rig.RiggingEngine.createHumanArmature()
    val rigScene = SceneData(objects = bones, skins = mapOf(skin.id to skin))
    val retargeted = com.example.engine.mocap.MotionCaptureEngine.retargetToScene(smoothed, rigScene).getOrThrow()
    assertTrue(retargeted.clip.tracks.isNotEmpty())
    assertTrue(retargeted.mappedBones.size >= 8)
    assertEquals("POLYFORGE HumanArmature", retargeted.skeletonSource)

    // Retarget onto Mixamo-named GLB skeleton via fuzzy aliases
    val mixamoBones = listOf(
      SceneObject(id = "mx_hips", name = "mixamorig:Hips", type = ObjectType.BONE),
      SceneObject(id = "mx_spine", name = "mixamorig:Spine", type = ObjectType.BONE),
      SceneObject(id = "mx_arm_l", name = "mixamorig:LeftArm", type = ObjectType.BONE),
    )
    val mxRet = com.example.engine.mocap.MotionCaptureEngine.retargetToScene(smoothed, SceneData(objects = mixamoBones)).getOrThrow()
    assertTrue(mxRet.clip.tracks.size >= 3)
    assertEquals("Mixamo GLB/GLTF", mxRet.skeletonSource)

    // JSON roundtrip & storage
    val json = com.example.engine.mocap.MotionCaptureEngine.serializeTakeToJson(smoothed)
    val decoded = com.example.engine.mocap.MotionCaptureEngine.deserializeTakeFromJson(json)
    assertNotNull(decoded)
    assertEquals(smoothed.frames.size, decoded!!.frames.size)
    assertEquals("WaveTest", decoded.name)

    val savedFile = com.example.engine.mocap.MotionCaptureEngine.saveTakeToStorage(context, smoothed).getOrThrow()
    assertTrue(savedFile.exists())
    val loaded = com.example.engine.mocap.MotionCaptureEngine.loadTakeFromStorage(context, savedFile.name).getOrThrow()
    assertEquals(smoothed.id, loaded.id)
    assertTrue(com.example.engine.mocap.MotionCaptureEngine.deleteTakeFromStorage(context, savedFile.name))
  }

  @Test
  fun step22AtomicSaveChecksumVersionsAutoSaveAndCrashRecovery() {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val scene = PrimitiveGeometry.createDefaultScene()
    val slot = com.example.engine.scene.StudioSceneSlot(id = "scn_1", name = "Main", sceneData = scene)
    val bundle = com.example.engine.scene.SceneProjectBundle(
      projectName = "RecoveryTest",
      activeSceneId = "scn_1",
      scenes = listOf(slot),
      savedAt = 1700000000000L,
    )

    // Clean any leftover recovery state first
    com.example.engine.scene.ProjectRecoveryManager.discardAutoSave(context)
    assertNull(com.example.engine.scene.ProjectRecoveryManager.checkRecoverySnapshot(context))

    // Save atomically with backup version
    val savedFile = com.example.engine.scene.ProjectRecoveryManager.saveProjectWithBackup(context, bundle, createVersion = true).getOrThrow()
    assertTrue(savedFile.exists())
    val rawEnvelope = savedFile.readText(Charsets.UTF_8)
    val okReport = com.example.engine.scene.ProjectRecoveryManager.validateIntegrity(rawEnvelope)
    assertTrue(okReport.valid)
    assertTrue(okReport.checksumMatched)
    assertEquals("RecoveryTest", okReport.projectName)
    assertEquals(12, okReport.triangleCount)

    // Tamper with payload and confirm SHA-256 verification rejects it
    val tampered = rawEnvelope.replace("RecoveryTest", "HackedName")
    val badReport = com.example.engine.scene.ProjectRecoveryManager.validateIntegrity(tampered)
    assertFalse(badReport.valid)
    assertFalse(badReport.checksumMatched)
    assertTrue(com.example.engine.scene.ProjectRecoveryManager.unwrapBundle(tampered).isFailure)

    // Legacy v1 SceneManager format still loads cleanly
    val v1Json = com.example.engine.scene.SceneManager.serializeBundle(bundle)
    assertTrue(com.example.engine.scene.ProjectRecoveryManager.validateIntegrity(v1Json).valid)

    // Multiple version snapshots + prune
    repeat(6) { i ->
      val b = bundle.copy(savedAt = 1700000001000L + i * 1000L)
      com.example.engine.scene.ProjectRecoveryManager.saveProjectWithBackup(context, b, createVersion = true).getOrThrow()
    }
    val beforePrune = com.example.engine.scene.ProjectRecoveryManager.listVersions(context)
    assertTrue(beforePrune.size >= 6)
    val restored = com.example.engine.scene.ProjectRecoveryManager.restoreVersion(context, beforePrune.first().fileName).getOrThrow()
    assertEquals("RecoveryTest", restored.projectName)

    val pruned = com.example.engine.scene.ProjectRecoveryManager.pruneOldVersions(context, keepLatest = 3)
    assertTrue(pruned >= 3)
    assertEquals(3, com.example.engine.scene.ProjectRecoveryManager.listVersions(context).size)

    // Storage usage calculation
    val usage = com.example.engine.scene.ProjectRecoveryManager.computeStorageUsage(context)
    assertTrue(usage.totalBytes > 0L)
    assertTrue(usage.projectsBytes > 0L)

    // Crash recovery flag + autosave snapshot
    com.example.engine.scene.ProjectRecoveryManager.markSessionDirty(context)
    com.example.engine.scene.ProjectRecoveryManager.writeAutoSave(context, bundle.copy(projectName = "UnsavedCrashScene")).getOrThrow()
    val snap = com.example.engine.scene.ProjectRecoveryManager.checkRecoverySnapshot(context)
    assertNotNull(snap)
    assertEquals("UnsavedCrashScene", snap!!.projectName)
    assertTrue(snap.wasUncleanExit)
    val recovered = com.example.engine.scene.ProjectRecoveryManager.restoreAutoSave(context).getOrThrow()
    assertEquals("UnsavedCrashScene", recovered.projectName)
    com.example.engine.scene.ProjectRecoveryManager.discardAutoSave(context)
    assertNull(com.example.engine.scene.ProjectRecoveryManager.checkRecoverySnapshot(context))
  }

  @Test
  fun aiConnectSecurityParsersAndToolWhitelist() {
    // 1. HTTPS enforcement & Ollama local-only HTTP exception
    assertTrue(com.example.engine.aiconnect.AiConnectClient.validateEndpointUrl("https://api.openai.com/v1/", com.example.engine.aiconnect.AiProviderType.OPENAI).isSuccess)
    assertTrue(com.example.engine.aiconnect.AiConnectClient.validateEndpointUrl("http://api.openai.com/v1", com.example.engine.aiconnect.AiProviderType.OPENAI).isFailure)
    assertTrue(com.example.engine.aiconnect.AiConnectClient.validateEndpointUrl("http://169.254.169.254/latest", com.example.engine.aiconnect.AiProviderType.OLLAMA_LOCAL).isFailure)
    assertTrue(com.example.engine.aiconnect.AiConnectClient.validateEndpointUrl("http://10.0.2.2:11434", com.example.engine.aiconnect.AiProviderType.OLLAMA_LOCAL).isSuccess)
    assertTrue(com.example.engine.aiconnect.AiConnectClient.validateEndpointUrl("http://192.168.1.42:11434", com.example.engine.aiconnect.AiProviderType.OLLAMA_LOCAL).isSuccess)
    assertTrue(com.example.engine.aiconnect.AiConnectClient.validateEndpointUrl("http://8.8.8.8:11434", com.example.engine.aiconnect.AiProviderType.OLLAMA_LOCAL).isFailure)

    // 2. Credential masking & redaction
    assertEquals("sk-t••••6789", com.example.engine.aiconnect.AiConnectVault.maskApiKey("sk-test123456789"))
    val leaked = "Auth failed for Bearer superSecretTokenValue999 and sk-liveKey1234567890"
    val safe = com.example.engine.aiconnect.AiConnectVault.redactSecrets(leaked, listOf("superSecretTokenValue999"))
    assertFalse(safe.contains("superSecretTokenValue999"))
    assertFalse(safe.contains("liveKey1234567890"))

    // 3. Header parsing blocks unsafe hop headers
    val headers = com.example.engine.aiconnect.AiConnectClient.parseCustomHeadersText("X-Org: Polyforge\nHost: evil.com\nContent-Length: 99")
    assertEquals(1, headers.size)
    assertEquals("Polyforge", headers["X-Org"])

    // 4. Streaming SSE & non-streaming parsers for all protocols
    assertEquals("Hi", com.example.engine.aiconnect.AiConnectClient.parseSseDelta(com.example.engine.aiconnect.AiProviderType.OPENAI, """{"choices":[{"delta":{"content":"Hi"}}]}"""))
    assertEquals("Geo", com.example.engine.aiconnect.AiConnectClient.parseSseDelta(com.example.engine.aiconnect.AiProviderType.GEMINI, """{"candidates":[{"content":{"parts":[{"text":"Geo"}]}}]}"""))
    assertEquals("Mesh", com.example.engine.aiconnect.AiConnectClient.parseSseDelta(com.example.engine.aiconnect.AiProviderType.ANTHROPIC, """{"type":"content_block_delta","delta":{"text":"Mesh"}}"""))
    assertEquals("Local", com.example.engine.aiconnect.AiConnectClient.parseOllamaLineDelta("""{"message":{"content":"Local"}}"""))

    // 5. Controlled tool-calling allowlist rejects unknown tools & flags destructive ones
    val sampleReply = """
      Sure! Creating a sphere and deleting the old cube.
      ```polyforge_tool
      {"tool":"create_primitive","kind":"SPHERE","name":"Orb"}
      ```
      ```polyforge_tool
      {"tool":"delete_object","target":"Cube"}
      ```
      ```polyforge_tool
      {"tool":"exec_shell","cmd":"rm -rf /"}
      ```
    """.trimIndent()
    val proposals = com.example.engine.aiconnect.PolyforgeAiToolBridge.parseToolProposals(sampleReply)
    assertEquals(2, proposals.size)
    assertEquals("create_primitive", proposals[0].toolName)
    assertFalse(proposals[0].isDestructive)
    assertEquals("delete_object", proposals[1].toolName)
    assertTrue(proposals[1].isDestructive)
    val stripped = com.example.engine.aiconnect.PolyforgeAiToolBridge.stripToolBlocksForDisplay(sampleReply)
    assertFalse(stripped.contains("exec_shell"))
  }
}

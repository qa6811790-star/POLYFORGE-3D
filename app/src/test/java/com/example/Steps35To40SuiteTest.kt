package com.example

import com.example.engine.animation.AnimationEditorEngine
import com.example.engine.animation.KeyframeRef
import com.example.engine.geonodes.GeoConnection
import com.example.engine.geonodes.GeoNode
import com.example.engine.geonodes.GeoNodeGraph
import com.example.engine.geonodes.GeoNodeGroup
import com.example.engine.geonodes.GeoNodeType
import com.example.engine.geonodes.GeometryNodesEngine
import com.example.engine.materials.MaterialCategory
import com.example.engine.materials.MaterialLibraryEngine
import com.example.engine.math.Vec3
import com.example.engine.nodes.NodeConnection
import com.example.engine.nodes.NodeGraph
import com.example.engine.nodes.NodeGraphEngine
import com.example.engine.nodes.NodeType
import com.example.engine.nodes.ShaderNode
import com.example.engine.procedural.DistributionMode
import com.example.engine.procedural.ProceduralGeneratorEngine
import com.example.engine.procedural.ProceduralKind
import com.example.engine.procedural.ProceduralParams
import com.example.engine.rig.BoneConstraint
import com.example.engine.rig.BoneConstraintType
import com.example.engine.rig.RiggingEngine
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.EasingType
import com.example.engine.scene.MaterialData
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Steps35To40SuiteTest {

  private fun assertValidPrimitive(label: String, prim: MeshPrimitive) {
    assertTrue("$label should have vertices", prim.vertexCount > 0)
    assertTrue("$label should have triangles", prim.triangleCount > 0)
    for (v in prim.positions) {
      assertTrue("$label position must be finite", v.isFinite())
    }
    for (n in prim.normals) {
      assertTrue("$label normal must be finite", n.isFinite())
    }
    for (idx in prim.indices) {
      assertTrue("$label index $idx out of bounds (${prim.vertexCount})", idx in 0 until prim.vertexCount)
    }
  }

  // ==================== STEP 35: SHADER EDITOR ====================

  @Test
  fun step35_shaderEditor_socketValidationCycleGroupAndMultiMaterial() {
    val bsdf = ShaderNode(id = "n_bsdf", type = NodeType.PRINCIPLED_PBR, title = "Principled PBR")
    val out = ShaderNode(id = "n_out", type = NodeType.MATERIAL_OUTPUT, title = "Output")
    val noise = ShaderNode(id = "n_noise", type = NodeType.NOISE_TEXTURE, title = "Noise")
    val math = ShaderNode(id = "n_math", type = NodeType.MATH_NODE, title = "Math")

    val baseGraph = NodeGraph(
      nodes = listOf(bsdf, out, noise, math),
      connections = listOf(NodeConnection("c1", "n_bsdf", "BSDF", "n_out", "Surface")),
    )

    // Valid connection
    val (withNoise, noiseErr) = NodeGraphEngine.connectSockets(baseGraph, "n_noise", "Fac", "n_bsdf", "Roughness")
    assertNull("Valid float->float connection should succeed", noiseErr)
    assertEquals(2, withNoise.connections.size)

    // Cycle rejected
    assertTrue(NodeGraphEngine.wouldCreateCycle(withNoise, "n_out", "n_bsdf"))
    val (cycleRejected, cycleErr) = NodeGraphEngine.connectSockets(withNoise, "n_out", "Surface", "n_bsdf", "Base Color")
    assertNotNull("Cycle or invalid socket should be rejected", cycleErr)
    assertEquals(withNoise.connections.size, cycleRejected.connections.size)

    // Incompatible shader->float rejected
    assertFalse(NodeGraphEngine.areSocketsCompatible("BSDF", "Roughness", NodeType.PRINCIPLED_PBR, NodeType.PRINCIPLED_PBR))

    // Math output compatible with scalar/color
    assertTrue(NodeGraphEngine.areSocketsCompatible("Out", "Roughness", NodeType.MATH_NODE, NodeType.PRINCIPLED_PBR))

    // Group and ungroup nodes
    val (grouped, frameId) = NodeGraphEngine.groupNodes(withNoise, setOf("n_noise", "n_math"), "Surface Detail")
    assertNotNull(frameId)
    assertTrue(grouped.nodes.any { it.type == NodeType.GROUP_FRAME && it.groupName == "Surface Detail" })
    assertEquals("Surface Detail", grouped.nodes.first { it.id == "n_noise" }.groupName)
    val ungrouped = NodeGraphEngine.ungroupNodes(grouped, "Surface Detail")
    assertFalse(ungrouped.nodes.any { it.type == NodeType.GROUP_FRAME })
    assertNull(ungrouped.nodes.first { it.id == "n_noise" }.groupName)

    // JSON round-trip preserves graph structure and group tags
    val json = NodeGraphEngine.serializeToJson(grouped)
    val parsed = NodeGraphEngine.deserializeFromJson(json)
    assertNotNull(parsed)
    assertEquals(grouped.nodes.size, parsed!!.nodes.size)
    assertEquals(grouped.connections.size, parsed.connections.size)

    // Multi-material face splitting
    val cube = PrimitiveGeometry.createCube()
    val split = NodeGraphEngine.splitFacesToMaterial(listOf(cube), setOf(0, 1), "mat_accent", "mat_primary")
    assertEquals("Splitting subset of cube faces should produce 2 primitives", 2, split.size)
    val primarySlot = split.first { it.materialId == "mat_primary" }
    val accentSlot = split.first { it.materialId == "mat_accent" }
    assertEquals(2, accentSlot.triangleCount)
    assertEquals(cube.triangleCount - 2, primarySlot.triangleCount)
  }

  // ==================== STEP 36: GEOMETRY NODES ====================

  @Test
  fun step36_geometryNodes_all18NodesScatterCurvesGroupsAndJson() {
    assertEquals("Expected 18 GeoNodeType entries", 18, GeoNodeType.entries.size)

    val cube = PrimitiveGeometry.createCube()
    val scatter = GeoNodeGraph.scatterPreset()
    val scatterRes = GeometryNodesEngine.evaluate(scatter, listOf(cube))
    assertTrue("Scatter preset should emit base mesh + instances", scatterRes.primitives.size >= 1)
    assertTrue("Scatter preset should increase triangles over single cube", scatterRes.stats.triangleCount > cube.triangleCount)
    assertTrue("Scatter preset should report points", scatterRes.points.isNotEmpty())
    scatterRes.primitives.forEach { assertValidPrimitive("scatter", it) }

    // Determinism check for point distribution
    val scatterRes2 = GeometryNodesEngine.evaluate(scatter, listOf(cube))
    assertEquals(scatterRes.stats.triangleCount, scatterRes2.stats.triangleCount)
    assertEquals(scatterRes.points.size, scatterRes2.points.size)

    // Cycle protection
    val cycGraph = scatter.copy(
      connections = scatter.connections + GeoConnection("bad", GeoNodeGraph.ID_OUT, "Geometry", GeoNodeGraph.ID_IN, "Geometry")
    )
    assertTrue(GeometryNodesEngine.wouldCreateCycle(scatter, GeoNodeGraph.ID_OUT, GeoNodeGraph.ID_IN))
    val (_, cycErr) = GeometryNodesEngine.connectSockets(scatter, GeoNodeGraph.ID_OUT, "Geometry", GeoNodeGraph.ID_IN, "Geometry")
    assertNotNull(cycErr)
    val cycRes = GeometryNodesEngine.evaluate(cycGraph, listOf(cube))
    assertNotNull(cycRes)

    // MESH_TO_CURVE -> CURVE_TO_MESH pipeline
    val curveGraph = GeoNodeGraph(
      name = "Wireframe Tube",
      nodes = listOf(
        GeoNode(id = GeoNodeGraph.ID_IN, type = GeoNodeType.GROUP_INPUT),
        GeoNode(id = "n_m2c", type = GeoNodeType.MESH_TO_CURVE),
        GeoNode(id = "n_c2m", type = GeoNodeType.CURVE_TO_MESH, value = 0.04f),
        GeoNode(id = GeoNodeGraph.ID_OUT, type = GeoNodeType.GROUP_OUTPUT),
      ),
      connections = listOf(
        GeoConnection("c1", GeoNodeGraph.ID_IN, "Geometry", "n_m2c", "Mesh"),
        GeoConnection("c2", "n_m2c", "Curve", "n_c2m", "Curve"),
        GeoConnection("c3", "n_c2m", "Mesh", GeoNodeGraph.ID_OUT, "Geometry"),
      ),
    )
    val curveRes = GeometryNodesEngine.evaluate(curveGraph, listOf(cube))
    assertTrue("Curve-to-mesh should generate segments", curveRes.curveSegments > 0)
    assertTrue("Curve-to-mesh should emit mesh geometry", curveRes.stats.triangleCount > 0)
    curveRes.primitives.forEach { assertValidPrimitive("curve2mesh", it) }

    // Subdivide, Separate, Delete, Group reuse
    val subGraph = GeoNodeGraph(
      name = "Subdiv + Delete",
      nodes = listOf(
        GeoNode(id = GeoNodeGraph.ID_IN, type = GeoNodeType.GROUP_INPUT),
        GeoNode(id = "n_sub", type = GeoNodeType.SUBDIVIDE_MESH, value = 1f),
        GeoNode(id = "n_del", type = GeoNodeType.DELETE_GEOMETRY, value = 0.9f),
        GeoNode(id = GeoNodeGraph.ID_OUT, type = GeoNodeType.GROUP_OUTPUT),
      ),
      connections = listOf(
        GeoConnection("c1", GeoNodeGraph.ID_IN, "Geometry", "n_sub", "Mesh"),
        GeoConnection("c2", "n_sub", "Mesh", "n_del", "Geometry"),
        GeoConnection("c3", "n_del", "Geometry", GeoNodeGraph.ID_OUT, "Geometry"),
      ),
    )
    val subRes = GeometryNodesEngine.evaluate(subGraph, listOf(cube))
    assertTrue(subRes.stats.triangleCount > 0)

    val savedGroup = GeoNodeGroup(name = "MySubdiv", graph = subGraph)
    val parentWithGroup = GeoNodeGraph(
      name = "Uses Group",
      nodes = listOf(
        GeoNode(id = GeoNodeGraph.ID_IN, type = GeoNodeType.GROUP_INPUT),
        GeoNode(id = "n_grp", type = GeoNodeType.GROUP_NODE, groupName = "MySubdiv"),
        GeoNode(id = GeoNodeGraph.ID_OUT, type = GeoNodeType.GROUP_OUTPUT),
      ),
      connections = listOf(
        GeoConnection("c1", GeoNodeGraph.ID_IN, "Geometry", "n_grp", "Geometry"),
        GeoConnection("c2", "n_grp", "Geometry", GeoNodeGraph.ID_OUT, "Geometry"),
      ),
    )
    val groupEval = GeometryNodesEngine.evaluate(parentWithGroup, listOf(cube), mapOf("MySubdiv" to savedGroup))
    assertEquals(subRes.stats.triangleCount, groupEval.stats.triangleCount)

    // JSON round-trip for graph and groups
    val graphJson = GeometryNodesEngine.serializeGraphToJson(scatter)
    val parsedGraph = GeometryNodesEngine.deserializeGraphFromJson(graphJson)
    assertNotNull(parsedGraph)
    assertEquals(scatter.nodes.size, parsedGraph!!.nodes.size)
    assertEquals(scatter.connections.size, parsedGraph.connections.size)

    val groupsJson = GeometryNodesEngine.serializeGroupsToJson(mapOf("MySubdiv" to savedGroup))
    val parsedGroups = GeometryNodesEngine.deserializeGroupsFromJson(groupsJson)
    assertTrue(parsedGroups.containsKey("MySubdiv"))
  }

  // ==================== STEP 37: PROCEDURAL GENERATORS ====================

  @Test
  fun step37_proceduralGenerators_all14KindsSeedDeterminismAndDistributions() {
    assertEquals("Expected 14 ProceduralKind generators", 14, ProceduralKind.entries.size)
    val params = ProceduralParams(seed = 77, density = 0.6f, scale = 1.0f, height = 2.0f, width = 3.0f, resolution = 10, randomness = 0.5f, detailLevel = 2)

    for (kind in ProceduralKind.entries) {
      val res = ProceduralGeneratorEngine.generate(kind, params)
      assertTrue("${kind.name} should emit at least 1 primitive", res.primitives.isNotEmpty())
      assertTrue("${kind.name} triangleCount should be > 0", res.triangleCount > 0)
      assertTrue("${kind.name} should respect MAX_TRIS cap", res.triangleCount <= ProceduralGeneratorEngine.MAX_TRIS)
      res.primitives.forEach { assertValidPrimitive(kind.name, it) }
    }

    // Determinism: identical seed -> identical geometry
    val terrainA = ProceduralGeneratorEngine.generate(ProceduralKind.TERRAIN, params)
    val terrainB = ProceduralGeneratorEngine.generate(ProceduralKind.TERRAIN, params)
    assertTrue(
      "Same seed must produce identical vertex positions",
      terrainA.primitives.first().positions.contentEquals(terrainB.primitives.first().positions)
    )

    // Variation: different seed -> different geometry
    val terrainC = ProceduralGeneratorEngine.generate(ProceduralKind.TERRAIN, params.copy(seed = 999))
    assertFalse(
      "Different seed must alter procedural terrain",
      terrainA.primitives.first().positions.contentEquals(terrainC.primitives.first().positions)
    )

    // All 4 distribution modes produce valid scatter geometry
    for (dist in DistributionMode.entries) {
      val s = ProceduralGeneratorEngine.generate(ProceduralKind.SCATTER, params.copy(distribution = dist))
      assertTrue("Scatter $dist should emit tris", s.triangleCount > 0)
    }
  }

  // ==================== STEP 38: MATERIAL LIBRARY ====================

  @Test
  fun step38_materialLibrary_24PresetsBakingSphereFilterAndRoundTrip() {
    val presets = MaterialLibraryEngine.builtInPresets
    assertEquals("Expected 24 built-in PBR presets", 24, presets.size)

    val expectedFamilies = listOf(
      MaterialCategory.METAL,
      MaterialCategory.WOOD,
      MaterialCategory.GLASS,
      MaterialCategory.PLASTIC,
      MaterialCategory.STONE,
      MaterialCategory.CONCRETE,
      MaterialCategory.FABRIC,
      MaterialCategory.SKIN,
    )
    for (cat in expectedFamilies) {
      assertEquals("${cat.label} should have 3 built-in presets", 3, presets.count { it.category == cat })
    }

    // Filter by search, category, favorites
    val favs = setOf("metal_polished_gold", "wood_oak")
    assertEquals(2, MaterialLibraryEngine.filter(presets, "", MaterialCategory.FAVORITES, favs).size)
    assertEquals(1, MaterialLibraryEngine.filter(presets, "walnut", MaterialCategory.WOOD, favs).size)

    // Baking generates albedo, normal, height & AO textures when configured
    val copper = presets.first { it.id == "metal_oxidized_copper" }
    val bundle = MaterialLibraryEngine.bakePreset(copper, mapSize = 32)
    assertNotNull(bundle.material.baseColorTextureId)
    assertNotNull(bundle.material.normalTextureId)
    assertNotNull(bundle.material.heightTextureId)
    assertTrue(bundle.textures.size >= 3)

    // Wood grain & fabric weave baking
    val oakBundle = MaterialLibraryEngine.bakePreset(presets.first { it.id == "wood_oak" }, mapSize = 32)
    assertTrue(oakBundle.textures.isNotEmpty())
    val fabricEntry = presets.first { it.category == MaterialCategory.FABRIC }
    val fabricBundle = MaterialLibraryEngine.bakePreset(fabricEntry, mapSize = 32)
    assertTrue(fabricBundle.textures.isNotEmpty())

    // Preview sphere thumbnail bitmap
    val sphereBmp = MaterialLibraryEngine.renderPreviewSphere(copper, size = 32)
    assertEquals(32, sphereBmp.width)
    assertEquals(32, sphereBmp.height)

    // Custom entry conversion & JSON import/export round-trip
    val custom = MaterialLibraryEngine.fromMaterialData(
      MaterialData(
        id = "m_c",
        name = "Custom Ceramic",
        baseColor = floatArrayOf(0.9f, 0.85f, 0.8f, 1f),
        metallic = 0.05f,
        roughness = 0.25f,
        specular = 0.82f,
        heightScale = 0.35f,
        aoStrength = 0.72f,
        category = "Stone",
      )
    )
    val libJson = MaterialLibraryEngine.serializeEntries(listOf(custom))
    val imported = MaterialLibraryEngine.deserializeEntries(libJson)
    assertEquals(1, imported.size)
    assertEquals("Custom Ceramic", imported[0].name)
    assertEquals(0.82f, imported[0].specular, 1e-3f)
    assertEquals(0.35f, imported[0].heightScale, 1e-3f)
    assertEquals(0.72f, imported[0].aoStrength, 1e-3f)

    // SceneManager project JSON preserves new PBR fields
    val scene = SceneData(
      materials = mapOf(bundle.material.id to bundle.material.copy(specular = 0.77f, heightScale = 0.42f, aoStrength = 0.61f, category = "Metal")),
    )
    val sceneJson = SceneManager.serializeSceneData(scene)
    val restored = SceneManager.deserializeSceneData(sceneJson)
    val mat = restored.materials.values.first()
    assertEquals(0.77f, mat.specular, 1e-3f)
    assertEquals(0.42f, mat.heightScale, 1e-3f)
    assertEquals(0.61f, mat.aoStrength, 1e-3f)
    assertEquals("Metal", mat.category)
  }

  // ==================== STEP 39: CHARACTER RIGGING ====================

  @Test
  fun step39_rigging_bonesConstraintsIkFkWeightsPosesAndRealMeshDeformation() {
    val (bones, baseSkin) = RiggingEngine.createHumanArmature("HeroRig")
    val cylinder = PrimitiveGeometry.createCylinder(radius = 0.35f, height = 1.8f, segments = 12)
    val meshObj = SceneObject(
      id = "hero_mesh",
      name = "HeroMesh",
      type = ObjectType.MESH,
      transform = Transform(position = Vec3(0f, 0.9f, 0f)),
      primitives = listOf(cylinder),
    )
    val initialScene = SceneData(objects = bones + meshObj, skins = mapOf(baseSkin.id to baseSkin))

    // Bind mesh to armature automatically
    val boundMesh = RiggingEngine.bindMeshToArmature(meshObj, initialScene, baseSkin)
    val boundSkin = baseSkin
    assertNotNull(boundMesh.skinId)
    assertTrue(boundMesh.primitives.first().isSkinned)
    val scene = initialScene.copy(
      objects = initialScene.objects.map { if (it.id == meshObj.id) boundMesh else it },
      skins = mapOf(boundSkin.id to boundSkin),
    )

    // Add & delete child bone
    val headId = bones.first { it.name.contains("Head") }.id
    val (withExtra, extraId) = RiggingEngine.addChildBone(scene, boundSkin, headId, "Antenna")
    assertEquals(boundSkin.jointObjectIds.size + 1, withExtra.skins[boundSkin.id]!!.jointObjectIds.size)
    val afterDel = RiggingEngine.deleteBone(withExtra, withExtra.skins[boundSkin.id]!!, extraId)
    assertEquals(boundSkin.jointObjectIds.size, afterDel.skins[boundSkin.id]!!.jointObjectIds.size)

    // Constraints (LIMIT_ROTATION, COPY_ROTATION, LOOK_AT)
    val upperArmL = bones.first { it.name.contains("UpperArm_L") }.id
    val upperArmR = bones.first { it.name.contains("UpperArm_R") }.id
    val rotatedScene = scene.copy(
      objects = scene.objects.map {
        if (it.id == upperArmL) it.copy(transform = it.transform.copy(rotationDeg = Vec3(0f, 0f, 120f))) else it
      }
    )
    val limited = RiggingEngine.applyConstraints(
      rotatedScene,
      listOf(BoneConstraint(boneId = upperArmL, type = BoneConstraintType.LIMIT_ROTATION, minDeg = -60f, maxDeg = 60f)),
    )
    assertEquals(60f, limited.findObject(upperArmL)!!.transform.rotationDeg.z, 1e-3f)

    val copied = RiggingEngine.applyConstraints(
      limited,
      listOf(BoneConstraint(boneId = upperArmR, type = BoneConstraintType.COPY_ROTATION, targetBoneId = upperArmL)),
    )
    assertEquals(60f, copied.findObject(upperArmR)!!.transform.rotationDeg.z, 1e-3f)

    // Mirror bone pose L -> R
    val mirrored = RiggingEngine.mirrorBonePose(limited, boundSkin, upperArmL)
    assertEquals(-60f, mirrored.findObject(upperArmR)!!.transform.rotationDeg.z, 1e-3f)

    // IK/FK blend
    val lowerArmL = bones.first { it.name.contains("Forearm_L") || it.name.contains("LowerArm_L") }.id
    val handL = bones.first { it.name.contains("Hand_L") }.id
    val fkBlend = RiggingEngine.solveIkFkBlend(scene, upperArmL, lowerArmL, handL, Vec3(0.4f, 1.5f, 0.3f), 0f)
    val ikBlend = RiggingEngine.solveIkFkBlend(scene, upperArmL, lowerArmL, handL, Vec3(0.4f, 1.5f, 0.3f), 1f)
    assertTrue(fkBlend.isNotEmpty() && ikBlend.isNotEmpty())
    assertEquals(0f, fkBlend[upperArmL]!!.z, 1e-3f)

    // Vertex groups, normalize, mirror, clear
    val groups = RiggingEngine.computeVertexGroups(boundMesh, scene, boundSkin)
    assertEquals(boundSkin.jointObjectIds.size, groups.size)
    assertTrue(groups.any { it.vertexCount > 0 })
    val normPrim = RiggingEngine.normalizeVertexWeights(boundMesh.primitives.first())
    val firstW = normPrim.jointWeights!!
    assertEquals(1f, firstW[0] + firstW[1] + firstW[2] + firstW[3], 1e-3f)
    val mirroredPrim = RiggingEngine.mirrorVertexWeights(normPrim, scene, boundSkin, upperArmL)
    assertNotNull(mirroredPrim.jointWeights)
    val cleared = RiggingEngine.clearVertexGroup(normPrim, boundSkin, upperArmL)
    assertTrue(cleared.isSkinned)

    // Pose save/load & JSON round-trip
    val pose = RiggingEngine.capturePose(limited, boundSkin, "ArmUp")
    val poseJson = RiggingEngine.serializePosesToJson(listOf(pose))
    val restoredPoses = RiggingEngine.deserializePosesFromJson(poseJson)
    assertEquals(1, restoredPoses.size)
    assertEquals("ArmUp", restoredPoses[0].name)
    val reapplied = RiggingEngine.applyPose(scene, restoredPoses[0])
    assertEquals(60f, reapplied.findObject(upperArmL)!!.transform.rotationDeg.z, 1e-3f)

    // Real mesh deformation verification
    val report = RiggingEngine.runRigDeformationTest(scene, boundMesh, boundSkin, upperArmL)
    assertTrue("Bone movement must actually deform bound mesh: ${report.message}", report.passed)
    assertTrue("Expected deformed vertices > 0", report.deformedVertices > 0)
    assertTrue("Expected positive displacement", report.maxDisplacement > 0.01f)
  }

  // ==================== STEP 40: ANIMATION EDITORS ====================

  @Test
  fun step40_animationEditors_keyframesCurvesEasingActionsAndBoneAnimation() {
    var clip = AnimationEditorEngine.createAction("WalkCycle", durationSec = 2.0f)
    assertEquals("WalkCycle", clip.name)

    // Insert, update, move, duplicate, delete keyframes
    clip = AnimationEditorEngine.insertOrUpdateKeyframe(clip, "obj_1", AnimationPath.TRANSLATION, 0f, Vec3(0f, 0f, 0f), AnimationInterpolation.LINEAR)
    clip = AnimationEditorEngine.insertOrUpdateKeyframe(clip, "obj_1", AnimationPath.TRANSLATION, 1f, Vec3(10f, 0f, 0f), AnimationInterpolation.LINEAR)
    assertEquals(2, clip.tracks.first().times.size)

    clip = AnimationEditorEngine.moveKeyframe(clip, KeyframeRef("obj_1", AnimationPath.TRANSLATION, 1f), 2f)
    assertEquals(2f, clip.tracks.first().times[1], 1e-3f)

    clip = AnimationEditorEngine.duplicateKeyframe(clip, KeyframeRef("obj_1", AnimationPath.TRANSLATION, 0f), offsetSec = 0.5f)
    assertEquals(3, clip.tracks.first().times.size)

    clip = AnimationEditorEngine.deleteKeyframe(clip, KeyframeRef("obj_1", AnimationPath.TRANSLATION, 0.5f))
    assertEquals(2, clip.tracks.first().times.size)

    // Scale keyframes
    clip = AnimationEditorEngine.scaleKeyframes(clip, 0.5f)
    assertEquals(1f, clip.tracks.first().times[1], 1e-3f)

    // Copy & paste keyframes
    val cb = AnimationEditorEngine.copyKeyframes(clip, listOf(KeyframeRef("obj_1", AnimationPath.TRANSLATION, 1f)))
    assertNotNull(cb)
    clip = AnimationEditorEngine.pasteKeyframes(clip, "obj_2", cb!!, 0.5f)
    assertTrue(clip.tracks.any { it.targetObjectId == "obj_2" })

    // Verify real interpolation math: LINEAR vs STEP vs BEZIER vs EASE_IN
    val trackBase = AnimationTrack(
      targetObjectId = "obj_1",
      path = AnimationPath.TRANSLATION,
      interpolation = AnimationInterpolation.LINEAR,
      times = floatArrayOf(0f, 1f),
      values = floatArrayOf(0f, 0f, 0f, 10f, 0f, 0f),
    )
    val linMid = SceneEvaluator.sampleVec3(trackBase, 0.5f)!!.x
    val stepMid = SceneEvaluator.sampleVec3(trackBase.copy(interpolation = AnimationInterpolation.STEP), 0.5f)!!.x
    val easeInQuarter = SceneEvaluator.sampleVec3(trackBase.copy(interpolation = AnimationInterpolation.BEZIER, easing = EasingType.EASE_IN), 0.25f)!!.x
    val easeOutQuarter = SceneEvaluator.sampleVec3(trackBase.copy(interpolation = AnimationInterpolation.BEZIER, easing = EasingType.EASE_OUT), 0.25f)!!.x

    assertEquals(5f, linMid, 1e-3f)
    assertEquals(0f, stepMid, 1e-3f)
    assertTrue("Ease-In at 0.25 must lag behind linear (2.5): got $easeInQuarter", easeInQuarter < 2.5f)
    assertTrue("Ease-Out at 0.25 must lead linear (2.5): got $easeOutQuarter", easeOutQuarter > 2.5f)

    // Graph editor curve sampling
    val curve = AnimationEditorEngine.sampleCurvePoints(trackBase.copy(interpolation = AnimationInterpolation.BEZIER), 0, 1.0f, 20)
    assertEquals(21, curve.size)
    assertEquals(0f, curve.first().second, 1e-3f)
    assertEquals(10f, curve.last().second, 1e-3f)

    // Action duplicate & rename
    val dup = AnimationEditorEngine.duplicateAction(clip)
    assertTrue(dup.id != clip.id)
    val renamed = AnimationEditorEngine.renameAction(dup, "RunCycle")
    assertEquals("RunCycle", renamed.name)

    // JSON round-trip preserves Bezier + easing
    val bezierClip = AnimationEditorEngine.setTrackInterpolation(clip, "obj_1", AnimationPath.TRANSLATION, AnimationInterpolation.BEZIER, EasingType.EASE_IN_OUT)
    val json = AnimationEditorEngine.serializeClipToJson(bezierClip)
    val parsed = AnimationEditorEngine.deserializeClipFromJson(json)
    assertNotNull(parsed)
    val restoredTrack = parsed!!.tracks.first { it.targetObjectId == "obj_1" }
    assertEquals(AnimationInterpolation.BEZIER, restoredTrack.interpolation)
    assertEquals(EasingType.EASE_IN_OUT, restoredTrack.easing)

    // Bone animation evaluated onto a rig
    val (bones, skin) = RiggingEngine.createHumanArmature("AnimRig")
    val bone = bones.first { it.name.contains("UpperArm_L") }
    var boneClip = AnimationEditorEngine.createAction("Wave", 1.0f)
    boneClip = AnimationEditorEngine.insertOrUpdateKeyframe(boneClip, bone.id, AnimationPath.ROTATION, 0f, Vec3.ZERO, AnimationInterpolation.LINEAR)
    boneClip = AnimationEditorEngine.insertOrUpdateKeyframe(boneClip, bone.id, AnimationPath.ROTATION, 1f, Vec3(0f, 0f, 60f), AnimationInterpolation.LINEAR)
    val rigScene = SceneData(objects = bones, skins = mapOf(skin.id to skin), animations = listOf(boneClip))
    val evalHalf = SceneEvaluator.evaluateAtTime(rigScene, boneClip, 0.5f)
    val rotZ = evalHalf.findObject(bone.id)!!.transform.rotationDeg.z
    assertTrue("Bone rotation at t=0.5s should be ~30 deg (got $rotZ)", abs(rotZ - 30f) < 2.5f)
  }
}

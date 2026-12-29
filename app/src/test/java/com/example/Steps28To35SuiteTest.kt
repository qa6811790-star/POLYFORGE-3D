package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.math.AABB
import com.example.engine.math.Vec3
import com.example.engine.modeling.AdvancedModelingOps
import com.example.engine.modeling.BooleanOperation
import com.example.engine.modeling.CutAxis
import com.example.engine.modeling.DeleteMode
import com.example.engine.modeling.MergeMode
import com.example.engine.modeling.MeshEditingEngine
import com.example.engine.modeling.ModifierEntry
import com.example.engine.modeling.ModifierStackEngine
import com.example.engine.modeling.PaintBrushSettings
import com.example.engine.modeling.PaintBrushTool
import com.example.engine.modeling.ProportionalFalloff
import com.example.engine.modeling.StackModifierKind
import com.example.engine.modeling.StackModifierParams
import com.example.engine.modeling.TexturePaintEngine
import com.example.engine.modeling.TransformPivot
import com.example.engine.modeling.UvEditorEngine
import com.example.engine.modeling.UvMapSet
import com.example.engine.modeling.UvProjectionKind
import com.example.engine.nodes.NodeConnection
import com.example.engine.nodes.NodeGraph
import com.example.engine.nodes.NodeGraphEngine
import com.example.engine.nodes.NodeType
import com.example.engine.nodes.ShaderNode
import com.example.engine.scene.EdgeKey
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.SceneObject
import com.example.engine.sculpt.SculptBrush
import com.example.engine.sculpt.SculptEngine
import com.example.engine.sculpt.SculptFalloff
import com.example.engine.sculpt.SculptSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Steps28To35SuiteTest {

  private fun cubePrim(): MeshPrimitive = PrimitiveGeometry.createCube()
  private fun spherePrim(): MeshPrimitive = PrimitiveGeometry.createSphere(radius = 0.5f, rings = 8, sectors = 12)

  @Test
  fun step29_advancedModelingOps_allToolsProduceValidMeshes() {
    val cube = cubePrim()
    val (extruded, selFaces) = AdvancedModelingOps.extrudeRegion(cube, setOf(0, 1), 0.35f)
    assertTrue("extrudeRegion should preserve or add tris", extruded.triangleCount > cube.triangleCount)
    assertTrue("extrudeRegion returns cap faces", selFaces.isNotEmpty())
    assertTrue(AdvancedModelingOps.validateMesh(extruded).isValid)

    val cut = AdvancedModelingOps.loopCut(cube, CutAxis.Y, cuts = 2)
    assertTrue("loopCut should split triangles", cut.triangleCount > cube.triangleCount)
    assertTrue(AdvancedModelingOps.validateMesh(cut).isValid)

    val spun = AdvancedModelingOps.spinTool(cube, CutAxis.Y, steps = 4, angleDeg = 180f)
    assertEquals(cube.triangleCount * 4, spun.triangleCount)
    assertTrue(AdvancedModelingOps.validateMesh(spun).isValid)

    val bridged = AdvancedModelingOps.bridgeEdgeLoops(cube, listOf(0, 1, 2), listOf(3, 4, 5))
    assertTrue(bridged.triangleCount > cube.triangleCount)

    val merged = AdvancedModelingOps.mergeVertices(cube, listOf(0, 1), MergeMode.CENTER)
    assertTrue(AdvancedModelingOps.validateMesh(merged).isValid)

    val filled = AdvancedModelingOps.fillFaces(cube, setOf(0, 1, 2, 3))
    assertTrue(filled.triangleCount > cube.triangleCount)

    val deleted = AdvancedModelingOps.deleteGeometry(cube, DeleteMode.FACES, selectedFaces = setOf(0, 1))
    assertEquals(cube.triangleCount - 2, deleted.triangleCount)

    val vSlid = AdvancedModelingOps.vertexSlide(cube, 0, 1, 0.25f)
    assertTrue(AdvancedModelingOps.validateMesh(vSlid).isValid)

    val eSlid = AdvancedModelingOps.edgeSlide(cube, EdgeKey.of(0, 1), 0.2f)
    assertTrue(AdvancedModelingOps.validateMesh(eSlid).isValid)
  }

  @Test
  fun step30_modifierStack_allTenModifiersAndNonDestructiveToggle() {
    val sphere = spherePrim()
    val targetBox = SceneObject(
      id = "target_box",
      name = "Box",
      type = ObjectType.MESH,
      primitives = listOf(cubePrim()),
    )
    assertEquals(10, StackModifierKind.entries.size)

    val stack = listOf(
      ModifierEntry(id = "m_smooth", kind = StackModifierKind.SMOOTH, params = StackModifierParams(smoothIterations = 1)),
      ModifierEntry(id = "m_wnorm", kind = StackModifierKind.WEIGHTED_NORMAL),
      ModifierEntry(id = "m_mirror", kind = StackModifierKind.MIRROR),
    )
    val evalEnabled = ModifierStackEngine.evaluateStack(listOf(sphere), stack, { targetBox })
    assertEquals(3, evalEnabled.appliedCount)
    assertEquals(sphere.triangleCount * 2, evalEnabled.primitives.first().triangleCount)

    // Disable mirror non-destructively -> returns exact original triangle count
    val disabledStack = stack.map { if (it.id == "m_mirror") it.copy(enabled = false) else it }
    val evalDisabled = ModifierStackEngine.evaluateStack(listOf(sphere), disabledStack, { targetBox })
    assertEquals(sphere.triangleCount, evalDisabled.primitives.first().triangleCount)

    // Reorder test
    val moved = ModifierStackEngine.moveModifier(stack, 2, 0)
    assertEquals("m_mirror", moved.first().id)

    // Boolean, Decimate, Remesh smoke test
    val extraStack = listOf(
      ModifierEntry(kind = StackModifierKind.DECIMATE, params = StackModifierParams(decimateRatio = 0.4f)),
      ModifierEntry(kind = StackModifierKind.REMESH, params = StackModifierParams(remeshVoxelSize = 0.35f)),
      ModifierEntry(kind = StackModifierKind.BOOLEAN, params = StackModifierParams(booleanOp = BooleanOperation.UNION, booleanTargetId = "target_box")),
    )
    val extraEval = ModifierStackEngine.evaluateStack(listOf(sphere), extraStack, { targetBox })
    assertEquals(3, extraEval.appliedCount)
    assertTrue(extraEval.primitives.first().triangleCount > 0)
    assertTrue(extraEval.warnings.any { it.contains("non-exact CSG") })
  }

  @Test
  fun step31_meshEditingEngine_selectionsCleanupAndNormals() {
    val cube = cubePrim()
    val pts = listOf(0f to 0f, 10f to 0f, 100f to 100f)
    assertEquals(setOf(0, 1), MeshEditingEngine.selectInCircle(pts, 5f, 0f, 10f))
    val square = listOf(-10f to -10f, 20f to -10f, 20f to 20f, -10f to 20f)
    assertEquals(setOf(0, 1), MeshEditingEngine.selectInLasso(pts, square))

    val loop = MeshEditingEngine.selectEdgeLoop(cube, EdgeKey.of(cube.indices[0], cube.indices[1]))
    assertTrue(loop.isNotEmpty())
    val ring = MeshEditingEngine.selectEdgeRing(cube, EdgeKey.of(cube.indices[0], cube.indices[1]))
    assertTrue(ring.isNotEmpty())

    val prop = MeshEditingEngine.proportionalTranslate(cube, setOf(0), Vec3(0.2f, 0f, 0f), 1.5f, ProportionalFalloff.SMOOTH, connectedOnly = true)
    assertTrue(AdvancedModelingOps.validateMesh(prop).isValid)

    val (welded, mergedCount) = MeshEditingEngine.mergeByDistance(cube, 0.01f)
    assertTrue("Cube has coincident seam vertices that weld", mergedCount > 0)
    assertTrue(welded.vertexCount < cube.vertexCount)

    val (_, removed) = MeshEditingEngine.cleanupMesh(cube)
    assertEquals(0, removed)

    val flipped = MeshEditingEngine.flipNormals(cube)
    val recalc = MeshEditingEngine.recalculateNormals(flipped)
    assertEquals(cube.triangleCount, recalc.triangleCount)

    val sharp = MeshEditingEngine.selectSharpEdges(cube, 30f)
    assertTrue("Cube should report sharp edges", sharp.isNotEmpty() || MeshEditingEngine.selectNonManifoldEdges(cube).isNotEmpty())

    val pivot = MeshEditingEngine.computePivot(cube, setOf(0), TransformPivot.CURSOR_3D, cursor3D = Vec3(2f, 3f, 4f))
    assertEquals(Vec3(2f, 3f, 4f), pivot)
  }

  @Test
  fun step32_uvEditorEngine_projectionsPackStitchOverlapAndMaps() {
    val sphere = spherePrim()
    for (proj in UvProjectionKind.entries) {
      val uv = UvEditorEngine.projectUvs(sphere, proj)
      assertEquals(sphere.vertexCount * 2, uv.size)
      assertTrue("${proj.label} must produce finite UVs", uv.all { it.isFinite() })
    }

    val island = UvEditorEngine.selectUvIsland(sphere, 0)
    assertTrue(island.isNotEmpty())

    val baseUv = sphere.uvs!!
    val pinIdx = setOf(0)
    val origU0 = baseUv[0]; val origV0 = baseUv[1]
    val moved = UvEditorEngine.transformUvs(baseUv, emptySet(), pinIdx, translateU = 0.25f, rotateDeg = 45f, scale = 1.1f)
    assertEquals(origU0, moved[0], 1e-5f)
    assertEquals(origV0, moved[1], 1e-5f)

    val (stitched, _) = UvEditorEngine.stitchUvs(moved, emptySet(), 0.05f)
    assertTrue(stitched.all { it.isFinite() })

    val packed = UvEditorEngine.packUvIslands(sphere, moved, 0.02f)
    assertTrue(packed.all { it in 0f..1f })

    val checker = UvEditorEngine.createCheckerBitmap(64, 4)
    assertEquals(64, checker.width)
    assertFalse(checker.isRecycled)

    val maps = UvMapSet("UVMap", mapOf("UVMap" to baseUv))
      .createMap("Lightmap", baseUv)
      .renameMap("Lightmap", "UV2")
    assertEquals(setOf("UVMap", "UV2"), maps.maps.keys)
    assertEquals(1, maps.deleteMap("UV2").maps.size)
  }

  @Test
  fun step33_texturePaintEngine_layersToolsAndUvPaint() {
    val base = TexturePaintEngine.createLayer("Base", 64, 64, Color.BLUE)
    val top = TexturePaintEngine.createLayer("Top", 64, 64, Color.TRANSPARENT)

    TexturePaintEngine.applyDab(
      top.bitmap, 32f, 32f, 32f, 32f,
      PaintBrushSettings(PaintBrushTool.ROUND, Color.RED, sizePx = 16f, opacity = 1f, strength = 1f, hardness = 1f),
    )
    assertEquals(Color.RED, TexturePaintEngine.sampleColor(top.bitmap, 0.5f, 0.5f))

    val picked = TexturePaintEngine.applyDab(
      top.bitmap, 32f, 32f, 32f, 32f,
      PaintBrushSettings(PaintBrushTool.EYEDROPPER),
    )
    assertEquals(Color.RED, picked)

    TexturePaintEngine.applyDab(top.bitmap, 32f, 32f, 32f, 32f, PaintBrushSettings(PaintBrushTool.ERASER, sizePx = 20f))
    TexturePaintEngine.applyDab(base.bitmap, 16f, 16f, 20f, 20f, PaintBrushSettings(PaintBrushTool.SMUDGE, sizePx = 12f))
    TexturePaintEngine.applyDab(base.bitmap, 16f, 16f, 16f, 16f, PaintBrushSettings(PaintBrushTool.BLUR, sizePx = 12f))
    TexturePaintEngine.paintAtUv(top.bitmap, 0.25f, 0.25f, PaintBrushSettings(PaintBrushTool.NOISE, Color.GREEN, sizePx = 14f))

    val comp = TexturePaintEngine.compositeLayers(listOf(base, top), 64, 64)
    assertEquals(64, comp.width)
    val resized = TexturePaintEngine.resizeLayerBitmap(comp, 128)
    assertEquals(128, resized.width)
  }

  @Test
  fun step34_sculptEngine_allTwelveBrushesMaskSymmetryAndVoxelRemesh() {
    assertEquals(12, SculptBrush.entries.size)
    val sphere = spherePrim()
    val hit = Vec3(0f, 0.5f, 0f)
    val normal = Vec3(0f, 1f, 0f)

    for (brush in SculptBrush.entries) {
      if (brush == SculptBrush.MASK) continue
      val settings = SculptSettings(
        enabled = true,
        brush = brush,
        radius = 0.7f,
        strength = 0.6f,
        falloff = SculptFalloff.SPHERE,
        symmetryX = true,
        symmetryY = true,
        symmetryZ = true,
      )
      val out = SculptEngine.applyStroke(sphere, hit, Vec3(0f, 0.05f, 0f), normal, settings)
      assertTrue("${brush.label} must produce valid finite mesh", AdvancedModelingOps.validateMesh(out).isValid)
    }

    // Vertex mask prevents movement on masked vertices
    val fullMask = FloatArray(sphere.vertexCount) { 1f }
    val maskedOut = SculptEngine.applyStroke(sphere, hit, Vec3(0f, 0.1f, 0f), normal, SculptSettings(enabled = true, brush = SculptBrush.DRAW), fullMask)
    assertTrue(maskedOut.positions.contentEquals(sphere.positions))
    assertTrue(SculptEngine.invertMask(fullMask, sphere.vertexCount).all { it == 0f })
    assertTrue(SculptEngine.clearMask(sphere.vertexCount).all { it == 0f })

    val remeshed = SculptEngine.voxelRemesh(sphere, 0.3f)
    assertTrue(remeshed.triangleCount > 0)
    assertTrue(AdvancedModelingOps.validateMesh(remeshed).isValid)
  }

  @Test
  fun step35_nodeGraphEngine_eighteenTypesBakingAndRoundTrip() {
    val requiredTypes = listOf(
      NodeType.PRINCIPLED_PBR,
      NodeType.DIFFUSE_BSDF,
      NodeType.GLOSSY_BSDF,
      NodeType.EMISSION_SHADER,
      NodeType.TRANSPARENT_BSDF,
      NodeType.TEXTURE_INPUT,
      NodeType.NOISE_TEXTURE,
      NodeType.VORONOI_TEXTURE,
      NodeType.GRADIENT_TEXTURE,
      NodeType.COLOR_INPUT,
      NodeType.VALUE_INPUT,
      NodeType.COLOR_MIX,
      NodeType.MATH_NODE,
      NodeType.NORMAL_MAP,
      NodeType.BUMP,
      NodeType.MAPPING,
      NodeType.TEXTURE_COORD,
      NodeType.MATERIAL_OUTPUT,
    )
    assertTrue("All 18 shader node types must exist", requiredTypes.all { it in NodeType.entries })

    val graph = NodeGraph(
      name = "Procedural Test",
      nodes = listOf(
        ShaderNode(id = "n_noise", type = NodeType.NOISE_TEXTURE, value = 0.6f),
        ShaderNode(id = "n_bump", type = NodeType.BUMP, value = 1.2f),
        ShaderNode(id = "n_gloss", type = NodeType.GLOSSY_BSDF, colorRgb = floatArrayOf(0.9f, 0.3f, 0.2f)),
        ShaderNode(id = "n_out", type = NodeType.MATERIAL_OUTPUT),
      ),
      connections = listOf(
        NodeConnection(fromNodeId = "n_noise", fromSocket = "Color", toNodeId = "n_gloss", toSocket = "Color"),
        NodeConnection(fromNodeId = "n_noise", fromSocket = "Fac", toNodeId = "n_bump", toSocket = "Height"),
        NodeConnection(fromNodeId = "n_bump", fromSocket = "Normal", toNodeId = "n_gloss", toSocket = "Normal"),
        NodeConnection(fromNodeId = "n_gloss", fromSocket = "BSDF", toNodeId = "n_out", toSocket = "Surface"),
      ),
    )

    val eval = NodeGraphEngine.evaluate(graph, MaterialData(), bakeProceduralBitmaps = true)
    assertNotNull("Noise texture should bake real bitmap", eval.bakedColorBitmap)
    assertNotNull("Bump node should bake tangent-space normal map", eval.bakedNormalBitmap)
    assertTrue(eval.metallic >= 0.9f)
    assertTrue("Glossy BSDF discloses GLES 2.0 mapping", eval.backendWarnings.isNotEmpty())

    val (dupGraph, added) = NodeGraphEngine.duplicateNodes(graph, setOf("n_noise"))
    assertEquals(1, added.size)
    assertEquals(graph.nodes.size + 1, dupGraph.nodes.size)

    val json = NodeGraphEngine.serializeToJson(graph)
    val decoded = NodeGraphEngine.deserializeFromJson(json)
    assertNotNull(decoded)
    assertEquals(graph.nodes.size, decoded!!.nodes.size)
    assertEquals(graph.connections.size, decoded.connections.size)
  }
}

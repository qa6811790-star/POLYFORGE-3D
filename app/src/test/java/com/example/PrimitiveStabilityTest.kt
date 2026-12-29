package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ai3d.Ai3DFormat
import com.example.engine.ai3d.Ai3DGeneratedAsset
import com.example.engine.diagnostics.CrashLogger
import com.example.engine.gltf.GltfImportResult
import com.example.engine.math.AABB
import com.example.engine.math.Mat4
import com.example.engine.math.Ray
import com.example.engine.math.Vec3
import com.example.engine.modeling.MeshEditor
import com.example.engine.nodes.NodeConnection
import com.example.engine.nodes.NodeGraph
import com.example.engine.nodes.NodeGraphEngine
import com.example.engine.nodes.NodeType
import com.example.engine.nodes.ShaderNode
import com.example.engine.physics.PhysicsBodySettings
import com.example.engine.physics.PhysicsBodyType
import com.example.engine.physics.PhysicsWorld
import com.example.engine.physics.PhysicsWorldSettings
import com.example.engine.scene.MaterialData
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.ObjectType
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.ProjectRecoveryManager
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneManager
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SceneProjectBundle
import com.example.engine.scene.SelectionMode
import com.example.engine.scene.StudioSceneSlot
import com.example.engine.scene.Transform
import com.example.engine.sculpt.SculptBrush
import com.example.engine.sculpt.SculptEngine
import com.example.engine.sculpt.SculptSettings
import com.example.ui.viewmodel.StudioViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrimitiveStabilityTest {

  private fun assertPrimitiveValid(name: String, prim: MeshPrimitive) {
    assertTrue("$name vertexCount must be > 0", prim.vertexCount > 0)
    assertTrue("$name triangleCount must be > 0", prim.triangleCount > 0)
    assertEquals("$name indices must be multiple of 3", 0, prim.indices.size % 3)
    assertEquals("$name positions must match vertexCount*3", prim.vertexCount * 3, prim.positions.size)
    assertEquals("$name normals must match vertexCount*3", prim.vertexCount * 3, prim.normals.size)
    prim.uvs?.let { uvs ->
      assertEquals("$name uvs must match vertexCount*2", prim.vertexCount * 2, uvs.size)
      for (u in uvs) assertTrue("$name UV must be finite", u.isFinite())
    }
    for (p in prim.positions) assertTrue("$name position must be finite", p.isFinite())
    var i = 0
    while (i + 2 < prim.normals.size) {
      val nx = prim.normals[i]; val ny = prim.normals[i + 1]; val nz = prim.normals[i + 2]
      assertTrue("$name normal must be finite", nx.isFinite() && ny.isFinite() && nz.isFinite())
      val len = sqrt(nx * nx + ny * ny + nz * nz)
      assertTrue("$name normal must be unit length (got $len)", len in 0.95f..1.05f)
      i += 3
    }
    for (idx in prim.indices) {
      assertTrue("$name index $idx out of range 0 until ${prim.vertexCount}", idx in 0 until prim.vertexCount)
    }
    assertTrue("$name AABB must be valid and finite", prim.bounds.isValid)
    val edges = prim.uniqueEdges()
    assertTrue("$name uniqueEdges must be non-empty", edges.isNotEmpty())
    for (e in edges) {
      assertTrue("$name edge.a out of range", e.a in 0 until prim.vertexCount)
      assertTrue("$name edge.b out of range", e.b in 0 until prim.vertexCount)
    }
  }

  @Test
  fun allSupportedPrimitivesHaveValidTopologyBuffersAndBounds() {
    for (kind in PrimitiveKind.entries) {
      val prim = PrimitiveGeometry.createPrimitive(kind, "mat_test")
      assertPrimitiveValid(kind.name, prim)
    }
  }

  @Test
  fun extremeAndDegeneratePrimitiveParametersProduceValidGeometry() {
    assertPrimitiveValid("cube_zero", PrimitiveGeometry.createCube(0f))
    assertPrimitiveValid("cube_nan", PrimitiveGeometry.createCube(Float.NaN))
    assertPrimitiveValid("cube_neg", PrimitiveGeometry.createCube(-3f))

    assertPrimitiveValid("sphere_zero", PrimitiveGeometry.createSphere(0f, 0, 0))
    assertPrimitiveValid("sphere_nan", PrimitiveGeometry.createSphere(Float.NaN, -5, 1))
    assertPrimitiveValid("sphere_inf", PrimitiveGeometry.createSphere(Float.POSITIVE_INFINITY, 200, 300))

    assertPrimitiveValid("cylinder_zero", PrimitiveGeometry.createCylinder(0f, 0f, 0))
    assertPrimitiveValid("cylinder_neg", PrimitiveGeometry.createCylinder(-2f, -4f, -1))
    assertPrimitiveValid("cylinder_nan", PrimitiveGeometry.createCylinder(Float.NaN, Float.NEGATIVE_INFINITY, 2))

    assertPrimitiveValid("cone_height_zero", PrimitiveGeometry.createCone(1.5f, 0f, 0))
    assertPrimitiveValid("cone_nan", PrimitiveGeometry.createCone(Float.NaN, Float.NaN, -10))
    assertPrimitiveValid("cone_neg", PrimitiveGeometry.createCone(-1f, -2f, 2))

    assertPrimitiveValid("torus_zero", PrimitiveGeometry.createTorus(0f, 0f, 0, 0))
    assertPrimitiveValid("torus_nan", PrimitiveGeometry.createTorus(Float.NaN, Float.POSITIVE_INFINITY, -3, 1))

    assertPrimitiveValid("plane_zero", PrimitiveGeometry.createPlane(0f, 0f))
    assertPrimitiveValid("plane_nan", PrimitiveGeometry.createPlane(Float.NaN, -5f))
  }

  @Test
  fun highPolygonCircularMeshesStayBoundedAndValid() {
    val sphere = PrimitiveGeometry.createSphere(0.8f, 64, 64)
    val torus = PrimitiveGeometry.createTorus(0.9f, 0.3f, 70, 70)
    assertPrimitiveValid("sphere_hi", sphere)
    assertPrimitiveValid("torus_hi", torus)
    assertTrue("capped uniqueEdges must not exceed limit", torus.uniqueEdges(500).size <= 500)
    // Extruding all faces of a high-poly mesh exceeding the triangle cap (9,800 * 7 = 68,600 > 60,000) returns the original safely.
    val (unchanged, newSel) = MeshEditor.extrudeFaces(torus, emptySet(), 0.2f)
    assertTrue(newSel.isEmpty())
    assertEquals(torus.id, unchanged.id)
  }

  @Test
  fun viewModelLifecycleCreateSelectTransformEditAndDeleteAllPrimitives() {
    val vm = StudioViewModel()

    val createdIds = mutableListOf<String>()
    for (kind in PrimitiveKind.entries) {
      vm.addPrimitive(kind)
      val selId = vm.uiState.value.selectedObjectId
      assertNotNull("Expected selected object after adding $kind", selId)
      createdIds.add(selId!!)
      assertNull("Unexpected error dialog after adding $kind", vm.uiState.value.errorDialogMessage)

      // Repeated select / deselect cycle
      vm.selectObject(null)
      assertNull(vm.uiState.value.selectedObjectId)
      vm.selectObject(selId)
      assertEquals(selId, vm.uiState.value.selectedObjectId)

      // Move / Rotate / Scale
      val moved = Transform(
        position = Vec3(1.2f, 0.8f, -0.5f),
        rotationDeg = Vec3(15f, 45f, 10f),
        scale = Vec3(1.3f, 0.9f, 1.1f),
      )
      vm.updateObjectTransform(selId, moved, recordUndoImmediately = true)
      val afterTransform = vm.uiState.value.sceneData.findObject(selId)!!.transform
      assertEquals(1.2f, afterTransform.position.x, 1e-4f)

      // Object <-> Vertex <-> Edge <-> Face mode switching + selectAll + clear
      for (mode in listOf(SelectionMode.VERTEX, SelectionMode.EDGE, SelectionMode.FACE, SelectionMode.OBJECT)) {
        vm.setSelectionMode(mode)
        vm.selectAllSubElements()
        vm.clearSubSelection()
      }

      // Modeling ops on a single selected face (safe for circular meshes too)
      vm.setSelectionMode(SelectionMode.FACE)
      vm.toggleFaceSelection(0)
      vm.extrudeSelected(0.15f)
      vm.insetSelected(0.2f)
      vm.bevelSelected(0.15f, 0.08f)
      vm.setSelectionMode(SelectionMode.OBJECT)
      val editedPrim = vm.uiState.value.sceneData.findObject(selId)?.primitives?.firstOrNull()
      assertNotNull(editedPrim)
      assertPrimitiveValid("${kind.name}_edited", editedPrim!!)
    }

    // Rapid tapping add/select/delete across circular primitives
    val rapidKinds = listOf(PrimitiveKind.SPHERE, PrimitiveKind.TORUS, PrimitiveKind.CYLINDER, PrimitiveKind.CONE)
    repeat(12) { i ->
      val kind = rapidKinds[i % rapidKinds.size]
      vm.addPrimitive(kind)
      val id = vm.uiState.value.selectedObjectId!!
      vm.selectObject(null)
      vm.selectObject(id)
      if (i % 2 == 0) vm.deleteObject(id)
    }
    assertTrue("Scene should retain objects after rapid operations", vm.uiState.value.sceneData.objects.isNotEmpty())
  }

  @Test
  fun meshEditorAndSculptEngineHandleCorruptedBuffersAndAllCircularPrimitives() {
    val rayOrigin = Vec3(0f, 0.5f, 5f)
    val ray = Ray(rayOrigin, Vec3(0f, 0f, -1f))
    val identity = Mat4.identity()

    for (kind in PrimitiveKind.entries) {
      val prim = PrimitiveGeometry.createPrimitive(kind)
      // Face picking should never crash even if a primitive misses the ray
      MeshEditor.pickTriangleFace(ray, prim, identity)

      // Sculpt stroke across all brushes
      val hit = Vec3(0f, 0f, 0.5f)
      for (brush in SculptBrush.entries) {
        val sculpted = SculptEngine.applyStroke(
          prim = prim,
          localHit = hit,
          localDelta = Vec3(0.05f, 0.02f, 0.01f),
          localHitNormal = Vec3(0f, 0f, 1f),
          settings = SculptSettings(enabled = true, brush = brush, radius = 0.7f, strength = 0.4f),
        )
        assertPrimitiveValid("${kind.name}_sculpt_${brush.name}", sculpted)
      }
    }

    // Corrupted mesh with NaN vertex, short normals, and negative/out-of-range indices
    val corrupt = MeshPrimitive(
      id = "corrupt_mesh",
      positions = floatArrayOf(0f, 0f, 0f, Float.NaN, 1f, 0f, 0f, 0f, 1f),
      normals = floatArrayOf(0f, 1f),
      uvs = floatArrayOf(0f),
      indices = intArrayOf(0, 1, 2, -1, 0, 99),
    )
    assertTrue(corrupt.uniqueEdges().isNotEmpty())
    assertNull("pickTriangleFace on corrupt triangle should not crash", MeshEditor.pickTriangleFace(ray, corrupt, identity))
    val sculptedCorrupt = SculptEngine.applyStroke(
      prim = corrupt,
      localHit = Vec3.ZERO,
      localDelta = Vec3(0.1f, 0f, 0f),
      localHitNormal = Vec3.UP,
      settings = SculptSettings(enabled = true, brush = SculptBrush.SMOOTH, radius = 2f, strength = 0.5f),
    )
    assertEquals(3, sculptedCorrupt.vertexCount)
    val subCorrupt = SculptEngine.subdivideUniform(corrupt, maxVertices = 100)
    assertTrue(subCorrupt.vertexCount >= 3)
  }

  @Test
  fun aabbIgnoresNonFiniteCoordinates() {
    val box = AABB.fromPositions(floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, 0f, -1f, -2f, -3f, 2f, 3f, 4f))
    assertTrue(box.isValid)
    assertEquals(-1f, box.min.x, 1e-5f)
    assertEquals(4f, box.max.z, 1e-5f)

    val allInf = AABB(Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY), Vec3(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY))
    assertFalse(allInf.isValid)
  }

  @Test
  fun sceneSerializationAndAtomicRecoveryRoundTripPreserveAllPrimitives() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val objects = PrimitiveKind.entries.mapIndexed { idx, kind ->
      val matId = "mat_$idx"
      SceneObject(
        id = "obj_$idx",
        name = kind.name,
        type = ObjectType.MESH,
        transform = Transform(position = Vec3(idx.toFloat(), 0.5f, 0f)),
        primitives = listOf(PrimitiveGeometry.createPrimitive(kind, matId)),
        primitiveKind = kind,
        materialId = matId,
      )
    }
    val mats = PrimitiveKind.entries.indices.associate { idx ->
      val id = "mat_$idx"
      id to MaterialData(id = id, name = "Mat $idx")
    }
    val scene = SceneData(objects = objects, materials = mats)
    val bundle = SceneProjectBundle(
      projectName = "AllPrimitivesTest",
      activeSceneId = "scn_1",
      scenes = listOf(StudioSceneSlot(id = "scn_1", name = "Main", sceneData = scene)),
    )

    val json = SceneManager.serializeBundle(bundle)
    val decoded = SceneManager.deserializeBundle(json)
    assertNotNull(decoded)
    assertEquals(PrimitiveKind.entries.size, decoded!!.scenes.first().sceneData.objects.size)
    for (obj in decoded.scenes.first().sceneData.objects) {
      assertPrimitiveValid("roundtrip_${obj.name}", obj.primitives.first())
    }

    val saveRes = ProjectRecoveryManager.saveProjectWithBackup(app, bundle, createVersion = false)
    assertTrue(saveRes.isSuccess)
    val savedFile = saveRes.getOrThrow()
    val listed = SceneManager.listSavedProjects(app)
    assertTrue("Saved v2 project should appear in listSavedProjects", listed.any { it.fileName == savedFile.name && it.objectCount == PrimitiveKind.entries.size })
    val loaded = SceneManager.loadBundleFromStorage(app, savedFile.name)
    assertTrue("Expected v2 project to load via SceneManager.loadBundleFromStorage", loaded.isSuccess)
    assertEquals(PrimitiveKind.entries.size, loaded.getOrThrow().scenes.first().sceneData.objects.size)
    savedFile.delete()
  }

  @Test
  fun physicsAndNodeGraphHandleCorruptedIndicesAndShortColorArrays() {
    val corruptPrim = MeshPrimitive(
      id = "phys_corrupt",
      positions = floatArrayOf(0f, 1f, 0f, 1f, 1f, 0f, 0f, 1f, 1f),
      normals = floatArrayOf(0f, 1f),
      uvs = null,
      indices = intArrayOf(0, 1, 2, -5, 1, 999),
    )
    val obj = SceneObject(id = "cloth_obj", name = "Cloth", type = ObjectType.MESH, primitives = listOf(corruptPrim))
    val scene = SceneData(objects = listOf(obj))
    val world = PhysicsWorld()
    val stepped = world.step(
      scene = scene,
      bodySettings = mapOf("cloth_obj" to PhysicsBodySettings(type = PhysicsBodyType.CLOTH)),
      world = PhysicsWorldSettings(running = true),
      dtSec = 0.016f,
    )
    assertEquals(1, stepped.objects.size)

    val cNode = ShaderNode(id = "c1", type = NodeType.COLOR_INPUT, colorRgb = floatArrayOf(0.5f))
    val outNode = ShaderNode(id = "out", type = NodeType.MATERIAL_OUTPUT)
    val graph = NodeGraph(
      name = "ShortColorTest",
      nodes = listOf(cNode, outNode),
      connections = listOf(NodeConnection(fromNodeId = "c1", fromSocket = "Color", toNodeId = "out", toSocket = "Base Color")),
    )
    val eval = NodeGraphEngine.evaluate(graph, MaterialData(id = "m1", baseColor = floatArrayOf(0.4f), emissive = floatArrayOf()))
    assertEquals(4, eval.baseColor.size)
    assertEquals(3, eval.emissive.size)
    val displaced = NodeGraphEngine.applyGeometryDisplacement(corruptPrim, 0.2f, 2f)
    assertEquals(corruptPrim.id, displaced.id)
  }

  @Test
  fun crashLoggerWritesAndPrunesDiagnosticReports() {
    val tmpDir = File(ApplicationProvider.getApplicationContext<Application>().cacheDir, "test_crash_logs_${System.nanoTime()}")
    tmpDir.mkdirs()
    try {
      repeat(14) { idx ->
        CrashLogger.writeCrashReport(tmpDir, Thread.currentThread(), RuntimeException("test_$idx"))
        Thread.sleep(2)
      }
      val remaining = tmpDir.listFiles { f -> f.isFile && f.name.endsWith(".txt") } ?: emptyArray()
      assertTrue("Expected log rotation to cap files at <= 10, got ${remaining.size}", remaining.size <= 10)
      assertTrue(remaining.last().readText().contains("POLYFORGE Diagnostic Report"))
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun spherePrimitiveArrayGenerationProducesExactTopologyAndUnitUvs() {
    val sphere = PrimitiveGeometry.createSphere(0.6f, 20, 32, "mat_sphere")
    assertPrimitiveValid("sphere_default", sphere)
    assertEquals(21 * 33, sphere.vertexCount)
    assertEquals(20 * 32 * 2, sphere.triangleCount)
    assertEquals("mat_sphere", sphere.materialId)
    val uvs = sphere.uvs!!
    assertEquals(sphere.vertexCount * 2, uvs.size)
    for (uv in uvs) {
      assertTrue("Sphere UV out of [0,1]: $uv", uv in 0f..1f)
    }
  }

  @Test
  fun transformSelectedUvsSanitizesNullShortNaNAndInfiniteUvsWithUniqueIds() {
    val vm = StudioViewModel()
    val positions = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)
    val normals = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f)
    val indices = intArrayOf(0, 1, 2)
    val cases = listOf<FloatArray?>(
      null,
      floatArrayOf(0.5f),
      floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 1e9f, -1e9f, 0.25f),
    )
    val ops = listOf("BOX_PROJECT", "ROTATE_90", "FLIP_U", "FLIP_V", "SCALE_UP", "SCALE_DOWN")

    cases.forEachIndexed { caseIdx, badUvs ->
      val objId = "uv_san_$caseIdx"
      val prim = MeshPrimitive(
        id = "prim_uv_$caseIdx",
        positions = positions.copyOf(),
        normals = normals.copyOf(),
        uvs = badUvs?.copyOf(),
        indices = indices.copyOf(),
      )
      val obj = SceneObject(
        id = objId,
        name = "BadUvMesh$caseIdx",
        type = ObjectType.MESH,
        primitives = listOf(prim),
      )
      val importResult = GltfImportResult.Success(
        rootObjectId = objId,
        fileName = "uv_case_$caseIdx.glb",
        objects = listOf(obj),
        materials = emptyMap(),
        textures = emptyMap(),
        animations = emptyList(),
        skins = emptyMap(),
        worldBounds = prim.bounds,
        vertexCount = prim.vertexCount,
        triangleCount = prim.triangleCount,
        materialCount = 0,
        textureCount = 0,
      )
      vm.importAi3DToScene(
        Ai3DGeneratedAsset(
          jobId = "job_$caseIdx",
          prompt = "uv test",
          format = Ai3DFormat.GLB,
          modelBytes = ByteArray(0),
          fileName = "uv_case_$caseIdx.glb",
          importResult = importResult,
          previewThumbnail = null,
        ),
      )

      val seenIds = mutableSetOf<String>()
      for (op in ops) {
        vm.transformSelectedUvs(op)
        val updated = vm.uiState.value.selectedObject!!.primitives.first()
        assertTrue("Expected unique primitive ID for case $caseIdx op $op", seenIds.add(updated.id))
        val outUvs = updated.uvs!!
        assertEquals(prim.vertexCount * 2, outUvs.size)
        for (v in outUvs) {
          assertTrue("UV must be finite for case $caseIdx op $op (got $v)", v.isFinite())
          assertTrue("UV must be clamped within [-10000, 10000] (got $v)", v in -10000f..10000f)
        }
      }
    }
  }
}

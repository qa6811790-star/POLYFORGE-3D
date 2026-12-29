package com.example

import com.example.engine.math.Vec3
import com.example.engine.modeling.MeshModifiers
import com.example.engine.modeling.MirrorAxis
import com.example.engine.modeling.ModifierKind
import com.example.engine.modeling.ModifierParams
import com.example.engine.scene.ImageImportMode
import com.example.engine.scene.ImagePlaneSettings
import com.example.engine.scene.InterfaceMode
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.SceneCollection
import com.example.engine.scene.SceneManager
import com.example.engine.scene.SceneProjectBundle
import com.example.engine.scene.SnapMode
import com.example.engine.scene.StudioSceneSlot
import com.example.engine.scene.TransformSpace
import com.example.engine.scene.ViewportProjectionMode
import com.example.engine.workspace.EditorType
import com.example.engine.workspace.PropertiesSubTab
import com.example.engine.workspace.SplitOrientation
import com.example.engine.workspace.WorkspaceManager
import com.example.engine.workspace.WorkspaceType
import com.example.ui.viewmodel.StudioViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WorkspaceDesktopAndViewportTest {

  @Test
  fun allTenWorkspacesPreserveSceneSelectionFrameAndDirtyState() {
    val vm = StudioViewModel()
    vm.addPrimitive(PrimitiveKind.CUBE)
    val selectedId = vm.uiState.value.selectedObjectId
    val objectCount = vm.uiState.value.sceneData.objects.size
    vm.scrubFrame(17f)
    val dirtyBefore = vm.uiState.value.hasUnsavedChanges
    assertNotNull(selectedId)
    assertTrue(dirtyBefore)

    for (ws in WorkspaceType.entries) {
      vm.selectWorkspace(ws, isWideScreen = true)
      val st = vm.uiState.value
      assertEquals("Active workspace should match", ws, st.activeWorkspace)
      assertEquals("Object count must survive workspace switch", objectCount, st.sceneData.objects.size)
      assertEquals("Selection must survive workspace switch", selectedId, st.selectedObjectId)
      assertEquals("Timeline frame must survive workspace switch", 17f, st.currentFrame, 0.001f)
      assertTrue("Unsaved flag must survive workspace switch", st.hasUnsavedChanges)
    }
    assertEquals(10, WorkspaceType.entries.size)
    assertEquals(10, EditorType.entries.size)
    assertTrue(EditorType.entries.contains(EditorType.VIDEO_SEQUENCER))
  }

  @Test
  fun workspaceLayoutSerializeDeserializeAndNamedPresetsRoundTrip() {
    val ctx = RuntimeEnvironment.getApplication()
    val defaults = WorkspaceManager.allDefaults(isWideScreen = true).toMutableMap()
    defaults[WorkspaceType.MODELING] = defaults[WorkspaceType.MODELING]!!.copy(
      primaryEditor = EditorType.VIEWPORT_3D,
      secondaryEditor = EditorType.VIDEO_SEQUENCER,
      splitOrientation = SplitOrientation.HORIZONTAL,
      splitFraction = 0.64f,
      propertiesSubTab = PropertiesSubTab.MODIFIERS,
      leftToolbarVisible = false,
      rightPanelVisible = true,
      rightPanelWidthDp = 332f,
      timelineHeightDp = 210f,
    )

    val json = WorkspaceManager.serialize(WorkspaceType.MODELING, defaults)
    val restored = WorkspaceManager.deserialize(json, isWideScreen = true)
    assertNotNull(restored)
    val (active, map) = restored!!
    assertEquals(WorkspaceType.MODELING, active)
    val modCfg = map[WorkspaceType.MODELING]!!
    assertEquals(EditorType.VIDEO_SEQUENCER, modCfg.secondaryEditor)
    assertEquals(SplitOrientation.HORIZONTAL, modCfg.splitOrientation)
    assertEquals(0.64f, modCfg.splitFraction, 0.001f)
    assertEquals(PropertiesSubTab.MODIFIERS, modCfg.propertiesSubTab)
    assertFalse(modCfg.leftToolbarVisible)
    assertEquals(332f, modCfg.rightPanelWidthDp, 0.1f)
    assertEquals(210f, modCfg.timelineHeightDp, 0.1f)

    assertTrue(WorkspaceManager.saveNamedLayout(ctx, "My Dual Pane", WorkspaceType.MODELING, defaults))
    assertTrue(WorkspaceManager.listNamedLayouts(ctx).contains("My Dual Pane"))
    val named = WorkspaceManager.loadNamedLayout(ctx, "My Dual Pane", isWideScreen = true)
    assertNotNull(named)
    assertEquals(WorkspaceType.MODELING, named!!.first)
    assertTrue(WorkspaceManager.deleteNamedLayout(ctx, "My Dual Pane"))
    assertFalse(WorkspaceManager.listNamedLayouts(ctx).contains("My Dual Pane"))

    // Reset restores default config
    val vm = StudioViewModel()
    vm.selectWorkspace(WorkspaceType.MODELING, isWideScreen = true)
    vm.setRightPanelWidthDp(399f)
    vm.resetWorkspaceLayout(ctx, isWideScreen = true)
    assertEquals(276f, vm.uiState.value.activeWorkspaceConfig.rightPanelWidthDp, 0.1f)
  }

  @Test
  fun allFiveRealMeshModifiersProduceValidExpandedGeometry() {
    val cube = com.example.engine.scene.SceneObject(
      id = "cube_test",
      name = "CubeTest",
      type = com.example.engine.scene.ObjectType.MESH,
      primitives = listOf(PrimitiveGeometry.createPrimitive(PrimitiveKind.CUBE, materialId = "mat_default")),
    )
    val baseTris = cube.triangleCount
    val baseVerts = cube.vertexCount

    for (kind in ModifierKind.entries) {
      val result = MeshModifiers.apply(
        cube,
        kind,
        ModifierParams(
          mirrorAxis = MirrorAxis.X,
          bevelWidth = 0.08f,
          solidifyThickness = 0.08f,
          arrayCount = 3,
          arrayOffset = Vec3(2.0f, 0f, 0f),
        ),
      )
      assertTrue("Modifier $kind should succeed: ${result.exceptionOrNull()}", result.isSuccess)
      val out = result.getOrThrow()
      assertTrue("Modifier $kind must keep finite positions", out.primitives.all { p -> p.positions.all { it.isFinite() } })
      when (kind) {
        ModifierKind.SUBDIVISION -> assertEquals(baseTris * 4, out.triangleCount)
        ModifierKind.BEVEL -> assertTrue(out.vertexCount >= baseVerts && out.triangleCount >= baseTris)
        ModifierKind.MIRROR -> assertEquals(baseTris * 2, out.triangleCount)
        ModifierKind.SOLIDIFY -> assertTrue(out.triangleCount >= baseTris * 2)
        ModifierKind.ARRAY -> assertEquals(baseTris * 3, out.triangleCount)
      }
    }

    // Non-mesh object must fail cleanly
    val cam = com.example.engine.scene.SceneObject(
      id = "cam_test",
      name = "Cam",
      type = com.example.engine.scene.ObjectType.CAMERA,
    )
    assertTrue(MeshModifiers.apply(cam, ModifierKind.MIRROR).isFailure)
  }

  @Test
  fun uvTransformsMutateActualMeshUvCoordinates() {
    val vm = StudioViewModel()
    vm.addPrimitive(PrimitiveKind.CUBE)
    val id = vm.uiState.value.selectedObjectId!!
    val before = vm.uiState.value.sceneData.findObject(id)!!.primitives.first().uvs!!.copyOf()

    vm.transformSelectedUvs("FLIP_U")
    val afterFlipU = vm.uiState.value.sceneData.findObject(id)!!.primitives.first().uvs!!
    assertEquals(1f - before[0], afterFlipU[0], 0.0001f)

    vm.transformSelectedUvs("BOX_PROJECT")
    vm.transformSelectedUvs("ROTATE_90")
    vm.transformSelectedUvs("FLIP_V")
    vm.transformSelectedUvs("SCALE_UP")
    vm.transformSelectedUvs("SCALE_DOWN")
    val finalUvs = vm.uiState.value.sceneData.findObject(id)!!.primitives.first().uvs!!
    assertTrue(finalUvs.all { it.isFinite() })
  }

  @Test
  fun nestedCollectionsHideFromRenderAndImagePlaneSerializeRoundTrip() {
    val plane = com.example.engine.scene.SceneObject(
      id = "plane_ref_test",
      name = "RefPlane",
      type = com.example.engine.scene.ObjectType.MESH,
      primitives = listOf(PrimitiveGeometry.createPrimitive(PrimitiveKind.PLANE, materialId = "mat_default")),
      hideFromRender = true,
      imagePlaneSettings = ImagePlaneSettings(
        mode = ImageImportMode.REFERENCE,
        sourceName = "turnaround.png",
        mimeType = "image/png",
        originalWidth = 1280,
        originalHeight = 720,
        decodedWidth = 1024,
        decodedHeight = 576,
        opacity = 0.65f,
        hasAlpha = true,
      ),
    )
    val baseScene = PrimitiveGeometry.createDefaultScene()
    val sceneWithPlane = baseScene.copy(objects = baseScene.objects + plane)
    val toggled = SceneManager.toggleObjectHideFromRender(sceneWithPlane, plane.id)
    assertFalse(toggled.findObject(plane.id)!!.hideFromRender)
    val reToggled = SceneManager.toggleObjectHideFromRender(toggled, plane.id)
    assertTrue(reToggled.findObject(plane.id)!!.hideFromRender)

    val rootCol = SceneCollection(id = "col_root", name = "Props", objectIds = setOf(plane.id))
    val childCol = SceneCollection(id = "col_child", name = "Refs", parentCollectionId = "col_root", expanded = false)
    val bundle = SceneProjectBundle(
      projectName = "NestedTest",
      activeSceneId = "scn_1",
      scenes = listOf(
        StudioSceneSlot(
          id = "scn_1",
          name = "Main",
          sceneData = reToggled,
          collections = listOf(rootCol, childCol),
        ),
      ),
    )

    val raw = SceneManager.serializeBundle(bundle)
    val parsed = SceneManager.deserializeBundle(raw)
    assertNotNull(parsed)
    val slot = parsed!!.scenes.first()
    val parsedChild = slot.collections.firstOrNull { it.id == "col_child" }
    assertNotNull(parsedChild)
    assertEquals("col_root", parsedChild!!.parentCollectionId)
    assertFalse(parsedChild.expanded)

    val parsedPlane = slot.sceneData.findObject(plane.id)
    assertNotNull(parsedPlane)
    assertTrue(parsedPlane!!.hideFromRender)
    assertNotNull(parsedPlane.imagePlaneSettings)
    assertEquals(ImageImportMode.REFERENCE, parsedPlane.imagePlaneSettings!!.mode)
    assertEquals("turnaround.png", parsedPlane.imagePlaneSettings!!.sourceName)
    assertEquals(0.65f, parsedPlane.imagePlaneSettings!!.opacity, 0.001f)
    assertTrue(parsedPlane.imagePlaneSettings!!.hasAlpha)
  }

  @Test
  fun viewportSettingsDesktopModeAndShortcutsWorkWithoutCrash() {
    val vm = StudioViewModel()
    assertEquals(InterfaceMode.AUTO, vm.uiState.value.settings.interfaceMode)
    assertFalse(vm.uiState.value.settings.autoRotateLandscapeInDesktop)

    vm.setInterfaceMode(InterfaceMode.DESKTOP)
    assertEquals(InterfaceMode.DESKTOP, vm.uiState.value.settings.interfaceMode)
    vm.setAutoRotateLandscape(true)
    assertTrue(vm.uiState.value.settings.autoRotateLandscapeInDesktop)

    vm.toggleViewportProjection()
    assertEquals(ViewportProjectionMode.ORTHOGRAPHIC, vm.uiState.value.settings.viewportProjection)
    vm.toggleViewportProjection()
    assertEquals(ViewportProjectionMode.PERSPECTIVE, vm.uiState.value.settings.viewportProjection)

    vm.setTransformSpace(TransformSpace.LOCAL)
    assertEquals(TransformSpace.LOCAL, vm.uiState.value.settings.transformSpace)

    vm.setSnapMode(SnapMode.VERTEX)
    assertEquals(SnapMode.VERTEX, vm.uiState.value.settings.snapMode)
    assertTrue(vm.uiState.value.settings.snapToGrid)

    vm.setSnapMode(SnapMode.OFF)
    assertFalse(vm.uiState.value.settings.snapToGrid)

    vm.toggleBoxSelectMode()
    assertTrue(vm.uiState.value.isBoxSelectActive)
    vm.selectObjectsInBox(emptySet())
    assertFalse(vm.uiState.value.isBoxSelectActive)
    assertNull(vm.uiState.value.boxSelectRect)

    vm.addPrimitive(PrimitiveKind.SPHERE)
    vm.setCursor3DToSelected()
    vm.resetCursor3D()
    assertEquals(Vec3.ZERO, vm.uiState.value.settings.cursor3DPos)

    vm.deselectAll()
    assertNull(vm.uiState.value.selectedObjectId)
  }
}

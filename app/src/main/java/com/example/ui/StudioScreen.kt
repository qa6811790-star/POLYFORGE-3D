package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.gl.ViewportSurface
import com.example.engine.gltf.GltfLoader
import com.example.engine.universal.ModelFormat
import com.example.engine.scene.CameraPreset
import com.example.engine.scene.GizmoAxis
import com.example.engine.scene.ImageImportMode
import com.example.engine.scene.InterfaceMode
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.SelectionMode
import com.example.engine.scene.TransformTool
import com.example.engine.workspace.EditorType
import com.example.engine.workspace.WorkspaceType
import com.example.ui.components.AddMeshSheet
import com.example.ui.components.BottomTimelinePanel
import com.example.ui.components.ImportErrorDialog
import com.example.ui.components.ImportingOverlay
import com.example.engine.physics.PhysicsBodySettings
import com.example.ui.components.AnimationWorkspaceSheet
import com.example.ui.components.CharacterAnimSheet
import com.example.ui.components.ClothSimulationSheet
import com.example.ui.components.FacialAnimationSheet
import com.example.ui.components.FluidSimulationSheet
import com.example.ui.components.GeometryNodesSheet
import com.example.ui.components.HairGroomingSheet
import com.example.ui.components.LeftToolsBar
import com.example.ui.components.MaterialLibrarySheet
import com.example.ui.components.NodeEditorSheet
import com.example.ui.components.Steps46To50SheetHost
import com.example.ui.components.ProceduralGeneratorSheet
import com.example.ui.components.OrientationAxisGizmo
import com.example.ui.components.RenameTextDialog
import com.example.ui.components.RenderExportSheet
import com.example.ui.components.RightInspectorPanel
import com.example.engine.assets.AssetCategory
import com.example.engine.video.MediaTrackType
import com.example.ui.components.Ai3DGeneratorSheet
import com.example.ui.components.AssetLibrarySheet
import com.example.ui.components.CompositorSheet
import com.example.ui.components.SceneManagerSheet
import com.example.ui.components.StudioWorkspaceBar
import com.example.ui.components.VideoSequenceEditorSheet
import com.example.ui.components.ShadingModeSwitcher
import com.example.ui.components.StatusToastBanner
import com.example.ui.components.StudioSettingsSheet
import com.example.ui.components.TexturePaintDialog
import com.example.ui.components.TopStudioBar
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.components.AiConnectHubSheet
import com.example.ui.components.CommandSearchDialog
import com.example.ui.components.DesktopMenuAndWorkspaceBar
import com.example.ui.components.EditorSplitContainer
import com.example.ui.components.EmbeddedGraphEditor
import com.example.ui.components.EmbeddedImageEditor
import com.example.ui.components.EmbeddedOutlinerEditor
import com.example.ui.components.EmbeddedPropertiesEditor
import com.example.ui.components.EmbeddedShaderOrNodeEditor
import com.example.ui.components.EmbeddedUvEditor
import com.example.ui.components.EmbeddedVideoSequencer
import com.example.ui.components.MotionCaptureSheet
import com.example.ui.components.ProjectRecoverySheet
import com.example.ui.components.RecoveryPromptDialog
import com.example.ui.components.SaveRestoreLayoutDialog
import com.example.ui.components.StudioCommandItem
import com.example.ui.components.UniversalImportExportSheet
import com.example.ui.components.ViewportContextMenuDialog
import com.example.ui.components.ViewportHeaderStrip
import com.example.ui.components.ViewportStatsOverlay
import com.example.ui.viewmodel.AiConnectViewModel
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.viewmodel.StudioViewModel

@Composable
fun StudioScreen(
  viewModel: StudioViewModel = viewModel(),
  aiConnectViewModel: AiConnectViewModel = viewModel(),
) {
  val context = LocalContext.current
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val aiHubState by aiConnectViewModel.uiState.collectAsStateWithLifecycle()

  val aiHubImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) aiConnectViewModel.attachImageUri(context, uri)
  }

  // Android SAF document picker for Universal 3D models (signature-detected)
  val openModelLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) viewModel.importModel(context, uri)
  }

  // Optional SAF directory grant for resolving external .bin / .mtl / texture files
  val openDepsFolderLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree(),
  ) { treeUri ->
    if (treeUri != null) {
      try {
        context.contentResolver.takePersistableUriPermission(
          treeUri,
          android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      } catch (e: Exception) {
        android.util.Log.w("StudioScreen", "Persistable URI grant not available for folder", e)
      }
      viewModel.setImportDependencyFolder(treeUri)
    }
  }

  // Dynamic SAF exporter launcher for any enabled exportable 3D format
  val exportModelLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("*/*"),
  ) { uri ->
    if (uri != null) viewModel.startUniversalExport(context, uri)
  }

  // Zero-permission Android Photo Picker for Base Color textures & Normal Maps
  val baseTexturePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) viewModel.importTextureForMaterial(context, uri, isNormalMap = false)
  }
  val normalMapPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) viewModel.importTextureForMaterial(context, uri, isNormalMap = true)
  }
  val imagePlanePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) viewModel.importImageFromUri(context, uri, ImageImportMode.PLANE)
  }
  val refImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) viewModel.importImageFromUri(context, uri, ImageImportMode.REFERENCE)
  }
  val audioTrackPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) viewModel.setExportAudioTrack(context, uri)
  }
  // Zero-permission SAF / Photo Pickers for Steps 16, 17, and 20
  val seqVideoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) viewModel.importSequenceMedia(context, uri, MediaTrackType.VIDEO)
  }
  val seqAudioPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) viewModel.importSequenceMedia(context, uri, MediaTrackType.AUDIO)
  }
  val pendingAssetCategory = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(AssetCategory.PROP) }
  val assetModelPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) viewModel.importModelIntoAssetLibrary(context, uri, pendingAssetCategory.value)
  }
  val aiRefImagePicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) viewModel.setAi3DReferenceImage(uri)
  }
  // Zero-permission SAF launchers for Step 21 (Motion/Anim JSON) & Step 22 (Project Import/Export)
  val exportMocapTakeLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json"),
  ) { uri ->
    if (uri != null) viewModel.exportActiveMocapTakeToUri(context, uri)
  }
  val exportMocapClipLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json"),
  ) { uri ->
    if (uri != null) viewModel.exportActiveMocapClipToUri(context, uri)
  }
  val exportProjectSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json"),
  ) { uri ->
    if (uri != null) viewModel.exportProjectToSafUri(context, uri)
  }
  val importProjectSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) viewModel.importProjectFromSafUri(context, uri)
  }

  // Startup crash-recovery check & lifecycle auto-save on pause
  val lifecycleOwner = LocalLifecycleOwner.current
  LaunchedEffect(Unit) {
    viewModel.initializeSessionStorage(context)
    val cfg = context.resources.configuration
    val startWide = cfg.screenWidthDp >= 700 || cfg.screenWidthDp > cfg.screenHeightDp
    viewModel.loadWorkspaceLayouts(context, startWide)
  }
  DisposableEffect(lifecycleOwner, context) {
    val obs = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE) {
        viewModel.onAppPaused(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(obs)
    onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
  }
  // Runtime storage permission strictly for legacy Android <= 9 (API <= 28); API 29+ uses zero-permission MediaStore
  val pendingLegacySaveAction = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null) }
  val legacyWritePermLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      pendingLegacySaveAction.value?.invoke()
    } else {
      viewModel.showStatus("Storage permission denied. Allow storage access to save media on Android 9 and lower.")
    }
    pendingLegacySaveAction.value = null
  }
  val runWithStorageSave: (() -> Unit) -> Unit = { action ->
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      action()
    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
      action()
    } else {
      pendingLegacySaveAction.value = action
      legacyWritePermLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }
  }

  val launchModelPicker: () -> Unit = {
    if (!state.isImporting) {
      openModelLauncher.launch(ModelFormat.safImportMimeTypes)
    }
  }

  val launchImagePlanePicker: () -> Unit = {
    imagePlanePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
  }
  val launchRefImagePicker: () -> Unit = {
    refImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
  }
  val launchBaseTexPicker: () -> Unit = {
    baseTexturePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
  }
  val launchNormalTexPicker: () -> Unit = {
    normalMapPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
  }

  BackHandler(enabled = state.showCommandSearchDialog) {
    viewModel.setShowCommandSearchDialog(false)
  }
  BackHandler(enabled = state.showSaveLayoutDialog) {
    viewModel.setShowSaveLayoutDialog(false)
  }
  BackHandler(enabled = state.showContextMenuAt != null) {
    viewModel.setContextMenuAt(null)
  }
  BackHandler(enabled = state.isInspectorOpen) {
    viewModel.toggleInspector(open = false)
  }

  // Optional user-controlled landscape orientation for explicit Desktop Mode only
  val forceDesktopLandscape = state.settings.autoRotateLandscapeInDesktop && state.settings.interfaceMode == InterfaceMode.DESKTOP
  DisposableEffect(forceDesktopLandscape, context) {
    val activity = context.findActivity()
    if (forceDesktopLandscape) {
      activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    } else {
      activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    onDispose {
      if (forceDesktopLandscape) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      }
    }
  }

  val rootFocusRequester = remember { FocusRequester() }
  val density = LocalDensity.current
  val modalTextInputActive = state.showRenameProjectDialog ||
    state.showCommandSearchDialog ||
    state.showSaveLayoutDialog ||
    state.showAi3DGenerator ||
    aiHubState.isOpen ||
    state.showSettingsSheet ||
    state.showSceneManager ||
    state.showRecoverySheet ||
    state.showImportExportSheet

  val subSelectionCount = when (state.selectionMode) {
    SelectionMode.VERTEX -> state.selectedVertices.size
    SelectionMode.EDGE -> state.selectedEdges.size
    SelectionMode.FACE -> state.selectedFaces.size
    SelectionMode.OBJECT -> state.selectedObjectIds.size
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(StudioBgDeep)
      .focusRequester(rootFocusRequester)
      .focusable()
      .onPreviewKeyEvent { ev ->
        if (ev.type != KeyEventType.KeyDown || modalTextInputActive) return@onPreviewKeyEvent false
        val ctrl = ev.isCtrlPressed
        val shift = ev.isShiftPressed
        when {
          ctrl && shift && ev.key == Key.Z -> { viewModel.redo(); true }
          ctrl && ev.key == Key.Z -> { viewModel.undo(); true }
          shift && ev.key == Key.A -> { viewModel.setShowAddMeshSheet(true); true }
          ev.key == Key.F3 -> { viewModel.setShowCommandSearchDialog(true); true }
          !ctrl && ev.key == Key.G -> { viewModel.setTool(TransformTool.MOVE); true }
          !ctrl && ev.key == Key.R -> { viewModel.setTool(TransformTool.ROTATE); true }
          !ctrl && ev.key == Key.S -> { viewModel.setTool(TransformTool.SCALE); true }
          !ctrl && ev.key == Key.Tab -> { viewModel.toggleTabEditMode(); true }
          !ctrl && (ev.key == Key.X || ev.key == Key.Delete) -> { viewModel.deleteSelectedObjectShortcut(); true }
          !ctrl && ev.key == Key.N -> { viewModel.toggleInspector(); true }
          !ctrl && (ev.key == Key.One || ev.key == Key.NumPad1) -> { viewModel.applyCameraPreset(CameraPreset.FRONT); true }
          !ctrl && (ev.key == Key.Three || ev.key == Key.NumPad3) -> { viewModel.applyCameraPreset(CameraPreset.RIGHT); true }
          !ctrl && (ev.key == Key.Seven || ev.key == Key.NumPad7) -> { viewModel.applyCameraPreset(CameraPreset.TOP); true }
          !ctrl && (ev.key == Key.Zero || ev.key == Key.NumPad0) -> { viewModel.toggleUseSceneCamera(!state.settings.useSceneCamera); true }
          !ctrl && (ev.key == Key.Five || ev.key == Key.NumPad5) -> { viewModel.toggleViewportProjection(); true }
          !ctrl && (ev.key == Key.Period || ev.key == Key.NumPadDot) -> { viewModel.frameObject(); true }
          else -> false
        }
      },
  ) {
    val isLandscapeOrWide = maxWidth > maxHeight || maxWidth >= 700.dp
    val isDesktopMode = when (state.settings.interfaceMode) {
      InterfaceMode.DESKTOP -> true
      InterfaceMode.MOBILE -> false
      InterfaceMode.AUTO -> isLandscapeOrWide
    }
    val isCompactBar = maxWidth < 400.dp
    val activeCfg = state.activeWorkspaceConfig
    val inspectorWidth = if (isDesktopMode) {
      activeCfg.rightPanelWidthDp.dp.coerceIn(190.dp, (maxWidth * 0.42f).coerceAtLeast(200.dp))
    } else {
      (maxWidth * 0.80f).coerceAtMost(318.dp)
    }

    LaunchedEffect(Unit) {
      rootFocusRequester.requestFocus()
    }

    Column(modifier = Modifier.fillMaxSize()) {
      if (isDesktopMode) {
        DesktopMenuAndWorkspaceBar(
          activeWorkspace = state.activeWorkspace,
          hasUnsavedChanges = state.hasUnsavedChanges,
          canUndo = state.canUndo,
          canRedo = state.canRedo,
          isDesktopChrome = true,
          onSelectWorkspace = { viewModel.selectWorkspace(it, isLandscapeOrWide) },
          onOpenSaveLayout = { viewModel.setShowSaveLayoutDialog(true) },
          onResetLayout = { viewModel.resetWorkspaceLayout(context, isLandscapeOrWide) },
          onSaveProject = { viewModel.saveProjectVerified(context) },
          onOpenRecovery = { viewModel.openRecoverySheet(context) },
          onImportModel = launchModelPicker,
          onImportImagePlane = launchImagePlanePicker,
          onImportRefImage = launchRefImagePicker,
          onOpenImportExport = { viewModel.openImportExportSheet() },
          onUndo = { viewModel.undo() },
          onRedo = { viewModel.redo() },
          onAddPrimitive = { viewModel.addPrimitive(it) },
          onSelectCameraPreset = { viewModel.applyCameraPreset(it) },
          onToggleProjection = { viewModel.toggleViewportProjection() },
          onFocusSelected = { viewModel.frameObject() },
          onResetCamera = { viewModel.resetCamera() },
          onToggleSceneCamera = { viewModel.toggleUseSceneCamera(!state.settings.useSceneCamera) },
          onDuplicateSelected = { viewModel.duplicateObject() },
          onDeleteSelected = { viewModel.deleteSelectedObjectShortcut() },
          onDeselectAll = { viewModel.deselectAll() },
          onToggleTabEdit = { viewModel.toggleTabEditMode() },
          onExtrude = { viewModel.extrudeSelected() },
          onInset = { viewModel.insetSelected() },
          onBevel = { viewModel.bevelSelected() },
          onToggleSidePanel = { viewModel.toggleInspector() },
          onToggleTimeline = { viewModel.toggleTimeline() },
          onOpenCommandSearch = { viewModel.setShowCommandSearchDialog(true) },
          onOpenRender = { viewModel.openRenderExportSheet(context) },
          onOpenSettings = { viewModel.setShowSettingsSheet(true) },
          onOpenAiHub = { aiConnectViewModel.openHub(context) },
          applyStatusBarPadding = true,
        )
      } else {
        TopStudioBar(
          projectName = state.projectName,
          canUndo = state.canUndo,
          canRedo = state.canRedo,
          isInspectorOpen = state.isInspectorOpen,
          compact = isCompactBar,
          onRenameProject = { viewModel.setShowRenameProjectDialog(true) },
          onUndo = { viewModel.undo() },
          onRedo = { viewModel.redo() },
          onImport = launchModelPicker,
          onOpenRender = { viewModel.openRenderExportSheet(context) },
          onOpenNodeEditor = { viewModel.openNodeEditor() },
          onToggleInspector = { viewModel.toggleInspector() },
          onOpenSettings = { viewModel.setShowSettingsSheet(true) },
          importEnabled = !state.isImporting,
        )

        DesktopMenuAndWorkspaceBar(
          activeWorkspace = state.activeWorkspace,
          hasUnsavedChanges = state.hasUnsavedChanges,
          canUndo = state.canUndo,
          canRedo = state.canRedo,
          isDesktopChrome = false,
          onSelectWorkspace = { viewModel.selectWorkspace(it, isLandscapeOrWide) },
          onOpenSaveLayout = { viewModel.setShowSaveLayoutDialog(true) },
          onResetLayout = { viewModel.resetWorkspaceLayout(context, isLandscapeOrWide) },
          onSaveProject = { viewModel.saveProjectVerified(context) },
          onOpenRecovery = { viewModel.openRecoverySheet(context) },
          onImportModel = launchModelPicker,
          onImportImagePlane = launchImagePlanePicker,
          onImportRefImage = launchRefImagePicker,
          onOpenImportExport = { viewModel.openImportExportSheet() },
          onUndo = { viewModel.undo() },
          onRedo = { viewModel.redo() },
          onAddPrimitive = { viewModel.addPrimitive(it) },
          onSelectCameraPreset = { viewModel.applyCameraPreset(it) },
          onToggleProjection = { viewModel.toggleViewportProjection() },
          onFocusSelected = { viewModel.frameObject() },
          onResetCamera = { viewModel.resetCamera() },
          onToggleSceneCamera = { viewModel.toggleUseSceneCamera(!state.settings.useSceneCamera) },
          onDuplicateSelected = { viewModel.duplicateObject() },
          onDeleteSelected = { viewModel.deleteSelectedObjectShortcut() },
          onDeselectAll = { viewModel.deselectAll() },
          onToggleTabEdit = { viewModel.toggleTabEditMode() },
          onExtrude = { viewModel.extrudeSelected() },
          onInset = { viewModel.insetSelected() },
          onBevel = { viewModel.bevelSelected() },
          onToggleSidePanel = { viewModel.toggleInspector() },
          onToggleTimeline = { viewModel.toggleTimeline() },
          onOpenCommandSearch = { viewModel.setShowCommandSearchDialog(true) },
          onOpenRender = { viewModel.openRenderExportSheet(context) },
          onOpenSettings = { viewModel.setShowSettingsSheet(true) },
          onOpenAiHub = { aiConnectViewModel.openHub(context) },
          applyStatusBarPadding = false,
        )
      }

      StudioWorkspaceBar(
        activeSceneName = state.activeSceneSlot?.name ?: "Scene 1",
        hasUnsavedChanges = state.hasUnsavedChanges,
        onOpenScenes = { viewModel.openSceneManager(context) },
        onOpenSaveRecovery = { viewModel.openRecoverySheet(context) },
        onOpenAssets = { viewModel.openAssetLibrary(context) },
        onOpenMocap = { viewModel.openMotionCapture(context) },
        onOpenVideoEditor = { viewModel.openVideoEditor() },
        onOpenCompositor = { viewModel.openCompositor(context) },
        onOpenNodes = { viewModel.openNodeEditor() },
        onOpenAi3D = { viewModel.openAi3DGenerator() },
        onOpenAiHub = { aiConnectViewModel.openHub(context) },
        onOpenRender = { viewModel.openRenderExportSheet(context) },
        onOpenImportExport = { viewModel.openImportExportSheet() },
        onOpenGeoNodes = { viewModel.openGeometryNodes(context) },
        onOpenProcedural = { viewModel.openProceduralGenerator() },
        onOpenMaterialLibrary = { viewModel.openMaterialLibrary(context) },
        onOpenAnimationWorkspace = { viewModel.openAnimationWorkspace() },
        onOpenFacial = { viewModel.openFacialSheet() },
        onOpenHair = { viewModel.openHairSheet() },
        onOpenCharAnim = { viewModel.openCharAnimSheet() },
        onOpenCloth = { viewModel.openClothSheet() },
        onOpenFluid = { viewModel.openFluidSheet() },
        onOpenVfxStudio = { viewModel.openVfxStudioSheet() },
        onOpenCameraRig = { viewModel.openCameraRigSheet() },
        onOpenPlugins = { viewModel.openPluginManagerSheet(context) },
        onOpenCloudCollab = { viewModel.openCloudCollabSheet(context) },
      )

      Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
          EditorSplitContainer(
            config = activeCfg,
            onChangePrimary = { viewModel.setWorkspacePrimaryEditor(it) },
            onChangeSecondary = { viewModel.setWorkspaceSecondaryEditor(it) },
            onSplitOrientation = { viewModel.setWorkspaceSplitOrientation(it) },
            onSplitFraction = { viewModel.setWorkspaceSplitFraction(it) },
            onToggleMaximize = { viewModel.toggleMaximizeEditor(it) },
            renderEditor = { editorType ->
              when (editorType) {
                EditorType.VIEWPORT_3D -> {
                  Column(modifier = Modifier.fillMaxSize()) {
                    ViewportHeaderStrip(
                      settings = state.settings,
                      selectionMode = state.selectionMode,
                      isBoxSelectActive = state.isBoxSelectActive,
                      onSelectMode = { viewModel.setSelectionMode(it) },
                      onSelectPreset = { viewModel.applyCameraPreset(it) },
                      onToggleProjection = { viewModel.toggleViewportProjection() },
                      onToggleSceneCamera = { viewModel.toggleUseSceneCamera(!state.settings.useSceneCamera) },
                      onFocusSelected = { viewModel.frameObject() },
                      onResetCamera = { viewModel.resetCamera() },
                      onSetShadingMode = { viewModel.setShadingMode(it) },
                      onSetTransformSpace = { viewModel.setTransformSpace(it) },
                      onSetSnapMode = { viewModel.setSnapMode(it) },
                      onToggleBoxSelect = { viewModel.toggleBoxSelectMode() },
                      onUpdateSettings = { viewModel.updateSettings(it) },
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                      // TextureView-backed OpenGL ES 2.0 Viewport
                      ViewportSurface(
                        sceneData = state.sceneData,
                        selectedObjectId = state.selectedObjectId,
                        selectedObjectIds = state.selectedObjectIds,
                        selectionMode = state.selectionMode,
                        selectedVertices = state.selectedVertices,
                        selectedEdges = state.selectedEdges,
                        selectedFaces = state.selectedFaces,
                        activeTool = state.activeTool,
                        settings = state.settings,
                        cameraCommand = state.cameraCommand,
                        onSelectObject = { viewModel.selectObject(it) },
                        onTapVertex = { viewModel.toggleVertexSelection(it) },
                        onTapEdge = { viewModel.toggleEdgeSelection(it) },
                        onTapFace = { viewModel.toggleFaceSelection(it) },
                        onFrameObject = { viewModel.frameObject(it) },
                        onTransformBegin = { viewModel.beginTransformGesture() },
                        onTransformUpdate = { id, t -> viewModel.updateObjectTransform(id, t) },
                        onTransformEnd = { viewModel.endTransformGesture() },
                        onGizmoAxisChanged = { viewModel.onGizmoAxisChanged(it) },
                        onCameraChanged = { viewModel.onCameraChanged(it) },
                        onFpsUpdated = { viewModel.onFpsUpdated(it) },
                        vfxBuffer = state.vfxBuffer,
                        sculptModeEnabled = state.sculptSettings.enabled,
                        weightPaintEnabled = state.rigSettings.weightPaintMode,
                        brushRadius = if (state.rigSettings.weightPaintMode) state.rigSettings.weightBrushRadius else state.sculptSettings.radius,
                        onSculptStrokeBegin = { viewModel.beginSculptStroke() },
                        onSculptStrokeMove = { id, hit, delta, norm -> viewModel.applySculptStroke(id, hit, delta, norm) },
                        onSculptStrokeEnd = { viewModel.endSculptStroke() },
                        onWeightPaintStroke = { id, hit -> viewModel.applyWeightPaintStroke(id, hit) },
                        boxSelectEnabled = state.isBoxSelectActive,
                        onBoxSelectRectChanged = { viewModel.setBoxSelectRect(it) },
                        onBoxSelectCommit = { viewModel.selectObjectsInBox(it) },
                        onRightClickContextMenu = { x, y -> viewModel.setContextMenuAt(x to y) },
                        onCtrlSelectToggle = { viewModel.toggleObjectInMultiSelection(it) },
                        adaptiveProfile = state.adaptivePerformanceProfile,
                        modifier = Modifier.fillMaxSize().testTag("viewport_gl_surface"),
                      )

                      // Live Box-Selection Rectangle Overlay
                      state.boxSelectRect?.takeIf { it.size >= 4 }?.let { r ->
                        Canvas(modifier = Modifier.fillMaxSize()) {
                          val left = minOf(r[0], r[2])
                          val top = minOf(r[1], r[3])
                          val w = kotlin.math.abs(r[2] - r[0])
                          val h = kotlin.math.abs(r[3] - r[1])
                          drawRect(
                            color = StudioCyan.copy(alpha = 0.14f),
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                          )
                          drawRect(
                            color = StudioCyan,
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            style = Stroke(
                              width = 2f,
                              pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)),
                            ),
                          )
                        }
                      }

                      // Top-left Stats + compact sub-edit quick bar
                      Column(
                        modifier = Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        if (state.settings.showStats) {
                          ViewportStatsOverlay(
                            fps = state.renderFps,
                            objectCount = state.sceneData.objects.size,
                            triangleCount = state.sceneData.totalTriangles(),
                          )
                        }
                        if (state.selectionMode != SelectionMode.OBJECT) {
                          SubEditQuickBar(
                            onSelectAll = { viewModel.selectAllSubElements() },
                            onClear = { viewModel.clearSubSelection() },
                            onExtrude = { viewModel.extrudeSelected() },
                            onInset = { viewModel.insetSelected() },
                            onBevel = { viewModel.bevelSelected() },
                          )
                        }
                      }

                      // Top-right 3D Orientation Axis Triad + Active Camera Preview badge
                      Column(
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 10.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        OrientationAxisGizmo(
                          cameraState = state.cameraState,
                          onSelectPreset = { viewModel.applyCameraPreset(it) },
                        )
                        if (state.settings.useSceneCamera) {
                          Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = StudioOrangeDim,
                            border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange),
                            modifier = Modifier.clickable { viewModel.toggleUseSceneCamera(false) },
                          ) {
                            Text(
                              text = "CAM VIEW • Exit",
                              style = StudioMonoStyle,
                              color = StudioOrange,
                              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                          }
                        }
                      }

                      // Step 47: Live Cinematic Framing Guides Overlay
                      if (state.activeFramingGuide != com.example.engine.camera.FramingGuide.NONE) {
                        FramingGuideOverlay(
                          guide = state.activeFramingGuide,
                          modifier = Modifier.fillMaxSize(),
                        )
                      }

                      // Left Floating / Docked Toolbar
                      if (activeCfg.leftToolbarVisible) {
                        LeftToolsBar(
                          activeTool = state.activeTool,
                          isMultiSelect = state.isMultiSelectMode,
                          hasSelection = state.selectedObject != null,
                          onSelectTool = { viewModel.setTool(it) },
                          onToggleMultiSelect = { viewModel.toggleMultiSelectMode() },
                          onAddMesh = { viewModel.setShowAddMeshSheet(true) },
                          onFrameSelected = { viewModel.frameObject() },
                          modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                        )
                      }

                      // Active gizmo axis drag readout
                      if (state.activeGizmoAxis != GizmoAxis.NONE) {
                        val axisColor = when (state.activeGizmoAxis) {
                          GizmoAxis.X -> AxisRed
                          GizmoAxis.Y -> AxisGreen
                          GizmoAxis.Z -> AxisBlue
                          else -> StudioGold
                        }
                        Surface(
                          shape = RoundedCornerShape(8.dp),
                          color = StudioPanel,
                          border = androidx.compose.foundation.BorderStroke(1.dp, axisColor),
                          modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                        ) {
                          Text(
                            text = "${state.activeTool.name} • ${state.activeGizmoAxis.name} (${state.settings.transformSpace.label})",
                            style = StudioMonoStyle,
                            color = axisColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                          )
                        }
                      }

                      StatusToastBanner(
                        message = state.statusBanner,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 58.dp, start = 16.dp, end = 16.dp),
                      )

                      // Bottom-left selected object badge
                      state.selectedObject?.let { sel ->
                        val label = if (state.selectedObjectIds.size > 1) "${state.selectedObjectIds.size} selected" else sel.name
                        Surface(
                          shape = RoundedCornerShape(8.dp),
                          color = StudioPanel.copy(alpha = 0.84f),
                          border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
                          modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 10.dp),
                        ) {
                          Text(label, style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                      }

                      ShadingModeSwitcher(
                        shadingMode = state.settings.shadingMode,
                        onSelectMode = { viewModel.setShadingMode(it) },
                        onResetCamera = { viewModel.resetCamera() },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 10.dp),
                      )
                    }
                  }
                }
                EditorType.OUTLINER -> EmbeddedOutlinerEditor(state = state, viewModel = viewModel)
                EditorType.PROPERTIES -> EmbeddedPropertiesEditor(
                  state = state,
                  viewModel = viewModel,
                  onImportBaseTex = launchBaseTexPicker,
                  onImportNormalTex = launchNormalTexPicker,
                  onImportImagePlane = launchImagePlanePicker,
                  onImportRefImage = launchRefImagePicker,
                )
                EditorType.TIMELINE -> BottomTimelinePanel(
                  sceneData = state.sceneData,
                  isOpen = true,
                  isPlaying = state.isPlaying,
                  isLooping = state.isLooping,
                  currentFrame = state.currentFrame,
                  startFrame = state.startFrame,
                  endFrame = state.endFrame,
                  fps = state.timelineFps,
                  playbackSpeed = state.playbackSpeed,
                  activeClipId = state.activeClipId,
                  hasSelection = state.selectedObject != null,
                  onToggleOpen = { viewModel.toggleTimeline() },
                  onTogglePlay = { viewModel.togglePlayback() },
                  onStopReset = { viewModel.stopAndResetPlayback() },
                  onToggleLoop = { viewModel.toggleLoop() },
                  onAddKeyframe = { viewModel.addOrUpdateKeyframe() },
                  onScrubFrame = { viewModel.scrubFrame(it) },
                  onSelectClip = { viewModel.setActiveClip(it) },
                )
                EditorType.UV_EDITOR -> EmbeddedUvEditor(state = state, viewModel = viewModel)
                EditorType.IMAGE_EDITOR -> EmbeddedImageEditor(
                  state = state,
                  onImportImagePlane = launchImagePlanePicker,
                  onImportRefImage = launchRefImagePicker,
                )
                EditorType.GRAPH_EDITOR -> EmbeddedGraphEditor(state = state, viewModel = viewModel)
                EditorType.SHADER_EDITOR -> EmbeddedShaderOrNodeEditor(state = state, viewModel = viewModel, isNodeMode = false)
                EditorType.NODE_EDITOR -> EmbeddedShaderOrNodeEditor(state = state, viewModel = viewModel, isNodeMode = true)
                EditorType.VIDEO_SEQUENCER -> EmbeddedVideoSequencer(state = state, viewModel = viewModel)
              }
            },
            modifier = Modifier.fillMaxSize(),
          )

          if (!isDesktopMode) {
            androidx.compose.animation.AnimatedVisibility(
              visible = state.isInspectorOpen,
              enter = slideInHorizontally { it },
              exit = slideOutHorizontally { it },
              modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(inspectorWidth).padding(vertical = 8.dp),
            ) {
              InspectorHost(
                state = state,
                subSelectionCount = subSelectionCount,
                viewModel = viewModel,
                onImportModel = launchModelPicker,
                onImportBaseTex = launchBaseTexPicker,
                onImportNormalTex = launchNormalTexPicker,
              )
            }
          }
        }

        if (isDesktopMode && state.isInspectorOpen) {
          // Resizable divider handle for right panel width
          val currentWidthDp = activeCfg.rightPanelWidthDp
          Box(
            modifier = Modifier
              .width(8.dp)
              .fillMaxHeight()
              .background(StudioBg)
              .pointerInput(currentWidthDp) {
                detectHorizontalDragGestures { _, dragPx ->
                  val deltaDp = with(density) { dragPx.toDp().value }
                  viewModel.setRightPanelWidthDp(currentWidthDp - deltaDp)
                }
              }
              .testTag("desktop_right_panel_divider"),
            contentAlignment = Alignment.Center,
          ) {
            Box(modifier = Modifier.width(2.dp).height(42.dp).background(StudioBorder, RoundedCornerShape(2.dp)))
          }
          InspectorHost(
            state = state,
            subSelectionCount = subSelectionCount,
            viewModel = viewModel,
            onImportModel = launchModelPicker,
            onImportBaseTex = launchBaseTexPicker,
            onImportNormalTex = launchNormalTexPicker,
            modifier = Modifier.width(inspectorWidth),
          )
        }
      }

      BottomTimelinePanel(
        sceneData = state.sceneData,
        isOpen = state.isTimelineOpen,
        isPlaying = state.isPlaying,
        isLooping = state.isLooping,
        currentFrame = state.currentFrame,
        startFrame = state.startFrame,
        endFrame = state.endFrame,
        fps = state.timelineFps,
        playbackSpeed = state.playbackSpeed,
        activeClipId = state.activeClipId,
        hasSelection = state.selectedObject != null,
        onToggleOpen = { viewModel.toggleTimeline() },
        onTogglePlay = { viewModel.togglePlayback() },
        onStopReset = { viewModel.stopAndResetPlayback() },
        onToggleLoop = { viewModel.toggleLoop() },
        onAddKeyframe = { viewModel.addOrUpdateKeyframe() },
        onScrubFrame = { viewModel.scrubFrame(it) },
        onSelectClip = { viewModel.setActiveClip(it) },
      )
    }

    if (state.isImporting) {
      ImportingOverlay(
        fileName = state.importFileName,
        progress = state.importProgress,
        onCancel = { viewModel.cancelModelImport() },
        modifier = Modifier.fillMaxSize(),
      )
    }
  }

  // Sheets & Dialogs
  if (state.showAddMeshSheet) {
    AddMeshSheet(
      onDismiss = { viewModel.setShowAddMeshSheet(false) },
      onAddPrimitive = { viewModel.addPrimitive(it) },
      onImportModel = launchModelPicker,
      importEnabled = !state.isImporting,
    )
  }

  if (state.showSettingsSheet) {
    StudioSettingsSheet(
      settings = state.settings,
      onDismiss = { viewModel.setShowSettingsSheet(false) },
      onUpdateSettings = { viewModel.updateSettings(it) },
      onSelectCameraPreset = { viewModel.applyCameraPreset(it) },
      onResetScene = { viewModel.resetDefaultScene() },
      deviceHardwareProfile = state.deviceHardwareProfile,
      adaptiveProfile = state.adaptivePerformanceProfile,
      onSelectQualityPreset = { viewModel.setQualityPreset(it) },
      onToggleAdaptiveScaling = { viewModel.setAdaptivePerformanceEnabled(it) },
      onRefreshDeviceInfo = { viewModel.refreshDeviceDiagnostics(context) },
      powerEngineSnapshot = state.powerEngineSnapshot,
      onConnectPowerEngine = { viewModel.connectPowerEngine(context) },
      onDisconnectPowerEngine = { viewModel.disconnectPowerEngine() },
      onRefreshPowerEngineTelemetry = { viewModel.refreshPowerEngineTelemetry() },
      onRequestPowerEngineProfile = { viewModel.requestPowerEngineProfile(it) },
      onOpenNexoraConnect = { viewModel.openNexoraConnectSheet(context) },
    )
  }

  if (state.showRenameProjectDialog) {
    RenameTextDialog(
      title = "Project Name",
      initialValue = state.projectName,
      onDismiss = { viewModel.setShowRenameProjectDialog(false) },
      onConfirm = { viewModel.setProjectName(it) },
    )
  }

  state.paintTargetTextureId?.let { texId ->
    state.sceneData.textures[texId]?.let { texAsset ->
      TexturePaintDialog(
        texture = texAsset,
        onStrokeCommitted = { viewModel.notifyTexturePainted(texId) },
        onDismiss = { viewModel.closeTexturePainter() },
      )
    }
  }

  if (state.showImportExportSheet) {
    UniversalImportExportSheet(
      projectName = state.projectName,
      sceneObjectCount = state.sceneData.objects.size,
      hasSelectedObject = state.selectedObjectId != null,
      isImporting = state.isImporting,
      importFileName = state.importFileName,
      importProgress = state.universalImportProgress,
      lastDetectedFormat = state.lastDetectedFormat,
      lastImportSummary = state.lastImportSummary,
      lastImportWarnings = state.lastImportWarnings,
      lastImportError = state.lastImportError,
      linkedFolderUri = state.universalImportTreeUri,
      isExporting = state.isUniversalExporting,
      exportProgress = state.universalExportProgress,
      selectedExportFormat = state.pendingExportFormat,
      exportOptions = state.pendingExportOptions,
      lastExportMessage = state.lastExportMessage,
      lastExportError = state.lastExportError,
      lastExportWarnings = state.lastExportWarnings,
      onPickImportFile = launchModelPicker,
      onPickDependencyFolder = { openDepsFolderLauncher.launch(null) },
      onClearDependencyFolder = { viewModel.setImportDependencyFolder(null) },
      onCancelImport = { viewModel.cancelModelImport() },
      onSelectExportFormat = { viewModel.setPendingExportFormat(it) },
      onUpdateExportOptions = { viewModel.updatePendingExportOptions(it) },
      onTriggerExport = { format ->
        viewModel.setPendingExportFormat(format)
        val safeBase = state.projectName.ifBlank { "polyforge_scene" }.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        exportModelLauncher.launch("${safeBase}.${format.primaryExtension}")
      },
      onCancelExport = { viewModel.cancelUniversalExport() },
      onDismiss = { viewModel.closeImportExportSheet() },
    )
  }

  if (state.showRenderExportSheet) {
    RenderExportSheet(
      capabilities = state.deviceCapabilities,
      renderConfig = state.renderConfig,
      exportConfig = state.exportConfig,
      isRendering = state.isRendering,
      renderProgress = state.renderProgress,
      renderedBitmap = state.renderedBitmap,
      isExporting = state.isExporting,
      exportProgress = state.exportProgress,
      exportResult = state.exportResult,
      exportError = state.exportError,
      audioFileName = state.exportAudioFileName,
      onDismiss = { viewModel.closeRenderExportSheet() },
      onUpdateRenderConfig = { viewModel.updateRenderConfig(it) },
      onStartRender = { viewModel.startStillRender() },
      onCancelRender = { viewModel.cancelRender() },
      onSaveRenderedStill = { runWithStorageSave { viewModel.saveRenderedStill(context) } },
      onShareRenderedStill = { viewModel.shareRenderedStill(context) },
      onUpdateExportConfig = { viewModel.updateExportConfig(it) },
      onPickAudioTrack = { audioTrackPicker.launch(arrayOf("audio/*")) },
      onClearAudioTrack = { viewModel.clearExportAudioTrack() },
      onStartExport = { viewModel.startVideoExport(context) },
      onCancelExport = { viewModel.cancelExport() },
      onSaveExportToStorage = { runWithStorageSave { viewModel.saveExportToStorage(context) } },
      onShareExport = { viewModel.shareExport(context) },
      qualityProfile = state.renderQualityProfile,
      denoiseStrength = state.denoiseStrength,
      renderQueue = state.renderQueue,
      onSelectQualityProfile = { viewModel.selectRenderQualityProfile(it) },
      onUpdateDenoiseStrength = { viewModel.updateDenoiseStrength(it) },
      onAddToQueue = { isVid -> viewModel.addRenderJobToQueue(context, isVid) },
      onCancelQueueJob = { id -> viewModel.cancelQueueJob(context, id) },
      onRetryQueueJob = { id -> viewModel.retryQueueJob(context, id) },
      onClearCompletedJobs = { viewModel.clearCompletedQueueJobs(context) },
    )
  }

  if (state.showNodeEditor) {
    NodeEditorSheet(
      graph = state.nodeGraph,
      evalResult = state.nodeEvalResult,
      textures = state.sceneData.textures,
      hasSavedGraph = state.hasSavedNodeGraph,
      onDismiss = { viewModel.closeNodeEditor() },
      onAddNode = { viewModel.addNode(it) },
      onMoveNode = { id, dx, dy -> viewModel.moveNode(id, dx, dy) },
      onDeleteNode = { viewModel.deleteNode(it) },
      onDuplicateNode = { viewModel.duplicateNode(it) },
      onUpdateNode = { id, fn -> viewModel.updateNode(id, fn) },
      onConnectSockets = { fId, fS, tId, tS -> viewModel.connectNodeSockets(fId, fS, tId, tS) },
      onDisconnectInput = { tId, tS -> viewModel.disconnectNodeInput(tId, tS) },
      onSaveGraph = { viewModel.saveNodeGraph(context) },
      onLoadGraph = { viewModel.loadNodeGraph(context) },
      materials = state.sceneData.materials,
      activeMaterialId = state.activeMaterialId,
      hasSelectedFaces = state.selectedFaces.isNotEmpty(),
      errorBanner = state.nodeEditorError,
      onSelectMaterial = { viewModel.selectActiveMaterial(it) },
      onGroupNodes = { ids, name -> viewModel.groupSelectedShaderNodes(ids, name) },
      onUngroupNodes = { viewModel.ungroupShaderNodes(it) },
      onAssignToFaces = { state.activeMaterialId?.let { viewModel.assignMaterialToSelectedFaces(it) } },
    )
  }

  if (state.showGeometryNodes) {
    GeometryNodesSheet(
      graph = state.geoNodeGraph,
      evalResult = state.geoEvalResult,
      savedGroups = state.geoSavedGroups,
      materials = state.sceneData.materials,
      errorBanner = state.geoNodeError,
      onDismiss = { viewModel.closeGeometryNodes() },
      onAddNode = { viewModel.addGeoNode(it) },
      onMoveNode = { id, dx, dy -> viewModel.moveGeoNode(id, dx, dy) },
      onDeleteNode = { viewModel.deleteGeoNode(it) },
      onDuplicateNode = { viewModel.duplicateGeoNode(it) },
      onUpdateNode = { id, fn -> viewModel.updateGeoNode(id, fn) },
      onConnectSockets = { fId, fS, tId, tS -> viewModel.connectGeoSockets(fId, fS, tId, tS) },
      onDisconnectInput = { tId, tS -> viewModel.disconnectGeoInput(tId, tS) },
      onLoadPresetScatter = { viewModel.loadGeoScatterPreset() },
      onSaveAsGroup = { viewModel.saveGeoNodeGroup(context, it) },
      onApplyToScene = { viewModel.applyGeometryNodesToScene() },
    )
  }

  if (state.showProceduralGenerator) {
    ProceduralGeneratorSheet(
      isGenerating = state.isGeneratingProcedural,
      onDismiss = { viewModel.closeProceduralGenerator() },
      onGenerate = { kind, params -> viewModel.generateProceduralObject(kind, params) },
    )
  }

  if (state.showMaterialLibrary) {
    MaterialLibrarySheet(
      entries = com.example.engine.materials.MaterialLibraryEngine.builtInPresets + state.customMaterialEntries,
      favoriteIds = state.favoriteMaterialIds,
      hasSelectedFaces = state.selectedFaces.isNotEmpty(),
      exportedJsonPreview = state.exportedMaterialLibraryJson,
      onDismiss = { viewModel.closeMaterialLibrary() },
      onToggleFavorite = { viewModel.toggleMaterialFavorite(context, it) },
      onAssignToObject = { viewModel.assignLibraryMaterialToObject(it) },
      onAssignToFaces = { viewModel.assignLibraryMaterialToFaces(it) },
      onSaveCurrentAsCustom = { viewModel.saveActiveMaterialToLibrary(context, it) },
      onDeleteCustom = { viewModel.deleteCustomLibraryMaterial(context, it) },
      onExportLibrary = { viewModel.exportMaterialLibrary(context) },
      onImportJson = { viewModel.importMaterialLibraryJson(context, it) },
    )
  }

  if (state.showAnimationWorkspace) {
    AnimationWorkspaceSheet(
      clips = state.sceneData.animations,
      activeClip = state.activeClip,
      objects = state.sceneData.objects,
      selectedObjectId = state.selectedObjectId,
      isPlaying = state.isPlaying,
      currentFrame = state.currentFrame,
      startFrame = state.startFrame,
      endFrame = state.endFrame,
      fps = state.timelineFps,
      playbackSpeed = state.playbackSpeed,
      loopEnabled = state.isLooping,
      hasClipboard = state.hasKeyframeClipboard,
      onDismiss = { viewModel.closeAnimationWorkspace() },
      onTogglePlay = { viewModel.togglePlayback() },
      onScrubFrame = { viewModel.scrubFrame(it) },
      onSetFrameRange = { s, e -> viewModel.setFrameRange(s, e) },
      onSetFps = { viewModel.setTimelineFps(it) },
      onSetSpeed = { viewModel.setPlaybackSpeed(it) },
      onToggleLoop = { viewModel.toggleLoop() },
      onSelectClip = { viewModel.setActiveClip(it) },
      onCreateAction = { viewModel.createAnimationAction(it) },
      onDuplicateAction = { viewModel.duplicateAnimationAction(it) },
      onRenameAction = { id, name -> viewModel.renameAnimationAction(id, name) },
      onDeleteAction = { viewModel.deleteAnimationAction(it) },
      onInsertKeyframe = { p, i, e -> viewModel.insertTypedKeyframe(p, i, e) },
      onDeleteKeyframe = { viewModel.deleteKeyframeRef(it) },
      onMoveKeyframe = { ref, t -> viewModel.moveKeyframeRef(ref, t) },
      onDuplicateKeyframe = { viewModel.duplicateKeyframeRef(it) },
      onScaleKeyframes = { viewModel.scaleActiveClipKeyframes(it) },
      onCopyKeyframe = { viewModel.copyKeyframeRef(it) },
      onPasteKeyframes = { viewModel.pasteKeyframesAtPlayhead() },
      onSetTrackInterp = { id, p, i, e -> viewModel.setTrackInterpolation(id, p, i, e) },
      onSaveClipJson = { viewModel.saveActiveClipToJson(context) },
    )
  }

  if (state.showFacialSheet) {
    FacialAnimationSheet(
      facialRig = state.facialRig,
      hasHeadBone = state.sceneData.objects.any { it.type == com.example.engine.scene.ObjectType.BONE && it.name.equals("Head", ignoreCase = true) },
      currentTimeSec = state.facialTimeSec,
      statusMessage = state.facialStatusMessage,
      onDismiss = { viewModel.closeFacialSheet() },
      onCreateDemoHead = { viewModel.createDemoFacialHead() },
      onBindSelectedMesh = { viewModel.bindSelectedMeshToFacialRig() },
      onAttachToHeadBone = { viewModel.attachFacialToHeadBone() },
      onApplyExpression = { viewModel.applyFacialExpression(it) },
      onApplyPhoneme = { viewModel.applyFacialPhoneme(it) },
      onSetWeight = { k, v -> viewModel.setFacialShapeKeyWeight(k, v) },
      onGenerateLipSync = { viewModel.generateFacialLipSync(it) },
      onInsertKeyframe = { viewModel.insertFacialKeyframe() },
      onScrubFacialTime = { viewModel.scrubFacialTime(it) },
      onVerifyDeformation = { viewModel.verifyFacialDeformation() },
      onSaveJson = { viewModel.saveFacialRigJson(context) },
      onLoadJson = { viewModel.loadFacialRigJson(context) },
    )
  }

  if (state.showHairSheet) {
    HairGroomingSheet(
      hairSystem = state.hairSystem,
      settings = state.hairSettings,
      statusMessage = state.hairStatusMessage,
      onDismiss = { viewModel.closeHairSheet() },
      onUpdateSettings = { viewModel.updateHairSettings(it) },
      onGenerateHair = { viewModel.generateHairOnSelectedMesh() },
      onApplyBrush = { t, d, s -> viewModel.applyHairBrush(t, d, s) },
      onStepPhysics = { viewModel.stepHairWindPhysics() },
      onSaveJson = { viewModel.saveHairJson(context) },
      onLoadJson = { viewModel.loadHairJson(context) },
    )
  }

  if (state.showCharAnimSheet) {
    CharacterAnimSheet(
      hasRig = state.sceneData.skins.isNotEmpty(),
      clips = state.sceneData.animations,
      activeClip = state.activeClip,
      isPlaying = state.isPlaying,
      hasPoseClipboard = state.hasPoseClipboard,
      motionPathPoints = state.charAnimMotionPath,
      statusMessage = state.charAnimStatusMessage,
      onDismiss = { viewModel.closeCharAnimSheet() },
      onCreateRig = { viewModel.createHumanArmature() },
      onGenerateLocomotion = { act, root, spd -> viewModel.generateCharacterLocomotion(act, root, spd) },
      onTogglePlay = { viewModel.togglePlayback() },
      onSelectClip = { viewModel.setActiveClip(it) },
      onBakeBlend = { a, b, w -> viewModel.bakeBlendedCharacterClip(a, b, w) },
      onRetargetActiveClip = { viewModel.retargetActiveClipToRig() },
      onCopyPose = { viewModel.copyCharacterPose() },
      onPastePose = { viewModel.pasteCharacterPose(it) },
      onStripRootMotion = { viewModel.stripActiveClipRootMotion() },
      onSaveClipJson = { viewModel.saveActiveClipToJson(context) },
    )
  }

  if (state.showClothSheet) {
    ClothSimulationSheet(
      settings = state.clothSettings,
      cache = state.clothCache,
      isBaking = state.clothBaking,
      bakeProgress = state.clothBakeProgress,
      scrubFrame = state.clothScrubFrame,
      statusMessage = state.clothStatusMessage,
      onDismiss = { viewModel.closeClothSheet() },
      onUpdateSettings = { viewModel.updateClothSettings(it) },
      onCreateGarment = { viewModel.createClothGarment() },
      onBake = { viewModel.bakeCloth(it) },
      onCancelBake = { viewModel.cancelClothBake() },
      onScrubCache = { viewModel.scrubClothCache(it) },
      onExportObj = { viewModel.exportClothObj(context) },
    )
  }

  if (state.showFluidSheet) {
    FluidSimulationSheet(
      settings = state.fluidSettings,
      cache = state.fluidCache,
      isBaking = state.fluidBaking,
      bakeProgress = state.fluidBakeProgress,
      scrubFrame = state.fluidScrubFrame,
      statusMessage = state.fluidStatusMessage,
      onDismiss = { viewModel.closeFluidSheet() },
      onUpdateSettings = { viewModel.updateFluidSettings(it) },
      onBake = { viewModel.bakeFluid(it) },
      onCancelBake = { viewModel.cancelFluidBake() },
      onScrubCache = { viewModel.scrubFluidCache(it) },
      onExportObj = { viewModel.exportFluidObj(context) },
    )
  }

  if (state.showVideoEditor) {
    VideoSequenceEditorSheet(
      project = state.sequenceProject,
      selectedClipId = state.selectedSeqClipId,
      isPlaying = state.isSeqPlaying,
      isExporting = state.isSeqExporting,
      exportProgressFraction = state.seqExportProgress,
      exportStatusMessage = state.seqExportMessage,
      exportedFile = state.seqExportedFile,
      hasRendered3DClip = state.exportResult != null,
      onDismiss = { viewModel.closeVideoEditor() },
      onImportVideo = { seqVideoPicker.launch(arrayOf("video/*")) },
      onImportAudio = { seqAudioPicker.launch(arrayOf("audio/*")) },
      onImportRendered3D = { viewModel.importRendered3DIntoSequence(context) },
      onSelectClip = { viewModel.selectSeqClip(it) },
      onTogglePlay = { viewModel.toggleSeqPlay() },
      onSeek = { viewModel.seekSeq(it) },
      onZoomChange = { viewModel.setSeqZoom(it) },
      onSplitSelected = { viewModel.splitSelectedSeqClip() },
      onMergeSelected = { viewModel.mergeSelectedSeqClip() },
      onDeleteSelected = { viewModel.deleteSelectedSeqClip() },
      onMoveClipOrder = { id, delta -> viewModel.moveSeqClipOrder(id, delta) },
      onTrimClip = { id, s, e -> viewModel.trimSeqClip(id, s, e) },
      onUpdateClipAudio = { id, vol, fi, fo -> viewModel.updateSeqClipAudio(id, vol, fi, fo) },
      onUpdateClipTransition = { id, t, d -> viewModel.updateSeqClipTransition(id, t, d) },
      onUpdateClipEffect = { id, fx -> viewModel.updateSeqClipEffect(id, fx) },
      onUpdateExportFormat = { w, h, f -> viewModel.updateSeqExportFormat(w, h, f) },
      onStartExport = { viewModel.startSeqExport(context) },
      onCancelExport = { viewModel.cancelSeqExport() },
      onSaveExport = { file -> runWithStorageSave { viewModel.saveSeqExportToGallery(context, file) } },
      onShareExport = { file -> viewModel.shareSeqExport(context, file) },
    )
  }

  if (state.showAssetLibrary) {
    AssetLibrarySheet(
      assets = state.assetEntries,
      onDismiss = { viewModel.closeAssetLibrary() },
      onImportModelToLibrary = { cat ->
        pendingAssetCategory.value = cat
        assetModelPicker.launch(GltfLoader.SUPPORTED_MIME_TYPES)
      },
      onAddAssetToScene = { viewModel.addAssetToActiveScene(context, it) },
      onToggleFavorite = { viewModel.toggleAssetFavorite(context, it) },
      onRenameAsset = { id, name -> viewModel.renameAsset(context, id, name) },
      onDeleteAsset = { viewModel.deleteAsset(context, it) },
    )
  }

  if (state.showCompositor) {
    CompositorSheet(
      graph = state.compGraph,
      previewBitmap = state.compPreviewBitmap,
      hasSavedGraph = state.hasSavedCompGraph,
      onDismiss = { viewModel.closeCompositor() },
      onRefreshSourceRender = { viewModel.refreshCompositorSource() },
      onAddNode = { viewModel.addCompNode(it) },
      onMoveNode = { id, dx, dy -> viewModel.moveCompNode(id, dx, dy) },
      onDeleteNode = { viewModel.deleteCompNode(it) },
      onUpdateNode = { id, fn -> viewModel.updateCompNode(id, fn) },
      onConnect = { f, t -> viewModel.connectCompNodes(f, t) },
      onDisconnectInput = { viewModel.disconnectCompInput(it) },
      onSaveGraph = { viewModel.saveCompGraph(context) },
      onLoadGraph = { viewModel.loadCompGraph(context) },
      onSaveCompositedImage = { runWithStorageSave { viewModel.saveCompositedPng(context) } },
      onShareCompositedImage = { viewModel.shareCompositedPng(context) },
    )
  }

  if (state.showSceneManager) {
    SceneManagerSheet(
      projectName = state.projectName,
      scenes = state.sceneSlots,
      activeSceneId = state.activeSceneId,
      savedProjects = state.savedProjects,
      onDismiss = { viewModel.closeSceneManager() },
      onCreateScene = { viewModel.createNewSceneSlot() },
      onSwitchScene = { viewModel.switchSceneSlot(it) },
      onDuplicateScene = { viewModel.duplicateSceneSlot(it) },
      onRenameScene = { id, name -> viewModel.renameSceneSlot(id, name) },
      onDeleteScene = { viewModel.deleteSceneSlot(it) },
      onSaveProjectBundle = { viewModel.saveProjectBundle(context) },
      onOpenSavedProject = { viewModel.openSavedProjectBundle(context, it) },
      onDeleteSavedProject = { viewModel.deleteSavedProject(context, it) },
    )
  }

  if (state.showAi3DGenerator) {
    Ai3DGeneratorSheet(
      request = state.ai3dRequest,
      serviceConfig = state.ai3dServiceConfig,
      isTestingConnection = state.isTestingAi3dConnection,
      status = state.ai3dStatus,
      generatedAsset = state.ai3dGeneratedAsset,
      onDismiss = { viewModel.closeAi3DGenerator() },
      onUpdateRequest = { viewModel.updateAi3DRequest(it) },
      onSaveConfig = { provider, proxyUrl, proxyToken, meshyKey ->
        viewModel.saveAi3DServiceConfig(context, provider, proxyUrl, proxyToken, meshyKey)
      },
      onTestConnection = { viewModel.testAi3DConnection(context) },
      onClearConfig = { viewModel.clearAi3DServiceConfig(context) },
      onPickReferenceImage = { aiRefImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
      onGenerate = { viewModel.startAi3DGeneration(context) },
      onCancel = { viewModel.cancelAi3DGeneration() },
      onImportToScene = { viewModel.importAi3DToScene(it) },
      onSaveToAssetLibrary = { viewModel.saveAi3DToAssetLibrary(context, it) },
    )
  }

  if (state.showMotionCapture) {
    MotionCaptureSheet(
      activeTake = state.activeMocapTake,
      savedTakes = state.savedMocapTakes,
      hasCompatibleSkeleton = viewModel.hasCompatibleSkeleton(),
      retargetSummary = state.mocapRetargetSummary,
      onDismiss = { viewModel.closeMotionCapture() },
      onTakeRecorded = { viewModel.onMocapTakeRecorded(it) },
      onSmoothTake = { viewModel.smoothActiveMocapTake(it) },
      onTrimTake = { s, e -> viewModel.trimActiveMocapTake(s, e) },
      onSaveTake = { viewModel.saveActiveMocapTake(context) },
      onLoadTake = { viewModel.loadSavedMocapTake(context, it) },
      onDeleteTake = { viewModel.deleteSavedMocapTake(context, it) },
      onRetargetToRig = { viewModel.retargetActiveMocapToScene() },
      onCreateHumanArmature = { viewModel.createHumanArmature() },
      onExportTakeJson = {
        val name = (state.activeMocapTake?.name ?: "mocap_take").replace(Regex("[^a-zA-Z0-9_-]"), "_")
        exportMocapTakeLauncher.launch("${name}.mocap.json")
      },
      onExportClipJson = {
        val name = (state.activeMocapTake?.name ?: "mocap_anim").replace(Regex("[^a-zA-Z0-9_-]"), "_")
        exportMocapClipLauncher.launch("${name}_anim.json")
      },
    )
  }

  if (state.showRecoverySheet) {
    ProjectRecoverySheet(
      projectName = state.projectName,
      hasUnsavedChanges = state.hasUnsavedChanges,
      lastSavedAt = state.lastSavedAt,
      autoSaveInterval = state.autoSaveInterval,
      versions = state.projectVersions,
      storageSummary = state.storageSummary,
      lastIntegrityReport = state.lastIntegrityReport,
      onDismiss = { viewModel.closeRecoverySheet() },
      onSaveNow = { viewModel.saveProjectVerified(context) },
      onSaveAs = { name -> viewModel.saveProjectVerified(context, asName = name) },
      onCreateBackup = { viewModel.createManualBackup(context) },
      onSetAutoSaveInterval = { viewModel.setAutoSaveInterval(context, it) },
      onExportProjectSaf = {
        val safe = state.projectName.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "project" }
        exportProjectSafLauncher.launch("${safe}.polyforge.json")
      },
      onImportProjectSaf = { importProjectSafLauncher.launch(arrayOf("application/json", "*/*")) },
      onRestoreVersion = { viewModel.restoreProjectVersion(context, it) },
      onVerifyVersion = { viewModel.verifyVersionIntegrity(context, it) },
      onDeleteVersion = { viewModel.deleteProjectVersion(context, it) },
      onPruneOldVersions = { viewModel.pruneOldProjectVersions(context) },
    )
  }

  state.pendingRecoverySnapshot?.let { snap ->
    RecoveryPromptDialog(
      snapshot = snap,
      onRecover = { viewModel.recoverPendingSnapshot(context) },
      onDiscard = { viewModel.discardPendingRecovery(context) },
    )
  }

  if (aiHubState.isOpen) {
    AiConnectHubSheet(
      connections = aiHubState.connections,
      activeConnectionId = aiHubState.activeConnectionId,
      conversations = aiHubState.conversations,
      activeConversationId = aiHubState.activeConversationId,
      draft = aiHubState.draft,
      isTestingConnection = aiHubState.isTestingConnection,
      isStreaming = aiHubState.isStreaming,
      pendingAttachment = aiHubState.pendingAttachment,
      canUndoAiChange = state.canUndo,
      statusMessage = aiHubState.statusMessage,
      onDismiss = { aiConnectViewModel.closeHub() },
      onSelectConnection = { aiConnectViewModel.selectConnection(it) },
      onUpdateDraft = { aiConnectViewModel.updateDraft(it) },
      onStartEditConnection = { aiConnectViewModel.startEditConnection(it) },
      onStartNewConnection = { aiConnectViewModel.startNewConnection(it) },
      onSaveConnection = { aiConnectViewModel.saveDraftConnection(context) },
      onTestDraftConnection = { aiConnectViewModel.testDraftConnection(context) },
      onTestExistingConnection = { aiConnectViewModel.testExistingConnection(context, it) },
      onToggleConnectionEnabled = { aiConnectViewModel.toggleConnectionEnabled(context, it) },
      onDeleteConnection = { aiConnectViewModel.deleteConnection(context, it) },
      onRemoveDiscoveredModel = { cid, m -> aiConnectViewModel.removeDiscoveredModel(context, cid, m) },
      onSelectModelForConnection = { cid, m -> aiConnectViewModel.selectModelForConnection(context, cid, m) },
      onNewConversation = { aiConnectViewModel.newConversation(context) },
      onSelectConversation = { aiConnectViewModel.selectConversation(it) },
      onDeleteConversation = { aiConnectViewModel.deleteConversation(context, it) },
      onPickAttachment = { aiHubImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
      onClearAttachment = { aiConnectViewModel.clearPendingAttachment() },
      onSendMessage = { text -> aiConnectViewModel.sendMessage(context, text, viewModel.buildSceneSummaryForAi()) },
      onStopStreaming = { aiConnectViewModel.stopStreaming() },
      onApplyToolProposal = { msgId, propId ->
        aiConnectViewModel.findToolProposal(msgId, propId)?.let { prop ->
          val msg = viewModel.executeAiToolProposal(prop)
          aiConnectViewModel.markToolProposalApplied(context, msgId, propId, msg)
        }
      },
      onDismissToolProposal = { msgId, propId -> aiConnectViewModel.dismissToolProposal(context, msgId, propId) },
      onUndoLastAiAction = { viewModel.undo() },
    )
  }

  Steps46To50SheetHost(state = state, viewModel = viewModel, context = context)

  if (state.showCommandSearchDialog) {
    val commands = remember(state.activeWorkspace, state.selectedObjectId, state.settings.viewportProjection) {
      buildList {
        add(StudioCommandItem("Undo", "Ctrl+Z") { viewModel.undo() })
        add(StudioCommandItem("Redo", "Ctrl+Shift+Z") { viewModel.redo() })
        add(StudioCommandItem("Add Mesh…", "Shift+A") { viewModel.setShowAddMeshSheet(true) })
        PrimitiveKind.entries.forEach { k ->
          add(StudioCommandItem("Add ${k.name.lowercase().replaceFirstChar { it.uppercase() }}", "") { viewModel.addPrimitive(k) })
        }
        add(StudioCommandItem("Import Image as Plane…", "") { launchImagePlanePicker() })
        add(StudioCommandItem("Import Reference Image…", "") { launchRefImagePicker() })
        add(StudioCommandItem("Move Tool", "G") { viewModel.setTool(TransformTool.MOVE) })
        add(StudioCommandItem("Rotate Tool", "R") { viewModel.setTool(TransformTool.ROTATE) })
        add(StudioCommandItem("Scale Tool", "S") { viewModel.setTool(TransformTool.SCALE) })
        add(StudioCommandItem("Toggle Object / Edit Mode", "Tab") { viewModel.toggleTabEditMode() })
        add(StudioCommandItem("Delete Selected", "X") { viewModel.deleteSelectedObjectShortcut() })
        add(StudioCommandItem("Deselect All", "") { viewModel.deselectAll() })
        add(StudioCommandItem("Box Select Toggle", "") { viewModel.toggleBoxSelectMode() })
        add(StudioCommandItem("Toggle Side Panel", "N") { viewModel.toggleInspector() })
        add(StudioCommandItem("Toggle Timeline", "") { viewModel.toggleTimeline() })
        add(StudioCommandItem("Persp / Ortho Projection", "5") { viewModel.toggleViewportProjection() })
        add(StudioCommandItem("Camera View", "0") { viewModel.toggleUseSceneCamera(!state.settings.useSceneCamera) })
        add(StudioCommandItem("Focus Selected", ".") { viewModel.frameObject() })
        add(StudioCommandItem("Front View", "1") { viewModel.applyCameraPreset(CameraPreset.FRONT) })
        add(StudioCommandItem("Right View", "3") { viewModel.applyCameraPreset(CameraPreset.RIGHT) })
        add(StudioCommandItem("Top View", "7") { viewModel.applyCameraPreset(CameraPreset.TOP) })
        add(StudioCommandItem("Reset 3D Cursor", "") { viewModel.resetCursor3D() })
        add(StudioCommandItem("Snap 3D Cursor to Selected", "") { viewModel.setCursor3DToSelected() })
        add(StudioCommandItem("Save Project", "") { viewModel.saveProjectVerified(context) })
        add(StudioCommandItem("Save / Restore Workspace Layout…", "") { viewModel.setShowSaveLayoutDialog(true) })
        add(StudioCommandItem("Render & Export…", "") { viewModel.openRenderExportSheet(context) })
        WorkspaceType.entries.forEach { ws ->
          add(StudioCommandItem("Workspace: ${ws.label}", "") { viewModel.selectWorkspace(ws) })
        }
      }
    }
    CommandSearchDialog(
      commands = commands,
      onDismiss = { viewModel.setShowCommandSearchDialog(false) },
    )
  }

  if (state.showSaveLayoutDialog) {
    val cfg = context.resources.configuration
    val wide = cfg.screenWidthDp >= 700 || cfg.screenWidthDp > cfg.screenHeightDp
    SaveRestoreLayoutDialog(
      activeWorkspaceLabel = state.activeWorkspace.label,
      savedNames = state.savedLayoutNames,
      onSaveNamed = { name -> viewModel.saveNamedWorkspaceLayout(context, name) },
      onLoadNamed = { name -> viewModel.loadNamedWorkspaceLayout(context, name, wide) },
      onDeleteNamed = { name -> viewModel.deleteNamedWorkspaceLayout(context, name) },
      onResetCurrent = { viewModel.resetWorkspaceLayout(context, wide) },
      onDismiss = { viewModel.setShowSaveLayoutDialog(false) },
    )
  }

  if (state.showContextMenuAt != null) {
    ViewportContextMenuDialog(
      hasSelection = state.selectedObjectId != null,
      onAddPrimitive = { viewModel.addPrimitive(it) },
      onDuplicate = { viewModel.duplicateObject() },
      onFocus = { viewModel.frameObject() },
      onToggleTabEdit = { viewModel.toggleTabEditMode() },
      onSnapCursorToSelected = { viewModel.setCursor3DToSelected() },
      onDelete = { viewModel.deleteSelectedObjectShortcut() },
      onDismiss = { viewModel.setContextMenuAt(null) },
    )
  }

  state.errorDialogMessage?.let { msg ->
    ImportErrorDialog(message = msg, onDismiss = { viewModel.dismissError() })
  }
}

@Composable
private fun FramingGuideOverlay(
  guide: com.example.engine.camera.FramingGuide,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val w = size.width
    val h = size.height
    val lineColor = Color.White.copy(alpha = 0.55f)
    when (guide) {
      com.example.engine.camera.FramingGuide.NONE -> Unit
      com.example.engine.camera.FramingGuide.RULE_OF_THIRDS -> {
        for (i in 1..2) {
          val x = w * (i / 3f)
          val y = h * (i / 3f)
          drawLine(lineColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.5f)
          drawLine(lineColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.5f)
        }
      }
      com.example.engine.camera.FramingGuide.GOLDEN_RATIO -> {
        val g1 = 0.382f
        val g2 = 0.618f
        listOf(g1, g2).forEach { f ->
          drawLine(lineColor, Offset(w * f, 0f), Offset(w * f, h), strokeWidth = 1.5f)
          drawLine(lineColor, Offset(0f, h * f), Offset(w, h * f), strokeWidth = 1.5f)
        }
      }
      com.example.engine.camera.FramingGuide.SAFE_ZONES -> {
        val actionInsetX = w * 0.05f
        val actionInsetY = h * 0.05f
        val titleInsetX = w * 0.10f
        val titleInsetY = h * 0.10f
        drawRect(lineColor, Offset(actionInsetX, actionInsetY), Size(w - actionInsetX * 2f, h - actionInsetY * 2f), style = Stroke(width = 1.5f))
        drawRect(Color(0xFFFFB74D).copy(alpha = 0.6f), Offset(titleInsetX, titleInsetY), Size(w - titleInsetX * 2f, h - titleInsetY * 2f), style = Stroke(width = 1.5f))
      }
      com.example.engine.camera.FramingGuide.CENTER_CROSS -> {
        val cx = w * 0.5f
        val cy = h * 0.5f
        val arm = minOf(w, h) * 0.06f
        drawLine(lineColor, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = 2f)
        drawLine(lineColor, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = 2f)
      }
      com.example.engine.camera.FramingGuide.LETTERBOX_239 -> {
        val targetH = w / 2.39f
        if (targetH < h) {
          val barH = (h - targetH) * 0.5f
          val barColor = Color.Black.copy(alpha = 0.85f)
          drawRect(barColor, Offset.Zero, Size(w, barH))
          drawRect(barColor, Offset(0f, h - barH), Size(w, barH))
          drawLine(lineColor, Offset(0f, barH), Offset(w, barH), strokeWidth = 1.5f)
          drawLine(lineColor, Offset(0f, h - barH), Offset(w, h - barH), strokeWidth = 1.5f)
        }
      }
    }
  }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

@Composable
private fun InspectorHost(
  state: com.example.ui.viewmodel.StudioUiState,
  subSelectionCount: Int,
  viewModel: StudioViewModel,
  onImportModel: () -> Unit,
  onImportBaseTex: () -> Unit,
  onImportNormalTex: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  RightInspectorPanel(
    sceneData = state.sceneData,
    selectedObject = state.selectedObject,
    selectedObjectIds = state.selectedObjectIds,
    selectionMode = state.selectionMode,
    subSelectionCount = subSelectionCount,
    activeMaterial = state.activeMaterial,
    activeClip = state.activeClip,
    activeTab = state.inspectorTab,
    isPlaying = state.isPlaying,
    isLooping = state.isLooping,
    currentFrame = state.currentFrame,
    startFrame = state.startFrame,
    endFrame = state.endFrame,
    fps = state.timelineFps,
    playbackSpeed = state.playbackSpeed,
    onSelectTab = { viewModel.setInspectorTab(it) },
    onClose = { viewModel.toggleInspector(open = false) },
    onSelectObject = { viewModel.selectObject(it) },
    onToggleVisibility = { viewModel.toggleObjectVisibility(it) },
    onDuplicateObject = { viewModel.duplicateObject(it) },
    onDeleteObject = { viewModel.deleteObject(it) },
    onRenameObject = { id, name -> viewModel.renameObject(id, name) },
    onResetTransform = { viewModel.resetSelectedTransform() },
    onTransformBegin = { viewModel.beginTransformGesture() },
    onTransformChange = { id, t -> viewModel.updateObjectTransform(id, t) },
    onTransformEnd = { viewModel.endTransformGesture() },
    onExtrude = { viewModel.extrudeSelected() },
    onInset = { viewModel.insetSelected() },
    onBevel = { viewModel.bevelSelected() },
    onTranslateSubSelection = { viewModel.translateSubSelection(it) },
    onCombine = { viewModel.combineSelectedObjects() },
    onSeparate = { viewModel.separateSelectedObject() },
    onSelectMaterial = { viewModel.selectActiveMaterial(it) },
    onCreateMaterial = { viewModel.createNewMaterial() },
    onAssignMaterial = { viewModel.assignMaterialToSelected(it) },
    onUpdateMaterial = { c, m, r, o, n, u ->
      viewModel.updateMaterialProperties(baseColor = c, metallic = m, roughness = r, opacity = o, normalScale = n, recordUndo = u)
    },
    onImportBaseTexture = onImportBaseTex,
    onImportNormalMap = onImportNormalTex,
    onRemoveTexture = { viewModel.removeTextureFromMaterial(it) },
    onOpenTexturePainter = { viewModel.openTexturePainter() },
    onSelectClip = { viewModel.setActiveClip(it) },
    onTogglePlay = { viewModel.togglePlayback() },
    onStopReset = { viewModel.stopAndResetPlayback() },
    onToggleLoop = { viewModel.toggleLoop() },
    onSetFps = { viewModel.setTimelineFps(it) },
    onSetSpeed = { viewModel.setPlaybackSpeed(it) },
    onSetFrameRange = { s, e -> viewModel.setFrameRange(s, e) },
    onAddKeyframe = { viewModel.addOrUpdateKeyframe() },
    onDeleteKeyframe = { viewModel.deleteKeyframeAtCurrentFrame() },
    settings = state.settings,
    onAddCamera = { viewModel.addCamera() },
    onSwitchCamera = { id, preview -> viewModel.switchCamera(id, preview) },
    onToggleUseSceneCamera = { viewModel.toggleUseSceneCamera(it) },
    onUpdateCameraSettings = { id, cs -> viewModel.updateCameraSettings(id, cs) },
    onAddLight = { viewModel.addLight(it) },
    onUpdateLightSettings = { id, ls -> viewModel.updateLightSettings(id, ls) },
    onUpdateSettings = { viewModel.updateSettings(it) },
    onImportModel = onImportModel,
    sculptSettings = state.sculptSettings,
    onUpdateSculptSettings = { viewModel.updateSculptSettings(it) },
    onSubdivideForSculpt = { viewModel.subdivideSelectedForSculpt() },
    onVoxelRemeshForSculpt = { viewModel.voxelRemeshSelectedForSculpt() },
    onInvertSculptMask = { viewModel.invertSculptMask() },
    onClearSculptMask = { viewModel.clearSculptMask() },
    sculptMaskedCount = state.sculptMaskedCount,
    rigSettings = state.rigSettings,
    hasSavedRig = state.hasSavedRig,
    onCreateHumanArmature = { viewModel.createHumanArmature() },
    onBindSelectedMesh = { viewModel.bindSelectedMeshToRig() },
    onUpdateRigSettings = { viewModel.updateRigSettings(it) },
    onSolveArmIk = { viewModel.solveArmIk(it) },
    onResetRigPose = { viewModel.resetRigPose() },
    onSaveRig = { viewModel.saveRigToStorage(context) },
    onLoadRig = { viewModel.loadRigFromStorage(context) },
    physicsWorld = state.physicsWorld,
    selectedBodySettings = state.selectedObjectId?.let { state.physicsBodies[it] } ?: PhysicsBodySettings(),
    onTogglePhysicsSim = { viewModel.togglePhysicsSimulation(it) },
    onResetPhysicsSim = { viewModel.resetPhysicsSimulation() },
    onUpdatePhysicsWorld = { viewModel.updatePhysicsWorld(it) },
    onUpdatePhysicsBody = { id, bs -> viewModel.updatePhysicsBody(id, bs) },
    onAddClothSheet = { viewModel.addClothSheet() },
    vfxSettings = state.vfxSettings,
    onUpdateVfxSettings = { viewModel.updateVfxSettings(it) },
    onTriggerExplosion = { viewModel.triggerVfxExplosion() },
    onResetVfx = { viewModel.resetVfx() },
    activeSceneName = state.activeSceneSlot?.name ?: "Scene 1",
    collections = state.activeSceneSlot?.collections ?: emptyList(),
    onToggleLock = { viewModel.toggleObjectLock(it) },
    onSetParent = { c, p -> viewModel.setObjectParent(c, p) },
    onOpenSceneManager = { viewModel.openSceneManager(context) },
    onCreateCollection = { viewModel.createCollection() },
    onAssignToCollection = { oid, cid -> viewModel.assignObjectToCollection(oid, cid) },
    onToggleCollectionVisibility = { viewModel.toggleCollectionVisibility(it) },
    onToggleCollectionLock = { viewModel.toggleCollectionLock(it) },
    importEnabled = !state.isImporting,
    hasSelectedFaces = state.selectedFaces.isNotEmpty(),
    onOpenMaterialLibrary = { viewModel.openMaterialLibrary(context) },
    onAssignMaterialToFaces = { viewModel.assignMaterialToSelectedFaces(it) },
    onUpdateExtendedPbr = { s, h, ao -> viewModel.updateExtendedPbr(s, h, ao) },
    savedRigPoses = state.savedRigPoses,
    lastRigDeformationMessage = state.lastRigDeformationMessage,
    onAddRigChildBone = { viewModel.addRigChildBone() },
    onDeleteSelectedRigBone = { viewModel.deleteSelectedRigBone() },
    onMirrorSelectedRigBonePose = { viewModel.mirrorSelectedRigBonePose() },
    onAddRigLimitConstraint = { viewModel.addRigLimitConstraint() },
    onApplyRigConstraints = { viewModel.applyRigConstraints() },
    onClearRigVertexGroup = { viewModel.clearRigVertexGroup(it) },
    onNormalizeRigWeights = { viewModel.normalizeRigWeights() },
    onMirrorRigVertexWeights = { viewModel.mirrorRigVertexWeights(it) },
    onSaveRigPose = { viewModel.saveRigPose(it) },
    onLoadRigPose = { viewModel.loadRigPose(it) },
    onDeleteRigPose = { viewModel.deleteRigPose(it) },
    onRunRigDeformationTest = { viewModel.runRigDeformationCheck() },
    modifier = modifier,
  )
}

@Composable
private fun SelectionModeStrip(
  activeMode: SelectionMode,
  onSelectMode: (SelectionMode) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = StudioPanel.copy(alpha = 0.85f),
    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
  ) {
    Row(modifier = Modifier.padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
      listOf(
        SelectionMode.OBJECT to "Obj",
        SelectionMode.VERTEX to "Vert",
        SelectionMode.EDGE to "Edge",
        SelectionMode.FACE to "Face",
      ).forEach { (mode, label) ->
        val sel = mode == activeMode
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(6.dp))
            .background(if (sel) StudioOrangeDim else Color.Transparent)
            .clickable { onSelectMode(mode) }
            .padding(horizontal = 7.dp, vertical = 4.dp)
            .testTag("mode_${mode.name.lowercase()}_button"),
          contentAlignment = Alignment.Center,
        ) {
          Text(label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextSecondary)
        }
      }
    }
  }
}

@Composable
private fun SubEditQuickBar(
  onSelectAll: () -> Unit,
  onClear: () -> Unit,
  onExtrude: () -> Unit,
  onInset: () -> Unit,
  onBevel: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(9.dp),
    color = StudioPanel.copy(alpha = 0.85f),
    border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange.copy(alpha = 0.45f)),
  ) {
    Row(modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
      QuickChip("All", onSelectAll)
      QuickChip("Clr", onClear)
      QuickChip("Ext", onExtrude, StudioOrange)
      QuickChip("Ins", onInset, StudioOrange)
      QuickChip("Bev", onBevel, StudioOrange)
    }
  }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit, tint: Color = StudioTextSecondary) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(6.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 6.dp, vertical = 4.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
  }
}

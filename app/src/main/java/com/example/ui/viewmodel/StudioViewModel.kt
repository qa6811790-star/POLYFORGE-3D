package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.gltf.GltfImportProgress
import com.example.engine.gltf.GltfImportResult
import com.example.engine.gltf.GltfLoader
import com.example.engine.math.AABB
import com.example.engine.math.Quat
import com.example.engine.math.Vec3
import com.example.engine.modeling.MeshEditor
import com.example.engine.scene.AlphaMode
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.AnimationInterpolation
import com.example.engine.scene.AnimationPath
import com.example.engine.scene.AnimationTrack
import com.example.engine.scene.CameraPreset
import com.example.engine.scene.EasingType
import com.example.engine.scene.EdgeKey
import com.example.engine.scene.GizmoAxis
import com.example.engine.scene.MaterialData
import com.example.engine.scene.ObjectType
import com.example.engine.scene.OrbitCameraState
import com.example.engine.scene.PrimitiveGeometry
import com.example.engine.scene.PrimitiveKind
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SelectionMode
import com.example.engine.scene.ShadingMode
import com.example.engine.scene.TextureAsset
import com.example.engine.scene.Transform
import com.example.engine.scene.TransformTool
import com.example.engine.scene.ViewportSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import android.content.Intent
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.engine.render.DeviceRenderCapabilities
import com.example.engine.render.ExportProgress
import com.example.engine.render.ExportResult
import com.example.engine.render.OffscreenRenderEngine
import com.example.engine.render.RenderConfig
import com.example.engine.render.RenderProgress
import com.example.engine.render.VideoExportConfig
import com.example.engine.render.VideoExportEngine
import com.example.engine.scene.CameraProjectionType
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.LightSettings
import com.example.engine.scene.LightType
import com.example.engine.scene.MeshPrimitive
import com.example.engine.scene.SceneEvaluator
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import com.example.engine.nodes.NodeConnection
import com.example.engine.nodes.NodeEvalResult
import com.example.engine.nodes.NodeGraph
import com.example.engine.nodes.NodeGraphEngine
import com.example.engine.nodes.NodeType
import com.example.engine.nodes.ShaderNode
import com.example.engine.physics.PhysicsBodySettings
import com.example.engine.physics.PhysicsBodyType
import com.example.engine.physics.PhysicsWorld
import com.example.engine.physics.PhysicsWorldSettings
import com.example.engine.rig.RigSettings
import com.example.engine.rig.RiggingEngine
import com.example.engine.sculpt.SculptEngine
import com.example.engine.sculpt.SculptSettings
import com.example.engine.vfx.VfxRenderBuffer
import com.example.engine.vfx.VfxSettings
import com.example.engine.vfx.VfxSystem
import com.example.engine.ai3d.Ai3DGeneratedAsset
import com.example.engine.ai3d.Ai3DGenerationRequest
import com.example.engine.ai3d.Ai3DGeneratorEngine
import com.example.engine.ai3d.Ai3DJobState
import com.example.engine.ai3d.Ai3DJobStatus
import com.example.engine.assets.AssetCategory
import com.example.engine.assets.AssetEntry
import com.example.engine.assets.AssetLibraryEngine
import com.example.engine.compositor.CompConnection
import com.example.engine.compositor.CompGraph
import com.example.engine.compositor.CompNode
import com.example.engine.compositor.CompNodeType
import com.example.engine.compositor.CompositorEngine
import com.example.engine.render.ExportFormat
import com.example.engine.scene.SavedProjectMeta
import com.example.engine.scene.SceneCollection
import com.example.engine.scene.SceneManager
import com.example.engine.scene.SceneProjectBundle
import com.example.engine.scene.StudioSceneSlot
import com.example.engine.video.MediaTrackType
import com.example.engine.video.SequenceProject
import com.example.engine.video.VideoEffectType
import com.example.engine.video.VideoSequenceEngine
import com.example.engine.video.VideoSequenceExporter
import com.example.engine.video.VideoTransitionType
import com.example.engine.mocap.MocapTake
import com.example.engine.mocap.MotionCaptureEngine
import com.example.engine.mocap.SavedMocapMeta
import com.example.engine.scene.AutoSaveInterval
import com.example.engine.scene.IntegrityReport
import com.example.engine.scene.ProjectRecoveryManager
import com.example.engine.scene.ProjectVersionMeta
import com.example.engine.scene.RecoverySnapshotInfo
import com.example.engine.scene.StorageUsageSummary
import com.example.engine.universal.ExportOptions
import com.example.engine.universal.FormatDetectionResult
import com.example.engine.universal.ModelFormat
import com.example.engine.universal.Universal3DExporter
import com.example.engine.universal.Universal3DImporter
import com.example.engine.universal.UniversalExportProgress
import com.example.engine.universal.UniversalExportResult
import com.example.engine.universal.UniversalImportProgress
import com.example.engine.universal.UniversalImportResult
import com.example.engine.universal.UniversalImportStage
import com.example.engine.universal.UniversalImportSummary
import okhttp3.Call
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.tan

enum class InspectorTab {
  OUTLINER,
  EDIT,
  SCULPT,
  RIG,
  MATERIAL,
  PHYSICS,
  VFX,
  CAMERA_LIGHT,
  ANIMATION,
}

data class StudioUiState(
  val projectName: String = "Untitled Scene",
  val sceneData: SceneData = PrimitiveGeometry.createDefaultScene(),
  val selectedObjectId: String? = "obj_default_cube",
  val selectedObjectIds: Set<String> = setOf("obj_default_cube"),
  val isMultiSelectMode: Boolean = false,
  val selectionMode: SelectionMode = SelectionMode.OBJECT,
  val selectedVertices: Set<Int> = emptySet(),
  val selectedEdges: Set<EdgeKey> = emptySet(),
  val selectedFaces: Set<Int> = emptySet(),
  val activeTool: TransformTool = TransformTool.MOVE,
  val activeGizmoAxis: GizmoAxis = GizmoAxis.NONE,
  val activeMaterialId: String? = "mat_default_cube",
  val settings: ViewportSettings = ViewportSettings(),
  val cameraState: OrbitCameraState = OrbitCameraState.DEFAULT,
  val cameraCommand: Pair<Long, OrbitCameraState>? = null,
  val canUndo: Boolean = false,
  val canRedo: Boolean = false,
  val isInspectorOpen: Boolean = false,
  val inspectorTab: InspectorTab = InspectorTab.OUTLINER,
  val isTimelineOpen: Boolean = false,
  val isPlaying: Boolean = false,
  val currentFrame: Float = 0f,
  val startFrame: Int = 0,
  val endFrame: Int = 120,
  val timelineFps: Int = 24,
  val playbackSpeed: Float = 1.0f,
  val isLooping: Boolean = true,
  val activeClipId: String? = null,
  val renderFps: Int = 60,
  val isImporting: Boolean = false,
  val importFileName: String? = null,
  val importProgress: GltfImportProgress? = null,
  val statusBanner: String? = null,
  val errorDialogMessage: String? = null,
  val showSettingsSheet: Boolean = false,
  val showAddMeshSheet: Boolean = false,
  val showRenameProjectDialog: Boolean = false,
  val paintTargetTextureId: String? = null,
  // Step 8 & 9 Render & Export state
  val showRenderExportSheet: Boolean = false,
  val deviceCapabilities: DeviceRenderCapabilities = DeviceRenderCapabilities(4096, 2048, 4096, true, false, false),
  val renderConfig: RenderConfig = RenderConfig(),
  val exportConfig: VideoExportConfig = VideoExportConfig(),
  val isRendering: Boolean = false,
  val renderProgress: RenderProgress? = null,
  val renderedBitmap: Bitmap? = null,
  val isExporting: Boolean = false,
  val exportProgress: ExportProgress? = null,
  val exportResult: ExportResult? = null,
  val exportError: String? = null,
  val exportAudioFileName: String? = null,
  // Steps 11-15 Advanced Upgrade 2.0 state
  val sculptSettings: SculptSettings = SculptSettings(),
  val rigSettings: RigSettings = RigSettings(),
  val hasSavedRig: Boolean = false,
  val physicsWorld: PhysicsWorldSettings = PhysicsWorldSettings(),
  val physicsBodies: Map<String, PhysicsBodySettings> = emptyMap(),
  val vfxSettings: VfxSettings = VfxSettings(),
  val vfxBuffer: VfxRenderBuffer? = null,
  val showNodeEditor: Boolean = false,
  val nodeGraph: NodeGraph = NodeGraph(),
  val nodeEvalResult: NodeEvalResult? = null,
  val hasSavedNodeGraph: Boolean = false,
  // Step 16 Video Sequence Editor
  val showVideoEditor: Boolean = false,
  val sequenceProject: SequenceProject = SequenceProject(),
  val selectedSeqClipId: String? = null,
  val isSeqPlaying: Boolean = false,
  val isSeqExporting: Boolean = false,
  val seqExportProgress: Float = 0f,
  val seqExportMessage: String? = null,
  val seqExportedFile: File? = null,
  // Step 17 3D Asset Library
  val showAssetLibrary: Boolean = false,
  val assetEntries: List<AssetEntry> = emptyList(),
  // Step 18 Compositing System
  val showCompositor: Boolean = false,
  val compGraph: CompGraph = CompGraph(),
  val compPreviewBitmap: Bitmap? = null,
  val hasSavedCompGraph: Boolean = false,
  // Step 19 Advanced Scene Management
  val showSceneManager: Boolean = false,
  val activeSceneId: String = "scn_default",
  val sceneSlots: List<StudioSceneSlot> = listOf(StudioSceneSlot(id = "scn_default", name = "Scene 1", sceneData = PrimitiveGeometry.createDefaultScene())),
  val savedProjects: List<SavedProjectMeta> = emptyList(),
  // Step 20 AI 3D Generator
  val showAi3DGenerator: Boolean = false,
  val ai3dRequest: Ai3DGenerationRequest = Ai3DGenerationRequest(),
  val ai3dServiceConfig: com.example.engine.ai3d.Ai3DServiceConfig = com.example.engine.ai3d.Ai3DServiceConfig(),
  val isTestingAi3dConnection: Boolean = false,
  val ai3dStatus: Ai3DJobStatus = Ai3DJobStatus(),
  val ai3dGeneratedAsset: Ai3DGeneratedAsset? = null,
  // Step 21 Motion Capture System
  val showMotionCapture: Boolean = false,
  val activeMocapTake: MocapTake? = null,
  val savedMocapTakes: List<SavedMocapMeta> = emptyList(),
  val mocapRetargetSummary: String? = null,
  // Step 22 Advanced Save, Auto-Save & Recovery
  val showRecoverySheet: Boolean = false,
  val hasUnsavedChanges: Boolean = false,
  val lastSavedAt: Long? = null,
  val autoSaveInterval: AutoSaveInterval = AutoSaveInterval.TWO_MIN,
  val projectVersions: List<ProjectVersionMeta> = emptyList(),
  val storageSummary: StorageUsageSummary = StorageUsageSummary(0L, 0L, 0L, 0),
  val lastIntegrityReport: IntegrityReport? = null,
  val pendingRecoverySnapshot: RecoverySnapshotInfo? = null,
  // Universal 3D Import / Export System
  val showImportExportSheet: Boolean = false,
  val universalImportProgress: UniversalImportProgress? = null,
  val lastImportSummary: UniversalImportSummary? = null,
  val lastImportWarnings: List<String> = emptyList(),
  val lastImportError: String? = null,
  val lastDetectedFormat: FormatDetectionResult? = null,
  val universalImportTreeUri: Uri? = null,
  val isUniversalExporting: Boolean = false,
  val universalExportProgress: UniversalExportProgress? = null,
  val lastExportMessage: String? = null,
  val lastExportError: String? = null,
  val lastExportWarnings: List<String> = emptyList(),
  val pendingExportFormat: ModelFormat = ModelFormat.GLB,
  val pendingExportOptions: ExportOptions = ExportOptions(),
  // Step 24-27 Workspace, Multi-Editor & Desktop Mode
  val activeWorkspace: com.example.engine.workspace.WorkspaceType = com.example.engine.workspace.WorkspaceType.LAYOUT,
  val workspaceConfigs: Map<com.example.engine.workspace.WorkspaceType, com.example.engine.workspace.WorkspaceLayoutConfig> = com.example.engine.workspace.WorkspaceManager.allDefaults(false),
  val savedLayoutNames: List<String> = emptyList(),
  val showSaveLayoutDialog: Boolean = false,
  val showCommandSearchDialog: Boolean = false,
  val showContextMenuAt: Pair<Float, Float>? = null,
  val isBoxSelectActive: Boolean = false,
  val boxSelectRect: FloatArray? = null,
  val pendingModifierAxis: com.example.engine.modeling.MirrorAxis = com.example.engine.modeling.MirrorAxis.X,
  // Universal Device Compatibility & Adaptive Performance
  val deviceHardwareProfile: com.example.engine.device.DeviceHardwareProfile? = null,
  val adaptivePerformanceProfile: com.example.engine.device.AdaptivePerformanceProfile =
    com.example.engine.device.AdaptivePerformanceEngine.computeProfile(null, com.example.engine.device.QualityPreset.AUTO),
  // Separate companion app: POLYFORGE POWER ENGINE connection snapshot
  val powerEngineSnapshot: com.example.engine.power.PowerEngineSnapshot =
    com.example.engine.power.PowerEngineSnapshot(),
  // Steps 29-34 Suite State
  val modifierStacks: Map<String, List<com.example.engine.modeling.ModifierEntry>> = emptyMap(),
  val modifierWarnings: List<String> = emptyList(),
  val uvMapSets: Map<String, com.example.engine.modeling.UvMapSet> = emptyMap(),
  val sculptMaskedCount: Int = 0,
  val transformPivot: com.example.engine.modeling.TransformPivot = com.example.engine.modeling.TransformPivot.MEDIAN,
  // Steps 35-40 Suite State
  val shaderNodeGraphsByMaterial: Map<String, NodeGraph> = emptyMap(),
  val nodeEditorError: String? = null,
  val showGeometryNodes: Boolean = false,
  val geoNodeGraph: com.example.engine.geonodes.GeoNodeGraph = com.example.engine.geonodes.GeoNodeGraph(),
  val geoEvalResult: com.example.engine.geonodes.GeoEvalResult? = null,
  val geoSavedGroups: Map<String, com.example.engine.geonodes.GeoNodeGroup> = emptyMap(),
  val geoNodeError: String? = null,
  val showProceduralGenerator: Boolean = false,
  val isGeneratingProcedural: Boolean = false,
  val showMaterialLibrary: Boolean = false,
  val customMaterialEntries: List<com.example.engine.materials.MaterialPresetEntry> = emptyList(),
  val favoriteMaterialIds: Set<String> = emptySet(),
  val exportedMaterialLibraryJson: String? = null,
  val savedRigPoses: List<com.example.engine.rig.SavedPose> = emptyList(),
  val lastRigDeformationMessage: String? = null,
  val showAnimationWorkspace: Boolean = false,
  val hasKeyframeClipboard: Boolean = false,
  // Step 41: Facial Animation
  val showFacialSheet: Boolean = false,
  val facialRig: com.example.engine.facial.FacialRigData? = null,
  val facialTimeSec: Float = 0f,
  val facialStatusMessage: String? = null,
  // Step 42: Hair System
  val showHairSheet: Boolean = false,
  val hairSystem: com.example.engine.hair.HairSystemData? = null,
  val hairSettings: com.example.engine.hair.HairSettings = com.example.engine.hair.HairSettings(),
  val hairStatusMessage: String? = null,
  // Step 43: Character Animation
  val showCharAnimSheet: Boolean = false,
  val hasPoseClipboard: Boolean = false,
  val charAnimMotionPath: List<Vec3> = emptyList(),
  val charAnimStatusMessage: String? = null,
  // Step 44: Cloth Simulation
  val showClothSheet: Boolean = false,
  val clothSettings: com.example.engine.cloth.ClothSimSettings = com.example.engine.cloth.ClothSimSettings(),
  val clothCache: com.example.engine.cloth.BakedClothCache? = null,
  val clothBaking: Boolean = false,
  val clothBakeProgress: Float = 0f,
  val clothScrubFrame: Int = 0,
  val clothStatusMessage: String? = null,
  // Step 45: Fluid & Smoke Simulation
  val showFluidSheet: Boolean = false,
  val fluidSettings: com.example.engine.fluid.FluidSimSettings = com.example.engine.fluid.FluidSimSettings(),
  val fluidCache: com.example.engine.fluid.BakedFluidCache? = null,
  val fluidBaking: Boolean = false,
  val fluidBakeProgress: Float = 0f,
  val fluidScrubFrame: Int = 0,
  val fluidStatusMessage: String? = null,
  // Step 46: VFX Studio
  val showVfxStudioSheet: Boolean = false,
  val vfxEmitters: List<com.example.engine.vfx.VfxEmitter> = emptyList(),
  val vfxCache: com.example.engine.vfx.VfxCache? = null,
  val vfxBaking: Boolean = false,
  val vfxBakeProgress: Float = 0f,
  val vfxScrubFrame: Int = 0,
  val chromaKeySettings: com.example.engine.vfx.ChromaKeySettings = com.example.engine.vfx.ChromaKeySettings(),
  val rotoMask: com.example.engine.vfx.RotoMask = com.example.engine.vfx.RotoMask(),
  val lensEffectsSettings: com.example.engine.vfx.LensEffectsSettings = com.example.engine.vfx.LensEffectsSettings(),
  val lastMotionTrackResult: com.example.engine.vfx.MotionTrackResult? = null,
  val vfxStudioStatusMessage: String? = null,
  // Step 47: Advanced Camera System
  val showCameraRigSheet: Boolean = false,
  val cameraShots: List<com.example.engine.camera.CameraShot> = emptyList(),
  val activeCameraPath: com.example.engine.camera.CameraPathConfig? = null,
  val activeFramingGuide: com.example.engine.camera.FramingGuide = com.example.engine.camera.FramingGuide.NONE,
  val cameraAspectRatio: com.example.engine.camera.CameraAspectRatio = com.example.engine.camera.CameraAspectRatio.WIDESCREEN_16_9,
  val cameraRigStatusMessage: String? = null,
  // Step 48: Render Profiles, Denoiser & Queue
  val renderQualityProfile: com.example.engine.render.RenderQualityProfile = com.example.engine.render.RenderQualityProfile.MEDIUM,
  val denoiseStrength: Float = 0.35f,
  val renderQueue: List<com.example.engine.render.RenderQueueJob> = emptyList(),
  // Step 49: Sandboxed Plugin System
  val showPluginManagerSheet: Boolean = false,
  val installedPlugins: List<com.example.engine.plugins.InstalledPlugin> = emptyList(),
  val pluginErrorLogs: List<com.example.engine.plugins.PluginErrorLog> = emptyList(),
  val pendingPluginInstallManifest: com.example.engine.plugins.PluginManifest? = null,
  val pluginStatusMessage: String? = null,
  // Step 50: Real Cloud Collaboration (Google Sign-In + Firestore)
  val showCloudCollabSheet: Boolean = false,
  val cloudUser: com.example.engine.cloud.CloudUserSummary? = null,
  val cloudSyncState: com.example.engine.cloud.SyncState = com.example.engine.cloud.SyncState.SIGNED_OUT,
  val isNetworkOnline: Boolean = false,
  val cloudProjects: List<com.example.engine.cloud.CloudProjectDoc> = emptyList(),
  val activeCloudProjectId: String? = null,
  val activeCloudBaseVersion: Long = 1L,
  val cloudVersions: List<com.example.engine.cloud.CloudVersionDoc> = emptyList(),
  val cloudActivity: List<com.example.engine.cloud.CloudActivityDoc> = emptyList(),
  val cloudSharedAssets: List<com.example.engine.cloud.CloudSharedAssetDoc> = emptyList(),
  val offlineCloudQueue: List<com.example.engine.cloud.OfflineQueueEntry> = emptyList(),
  val cloudConflict: com.example.engine.cloud.CloudConflict? = null,
  val autoCloudSync: Boolean = false,
  val cloudStatusMessage: String? = null,
  // NEXORA @CONNECT: Local Android AI App Connectivity
  val showNexoraConnectSheet: Boolean = false,
) {
  val activeWorkspaceConfig: com.example.engine.workspace.WorkspaceLayoutConfig
    get() = workspaceConfigs[activeWorkspace] ?: com.example.engine.workspace.WorkspaceManager.defaultConfig(activeWorkspace)
  val activeSceneSlot: StudioSceneSlot?
    get() = sceneSlots.firstOrNull { it.id == activeSceneId } ?: sceneSlots.firstOrNull()
  val selectedObject: SceneObject?
    get() = sceneData.findObject(selectedObjectId)

  val activeMaterial: MaterialData?
    get() = activeMaterialId?.let { sceneData.materials[it] }
      ?: selectedObject?.let { it.materialId ?: it.primitives.firstOrNull()?.materialId }?.let { sceneData.materials[it] }
      ?: sceneData.materials.values.firstOrNull()

  val activeClip: AnimationClip?
    get() = activeClipId?.let { id -> sceneData.animations.firstOrNull { it.id == id } }
      ?: sceneData.animations.firstOrNull()

  val totalFrames: Int get() = (endFrame - startFrame).coerceAtLeast(1)
}

class StudioViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(StudioUiState())
  val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

  private val undoStack = ArrayDeque<SceneData>()
  private val redoStack = ArrayDeque<SceneData>()
  private val maxHistory = 20
  private var gestureStartSnapshot: SceneData? = null
  private var powerEngineManager: com.example.engine.power.PowerEngineConnectionManager? = null
  private var powerEngineCollectJob: Job? = null
  private val memoryPressureListener = com.example.engine.diagnostics.MemoryPressureMonitor.Listener { critical ->
    onMemoryPressure(critical)
  }
  private val deviceProfileListener = com.example.engine.device.DeviceCapabilityEngine.Listener { profile ->
    _uiState.update { st ->
      val nextAdaptive = if (st.settings.adaptivePerformanceEnabled) {
        com.example.engine.device.AdaptivePerformanceEngine.computeProfile(
          hardware = profile,
          preset = st.settings.qualityPreset,
          measuredFps = st.renderFps.takeIf { it > 0 } ?: 60,
        )
      } else {
        com.example.engine.device.AdaptivePerformanceEngine.computeProfile(
          hardware = profile,
          preset = st.settings.qualityPreset,
          thermalOverride = com.example.engine.device.ThermalLevel.NONE,
          memoryCritical = false,
          measuredFps = 60,
        )
      }
      st.copy(deviceHardwareProfile = profile, adaptivePerformanceProfile = nextAdaptive)
    }
  }

  init {
    com.example.engine.diagnostics.MemoryPressureMonitor.register(memoryPressureListener)
    com.example.engine.device.DeviceCapabilityEngine.registerListener(deviceProfileListener)
  }

  private fun onMemoryPressure(critical: Boolean) {
    val keep = if (critical) 4 else 10
    while (undoStack.size > keep) undoStack.removeFirst()
    while (redoStack.size > keep / 2) redoStack.removeFirst()
    if (critical) {
      nodeBaseMeshes.clear()
      savedCompGraphJson = null
      savedRigJson = null
      savedNodeGraphJson = null
    }
    syncHistoryFlags()
    recomputeAdaptiveProfile(memoryCritical = critical)
  }
  private var cameraCmdCounter = 0L
  private var playbackJob: Job? = null
  private var statusJob: Job? = null
  private var renderJob: Job? = null
  private var exportJob: Job? = null
  private var simLoopJob: Job? = null
  private var importJob: Job? = null
  private val importCancelled = AtomicBoolean(false)
  private var universalExportJob: Job? = null
  private val universalExportCancelled = AtomicBoolean(false)
  private val renderCancelled = AtomicBoolean(false)
  private val exportCancelled = AtomicBoolean(false)
  private val physicsWorldEngine = PhysicsWorld()
  private val vfxSystemEngine = VfxSystem()
  private var physicsResetSnapshot: SceneData? = null
  private var rigPoseRestSnapshot: Map<String, Transform> = emptyMap()
  private var savedRigJson: String? = null
  private var savedNodeGraphJson: String? = null
  private val nodeBaseMeshes = HashMap<String, com.example.engine.scene.MeshPrimitive>()
  // Steps 16-20 runtime trackers
  private var seqPlaybackJob: Job? = null
  private var seqExportJob: Job? = null
  private val seqExportCancelled = AtomicBoolean(false)
  private var compSourceBitmap: Bitmap? = null
  private var savedCompGraphJson: String? = null
  private var ai3dJob: Job? = null
  private val ai3dCancelled = AtomicBoolean(false)
  private val ai3dActiveCall = AtomicReference<Call?>(null)
  // Step 22 auto-save loop + context ref (applicationContext only, never Activity)
  private var autoSaveJob: Job? = null
  private var appContextRef: Context? = null

  private fun pushUndoSnapshot(snapshot: SceneData) {
    undoStack.addLast(snapshot)
    while (undoStack.size > maxHistory) undoStack.removeFirst()
    redoStack.clear()
    syncHistoryFlags()
    markDirty()
  }

  private fun markDirty() {
    if (!_uiState.value.hasUnsavedChanges) {
      _uiState.update { it.copy(hasUnsavedChanges = true) }
    }
    appContextRef?.let { ctx ->
      viewModelScope.launch(Dispatchers.IO) { ProjectRecoveryManager.markSessionDirty(ctx) }
    }
  }

  private fun syncHistoryFlags() {
    _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty()) }
  }

  fun undo() {
    val prev = undoStack.removeLastOrNull() ?: return
    redoStack.addLast(_uiState.value.sceneData)
    _uiState.update { state ->
      val nextSel = state.selectedObjectId?.takeIf { prev.findObject(it) != null }
      val nextMulti = state.selectedObjectIds.filter { prev.findObject(it) != null }.toSet()
      state.copy(
        sceneData = prev,
        selectedObjectId = nextSel,
        selectedObjectIds = if (nextMulti.isNotEmpty()) nextMulti else setOfNotNull(nextSel),
        selectedVertices = emptySet(),
        selectedEdges = emptySet(),
        selectedFaces = emptySet(),
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    showStatus("Undo")
  }

  fun redo() {
    val next = redoStack.removeLastOrNull() ?: return
    undoStack.addLast(_uiState.value.sceneData)
    _uiState.update { state ->
      val nextSel = state.selectedObjectId?.takeIf { next.findObject(it) != null }
      val nextMulti = state.selectedObjectIds.filter { next.findObject(it) != null }.toSet()
      state.copy(
        sceneData = next,
        selectedObjectId = nextSel,
        selectedObjectIds = if (nextMulti.isNotEmpty()) nextMulti else setOfNotNull(nextSel),
        selectedVertices = emptySet(),
        selectedEdges = emptySet(),
        selectedFaces = emptySet(),
        canUndo = undoStack.isNotEmpty(),
        canRedo = redoStack.isNotEmpty(),
      )
    }
    showStatus("Redo")
  }

  fun setProjectName(name: String) {
    val trimmed = name.trim().ifEmpty { "Untitled Scene" }
    _uiState.update { it.copy(projectName = trimmed, showRenameProjectDialog = false) }
  }

  fun setTool(tool: TransformTool) {
    _uiState.update { it.copy(activeTool = tool) }
  }

  fun toggleMultiSelectMode() {
    _uiState.update {
      val next = !it.isMultiSelectMode
      it.copy(isMultiSelectMode = next)
    }
    showStatus(if (_uiState.value.isMultiSelectMode) "Multi-select ON" else "Multi-select OFF")
  }

  fun setSelectionMode(mode: SelectionMode) {
    _uiState.update {
      it.copy(
        selectionMode = mode,
        selectedVertices = emptySet(),
        selectedEdges = emptySet(),
        selectedFaces = emptySet(),
      )
    }
  }

  fun selectObject(objectId: String?) {
    _uiState.update { state ->
      if (objectId == null) {
        if (state.isMultiSelectMode) state
        else state.copy(selectedObjectId = null, selectedObjectIds = emptySet(), selectedVertices = emptySet(), selectedEdges = emptySet(), selectedFaces = emptySet())
      } else {
        val matId = state.sceneData.findObject(objectId)?.let { it.materialId ?: it.primitives.firstOrNull()?.materialId }
        if (state.isMultiSelectMode) {
          val nextSet = if (objectId in state.selectedObjectIds) state.selectedObjectIds - objectId else state.selectedObjectIds + objectId
          val nextPrimary = nextSet.lastOrNull()
          state.copy(
            selectedObjectId = nextPrimary,
            selectedObjectIds = nextSet,
            activeMaterialId = matId ?: state.activeMaterialId,
          )
        } else {
          state.copy(
            selectedObjectId = objectId,
            selectedObjectIds = setOf(objectId),
            activeMaterialId = matId ?: state.activeMaterialId,
            selectedVertices = emptySet(),
            selectedEdges = emptySet(),
            selectedFaces = emptySet(),
          )
        }
      }
    }
  }

  // Sub-object Selection (Vertex / Edge / Face)
  fun toggleVertexSelection(vertexIdx: Int) {
    _uiState.update { s ->
      val next = if (vertexIdx in s.selectedVertices) s.selectedVertices - vertexIdx else s.selectedVertices + vertexIdx
      s.copy(selectedVertices = next)
    }
  }

  fun toggleEdgeSelection(edge: EdgeKey) {
    _uiState.update { s ->
      val next = if (edge in s.selectedEdges) s.selectedEdges - edge else s.selectedEdges + edge
      s.copy(selectedEdges = next)
    }
  }

  fun toggleFaceSelection(faceIdx: Int) {
    _uiState.update { s ->
      val next = if (faceIdx in s.selectedFaces) s.selectedFaces - faceIdx else s.selectedFaces + faceIdx
      s.copy(selectedFaces = next)
    }
  }

  fun selectAllSubElements() {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    try {
      _uiState.update { s ->
        when (s.selectionMode) {
          SelectionMode.VERTEX -> s.copy(selectedVertices = (0 until prim.vertexCount).toSet())
          SelectionMode.EDGE -> s.copy(selectedEdges = prim.uniqueEdges().toSet())
          SelectionMode.FACE -> s.copy(selectedFaces = (0 until prim.triangleCount).toSet())
          SelectionMode.OBJECT -> s.copy(
            selectedObjectIds = s.sceneData.objects.filter { it.type == ObjectType.MESH }.map { it.id }.toSet()
          )
        }
      }
    } catch (t: Throwable) {
      com.example.engine.diagnostics.CrashLogger.recordNonFatal("StudioViewModel.selectAllSubElements", t)
      showStatus("Unable to select all elements: ${t.message ?: "error"}")
    }
  }

  fun clearSubSelection() {
    _uiState.update { it.copy(selectedVertices = emptySet(), selectedEdges = emptySet(), selectedFaces = emptySet()) }
  }

  // STEP 4: Real Mesh Modeling Operations
  fun extrudeSelected(distance: Float = 0.34f) {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: run {
      showStatus("Select a mesh object to extrude")
      return
    }
    pushUndoSnapshot(_uiState.value.sceneData)
    val (newPrim, newFaces) = MeshEditor.extrudeFaces(prim, _uiState.value.selectedFaces, distance)
    replaceObjectPrimaryPrimitive(obj.id, newPrim, newFaces)
    showStatus("Extruded ${newFaces.size} faces")
  }

  fun insetSelected(amount: Float = 0.24f) {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: run {
      showStatus("Select a mesh object to inset")
      return
    }
    pushUndoSnapshot(_uiState.value.sceneData)
    val (newPrim, newFaces) = MeshEditor.insetFaces(prim, _uiState.value.selectedFaces, amount)
    replaceObjectPrimaryPrimitive(obj.id, newPrim, newFaces)
    showStatus("Inset ${newFaces.size} faces")
  }

  fun bevelSelected(inset: Float = 0.16f, lift: Float = 0.12f) {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: run {
      showStatus("Select a mesh object to bevel")
      return
    }
    pushUndoSnapshot(_uiState.value.sceneData)
    val (newPrim, newFaces) = MeshEditor.bevelFaces(prim, _uiState.value.selectedFaces, inset, lift)
    replaceObjectPrimaryPrimitive(obj.id, newPrim, newFaces)
    showStatus("Beveled ${newFaces.size} faces")
  }

  fun translateSubSelection(delta: Vec3) {
    val s = _uiState.value
    val obj = s.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val vertIndices = when (s.selectionMode) {
      SelectionMode.VERTEX -> s.selectedVertices
      SelectionMode.EDGE -> s.selectedEdges.flatMap { listOf(it.a, it.b) }.toSet()
      SelectionMode.FACE -> s.selectedFaces.flatMap { f ->
        if (f * 3 + 2 < prim.indices.size) listOf(prim.indices[f * 3], prim.indices[f * 3 + 1], prim.indices[f * 3 + 2])
        else emptyList()
      }.toSet()
      SelectionMode.OBJECT -> return
    }
    if (vertIndices.isEmpty()) {
      showStatus("Tap vertices, edges, or faces first")
      return
    }
    pushUndoSnapshot(s.sceneData)
    val nextPrim = MeshEditor.translateVertices(prim, vertIndices, delta)
    replaceObjectPrimaryPrimitive(obj.id, nextPrim, s.selectedFaces)
  }

  private fun replaceObjectPrimaryPrimitive(objectId: String, newPrim: com.example.engine.scene.MeshPrimitive, newSelectedFaces: Set<Int>) {
    _uiState.update { state ->
      val updatedObjs = state.sceneData.objects.map { obj ->
        if (obj.id == objectId) obj.copy(primitives = listOf(newPrim) + obj.primitives.drop(1)) else obj
      }
      state.copy(
        sceneData = state.sceneData.copy(objects = updatedObjs),
        selectedFaces = newSelectedFaces,
      )
    }
  }

  fun combineSelectedObjects() {
    val state = _uiState.value
    val result = MeshEditor.combineObjects(state.sceneData, state.selectedObjectIds)
    if (result == null) {
      showStatus("Enable Multi-Select and pick 2+ meshes to combine")
      return
    }
    pushUndoSnapshot(state.sceneData)
    val (nextScene, newId) = result
    _uiState.update {
      it.copy(
        sceneData = nextScene,
        selectedObjectId = newId,
        selectedObjectIds = setOf(newId),
        selectionMode = SelectionMode.OBJECT,
        selectedFaces = emptySet(),
        selectedEdges = emptySet(),
        selectedVertices = emptySet(),
      )
    }
    showStatus("Combined ${state.selectedObjectIds.size} meshes")
  }

  fun separateSelectedObject() {
    val state = _uiState.value
    val targetId = state.selectedObjectId ?: return
    val result = MeshEditor.separateObject(state.sceneData, targetId, state.selectedFaces)
    if (result == null) {
      showStatus("Select faces or a multi-part mesh to separate")
      return
    }
    pushUndoSnapshot(state.sceneData)
    val (nextScene, newId) = result
    _uiState.update {
      it.copy(
        sceneData = nextScene,
        selectedObjectId = newId,
        selectedObjectIds = setOf(newId),
        selectedFaces = emptySet(),
        selectedEdges = emptySet(),
        selectedVertices = emptySet(),
      )
    }
    showStatus("Separated mesh")
  }

  // STEP 5: Material & Texture Editor
  fun selectActiveMaterial(materialId: String) {
    _uiState.update { it.copy(activeMaterialId = materialId) }
  }

  fun createNewMaterial() {
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    val idx = cur.materials.size + 1
    val matId = "mat_${UUID.randomUUID().toString().take(8)}"
    val mat = MaterialData(
      id = matId,
      name = "Material $idx",
      baseColor = floatArrayOf(0.86f, 0.45f, 0.22f, 1.0f),
      metallic = 0.25f,
      roughness = 0.35f,
    )
    _uiState.update {
      it.copy(
        sceneData = cur.copy(materials = cur.materials + (matId to mat)),
        activeMaterialId = matId,
      )
    }
    showStatus("Created ${mat.name}")
  }

  fun assignMaterialToSelected(materialId: String) {
    val cur = _uiState.value
    val targetIds = if (cur.selectedObjectIds.isNotEmpty()) cur.selectedObjectIds else setOfNotNull(cur.selectedObjectId)
    if (targetIds.isEmpty()) return
    pushUndoSnapshot(cur.sceneData)
    val updatedObjs = cur.sceneData.objects.map { obj ->
      if (obj.id in targetIds && obj.type == ObjectType.MESH) {
        obj.copy(
          materialId = materialId,
          primitives = obj.primitives.map { it.copy(materialId = materialId) },
        )
      } else obj
    }
    _uiState.update { it.copy(sceneData = cur.sceneData.copy(objects = updatedObjs), activeMaterialId = materialId) }
    showStatus("Assigned ${cur.sceneData.materials[materialId]?.name ?: "Material"}")
  }

  fun updateMaterialProperties(
    materialId: String? = _uiState.value.activeMaterial?.id,
    baseColor: FloatArray? = null,
    metallic: Float? = null,
    roughness: Float? = null,
    opacity: Float? = null,
    normalScale: Float? = null,
    recordUndo: Boolean = false,
  ) {
    val id = materialId ?: return
    val cur = _uiState.value.sceneData
    val mat = cur.materials[id] ?: return
    if (recordUndo) pushUndoSnapshot(cur)

    val nextColor = (baseColor ?: mat.baseColor).copyOf()
    if (opacity != null) nextColor[3] = opacity.coerceIn(0.05f, 1f)
    val alphaMode = if (nextColor[3] < 0.99f) AlphaMode.BLEND else if (mat.alphaMode == AlphaMode.MASK) AlphaMode.MASK else AlphaMode.OPAQUE

    val updated = mat.copy(
      baseColor = nextColor,
      metallic = metallic?.coerceIn(0f, 1f) ?: mat.metallic,
      roughness = roughness?.coerceIn(0.04f, 1f) ?: mat.roughness,
      normalScale = normalScale?.coerceIn(0f, 2f) ?: mat.normalScale,
      alphaMode = alphaMode,
    )
    _uiState.update { it.copy(sceneData = cur.copy(materials = cur.materials + (id to updated))) }
  }

  fun importTextureForMaterial(context: Context, uri: Uri, isNormalMap: Boolean) {
    val matId = _uiState.value.activeMaterial?.id ?: return
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val bitmap = withContext(Dispatchers.IO) {
        try {
          appCtx.contentResolver.openInputStream(uri)?.use { stream ->
            val maxTexBytes = 20L * 1024L * 1024L
            val bytes = GltfLoader.readStreamBounded(stream, maxBytes = maxTexBytes)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@use null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
              inSampleSize = sample
              inPreferredConfig = Bitmap.Config.ARGB_8888
            })
          }
        } catch (_: OutOfMemoryError) {
          null
        } catch (_: Exception) {
          null
        }
      }
      if (bitmap == null) {
        showStatus("Failed to load texture image (unsupported, corrupted, or too large)")
        return@launch
      }
      val cur = _uiState.value.sceneData
      val mat = cur.materials[matId] ?: return@launch
      pushUndoSnapshot(cur)
      val texId = "tex_${UUID.randomUUID().toString().take(8)}"
      val asset = TextureAsset(id = texId, name = if (isNormalMap) "Normal Map" else "Albedo Texture", bitmap = bitmap)
      val updatedMat = if (isNormalMap) mat.copy(normalTextureId = texId) else mat.copy(baseColorTextureId = texId)
      _uiState.update {
        it.copy(
          sceneData = cur.copy(
            textures = cur.textures + (texId to asset),
            materials = cur.materials + (matId to updatedMat),
          )
        )
      }
      showStatus(if (isNormalMap) "Applied normal map" else "Applied texture")
    }
  }

  fun removeTextureFromMaterial(isNormalMap: Boolean) {
    val mat = _uiState.value.activeMaterial ?: return
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    val updated = if (isNormalMap) mat.copy(normalTextureId = null) else mat.copy(baseColorTextureId = null)
    _uiState.update { it.copy(sceneData = cur.copy(materials = cur.materials + (mat.id to updated))) }
  }

  fun openTexturePainter() {
    val mat = _uiState.value.activeMaterial ?: return
    val cur = _uiState.value.sceneData
    val existing = mat.baseColorTextureId?.let { cur.textures[it] }
    if (existing != null && existing.isEditableCopy) {
      _uiState.update { it.copy(paintTargetTextureId = existing.id) }
      return
    }
    // Clone imported texture or generate a fresh 512x512 canvas tinted with base color so originals stay preserved!
    val bmp = if (existing != null && !existing.bitmap.isRecycled) {
      existing.bitmap.copy(Bitmap.Config.ARGB_8888, true)
    } else {
      val b = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
      val c = Canvas(b)
      val r = (mat.baseColor[0] * 255).roundToInt().coerceIn(0, 255)
      val g = (mat.baseColor[1] * 255).roundToInt().coerceIn(0, 255)
      val bl = (mat.baseColor[2] * 255).roundToInt().coerceIn(0, 255)
      c.drawColor(Color.rgb(r, g, bl))
      b
    }
    val texId = "tex_paint_${UUID.randomUUID().toString().take(8)}"
    val asset = TextureAsset(id = texId, name = "${mat.name} Paint", bitmap = bmp, version = 1, isEditableCopy = true)
    val updatedMat = mat.copy(baseColorTextureId = texId)
    _uiState.update {
      it.copy(
        sceneData = cur.copy(
          textures = cur.textures + (texId to asset),
          materials = cur.materials + (mat.id to updatedMat),
        ),
        paintTargetTextureId = texId,
      )
    }
  }

  fun notifyTexturePainted(textureId: String) {
    _uiState.update { state ->
      val asset = state.sceneData.textures[textureId] ?: return@update state
      state.copy(
        sceneData = state.sceneData.copy(
          textures = state.sceneData.textures + (textureId to asset.copy(version = asset.version + 1))
        )
      )
    }
  }

  fun closeTexturePainter() {
    _uiState.update { it.copy(paintTargetTextureId = null) }
  }

  // Camera & UI Toggles
  fun onGizmoAxisChanged(axis: GizmoAxis) = _uiState.update { it.copy(activeGizmoAxis = axis) }
  fun onCameraChanged(state: OrbitCameraState) = _uiState.update { it.copy(cameraState = state) }
  fun onFpsUpdated(fps: Int) {
    val prev = _uiState.value.renderFps
    if (prev != fps) {
      _uiState.update { it.copy(renderFps = fps) }
      if ((prev in 1..20) != (fps in 1..20)) {
        recomputeAdaptiveProfile(measuredFps = fps)
      }
    }
  }

  fun toggleInspector(open: Boolean? = null, tab: InspectorTab? = null) {
    _uiState.update { state ->
      state.copy(isInspectorOpen = open ?: !state.isInspectorOpen, inspectorTab = tab ?: state.inspectorTab)
    }
  }

  fun setInspectorTab(tab: InspectorTab) = _uiState.update { it.copy(inspectorTab = tab, isInspectorOpen = true) }
  fun toggleTimeline(open: Boolean? = null) = _uiState.update { it.copy(isTimelineOpen = open ?: !it.isTimelineOpen) }
  fun setShowSettingsSheet(show: Boolean) = _uiState.update { it.copy(showSettingsSheet = show) }
  fun setShowAddMeshSheet(show: Boolean) = _uiState.update { it.copy(showAddMeshSheet = show) }
  fun setShowRenameProjectDialog(show: Boolean) = _uiState.update { it.copy(showRenameProjectDialog = show) }
  fun dismissError() = _uiState.update { it.copy(errorDialogMessage = null) }
  fun updateSettings(transform: (ViewportSettings) -> ViewportSettings) = _uiState.update { it.copy(settings = transform(it.settings)) }
  fun setShadingMode(mode: ShadingMode) = _uiState.update { it.copy(settings = it.settings.copy(shadingMode = mode)) }

  fun applyCameraPreset(preset: CameraPreset) {
    val cur = _uiState.value.cameraState
    val next = when (preset) {
      CameraPreset.PERSPECTIVE -> OrbitCameraState.DEFAULT.copy(target = cur.target, distance = cur.distance.coerceIn(3f, 12f))
      CameraPreset.FRONT -> cur.copy(yawDeg = 0f, pitchDeg = 0f)
      CameraPreset.BACK -> cur.copy(yawDeg = 180f, pitchDeg = 0f)
      CameraPreset.RIGHT -> cur.copy(yawDeg = 90f, pitchDeg = 0f)
      CameraPreset.LEFT -> cur.copy(yawDeg = -90f, pitchDeg = 0f)
      CameraPreset.TOP -> cur.copy(yawDeg = 0f, pitchDeg = 86f)
      CameraPreset.BOTTOM -> cur.copy(yawDeg = 0f, pitchDeg = -86f)
    }
    sendCameraCommand(next)
  }

  fun resetCamera() {
    sendCameraCommand(OrbitCameraState.DEFAULT)
    showStatus("Camera reset")
  }

  fun frameObject(objectId: String? = _uiState.value.selectedObjectId) {
    val targetId = objectId ?: return
    val bounds = _uiState.value.sceneData.worldBounds(targetId)
    if (bounds.isValid) frameBounds(bounds)
  }

  private fun frameBounds(bounds: AABB) {
    val center = bounds.center
    val extent = max(bounds.maxExtent, 0.4f)
    val fovRad = Math.toRadians(_uiState.value.cameraState.fovDeg.toDouble())
    val dist = ((extent * 0.78f) / tan(fovRad * 0.5).toFloat()).coerceIn(1.4f, 120f)
    sendCameraCommand(_uiState.value.cameraState.copy(target = center, distance = dist))
  }

  private fun sendCameraCommand(target: OrbitCameraState) {
    cameraCmdCounter++
    _uiState.update { it.copy(cameraCommand = cameraCmdCounter to target, cameraState = target) }
  }

  // Transform operations
  fun beginTransformGesture() { gestureStartSnapshot = _uiState.value.sceneData }

  fun updateObjectTransform(objectId: String, transform: Transform, recordUndoImmediately: Boolean = false) {
    val before = _uiState.value.sceneData
    if (recordUndoImmediately) pushUndoSnapshot(before)
    _uiState.update { state ->
      state.copy(
        sceneData = state.sceneData.copy(
          objects = state.sceneData.objects.map { if (it.id == objectId) it.copy(transform = transform) else it }
        )
      )
    }
  }

  fun endTransformGesture() {
    val start = gestureStartSnapshot
    gestureStartSnapshot = null
    if (start != null && start != _uiState.value.sceneData) pushUndoSnapshot(start)
  }

  fun resetSelectedTransform() {
    val obj = _uiState.value.selectedObject ?: return
    val defaultPos = if (obj.primitiveKind == PrimitiveKind.CUBE) Vec3(0f, 0.5f, 0f) else Vec3.ZERO
    updateObjectTransform(obj.id, Transform(position = defaultPos), recordUndoImmediately = true)
    showStatus("Transform reset")
  }

  fun renameObject(objectId: String, newName: String) {
    val clean = newName.trim()
    if (clean.isEmpty()) return
    pushUndoSnapshot(_uiState.value.sceneData)
    _uiState.update { state ->
      state.copy(sceneData = state.sceneData.copy(objects = state.sceneData.objects.map { if (it.id == objectId) it.copy(name = clean) else it }))
    }
  }

  fun toggleObjectVisibility(objectId: String) {
    pushUndoSnapshot(_uiState.value.sceneData)
    _uiState.update { state ->
      state.copy(sceneData = state.sceneData.copy(objects = state.sceneData.objects.map { if (it.id == objectId) it.copy(visible = !it.visible) else it }))
    }
  }

  fun addPrimitive(kind: PrimitiveKind) {
    val current = _uiState.value.sceneData
    val baseName = when (kind) {
      PrimitiveKind.CUBE -> "Cube"
      PrimitiveKind.SPHERE -> "Sphere"
      PrimitiveKind.CYLINDER -> "Cylinder"
      PrimitiveKind.CONE -> "Cone"
      PrimitiveKind.TORUS -> "Torus"
      PrimitiveKind.PLANE -> "Plane"
    }
    try {
      val count = current.objects.count { it.name.startsWith(baseName) }
      val name = if (count == 0) baseName else "$baseName.${count.toString().padStart(3, '0')}"

      val palette = listOf(
        floatArrayOf(0.76f, 0.78f, 0.82f, 1f),
        floatArrayOf(0.32f, 0.62f, 0.92f, 1f),
        floatArrayOf(0.92f, 0.50f, 0.25f, 1f),
        floatArrayOf(0.30f, 0.76f, 0.54f, 1f),
        floatArrayOf(0.84f, 0.42f, 0.48f, 1f),
      )
      val color = palette[current.objects.size % palette.size].copyOf()
      val mat = MaterialData(
        id = "mat_${UUID.randomUUID().toString().take(8)}",
        name = "$name Mat",
        baseColor = color,
        metallic = 0.14f,
        roughness = 0.42f,
      )
      val prim = PrimitiveGeometry.createPrimitive(kind, mat.id)
      // Validate every attribute before the mesh enters scene state / the GL renderer.
      // A valid AABB alone is not enough: malformed indices or UVs can fail later in drawing.
      val expectedPositionFloats = prim.vertexCount.toLong() * 3L
      val expectedUvFloats = prim.vertexCount.toLong() * 2L
      val validAttributes =
        prim.vertexCount > 0 &&
          prim.triangleCount > 0 &&
          expectedPositionFloats == prim.positions.size.toLong() &&
          expectedPositionFloats == prim.normals.size.toLong() &&
          (prim.uvs == null || expectedUvFloats == prim.uvs.size.toLong()) &&
          prim.positions.all { it.isFinite() } &&
          prim.normals.all { it.isFinite() } &&
          (prim.uvs == null || prim.uvs.all { it.isFinite() }) &&
          prim.indices.size % 3 == 0 &&
          prim.indices.all { it >= 0 && it < prim.vertexCount }
      if (!validAttributes || !prim.bounds.isValid) {
        throw IllegalStateException("Generated invalid geometry for $baseName (v=${prim.vertexCount}, i=${prim.indices.size})")
      }
      val yOffset = when (kind) {
        PrimitiveKind.PLANE -> 0.01f
        PrimitiveKind.TORUS -> 0.25f
        else -> 0.6f
      }
      val meshCount = current.objects.count { it.type == ObjectType.MESH }
      val xOffset = if (meshCount > 0) ((meshCount % 5) - 2) * 0.9f else 0f

      pushUndoSnapshot(current)
      val obj = SceneObject(
        id = "obj_${UUID.randomUUID().toString().take(8)}",
        name = name,
        type = ObjectType.MESH,
        transform = Transform(position = Vec3(xOffset, yOffset, 0f)),
        primitives = listOf(prim),
        primitiveKind = kind,
        materialId = mat.id,
      )
      _uiState.update {
        it.copy(
          sceneData = current.copy(objects = current.objects + obj, materials = current.materials + (mat.id to mat)),
          selectedObjectId = obj.id,
          selectedObjectIds = setOf(obj.id),
          activeMaterialId = mat.id,
          showAddMeshSheet = false,
        )
      }
      showStatus("Added $name")
    } catch (t: Throwable) {
      com.example.engine.diagnostics.CrashLogger.recordNonFatal("StudioViewModel.addPrimitive($kind)", t)
      _uiState.update { it.copy(showAddMeshSheet = false, errorDialogMessage = "Could not add $baseName: ${t.message ?: "unexpected error"}") }
    }
  }

  fun duplicateObject(objectId: String? = _uiState.value.selectedObjectId) {
    val targetId = objectId ?: return
    val current = _uiState.value.sceneData
    val rootObj = current.findObject(targetId) ?: return
    pushUndoSnapshot(current)

    val subtree = current.subtreeIds(targetId)
    val idMap = subtree.associateWith { "obj_${UUID.randomUUID().toString().take(8)}" }
    val newObjects = current.objects
      .filter { it.id in subtree }
      .map { obj ->
        val isRoot = obj.id == targetId
        val newParent = if (isRoot) obj.parentId else idMap[obj.parentId]
        val newPos = if (isRoot) obj.transform.position + Vec3(0.8f, 0f, 0.4f) else obj.transform.position
        obj.copy(
          id = idMap.getValue(obj.id),
          name = if (isRoot) "${obj.name} Copy" else obj.name,
          parentId = newParent,
          transform = obj.transform.copy(position = newPos),
          primitives = obj.primitives.map { it.copy(id = "prim_${UUID.randomUUID().toString().take(8)}") },
        )
      }

    val newRootId = idMap.getValue(targetId)
    _uiState.update {
      it.copy(
        sceneData = current.copy(objects = current.objects + newObjects),
        selectedObjectId = newRootId,
        selectedObjectIds = setOf(newRootId),
      )
    }
    showStatus("Duplicated ${rootObj.name}")
  }

  fun deleteObject(objectId: String? = _uiState.value.selectedObjectId) {
    val current = _uiState.value.sceneData
    val seeds = if (objectId != null) setOf(objectId) else _uiState.value.selectedObjectIds
    if (seeds.isEmpty()) return
    pushUndoSnapshot(current)

    val removeIds = mutableSetOf<String>()
    for (seed in seeds) removeIds.addAll(current.subtreeIds(seed))

    val remaining = current.objects.filterNot { it.id in removeIds }
    val remainingAnims = current.animations.mapNotNull { clip ->
      val tracks = clip.tracks.filterNot { it.targetObjectId in removeIds }
      if (tracks.isEmpty()) null else clip.copy(tracks = tracks)
    }
    val nextScene = current.copy(objects = remaining, animations = remainingAnims)
    val nextSel = remaining.firstOrNull { it.type == ObjectType.MESH || it.type == ObjectType.IMPORTED_ROOT }?.id

    _uiState.update {
      it.copy(
        sceneData = nextScene,
        selectedObjectId = nextSel,
        selectedObjectIds = setOfNotNull(nextSel),
        activeClipId = remainingAnims.firstOrNull()?.id,
      )
    }
    showStatus("Deleted ${seeds.size} object(s)")
  }

  fun resetDefaultScene() {
    stopAndResetPlayback()
    pushUndoSnapshot(_uiState.value.sceneData)
    val defaultScene = PrimitiveGeometry.createDefaultScene()
    _uiState.update {
      it.copy(
        projectName = "Untitled Scene",
        sceneData = defaultScene,
        selectedObjectId = "obj_default_cube",
        selectedObjectIds = setOf("obj_default_cube"),
        activeMaterialId = "mat_default_cube",
        selectionMode = SelectionMode.OBJECT,
        selectedVertices = emptySet(),
        selectedEdges = emptySet(),
        selectedFaces = emptySet(),
        activeClipId = null,
        currentFrame = 0f,
        startFrame = 0,
        endFrame = 120,
        showSettingsSheet = false,
      )
    }
    resetCamera()
    showStatus("Scene reset")
  }

  // Universal 3D Import (GLB, GLTF, OBJ, STL, PLY, OFF, DAE, 3MF, X3D, USDA, ASCII FBX, VOX, ASCII DXF)
  fun importModel(context: Context, uri: Uri, safDirectoryTreeUri: Uri? = _uiState.value.universalImportTreeUri) {
    if (_uiState.value.isImporting || importJob?.isActive == true) {
      showStatus("A model import is already in progress")
      return
    }
    val appCtx = context.applicationContext
    val displayName = try {
      GltfLoader.queryDisplayName(appCtx, uri)
    } catch (_: Exception) {
      "model"
    }
    importCancelled.set(false)
    _uiState.update {
      it.copy(
        isImporting = true,
        importFileName = displayName,
        importProgress = GltfImportProgress(
          stage = com.example.engine.gltf.GltfImportStage.READING,
          detail = displayName,
        ),
        universalImportProgress = UniversalImportProgress(
          stage = UniversalImportStage.READING,
          detail = displayName,
        ),
        lastImportError = null,
        lastImportWarnings = emptyList(),
        errorDialogMessage = null,
      )
    }
    importJob = viewModelScope.launch {
      try {
        val result = withContext(Dispatchers.IO) {
          Universal3DImporter.importFromUri(
            context = appCtx,
            uri = uri,
            safDirectoryTreeUri = safDirectoryTreeUri,
            isCancelled = { importCancelled.get() || !isActive },
            onProgress = { progress ->
              if (!importCancelled.get()) {
                val legacyStage = when (progress.stage) {
                  UniversalImportStage.READING -> com.example.engine.gltf.GltfImportStage.READING
                  UniversalImportStage.DETECTING,
                  UniversalImportStage.VALIDATING -> com.example.engine.gltf.GltfImportStage.VALIDATING
                  UniversalImportStage.PARSING -> com.example.engine.gltf.GltfImportStage.PARSING_GEOMETRY
                  UniversalImportStage.CONVERTING -> com.example.engine.gltf.GltfImportStage.LOADING_MATERIALS
                  UniversalImportStage.LOADING_TEXTURES -> com.example.engine.gltf.GltfImportStage.LOADING_TEXTURES
                  UniversalImportStage.BUILDING_SCENE -> com.example.engine.gltf.GltfImportStage.BUILDING_SCENE
                  UniversalImportStage.COMPLETED -> com.example.engine.gltf.GltfImportStage.COMPLETED
                }
                _uiState.update { cur ->
                  if (cur.isImporting) {
                    cur.copy(
                      universalImportProgress = progress,
                      importProgress = GltfImportProgress(
                        stage = legacyStage,
                        detail = if (progress.detectedFormat != null) {
                          "${progress.detectedFormat.primaryExtension.uppercase()} • ${progress.detail}"
                        } else {
                          progress.detail
                        },
                        bytesRead = progress.bytesRead,
                        totalBytes = progress.totalBytes,
                        completedUnits = progress.completedUnits,
                        totalUnits = progress.totalUnits,
                      ),
                    )
                  } else {
                    cur
                  }
                }
              }
            },
          )
        }
        if (importCancelled.get() || !isActive) {
          if (result is UniversalImportResult.Success) {
            result.textures.values.forEach { tex ->
              try {
                if (!tex.bitmap.isRecycled) tex.bitmap.recycle()
              } catch (e: Exception) {
                android.util.Log.w("StudioViewModel", "Failed recycling cancelled import texture", e)
              }
            }
          }
          showStatus("Model import cancelled")
          return@launch
        }
        when (result) {
          is UniversalImportResult.Error -> {
            _uiState.update {
              it.copy(
                errorDialogMessage = result.message,
                lastImportError = result.message,
                lastImportWarnings = result.warnings,
                lastDetectedFormat = result.detectedFormat?.let { fmt ->
                  FormatDetectionResult(
                    format = fmt,
                    confidence = "error",
                    detail = result.message,
                    isSupportedForImport = fmt.canImport,
                  )
                },
              )
            }
          }
          is UniversalImportResult.Success -> {
            val cur = _uiState.value.sceneData
            val nextScene = cur.copy(
              objects = cur.objects + result.objects,
              materials = cur.materials + result.materials,
              textures = cur.textures + result.textures,
              animations = cur.animations + result.animations,
              skins = cur.skins + result.skins,
            )
            pushUndoSnapshot(cur)
            val firstClip = result.animations.firstOrNull()
            val nextEnd = if (firstClip != null) {
              max(30, (firstClip.durationSec * _uiState.value.timelineFps).roundToInt())
            } else {
              _uiState.value.endFrame
            }
            val summary = result.toSummary()
            _uiState.update {
              it.copy(
                sceneData = nextScene,
                selectedObjectId = result.rootObjectId,
                selectedObjectIds = setOf(result.rootObjectId),
                activeMaterialId = result.materials.keys.firstOrNull() ?: it.activeMaterialId,
                isInspectorOpen = true,
                inspectorTab = if (result.animations.isNotEmpty() || result.skins.isNotEmpty()) {
                  InspectorTab.ANIMATION
                } else {
                  InspectorTab.OUTLINER
                },
                activeClipId = firstClip?.id ?: it.activeClipId,
                startFrame = 0,
                endFrame = nextEnd,
                isTimelineOpen = if (firstClip != null) true else it.isTimelineOpen,
                lastImportSummary = summary,
                lastImportWarnings = result.warnings,
                lastImportError = null,
                lastDetectedFormat = FormatDetectionResult(
                  format = result.detectedFormat,
                  confidence = "verified",
                  detail = result.detectionDetail,
                  isSupportedForImport = true,
                ),
              )
            }
            if (_uiState.value.settings.autoFrameImports && result.worldBounds.isValid) {
              frameBounds(result.worldBounds)
            }
            val msg = buildString {
              append("Imported ${result.fileName} [${result.detectedFormat.primaryExtension.uppercase()}] (${result.triangleCount} tris")
              if (result.textures.isNotEmpty()) append(", ${result.textures.size} tex")
              if (result.skins.isNotEmpty()) append(", rigged")
              if (result.animations.isNotEmpty()) append(", ${result.animations.size} anim")
              append(")")
              if (result.warnings.isNotEmpty()) append(" • ${result.warnings.size} warning(s)")
            }
            showStatus(msg)
          }
        }
      } catch (_: CancellationException) {
        showStatus("Model import cancelled")
      } catch (_: OutOfMemoryError) {
        System.gc()
        val msg = "Not enough memory to import \"$displayName\". Try a smaller model or lower-resolution textures."
        _uiState.update { it.copy(errorDialogMessage = msg, lastImportError = msg) }
      } catch (t: Throwable) {
        val msg = "Could not import \"$displayName\": ${t.message ?: t.javaClass.simpleName}"
        _uiState.update { it.copy(errorDialogMessage = msg, lastImportError = msg) }
      } finally {
        importJob = null
        _uiState.update {
          it.copy(
            isImporting = false,
            importFileName = null,
            importProgress = null,
            universalImportProgress = null,
          )
        }
      }
    }
  }

  fun cancelModelImport() {
    if (!_uiState.value.isImporting && importJob?.isActive != true) return
    importCancelled.set(true)
    importJob?.cancel()
  }

  fun openImportExportSheet() {
    _uiState.update { it.copy(showImportExportSheet = true) }
  }

  fun closeImportExportSheet() {
    _uiState.update { it.copy(showImportExportSheet = false) }
  }

  fun setImportDependencyFolder(treeUri: Uri?) {
    _uiState.update { it.copy(universalImportTreeUri = treeUri) }
    if (treeUri != null) {
      showStatus("Linked folder for external .bin / .mtl / texture dependencies")
    }
  }

  fun setPendingExportFormat(format: ModelFormat) {
    _uiState.update {
      it.copy(
        pendingExportFormat = format,
        lastExportMessage = null,
        lastExportError = null,
        lastExportWarnings = emptyList(),
      )
    }
  }

  fun updatePendingExportOptions(options: ExportOptions) {
    _uiState.update { it.copy(pendingExportOptions = options) }
  }

  fun startUniversalExport(
    context: Context,
    uri: Uri,
    format: ModelFormat = _uiState.value.pendingExportFormat,
    options: ExportOptions = _uiState.value.pendingExportOptions,
  ) {
    if (_uiState.value.isUniversalExporting || universalExportJob?.isActive == true) {
      showStatus("A 3D export is already running")
      return
    }
    val appCtx = context.applicationContext
    val sceneSnapshot = _uiState.value.sceneData
    val baseName = _uiState.value.projectName.ifBlank { "polyforge_scene" }
    val resolvedOptions = options.copy(selectedObjectId = _uiState.value.selectedObjectId)
    universalExportCancelled.set(false)
    _uiState.update {
      it.copy(
        isUniversalExporting = true,
        universalExportProgress = UniversalExportProgress(
          stage = com.example.engine.universal.UniversalExportStage.PREPARING,
          detail = "Preparing ${format.displayName}...",
          format = format,
        ),
        lastExportMessage = null,
        lastExportError = null,
        lastExportWarnings = emptyList(),
      )
    }
    universalExportJob = viewModelScope.launch {
      try {
        val result = withContext(Dispatchers.IO) {
          Universal3DExporter.exportToUri(
            context = appCtx,
            uri = uri,
            scene = sceneSnapshot,
            baseName = baseName,
            format = format,
            options = resolvedOptions,
            onProgress = { progress ->
              if (!universalExportCancelled.get()) {
                _uiState.update { cur ->
                  if (cur.isUniversalExporting) cur.copy(universalExportProgress = progress) else cur
                }
              }
            },
          )
        }
        if (universalExportCancelled.get() || !isActive) {
          showStatus("3D export cancelled")
          return@launch
        }
        when (result) {
          is UniversalExportResult.Success -> {
            val kb = (result.bytes.size / 1024.0)
            val sizeLabel = if (kb >= 1024.0) String.format("%.2f MB", kb / 1024.0) else String.format("%.0f KB", kb.coerceAtLeast(1.0))
            val msg = "Exported ${result.fileName} ($sizeLabel, ${result.triangleCount} tris, ${result.objectCount} obj)"
            _uiState.update {
              it.copy(
                lastExportMessage = msg,
                lastExportError = null,
                lastExportWarnings = result.warnings,
              )
            }
            showStatus(msg)
          }
          is UniversalExportResult.Error -> {
            _uiState.update {
              it.copy(
                lastExportError = result.message,
                lastExportMessage = null,
              )
            }
            showStatus(result.message)
          }
        }
      } catch (_: CancellationException) {
        showStatus("3D export cancelled")
      } catch (t: Throwable) {
        val msg = "Export failed: ${t.message ?: t.javaClass.simpleName}"
        _uiState.update { it.copy(lastExportError = msg) }
      } finally {
        universalExportJob = null
        _uiState.update {
          it.copy(
            isUniversalExporting = false,
            universalExportProgress = null,
          )
        }
      }
    }
  }

  fun cancelUniversalExport() {
    universalExportCancelled.set(true)
    universalExportJob?.cancel()
  }

  // STEP 6: Character Animation, Keyframes, FPS, Speed, Start/End Frame
  fun setActiveClip(clipId: String) {
    val clip = _uiState.value.sceneData.animations.firstOrNull { it.id == clipId } ?: return
    val endF = max(24, (clip.durationSec * _uiState.value.timelineFps).roundToInt())
    _uiState.update { it.copy(activeClipId = clipId, startFrame = 0, endFrame = endF, currentFrame = 0f) }
    evaluateAnimationAtFrame(0f)
  }

  fun setTimelineFps(fps: Int) {
    val clamped = fps.coerceIn(6, 120)
    _uiState.update { it.copy(timelineFps = clamped) }
  }

  fun setPlaybackSpeed(speed: Float) {
    _uiState.update { it.copy(playbackSpeed = speed.coerceIn(0.1f, 4.0f)) }
  }

  fun setFrameRange(start: Int, end: Int) {
    val s = start.coerceAtLeast(0)
    val e = end.coerceAtLeast(s + 1)
    _uiState.update {
      it.copy(startFrame = s, endFrame = e, currentFrame = it.currentFrame.coerceIn(s.toFloat(), e.toFloat()))
    }
  }

  fun addOrUpdateKeyframe() {
    val state = _uiState.value
    val obj = state.selectedObject ?: run {
      showStatus("Select an object or bone to keyframe")
      return
    }
    val cur = state.sceneData
    pushUndoSnapshot(cur)
    val timeSec = (state.currentFrame / state.timelineFps.coerceAtLeast(1)).coerceAtLeast(0f)

    // Use active user clip or create one automatically
    val existingClip = state.activeClip?.takeIf { it.isUserClip }
      ?: cur.animations.firstOrNull { it.isUserClip }
    val clipId = existingClip?.id ?: "clip_user_${UUID.randomUUID().toString().take(8)}"
    val existingTracks = existingClip?.tracks?.toMutableList() ?: mutableListOf()

    fun upsertTrack(path: AnimationPath, newVals: FloatArray) {
      val idx = existingTracks.indexOfFirst { it.targetObjectId == obj.id && it.path == path }
      if (idx < 0) {
        existingTracks.add(
          AnimationTrack(
            targetObjectId = obj.id,
            path = path,
            interpolation = AnimationInterpolation.LINEAR,
            times = floatArrayOf(timeSec),
            values = newVals,
          )
        )
      } else {
        val tr = existingTracks[idx]
        val comp = newVals.size
        val pairs = tr.times.indices.map { i ->
          tr.times[i] to tr.values.copyOfRange(i * comp, (i + 1) * comp)
        }.toMutableList()
        val match = pairs.indexOfFirst { abs(it.first - timeSec) < 0.02f }
        if (match >= 0) pairs[match] = timeSec to newVals else pairs.add(timeSec to newVals)
        pairs.sortBy { it.first }
        val nextTimes = FloatArray(pairs.size) { pairs[it].first }
        val nextVals = FloatArray(pairs.size * comp)
        pairs.forEachIndexed { i, (_, v) -> v.copyInto(nextVals, i * comp) }
        existingTracks[idx] = tr.copy(times = nextTimes, values = nextVals)
      }
    }

    val p = obj.transform.position
    val q = Quat.fromEulerDeg(obj.transform.rotationDeg)
    val sc = obj.transform.scale
    upsertTrack(AnimationPath.TRANSLATION, floatArrayOf(p.x, p.y, p.z))
    upsertTrack(AnimationPath.ROTATION, floatArrayOf(q.x, q.y, q.z, q.w))
    upsertTrack(AnimationPath.SCALE, floatArrayOf(sc.x, sc.y, sc.z))

    val duration = max(state.endFrame.toFloat() / state.timelineFps, existingTracks.maxOfOrNull { it.times.lastOrNull() ?: 0f } ?: 1f)
    val nextClip = AnimationClip(
      id = clipId,
      name = existingClip?.name ?: "Studio Animation",
      durationSec = max(duration, 0.1f),
      tracks = existingTracks,
      isUserClip = true,
    )
    val nextAnims = if (existingClip != null) {
      cur.animations.map { if (it.id == clipId) nextClip else it }
    } else {
      cur.animations + nextClip
    }
    _uiState.update {
      it.copy(
        sceneData = cur.copy(animations = nextAnims),
        activeClipId = clipId,
        isTimelineOpen = true,
      )
    }
    showStatus("Keyframe saved at F${state.currentFrame.roundToInt()} (${obj.name})")
  }

  fun deleteKeyframeAtCurrentFrame() {
    val state = _uiState.value
    val obj = state.selectedObject ?: return
    val clip = state.activeClip ?: return
    val cur = state.sceneData
    val timeSec = state.currentFrame / state.timelineFps.coerceAtLeast(1)
    var removedCount = 0

    val updatedTracks = clip.tracks.mapNotNull { tr ->
      if (tr.targetObjectId != obj.id) return@mapNotNull tr
      val comp = if (tr.path == AnimationPath.ROTATION) 4 else 3
      val kept = tr.times.indices.filter { i ->
        val keep = abs(tr.times[i] - timeSec) >= 0.08f
        if (!keep) removedCount++
        keep
      }
      if (kept.isEmpty()) null else {
        val nt = FloatArray(kept.size) { tr.times[kept[it]] }
        val nv = FloatArray(kept.size * comp)
        kept.forEachIndexed { idx, oldI ->
          tr.values.copyInto(nv, idx * comp, oldI * comp, (oldI + 1) * comp)
        }
        tr.copy(times = nt, values = nv)
      }
    }

    if (removedCount == 0) {
      showStatus("No keyframe at F${state.currentFrame.roundToInt()} for ${obj.name}")
      return
    }
    pushUndoSnapshot(cur)
    val nextAnims = if (updatedTracks.isEmpty()) {
      cur.animations.filterNot { it.id == clip.id }
    } else {
      cur.animations.map { if (it.id == clip.id) clip.copy(tracks = updatedTracks) else it }
    }
    _uiState.update {
      it.copy(sceneData = cur.copy(animations = nextAnims), activeClipId = nextAnims.firstOrNull()?.id)
    }
    showStatus("Deleted keyframe at F${state.currentFrame.roundToInt()}")
  }

  fun togglePlayback() {
    if (_uiState.value.isPlaying) pausePlayback() else startPlayback()
  }

  private fun startPlayback() {
    playbackJob?.cancel()
    _uiState.update { it.copy(isPlaying = true) }
    playbackJob = viewModelScope.launch {
      var lastTime = System.nanoTime()
      while (isActive && _uiState.value.isPlaying) {
        delay(16L)
        val now = System.nanoTime()
        val dt = ((now - lastTime) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.1f)
        lastTime = now
        val s = _uiState.value
        var nextFrame = s.currentFrame + dt * s.timelineFps * s.playbackSpeed
        if (nextFrame >= s.endFrame) {
          if (s.isLooping) {
            val span = (s.endFrame - s.startFrame).coerceAtLeast(1)
            nextFrame = s.startFrame + ((nextFrame - s.startFrame) % span)
          } else {
            nextFrame = s.endFrame.toFloat()
            _uiState.update { it.copy(currentFrame = nextFrame, isPlaying = false) }
            evaluateAnimationAtFrame(nextFrame)
            break
          }
        }
        _uiState.update { it.copy(currentFrame = nextFrame) }
        evaluateAnimationAtFrame(nextFrame)
      }
    }
  }

  private fun pausePlayback() {
    playbackJob?.cancel()
    playbackJob = null
    _uiState.update { it.copy(isPlaying = false) }
  }

  fun stopAndResetPlayback() {
    pausePlayback()
    scrubFrame(_uiState.value.startFrame.toFloat())
  }

  fun scrubFrame(frame: Float) {
    val s = _uiState.value
    val clamped = frame.coerceIn(s.startFrame.toFloat(), s.endFrame.toFloat())
    val activeShot = com.example.engine.camera.AdvancedCameraEngine.resolveActiveShot(s.cameraShots, clamped.toInt())
    val nextSettings = if (activeShot != null && activeShot.cameraId.isNotBlank() && s.sceneData.findObject(activeShot.cameraId) != null) {
      s.settings.copy(activeCameraId = activeShot.cameraId)
    } else s.settings
    _uiState.update {
      it.copy(
        currentFrame = clamped,
        settings = nextSettings,
        cameraAspectRatio = activeShot?.aspectRatio ?: it.cameraAspectRatio,
      )
    }
    evaluateAnimationAtFrame(clamped)
  }

  fun jumpToStart() { pausePlayback(); scrubFrame(_uiState.value.startFrame.toFloat()) }
  fun jumpToEnd() { pausePlayback(); scrubFrame(_uiState.value.endFrame.toFloat()) }
  fun toggleLoop() = _uiState.update { it.copy(isLooping = !it.isLooping) }

  private fun evaluateAnimationAtFrame(frame: Float) {
    val state = _uiState.value
    val clip = state.activeClip ?: return
    val nextScene = SceneEvaluator.evaluateAtFrame(state.sceneData, clip, frame, state.timelineFps)
    _uiState.update { it.copy(sceneData = nextScene) }
  }

  // STEP 7: Professional Camera & Cinematic Lighting Management
  fun addCamera() {
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    val count = cur.cameras().size + 1
    val id = "cam_${UUID.randomUUID().toString().take(8)}"
    val camObj = SceneObject(
      id = id,
      name = "Camera $count",
      type = ObjectType.CAMERA,
      transform = Transform(position = Vec3(-3.2f, 2.2f, 4.4f), rotationDeg = Vec3(-20f, -34f, 0f)),
      cameraSettings = CameraSettings(
        projection = CameraProjectionType.PERSPECTIVE,
        focalLengthMm = 50f,
        fovDeg = CameraSettings.fovFromFocalLength(50f),
        focusDistance = 5.4f,
      ),
    )
    _uiState.update {
      it.copy(
        sceneData = cur.copy(objects = cur.objects + camObj),
        selectedObjectId = id,
        selectedObjectIds = setOf(id),
        settings = it.settings.copy(activeCameraId = id),
        inspectorTab = InspectorTab.CAMERA_LIGHT,
        isInspectorOpen = true,
      )
    }
    showStatus("Added ${camObj.name}")
  }

  fun switchCamera(cameraId: String, enterPreview: Boolean = true) {
    val cam = _uiState.value.sceneData.findObject(cameraId) ?: return
    _uiState.update {
      it.copy(
        selectedObjectId = cameraId,
        selectedObjectIds = setOf(cameraId),
        settings = it.settings.copy(activeCameraId = cameraId, useSceneCamera = enterPreview),
      )
    }
    showStatus("Active camera: ${cam.name}")
  }

  fun toggleUseSceneCamera(enabled: Boolean) {
    _uiState.update { it.copy(settings = it.settings.copy(useSceneCamera = enabled)) }
    showStatus(if (enabled) "Viewing through scene camera" else "Free orbit camera")
  }

  fun updateCameraSettings(cameraId: String, settings: CameraSettings) {
    val cur = _uiState.value.sceneData
    val updated = cur.objects.map { if (it.id == cameraId) it.copy(cameraSettings = settings) else it }
    _uiState.update { it.copy(sceneData = cur.copy(objects = updated)) }
  }

  fun addLight(type: LightType) {
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    val count = cur.lights().size + 1
    val id = "light_${UUID.randomUUID().toString().take(8)}"
    val defaultPos = when (type) {
      LightType.POINT -> Vec3(-2.6f, 2.8f, 2.2f)
      LightType.DIRECTIONAL -> Vec3(3.5f, 5.2f, 2.5f)
      LightType.SPOT -> Vec3(0.0f, 4.4f, 3.2f)
      LightType.AREA -> Vec3(-3.0f, 2.4f, 2.0f)
    }
    val defaultRot = when (type) {
      LightType.DIRECTIONAL -> Vec3(-46f, 35f, 0f)
      LightType.SPOT -> Vec3(-48f, 0f, 0f)
      LightType.AREA -> Vec3(-20f, -52f, 0f)
      LightType.POINT -> Vec3.ZERO
    }
    val lightObj = SceneObject(
      id = id,
      name = "${type.label} $count",
      type = ObjectType.LIGHT,
      transform = Transform(position = defaultPos, rotationDeg = defaultRot),
      lightSettings = LightSettings(
        type = type,
        colorRgb = when (type) {
          LightType.POINT -> floatArrayOf(0.75f, 0.88f, 1.0f)
          LightType.SPOT -> floatArrayOf(1.0f, 0.82f, 0.56f)
          LightType.AREA -> floatArrayOf(0.96f, 0.98f, 1.0f)
          LightType.DIRECTIONAL -> floatArrayOf(1.0f, 0.96f, 0.90f)
        },
        intensity = if (type == LightType.DIRECTIONAL) 1.5f else 2.0f,
        castShadows = cur.lights().isEmpty(),
      ),
    )
    _uiState.update {
      it.copy(
        sceneData = cur.copy(objects = cur.objects + lightObj),
        selectedObjectId = id,
        selectedObjectIds = setOf(id),
        inspectorTab = InspectorTab.CAMERA_LIGHT,
        isInspectorOpen = true,
      )
    }
    showStatus("Added ${lightObj.name}")
  }

  fun updateLightSettings(lightId: String, settings: LightSettings) {
    val cur = _uiState.value.sceneData
    val updated = cur.objects.map { if (it.id == lightId) it.copy(lightSettings = settings) else it }
    _uiState.update { it.copy(sceneData = cur.copy(objects = updated)) }
  }

  // STEP 8 & 9: Render Engine & Video Export
  fun openRenderExportSheet(context: Context) {
    val caps = DeviceRenderCapabilities.probe(context)
    val s = _uiState.value
    _uiState.update {
      it.copy(
        showRenderExportSheet = true,
        deviceCapabilities = caps,
        exportError = null,
        exportConfig = it.exportConfig.copy(
          startFrame = s.startFrame,
          endFrame = minOf(s.endFrame, s.startFrame + 90),
          fps = if (s.timelineFps in listOf(24, 30, 60)) s.timelineFps else 30,
          useSceneCamera = s.settings.useSceneCamera,
        ),
        renderConfig = it.renderConfig.copy(
          useSceneCamera = s.settings.useSceneCamera,
          enableShadows = s.settings.shadowsEnabled,
          enableAo = s.settings.aoEnabled,
        ),
      )
    }
    loadRenderQueue(context)
  }

  fun closeRenderExportSheet() {
    if (_uiState.value.isRendering || _uiState.value.isExporting) return
    _uiState.update { it.copy(showRenderExportSheet = false) }
  }

  fun updateRenderConfig(config: RenderConfig) {
    _uiState.update { it.copy(renderConfig = config, exportError = null) }
  }

  fun updateExportConfig(config: VideoExportConfig) {
    _uiState.update { it.copy(exportConfig = config, exportError = null) }
  }

  fun setExportAudioTrack(context: Context, uri: Uri) {
    var name = "Audio Track"
    try {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0)?.let { name = it }
      }
    } catch (_: Exception) {
    }
    _uiState.update { it.copy(exportConfig = it.exportConfig.copy(audioTrackUri = uri), exportAudioFileName = name) }
  }

  fun clearExportAudioTrack() {
    _uiState.update { it.copy(exportConfig = it.exportConfig.copy(audioTrackUri = null), exportAudioFileName = null) }
  }

  fun startStillRender() {
    val s = _uiState.value
    if (s.isRendering || s.isExporting) return
    renderCancelled.set(false)
    pausePlayback()
    _uiState.update { it.copy(isRendering = true, exportError = null, renderProgress = RenderProgress(0, s.renderConfig.samples, 0L, null)) }
    renderJob = viewModelScope.launch {
      val result = withContext(Dispatchers.Default) {
        OffscreenRenderEngine.renderStill(
          scene = s.sceneData,
          activeClip = s.activeClip,
          frame = s.currentFrame,
          fps = s.timelineFps,
          baseSettings = s.settings,
          orbitCamera = s.cameraState,
          config = s.renderConfig,
          isCancelled = { renderCancelled.get() },
          onProgress = { prog ->
            _uiState.update { it.copy(renderProgress = prog) }
          },
        )
      }
      result.fold(
        onSuccess = { rawBmp ->
          val finalBmp = if (s.denoiseStrength > 0.01f) {
            withContext(Dispatchers.Default) {
              com.example.engine.render.RenderQueueEngine.denoiseBitmap(rawBmp, s.denoiseStrength)
            }
          } else rawBmp
          _uiState.update { it.copy(isRendering = false, renderedBitmap = finalBmp, renderProgress = null) }
          showStatus("Render complete (${finalBmp.width}×${finalBmp.height})")
        },
        onFailure = { err ->
          val msg = if (err is CancellationException) "Render cancelled" else (err.message ?: "Render failed")
          _uiState.update { it.copy(isRendering = false, renderProgress = null, exportError = if (err is CancellationException) null else msg) }
          showStatus(msg)
        },
      )
    }
  }

  fun cancelRender() {
    renderCancelled.set(true)
    renderJob?.cancel()
  }

  fun saveRenderedStill(context: Context) {
    val bmp = _uiState.value.renderedBitmap ?: return
    val name = _uiState.value.projectName
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { OffscreenRenderEngine.saveBitmapToGallery(appCtx, bmp, name) }
      res.fold(
        onSuccess = { showStatus(it) },
        onFailure = { _uiState.update { s -> s.copy(exportError = "Save failed: ${it.message}") } },
      )
    }
  }

  fun shareRenderedStill(context: Context) {
    val bmp = _uiState.value.renderedBitmap ?: return
    val name = VideoExportEngine.sanitizeFileName(_uiState.value.projectName)
    viewModelScope.launch {
      val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, "${name}_render_${System.currentTimeMillis()}.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        f
      }
      launchShareIntent(context, file, "image/png", "Share POLYFORGE 3D Render")
    }
  }

  fun startVideoExport(context: Context) {
    val s = _uiState.value
    if (s.isRendering || s.isExporting) return
    exportCancelled.set(false)
    pausePlayback()
    val appCtx = context.applicationContext
    _uiState.update {
      it.copy(
        isExporting = true,
        exportError = null,
        exportResult = null,
        exportProgress = ExportProgress(0, s.exportConfig.frameCount, "Preparing offscreen renderer…"),
      )
    }
    exportJob = viewModelScope.launch {
      val res = withContext(Dispatchers.Default) {
        VideoExportEngine.export(
          context = appCtx,
          scene = s.sceneData,
          activeClip = s.activeClip,
          timelineFps = s.timelineFps,
          projectName = s.projectName,
          baseSettings = s.settings,
          orbitCamera = s.cameraState,
          config = s.exportConfig,
          isCancelled = { exportCancelled.get() },
          onProgress = { prog ->
            _uiState.update { it.copy(exportProgress = prog) }
          },
        )
      }
      res.fold(
        onSuccess = { out ->
          _uiState.update { it.copy(isExporting = false, exportProgress = null, exportResult = out) }
          showStatus("Exported ${out.format.label} (${out.frameCount}f)")
        },
        onFailure = { err ->
          val msg = if (err is CancellationException) "Export cancelled" else (err.message ?: "Export failed")
          _uiState.update { it.copy(isExporting = false, exportProgress = null, exportError = if (err is CancellationException) null else msg) }
          showStatus(msg)
        },
      )
    }
  }

  fun cancelExport() {
    exportCancelled.set(true)
    exportJob?.cancel()
  }

  fun saveExportToStorage(context: Context) {
    val res = _uiState.value.exportResult ?: return
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val saved = withContext(Dispatchers.IO) { VideoExportEngine.saveExportToDeviceStorage(appCtx, res) }
      saved.fold(
        onSuccess = { showStatus(it) },
        onFailure = { _uiState.update { s -> s.copy(exportError = "Save failed: ${it.message}") } },
      )
    }
  }

  fun shareExport(context: Context) {
    val res = _uiState.value.exportResult ?: return
    launchShareIntent(context, res.file, res.mimeType, "Share POLYFORGE 3D Export")
  }

  private fun launchShareIntent(context: Context, file: File, mimeType: String, title: String) {
    try {
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      context.startActivity(Intent.createChooser(intent, title))
    } catch (t: Throwable) {
      _uiState.update { it.copy(exportError = "Share failed: ${t.message}") }
    }
  }

  private fun sampleVec3(track: AnimationTrack, timeSec: Float): Vec3? {
    val times = track.times; val vals = track.values
    if (times.isEmpty()) return null
    val stride = if (track.interpolation == AnimationInterpolation.CUBICSPLINE) 9 else 3
    val offset = if (track.interpolation == AnimationInterpolation.CUBICSPLINE) 3 else 0
    if (times.size == 1 || timeSec <= times.first()) {
      return if (vals.size >= offset + 3) Vec3(vals[offset], vals[offset + 1], vals[offset + 2]) else null
    }
    if (timeSec >= times.last()) {
      val base = times.lastIndex * stride + offset
      return if (base + 2 < vals.size) Vec3(vals[base], vals[base + 1], vals[base + 2]) else null
    }
    val i = findSegment(times, timeSec)
    val t0 = times[i]; val t1 = times[i + 1]
    val alpha = if (track.interpolation == AnimationInterpolation.STEP || t1 - t0 < 1e-6f) 0f else (timeSec - t0) / (t1 - t0)
    val b0 = i * stride + offset; val b1 = (i + 1) * stride + offset
    if (b1 + 2 >= vals.size) return null
    return Vec3.lerp(Vec3(vals[b0], vals[b0 + 1], vals[b0 + 2]), Vec3(vals[b1], vals[b1 + 1], vals[b1 + 2]), alpha)
  }

  private fun sampleQuat(track: AnimationTrack, timeSec: Float): Quat? {
    val times = track.times; val vals = track.values
    if (times.isEmpty()) return null
    val stride = if (track.interpolation == AnimationInterpolation.CUBICSPLINE) 12 else 4
    val offset = if (track.interpolation == AnimationInterpolation.CUBICSPLINE) 4 else 0
    if (times.size == 1 || timeSec <= times.first()) {
      return if (vals.size >= offset + 4) Quat(vals[offset], vals[offset + 1], vals[offset + 2], vals[offset + 3]).normalized() else null
    }
    if (timeSec >= times.last()) {
      val base = times.lastIndex * stride + offset
      return if (base + 3 < vals.size) Quat(vals[base], vals[base + 1], vals[base + 2], vals[base + 3]).normalized() else null
    }
    val i = findSegment(times, timeSec)
    val t0 = times[i]; val t1 = times[i + 1]
    val alpha = if (track.interpolation == AnimationInterpolation.STEP || t1 - t0 < 1e-6f) 0f else (timeSec - t0) / (t1 - t0)
    val b0 = i * stride + offset; val b1 = (i + 1) * stride + offset
    if (b1 + 3 >= vals.size) return null
    val q0 = Quat(vals[b0], vals[b0 + 1], vals[b0 + 2], vals[b0 + 3]).normalized()
    val q1 = Quat(vals[b1], vals[b1 + 1], vals[b1 + 2], vals[b1 + 3]).normalized()
    return Quat.slerp(q0, q1, alpha)
  }

  private fun findSegment(times: FloatArray, t: Float): Int {
    var lo = 0; var hi = times.size - 2
    while (lo <= hi) {
      val mid = (lo + hi) ushr 1
      if (t < times[mid]) hi = mid - 1
      else if (t >= times[mid + 1]) lo = mid + 1
      else return mid
    }
    return lo.coerceIn(0, times.size - 2)
  }

  fun showStatus(message: String) {
    statusJob?.cancel()
    _uiState.update { it.copy(statusBanner = message) }
    statusJob = viewModelScope.launch {
      delay(3200L)
      _uiState.update { it.copy(statusBanner = null) }
    }
  }

  // =========================================================================
  // STEP 11 — ADVANCED 3D SCULPTING
  // =========================================================================

  fun updateSculptSettings(transform: (SculptSettings) -> SculptSettings) {
    _uiState.update {
      val next = transform(it.sculptSettings)
      it.copy(
        sculptSettings = next,
        rigSettings = if (next.enabled) it.rigSettings.copy(weightPaintMode = false) else it.rigSettings,
      )
    }
  }

  fun beginSculptStroke() {
    gestureStartSnapshot = _uiState.value.sceneData
  }

  fun applySculptStroke(objectId: String, localHit: Vec3, localDelta: Vec3, localNormal: Vec3) {
    val state = _uiState.value
    if (!state.sculptSettings.enabled) return
    val obj = state.sceneData.findObject(objectId) ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    if (state.sculptSettings.brush == com.example.engine.sculpt.SculptBrush.MASK) {
      val prevMask = sculptVertexMasks[objectId]
      val nextMask = SculptEngine.applyMaskStroke(prim, prevMask, localHit, state.sculptSettings)
      sculptVertexMasks[objectId] = nextMask
      val masked = nextMask.count { it > 0.05f }
      _uiState.update { it.copy(sculptMaskedCount = masked) }
      return
    }
    val mask = sculptVertexMasks[objectId]
    val sculpted = SculptEngine.applyStroke(prim, localHit, localDelta, localNormal, state.sculptSettings, mask)
    if (sculpted === prim) return
    _uiState.update { s ->
      val objs = s.sceneData.objects.map { o ->
        if (o.id == objectId) o.copy(primitives = listOf(sculpted) + o.primitives.drop(1)) else o
      }
      s.copy(sceneData = s.sceneData.copy(objects = objs))
    }
  }

  fun endSculptStroke() {
    val snap = gestureStartSnapshot ?: return
    gestureStartSnapshot = null
    if (snap != _uiState.value.sceneData) {
      pushUndoSnapshot(snap)
    }
  }

  fun subdivideSelectedForSculpt() {
    val state = _uiState.value
    val obj = state.selectedObject ?: return
    if (obj.type != ObjectType.MESH) return
    val prim = obj.primitives.firstOrNull() ?: return
    pushUndoSnapshot(state.sceneData)
    val sub = SculptEngine.subdivideUniform(prim)
    if (sub === prim) {
      showStatus("Mesh reached mobile vertex cap")
      return
    }
    _uiState.update { s ->
      val objs = s.sceneData.objects.map { o ->
        if (o.id == obj.id) o.copy(primitives = listOf(sub) + o.primitives.drop(1)) else o
      }
      s.copy(sceneData = s.sceneData.copy(objects = objs))
    }
    showStatus("Subdivided: ${sub.vertexCount} verts • ${sub.triangleCount} tris")
  }

  // =========================================================================
  // STEP 12 — ADVANCED CHARACTER RIGGING
  // =========================================================================

  fun createHumanArmature() {
    val state = _uiState.value
    pushUndoSnapshot(state.sceneData)
    val (bones, skin) = RiggingEngine.createHumanArmature("HumanArmature")
    rigPoseRestSnapshot = bones.associate { it.id to it.transform }
    _uiState.update { s ->
      s.copy(
        sceneData = s.sceneData.copy(
          objects = s.sceneData.objects + bones,
          skins = s.sceneData.skins + (skin.id to skin),
        ),
        selectedObjectId = bones.firstOrNull()?.id,
        selectedObjectIds = setOfNotNull(bones.firstOrNull()?.id),
        rigSettings = s.rigSettings.copy(paintBoneId = bones.firstOrNull()?.id),
      )
    }
    showStatus("Created human armature (${bones.size} bones)")
  }

  fun bindSelectedMeshToRig() {
    val state = _uiState.value
    val meshObj = state.selectedObject?.takeIf { it.type == ObjectType.MESH }
      ?: state.sceneData.objects.firstOrNull { it.type == ObjectType.MESH }
    val skin = state.sceneData.skins.values.lastOrNull()
    if (meshObj == null || skin == null) {
      showStatus("Create a rig and select a mesh first")
      return
    }
    pushUndoSnapshot(state.sceneData)
    val bound = RiggingEngine.bindMeshToArmature(meshObj, state.sceneData, skin)
    _uiState.update { s ->
      s.copy(sceneData = s.sceneData.copy(objects = s.sceneData.objects.map { if (it.id == meshObj.id) bound else it }))
    }
    showStatus("Bound '${meshObj.name}' to '${skin.name}'")
  }

  fun updateRigSettings(transform: (RigSettings) -> RigSettings) {
    _uiState.update {
      val next = transform(it.rigSettings)
      it.copy(
        rigSettings = next,
        sculptSettings = if (next.weightPaintMode) it.sculptSettings.copy(enabled = false) else it.sculptSettings,
      )
    }
  }

  fun applyWeightPaintStroke(objectId: String, localHit: Vec3) {
    val state = _uiState.value
    val boneId = state.rigSettings.paintBoneId ?: return
    val obj = state.sceneData.findObject(objectId) ?: return
    val skin = obj.skinId?.let { state.sceneData.skins[it] } ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val painted = RiggingEngine.paintBoneWeights(
      prim = prim,
      skin = skin,
      boneObjectId = boneId,
      localHit = localHit,
      radius = state.rigSettings.weightBrushRadius,
      strength = state.rigSettings.weightBrushStrength,
      addMode = state.rigSettings.weightAddMode,
    )
    if (painted === prim) return
    _uiState.update { s ->
      s.copy(
        sceneData = s.sceneData.copy(
          objects = s.sceneData.objects.map { o ->
            if (o.id == objectId) o.copy(primitives = listOf(painted) + o.primitives.drop(1)) else o
          }
        )
      )
    }
  }

  fun solveArmIk(isLeft: Boolean) {
    val state = _uiState.value
    val suffix = if (isLeft) "_L" else "_R"
    val upper = state.sceneData.objects.firstOrNull { it.type == ObjectType.BONE && it.name == "UpperArm$suffix" } ?: return
    val lower = state.sceneData.objects.firstOrNull { it.type == ObjectType.BONE && it.name == "Forearm$suffix" } ?: return
    val hand = state.sceneData.objects.firstOrNull { it.type == ObjectType.BONE && it.name == "Hand$suffix" } ?: return
    pushUndoSnapshot(state.sceneData)
    val rotMap = RiggingEngine.solveTwoBoneIk(state.sceneData, upper.id, lower.id, hand.id, state.rigSettings.ikTargetPos)
    _uiState.update { s ->
      s.copy(
        sceneData = s.sceneData.copy(
          objects = s.sceneData.objects.map { o ->
            rotMap[o.id]?.let { rot -> o.copy(transform = o.transform.copy(rotationDeg = rot)) } ?: o
          }
        )
      )
    }
    showStatus("Solved ${if (isLeft) "Left" else "Right"} Arm IK")
  }

  fun resetRigPose() {
    if (rigPoseRestSnapshot.isEmpty()) return
    pushUndoSnapshot(_uiState.value.sceneData)
    _uiState.update { s ->
      s.copy(
        sceneData = s.sceneData.copy(
          objects = s.sceneData.objects.map { o ->
            rigPoseRestSnapshot[o.id]?.let { o.copy(transform = it) } ?: o
          }
        )
      )
    }
    showStatus("Pose reset to rest")
  }

  fun saveRigToStorage(context: Context) {
    val state = _uiState.value
    val skin = state.sceneData.skins.values.lastOrNull() ?: return
    val json = RiggingEngine.serializeRigToJson(state.sceneData, skin)
    savedRigJson = json
    runCatching {
      File(context.filesDir, "saved_rig.json").writeText(json)
    }
    _uiState.update { it.copy(hasSavedRig = true) }
    showStatus("Saved rig '${skin.name}'")
  }

  fun loadRigFromStorage(context: Context) {
    val json = savedRigJson ?: runCatching { File(context.filesDir, "saved_rig.json").readText() }.getOrNull() ?: return
    val (bones, skin) = RiggingEngine.deserializeRigFromJson(json) ?: return
    pushUndoSnapshot(_uiState.value.sceneData)
    rigPoseRestSnapshot = bones.associate { it.id to it.transform }
    _uiState.update { s ->
      val filtered = s.sceneData.objects.filter { it.id !in bones.map { b -> b.id }.toSet() }
      s.copy(sceneData = s.sceneData.copy(objects = filtered + bones, skins = s.sceneData.skins + (skin.id to skin)))
    }
    showStatus("Loaded rig '${skin.name}'")
  }

  // =========================================================================
  // STEP 13 — PHYSICS SIMULATION
  // =========================================================================

  fun updatePhysicsWorld(transform: (PhysicsWorldSettings) -> PhysicsWorldSettings) {
    _uiState.update { it.copy(physicsWorld = transform(it.physicsWorld)) }
    ensureSimLoopRunning()
  }

  fun updatePhysicsBody(objectId: String, settings: PhysicsBodySettings) {
    _uiState.update { it.copy(physicsBodies = it.physicsBodies + (objectId to settings)) }
  }

  fun togglePhysicsSimulation(running: Boolean) {
    if (running && !_uiState.value.physicsWorld.running) {
      physicsResetSnapshot = _uiState.value.sceneData
      // Auto-assign selected mesh or default cube as dynamic rigid body if none configured yet
      val currentBodies = _uiState.value.physicsBodies
      val nextBodies = if (currentBodies.values.all { it.type == PhysicsBodyType.NONE }) {
        val targetId = _uiState.value.selectedObjectId?.takeIf { _uiState.value.sceneData.findObject(it)?.type == ObjectType.MESH }
          ?: _uiState.value.sceneData.objects.firstOrNull { it.type == ObjectType.MESH }?.id
        if (targetId != null) currentBodies + (targetId to PhysicsBodySettings(type = PhysicsBodyType.RIGID_DYNAMIC)) else currentBodies
      } else currentBodies
      _uiState.update { it.copy(physicsBodies = nextBodies, physicsWorld = it.physicsWorld.copy(running = true)) }
      showStatus("Physics running")
    } else {
      _uiState.update { it.copy(physicsWorld = it.physicsWorld.copy(running = running)) }
      if (!running) showStatus("Physics paused")
    }
    ensureSimLoopRunning()
  }

  fun resetPhysicsSimulation() {
    physicsWorldEngine.reset()
    val snap = physicsResetSnapshot
    _uiState.update { s ->
      s.copy(
        sceneData = snap ?: s.sceneData,
        physicsWorld = s.physicsWorld.copy(running = false),
      )
    }
    physicsResetSnapshot = null
    showStatus("Physics reset")
  }

  fun addClothSheet() {
    val state = _uiState.value
    pushUndoSnapshot(state.sceneData)
    val matId = "mat_cloth_${UUID.randomUUID().toString().take(6)}"
    val clothMat = MaterialData(id = matId, name = "Cloth Fabric", baseColor = floatArrayOf(0.86f, 0.34f, 0.24f, 1f), metallic = 0.0f, roughness = 0.85f, doubleSided = true)
    val clothObj = PhysicsWorld.createClothObject(matId, Vec3(0f, 2.3f, 0f))
    _uiState.update { s ->
      s.copy(
        sceneData = s.sceneData.copy(
          objects = s.sceneData.objects + clothObj,
          materials = s.sceneData.materials + (matId to clothMat),
        ),
        selectedObjectId = clothObj.id,
        selectedObjectIds = setOf(clothObj.id),
        physicsBodies = s.physicsBodies + (clothObj.id to PhysicsBodySettings(type = PhysicsBodyType.CLOTH, mass = 0.8f, stiffness = 0.88f, pinTopEdge = true)),
        physicsWorld = s.physicsWorld.copy(windStrength = s.physicsWorld.windStrength.coerceAtLeast(3.2f)),
      )
    }
    showStatus("Added Cloth Sheet — tap Start Sim")
  }

  // =========================================================================
  // STEP 14 — GPU VFX & FLUID PARTICLES
  // =========================================================================

  fun updateVfxSettings(transform: (VfxSettings) -> VfxSettings) {
    _uiState.update { s ->
      val next = transform(s.vfxSettings)
      if (!next.enabled) vfxSystemEngine.step(next, 0.016f)
      s.copy(vfxSettings = next, vfxBuffer = if (next.enabled) vfxSystemEngine.latestBuffer else null)
    }
    ensureSimLoopRunning()
  }

  fun triggerVfxExplosion() {
    val next = _uiState.value.vfxSettings.copy(enabled = true, playing = true, preset = com.example.engine.vfx.VfxPreset.EXPLOSION)
    vfxSystemEngine.triggerExplosion(next)
    _uiState.update { it.copy(vfxSettings = next, vfxBuffer = vfxSystemEngine.latestBuffer) }
    ensureSimLoopRunning()
    showStatus("Explosion triggered!")
  }

  fun resetVfx() {
    val cur = _uiState.value.vfxSettings
    vfxSystemEngine.reset(cur)
    _uiState.update { it.copy(vfxBuffer = vfxSystemEngine.latestBuffer) }
  }

  private fun ensureSimLoopRunning() {
    val needsLoop = _uiState.value.physicsWorld.running || (_uiState.value.vfxSettings.enabled && _uiState.value.vfxSettings.playing)
    if (!needsLoop) {
      simLoopJob?.cancel()
      simLoopJob = null
      return
    }
    if (simLoopJob?.isActive == true) return
    simLoopJob = viewModelScope.launch {
      var lastNs = System.nanoTime()
      while (isActive) {
        val state = _uiState.value
        if (!state.physicsWorld.running && !(state.vfxSettings.enabled && state.vfxSettings.playing)) break
        val now = System.nanoTime()
        val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0.008f, 0.033f)
        lastNs = now

        val nextScene = if (state.physicsWorld.running) {
          physicsWorldEngine.step(state.sceneData, state.physicsBodies, state.physicsWorld, dt)
        } else state.sceneData

        val nextVfxBuf = if (state.vfxSettings.enabled) {
          vfxSystemEngine.step(state.vfxSettings, dt)
          vfxSystemEngine.latestBuffer
        } else null

        _uiState.update { it.copy(sceneData = nextScene, vfxBuffer = nextVfxBuf) }
        delay(22L)
      }
      simLoopJob = null
    }
  }

  // =========================================================================
  // STEP 15 — VISUAL NODE EDITOR
  // =========================================================================

  fun openNodeEditor() {
    val eval = _uiState.value.activeMaterial?.let { NodeGraphEngine.evaluate(_uiState.value.nodeGraph, it) }
    _uiState.update { it.copy(showNodeEditor = true, nodeEvalResult = eval) }
  }

  fun closeNodeEditor() {
    _uiState.update { it.copy(showNodeEditor = false) }
  }

  fun addNode(type: NodeType) {
    val offset = (_uiState.value.nodeGraph.nodes.size % 6) * 28f
    val node = ShaderNode(type = type, x = 140f + offset, y = 80f + offset)
    updateNodeGraph { it.copy(nodes = it.nodes + node) }
  }

  fun moveNode(nodeId: String, dx: Float, dy: Float) {
    _uiState.update { s ->
      s.copy(
        nodeGraph = s.nodeGraph.copy(
          nodes = s.nodeGraph.nodes.map { n ->
            if (n.id == nodeId) n.copy(x = n.x + dx, y = n.y + dy) else n
          }
        )
      )
    }
  }

  fun deleteNode(nodeId: String) {
    updateNodeGraph { g ->
      g.copy(
        nodes = g.nodes.filter { it.id != nodeId || it.type == NodeType.MATERIAL_OUTPUT },
        connections = g.connections.filter { it.fromNodeId != nodeId && it.toNodeId != nodeId },
      )
    }
  }

  fun duplicateNode(nodeId: String) {
    val orig = _uiState.value.nodeGraph.nodes.firstOrNull { it.id == nodeId } ?: return
    if (orig.type == NodeType.MATERIAL_OUTPUT) return
    val copy = orig.copy(id = "node_${UUID.randomUUID().toString().take(8)}", x = orig.x + 36f, y = orig.y + 36f)
    updateNodeGraph { it.copy(nodes = it.nodes + copy) }
  }

  fun updateNode(nodeId: String, transform: (ShaderNode) -> ShaderNode) {
    updateNodeGraph { g -> g.copy(nodes = g.nodes.map { if (it.id == nodeId) transform(it) else it }) }
  }

  fun connectNodeSockets(fromNodeId: String, fromSocket: String, toNodeId: String, toSocket: String) {
    val (nextGraph, err) = NodeGraphEngine.connectSockets(_uiState.value.nodeGraph, fromNodeId, fromSocket, toNodeId, toSocket)
    if (err != null) {
      _uiState.update { it.copy(nodeEditorError = err) }
      showStatus(err)
      return
    }
    _uiState.update { it.copy(nodeEditorError = null) }
    updateNodeGraph { nextGraph }
  }

  fun disconnectNodeInput(toNodeId: String, toSocket: String) {
    _uiState.update { it.copy(nodeEditorError = null) }
    updateNodeGraph { g -> g.copy(connections = g.connections.filterNot { it.toNodeId == toNodeId && it.toSocket == toSocket }) }
  }

  fun groupSelectedShaderNodes(nodeIds: Set<String>, groupName: String) {
    val (nextGraph, _) = NodeGraphEngine.groupNodes(_uiState.value.nodeGraph, nodeIds, groupName)
    updateNodeGraph { nextGraph }
    showStatus("Grouped ${nodeIds.size} nodes")
  }

  fun ungroupShaderNodes(groupName: String) {
    updateNodeGraph { NodeGraphEngine.ungroupNodes(it, groupName) }
    showStatus("Ungrouped '$groupName'")
  }

  fun assignMaterialToSelectedFaces(materialId: String) {
    val state = _uiState.value
    val obj = state.selectedObject ?: return
    if (obj.type != ObjectType.MESH || state.selectedFaces.isEmpty()) {
      showStatus("Select mesh faces first in Face mode")
      return
    }
    pushUndo()
    val splitPrims = NodeGraphEngine.splitFacesToMaterial(
      primitives = obj.primitives,
      selectedFaces = state.selectedFaces,
      targetMaterialId = materialId,
      primaryMaterialId = obj.materialId,
    )
    val nextScene = state.sceneData.copy(
      objects = state.sceneData.objects.map { if (it.id == obj.id) it.copy(primitives = splitPrims) else it }
    )
    _uiState.update { it.copy(sceneData = nextScene, hasUnsavedChanges = true) }
    showStatus("Assigned material to ${state.selectedFaces.size} faces")
  }

  fun updateExtendedPbr(specular: Float?, heightScale: Float?, aoStrength: Float?) {
    val state = _uiState.value
    val mat = state.activeMaterial ?: return
    val updated = mat.copy(
      specular = specular?.coerceIn(0f, 1f) ?: mat.specular,
      heightScale = heightScale?.coerceIn(0f, 1f) ?: mat.heightScale,
      aoStrength = aoStrength?.coerceIn(0f, 1f) ?: mat.aoStrength,
    )
    _uiState.update {
      it.copy(
        sceneData = it.sceneData.copy(materials = it.sceneData.materials + (mat.id to updated)),
        hasUnsavedChanges = true,
      )
    }
  }

  private fun updateNodeGraph(transform: (NodeGraph) -> NodeGraph) {
    val state = _uiState.value
    val nextGraph = transform(state.nodeGraph)
    val activeMat = state.activeMaterial
    val eval = activeMat?.let { NodeGraphEngine.evaluate(nextGraph, it, bakeProceduralBitmaps = true) }

    var nextScene = state.sceneData
    if (activeMat != null && eval != null) {
      var nextTextures = nextScene.textures
      var resolvedTexId = eval.textureId
      var resolvedNormId = eval.normalTextureId
      eval.bakedColorBitmap?.let { bmp ->
        val procId = "tex_proc_col_${activeMat.id}"
        nextTextures = nextTextures + (procId to TextureAsset(id = procId, name = "Procedural Color", bitmap = bmp, version = (nextTextures[procId]?.version ?: 0) + 1))
        resolvedTexId = procId
      }
      eval.bakedNormalBitmap?.let { bmp ->
        val procId = "tex_proc_nrm_${activeMat.id}"
        nextTextures = nextTextures + (procId to TextureAsset(id = procId, name = "Procedural Bump", bitmap = bmp, version = (nextTextures[procId]?.version ?: 0) + 1))
        resolvedNormId = procId
      }
      val updatedMat = activeMat.copy(
        baseColor = eval.baseColor,
        metallic = eval.metallic,
        roughness = eval.roughness,
        emissive = eval.emissive,
        baseColorTextureId = resolvedTexId,
        normalTextureId = resolvedNormId,
        normalScale = eval.normalScale,
        unlit = eval.unlit,
      )
      nextScene = nextScene.copy(
        materials = nextScene.materials + (activeMat.id to updatedMat),
        textures = nextTextures,
      )
    }

    // Apply live Geometry Displace node output to selected mesh safely from base snapshot
    val selObj = state.selectedObject
    if (eval != null && selObj != null && selObj.type == ObjectType.MESH && selObj.primitives.isNotEmpty()) {
      val basePrim = nodeBaseMeshes.getOrPut(selObj.id) { selObj.primitives.first() }
      if (abs(eval.displaceStrength) >= 0.002f) {
        val displaced = NodeGraphEngine.applyGeometryDisplacement(basePrim, eval.displaceStrength, eval.displaceFrequency)
        nextScene = nextScene.copy(
          objects = nextScene.objects.map { o ->
            if (o.id == selObj.id) o.copy(primitives = listOf(displaced) + o.primitives.drop(1)) else o
          }
        )
      }
    }

    val perMatGraphs = if (activeMat != null) state.shaderNodeGraphsByMaterial + (activeMat.id to nextGraph) else state.shaderNodeGraphsByMaterial
    _uiState.update {
      it.copy(
        nodeGraph = nextGraph,
        shaderNodeGraphsByMaterial = perMatGraphs,
        nodeEvalResult = eval,
        sceneData = nextScene,
        hasUnsavedChanges = true,
      )
    }
  }

  fun saveNodeGraph(context: Context) {
    val json = NodeGraphEngine.serializeToJson(_uiState.value.nodeGraph)
    savedNodeGraphJson = json
    runCatching { File(context.filesDir, "saved_nodes.json").writeText(json) }
    _uiState.update { it.copy(hasSavedNodeGraph = true) }
    showStatus("Saved node graph")
  }

  fun loadNodeGraph(context: Context) {
    val json = savedNodeGraphJson ?: runCatching { File(context.filesDir, "saved_nodes.json").readText() }.getOrNull() ?: return
    val loaded = NodeGraphEngine.deserializeFromJson(json) ?: return
    updateNodeGraph { loaded }
    showStatus("Loaded node graph '${loaded.name}'")
  }

  // =========================================================================
  // STEP 16 — VIDEO SEQUENCE EDITOR
  // =========================================================================
  fun openVideoEditor() {
    _uiState.update { it.copy(showVideoEditor = true) }
  }

  fun closeVideoEditor() {
    seqPlaybackJob?.cancel()
    seqPlaybackJob = null
    _uiState.update { it.copy(showVideoEditor = false, isSeqPlaying = false) }
  }

  fun importSequenceMedia(context: Context, uri: Uri, trackType: MediaTrackType) {
    val appCtx = context.applicationContext
    val insertAt = _uiState.value.sequenceProject.totalDurationSec
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) {
        VideoSequenceEngine.importMediaFromUri(appCtx, uri, trackType, insertAt)
      }
      res.onSuccess { clip ->
        _uiState.update {
          it.copy(
            sequenceProject = VideoSequenceEngine.addClip(it.sequenceProject, clip),
            selectedSeqClipId = clip.id,
          )
        }
        showStatus("Added ${clip.name} (${String.format("%.1fs", clip.durationSec)})")
      }.onFailure { err ->
        _uiState.update { it.copy(errorDialogMessage = "Could not import media: ${err.message}") }
      }
    }
  }

  fun importRendered3DIntoSequence(context: Context) {
    val exported = _uiState.value.exportResult
    if (exported != null && exported.format == ExportFormat.MP4_H264 && exported.file.exists()) {
      val insertAt = _uiState.value.sequenceProject.totalDurationSec
      val clip = VideoSequenceEngine.createClipFromFile(exported.file, exported.file.name, MediaTrackType.VIDEO, insertAt, isRendered3D = true)
      _uiState.update {
        it.copy(
          sequenceProject = VideoSequenceEngine.addClip(it.sequenceProject, clip),
          selectedSeqClipId = clip.id,
        )
      }
      showStatus("Imported rendered 3D clip to timeline")
      return
    }
    // Otherwise check latest exported MP4 in filesDir/exports
    val latest = File(context.filesDir, "exports").listFiles { f -> f.name.endsWith(".mp4") }?.maxByOrNull { it.lastModified() }
    if (latest != null) {
      val insertAt = _uiState.value.sequenceProject.totalDurationSec
      val clip = VideoSequenceEngine.createClipFromFile(latest, latest.name, MediaTrackType.VIDEO, insertAt, isRendered3D = true)
      _uiState.update {
        it.copy(
          sequenceProject = VideoSequenceEngine.addClip(it.sequenceProject, clip),
          selectedSeqClipId = clip.id,
        )
      }
      showStatus("Imported ${latest.name} to timeline")
    } else {
      closeVideoEditor()
      openRenderExportSheet(context)
      showStatus("Render an MP4 animation first to import it into Video Editor")
    }
  }

  fun selectSeqClip(clipId: String?) { _uiState.update { it.copy(selectedSeqClipId = clipId) } }
  fun seekSeq(timeSec: Float) {
    _uiState.update { s ->
      s.copy(sequenceProject = s.sequenceProject.copy(playheadSec = timeSec.coerceIn(0f, max(0.1f, s.sequenceProject.totalDurationSec))))
    }
  }
  fun setSeqZoom(zoom: Float) {
    _uiState.update { s -> s.copy(sequenceProject = s.sequenceProject.copy(zoomPxPerSec = zoom.coerceIn(24f, 160f))) }
  }
  fun toggleSeqPlay() {
    val next = !_uiState.value.isSeqPlaying
    _uiState.update { it.copy(isSeqPlaying = next) }
    seqPlaybackJob?.cancel()
    if (next) {
      seqPlaybackJob = viewModelScope.launch {
        while (isActive && _uiState.value.isSeqPlaying) {
          delay(50L)
          val p = _uiState.value.sequenceProject
          val total = p.totalDurationSec
          if (total <= 0.1f) {
            _uiState.update { it.copy(isSeqPlaying = false) }
            break
          }
          val nTime = p.playheadSec + 0.05f
          if (nTime >= total) {
            _uiState.update { it.copy(isSeqPlaying = false, sequenceProject = it.sequenceProject.copy(playheadSec = 0f)) }
            break
          }
          _uiState.update { it.copy(sequenceProject = it.sequenceProject.copy(playheadSec = nTime)) }
        }
      }
    }
  }

  fun splitSelectedSeqClip() {
    val s = _uiState.value
    val id = s.selectedSeqClipId ?: return
    val next = VideoSequenceEngine.splitClipAt(s.sequenceProject, id, s.sequenceProject.playheadSec)
    _uiState.update { it.copy(sequenceProject = next) }
    showStatus(if (next.clips.size > s.sequenceProject.clips.size) "Clip split at playhead" else "Move playhead inside clip to split")
  }

  fun mergeSelectedSeqClip() {
    val s = _uiState.value
    val id = s.selectedSeqClipId ?: return
    val (next, msg) = VideoSequenceEngine.mergeWithNext(s.sequenceProject, id)
    _uiState.update { it.copy(sequenceProject = next) }
    showStatus(msg)
  }

  fun deleteSelectedSeqClip() {
    val id = _uiState.value.selectedSeqClipId ?: return
    _uiState.update { it.copy(sequenceProject = VideoSequenceEngine.removeClip(it.sequenceProject, id), selectedSeqClipId = null) }
    showStatus("Clip removed")
  }

  fun moveSeqClipOrder(clipId: String, delta: Int) {
    _uiState.update { it.copy(sequenceProject = VideoSequenceEngine.shiftClipOrder(it.sequenceProject, clipId, delta)) }
  }

  fun trimSeqClip(clipId: String, trimStart: Float, trimEnd: Float) {
    _uiState.update { it.copy(sequenceProject = VideoSequenceEngine.trimClip(it.sequenceProject, clipId, trimStart, trimEnd)) }
  }

  fun updateSeqClipAudio(clipId: String, volume: Float, fadeIn: Float, fadeOut: Float) {
    _uiState.update {
      it.copy(
        sequenceProject = VideoSequenceEngine.updateClip(it.sequenceProject, clipId) { c ->
          c.copy(volume = volume.coerceIn(0f, 1.5f), fadeInSec = fadeIn.coerceIn(0f, 5f), fadeOutSec = fadeOut.coerceIn(0f, 5f))
        }
      )
    }
  }

  fun updateSeqClipTransition(clipId: String, type: VideoTransitionType, dur: Float) {
    _uiState.update {
      it.copy(
        sequenceProject = VideoSequenceEngine.updateClip(it.sequenceProject, clipId) { c ->
          c.copy(transitionIn = type, transitionDurationSec = dur.coerceIn(0.1f, 3f))
        }
      )
    }
  }

  fun updateSeqClipEffect(clipId: String, effect: VideoEffectType) {
    _uiState.update {
      it.copy(
        sequenceProject = VideoSequenceEngine.updateClip(it.sequenceProject, clipId) { c -> c.copy(effect = effect) }
      )
    }
  }

  fun updateSeqExportFormat(width: Int, height: Int, fps: Int) {
    _uiState.update { it.copy(sequenceProject = it.sequenceProject.copy(width = width, height = height, fps = fps)) }
  }

  fun startSeqExport(context: Context) {
    if (_uiState.value.isSeqExporting) return
    val appCtx = context.applicationContext
    val proj = _uiState.value.sequenceProject
    seqExportCancelled.set(false)
    _uiState.update { it.copy(isSeqExporting = true, seqExportProgress = 0f, seqExportMessage = "Preparing export…", seqExportedFile = null) }
    seqExportJob = viewModelScope.launch {
      try {
        val out = withContext(Dispatchers.IO) {
          VideoSequenceExporter.exportSequenceToMp4(appCtx, proj, 6, seqExportCancelled) { frame, total, msg ->
            _uiState.update {
              it.copy(
                seqExportProgress = if (total > 0) frame.toFloat() / total else 0f,
                seqExportMessage = msg,
              )
            }
          }
        }
        _uiState.update { it.copy(isSeqExporting = false, seqExportProgress = 1f, seqExportMessage = "Export complete", seqExportedFile = out) }
        showStatus("Exported ${out.name}")
      } catch (_: CancellationException) {
        _uiState.update { it.copy(isSeqExporting = false, seqExportMessage = "Cancelled") }
        showStatus("Sequence export cancelled")
      } catch (e: Throwable) {
        _uiState.update { it.copy(isSeqExporting = false, errorDialogMessage = "Sequence export failed: ${e.message}") }
      }
    }
  }

  fun cancelSeqExport() { seqExportCancelled.set(true); seqExportJob?.cancel() }

  fun saveSeqExportToGallery(context: Context, file: File) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) {
        com.example.engine.render.GalleryMediaSaver.saveVideoToGallery(appCtx, file, file.name)
      }
      res.onSuccess { saved -> showStatus(saved.displayLocation) }
        .onFailure { showStatus("Save failed: ${it.message}") }
    }
  }

  fun shareSeqExport(context: Context, file: File) {
    runCatching {
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val intent = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      context.startActivity(Intent.createChooser(intent, "Share Sequence Video"))
    }.onFailure { showStatus("Unable to share video: ${it.message}") }
  }

  // =========================================================================
  // STEP 17 — 3D ASSET LIBRARY
  // =========================================================================
  fun openAssetLibrary(context: Context) {
    val appCtx = context.applicationContext
    _uiState.update { it.copy(showAssetLibrary = true) }
    viewModelScope.launch {
      val entries = withContext(Dispatchers.IO) { AssetLibraryEngine.loadCatalog(appCtx) }
      _uiState.update { it.copy(assetEntries = entries) }
    }
  }

  fun closeAssetLibrary() { _uiState.update { it.copy(showAssetLibrary = false) } }

  fun importModelIntoAssetLibrary(context: Context, uri: Uri, category: AssetCategory) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      try {
        val res = withContext(Dispatchers.IO) { AssetLibraryEngine.importModelUriIntoLibrary(appCtx, uri, category) }
        res.onSuccess { entry ->
          val next = withContext(Dispatchers.IO) { AssetLibraryEngine.loadCatalog(appCtx) }
          _uiState.update { it.copy(assetEntries = next) }
          showStatus("Saved '${entry.name}' to Asset Library")
        }.onFailure { err ->
          _uiState.update { it.copy(errorDialogMessage = "Asset import failed: ${err.message}") }
        }
      } catch (_: OutOfMemoryError) {
        System.gc()
        _uiState.update { it.copy(errorDialogMessage = "Not enough memory to import asset into library.") }
      } catch (t: Throwable) {
        _uiState.update { it.copy(errorDialogMessage = "Asset import failed: ${t.message ?: t.javaClass.simpleName}") }
      }
    }
  }

  fun addAssetToActiveScene(context: Context, entry: AssetEntry) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      try {
        val cur = _uiState.value
        val (nextScene, newId) = withContext(Dispatchers.IO) {
          AssetLibraryEngine.instantiateIntoScene(appCtx, entry, cur.sceneData, cur.selectedObjectId)
        }
        if (newId == null) {
          _uiState.update { it.copy(errorDialogMessage = "Failed to add '${entry.name}' to the scene. The cached file may be corrupted or missing.") }
          return@launch
        }
        pushUndoSnapshot(cur.sceneData)
        val updatedEntries = withContext(Dispatchers.IO) {
          AssetLibraryEngine.markUsed(appCtx, entry.id, cur.assetEntries)
        }
        _uiState.update {
          it.copy(
            sceneData = nextScene,
            selectedObjectId = newId,
            selectedObjectIds = setOf(newId),
            assetEntries = updatedEntries,
            showAssetLibrary = false,
          )
        }
        showStatus("Added '${entry.name}' to scene")
      } catch (_: OutOfMemoryError) {
        System.gc()
        _uiState.update { it.copy(errorDialogMessage = "Not enough memory to add '${entry.name}' to the scene.") }
      } catch (t: Throwable) {
        _uiState.update { it.copy(errorDialogMessage = "Could not add '${entry.name}': ${t.message ?: t.javaClass.simpleName}") }
      }
    }
  }

  fun toggleAssetFavorite(context: Context, entryId: String) {
    val next = AssetLibraryEngine.toggleFavorite(context.applicationContext, entryId, _uiState.value.assetEntries)
    _uiState.update { it.copy(assetEntries = next) }
  }

  fun renameAsset(context: Context, entryId: String, newName: String) {
    val next = AssetLibraryEngine.renameAsset(context.applicationContext, entryId, newName, _uiState.value.assetEntries)
    _uiState.update { it.copy(assetEntries = next) }
  }

  fun deleteAsset(context: Context, entryId: String) {
    val next = AssetLibraryEngine.deleteAsset(context.applicationContext, entryId, _uiState.value.assetEntries)
    _uiState.update { it.copy(assetEntries = next) }
    showStatus("Deleted asset")
  }

  // =========================================================================
  // STEP 18 — ADVANCED COMPOSITING SYSTEM
  // =========================================================================
  fun openCompositor(context: Context) {
    val savedExists = savedCompGraphJson != null || File(context.filesDir, "saved_compositor.json").exists()
    _uiState.update { it.copy(showCompositor = true, hasSavedCompGraph = savedExists) }
    if (compSourceBitmap == null || _uiState.value.renderedBitmap != null) {
      refreshCompositorSource()
    } else {
      recomputeCompositorPreview()
    }
  }

  fun closeCompositor() { _uiState.update { it.copy(showCompositor = false) } }

  fun refreshCompositorSource() {
    val existing = _uiState.value.renderedBitmap
    if (existing != null && !existing.isRecycled) {
      compSourceBitmap = existing.copy(Bitmap.Config.ARGB_8888, false)
      recomputeCompositorPreview()
      return
    }
    // Render a real fast snapshot of the current 3D scene using our software PBR thumbnail + scene colors
    viewModelScope.launch {
      val bmp = withContext(Dispatchers.IO) {
        val w = 480; val h = 270
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.rgb(18, 22, 28))
        val firstMesh = _uiState.value.sceneData.objects.firstOrNull { it.type == ObjectType.MESH && it.primitives.isNotEmpty() }
        if (firstMesh != null) {
          val mat = firstMesh.materialId?.let { _uiState.value.sceneData.materials[it] }
          val rgb = mat?.baseColor ?: floatArrayOf(0f, 0.83f, 0.9f, 1f)
          val col = Color.rgb((rgb[0] * 255).toInt(), (rgb[1] * 255).toInt(), (rgb[2] * 255).toInt())
          val thumb = com.example.engine.assets.AssetLibraryEngine.renderMeshThumbnail(firstMesh.primitives, col, 240)
          c.drawBitmap(thumb, (w - 240) / 2f, (h - 240) / 2f, null)
          thumb.recycle()
        }
        out
      }
      compSourceBitmap = bmp
      recomputeCompositorPreview()
    }
  }

  private fun recomputeCompositorPreview() {
    val src = compSourceBitmap ?: return
    val graph = _uiState.value.compGraph
    viewModelScope.launch {
      val out = withContext(Dispatchers.Default) { CompositorEngine.evaluateBitmap(graph, src, 420) }
      _uiState.update { it.copy(compPreviewBitmap = out) }
    }
  }

  fun addCompNode(type: CompNodeType) {
    _uiState.update { s ->
      val n = CompNode(type = type, x = 180f + (s.compGraph.nodes.size % 4) * 32f, y = 160f + (s.compGraph.nodes.size % 3) * 28f)
      s.copy(compGraph = s.compGraph.copy(nodes = s.compGraph.nodes + n))
    }
    recomputeCompositorPreview()
  }

  fun moveCompNode(id: String, dx: Float, dy: Float) {
    _uiState.update { s ->
      s.copy(compGraph = s.compGraph.copy(nodes = s.compGraph.nodes.map { if (it.id == id) it.copy(x = it.x + dx, y = it.y + dy) else it }))
    }
  }

  fun deleteCompNode(id: String) {
    _uiState.update { s ->
      s.copy(
        compGraph = s.compGraph.copy(
          nodes = s.compGraph.nodes.filterNot { it.id == id },
          connections = s.compGraph.connections.filterNot { it.fromNodeId == id || it.toNodeId == id },
        )
      )
    }
    recomputeCompositorPreview()
  }

  fun updateCompNode(id: String, fn: (CompNode) -> CompNode) {
    _uiState.update { s ->
      s.copy(compGraph = s.compGraph.copy(nodes = s.compGraph.nodes.map { if (it.id == id) fn(it) else it }))
    }
    recomputeCompositorPreview()
  }

  fun connectCompNodes(fromId: String, toId: String) {
    _uiState.update { s ->
      val filtered = s.compGraph.connections.filterNot { it.toNodeId == toId }
      s.copy(compGraph = s.compGraph.copy(connections = filtered + CompConnection(fromNodeId = fromId, toNodeId = toId)))
    }
    recomputeCompositorPreview()
  }

  fun disconnectCompInput(toId: String) {
    _uiState.update { s ->
      s.copy(compGraph = s.compGraph.copy(connections = s.compGraph.connections.filterNot { it.toNodeId == toId }))
    }
    recomputeCompositorPreview()
  }

  fun saveCompGraph(context: Context) {
    val json = CompositorEngine.serializeToJson(_uiState.value.compGraph)
    savedCompGraphJson = json
    runCatching { File(context.filesDir, "saved_compositor.json").writeText(json) }
    _uiState.update { it.copy(hasSavedCompGraph = true) }
    showStatus("Saved compositor node setup")
  }

  fun loadCompGraph(context: Context) {
    val json = savedCompGraphJson ?: runCatching { File(context.filesDir, "saved_compositor.json").readText() }.getOrNull() ?: return
    val loaded = CompositorEngine.deserializeFromJson(json) ?: return
    _uiState.update { it.copy(compGraph = loaded) }
    recomputeCompositorPreview()
    showStatus("Loaded compositor setup")
  }

  fun saveCompositedPng(context: Context) {
    val bmp = _uiState.value.compPreviewBitmap ?: return
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) {
        com.example.engine.render.GalleryMediaSaver.savePngToGallery(
          context = appCtx,
          bitmap = bmp,
          baseName = "polyforge_comp",
          quality = 95,
        )
      }
      res.onSuccess { saved -> showStatus(saved.displayLocation) }
        .onFailure { showStatus("Save failed: ${it.message}") }
    }
  }

  fun shareCompositedPng(context: Context) {
    val bmp = _uiState.value.compPreviewBitmap ?: return
    runCatching {
      val outDir = File(context.filesDir, "exports").apply { mkdirs() }
      val file = File(outDir, "polyforge_comp_share.png")
      FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
      context.startActivity(Intent.createChooser(intent, "Share Composite Render"))
    }.onFailure { showStatus("Share failed: ${it.message}") }
  }

  // =========================================================================
  // STEP 19 — ADVANCED SCENE MANAGEMENT
  // =========================================================================
  private fun syncCurrentSceneIntoSlots(state: StudioUiState): List<StudioSceneSlot> =
    state.sceneSlots.map { slot ->
      if (slot.id == state.activeSceneId) slot.copy(sceneData = state.sceneData, updatedAt = System.currentTimeMillis())
      else slot
    }

  fun openSceneManager(context: Context) {
    val synced = syncCurrentSceneIntoSlots(_uiState.value)
    val saved = SceneManager.listSavedProjects(context.applicationContext)
    _uiState.update { it.copy(showSceneManager = true, sceneSlots = synced, savedProjects = saved) }
  }

  fun closeSceneManager() { _uiState.update { it.copy(showSceneManager = false) } }

  fun createNewSceneSlot() {
    val s = _uiState.value
    val synced = syncCurrentSceneIntoSlots(s)
    val fresh = PrimitiveGeometry.createDefaultScene()
    val slot = StudioSceneSlot(name = "Scene ${synced.size + 1}", sceneData = fresh)
    _uiState.update {
      it.copy(
        sceneSlots = synced + slot,
        activeSceneId = slot.id,
        sceneData = fresh,
        selectedObjectId = "obj_default_cube",
        selectedObjectIds = setOf("obj_default_cube"),
      )
    }
    showStatus("Created ${slot.name}")
  }

  fun switchSceneSlot(slotId: String) {
    val s = _uiState.value
    val synced = syncCurrentSceneIntoSlots(s)
    val target = synced.firstOrNull { it.id == slotId } ?: return
    val nextSel = target.sceneData.objects.firstOrNull { it.type == ObjectType.MESH }?.id
    _uiState.update {
      it.copy(
        sceneSlots = synced,
        activeSceneId = target.id,
        sceneData = target.sceneData,
        selectedObjectId = nextSel,
        selectedObjectIds = setOfNotNull(nextSel),
        showSceneManager = false,
      )
    }
    showStatus("Switched to ${target.name}")
  }

  fun duplicateSceneSlot(slotId: String) {
    val s = _uiState.value
    val synced = syncCurrentSceneIntoSlots(s)
    val target = synced.firstOrNull { it.id == slotId } ?: return
    val copy = SceneManager.duplicateSceneSlot(target)
    _uiState.update { it.copy(sceneSlots = synced + copy) }
    showStatus("Duplicated ${target.name}")
  }

  fun renameSceneSlot(slotId: String, newName: String) {
    val clean = newName.trim().ifBlank { return }
    _uiState.update { s ->
      s.copy(sceneSlots = s.sceneSlots.map { if (it.id == slotId) it.copy(name = clean) else it })
    }
  }

  fun deleteSceneSlot(slotId: String) {
    val s = _uiState.value
    if (s.sceneSlots.size <= 1) return
    val synced = syncCurrentSceneIntoSlots(s).filterNot { it.id == slotId }
    val nextActive = if (s.activeSceneId == slotId) synced.first() else synced.first { it.id == s.activeSceneId }
    _uiState.update {
      it.copy(
        sceneSlots = synced,
        activeSceneId = nextActive.id,
        sceneData = nextActive.sceneData,
        selectedObjectId = nextActive.sceneData.objects.firstOrNull()?.id,
      )
    }
    showStatus("Deleted scene")
  }

  fun toggleObjectLock(objectId: String) {
    val cur = _uiState.value.sceneData
    val next = SceneManager.toggleObjectLocked(cur, objectId)
    val locked = next.findObject(objectId)?.locked == true
    _uiState.update { it.copy(sceneData = next) }
    showStatus(if (locked) "Object locked" else "Object unlocked")
  }

  fun setObjectParent(childId: String, parentId: String?) {
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    val next = SceneManager.setObjectParent(cur, childId, parentId)
    _uiState.update { it.copy(sceneData = next) }
    showStatus(if (parentId == null) "Unparented object" else "Parent updated")
  }

  fun createCollection() {
    _uiState.update { s ->
      val synced = syncCurrentSceneIntoSlots(s)
      val active = synced.firstOrNull { it.id == s.activeSceneId } ?: return@update s
      val newCol = SceneCollection(name = "Col ${active.collections.size + 1}")
      val nextSlots = synced.map { if (it.id == active.id) it.copy(collections = it.collections + newCol) else it }
      s.copy(sceneSlots = nextSlots)
    }
    showStatus("Collection added")
  }

  fun assignObjectToCollection(objectId: String, collectionId: String) {
    _uiState.update { s ->
      val synced = syncCurrentSceneIntoSlots(s)
      val nextSlots = synced.map { slot ->
        if (slot.id == s.activeSceneId) slot.copy(collections = SceneManager.assignToCollection(slot.collections, objectId, collectionId))
        else slot
      }
      s.copy(sceneSlots = nextSlots)
    }
    showStatus("Assigned object to collection")
  }

  fun toggleCollectionVisibility(collectionId: String) {
    _uiState.update { s ->
      val active = s.activeSceneSlot ?: return@update s
      val (nextScene, nextCols) = SceneManager.toggleCollectionVisibility(s.sceneData, active.collections, collectionId)
      val nextSlots = s.sceneSlots.map { if (it.id == active.id) it.copy(sceneData = nextScene, collections = nextCols) else it }
      s.copy(sceneData = nextScene, sceneSlots = nextSlots)
    }
  }

  fun toggleCollectionLock(collectionId: String) {
    _uiState.update { s ->
      val active = s.activeSceneSlot ?: return@update s
      val (nextScene, nextCols) = SceneManager.toggleCollectionLocked(s.sceneData, active.collections, collectionId)
      val nextSlots = s.sceneSlots.map { if (it.id == active.id) it.copy(sceneData = nextScene, collections = nextCols) else it }
      s.copy(sceneData = nextScene, sceneSlots = nextSlots)
    }
  }

  fun saveProjectBundle(context: Context) {
    val appCtx = context.applicationContext
    val s = _uiState.value
    val synced = syncCurrentSceneIntoSlots(s)
    val bundle = SceneProjectBundle(projectName = s.projectName, activeSceneId = s.activeSceneId, scenes = synced)
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { SceneManager.saveBundleToStorage(appCtx, bundle) }
      res.onSuccess { file ->
        val list = withContext(Dispatchers.IO) { SceneManager.listSavedProjects(appCtx) }
        _uiState.update { it.copy(sceneSlots = synced, savedProjects = list) }
        showStatus("Saved project (${file.name})")
      }.onFailure { err ->
        _uiState.update { it.copy(errorDialogMessage = "Save failed: ${err.message}") }
      }
    }
  }

  fun openSavedProjectBundle(context: Context, fileName: String) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { SceneManager.loadBundleFromStorage(appCtx, fileName) }
      res.onSuccess { bundle ->
        val active = bundle.scenes.firstOrNull { it.id == bundle.activeSceneId } ?: bundle.scenes.first()
        _uiState.update {
          it.copy(
            projectName = bundle.projectName,
            sceneSlots = bundle.scenes,
            activeSceneId = active.id,
            sceneData = active.sceneData,
            selectedObjectId = active.sceneData.objects.firstOrNull { o -> o.type == ObjectType.MESH }?.id,
            showSceneManager = false,
          )
        }
        showStatus("Reopened '${bundle.projectName}'")
      }.onFailure { err ->
        _uiState.update { it.copy(errorDialogMessage = "Could not open project: ${err.message}") }
      }
    }
  }

  fun deleteSavedProject(context: Context, fileName: String) {
    val appCtx = context.applicationContext
    SceneManager.deleteSavedProject(appCtx, fileName)
    _uiState.update { it.copy(savedProjects = SceneManager.listSavedProjects(appCtx)) }
    showStatus("Deleted saved project")
  }

  // =========================================================================
  // STEP 20 — AI 3D GENERATOR
  // =========================================================================
  fun openAi3DGenerator(context: Context? = null) {
    val ctx = context?.applicationContext ?: appContextRef
    val cfg = ctx?.let { Ai3DGeneratorEngine.loadConfig(it) }
    _uiState.update { s ->
      if (cfg != null) {
        s.copy(
          showAi3DGenerator = true,
          ai3dServiceConfig = cfg,
          ai3dRequest = s.ai3dRequest.copy(backendProxyUrl = cfg.backendProxyUrl),
        )
      } else {
        s.copy(showAi3DGenerator = true)
      }
    }
  }
  fun closeAi3DGenerator() { _uiState.update { it.copy(showAi3DGenerator = false) } }

  fun updateAi3DRequest(fn: (Ai3DGenerationRequest) -> Ai3DGenerationRequest) {
    _uiState.update { it.copy(ai3dRequest = fn(it.ai3dRequest)) }
  }

  fun saveAi3DServiceConfig(
    context: Context,
    provider: com.example.engine.ai3d.Ai3DProvider,
    proxyUrl: String,
    proxyToken: String?,
    meshyKey: String?,
  ) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val updated = withContext(Dispatchers.IO) {
        Ai3DGeneratorEngine.saveConfig(appCtx, provider, proxyUrl, proxyToken, meshyKey)
      }
      _uiState.update {
        it.copy(
          ai3dServiceConfig = updated,
          ai3dRequest = it.ai3dRequest.copy(backendProxyUrl = updated.backendProxyUrl),
          ai3dStatus = Ai3DJobStatus(),
        )
      }
      showStatus(updated.configState.label)
    }
  }

  fun testAi3DConnection(context: Context) {
    val appCtx = context.applicationContext
    if (_uiState.value.isTestingAi3dConnection) return
    _uiState.update { it.copy(isTestingAi3dConnection = true) }
    viewModelScope.launch {
      val currentCfg = withContext(Dispatchers.IO) { Ai3DGeneratorEngine.loadConfig(appCtx) }
      val (state, msg) = Ai3DGeneratorEngine.testConnection(appCtx, currentCfg)
      _uiState.update {
        it.copy(
          isTestingAi3dConnection = false,
          ai3dServiceConfig = currentCfg.copy(configState = state, statusMessage = msg),
        )
      }
      showStatus(state.label)
    }
  }

  fun clearAi3DServiceConfig(context: Context) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val cleared = withContext(Dispatchers.IO) { Ai3DGeneratorEngine.clearConfig(appCtx) }
      _uiState.update {
        it.copy(
          ai3dServiceConfig = cleared,
          ai3dRequest = it.ai3dRequest.copy(backendProxyUrl = ""),
          ai3dStatus = Ai3DJobStatus(),
        )
      }
      showStatus("Cleared saved AI 3D credentials")
    }
  }

  fun setAi3DReferenceImage(uri: Uri) {
    _uiState.update { it.copy(ai3dRequest = it.ai3dRequest.copy(imageUri = uri)) }
  }

  fun startAi3DGeneration(context: Context) {
    val appCtx = context.applicationContext
    val req = _uiState.value.ai3dRequest
    ai3dCancelled.set(false)
    ai3dJob?.cancel()
    _uiState.update { it.copy(ai3dStatus = Ai3DJobStatus(Ai3DJobState.SUBMITTING, progressPercent = 5, message = "Connecting…"), ai3dGeneratedAsset = null) }
    ai3dJob = viewModelScope.launch {
      try {
        val result = Ai3DGeneratorEngine.generateModel(appCtx, req, ai3dCancelled, ai3dActiveCall) { status ->
          _uiState.update { it.copy(ai3dStatus = status) }
        }
        result.onSuccess { asset ->
          _uiState.update { it.copy(ai3dGeneratedAsset = asset) }
          showStatus("AI 3D model ready (${asset.importResult.triangleCount} tris)")
        }.onFailure { err ->
          if (err is CancellationException) throw err
          _uiState.update {
            it.copy(ai3dStatus = Ai3DJobStatus(Ai3DJobState.FAILED, error = err.message ?: "Generation failed"))
          }
        }
      } catch (_: CancellationException) {
        _uiState.update { it.copy(ai3dStatus = Ai3DJobStatus(Ai3DJobState.CANCELLED, message = "Cancelled by user")) }
      }
    }
  }

  fun cancelAi3DGeneration() {
    ai3dCancelled.set(true)
    ai3dActiveCall.getAndSet(null)?.cancel()
    ai3dJob?.cancel()
  }

  fun importAi3DToScene(asset: Ai3DGeneratedAsset) {
    val ok = asset.importResult
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    val nextScene = cur.copy(
      objects = cur.objects + ok.objects,
      materials = cur.materials + ok.materials,
      textures = cur.textures + ok.textures,
      animations = cur.animations + ok.animations,
      skins = cur.skins + ok.skins,
    )
    _uiState.update {
      it.copy(
        sceneData = nextScene,
        selectedObjectId = ok.rootObjectId,
        selectedObjectIds = setOf(ok.rootObjectId),
        showAi3DGenerator = false,
      )
    }
    if (ok.worldBounds.isValid) frameBounds(ok.worldBounds)
    showStatus("Imported AI model (${ok.triangleCount} tris)")
  }

  fun saveAi3DToAssetLibrary(context: Context, asset: Ai3DGeneratedAsset) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) {
        AssetLibraryEngine.importModelBytesIntoLibrary(appCtx, asset.modelBytes, asset.fileName, AssetCategory.PROP)
      }
      res.onSuccess { entry ->
        val next = withContext(Dispatchers.IO) { AssetLibraryEngine.loadCatalog(appCtx) }
        _uiState.update { it.copy(assetEntries = next) }
        showStatus("Saved '${entry.name}' to Asset Library")
      }.onFailure { err ->
        _uiState.update { it.copy(errorDialogMessage = "Failed to save AI model: ${err.message}") }
      }
    }
  }

  // =========================================================================
  // STEP 21 — ADVANCED MOTION CAPTURE SYSTEM
  // =========================================================================

  fun openMotionCapture(context: Context) {
    val appCtx = context.applicationContext
    val takes = MotionCaptureEngine.listSavedTakes(appCtx)
    _uiState.update { it.copy(showMotionCapture = true, savedMocapTakes = takes) }
  }

  fun closeMotionCapture() {
    _uiState.update { it.copy(showMotionCapture = false) }
  }

  fun onMocapTakeRecorded(take: MocapTake) {
    _uiState.update {
      it.copy(
        activeMocapTake = take,
        mocapRetargetSummary = "Captured ${take.frames.size} frames (${String.format(java.util.Locale.US, "%.2f", take.durationSec)}s).",
      )
    }
    showStatus("Motion recorded (${take.frames.size} frames)")
  }

  fun smoothActiveMocapTake(alpha: Float) {
    val cur = _uiState.value.activeMocapTake ?: return
    val before = MotionCaptureEngine.averageJitter(cur)
    val cleaned = MotionCaptureEngine.smoothTake(cur, alpha)
    val after = MotionCaptureEngine.averageJitter(cleaned)
    _uiState.update {
      it.copy(
        activeMocapTake = cleaned,
        mocapRetargetSummary = String.format(java.util.Locale.US, "Smoothed jitter %.3f → %.3f", before, after),
      )
    }
    showStatus("Smoothed motion take")
  }

  fun trimActiveMocapTake(startSec: Float, endSec: Float) {
    val cur = _uiState.value.activeMocapTake ?: return
    val trimmed = MotionCaptureEngine.trimTake(cur, startSec, endSec)
    _uiState.update {
      it.copy(
        activeMocapTake = trimmed,
        mocapRetargetSummary = String.format(java.util.Locale.US, "Trimmed to %d frames (%.2fs)", trimmed.frames.size, trimmed.durationSec),
      )
    }
    showStatus("Trimmed motion take")
  }

  fun saveActiveMocapTake(context: Context) {
    val take = _uiState.value.activeMocapTake ?: return
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { MotionCaptureEngine.saveTakeToStorage(appCtx, take) }
      res.onSuccess {
        val list = withContext(Dispatchers.IO) { MotionCaptureEngine.listSavedTakes(appCtx) }
        _uiState.update { it.copy(savedMocapTakes = list) }
        showStatus("Saved motion take '${take.name}'")
      }.onFailure { err ->
        _uiState.update { it.copy(errorDialogMessage = "Failed to save take: ${err.message}") }
      }
    }
  }

  fun loadSavedMocapTake(context: Context, fileName: String) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { MotionCaptureEngine.loadTakeFromStorage(appCtx, fileName) }
      res.onSuccess { take ->
        _uiState.update { it.copy(activeMocapTake = take, mocapRetargetSummary = "Loaded '${take.name}' (${take.frames.size} frames)") }
        showStatus("Loaded '${take.name}'")
      }.onFailure { err ->
        _uiState.update { it.copy(errorDialogMessage = "Could not load take: ${err.message}") }
      }
    }
  }

  fun deleteSavedMocapTake(context: Context, fileName: String) {
    val appCtx = context.applicationContext
    MotionCaptureEngine.deleteTakeFromStorage(appCtx, fileName)
    _uiState.update { it.copy(savedMocapTakes = MotionCaptureEngine.listSavedTakes(appCtx)) }
    showStatus("Deleted motion take")
  }

  fun retargetActiveMocapToScene() {
    val s = _uiState.value
    val take = s.activeMocapTake ?: return
    val res = MotionCaptureEngine.retargetToScene(take, s.sceneData)
    res.onSuccess { ret ->
      pushUndoSnapshot(s.sceneData)
      val nextScene = s.sceneData.copy(animations = s.sceneData.animations + ret.clip)
      val nextEnd = max(s.endFrame, (ret.clip.durationSec * s.timelineFps).roundToInt().coerceAtLeast(30))
      _uiState.update {
        it.copy(
          sceneData = nextScene,
          activeClipId = ret.clip.id,
          endFrame = nextEnd,
          currentFrame = 0f,
          isTimelineOpen = true,
          mocapRetargetSummary = "Applied '${ret.clip.name}' to ${ret.mappedBones.size} bones (${ret.skeletonSource}).",
        )
      }
      showStatus("Retargeted ${ret.mappedBones.size} bones to Timeline")
    }.onFailure { err ->
      _uiState.update { it.copy(mocapRetargetSummary = err.message ?: "Retarget failed") }
    }
  }

  fun exportActiveMocapTakeToUri(context: Context, uri: Uri) {
    val take = _uiState.value.activeMocapTake ?: return
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val json = MotionCaptureEngine.serializeTakeToJson(take)
      val res = withContext(Dispatchers.IO) { MotionCaptureEngine.exportJsonToUri(appCtx, uri, json) }
      res.onSuccess { showStatus("Exported motion take JSON") }
        .onFailure { err -> _uiState.update { it.copy(errorDialogMessage = "Export failed: ${err.message}") } }
    }
  }

  fun exportActiveMocapClipToUri(context: Context, uri: Uri) {
    val s = _uiState.value
    val clip = s.activeMocapTake?.let { MotionCaptureEngine.retargetToScene(it, s.sceneData).getOrNull()?.clip } ?: s.activeClip ?: return
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val json = MotionCaptureEngine.serializeAnimationClipToJson(clip)
      val res = withContext(Dispatchers.IO) { MotionCaptureEngine.exportJsonToUri(appCtx, uri, json) }
      res.onSuccess { showStatus("Exported animation clip JSON") }
        .onFailure { err -> _uiState.update { it.copy(errorDialogMessage = "Export failed: ${err.message}") } }
    }
  }

  fun hasCompatibleSkeleton(): Boolean =
    _uiState.value.sceneData.objects.any {
      it.type == ObjectType.BONE ||
        it.name.contains("hips", true) ||
        it.name.contains("pelvis", true) ||
        it.name.contains("spine", true)
    }

  // =========================================================================
  // STEP 22 — ADVANCED SAVE, AUTO-SAVE, VERSIONING & CRASH RECOVERY
  // =========================================================================

  fun initializeSessionStorage(context: Context) {
    val appCtx = context.applicationContext
    appContextRef = appCtx
    viewModelScope.launch {
      val recovery = withContext(Dispatchers.IO) { ProjectRecoveryManager.checkRecoverySnapshot(appCtx) }
      val versions = withContext(Dispatchers.IO) { ProjectRecoveryManager.listVersions(appCtx) }
      val usage = withContext(Dispatchers.IO) { ProjectRecoveryManager.computeStorageUsage(appCtx) }
      val ai3dCfg = withContext(Dispatchers.IO) { Ai3DGeneratorEngine.loadConfig(appCtx) }
      val hwProfile = withContext(Dispatchers.IO) { com.example.engine.device.DeviceCapabilityEngine.detect(appCtx) }
      _uiState.update {
        val nextAdaptive = com.example.engine.device.AdaptivePerformanceEngine.computeProfile(
          hardware = hwProfile,
          preset = it.settings.qualityPreset,
          measuredFps = it.renderFps.takeIf { f -> f > 0 } ?: 60,
        )
        it.copy(
          pendingRecoverySnapshot = recovery,
          projectVersions = versions,
          storageSummary = usage,
          ai3dServiceConfig = ai3dCfg,
          ai3dRequest = it.ai3dRequest.copy(backendProxyUrl = ai3dCfg.backendProxyUrl),
          deviceHardwareProfile = hwProfile,
          adaptivePerformanceProfile = nextAdaptive,
        )
      }
      restartAutoSaveLoop(appCtx)
      ensurePowerEngineManager(appCtx).start()
    }
  }

  private fun restartAutoSaveLoop(appCtx: Context) {
    autoSaveJob?.cancel()
    val interval = _uiState.value.autoSaveInterval
    if (interval == AutoSaveInterval.OFF || interval.intervalMs <= 0L) return
    autoSaveJob = viewModelScope.launch {
      while (isActive) {
        delay(interval.intervalMs)
        if (_uiState.value.hasUnsavedChanges) {
          performAutoSave(appCtx, keepVersion = false)
        }
      }
    }
  }

  fun onAppPaused(context: Context) {
    // Pause transient playback cleanly when backgrounded
    if (_uiState.value.isPlaying) pausePlayback()
    if (_uiState.value.isSeqPlaying) {
      seqPlaybackJob?.cancel()
      seqPlaybackJob = null
      _uiState.update { it.copy(isSeqPlaying = false) }
    }
    val appCtx = context.applicationContext
    appContextRef = appCtx
    if (_uiState.value.hasUnsavedChanges) {
      viewModelScope.launch { performAutoSave(appCtx, keepVersion = false) }
    }
  }

  private suspend fun performAutoSave(appCtx: Context, keepVersion: Boolean) {
    val s = _uiState.value
    val synced = syncCurrentSceneIntoSlots(s)
    val bundle = SceneProjectBundle(projectName = s.projectName, activeSceneId = s.activeSceneId, scenes = synced)
    withContext(Dispatchers.IO) {
      ProjectRecoveryManager.writeAutoSave(appCtx, bundle, keepVersionCopy = keepVersion)
      ProjectRecoveryManager.markSessionDirty(appCtx)
    }
    val usage = withContext(Dispatchers.IO) { ProjectRecoveryManager.computeStorageUsage(appCtx) }
    _uiState.update { it.copy(storageSummary = usage) }
  }

  fun openRecoverySheet(context: Context) {
    val appCtx = context.applicationContext
    appContextRef = appCtx
    viewModelScope.launch {
      val versions = withContext(Dispatchers.IO) { ProjectRecoveryManager.listVersions(appCtx) }
      val usage = withContext(Dispatchers.IO) { ProjectRecoveryManager.computeStorageUsage(appCtx) }
      _uiState.update { it.copy(showRecoverySheet = true, projectVersions = versions, storageSummary = usage) }
    }
  }

  fun closeRecoverySheet() {
    _uiState.update { it.copy(showRecoverySheet = false) }
  }

  fun setAutoSaveInterval(context: Context, interval: AutoSaveInterval) {
    _uiState.update { it.copy(autoSaveInterval = interval) }
    restartAutoSaveLoop(context.applicationContext)
    showStatus(if (interval == AutoSaveInterval.OFF) "Auto-save turned off" else "Auto-save every ${interval.label}")
  }

  fun saveProjectVerified(context: Context, asName: String? = null, createVersion: Boolean = true) {
    val appCtx = context.applicationContext
    appContextRef = appCtx
    val s = _uiState.value
    val nextName = asName?.trim()?.ifBlank { s.projectName } ?: s.projectName
    val synced = syncCurrentSceneIntoSlots(s)
    val bundle = SceneProjectBundle(projectName = nextName, activeSceneId = s.activeSceneId, scenes = synced)
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { ProjectRecoveryManager.saveProjectWithBackup(appCtx, bundle, createVersion = createVersion) }
      res.onSuccess {
        val versions = withContext(Dispatchers.IO) { ProjectRecoveryManager.listVersions(appCtx) }
        val saved = withContext(Dispatchers.IO) { SceneManager.listSavedProjects(appCtx) }
        val usage = withContext(Dispatchers.IO) { ProjectRecoveryManager.computeStorageUsage(appCtx) }
        val report = withContext(Dispatchers.IO) { ProjectRecoveryManager.validateIntegrity(it.readText()) }
        _uiState.update { st ->
          st.copy(
            projectName = nextName,
            sceneSlots = synced,
            hasUnsavedChanges = false,
            lastSavedAt = bundle.savedAt,
            projectVersions = versions,
            savedProjects = saved,
            storageSummary = usage,
            lastIntegrityReport = report,
          )
        }
        showStatus("Saved & verified '$nextName'")
      }.onFailure { err ->
        _uiState.update { st -> st.copy(errorDialogMessage = "Save failed: ${err.message}") }
      }
    }
  }

  fun createManualBackup(context: Context) {
    val appCtx = context.applicationContext
    val s = _uiState.value
    val synced = syncCurrentSceneIntoSlots(s)
    val bundle = SceneProjectBundle(projectName = s.projectName, activeSceneId = s.activeSceneId, scenes = synced)
    viewModelScope.launch {
      performAutoSave(appCtx, keepVersion = true)
      val versions = withContext(Dispatchers.IO) { ProjectRecoveryManager.listVersions(appCtx) }
      val usage = withContext(Dispatchers.IO) { ProjectRecoveryManager.computeStorageUsage(appCtx) }
      _uiState.update { it.copy(projectVersions = versions, storageSummary = usage) }
      showStatus("Backup snapshot created (${bundle.scenes.size} scenes)")
    }
  }

  fun verifyVersionIntegrity(context: Context, fileName: String) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val report = withContext(Dispatchers.IO) { ProjectRecoveryManager.verifyVersionFile(appCtx, fileName) }
      _uiState.update { it.copy(lastIntegrityReport = report) }
      showStatus(if (report.valid) "Integrity check passed" else "Integrity warning!")
    }
  }

  fun restoreProjectVersion(context: Context, fileName: String) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { ProjectRecoveryManager.restoreVersion(appCtx, fileName) }
      res.onSuccess { bundle ->
        applyLoadedBundle(bundle, markSaved = true)
        _uiState.update { it.copy(showRecoverySheet = false) }
        showStatus("Restored '${bundle.projectName}' version")
      }.onFailure { err ->
        _uiState.update { it.copy(errorDialogMessage = "Restore failed: ${err.message}") }
      }
    }
  }

  fun deleteProjectVersion(context: Context, fileName: String) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      withContext(Dispatchers.IO) { ProjectRecoveryManager.deleteVersion(appCtx, fileName) }
      val versions = withContext(Dispatchers.IO) { ProjectRecoveryManager.listVersions(appCtx) }
      val usage = withContext(Dispatchers.IO) { ProjectRecoveryManager.computeStorageUsage(appCtx) }
      _uiState.update { it.copy(projectVersions = versions, storageSummary = usage) }
      showStatus("Deleted backup version")
    }
  }

  fun pruneOldProjectVersions(context: Context, keepLatest: Int = 5) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val removed = withContext(Dispatchers.IO) { ProjectRecoveryManager.pruneOldVersions(appCtx, keepLatest) }
      val versions = withContext(Dispatchers.IO) { ProjectRecoveryManager.listVersions(appCtx) }
      val usage = withContext(Dispatchers.IO) { ProjectRecoveryManager.computeStorageUsage(appCtx) }
      _uiState.update { it.copy(projectVersions = versions, storageSummary = usage) }
      showStatus("Removed $removed old backup(s)")
    }
  }

  fun recoverPendingSnapshot(context: Context) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { ProjectRecoveryManager.restoreAutoSave(appCtx) }
      res.onSuccess { bundle ->
        applyLoadedBundle(bundle, markSaved = false)
        _uiState.update { it.copy(pendingRecoverySnapshot = null, hasUnsavedChanges = true) }
        showStatus("Recovered '${bundle.projectName}'")
      }.onFailure { err ->
        _uiState.update { it.copy(pendingRecoverySnapshot = null, errorDialogMessage = "Recovery failed: ${err.message}") }
      }
    }
  }

  fun discardPendingRecovery(context: Context) {
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) { ProjectRecoveryManager.discardAutoSave(appCtx) }
    _uiState.update { it.copy(pendingRecoverySnapshot = null) }
    showStatus("Discarded recovery snapshot")
  }

  fun exportProjectToSafUri(context: Context, uri: Uri) {
    val appCtx = context.applicationContext
    val s = _uiState.value
    val synced = syncCurrentSceneIntoSlots(s)
    val bundle = SceneProjectBundle(projectName = s.projectName, activeSceneId = s.activeSceneId, scenes = synced)
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { ProjectRecoveryManager.exportProjectToUri(appCtx, uri, bundle) }
      res.onSuccess { showStatus("Exported verified project file") }
        .onFailure { err -> _uiState.update { it.copy(errorDialogMessage = "Export failed: ${err.message}") } }
    }
  }

  fun importProjectFromSafUri(context: Context, uri: Uri) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { ProjectRecoveryManager.importProjectFromUri(appCtx, uri) }
      res.onSuccess { bundle ->
        applyLoadedBundle(bundle, markSaved = true)
        _uiState.update { it.copy(showRecoverySheet = false) }
        showStatus("Imported '${bundle.projectName}'")
      }.onFailure { err ->
        _uiState.update { it.copy(errorDialogMessage = "Import failed: ${err.message}") }
      }
    }
  }

  private fun applyLoadedBundle(bundle: SceneProjectBundle, markSaved: Boolean) {
    val active = bundle.scenes.firstOrNull { it.id == bundle.activeSceneId } ?: bundle.scenes.first()
    undoStack.clear()
    redoStack.clear()
    _uiState.update {
      it.copy(
        projectName = bundle.projectName,
        sceneSlots = bundle.scenes,
        activeSceneId = active.id,
        sceneData = active.sceneData,
        selectedObjectId = active.sceneData.objects.firstOrNull { o -> o.type == ObjectType.MESH }?.id,
        selectedObjectIds = setOfNotNull(active.sceneData.objects.firstOrNull { o -> o.type == ObjectType.MESH }?.id),
        canUndo = false,
        canRedo = false,
        hasUnsavedChanges = !markSaved,
        lastSavedAt = if (markSaved) bundle.savedAt else it.lastSavedAt,
      )
    }
  }

  // =========================================================================
  // AI CONNECT HUB — CONTROLLED & UNDOABLE TOOL BRIDGE
  // =========================================================================

  fun buildSceneSummaryForAi(): String {
    val s = _uiState.value
    val objs = s.sceneData.objects.take(25).joinToString(", ") { "${it.name}(${it.type.name.lowercase()})" }
    val mats = s.sceneData.materials.values.take(15).joinToString(", ") { it.name }
    return "Project='${s.projectName}', Scene='${s.activeSceneSlot?.name ?: "Scene 1"}', Objects=[$objs], Materials=[$mats], Selected='${s.selectedObject?.name ?: "none"}', Frame=${s.currentFrame.toInt()}/${s.endFrame}"
  }

  private fun findSceneObjectByTarget(target: String): SceneObject? {
    val s = _uiState.value
    val clean = target.trim()
    if (clean.isEmpty() || clean.equals("selected", true)) return s.selectedObject
    return s.sceneData.findObject(clean)
      ?: s.sceneData.objects.firstOrNull { it.name.equals(clean, ignoreCase = true) }
      ?: s.sceneData.objects.firstOrNull { it.name.contains(clean, ignoreCase = true) }
  }

  private fun jsonArrToVec3(arr: org.json.JSONArray?, fallback: Vec3): Vec3 {
    if (arr == null || arr.length() < 3) return fallback
    return Vec3(arr.optDouble(0, fallback.x.toDouble()).toFloat(), arr.optDouble(1, fallback.y.toDouble()).toFloat(), arr.optDouble(2, fallback.z.toDouble()).toFloat())
  }

  fun executeAiToolProposal(proposal: com.example.engine.aiconnect.AiToolProposal): String {
    val p = proposal.params()
    return when (proposal.toolName) {
      "create_primitive" -> {
        val kindName = p.optString("kind", "CUBE").uppercase(java.util.Locale.US)
        val kind = runCatching { PrimitiveKind.valueOf(kindName) }.getOrDefault(PrimitiveKind.CUBE)
        addPrimitive(kind)
        val customName = p.optString("name", "").trim()
        val createdId = _uiState.value.selectedObjectId
        if (customName.isNotEmpty() && createdId != null) {
          renameObject(createdId, customName)
        }
        "Created ${kind.name} '${customName.ifEmpty { kind.name }}' (undoable)"
      }
      "transform_object" -> {
        val obj = findSceneObjectByTarget(p.optString("target", "selected")) ?: return "Target object not found"
        pushUndoSnapshot(_uiState.value.sceneData)
        val t = obj.transform
        val next = t.copy(
          position = jsonArrToVec3(p.optJSONArray("pos"), t.position),
          rotationDeg = jsonArrToVec3(p.optJSONArray("rot"), t.rotationDeg),
          scale = jsonArrToVec3(p.optJSONArray("scale"), t.scale),
        )
        updateObjectTransform(obj.id, next)
        "Transformed '${obj.name}' (undoable)"
      }
      "create_material" -> {
        val name = p.optString("name", "AI Material").trim().ifEmpty { "AI Material" }
        val color = com.example.engine.aiconnect.PolyforgeAiToolBridge.parseHexColorRgb(p.optString("color", "#00D4E6"))
        val metal = p.optDouble("metallic", 0.2).toFloat().coerceIn(0f, 1f)
        val rough = p.optDouble("roughness", 0.4).toFloat().coerceIn(0f, 1f)
        val cur = _uiState.value.sceneData
        pushUndoSnapshot(cur)
        val matId = "mat_ai_${UUID.randomUUID().toString().take(6)}"
        val mat = MaterialData(id = matId, name = name, baseColor = color, metallic = metal, roughness = rough)
        _uiState.update { it.copy(sceneData = cur.copy(materials = cur.materials + (matId to mat)), activeMaterialId = matId) }
        "Created material '$name' (undoable)"
      }
      "assign_material" -> {
        val obj = findSceneObjectByTarget(p.optString("target", "selected")) ?: return "Target object not found"
        val matName = p.optString("materialName", "")
        val mat = _uiState.value.sceneData.materials.values.firstOrNull { it.name.equals(matName, true) || it.id == matName }
          ?: _uiState.value.activeMaterial
          ?: return "Material not found"
        selectObject(obj.id)
        assignMaterialToSelected(mat.id)
        "Assigned '${mat.name}' to '${obj.name}' (undoable)"
      }
      "add_camera" -> {
        addCamera()
        val camId = _uiState.value.selectedObjectId
        if (camId != null) {
          val name = p.optString("name", "").trim()
          if (name.isNotEmpty()) renameObject(camId, name)
          val camObj = _uiState.value.sceneData.findObject(camId)
          if (camObj != null) {
            val fl = p.optDouble("focalLengthMm", camObj.effectiveCamera.focalLengthMm.toDouble()).toFloat().coerceIn(12f, 200f)
            updateCameraSettings(camId, camObj.effectiveCamera.copy(focalLengthMm = fl, fovDeg = CameraSettings.fovFromFocalLength(fl)))
            if (p.has("pos") || p.has("rot")) {
              updateObjectTransform(camId, camObj.transform.copy(
                position = jsonArrToVec3(p.optJSONArray("pos"), camObj.transform.position),
                rotationDeg = jsonArrToVec3(p.optJSONArray("rot"), camObj.transform.rotationDeg),
              ))
            }
          }
        }
        "Added camera (undoable)"
      }
      "set_camera" -> {
        val target = findSceneObjectByTarget(p.optString("target", "Camera"))
          ?: _uiState.value.sceneData.cameras().firstOrNull()
          ?: return "No camera found in scene"
        pushUndoSnapshot(_uiState.value.sceneData)
        val fl = p.optDouble("focalLengthMm", target.effectiveCamera.focalLengthMm.toDouble()).toFloat().coerceIn(12f, 200f)
        updateCameraSettings(target.id, target.effectiveCamera.copy(focalLengthMm = fl, fovDeg = CameraSettings.fovFromFocalLength(fl)))
        if (p.has("pos") || p.has("rot")) {
          updateObjectTransform(target.id, target.transform.copy(
            position = jsonArrToVec3(p.optJSONArray("pos"), target.transform.position),
            rotationDeg = jsonArrToVec3(p.optJSONArray("rot"), target.transform.rotationDeg),
          ))
        }
        "Updated camera '${target.name}' (undoable)"
      }
      "add_light" -> {
        val typeStr = p.optString("lightType", "POINT").uppercase(java.util.Locale.US)
        val type = runCatching { LightType.valueOf(typeStr) }.getOrDefault(LightType.POINT)
        addLight(type)
        val lightId = _uiState.value.selectedObjectId
        val lightObj = _uiState.value.sceneData.findObject(lightId)
        if (lightId != null && lightObj != null) {
          val intensity = p.optDouble("intensity", lightObj.effectiveLight.intensity.toDouble()).toFloat().coerceIn(0f, 12f)
          val rgb = if (p.has("color")) com.example.engine.aiconnect.PolyforgeAiToolBridge.parseHexColorRgb(p.optString("color")) else lightObj.effectiveLight.colorRgb
          updateLightSettings(lightId, lightObj.effectiveLight.copy(intensity = intensity, colorRgb = floatArrayOf(rgb[0], rgb[1], rgb[2])))
          if (p.has("pos")) {
            updateObjectTransform(lightId, lightObj.transform.copy(position = jsonArrToVec3(p.optJSONArray("pos"), lightObj.transform.position)))
          }
        }
        "Added ${type.label} light (undoable)"
      }
      "add_keyframe" -> {
        val obj = findSceneObjectByTarget(p.optString("target", "selected")) ?: return "Target object not found"
        val frame = p.optInt("frame", _uiState.value.currentFrame.toInt())
        selectObject(obj.id)
        scrubFrame(frame.toFloat())
        addOrUpdateKeyframe()
        "Added keyframe for '${obj.name}' at frame $frame (undoable)"
      }
      "create_scene" -> {
        createNewSceneSlot()
        val name = p.optString("name", "").trim()
        if (name.isNotEmpty()) renameSceneSlot(_uiState.value.activeSceneId, name)
        "Created new scene slot '${name.ifEmpty { _uiState.value.activeSceneSlot?.name ?: "Scene" }}'"
      }
      "rename_object" -> {
        val obj = findSceneObjectByTarget(p.optString("target", "selected")) ?: return "Target object not found"
        val newName = p.optString("newName", "").trim().ifEmpty { return "New name cannot be empty" }
        renameObject(obj.id, newName)
        "Renamed '${obj.name}' → '$newName' (undoable)"
      }
      "duplicate_object" -> {
        val obj = findSceneObjectByTarget(p.optString("target", "selected")) ?: return "Target object not found"
        duplicateObject(obj.id)
        "Duplicated '${obj.name}' (undoable)"
      }
      "delete_object" -> {
        val obj = findSceneObjectByTarget(p.optString("target", "selected")) ?: return "Target object not found"
        deleteObject(obj.id)
        "Deleted '${obj.name}' (tap Undo to restore)"
      }
      "list_assets" -> {
        val count = _uiState.value.assetEntries.size
        "Asset library currently tracks $count cached asset(s)."
      }
      else -> "Unsupported tool ignored"
    }
  }

  // ==================== STEP 24–27 WORKSPACE, MULTI-EDITOR & DESKTOP MODE ====================

  fun selectWorkspace(workspace: com.example.engine.workspace.WorkspaceType, isWideScreen: Boolean = false) {
    _uiState.update { st ->
      val cfg = st.workspaceConfigs[workspace] ?: com.example.engine.workspace.WorkspaceManager.defaultConfig(workspace, isWideScreen)
      val nextInspectorTab = when (workspace) {
        com.example.engine.workspace.WorkspaceType.LAYOUT -> InspectorTab.OUTLINER
        com.example.engine.workspace.WorkspaceType.MODELING -> InspectorTab.EDIT
        com.example.engine.workspace.WorkspaceType.SCULPTING -> InspectorTab.SCULPT
        com.example.engine.workspace.WorkspaceType.UV_EDITING -> InspectorTab.MATERIAL
        com.example.engine.workspace.WorkspaceType.SHADING -> InspectorTab.MATERIAL
        com.example.engine.workspace.WorkspaceType.ANIMATION -> InspectorTab.ANIMATION
        com.example.engine.workspace.WorkspaceType.RIGGING -> InspectorTab.RIG
        com.example.engine.workspace.WorkspaceType.RENDERING -> InspectorTab.CAMERA_LIGHT
        com.example.engine.workspace.WorkspaceType.COMPOSITING -> InspectorTab.CAMERA_LIGHT
        com.example.engine.workspace.WorkspaceType.VIDEO_EDITING -> InspectorTab.ANIMATION
      }
      val nextSculpt = if (workspace == com.example.engine.workspace.WorkspaceType.SCULPTING) {
        st.sculptSettings.copy(enabled = true)
      } else {
        st.sculptSettings.copy(enabled = false)
      }
      val nextSelMode = if (workspace == com.example.engine.workspace.WorkspaceType.MODELING && st.selectionMode == SelectionMode.OBJECT) {
        SelectionMode.FACE
      } else {
        st.selectionMode
      }
      st.copy(
        activeWorkspace = workspace,
        workspaceConfigs = st.workspaceConfigs + (workspace to cfg),
        settings = st.settings.copy(shadingMode = cfg.shadingMode),
        inspectorTab = nextInspectorTab,
        isTimelineOpen = cfg.showBottomTimeline || st.isTimelineOpen && workspace == com.example.engine.workspace.WorkspaceType.ANIMATION,
        sculptSettings = nextSculpt,
        selectionMode = nextSelMode,
        statusBanner = "Workspace: ${workspace.label}",
      )
    }
    showStatus("Workspace: ${workspace.label}")
  }

  fun updateActiveWorkspaceConfig(transform: (com.example.engine.workspace.WorkspaceLayoutConfig) -> com.example.engine.workspace.WorkspaceLayoutConfig) {
    _uiState.update { st ->
      val current = st.activeWorkspaceConfig
      val updated = transform(current)
      st.copy(workspaceConfigs = st.workspaceConfigs + (st.activeWorkspace to updated))
    }
  }

  fun setWorkspacePrimaryEditor(editor: com.example.engine.workspace.EditorType) =
    updateActiveWorkspaceConfig { it.copy(primaryEditor = editor) }

  fun setWorkspaceSecondaryEditor(editor: com.example.engine.workspace.EditorType?) =
    updateActiveWorkspaceConfig { it.copy(secondaryEditor = editor, secondaryCollapsed = false, maximizedEditor = null) }

  fun setWorkspaceSplitOrientation(orientation: com.example.engine.workspace.SplitOrientation) =
    updateActiveWorkspaceConfig { it.copy(splitOrientation = orientation) }

  fun setWorkspaceSplitFraction(fraction: Float) =
    updateActiveWorkspaceConfig { it.copy(splitFraction = fraction.coerceIn(0.22f, 0.78f)) }

  fun toggleWorkspaceSecondaryCollapsed() =
    updateActiveWorkspaceConfig { it.copy(secondaryCollapsed = !it.secondaryCollapsed) }

  fun toggleMaximizeEditor(editor: com.example.engine.workspace.EditorType) =
    updateActiveWorkspaceConfig {
      it.copy(maximizedEditor = if (it.maximizedEditor == editor) null else editor)
    }

  fun setWorkspacePropertiesSubTab(tab: com.example.engine.workspace.PropertiesSubTab) =
    updateActiveWorkspaceConfig { it.copy(propertiesSubTab = tab) }

  fun setWorkspacePanelVisibility(leftToolbar: Boolean? = null, rightPanel: Boolean? = null, bottomTimeline: Boolean? = null) {
    _uiState.update { st ->
      val cfg = st.activeWorkspaceConfig
      val nextCfg = cfg.copy(
        leftToolbarVisible = leftToolbar ?: cfg.leftToolbarVisible,
        rightPanelVisible = rightPanel ?: cfg.rightPanelVisible,
        showBottomTimeline = bottomTimeline ?: cfg.showBottomTimeline,
      )
      st.copy(
        workspaceConfigs = st.workspaceConfigs + (st.activeWorkspace to nextCfg),
        isInspectorOpen = rightPanel ?: st.isInspectorOpen,
        isTimelineOpen = bottomTimeline ?: st.isTimelineOpen,
      )
    }
  }

  fun setRightPanelWidthDp(widthDp: Float) =
    updateActiveWorkspaceConfig { it.copy(rightPanelWidthDp = widthDp.coerceIn(190f, 440f)) }

  fun loadWorkspaceLayouts(context: Context, isWideScreen: Boolean) {
    val (active, configs) = com.example.engine.workspace.WorkspaceManager.loadFromStorage(context, isWideScreen)
    val names = com.example.engine.workspace.WorkspaceManager.listNamedLayouts(context)
    _uiState.update { it.copy(activeWorkspace = active, workspaceConfigs = configs, savedLayoutNames = names) }
  }

  fun saveWorkspaceLayouts(context: Context) {
    val st = _uiState.value
    val ok = com.example.engine.workspace.WorkspaceManager.saveToStorage(context, st.activeWorkspace, st.workspaceConfigs)
    showStatus(if (ok) "Workspace layout saved" else "Failed to save layout")
  }

  fun saveNamedWorkspaceLayout(context: Context, name: String) {
    val clean = name.trim().ifBlank { "Custom Layout" }
    val st = _uiState.value
    val ok = com.example.engine.workspace.WorkspaceManager.saveNamedLayout(context, clean, st.activeWorkspace, st.workspaceConfigs)
    val names = com.example.engine.workspace.WorkspaceManager.listNamedLayouts(context)
    _uiState.update { it.copy(savedLayoutNames = names, showSaveLayoutDialog = false) }
    showStatus(if (ok) "Saved layout \"$clean\"" else "Could not save layout")
  }

  fun loadNamedWorkspaceLayout(context: Context, name: String, isWideScreen: Boolean) {
    val loaded = com.example.engine.workspace.WorkspaceManager.loadNamedLayout(context, name, isWideScreen)
    if (loaded != null) {
      val (active, configs) = loaded
      _uiState.update { it.copy(activeWorkspace = active, workspaceConfigs = configs) }
      showStatus("Restored layout \"$name\"")
    } else {
      showStatus("Layout \"$name\" could not be loaded")
    }
  }

  fun deleteNamedWorkspaceLayout(context: Context, name: String) {
    com.example.engine.workspace.WorkspaceManager.deleteNamedLayout(context, name)
    _uiState.update { it.copy(savedLayoutNames = com.example.engine.workspace.WorkspaceManager.listNamedLayouts(context)) }
    showStatus("Deleted layout \"$name\"")
  }

  fun resetWorkspaceLayout(context: Context, isWideScreen: Boolean) {
    val st = _uiState.value
    val def = com.example.engine.workspace.WorkspaceManager.defaultConfig(st.activeWorkspace, isWideScreen)
    val nextConfigs = st.workspaceConfigs + (st.activeWorkspace to def)
    com.example.engine.workspace.WorkspaceManager.saveToStorage(context, st.activeWorkspace, nextConfigs)
    _uiState.update {
      it.copy(
        workspaceConfigs = nextConfigs,
        settings = it.settings.copy(shadingMode = def.shadingMode),
        isTimelineOpen = def.showBottomTimeline,
      )
    }
    showStatus("Reset ${st.activeWorkspace.label} layout")
  }

  fun setShowSaveLayoutDialog(show: Boolean) = _uiState.update { it.copy(showSaveLayoutDialog = show) }
  fun setShowCommandSearchDialog(show: Boolean) = _uiState.update { it.copy(showCommandSearchDialog = show) }
  fun setContextMenuAt(pos: Pair<Float, Float>?) = _uiState.update { it.copy(showContextMenuAt = pos) }

  // Viewport / Desktop Mode Controls
  fun setInterfaceMode(mode: com.example.engine.scene.InterfaceMode) {
    _uiState.update { it.copy(settings = it.settings.copy(interfaceMode = mode)) }
    showStatus("Interface: ${mode.label}")
  }

  fun setAutoRotateLandscape(enabled: Boolean) {
    _uiState.update { it.copy(settings = it.settings.copy(autoRotateLandscapeInDesktop = enabled)) }
  }

  fun toggleViewportProjection() {
    _uiState.update { st ->
      val next = if (st.settings.viewportProjection == com.example.engine.scene.ViewportProjectionMode.PERSPECTIVE) {
        com.example.engine.scene.ViewportProjectionMode.ORTHOGRAPHIC
      } else {
        com.example.engine.scene.ViewportProjectionMode.PERSPECTIVE
      }
      st.copy(settings = st.settings.copy(viewportProjection = next), statusBanner = "${next.label} View")
    }
    showStatus("${_uiState.value.settings.viewportProjection.label} View")
  }

  fun setTransformSpace(space: com.example.engine.scene.TransformSpace) {
    _uiState.update { it.copy(settings = it.settings.copy(transformSpace = space)) }
    showStatus("Transform Space: ${space.label}")
  }

  fun setSnapMode(mode: com.example.engine.scene.SnapMode) {
    _uiState.update {
      it.copy(settings = it.settings.copy(snapMode = mode, snapToGrid = mode != com.example.engine.scene.SnapMode.OFF))
    }
    showStatus("Snap: ${mode.label}")
  }

  fun toggleBoxSelectMode() {
    _uiState.update { it.copy(isBoxSelectActive = !it.isBoxSelectActive, boxSelectRect = null) }
    showStatus(if (_uiState.value.isBoxSelectActive) "Box Select: Drag in viewport" else "Box Select off")
  }

  fun setBoxSelectRect(rect: FloatArray?) = _uiState.update { it.copy(boxSelectRect = rect) }

  fun selectObjectsInBox(ids: Set<String>) {
    _uiState.update {
      it.copy(
        selectedObjectIds = ids,
        selectedObjectId = ids.firstOrNull(),
        isBoxSelectActive = false,
        boxSelectRect = null,
      )
    }
    showStatus(if (ids.isEmpty()) "No objects in box" else "Selected ${ids.size} object(s)")
  }

  fun deselectAll() {
    _uiState.update {
      it.copy(
        selectedObjectId = null,
        selectedObjectIds = emptySet(),
        selectedVertices = emptySet(),
        selectedEdges = emptySet(),
        selectedFaces = emptySet(),
      )
    }
    showStatus("Deselected all")
  }

  fun toggleObjectInMultiSelection(objectId: String?) {
    if (objectId == null) { deselectAll(); return }
    _uiState.update { st ->
      val next = if (objectId in st.selectedObjectIds) st.selectedObjectIds - objectId else st.selectedObjectIds + objectId
      st.copy(selectedObjectIds = next, selectedObjectId = next.lastOrNull())
    }
  }

  fun resetCursor3D() {
    _uiState.update { it.copy(settings = it.settings.copy(cursor3DPos = Vec3.ZERO)) }
    showStatus("3D Cursor reset to origin")
  }

  fun setCursor3DToSelected() {
    val obj = _uiState.value.selectedObject ?: return
    _uiState.update { it.copy(settings = it.settings.copy(cursor3DPos = obj.transform.position)) }
    showStatus("3D Cursor snapped to ${obj.name}")
  }

  fun toggleTabEditMode() {
    val cur = _uiState.value.selectionMode
    val next = if (cur == SelectionMode.OBJECT) SelectionMode.FACE else SelectionMode.OBJECT
    setSelectionMode(next)
    showStatus(if (next == SelectionMode.OBJECT) "Object Mode" else "Edit Mode (Face)")
  }

  fun deleteSelectedObjectShortcut() {
    val ids = _uiState.value.selectedObjectIds.ifEmpty { setOfNotNull(_uiState.value.selectedObjectId) }
    if (ids.isEmpty()) return
    pushUndoSnapshot(_uiState.value.sceneData)
    _uiState.update { st ->
      val removeSet = ids.flatMap { st.sceneData.subtreeIds(it) }.toSet()
      val nextObjs = st.sceneData.objects.filterNot { it.id in removeSet }
      st.copy(
        sceneData = st.sceneData.copy(objects = nextObjs),
        selectedObjectId = null,
        selectedObjectIds = emptySet(),
        hasUnsavedChanges = true,
      )
    }
    showStatus("Deleted ${ids.size} object(s) (Ctrl+Z to undo)")
  }

  // Outliner Enhancements
  fun toggleObjectHideFromRender(objectId: String) {
    pushUndoSnapshot(_uiState.value.sceneData)
    _uiState.update { st ->
      st.copy(
        sceneData = SceneManager.toggleObjectHideFromRender(st.sceneData, objectId),
        hasUnsavedChanges = true,
      )
    }
  }

  fun toggleCollectionExpanded(collectionId: String) {
    _uiState.update { st ->
      val nextSlots = st.sceneSlots.map { slot ->
        if (slot.id != st.activeSceneId) slot
        else slot.copy(collections = slot.collections.map { if (it.id == collectionId) it.copy(expanded = !it.expanded) else it })
      }
      st.copy(sceneSlots = nextSlots)
    }
  }

  fun createNestedCollection(parentCollectionId: String? = null, name: String? = null) {
    _uiState.update { st ->
      val slot = st.activeSceneSlot ?: return@update st
      val nextIdx = slot.collections.size + 1
      val newCol = SceneCollection(
        name = name?.trim()?.ifBlank { "Collection $nextIdx" } ?: "Collection $nextIdx",
        parentCollectionId = parentCollectionId,
      )
      val nextSlots = st.sceneSlots.map {
        if (it.id == slot.id) it.copy(collections = it.collections + newCol) else it
      }
      st.copy(sceneSlots = nextSlots, hasUnsavedChanges = true)
    }
    showStatus(if (parentCollectionId != null) "Created sub-collection" else "Created collection")
  }

  // Real Mesh Modifiers
  fun setPendingModifierAxis(axis: com.example.engine.modeling.MirrorAxis) =
    _uiState.update { it.copy(pendingModifierAxis = axis) }

  fun applyModifier(kind: com.example.engine.modeling.ModifierKind) {
    val obj = _uiState.value.selectedObject
    if (obj == null || obj.type != ObjectType.MESH) {
      showStatus("Select a mesh object first")
      return
    }
    val params = com.example.engine.modeling.ModifierParams(mirrorAxis = _uiState.value.pendingModifierAxis)
    val res = com.example.engine.modeling.MeshModifiers.apply(obj, kind, params)
    res.onSuccess { updated ->
      pushUndoSnapshot(_uiState.value.sceneData)
      _uiState.update { st ->
        st.copy(
          sceneData = st.sceneData.copy(objects = st.sceneData.objects.map { if (it.id == updated.id) updated else it }),
          hasUnsavedChanges = true,
        )
      }
      showStatus("Applied ${kind.label} (${updated.triangleCount} tris)")
    }.onFailure { err ->
      showStatus(err.message ?: "Modifier failed")
    }
  }

  // Real UV Editing transforms on selected mesh
  fun transformSelectedUvs(op: String) {
    val obj = _uiState.value.selectedObject
    if (obj == null || obj.type != ObjectType.MESH || obj.primitives.isEmpty()) {
      showStatus("Select a mesh to edit UVs")
      return
    }
    pushUndoSnapshot(_uiState.value.sceneData)
    val updatedPrims = obj.primitives.map { prim ->
      val vCount = prim.vertexCount
      val srcUv = prim.uvs
      val uv = FloatArray(vCount * 2) { i ->
        val raw = srcUv?.getOrNull(i) ?: 0f
        if (raw.isFinite()) raw.coerceIn(-10000f, 10000f) else 0f
      }
      when (op) {
        "BOX_PROJECT" -> {
          for (i in 0 until vCount) {
            val px = prim.positions.getOrElse(i * 3) { 0f }
            val py = prim.positions.getOrElse(i * 3 + 1) { 0f }
            val pz = prim.positions.getOrElse(i * 3 + 2) { 0f }
            val nx = kotlin.math.abs(prim.normals.getOrElse(i * 3) { 0f })
            val ny = kotlin.math.abs(prim.normals.getOrElse(i * 3 + 1) { 1f })
            val nz = kotlin.math.abs(prim.normals.getOrElse(i * 3 + 2) { 0f })
            when {
              ny >= nx && ny >= nz -> { uv[i * 2] = px * 0.5f + 0.5f; uv[i * 2 + 1] = pz * 0.5f + 0.5f }
              nx >= nz -> { uv[i * 2] = pz * 0.5f + 0.5f; uv[i * 2 + 1] = py * 0.5f + 0.5f }
              else -> { uv[i * 2] = px * 0.5f + 0.5f; uv[i * 2 + 1] = py * 0.5f + 0.5f }
            }
          }
        }
        "ROTATE_90" -> {
          for (i in 0 until vCount) {
            val u = uv[i * 2] - 0.5f
            val v = uv[i * 2 + 1] - 0.5f
            uv[i * 2] = -v + 0.5f
            uv[i * 2 + 1] = u + 0.5f
          }
        }
        "FLIP_U" -> {
          for (i in 0 until vCount) uv[i * 2] = 1f - uv[i * 2]
        }
        "FLIP_V" -> {
          for (i in 0 until vCount) uv[i * 2 + 1] = 1f - uv[i * 2 + 1]
        }
        "SCALE_UP" -> {
          for (i in 0 until vCount) {
            uv[i * 2] = (uv[i * 2] - 0.5f) * 1.25f + 0.5f
            uv[i * 2 + 1] = (uv[i * 2 + 1] - 0.5f) * 1.25f + 0.5f
          }
        }
        "SCALE_DOWN" -> {
          for (i in 0 until vCount) {
            uv[i * 2] = (uv[i * 2] - 0.5f) * 0.8f + 0.5f
            uv[i * 2 + 1] = (uv[i * 2 + 1] - 0.5f) * 0.8f + 0.5f
          }
        }
      }
      // Never persist NaN / Infinity into a mesh: the UV editor and GPU vertex
      // attribute path both consume these values on subsequent frames.
      for (i in uv.indices) {
        uv[i] = if (uv[i].isFinite()) uv[i].coerceIn(-10000f, 10000f) else 0f
      }
      prim.copy(id = "${prim.id}_uv_${UUID.randomUUID().toString().take(8)}", uvs = uv)
    }
    _uiState.update { st ->
      st.copy(
        sceneData = st.sceneData.copy(objects = st.sceneData.objects.map { if (it.id == obj.id) it.copy(primitives = updatedPrims) else it }),
        hasUnsavedChanges = true,
      )
    }
    showStatus("UV updated: $op")
  }

  // Real Image Import as Editable Plane / Modeling Reference (using existing ImageImportEngine)
  fun importImageFromUri(context: Context, uri: Uri, mode: com.example.engine.scene.ImageImportMode) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      showStatus("Importing ${mode.label}…")
      val result = withContext(Dispatchers.IO) {
        com.example.engine.universal.ImageImportEngine.importFromUri(
          context = appCtx,
          uri = uri,
          options = com.example.engine.universal.ImageImportOptions(
            mode = mode,
            opacity = if (mode == com.example.engine.scene.ImageImportMode.REFERENCE) 0.75f else 1.0f,
          ),
        )
      }
      when (result) {
        is com.example.engine.universal.ImageImportResult.Success -> {
          pushUndoSnapshot(_uiState.value.sceneData)
          _uiState.update { st ->
            val sd = st.sceneData
            st.copy(
              sceneData = sd.copy(
                objects = sd.objects + result.sceneObject,
                materials = sd.materials + (result.material.id to result.material),
                textures = sd.textures + (result.texture.id to result.texture),
              ),
              selectedObjectId = result.sceneObject.id,
              selectedObjectIds = setOf(result.sceneObject.id),
              activeMaterialId = result.material.id,
              hasUnsavedChanges = true,
            )
          }
          showStatus("Imported ${mode.label}: ${result.fileName} (${result.decodedWidth}×${result.decodedHeight})")
        }
        is com.example.engine.universal.ImageImportResult.Error -> {
          _uiState.update { it.copy(errorDialogMessage = result.message) }
        }
      }
    }
  }

  fun updateSelectedImagePlaneOpacity(opacity: Float) {
    val obj = _uiState.value.selectedObject ?: return
    val ip = obj.imagePlaneSettings ?: return
    val safeOpacity = opacity.coerceIn(0.05f, 1.0f)
    val matId = obj.materialId
    _uiState.update { st ->
      val sd = st.sceneData
      val nextMats = if (matId != null && sd.materials.containsKey(matId)) {
        val m = sd.materials.getValue(matId)
        val c = m.baseColor.copyOf().also { if (it.size >= 4) it[3] = safeOpacity }
        sd.materials + (matId to m.copy(baseColor = c, alphaMode = if (safeOpacity < 0.99f || ip.hasAlpha) AlphaMode.BLEND else AlphaMode.OPAQUE))
      } else sd.materials
      val nextObjs = sd.objects.map {
        if (it.id == obj.id) it.copy(imagePlaneSettings = ip.copy(opacity = safeOpacity)) else it
      }
      st.copy(sceneData = sd.copy(objects = nextObjs, materials = nextMats), hasUnsavedChanges = true)
    }
  }

  fun setQualityPreset(preset: com.example.engine.device.QualityPreset) {
    _uiState.update { st ->
      val nextSettings = st.settings.copy(qualityPreset = preset)
      val nextAdaptive = com.example.engine.device.AdaptivePerformanceEngine.computeProfile(
        hardware = st.deviceHardwareProfile,
        preset = preset,
        measuredFps = st.renderFps.takeIf { it > 0 } ?: 60,
      )
      st.copy(settings = nextSettings, adaptivePerformanceProfile = nextAdaptive)
    }
    showStatus("Quality: ${preset.label}")
  }

  fun setAdaptivePerformanceEnabled(enabled: Boolean) {
    _uiState.update { st ->
      val nextSettings = st.settings.copy(adaptivePerformanceEnabled = enabled)
      val nextAdaptive = com.example.engine.device.AdaptivePerformanceEngine.computeProfile(
        hardware = st.deviceHardwareProfile,
        preset = st.settings.qualityPreset,
        thermalOverride = if (enabled) null else com.example.engine.device.ThermalLevel.NONE,
        memoryCritical = if (enabled) com.example.engine.device.AdaptivePerformanceEngine.isMemoryPressureActive() else false,
        measuredFps = if (enabled) (st.renderFps.takeIf { it > 0 } ?: 60) else 60,
      )
      st.copy(settings = nextSettings, adaptivePerformanceProfile = nextAdaptive)
    }
  }

  fun refreshDeviceDiagnostics(context: Context) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val hw = withContext(Dispatchers.IO) { com.example.engine.device.DeviceCapabilityEngine.detect(appCtx) }
      _uiState.update { st ->
        st.copy(
          deviceHardwareProfile = hw,
          adaptivePerformanceProfile = com.example.engine.device.AdaptivePerformanceEngine.computeProfile(
            hardware = hw,
            preset = st.settings.qualityPreset,
            measuredFps = st.renderFps.takeIf { it > 0 } ?: 60,
          ),
        )
      }
      showStatus("Device diagnostics refreshed")
    }
  }

  private fun recomputeAdaptiveProfile(
    memoryCritical: Boolean = com.example.engine.device.AdaptivePerformanceEngine.isMemoryPressureActive(),
    measuredFps: Int? = null,
  ) {
    _uiState.update { st ->
      val fps = measuredFps ?: st.renderFps.takeIf { it > 0 } ?: 60
      val nextAdaptive = if (st.settings.adaptivePerformanceEnabled) {
        com.example.engine.device.AdaptivePerformanceEngine.computeProfile(
          hardware = st.deviceHardwareProfile,
          preset = st.settings.qualityPreset,
          memoryCritical = memoryCritical,
          measuredFps = fps,
        )
      } else {
        com.example.engine.device.AdaptivePerformanceEngine.computeProfile(
          hardware = st.deviceHardwareProfile,
          preset = st.settings.qualityPreset,
          thermalOverride = com.example.engine.device.ThermalLevel.NONE,
          memoryCritical = false,
          measuredFps = 60,
        )
      }
      st.copy(adaptivePerformanceProfile = nextAdaptive)
    }
  }

  private fun ensurePowerEngineManager(
    context: Context,
  ): com.example.engine.power.PowerEngineConnectionManager {
    powerEngineManager?.let { return it }
    val manager = com.example.engine.power.PowerEngineConnectionManager(
      context = context.applicationContext,
      initialConfig = com.example.engine.power.PowerEngineEndpointConfig.UNCONFIGURED,
    )
    powerEngineManager = manager
    powerEngineCollectJob?.cancel()
    powerEngineCollectJob = viewModelScope.launch {
      manager.state.collect { snap ->
        _uiState.update { it.copy(powerEngineSnapshot = snap) }
      }
    }
    return manager
  }

  /**
   * Configures the real companion POLYFORGE POWER ENGINE endpoint (package name, service
   * class name, and allowed SHA-256 signing certificate fingerprint) once available.
   */
  fun configurePowerEngineEndpoint(
    context: Context,
    config: com.example.engine.power.PowerEngineEndpointConfig,
  ) {
    ensurePowerEngineManager(context).updateEndpointConfig(config)
  }

  fun connectPowerEngine(context: Context) {
    ensurePowerEngineManager(context).connect(manual = true)
  }

  fun disconnectPowerEngine() {
    powerEngineManager?.disconnect()
  }

  fun refreshPowerEngineTelemetry() {
    powerEngineManager?.refreshTelemetry()
  }

  fun requestPowerEngineProfile(profileId: String) {
    val manager = powerEngineManager
    if (manager == null) {
      showStatus("Power Engine is not connected")
      return
    }
    manager.requestPerformanceProfile(profileId) { _, msg ->
      showStatus(msg)
    }
  }

  // =========================================================================
  // STEPS 29-34 — MODELING, NON-DESTRUCTIVE MODIFIERS, UV MAPS, SCULPT MASK
  // =========================================================================

  private val modifierBasePrimitives = mutableMapOf<String, List<MeshPrimitive>>()
  private val sculptVertexMasks = mutableMapOf<String, FloatArray>()

  fun addStackModifier(kind: com.example.engine.modeling.StackModifierKind) {
    val obj = _uiState.value.selectedObject ?: return
    if (obj.type != ObjectType.MESH || obj.primitives.isEmpty()) {
      showStatus("Select a mesh object first")
      return
    }
    modifierBasePrimitives.getOrPut(obj.id) { obj.primitives }
    val defaultTarget = _uiState.value.sceneData.objects.firstOrNull { it.id != obj.id && it.type == ObjectType.MESH }?.id
    val entry = com.example.engine.modeling.ModifierEntry(
      kind = kind,
      params = com.example.engine.modeling.StackModifierParams(
        mirrorAxis = _uiState.value.pendingModifierAxis,
        booleanTargetId = defaultTarget,
      ),
    )
    val nextStack = _uiState.value.modifierStacks[obj.id].orEmpty() + entry
    evaluateAndCommitModifierStack(obj.id, nextStack)
    showStatus("Added ${kind.label} modifier")
  }

  fun toggleStackModifier(modifierId: String) {
    val obj = _uiState.value.selectedObject ?: return
    val nextStack = _uiState.value.modifierStacks[obj.id].orEmpty().map {
      if (it.id == modifierId) it.copy(enabled = !it.enabled) else it
    }
    evaluateAndCommitModifierStack(obj.id, nextStack)
  }

  fun moveStackModifier(fromIndex: Int, toIndex: Int) {
    val obj = _uiState.value.selectedObject ?: return
    val stack = _uiState.value.modifierStacks[obj.id].orEmpty()
    val reordered = com.example.engine.modeling.ModifierStackEngine.moveModifier(stack, fromIndex, toIndex)
    evaluateAndCommitModifierStack(obj.id, reordered)
  }

  fun removeStackModifier(modifierId: String) {
    val obj = _uiState.value.selectedObject ?: return
    val nextStack = _uiState.value.modifierStacks[obj.id].orEmpty().filterNot { it.id == modifierId }
    evaluateAndCommitModifierStack(obj.id, nextStack)
  }

  fun applyStackModifierPermanently(modifierId: String) {
    val obj = _uiState.value.selectedObject ?: return
    val stack = _uiState.value.modifierStacks[obj.id].orEmpty()
    val target = stack.firstOrNull { it.id == modifierId } ?: return
    val base = modifierBasePrimitives[obj.id] ?: obj.primitives
    val evalSingle = com.example.engine.modeling.ModifierStackEngine.evaluateStack(
      basePrimitives = base,
      stack = listOf(target.copy(enabled = true, visibleInViewport = true)),
      targetLookup = { id -> _uiState.value.sceneData.findObject(id) },
    )
    pushUndoSnapshot(_uiState.value.sceneData)
    modifierBasePrimitives[obj.id] = evalSingle.primitives
    val remaining = stack.filterNot { it.id == modifierId }
    evaluateAndCommitModifierStack(obj.id, remaining)
    showStatus("Applied ${target.kind.label} permanently")
  }

  private fun evaluateAndCommitModifierStack(objectId: String, nextStack: List<com.example.engine.modeling.ModifierEntry>) {
    val state = _uiState.value
    val base = modifierBasePrimitives[objectId] ?: state.sceneData.findObject(objectId)?.primitives ?: return
    val result = com.example.engine.modeling.ModifierStackEngine.evaluateStack(
      basePrimitives = base,
      stack = nextStack,
      targetLookup = { id -> state.sceneData.findObject(id) },
    )
    if (nextStack.isEmpty()) modifierBasePrimitives.remove(objectId)
    _uiState.update { st ->
      val nextStacks = if (nextStack.isEmpty()) st.modifierStacks - objectId else st.modifierStacks + (objectId to nextStack)
      val nextObjs = st.sceneData.objects.map { o ->
        if (o.id == objectId) o.copy(primitives = result.primitives) else o
      }
      st.copy(
        modifierStacks = nextStacks,
        modifierWarnings = result.warnings,
        sceneData = st.sceneData.copy(objects = nextObjs),
        hasUnsavedChanges = true,
      )
    }
  }

  fun runLoopCut() = editSelectedPrimaryPrimitive("Loop Cut") { prim ->
    com.example.engine.modeling.AdvancedModelingOps.loopCut(prim, com.example.engine.modeling.CutAxis.Y, cuts = 1)
  }

  fun runExtrudeRegion() = editSelectedPrimaryPrimitive("Extrude Region") { prim ->
    com.example.engine.modeling.AdvancedModelingOps.extrudeRegion(prim, _uiState.value.selectedFaces, 0.28f).first
  }

  fun runSpinTool() = editSelectedPrimaryPrimitive("Spin 8x") { prim ->
    com.example.engine.modeling.AdvancedModelingOps.spinTool(prim, com.example.engine.modeling.CutAxis.Y, steps = 8, angleDeg = 360f)
  }

  fun runMeshCleanup() {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val (cleaned, removed) = com.example.engine.modeling.MeshEditingEngine.cleanupMesh(prim)
    replaceSelectedPrimaryPrimitive(cleaned, "Cleanup removed $removed degenerate/dup tris")
  }

  fun runMergeByDistance() {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val (welded, merged) = com.example.engine.modeling.MeshEditingEngine.mergeByDistance(prim, 0.01f)
    replaceSelectedPrimaryPrimitive(welded, "Merged $merged coincident vertices")
  }

  fun runRecalculateNormals() = editSelectedPrimaryPrimitive("Recalculate Normals") { prim ->
    com.example.engine.modeling.MeshEditingEngine.recalculateNormals(prim)
  }

  fun runFlipNormals() = editSelectedPrimaryPrimitive("Flip Normals") { prim ->
    com.example.engine.modeling.MeshEditingEngine.flipNormals(prim, _uiState.value.selectedFaces)
  }

  fun runValidateSelectedMesh() {
    val prim = _uiState.value.selectedObject?.primitives?.firstOrNull() ?: return
    val report = com.example.engine.modeling.AdvancedModelingOps.validateMesh(prim)
    showStatus(report.summary)
  }

  fun linkedDuplicateSelected() {
    val src = _uiState.value.selectedObject ?: return
    if (src.type != ObjectType.MESH || src.primitives.isEmpty()) return
    pushUndoSnapshot(_uiState.value.sceneData)
    val dup = src.copy(
      id = "obj_lnk_${UUID.randomUUID().toString().take(8)}",
      name = "${src.name} Linked",
      transform = src.transform.copy(position = src.transform.position + Vec3(1.2f, 0f, 0f)),
    )
    _uiState.update { st ->
      st.copy(
        sceneData = st.sceneData.copy(objects = st.sceneData.objects + dup),
        selectedObjectId = dup.id,
        selectedObjectIds = setOf(dup.id),
        hasUnsavedChanges = true,
      )
    }
    showStatus("Created linked duplicate '${dup.name}'")
  }

  private fun editSelectedPrimaryPrimitive(label: String, fn: (MeshPrimitive) -> MeshPrimitive) {
    val obj = _uiState.value.selectedObject ?: return
    if (obj.type != ObjectType.MESH || obj.primitives.isEmpty()) return
    val next = fn(obj.primitives.first())
    replaceSelectedPrimaryPrimitive(next, "$label (${next.triangleCount} tris)")
  }

  private fun replaceSelectedPrimaryPrimitive(nextPrim: MeshPrimitive, message: String) {
    val obj = _uiState.value.selectedObject ?: return
    pushUndoSnapshot(_uiState.value.sceneData)
    modifierBasePrimitives.remove(obj.id)
    _uiState.update { st ->
      st.copy(
        sceneData = st.sceneData.copy(
          objects = st.sceneData.objects.map { o ->
            if (o.id == obj.id) o.copy(primitives = listOf(nextPrim) + o.primitives.drop(1)) else o
          }
        ),
        hasUnsavedChanges = true,
      )
    }
    showStatus(message)
  }

  fun projectSelectedUvs(kind: com.example.engine.modeling.UvProjectionKind) {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val newUvs = com.example.engine.modeling.UvEditorEngine.projectUvs(prim, kind)
    val nextPrim = prim.copy(id = "${prim.id}_uv_${UUID.randomUUID().toString().take(8)}", uvs = newUvs)
    replaceSelectedPrimaryPrimitive(nextPrim, "Applied ${kind.label}")
  }

  fun packSelectedUvs() {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val uvs = prim.uvs ?: return
    val packed = com.example.engine.modeling.UvEditorEngine.packUvIslands(prim, uvs, 0.025f)
    replaceSelectedPrimaryPrimitive(prim.copy(id = "${prim.id}_pk_${UUID.randomUUID().toString().take(8)}", uvs = packed), "Packed UV islands")
  }

  fun stitchSelectedUvs() {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val uvs = prim.uvs ?: return
    val (stitched, count) = com.example.engine.modeling.UvEditorEngine.stitchUvs(uvs, _uiState.value.selectedVertices)
    replaceSelectedPrimaryPrimitive(prim.copy(id = "${prim.id}_st_${UUID.randomUUID().toString().take(8)}", uvs = stitched), "Stitched $count UV verts")
  }

  fun createUvMap() {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val currentUvs = prim.uvs ?: FloatArray(prim.vertexCount * 2)
    val existing = _uiState.value.uvMapSets[obj.id] ?: com.example.engine.modeling.UvMapSet(
      activeMap = "UVMap",
      maps = mapOf("UVMap" to currentUvs.copyOf()),
    )
    val nextSet = existing.createMap("UVMap_${existing.maps.size + 1}", currentUvs)
    _uiState.update { it.copy(uvMapSets = it.uvMapSets + (obj.id to nextSet)) }
    showStatus("Created UV map '${nextSet.activeMap}'")
  }

  fun switchUvMap(mapName: String) {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val existing = _uiState.value.uvMapSets[obj.id] ?: return
    val targetUvs = existing.maps[mapName] ?: return
    val saved = existing.copy(
      activeMap = mapName,
      maps = existing.maps + (existing.activeMap to (prim.uvs?.copyOf() ?: FloatArray(prim.vertexCount * 2))),
    )
    _uiState.update { st ->
      st.copy(
        uvMapSets = st.uvMapSets + (obj.id to saved),
        sceneData = st.sceneData.copy(
          objects = st.sceneData.objects.map { o ->
            if (o.id == obj.id) o.copy(primitives = listOf(prim.copy(id = "${prim.id}_sw_${UUID.randomUUID().toString().take(6)}", uvs = targetUvs.copyOf())) + o.primitives.drop(1)) else o
          }
        ),
      )
    }
  }

  fun voxelRemeshSelectedForSculpt() {
    val obj = _uiState.value.selectedObject ?: return
    if (obj.type != ObjectType.MESH || obj.primitives.isEmpty()) return
    val prim = obj.primitives.first()
    val remeshed = SculptEngine.voxelRemesh(prim, 0.22f)
    replaceSelectedPrimaryPrimitive(remeshed, "Voxel remesh: ${remeshed.vertexCount} verts • ${remeshed.triangleCount} tris")
  }

  fun invertSculptMask() {
    val obj = _uiState.value.selectedObject ?: return
    val prim = obj.primitives.firstOrNull() ?: return
    val next = SculptEngine.invertMask(sculptVertexMasks[obj.id], prim.vertexCount)
    sculptVertexMasks[obj.id] = next
    _uiState.update { it.copy(sculptMaskedCount = next.count { v -> v > 0.05f }) }
    showStatus("Inverted sculpt mask")
  }

  fun clearSculptMask() {
    val obj = _uiState.value.selectedObject ?: return
    sculptVertexMasks.remove(obj.id)
    _uiState.update { it.copy(sculptMaskedCount = 0) }
    showStatus("Cleared sculpt mask")
  }

  // =========================================================================
  // STEPS 36–40: GEO NODES, PROCEDURAL, MATERIAL LIBRARY, RIGGING, ANIMATION
  // =========================================================================

  private var keyframeClipboard: com.example.engine.animation.KeyframeClipboard? = null

  // --- Step 36: Geometry Nodes ---
  fun openGeometryNodes(context: Context? = null) {
    if (context != null && _uiState.value.geoSavedGroups.isEmpty()) {
      runCatching {
        val f = File(context.filesDir, "geo_node_groups.json")
        if (f.exists()) {
          val loaded = com.example.engine.geonodes.GeometryNodesEngine.deserializeGroupsFromJson(f.readText())
          if (loaded.isNotEmpty()) _uiState.update { it.copy(geoSavedGroups = loaded) }
        }
      }
    }
    val st = _uiState.value
    val input = st.selectedObject?.primitives.orEmpty()
    val eval = com.example.engine.geonodes.GeometryNodesEngine.evaluate(st.geoNodeGraph, input, st.geoSavedGroups)
    _uiState.update { it.copy(showGeometryNodes = true, geoEvalResult = eval, geoNodeError = null) }
  }

  fun closeGeometryNodes() = _uiState.update { it.copy(showGeometryNodes = false) }

  fun addGeoNode(type: com.example.engine.geonodes.GeoNodeType) {
    val st = _uiState.value
    val offset = (st.geoNodeGraph.nodes.size % 6) * 28f
    val node = com.example.engine.geonodes.GeoNode(type = type, x = 180f + offset, y = 70f + offset)
    updateGeoGraph { it.copy(nodes = it.nodes + node) }
  }

  fun moveGeoNode(nodeId: String, dx: Float, dy: Float) {
    _uiState.update { s ->
      s.copy(
        geoNodeGraph = s.geoNodeGraph.copy(
          nodes = s.geoNodeGraph.nodes.map { n -> if (n.id == nodeId) n.copy(x = n.x + dx, y = n.y + dy) else n }
        )
      )
    }
  }

  fun deleteGeoNode(nodeId: String) {
    updateGeoGraph { g ->
      g.copy(
        nodes = g.nodes.filter {
          it.id != nodeId ||
            it.type == com.example.engine.geonodes.GeoNodeType.GROUP_INPUT ||
            it.type == com.example.engine.geonodes.GeoNodeType.GROUP_OUTPUT
        },
        connections = g.connections.filter { it.fromNodeId != nodeId && it.toNodeId != nodeId },
      )
    }
  }

  fun duplicateGeoNode(nodeId: String) {
    val (next, _) = com.example.engine.geonodes.GeometryNodesEngine.duplicateNode(_uiState.value.geoNodeGraph, nodeId)
    updateGeoGraph { next }
  }

  fun updateGeoNode(nodeId: String, transform: (com.example.engine.geonodes.GeoNode) -> com.example.engine.geonodes.GeoNode) {
    updateGeoGraph { g -> g.copy(nodes = g.nodes.map { if (it.id == nodeId) transform(it) else it }) }
  }

  fun connectGeoSockets(fromNodeId: String, fromSocket: String, toNodeId: String, toSocket: String) {
    val (next, err) = com.example.engine.geonodes.GeometryNodesEngine.connectSockets(_uiState.value.geoNodeGraph, fromNodeId, fromSocket, toNodeId, toSocket)
    if (err != null) {
      _uiState.update { it.copy(geoNodeError = err) }
      return
    }
    _uiState.update { it.copy(geoNodeError = null) }
    updateGeoGraph { next }
  }

  fun disconnectGeoInput(toNodeId: String, toSocket: String) {
    updateGeoGraph { g -> g.copy(connections = g.connections.filterNot { it.toNodeId == toNodeId && it.toSocket == toSocket }) }
  }

  fun loadGeoScatterPreset() {
    updateGeoGraph { com.example.engine.geonodes.GeoNodeGraph.scatterPreset() }
    showStatus("Loaded Face Scatter geometry node preset")
  }

  fun saveGeoNodeGroup(context: Context, name: String) {
    val label = name.trim().ifBlank { "GeoGroup" }
    val group = com.example.engine.geonodes.GeoNodeGroup(name = label, graph = _uiState.value.geoNodeGraph)
    val next = _uiState.value.geoSavedGroups + (label to group)
    _uiState.update { it.copy(geoSavedGroups = next) }
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        File(context.filesDir, "geo_node_groups.json").writeText(
          com.example.engine.geonodes.GeometryNodesEngine.serializeGroupsToJson(next)
        )
      }
    }
    showStatus("Saved Geometry Node Group '$label'")
  }

  fun applyGeometryNodesToScene() {
    val st = _uiState.value
    val input = st.selectedObject?.primitives.orEmpty()
    viewModelScope.launch(Dispatchers.Default) {
      val eval = com.example.engine.geonodes.GeometryNodesEngine.evaluate(st.geoNodeGraph, input, st.geoSavedGroups)
      withContext(Dispatchers.Main) {
        if (eval.primitives.isEmpty()) {
          showStatus("Geometry Nodes produced empty mesh")
          return@withContext
        }
        pushUndo()
        val sel = _uiState.value.selectedObject
        val nextScene = if (sel != null && sel.type == ObjectType.MESH) {
          _uiState.value.sceneData.copy(
            objects = _uiState.value.sceneData.objects.map { if (it.id == sel.id) it.copy(primitives = eval.primitives) else it }
          )
        } else {
          val obj = SceneObject(name = "GeoNodesMesh", type = ObjectType.MESH, primitives = eval.primitives, materialId = _uiState.value.activeMaterialId)
          _uiState.value.sceneData.copy(objects = _uiState.value.sceneData.objects + obj)
        }
        _uiState.update { it.copy(sceneData = nextScene, geoEvalResult = eval, hasUnsavedChanges = true) }
        showStatus("Applied Geometry Nodes (${eval.stats.triangleCount} tris)")
      }
    }
  }

  private fun updateGeoGraph(transform: (com.example.engine.geonodes.GeoNodeGraph) -> com.example.engine.geonodes.GeoNodeGraph) {
    val st = _uiState.value
    val nextGraph = transform(st.geoNodeGraph)
    val eval = com.example.engine.geonodes.GeometryNodesEngine.evaluate(nextGraph, st.selectedObject?.primitives.orEmpty(), st.geoSavedGroups)
    _uiState.update { it.copy(geoNodeGraph = nextGraph, geoEvalResult = eval) }
  }

  // --- Step 37: Procedural Generators ---
  fun openProceduralGenerator() = _uiState.update { it.copy(showProceduralGenerator = true) }
  fun closeProceduralGenerator() = _uiState.update { it.copy(showProceduralGenerator = false) }

  fun generateProceduralObject(kind: com.example.engine.procedural.ProceduralKind, params: com.example.engine.procedural.ProceduralParams) {
    _uiState.update { it.copy(isGeneratingProcedural = true) }
    viewModelScope.launch(Dispatchers.Default) {
      val result = runCatching { com.example.engine.procedural.ProceduralGeneratorEngine.generate(kind, params) }
      withContext(Dispatchers.Main) {
        result.onSuccess { gen ->
          pushUndo()
          val objId = "obj_proc_${UUID.randomUUID().toString().take(8)}"
          val obj = SceneObject(
            id = objId,
            name = gen.name,
            type = ObjectType.MESH,
            primitives = gen.primitives,
            materialId = gen.material.id,
          )
          _uiState.update { s ->
            s.copy(
              sceneData = s.sceneData.copy(
                objects = s.sceneData.objects + obj,
                materials = s.sceneData.materials + (gen.material.id to gen.material),
              ),
              selectedObjectId = objId,
              selectedObjectIds = setOf(objId),
              activeMaterialId = gen.material.id,
              isGeneratingProcedural = false,
              showProceduralGenerator = false,
              hasUnsavedChanges = true,
            )
          }
          showStatus("Generated ${gen.name} (${gen.triangleCount} tris)")
        }.onFailure { err ->
          _uiState.update { it.copy(isGeneratingProcedural = false) }
          showStatus("Generator failed: ${err.message}")
        }
      }
    }
  }

  // --- Step 38: Material Library ---
  fun openMaterialLibrary(context: Context) {
    viewModelScope.launch(Dispatchers.IO) {
      val custom = com.example.engine.materials.MaterialLibraryEngine.loadCustomMaterials(context)
      val favs = com.example.engine.materials.MaterialLibraryEngine.loadFavorites(context)
      withContext(Dispatchers.Main) {
        _uiState.update {
          it.copy(showMaterialLibrary = true, customMaterialEntries = custom, favoriteMaterialIds = favs, exportedMaterialLibraryJson = null)
        }
      }
    }
  }

  fun closeMaterialLibrary() = _uiState.update { it.copy(showMaterialLibrary = false, exportedMaterialLibraryJson = null) }

  fun toggleMaterialFavorite(context: Context, entryId: String) {
    val cur = _uiState.value.favoriteMaterialIds
    val next = if (entryId in cur) cur - entryId else cur + entryId
    _uiState.update { it.copy(favoriteMaterialIds = next) }
    viewModelScope.launch(Dispatchers.IO) {
      com.example.engine.materials.MaterialLibraryEngine.saveFavorites(context, next)
    }
  }

  fun assignLibraryMaterialToObject(entry: com.example.engine.materials.MaterialPresetEntry) {
    viewModelScope.launch(Dispatchers.Default) {
      val baked = com.example.engine.materials.MaterialLibraryEngine.bakePreset(entry)
      withContext(Dispatchers.Main) {
        pushUndo()
        val st = _uiState.value
        val matId = baked.material.id
        val nextObjects = st.selectedObjectId?.let { selId ->
          st.sceneData.objects.map { if (it.id == selId) it.copy(materialId = matId) else it }
        } ?: st.sceneData.objects
        _uiState.update {
          it.copy(
            sceneData = it.sceneData.copy(
              objects = nextObjects,
              materials = it.sceneData.materials + (matId to baked.material),
              textures = it.sceneData.textures + baked.textures,
            ),
            activeMaterialId = matId,
            hasUnsavedChanges = true,
          )
        }
        showStatus("Applied '${entry.name}'")
      }
    }
  }

  fun assignLibraryMaterialToFaces(entry: com.example.engine.materials.MaterialPresetEntry) {
    viewModelScope.launch(Dispatchers.Default) {
      val baked = com.example.engine.materials.MaterialLibraryEngine.bakePreset(entry)
      withContext(Dispatchers.Main) {
        val matId = baked.material.id
        _uiState.update {
          it.copy(
            sceneData = it.sceneData.copy(
              materials = it.sceneData.materials + (matId to baked.material),
              textures = it.sceneData.textures + baked.textures,
            ),
            activeMaterialId = matId,
          )
        }
        assignMaterialToSelectedFaces(matId)
      }
    }
  }

  fun saveActiveMaterialToLibrary(context: Context, nameOverride: String) {
    val mat = _uiState.value.activeMaterial ?: return
    val entry = com.example.engine.materials.MaterialLibraryEngine.fromMaterialData(mat, nameOverride)
    val next = _uiState.value.customMaterialEntries + entry
    _uiState.update { it.copy(customMaterialEntries = next) }
    viewModelScope.launch(Dispatchers.IO) {
      com.example.engine.materials.MaterialLibraryEngine.saveCustomMaterials(context, next)
    }
    showStatus("Saved '${entry.name}' to Material Library")
  }

  fun deleteCustomLibraryMaterial(context: Context, entryId: String) {
    val next = _uiState.value.customMaterialEntries.filterNot { it.id == entryId }
    _uiState.update { it.copy(customMaterialEntries = next) }
    viewModelScope.launch(Dispatchers.IO) {
      com.example.engine.materials.MaterialLibraryEngine.saveCustomMaterials(context, next)
    }
  }

  fun exportMaterialLibrary(context: Context) {
    val all = com.example.engine.materials.MaterialLibraryEngine.builtInPresets + _uiState.value.customMaterialEntries
    val json = com.example.engine.materials.MaterialLibraryEngine.serializeEntries(all)
    viewModelScope.launch(Dispatchers.IO) {
      runCatching { File(context.filesDir, "material_library_export.json").writeText(json) }
    }
    _uiState.update { it.copy(exportedMaterialLibraryJson = json) }
    showStatus("Exported ${all.size} materials")
  }

  fun importMaterialLibraryJson(context: Context, jsonStr: String) {
    val imported = com.example.engine.materials.MaterialLibraryEngine.deserializeEntries(jsonStr)
    if (imported.isEmpty()) {
      showStatus("No valid materials found in JSON")
      return
    }
    val next = _uiState.value.customMaterialEntries + imported
    _uiState.update { it.copy(customMaterialEntries = next) }
    viewModelScope.launch(Dispatchers.IO) {
      com.example.engine.materials.MaterialLibraryEngine.saveCustomMaterials(context, next)
    }
    showStatus("Imported ${imported.size} custom material(s)")
  }

  // --- Step 39: Rigging Extensions ---
  fun addRigChildBone() {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val parentId = st.selectedObject?.takeIf { it.type == ObjectType.BONE }?.id ?: skin.jointObjectIds.lastOrNull()
    pushUndo()
    val (nextScene, boneId) = RiggingEngine.addChildBone(st.sceneData, skin, parentId, "Bone_${skin.jointObjectIds.size + 1}")
    _uiState.update { it.copy(sceneData = nextScene, selectedObjectId = boneId, selectedObjectIds = setOf(boneId), hasUnsavedChanges = true) }
    showStatus("Added child bone")
  }

  fun deleteSelectedRigBone() {
    val st = _uiState.value
    val bone = st.selectedObject?.takeIf { it.type == ObjectType.BONE } ?: return
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    pushUndo()
    val nextScene = RiggingEngine.deleteBone(st.sceneData, skin, bone.id)
    _uiState.update { it.copy(sceneData = nextScene, selectedObjectId = skin.jointObjectIds.firstOrNull { id -> id != bone.id }, hasUnsavedChanges = true) }
    showStatus("Deleted bone '${bone.name}'")
  }

  fun mirrorSelectedRigBonePose() {
    val st = _uiState.value
    val bone = st.selectedObject?.takeIf { it.type == ObjectType.BONE } ?: return
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    pushUndo()
    _uiState.update { it.copy(sceneData = RiggingEngine.mirrorBonePose(st.sceneData, skin, bone.id), hasUnsavedChanges = true) }
    showStatus("Mirrored '${bone.name}' pose")
  }

  fun addRigLimitConstraint() {
    val bone = _uiState.value.selectedObject?.takeIf { it.type == ObjectType.BONE } ?: return
    val cst = com.example.engine.rig.BoneConstraint(boneId = bone.id, type = com.example.engine.rig.BoneConstraintType.LIMIT_ROTATION, minDeg = -60f, maxDeg = 60f)
    _uiState.update { it.copy(rigSettings = it.rigSettings.copy(constraints = it.rigSettings.constraints + cst)) }
    showStatus("Added ±60° rotation limit to '${bone.name}'")
  }

  fun applyRigConstraints() {
    val st = _uiState.value
    if (st.rigSettings.constraints.isEmpty()) return
    pushUndo()
    _uiState.update { it.copy(sceneData = RiggingEngine.applyConstraints(st.sceneData, st.rigSettings.constraints), hasUnsavedChanges = true) }
    showStatus("Applied ${st.rigSettings.constraints.size} bone constraint(s)")
  }

  fun clearRigVertexGroup(boneId: String) {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val mesh = st.sceneData.objects.firstOrNull { it.type == ObjectType.MESH && it.skinId == skin.id } ?: return
    pushUndo()
    val updatedPrims = mesh.primitives.map { RiggingEngine.clearVertexGroup(it, skin, boneId) }
    _uiState.update {
      it.copy(
        sceneData = st.sceneData.copy(objects = st.sceneData.objects.map { o -> if (o.id == mesh.id) o.copy(primitives = updatedPrims) else o }),
        hasUnsavedChanges = true,
      )
    }
    showStatus("Cleared vertex group")
  }

  fun normalizeRigWeights() {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val mesh = st.sceneData.objects.firstOrNull { it.type == ObjectType.MESH && it.skinId == skin.id } ?: return
    pushUndo()
    val updatedPrims = mesh.primitives.map { RiggingEngine.normalizeVertexWeights(it) }
    _uiState.update {
      it.copy(
        sceneData = st.sceneData.copy(objects = st.sceneData.objects.map { o -> if (o.id == mesh.id) o.copy(primitives = updatedPrims) else o }),
        hasUnsavedChanges = true,
      )
    }
    showStatus("Normalized vertex weights")
  }

  fun mirrorRigVertexWeights(boneId: String) {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val mesh = st.sceneData.objects.firstOrNull { it.type == ObjectType.MESH && it.skinId == skin.id } ?: return
    pushUndo()
    val updatedPrims = mesh.primitives.map { RiggingEngine.mirrorVertexWeights(it, st.sceneData, skin, boneId) }
    _uiState.update {
      it.copy(
        sceneData = st.sceneData.copy(objects = st.sceneData.objects.map { o -> if (o.id == mesh.id) o.copy(primitives = updatedPrims) else o }),
        hasUnsavedChanges = true,
      )
    }
    showStatus("Mirrored vertex weights across X axis")
  }

  fun saveRigPose(name: String) {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val pose = RiggingEngine.capturePose(st.sceneData, skin, name)
    _uiState.update { it.copy(savedRigPoses = it.savedRigPoses + pose) }
    showStatus("Saved pose '${pose.name}'")
  }

  fun loadRigPose(pose: com.example.engine.rig.SavedPose) {
    pushUndo()
    _uiState.update { it.copy(sceneData = RiggingEngine.applyPose(it.sceneData, pose), hasUnsavedChanges = true) }
    showStatus("Loaded pose '${pose.name}'")
  }

  fun deleteRigPose(poseId: String) {
    _uiState.update { it.copy(savedRigPoses = it.savedRigPoses.filterNot { p -> p.id == poseId }) }
  }

  fun runRigDeformationCheck() {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val mesh = st.sceneData.objects.firstOrNull { it.type == ObjectType.MESH && it.skinId == skin.id } ?: return
    val report = RiggingEngine.runRigDeformationTest(st.sceneData, mesh, skin, st.selectedObject?.takeIf { it.type == ObjectType.BONE }?.id)
    _uiState.update { it.copy(lastRigDeformationMessage = report.message) }
    showStatus(report.message)
  }

  // --- Step 40: Animation Workspace ---
  fun openAnimationWorkspace() = _uiState.update { it.copy(showAnimationWorkspace = true) }
  fun closeAnimationWorkspace() = _uiState.update { it.copy(showAnimationWorkspace = false) }

  private fun mutateActiveClip(transform: (AnimationClip) -> AnimationClip) {
    val st = _uiState.value
    val existing = st.activeClip ?: com.example.engine.animation.AnimationEditorEngine.createAction("Action 1")
    val updated = transform(existing)
    val hasExisting = st.sceneData.animations.any { it.id == existing.id }
    val nextAnims = if (hasExisting) {
      st.sceneData.animations.map { if (it.id == existing.id) updated else it }
    } else {
      st.sceneData.animations + updated
    }
    _uiState.update {
      it.copy(
        sceneData = it.sceneData.copy(animations = nextAnims),
        activeClipId = updated.id,
        hasUnsavedChanges = true,
      )
    }
  }

  fun createAnimationAction(name: String) {
    val clip = com.example.engine.animation.AnimationEditorEngine.createAction(name, _uiState.value.endFrame / _uiState.value.timelineFps.coerceAtLeast(1).toFloat())
    _uiState.update {
      it.copy(
        sceneData = it.sceneData.copy(animations = it.sceneData.animations + clip),
        activeClipId = clip.id,
        hasUnsavedChanges = true,
      )
    }
    showStatus("Created action '${clip.name}'")
  }

  fun duplicateAnimationAction(clipId: String) {
    val src = _uiState.value.sceneData.animations.firstOrNull { it.id == clipId } ?: return
    val copy = com.example.engine.animation.AnimationEditorEngine.duplicateAction(src)
    _uiState.update {
      it.copy(sceneData = it.sceneData.copy(animations = it.sceneData.animations + copy), activeClipId = copy.id, hasUnsavedChanges = true)
    }
    showStatus("Duplicated '${src.name}'")
  }

  fun renameAnimationAction(clipId: String, newName: String) {
    _uiState.update { s ->
      s.copy(
        sceneData = s.sceneData.copy(
          animations = s.sceneData.animations.map { if (it.id == clipId) com.example.engine.animation.AnimationEditorEngine.renameAction(it, newName) else it }
        ),
        hasUnsavedChanges = true,
      )
    }
  }

  fun deleteAnimationAction(clipId: String) {
    _uiState.update { s ->
      val next = s.sceneData.animations.filterNot { it.id == clipId }
      s.copy(
        sceneData = s.sceneData.copy(animations = next),
        activeClipId = next.firstOrNull()?.id,
        hasUnsavedChanges = true,
      )
    }
  }

  fun insertTypedKeyframe(path: AnimationPath, interpolation: AnimationInterpolation, easing: EasingType) {
    val st = _uiState.value
    val obj = st.selectedObject ?: return
    val timeSec = st.currentFrame / st.timelineFps.coerceAtLeast(1).toFloat()
    val vec = when (path) {
      AnimationPath.TRANSLATION -> obj.transform.position
      AnimationPath.ROTATION -> obj.transform.rotationDeg
      AnimationPath.SCALE -> obj.transform.scale
    }
    pushUndo()
    mutateActiveClip { clip ->
      com.example.engine.animation.AnimationEditorEngine.insertOrUpdateKeyframe(clip, obj.id, path, timeSec, vec, interpolation, easing)
    }
    showStatus("Keyed ${obj.name} ${path.name.take(3)} @ F${st.currentFrame.toInt()}")
  }

  fun deleteKeyframeRef(ref: com.example.engine.animation.KeyframeRef) {
    pushUndo()
    mutateActiveClip { com.example.engine.animation.AnimationEditorEngine.deleteKeyframe(it, ref) }
  }

  fun moveKeyframeRef(ref: com.example.engine.animation.KeyframeRef, newTimeSec: Float) {
    pushUndo()
    mutateActiveClip { com.example.engine.animation.AnimationEditorEngine.moveKeyframe(it, ref, newTimeSec) }
  }

  fun duplicateKeyframeRef(ref: com.example.engine.animation.KeyframeRef) {
    pushUndo()
    mutateActiveClip { com.example.engine.animation.AnimationEditorEngine.duplicateKeyframe(it, ref) }
  }

  fun scaleActiveClipKeyframes(factor: Float) {
    pushUndo()
    mutateActiveClip { com.example.engine.animation.AnimationEditorEngine.scaleKeyframes(it, factor) }
    showStatus("Scaled keyframes by ${factor}x")
  }

  fun copyKeyframeRef(ref: com.example.engine.animation.KeyframeRef) {
    val clip = _uiState.value.activeClip ?: return
    keyframeClipboard = com.example.engine.animation.AnimationEditorEngine.copyKeyframes(clip, listOf(ref))
    _uiState.update { it.copy(hasKeyframeClipboard = keyframeClipboard != null) }
    showStatus("Copied keyframe")
  }

  fun pasteKeyframesAtPlayhead() {
    val cb = keyframeClipboard ?: return
    val objId = _uiState.value.selectedObjectId ?: return
    val t = _uiState.value.currentFrame / _uiState.value.timelineFps.coerceAtLeast(1).toFloat()
    pushUndo()
    mutateActiveClip { com.example.engine.animation.AnimationEditorEngine.pasteKeyframes(it, objId, cb, t) }
    showStatus("Pasted keyframes @ ${String.format("%.2fs", t)}")
  }

  fun setTrackInterpolation(targetObjectId: String, path: AnimationPath, interpolation: AnimationInterpolation, easing: EasingType) {
    mutateActiveClip {
      com.example.engine.animation.AnimationEditorEngine.setTrackInterpolation(it, targetObjectId, path, interpolation, easing)
    }
  }

  fun saveActiveClipToJson(context: Context) {
    val clip = _uiState.value.activeClip ?: return
    val json = com.example.engine.animation.AnimationEditorEngine.serializeClipToJson(clip)
    viewModelScope.launch(Dispatchers.IO) {
      runCatching { File(context.filesDir, "saved_action_${clip.id}.json").writeText(json) }
    }
    showStatus("Saved action '${clip.name}' JSON")
  }

  private var poseClipboard: com.example.engine.charanim.PoseClipboard? = null
  private var clothCancelFlag: AtomicBoolean? = null
  private var fluidCancelFlag: AtomicBoolean? = null
  private var hairSimTime: Float = 0f

  // --- Step 41: Facial Animation ---
  fun openFacialSheet() = _uiState.update { it.copy(showFacialSheet = true) }
  fun closeFacialSheet() = _uiState.update { it.copy(showFacialSheet = false) }

  fun createDemoFacialHead() {
    pushUndo()
    val st = _uiState.value
    val mat = MaterialData(
      id = "mat_face_skin_${UUID.randomUUID().toString().take(6)}",
      name = "Character Skin",
      baseColor = floatArrayOf(0.84f, 0.66f, 0.54f, 1f),
      metallic = 0f,
      roughness = 0.52f,
      specular = 0.4f,
      category = "Skin",
    )
    val headObj = com.example.engine.facial.FacialAnimationEngine.createCharacterHeadObject(mat.id)
    val headBoneId = st.sceneData.objects.firstOrNull { it.type == ObjectType.BONE && it.name.equals("Head", ignoreCase = true) }?.id
    val rig = com.example.engine.facial.FacialAnimationEngine.buildFacialRig(headObj, headBoneId)
    val nextScene = st.sceneData.copy(
      objects = st.sceneData.objects + headObj,
      materials = st.sceneData.materials + (mat.id to mat),
    )
    _uiState.update {
      it.copy(
        sceneData = nextScene,
        selectedObjectId = headObj.id,
        selectedObjectIds = setOf(headObj.id),
        facialRig = rig,
        facialStatusMessage = "Created head mesh with ${rig?.shapeKeys?.size ?: 0} shape keys",
        hasUnsavedChanges = true,
      )
    }
  }

  fun bindSelectedMeshToFacialRig() {
    val st = _uiState.value
    val obj = st.selectedObject?.takeIf { it.type == ObjectType.MESH } ?: run {
      _uiState.update { it.copy(facialStatusMessage = "Select a mesh object first") }
      return
    }
    val headBoneId = st.sceneData.objects.firstOrNull { it.type == ObjectType.BONE && it.name.equals("Head", ignoreCase = true) }?.id
    val rig = com.example.engine.facial.FacialAnimationEngine.buildFacialRig(obj, headBoneId)
    if (rig == null) {
      _uiState.update { it.copy(facialStatusMessage = "Mesh exceeds ${com.example.engine.facial.FacialAnimationEngine.MAX_DEFORM_VERTICES} vertex cap") }
      return
    }
    _uiState.update { it.copy(facialRig = rig, facialStatusMessage = "Bound '${obj.name}' (${rig.shapeKeys.size} blend shapes)") }
  }

  fun attachFacialToHeadBone() {
    val st = _uiState.value
    val rig = st.facialRig ?: return
    val headBone = st.sceneData.objects.firstOrNull { it.type == ObjectType.BONE && it.name.equals("Head", ignoreCase = true) } ?: return
    pushUndo()
    val nextScene = com.example.engine.facial.FacialAnimationEngine.attachToHeadBone(st.sceneData, rig.objectId, headBone.id)
    _uiState.update {
      it.copy(
        sceneData = nextScene,
        facialRig = rig.copy(headBoneId = headBone.id),
        facialStatusMessage = "Linked to '${headBone.name}' bone",
        hasUnsavedChanges = true,
      )
    }
  }

  fun applyFacialExpression(preset: com.example.engine.facial.FacialExpressionPreset) {
    val st = _uiState.value
    val rig = st.facialRig ?: return
    val nextRig = rig.copy(currentWeights = preset.weights)
    val nextScene = com.example.engine.facial.FacialAnimationEngine.applyWeightsToScene(st.sceneData, nextRig, preset.weights)
    _uiState.update { it.copy(sceneData = nextScene, facialRig = nextRig, facialStatusMessage = "Expression: ${preset.label}") }
  }

  fun applyFacialPhoneme(phoneme: com.example.engine.facial.PhonemeViseme) {
    val st = _uiState.value
    val rig = st.facialRig ?: return
    val nextRig = rig.copy(currentWeights = phoneme.weights)
    val nextScene = com.example.engine.facial.FacialAnimationEngine.applyWeightsToScene(st.sceneData, nextRig, phoneme.weights)
    _uiState.update { it.copy(sceneData = nextScene, facialRig = nextRig, facialStatusMessage = "Viseme: ${phoneme.label}") }
  }

  fun setFacialShapeKeyWeight(keyId: String, value: Float) {
    val st = _uiState.value
    val rig = st.facialRig ?: return
    val nextWeights = rig.currentWeights.toMutableMap().apply { put(keyId, value.coerceIn(0f, 1f)) }
    val nextRig = rig.copy(currentWeights = nextWeights)
    val nextScene = com.example.engine.facial.FacialAnimationEngine.applyWeightsToScene(st.sceneData, nextRig, nextWeights)
    _uiState.update { it.copy(sceneData = nextScene, facialRig = nextRig) }
  }

  fun generateFacialLipSync(text: String) {
    val st = _uiState.value
    val rig = st.facialRig ?: return
    val kfs = com.example.engine.facial.FacialAnimationEngine.generateLipSyncKeyframes(text)
    val dur = (kfs.lastOrNull()?.timeSec ?: 1.0f) + 0.2f
    val nextRig = rig.copy(clip = rig.clip.copy(name = "LipSync: ${text.take(18)}", durationSec = dur, keyframes = kfs))
    _uiState.update { it.copy(facialRig = nextRig, facialTimeSec = 0f, facialStatusMessage = "Generated ${kfs.size} phoneme keyframes") }
  }

  fun insertFacialKeyframe() {
    val st = _uiState.value
    val rig = st.facialRig ?: return
    val nextClip = com.example.engine.facial.FacialAnimationEngine.upsertKeyframe(rig.clip, st.facialTimeSec, rig.currentWeights)
    _uiState.update { it.copy(facialRig = rig.copy(clip = nextClip), facialStatusMessage = "Saved facial keyframe @ ${String.format("%.2fs", st.facialTimeSec)}") }
  }

  fun scrubFacialTime(timeSec: Float) {
    val st = _uiState.value
    val rig = st.facialRig ?: return
    val sampled = com.example.engine.facial.FacialAnimationEngine.sampleFacialClip(rig.clip, timeSec)
    val nextRig = rig.copy(currentWeights = sampled)
    val nextScene = com.example.engine.facial.FacialAnimationEngine.applyWeightsToScene(st.sceneData, nextRig, sampled)
    _uiState.update { it.copy(sceneData = nextScene, facialRig = nextRig, facialTimeSec = timeSec) }
  }

  fun verifyFacialDeformation() {
    val st = _uiState.value
    val rig = st.facialRig ?: return
    val baseObj = st.sceneData.findObject(rig.objectId) ?: return
    val prim = baseObj.primitives.firstOrNull() ?: return
    val (moved, maxD) = com.example.engine.facial.FacialAnimationEngine.verifyDeformation(
      rig, prim, com.example.engine.facial.FacialExpressionPreset.SURPRISE
    )
    _uiState.update { it.copy(facialStatusMessage = "Verified: $moved vertices moved (max ${String.format("%.3f", maxD)}m)") }
  }

  fun saveFacialRigJson(context: Context) {
    val rig = _uiState.value.facialRig ?: return
    viewModelScope.launch(Dispatchers.IO) {
      val json = com.example.engine.facial.FacialAnimationEngine.serializeRigToJson(rig)
      runCatching { File(context.filesDir, "facial_rig_saved.json").writeText(json) }
    }
    _uiState.update { it.copy(facialStatusMessage = "Saved facial rig JSON") }
  }

  fun loadFacialRigJson(context: Context) {
    val rig = _uiState.value.facialRig ?: return
    viewModelScope.launch(Dispatchers.IO) {
      val text = runCatching { File(context.filesDir, "facial_rig_saved.json").readText() }.getOrNull() ?: return@launch
      val restored = com.example.engine.facial.FacialAnimationEngine.deserializeFacialStateFromJson(text, rig) ?: return@launch
      withContext(Dispatchers.Main) {
        val nextScene = com.example.engine.facial.FacialAnimationEngine.applyWeightsToScene(_uiState.value.sceneData, restored, restored.currentWeights)
        _uiState.update { it.copy(sceneData = nextScene, facialRig = restored, facialStatusMessage = "Loaded saved facial state") }
      }
    }
  }

  // --- Step 42: Hair System ---
  fun openHairSheet() = _uiState.update { it.copy(showHairSheet = true) }
  fun closeHairSheet() = _uiState.update { it.copy(showHairSheet = false) }
  fun updateHairSettings(fn: (com.example.engine.hair.HairSettings) -> com.example.engine.hair.HairSettings) {
    _uiState.update { it.copy(hairSettings = fn(it.hairSettings)) }
  }

  fun generateHairOnSelectedMesh() {
    val st = _uiState.value
    val host = st.selectedObject?.takeIf { it.type == ObjectType.MESH }
      ?: st.facialRig?.let { st.sceneData.findObject(it.objectId) }
      ?: run {
        _uiState.update { it.copy(hairStatusMessage = "Select a head/character mesh first") }
        return
      }
    val settings = st.hairSettings
    viewModelScope.launch(Dispatchers.Default) {
      val system = com.example.engine.hair.HairSystemEngine.generateHairSystem(host, settings)
      if (system == null) {
        withContext(Dispatchers.Main) { _uiState.update { it.copy(hairStatusMessage = "Could not place hair strands on mesh") } }
        return@launch
      }
      val mat = com.example.engine.hair.HairSystemEngine.buildHairMaterial(settings)
      val hairObj = com.example.engine.hair.HairSystemEngine.createHairSceneObject(system, host, mat.id)
      val finalSys = system.copy(hairObjectId = hairObj.id)
      withContext(Dispatchers.Main) {
        pushUndo()
        _uiState.update { s ->
          s.copy(
            sceneData = s.sceneData.copy(
              objects = s.sceneData.objects + hairObj,
              materials = s.sceneData.materials + (mat.id to mat),
            ),
            hairSystem = finalSys,
            hairStatusMessage = "Generated ${finalSys.strands.size} 3D strands (${hairObj.primitives.first().triangleCount} tris)",
            hasUnsavedChanges = true,
          )
        }
      }
    }
  }

  fun applyHairBrush(tool: com.example.engine.hair.HairBrushTool, dir: Vec3, strength: Float) {
    val st = _uiState.value
    val sys = st.hairSystem ?: return
    val updated = com.example.engine.hair.HairSystemEngine.applyBrush(sys, tool, dir, strength)
    rebuildHairMeshInScene(updated, "Applied ${tool.label} brush")
  }

  fun stepHairWindPhysics() {
    val st = _uiState.value
    val sys = st.hairSystem ?: return
    var cur = sys.copy(settings = st.hairSettings)
    repeat(8) {
      hairSimTime += 0.03f
      cur = com.example.engine.hair.HairSystemEngine.stepHairPhysics(cur, 0.025f, hairSimTime)
    }
    rebuildHairMeshInScene(cur, "Simulated wind physics (${cur.strands.size} strands)")
  }

  private fun rebuildHairMeshInScene(sys: com.example.engine.hair.HairSystemData, msg: String) {
    val st = _uiState.value
    val hairObjId = sys.hairObjectId ?: return
    val mat = st.sceneData.findObject(hairObjId)?.materialId ?: return
    val prim = com.example.engine.hair.HairSystemEngine.buildHairMesh(sys, mat)
    val nextScene = st.sceneData.copy(
      objects = st.sceneData.objects.map { if (it.id == hairObjId) it.copy(primitives = listOf(prim)) else it }
    )
    _uiState.update { it.copy(sceneData = nextScene, hairSystem = sys, hairStatusMessage = msg, hasUnsavedChanges = true) }
  }

  fun saveHairJson(context: Context) {
    val sys = _uiState.value.hairSystem ?: return
    viewModelScope.launch(Dispatchers.IO) {
      val json = com.example.engine.hair.HairSystemEngine.serializeToJson(sys)
      runCatching { File(context.filesDir, "hair_system_saved.json").writeText(json) }
    }
    _uiState.update { it.copy(hairStatusMessage = "Saved hair curves JSON") }
  }

  fun loadHairJson(context: Context) {
    viewModelScope.launch(Dispatchers.IO) {
      val text = runCatching { File(context.filesDir, "hair_system_saved.json").readText() }.getOrNull() ?: return@launch
      val sys = com.example.engine.hair.HairSystemEngine.deserializeFromJson(text) ?: return@launch
      withContext(Dispatchers.Main) {
        val host = _uiState.value.sceneData.findObject(sys.hostObjectId) ?: _uiState.value.sceneData.objects.firstOrNull { it.type == ObjectType.MESH } ?: return@withContext
        val mat = com.example.engine.hair.HairSystemEngine.buildHairMaterial(sys.settings)
        val obj = com.example.engine.hair.HairSystemEngine.createHairSceneObject(sys, host, mat.id)
        _uiState.update { s ->
          s.copy(
            sceneData = s.sceneData.copy(
              objects = s.sceneData.objects.filterNot { it.id == obj.id } + obj,
              materials = s.sceneData.materials + (mat.id to mat),
            ),
            hairSystem = sys.copy(hairObjectId = obj.id),
            hairSettings = sys.settings,
            hairStatusMessage = "Loaded ${sys.strands.size} hair strands",
          )
        }
      }
    }
  }

  // --- Step 43: Character Animation ---
  fun openCharAnimSheet() {
    refreshCharMotionPath()
    _uiState.update { it.copy(showCharAnimSheet = true) }
  }
  fun closeCharAnimSheet() = _uiState.update { it.copy(showCharAnimSheet = false) }

  fun generateCharacterLocomotion(action: com.example.engine.charanim.LocomotionAction, rootMotion: Boolean, speed: Float) {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    pushUndo()
    val clip = com.example.engine.charanim.CharacterAnimationEngine.generateLocomotionClip(st.sceneData, skin, action, rootMotion, speed)
    val pelvisId = skin.jointObjectIds.firstOrNull { st.sceneData.findObject(it)?.name?.contains("Pelvis", ignoreCase = true) == true }
    val path = if (pelvisId != null) com.example.engine.charanim.CharacterAnimationEngine.sampleMotionPath(st.sceneData, clip, pelvisId, 24) else emptyList()
    _uiState.update {
      it.copy(
        sceneData = it.sceneData.copy(animations = it.sceneData.animations + clip),
        activeClipId = clip.id,
        endFrame = (clip.durationSec * it.timelineFps).toInt().coerceAtLeast(12),
        charAnimMotionPath = path,
        charAnimStatusMessage = "Generated ${clip.name} (${clip.tracks.size} bone tracks)",
        hasUnsavedChanges = true,
      )
    }
  }

  fun bakeBlendedCharacterClip(idA: String, idB: String, weight: Float) {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val a = st.sceneData.animations.firstOrNull { it.id == idA } ?: return
    val b = st.sceneData.animations.firstOrNull { it.id == idB } ?: return
    val blended = com.example.engine.charanim.CharacterAnimationEngine.bakeBlendedClip(st.sceneData, skin, a, b, weight)
    _uiState.update {
      it.copy(
        sceneData = it.sceneData.copy(animations = it.sceneData.animations + blended),
        activeClipId = blended.id,
        charAnimStatusMessage = "Baked blended clip '${blended.name}'",
        hasUnsavedChanges = true,
      )
    }
  }

  fun retargetActiveClipToRig() {
    val st = _uiState.value
    val clip = st.activeClip ?: return
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val report = com.example.engine.charanim.CharacterAnimationEngine.retargetClip(clip, st.sceneData, skin, st.sceneData, skin)
    _uiState.update {
      it.copy(
        sceneData = it.sceneData.copy(animations = it.sceneData.animations + report.clip),
        activeClipId = report.clip.id,
        charAnimStatusMessage = "Retargeted ${report.mappedBones} bone(s), ${report.unmappedBones.size} unmapped",
      )
    }
  }

  fun copyCharacterPose() {
    val st = _uiState.value
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    poseClipboard = com.example.engine.charanim.CharacterAnimationEngine.copyCharacterPose(st.sceneData, skin)
    _uiState.update { it.copy(hasPoseClipboard = true, charAnimStatusMessage = "Copied ${skin.jointObjectIds.size} bone pose") }
  }

  fun pasteCharacterPose(mirror: Boolean) {
    val st = _uiState.value
    val cb = poseClipboard ?: return
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    pushUndo()
    val nextScene = com.example.engine.charanim.CharacterAnimationEngine.pasteCharacterPose(st.sceneData, skin, cb, mirror)
    _uiState.update { it.copy(sceneData = nextScene, charAnimStatusMessage = if (mirror) "Pasted mirrored pose" else "Pasted character pose", hasUnsavedChanges = true) }
  }

  fun stripActiveClipRootMotion() {
    val st = _uiState.value
    val clip = st.activeClip ?: return
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val inPlace = com.example.engine.charanim.CharacterAnimationEngine.stripRootMotion(clip, st.sceneData, skin)
    _uiState.update {
      it.copy(
        sceneData = it.sceneData.copy(animations = it.sceneData.animations.map { c -> if (c.id == clip.id) inPlace else c }),
        charAnimStatusMessage = "Converted '${clip.name}' to in-place",
      )
    }
  }

  private fun refreshCharMotionPath() {
    val st = _uiState.value
    val clip = st.activeClip ?: return
    val skin = st.sceneData.skins.values.firstOrNull() ?: return
    val pelvisId = skin.jointObjectIds.firstOrNull { st.sceneData.findObject(it)?.name?.contains("Pelvis", ignoreCase = true) == true } ?: return
    val path = com.example.engine.charanim.CharacterAnimationEngine.sampleMotionPath(st.sceneData, clip, pelvisId, 24)
    _uiState.update { it.copy(charAnimMotionPath = path) }
  }

  // --- Step 44: Cloth Simulation ---
  fun openClothSheet() = _uiState.update { it.copy(showClothSheet = true) }
  fun closeClothSheet() = _uiState.update { it.copy(showClothSheet = false) }
  fun updateClothSettings(fn: (com.example.engine.cloth.ClothSimSettings) -> com.example.engine.cloth.ClothSimSettings) {
    _uiState.update { it.copy(clothSettings = fn(it.clothSettings)) }
  }

  fun createClothGarment() {
    val st = _uiState.value
    val cfg = st.clothSettings
    val mat = com.example.engine.cloth.ClothSimulationEngine.buildFabricMaterial(cfg.preset)
    val obj = com.example.engine.cloth.ClothSimulationEngine.createGarmentObject(cfg.garment, cfg.quality, mat.id)
    pushUndo()
    _uiState.update {
      it.copy(
        sceneData = it.sceneData.copy(
          objects = it.sceneData.objects + obj,
          materials = it.sceneData.materials + (mat.id to mat),
        ),
        selectedObjectId = obj.id,
        selectedObjectIds = setOf(obj.id),
        clothStatusMessage = "Added ${cfg.garment.label} (${obj.primitives.first().triangleCount} tris)",
        hasUnsavedChanges = true,
      )
    }
  }

  fun bakeCloth(frameCount: Int = 60) {
    val st = _uiState.value
    val target = st.selectedObject?.takeIf { it.type == ObjectType.MESH }
      ?: st.sceneData.objects.firstOrNull { it.name.contains("Cloth", ignoreCase = true) }
      ?: run {
        _uiState.update { it.copy(clothStatusMessage = "Add or select a cloth mesh first") }
        return
      }
    val cancel = AtomicBoolean(false)
    clothCancelFlag = cancel
    _uiState.update { it.copy(clothBaking = true, clothBakeProgress = 0f, clothStatusMessage = "Baking cloth simulation...") }
    viewModelScope.launch(Dispatchers.Default) {
      val cache = com.example.engine.cloth.ClothSimulationEngine.bakeClothTimeline(
        scene = st.sceneData,
        clothObjId = target.id,
        settings = st.clothSettings,
        frameCount = frameCount,
        fps = st.timelineFps,
        cancelFlag = cancel,
        onProgress = { p -> _uiState.update { it.copy(clothBakeProgress = p) } },
      )
      withContext(Dispatchers.Main) {
        if (cache == null) {
          _uiState.update { it.copy(clothBaking = false, clothStatusMessage = "Cloth bake failed (check mesh vertex cap)") }
        } else {
          val updatedScene = com.example.engine.cloth.ClothSimulationEngine.applyFrameToScene(_uiState.value.sceneData, cache, 0)
          _uiState.update {
            it.copy(
              sceneData = updatedScene,
              clothCache = cache,
              clothBaking = false,
              clothScrubFrame = 0,
              clothStatusMessage = if (cache.cancelled) "Bake cancelled at ${cache.frames.size}f" else "Baked ${cache.frames.size}f (${cache.collidedSamples} collisions)",
            )
          }
        }
      }
    }
  }

  fun cancelClothBake() { clothCancelFlag?.set(true) }

  fun scrubClothCache(frameIdx: Int) {
    val st = _uiState.value
    val cache = st.clothCache ?: return
    val nextScene = com.example.engine.cloth.ClothSimulationEngine.applyFrameToScene(st.sceneData, cache, frameIdx)
    _uiState.update { it.copy(sceneData = nextScene, clothScrubFrame = frameIdx) }
  }

  fun exportClothObj(context: Context) {
    val st = _uiState.value
    val cache = st.clothCache ?: return
    val frame = cache.frameAt(st.clothScrubFrame) ?: return
    val prim = st.sceneData.findObject(cache.clothObjectId)?.primitives?.firstOrNull() ?: return
    viewModelScope.launch(Dispatchers.IO) {
      val objStr = com.example.engine.cloth.ClothSimulationEngine.exportFrameToObj(prim, frame)
      runCatching { File(context.filesDir, "cloth_export_f${frame.frameIndex}.obj").writeText(objStr) }
    }
    _uiState.update { it.copy(clothStatusMessage = "Exported cloth_export_f${frame.frameIndex}.obj") }
  }

  // --- Step 45: Fluid & Smoke Simulation ---
  fun openFluidSheet() = _uiState.update { it.copy(showFluidSheet = true) }
  fun closeFluidSheet() = _uiState.update { it.copy(showFluidSheet = false) }
  fun updateFluidSettings(fn: (com.example.engine.fluid.FluidSimSettings) -> com.example.engine.fluid.FluidSimSettings) {
    _uiState.update { it.copy(fluidSettings = fn(it.fluidSettings)) }
  }

  fun bakeFluid(frameCount: Int = 40) {
    val st = _uiState.value
    val cfg = st.fluidSettings
    val fluidObjId = st.fluidCache?.fluidObjectId ?: "obj_fluid_domain"
    val mat = com.example.engine.fluid.FluidSimulationEngine.buildFluidMaterial(cfg)
    val cancel = AtomicBoolean(false)
    fluidCancelFlag = cancel
    _uiState.update { it.copy(fluidBaking = true, fluidBakeProgress = 0f, fluidStatusMessage = "Baking ${cfg.mode.label}...") }
    viewModelScope.launch(Dispatchers.Default) {
      val cache = com.example.engine.fluid.FluidSimulationEngine.bakeSimulation(
        scene = st.sceneData,
        fluidObjectId = fluidObjId,
        materialId = mat.id,
        settings = cfg,
        frameCount = frameCount,
        fps = 20,
        cancelFlag = cancel,
        onProgress = { p -> _uiState.update { it.copy(fluidBakeProgress = p) } },
      )
      withContext(Dispatchers.Main) {
        val withMat = _uiState.value.sceneData.copy(materials = _uiState.value.sceneData.materials + (mat.id to mat))
        val applied = com.example.engine.fluid.FluidSimulationEngine.applyFrameToScene(withMat, cache, cache.frames.lastIndex.coerceAtLeast(0), mat.id)
        _uiState.update {
          it.copy(
            sceneData = applied,
            fluidCache = cache,
            fluidBaking = false,
            fluidScrubFrame = cache.frames.lastIndex.coerceAtLeast(0),
            fluidStatusMessage = if (cache.cancelled) "Cancelled at ${cache.frames.size}f" else "Baked ${cache.frames.size}f ${cfg.mode.label}",
            hasUnsavedChanges = true,
          )
        }
      }
    }
  }

  fun cancelFluidBake() { fluidCancelFlag?.set(true) }

  fun scrubFluidCache(frameIdx: Int) {
    val st = _uiState.value
    val cache = st.fluidCache ?: return
    val matId = st.sceneData.findObject(cache.fluidObjectId)?.materialId ?: st.sceneData.materials.keys.firstOrNull() ?: return
    val nextScene = com.example.engine.fluid.FluidSimulationEngine.applyFrameToScene(st.sceneData, cache, frameIdx, matId)
    _uiState.update { it.copy(sceneData = nextScene, fluidScrubFrame = frameIdx) }
  }

  fun exportFluidObj(context: Context) {
    val st = _uiState.value
    val cache = st.fluidCache ?: return
    val frame = cache.frameAt(st.fluidScrubFrame) ?: return
    viewModelScope.launch(Dispatchers.IO) {
      val objStr = com.example.engine.fluid.FluidSimulationEngine.exportFrameToObj(frame)
      runCatching { File(context.filesDir, "fluid_export_f${frame.frameIndex}.obj").writeText(objStr) }
    }
    _uiState.update { it.copy(fluidStatusMessage = "Exported fluid_export_f${frame.frameIndex}.obj") }
  }

  // =========================================================================
  // STEP 46 – Professional VFX Studio
  // =========================================================================
  private var vfxBakeCancelFlag: java.util.concurrent.atomic.AtomicBoolean? = null
  private var vfxBakeJob: Job? = null

  fun openVfxStudioSheet() = _uiState.update { it.copy(showVfxStudioSheet = true, vfxStudioStatusMessage = null) }
  fun closeVfxStudioSheet() = _uiState.update { it.copy(showVfxStudioSheet = false) }

  fun addVfxEmitter(preset: com.example.engine.vfx.VfxPreset) {
    val st = _uiState.value
    val newEmitter = com.example.engine.vfx.VfxEmitter(
      name = "${preset.label} ${st.vfxEmitters.size + 1}",
      preset = preset,
      attachedObjectId = st.selectedObjectId,
      endFrame = st.endFrame.coerceAtLeast(60),
    )
    val next = st.vfxEmitters + newEmitter
    _uiState.update {
      it.copy(
        vfxEmitters = next,
        vfxSettings = it.vfxSettings.copy(enabled = true, playing = true, preset = preset),
        vfxStudioStatusMessage = "Added ${newEmitter.name}",
      )
    }
    syncLiveVfxFromEmitters(next)
  }

  fun updateVfxEmitter(emitter: com.example.engine.vfx.VfxEmitter) {
    val next = _uiState.value.vfxEmitters.map { if (it.id == emitter.id) emitter else it }
    _uiState.update { it.copy(vfxEmitters = next) }
    syncLiveVfxFromEmitters(next)
  }

  fun deleteVfxEmitter(emitterId: String) {
    val next = _uiState.value.vfxEmitters.filterNot { it.id == emitterId }
    _uiState.update { it.copy(vfxEmitters = next, vfxStudioStatusMessage = "Emitter removed") }
    syncLiveVfxFromEmitters(next)
  }

  private fun syncLiveVfxFromEmitters(emitters: List<com.example.engine.vfx.VfxEmitter>) {
    val st = _uiState.value
    val firstEnabled = emitters.firstOrNull { it.enabled } ?: return
    val origin = com.example.engine.vfx.VfxStudioEngine.resolveEmitterOrigin(
      firstEnabled, st.sceneData, st.activeClip, st.currentFrame, st.timelineFps,
    )
    val nextVfx = st.vfxSettings.copy(
      enabled = true,
      playing = true,
      preset = firstEnabled.preset,
      origin = origin,
      particleCount = firstEnabled.particleCount,
      speed = firstEnabled.speed,
      particleSize = firstEnabled.particleSize,
      fireIntensity = firstEnabled.intensity,
      smokeDensity = firstEnabled.intensity,
      windStrength = firstEnabled.windStrength,
      windDirDeg = firstEnabled.windDirDeg,
    )
    vfxSystemEngine.step(nextVfx, 0.016f)
    _uiState.update { it.copy(vfxSettings = nextVfx, vfxBuffer = vfxSystemEngine.latestBuffer) }
  }

  fun bakeVfxEmitter(emitter: com.example.engine.vfx.VfxEmitter) {
    if (_uiState.value.vfxBaking) return
    val st = _uiState.value
    val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
    vfxBakeCancelFlag = cancel
    _uiState.update { it.copy(vfxBaking = true, vfxBakeProgress = 0f, vfxStudioStatusMessage = "Baking ${emitter.name}…") }
    vfxBakeJob = viewModelScope.launch(Dispatchers.Default) {
      val cache = com.example.engine.vfx.VfxStudioEngine.bakeEmitterTimeline(
        emitter = emitter,
        scene = st.sceneData,
        clip = st.activeClip,
        startFrame = st.startFrame,
        endFrame = minOf(st.endFrame, st.startFrame + 96),
        fps = st.timelineFps,
        cancelFlag = cancel,
        onProgress = { p -> _uiState.update { it.copy(vfxBakeProgress = p) } },
      )
      withContext(Dispatchers.Main) {
        val f0 = cache.frameAt(st.startFrame)
        val buf = f0?.takeIf { it.count > 0 }?.let {
          VfxRenderBuffer(it.positions, it.colors, it.sizes, it.count, it.additiveBlend)
        }
        _uiState.update {
          it.copy(
            vfxCache = cache,
            vfxBaking = false,
            vfxBakeProgress = 1f,
            vfxScrubFrame = 0,
            vfxBuffer = buf ?: it.vfxBuffer,
            vfxStudioStatusMessage = if (cache.cancelled) "Bake cancelled at ${cache.frames.size}f" else "Cached ${cache.frames.size}f (${cache.estimatedBytes / 1024} KB)",
          )
        }
      }
    }
  }

  fun cancelVfxBake() { vfxBakeCancelFlag?.set(true) }

  fun scrubVfxCache(frameIdx: Int) {
    val cache = _uiState.value.vfxCache ?: return
    val safeIdx = frameIdx.coerceIn(0, cache.frames.lastIndex.coerceAtLeast(0))
    val cf = cache.frames.getOrNull(safeIdx)
    val buf = cf?.takeIf { it.count > 0 }?.let {
      VfxRenderBuffer(it.positions, it.colors, it.sizes, it.count, it.additiveBlend)
    }
    _uiState.update { it.copy(vfxScrubFrame = safeIdx, vfxBuffer = buf ?: it.vfxBuffer) }
  }

  fun clearVfxCache() = _uiState.update { it.copy(vfxCache = null, vfxScrubFrame = 0, vfxStudioStatusMessage = "Cache cleared") }
  fun updateChromaKeySettings(s: com.example.engine.vfx.ChromaKeySettings) = _uiState.update { it.copy(chromaKeySettings = s) }
  fun updateRotoMask(m: com.example.engine.vfx.RotoMask) = _uiState.update { it.copy(rotoMask = m) }
  fun updateLensEffectsSettings(l: com.example.engine.vfx.LensEffectsSettings) = _uiState.update { it.copy(lensEffectsSettings = l) }

  fun runMotionTrackDemo() {
    viewModelScope.launch(Dispatchers.Default) {
      // Generates a short 6-frame synthetic marker sequence from the active viewport buffer resolution to verify SAD tracker
      val w = 64
      val h = 48
      val frames = (0 until 6).map { f ->
        val px = IntArray(w * h) { 0xFF181C24.toInt() }
        val mx = 22 + f * 3
        val my = 20 + (f / 2)
        for (dy in -3..3) for (dx in -3..3) {
          val tx = (mx + dx).coerceIn(0, w - 1)
          val ty = (my + dy).coerceIn(0, h - 1)
          px[ty * w + tx] = 0xFFFFAA33.toInt()
        }
        com.example.engine.compositor.PixelBuffer(w, h, px)
      }
      val result = com.example.engine.vfx.VfxStudioEngine.trackFeatureAcrossFrames(frames, 22f / (w - 1), 20f / (h - 1), trackName = "2D Feature Track")
      withContext(Dispatchers.Main) {
        _uiState.update {
          it.copy(
            lastMotionTrackResult = result,
            vfxStudioStatusMessage = "Tracked ${result.points.size} frames (2D SAD).",
          )
        }
      }
    }
  }

  fun saveVfxPresetsJson(context: Context) {
    val emitters = _uiState.value.vfxEmitters
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        File(context.filesDir, "vfx_emitters.json").writeText(
          com.example.engine.vfx.VfxStudioEngine.serializeEmitters(emitters),
        )
      }
    }
    _uiState.update { it.copy(vfxStudioStatusMessage = "Saved ${emitters.size} emitter(s) to vfx_emitters.json") }
  }

  fun loadVfxPresetsJson(context: Context) {
    viewModelScope.launch(Dispatchers.IO) {
      val f = File(context.filesDir, "vfx_emitters.json")
      val loaded = if (f.exists()) com.example.engine.vfx.VfxStudioEngine.deserializeEmitters(runCatching { f.readText() }.getOrDefault("[]")) else emptyList()
      withContext(Dispatchers.Main) {
        _uiState.update {
          it.copy(
            vfxEmitters = loaded,
            vfxStudioStatusMessage = if (loaded.isEmpty()) "No saved VFX presets found" else "Loaded ${loaded.size} emitter(s)",
          )
        }
        if (loaded.isNotEmpty()) syncLiveVfxFromEmitters(loaded)
      }
    }
  }

  // =========================================================================
  // STEP 47 – Advanced Camera Rigs, Paths, Constraints, Shots & Guides
  // =========================================================================
  fun openCameraRigSheet() = _uiState.update { it.copy(showCameraRigSheet = true, cameraRigStatusMessage = null) }
  fun closeCameraRigSheet() = _uiState.update { it.copy(showCameraRigSheet = false) }

  fun createCameraRigPreset(rigType: com.example.engine.camera.CameraRigType, targetId: String?) {
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    val (nextScene, cam) = com.example.engine.camera.AdvancedCameraEngine.createCameraRig(cur, rigType, targetObjectId = targetId)
    _uiState.update {
      it.copy(
        sceneData = nextScene,
        settings = it.settings.copy(activeCameraId = cam.id),
        selectedObjectId = cam.id,
        cameraRigStatusMessage = "Created ${cam.name} (${rigType.label})",
        hasUnsavedChanges = true,
      )
    }
  }

  fun selectSceneCamera(cameraId: String) {
    val cur = _uiState.value.sceneData
    if (cur.findObject(cameraId) == null) return
    _uiState.update {
      it.copy(
        selectedObjectId = cameraId,
        settings = it.settings.copy(activeCameraId = cameraId, useSceneCamera = true),
        cameraRigStatusMessage = "Active camera switched",
      )
    }
  }

  fun applyCameraConstraint(constraint: com.example.engine.camera.CameraConstraint) {
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    val nextScene = com.example.engine.camera.AdvancedCameraEngine.applyConstraint(cur, constraint)
    _uiState.update {
      it.copy(sceneData = nextScene, cameraRigStatusMessage = "Applied Track-To constraint", hasUnsavedChanges = true)
    }
  }

  fun createCameraOrbitPath(cameraId: String, radius: Float, height: Float, endFrame: Int) {
    val path = com.example.engine.camera.AdvancedCameraEngine.createOrbitPath(cameraId = cameraId, radius = radius, height = height)
      .copy(startFrame = _uiState.value.startFrame, endFrame = endFrame.coerceAtLeast(_uiState.value.startFrame + 12))
    _uiState.update { it.copy(activeCameraPath = path, cameraRigStatusMessage = "Orbit path ready (${path.controlPoints.size} pts)") }
  }

  fun bakeCameraPathToTimeline(path: com.example.engine.camera.CameraPathConfig) {
    val st = _uiState.value
    pushUndoSnapshot(st.sceneData)
    val (nextScene, clip) = com.example.engine.camera.AdvancedCameraEngine.bakePathToAnimationClip(st.sceneData, path, st.timelineFps)
    _uiState.update {
      it.copy(
        sceneData = nextScene,
        settings = it.settings.copy(activeCameraId = path.cameraId),
        activeClipId = clip.id,
        endFrame = maxOf(it.endFrame, path.endFrame),
        cameraRigStatusMessage = "Baked '${clip.name}' to Timeline!",
        hasUnsavedChanges = true,
      )
    }
  }

  fun addCameraShot(cameraId: String, startFrame: Int, endFrame: Int, aspectRatio: com.example.engine.camera.CameraAspectRatio) {
    val st = _uiState.value
    val focal = st.sceneData.findObject(cameraId)?.cameraSettings?.focalLengthMm ?: 35f
    val shot = com.example.engine.camera.CameraShot(
      name = "Shot ${st.cameraShots.size + 1}",
      cameraId = cameraId,
      startFrame = startFrame,
      endFrame = maxOf(startFrame + 1, endFrame),
      focalLengthMm = focal,
      aspectRatio = aspectRatio,
    )
    _uiState.update { it.copy(cameraShots = it.cameraShots + shot, cameraRigStatusMessage = "Added ${shot.name} (f${shot.startFrame}–f${shot.endFrame})") }
  }

  fun deleteCameraShot(shotId: String) = _uiState.update {
    it.copy(cameraShots = it.cameraShots.filterNot { s -> s.id == shotId }, cameraRigStatusMessage = "Shot removed")
  }

  fun jumpToCameraShot(shot: com.example.engine.camera.CameraShot) {
    selectSceneCamera(shot.cameraId)
    scrubFrame(shot.startFrame.toFloat())
    _uiState.update { it.copy(cameraAspectRatio = shot.aspectRatio, cameraRigStatusMessage = "Switched to ${shot.name}") }
  }

  fun setFramingGuide(guide: com.example.engine.camera.FramingGuide) = _uiState.update { it.copy(activeFramingGuide = guide) }
  fun setCameraAspectRatio(ar: com.example.engine.camera.CameraAspectRatio) = _uiState.update { it.copy(cameraAspectRatio = ar) }

  fun saveCameraShotsJson(context: Context) {
    val shots = _uiState.value.cameraShots
    viewModelScope.launch(Dispatchers.IO) {
      runCatching {
        File(context.filesDir, "camera_shots.json").writeText(
          com.example.engine.camera.AdvancedCameraEngine.serializeShots(shots),
        )
      }
    }
    _uiState.update { it.copy(cameraRigStatusMessage = "Saved ${shots.size} shot(s)") }
  }

  fun loadCameraShotsJson(context: Context) {
    viewModelScope.launch(Dispatchers.IO) {
      val f = File(context.filesDir, "camera_shots.json")
      val loaded = if (f.exists()) com.example.engine.camera.AdvancedCameraEngine.deserializeShots(runCatching { f.readText() }.getOrDefault("[]")) else emptyList()
      withContext(Dispatchers.Main) {
        _uiState.update {
          it.copy(cameraShots = loaded, cameraRigStatusMessage = if (loaded.isEmpty()) "No saved shots found" else "Loaded ${loaded.size} shot(s)")
        }
      }
    }
  }

  // =========================================================================
  // STEP 48 – Render Quality Profiles, Denoiser & Persisted Queue
  // =========================================================================
  fun selectRenderQualityProfile(profile: com.example.engine.render.RenderQualityProfile) {
    _uiState.update { st ->
      val nextCfg = com.example.engine.render.RenderQueueEngine.applyProfile(st.renderConfig, profile)
      st.copy(renderQualityProfile = profile, renderConfig = nextCfg, denoiseStrength = profile.denoiseStrength)
    }
    showStatus("Render profile: ${profile.label}")
  }

  fun updateDenoiseStrength(strength: Float) = _uiState.update { it.copy(denoiseStrength = strength.coerceIn(0f, 1f)) }

  fun loadRenderQueue(context: Context) {
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) {
      val jobs = com.example.engine.render.RenderQueueEngine.loadQueue(appCtx)
      withContext(Dispatchers.Main) {
        _uiState.update { it.copy(renderQueue = jobs) }
      }
    }
  }

  fun addRenderJobToQueue(context: Context, isVideo: Boolean) {
    val st = _uiState.value
    val job = com.example.engine.render.RenderQueueJob(
      name = "${st.projectName.take(24)} ${if (isVideo) "Anim" else "Frame"}",
      isVideo = isVideo,
      profile = st.renderQualityProfile,
      resolution = if (isVideo) st.exportConfig.resolution else st.renderConfig.resolution,
      startFrame = if (isVideo) st.exportConfig.startFrame else st.currentFrame.toInt(),
      endFrame = if (isVideo) st.exportConfig.endFrame else st.currentFrame.toInt(),
      samples = st.renderConfig.samples,
    )
    val next = listOf(job) + st.renderQueue
    _uiState.update { it.copy(renderQueue = next) }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) {
      com.example.engine.render.RenderQueueEngine.saveQueue(appCtx, next)
    }
    showStatus("Queued ${job.name}")
  }

  fun cancelQueueJob(context: Context, jobId: String) {
    val next = _uiState.value.renderQueue.map {
      if (it.id == jobId) it.copy(status = com.example.engine.render.RenderJobStatus.CANCELLED) else it
    }
    _uiState.update { it.copy(renderQueue = next) }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) { com.example.engine.render.RenderQueueEngine.saveQueue(appCtx, next) }
  }

  fun retryQueueJob(context: Context, jobId: String) {
    val job = _uiState.value.renderQueue.firstOrNull { it.id == jobId } ?: return
    val next = _uiState.value.renderQueue.map {
      if (it.id == jobId) it.copy(status = com.example.engine.render.RenderJobStatus.QUEUED, errorMessage = null, progress = 0f) else it
    }
    _uiState.update { it.copy(renderQueue = next) }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) { com.example.engine.render.RenderQueueEngine.saveQueue(appCtx, next) }
    if (job.isVideo) startVideoExport(context) else startStillRender()
  }

  fun clearCompletedQueueJobs(context: Context) {
    val next = _uiState.value.renderQueue.filterNot {
      it.status == com.example.engine.render.RenderJobStatus.COMPLETED || it.status == com.example.engine.render.RenderJobStatus.CANCELLED
    }
    _uiState.update { it.copy(renderQueue = next) }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) { com.example.engine.render.RenderQueueEngine.saveQueue(appCtx, next) }
  }

  // =========================================================================
  // STEP 49 – Sandboxed Declarative Plugin Manager
  // =========================================================================
  private var pluginRawManifests = mutableMapOf<String, String>()
  private var pendingPluginRawJson: String? = null

  fun openPluginManagerSheet(context: Context) {
    val appCtx = context.applicationContext
    _uiState.update { it.copy(showPluginManagerSheet = true, pluginStatusMessage = null) }
    viewModelScope.launch(Dispatchers.IO) {
      val (loaded, raws) = com.example.engine.plugins.PluginEngine.loadInstalledPlugins(appCtx)
      val logs = com.example.engine.plugins.PluginEngine.loadErrorLogs(appCtx)
      withContext(Dispatchers.Main) {
        pluginRawManifests = raws.toMutableMap()
        _uiState.update { it.copy(installedPlugins = loaded, pluginErrorLogs = logs) }
      }
    }
  }

  fun closePluginManagerSheet() = _uiState.update { it.copy(showPluginManagerSheet = false, pendingPluginInstallManifest = null) }

  fun requestInstallPluginFromJson(rawJson: String) {
    val res = com.example.engine.plugins.PluginEngine.validatePackage(rawJson)
    if (!res.isValid || res.manifest == null) {
      _uiState.update { it.copy(pluginStatusMessage = "Blocked: ${res.errors.firstOrNull() ?: "Invalid package"}") }
      return
    }
    pendingPluginRawJson = rawJson
    _uiState.update { it.copy(pendingPluginInstallManifest = res.manifest, pluginStatusMessage = "Review permissions for ${res.manifest.name}") }
  }

  fun cancelPendingPluginInstall() {
    pendingPluginRawJson = null
    _uiState.update { it.copy(pendingPluginInstallManifest = null) }
  }

  fun confirmInstallPlugin(context: Context, approved: Set<com.example.engine.plugins.PluginPermission>) {
    val manifest = _uiState.value.pendingPluginInstallManifest ?: return
    val raw = pendingPluginRawJson ?: return
    pendingPluginRawJson = null
    val entry = com.example.engine.plugins.InstalledPlugin(
      manifest = manifest,
      enabled = true,
      approvedPermissions = approved,
      customSettings = manifest.settingsDefaults,
    )
    val nextList = _uiState.value.installedPlugins.filterNot { it.manifest.id == manifest.id } + entry
    pluginRawManifests[manifest.id] = raw
    val snapshotRaws = pluginRawManifests.toMap()
    _uiState.update {
      it.copy(
        installedPlugins = nextList,
        pendingPluginInstallManifest = null,
        pluginStatusMessage = "Installed ${manifest.name} v${manifest.version}",
      )
    }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) {
      com.example.engine.plugins.PluginEngine.saveInstalledPlugins(appCtx, nextList, snapshotRaws)
    }
  }

  fun togglePluginEnabled(context: Context, pluginId: String, enabled: Boolean) {
    val nextList = _uiState.value.installedPlugins.map {
      if (it.manifest.id == pluginId) it.copy(enabled = enabled) else it
    }
    val snapshotRaws = pluginRawManifests.toMap()
    _uiState.update { it.copy(installedPlugins = nextList) }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) {
      com.example.engine.plugins.PluginEngine.saveInstalledPlugins(appCtx, nextList, snapshotRaws)
    }
  }

  fun runInstalledPlugin(context: Context, pluginId: String) {
    val st = _uiState.value
    val plugin = st.installedPlugins.firstOrNull { it.manifest.id == pluginId } ?: return
    pushUndoSnapshot(st.sceneData)
    val res = com.example.engine.plugins.PluginEngine.executePlugin(plugin, st.sceneData, st.vfxSettings)
    if (res.success) {
      val nextVfx = res.updatedVfx ?: st.vfxSettings
      if (res.updatedVfx != null) vfxSystemEngine.step(nextVfx, 0.016f)
      _uiState.update {
        it.copy(
          sceneData = res.updatedScene,
          vfxSettings = nextVfx,
          vfxBuffer = if (res.updatedVfx != null) vfxSystemEngine.latestBuffer else it.vfxBuffer,
          hasUnsavedChanges = true,
          pluginStatusMessage = res.summary,
        )
      }
    } else {
      val errMsg = res.error ?: "Plugin execution failed"
      val log = com.example.engine.plugins.PluginErrorLog(pluginId, errMsg)
      val appCtx = context.applicationContext
      viewModelScope.launch(Dispatchers.IO) { com.example.engine.plugins.PluginEngine.appendErrorLog(appCtx, log) }
      _uiState.update {
        it.copy(
          installedPlugins = it.installedPlugins.map { p -> if (p.manifest.id == pluginId) p.copy(lastError = errMsg) else p },
          pluginErrorLogs = listOf(log) + it.pluginErrorLogs.take(49),
          pluginStatusMessage = "Isolated error: $errMsg",
        )
      }
    }
  }

  fun uninstallPlugin(context: Context, pluginId: String) {
    val nextList = _uiState.value.installedPlugins.filterNot { it.manifest.id == pluginId }
    pluginRawManifests.remove(pluginId)
    val snapshotRaws = pluginRawManifests.toMap()
    _uiState.update { it.copy(installedPlugins = nextList, pluginStatusMessage = "Plugin uninstalled") }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) {
      com.example.engine.plugins.PluginEngine.saveInstalledPlugins(appCtx, nextList, snapshotRaws)
    }
  }

  // =========================================================================
  // STEP 50 – Real Cloud Collaboration (Google Sign-In + Cloud Firestore)
  // =========================================================================
  private var cloudRepo: com.example.engine.cloud.CloudCollabRepository? = null
  private var cloudProjectsJob: Job? = null
  private var cloudVersionsJob: Job? = null
  private var cloudActivityJob: Job? = null
  private var cloudAssetsJob: Job? = null

  private fun getCloudRepo(context: Context): com.example.engine.cloud.CloudCollabRepository {
    return cloudRepo ?: com.example.engine.cloud.CloudCollabRepository(context.applicationContext).also { cloudRepo = it }
  }

  private fun cancelCloudListeners() {
    cloudProjectsJob?.cancel(); cloudProjectsJob = null
    cloudVersionsJob?.cancel(); cloudVersionsJob = null
    cloudActivityJob?.cancel(); cloudActivityJob = null
    cloudAssetsJob?.cancel(); cloudAssetsJob = null
  }

  fun openCloudCollabSheet(context: Context) {
    val appCtx = context.applicationContext
    val online = com.example.engine.cloud.CloudCollabRepository.isNetworkAvailable(appCtx)
    val currentUser = com.example.engine.cloud.CloudAuthHelper.currentUserSummary()
    _uiState.update {
      it.copy(
        showCloudCollabSheet = true,
        isNetworkOnline = online,
        cloudUser = currentUser,
        cloudSyncState = when {
          currentUser == null -> com.example.engine.cloud.SyncState.SIGNED_OUT
          !online -> com.example.engine.cloud.SyncState.OFFLINE
          else -> com.example.engine.cloud.SyncState.IDLE
        },
        cloudStatusMessage = null,
      )
    }
    viewModelScope.launch(Dispatchers.IO) {
      val q = com.example.engine.cloud.CloudConflictResolver.loadOfflineQueue(appCtx)
      withContext(Dispatchers.Main) { _uiState.update { it.copy(offlineCloudQueue = q) } }
    }
    if (currentUser != null && online) {
      startCloudObservation(appCtx)
    }
  }

  fun closeCloudCollabSheet() = _uiState.update { it.copy(showCloudCollabSheet = false) }

  fun signInGoogleForCloud(context: Context) {
    val appCtx = context.applicationContext
    _uiState.update { it.copy(cloudSyncState = com.example.engine.cloud.SyncState.SYNCING, cloudStatusMessage = "Opening Google Sign-In…") }
    com.example.engine.cloud.CloudAuthHelper.launchGoogleSignIn(
      context = context,
      scope = viewModelScope,
      onSuccess = { user ->
        val online = com.example.engine.cloud.CloudCollabRepository.isNetworkAvailable(appCtx)
        _uiState.update {
          it.copy(
            cloudUser = user,
            isNetworkOnline = online,
            cloudSyncState = if (online) com.example.engine.cloud.SyncState.IDLE else com.example.engine.cloud.SyncState.OFFLINE,
            cloudStatusMessage = "Signed in as ${user.displayName}",
          )
        }
        viewModelScope.launch {
          getCloudRepo(appCtx).syncUserProfile()
          startCloudObservation(appCtx)
        }
      },
      onCancelled = {
        _uiState.update { it.copy(cloudSyncState = com.example.engine.cloud.SyncState.SIGNED_OUT, cloudStatusMessage = "Sign-in cancelled.") }
      },
      onError = { err ->
        _uiState.update { it.copy(cloudSyncState = com.example.engine.cloud.SyncState.ERROR, cloudStatusMessage = err) }
      },
    )
  }

  fun signOutCloud(context: Context) {
    com.example.engine.cloud.CloudAuthHelper.signOut(
      context = context,
      scope = viewModelScope,
      onBeforeAuthSignOut = { cancelCloudListeners() },
      onComplete = {
        _uiState.update {
          it.copy(
            cloudUser = null,
            cloudSyncState = com.example.engine.cloud.SyncState.SIGNED_OUT,
            cloudProjects = emptyList(),
            cloudVersions = emptyList(),
            cloudActivity = emptyList(),
            cloudSharedAssets = emptyList(),
            activeCloudProjectId = null,
            cloudConflict = null,
            cloudStatusMessage = "Signed out of Cloud Collaboration.",
          )
        }
      },
    )
  }

  private fun startCloudObservation(appCtx: Context) {
    val repo = getCloudRepo(appCtx)
    cancelCloudListeners()
    cloudProjectsJob = viewModelScope.launch {
      try {
        repo.observeProjects().collect { list ->
          _uiState.update { st ->
            st.copy(
              cloudProjects = list,
              cloudSyncState = if (st.isNetworkOnline) com.example.engine.cloud.SyncState.SYNCED else com.example.engine.cloud.SyncState.OFFLINE,
            )
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        _uiState.update { it.copy(cloudSyncState = com.example.engine.cloud.SyncState.ERROR, cloudStatusMessage = e.localizedMessage ?: "Project sync error") }
      }
    }
    cloudAssetsJob = viewModelScope.launch {
      try {
        repo.observeSharedAssets().collect { assets ->
          _uiState.update { it.copy(cloudSharedAssets = assets) }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
      }
    }
    _uiState.value.activeCloudProjectId?.let { attachProjectSubListeners(appCtx, it) }
  }

  private fun attachProjectSubListeners(appCtx: Context, projectId: String) {
    val repo = getCloudRepo(appCtx)
    cloudVersionsJob?.cancel()
    cloudActivityJob?.cancel()
    cloudVersionsJob = viewModelScope.launch {
      try {
        repo.observeVersions(projectId).collect { list ->
          _uiState.update { it.copy(cloudVersions = list) }
        }
      } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }
    cloudActivityJob = viewModelScope.launch {
      try {
        repo.observeActivity(projectId).collect { list ->
          _uiState.update { it.copy(cloudActivity = list) }
        }
      } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }
  }

  fun toggleAutoCloudSync(enabled: Boolean) = _uiState.update { it.copy(autoCloudSync = enabled) }

  fun selectCloudProject(context: Context, project: com.example.engine.cloud.CloudProjectDoc) {
    _uiState.update {
      it.copy(
        activeCloudProjectId = project.id,
        activeCloudBaseVersion = project.version,
        cloudStatusMessage = "Selected '${project.name}' (v${project.version})",
      )
    }
    attachProjectSubListeners(context.applicationContext, project.id)
  }

  private fun serializeCurrentSceneJson(): String =
    com.example.engine.scene.SceneManager.serializeSceneData(_uiState.value.sceneData).toString()

  fun uploadNewCloudProject(context: Context, name: String, desc: String, visibility: com.example.engine.cloud.ProjectVisibility) {
    val appCtx = context.applicationContext
    _uiState.update { it.copy(cloudSyncState = com.example.engine.cloud.SyncState.SYNCING, cloudStatusMessage = "Uploading project…") }
    viewModelScope.launch {
      val sceneJson = withContext(Dispatchers.Default) { serializeCurrentSceneJson() }
      getCloudRepo(appCtx).createCloudProject(name, desc, sceneJson, visibility).fold(
        onSuccess = { doc ->
          _uiState.update {
            it.copy(
              activeCloudProjectId = doc.id,
              activeCloudBaseVersion = doc.version,
              cloudSyncState = com.example.engine.cloud.SyncState.SYNCED,
              cloudStatusMessage = "Uploaded '${doc.name}' (v${doc.version})",
            )
          }
          attachProjectSubListeners(appCtx, doc.id)
        },
        onFailure = { err ->
          _uiState.update { it.copy(cloudSyncState = com.example.engine.cloud.SyncState.ERROR, cloudStatusMessage = err.localizedMessage ?: "Upload failed") }
        },
      )
    }
  }

  fun pushActiveCloudProject(context: Context, summary: String, forceOverwrite: Boolean = false) {
    val appCtx = context.applicationContext
    val st = _uiState.value
    val projectId = st.activeCloudProjectId ?: return
    val projName = st.cloudProjects.firstOrNull { it.id == projectId }?.name ?: st.projectName
    val online = com.example.engine.cloud.CloudCollabRepository.isNetworkAvailable(appCtx)

    viewModelScope.launch {
      val sceneJson = withContext(Dispatchers.Default) { serializeCurrentSceneJson() }
      if (!online) {
        val entry = com.example.engine.cloud.OfflineQueueEntry(
          id = "oq_${UUID.randomUUID().toString().take(8)}",
          projectId = projectId,
          projectName = projName,
          baseVersion = st.activeCloudBaseVersion,
          checksum = com.example.engine.cloud.CloudConflictResolver.sha256(sceneJson),
          summary = summary.ifBlank { "Offline edit" },
          sceneJson = sceneJson,
        )
        val nextQ = st.offlineCloudQueue + entry
        withContext(Dispatchers.IO) { com.example.engine.cloud.CloudConflictResolver.saveOfflineQueue(appCtx, nextQ) }
        _uiState.update {
          it.copy(
            isNetworkOnline = false,
            cloudSyncState = com.example.engine.cloud.SyncState.OFFLINE,
            offlineCloudQueue = nextQ,
            cloudStatusMessage = "Offline — queued edit for sync when online.",
          )
        }
        return@launch
      }

      _uiState.update { it.copy(cloudSyncState = com.example.engine.cloud.SyncState.SYNCING) }
      getCloudRepo(appCtx).pushProjectUpdate(projectId, sceneJson, st.activeCloudBaseVersion, summary, forceOverwrite).fold(
        onSuccess = { (nextVer, conflict) ->
          if (conflict != null) {
            _uiState.update {
              it.copy(
                cloudSyncState = com.example.engine.cloud.SyncState.CONFLICT,
                cloudConflict = conflict,
                cloudStatusMessage = "Conflict detected! Choose how to resolve.",
              )
            }
          } else {
            _uiState.update {
              it.copy(
                activeCloudBaseVersion = nextVer ?: it.activeCloudBaseVersion,
                cloudConflict = null,
                cloudSyncState = com.example.engine.cloud.SyncState.SYNCED,
                cloudStatusMessage = "Synced v$nextVer to cloud.",
                hasUnsavedChanges = false,
              )
            }
          }
        },
        onFailure = { err ->
          _uiState.update { it.copy(cloudSyncState = com.example.engine.cloud.SyncState.ERROR, cloudStatusMessage = err.localizedMessage ?: "Push failed") }
        },
      )
    }
  }

  fun downloadCloudProject(context: Context, project: com.example.engine.cloud.CloudProjectDoc) {
    viewModelScope.launch {
      val parsed = withContext(Dispatchers.Default) {
        runCatching {
          com.example.engine.scene.SceneManager.deserializeSceneData(org.json.JSONObject(project.sceneJson))
        }.getOrNull()
      }
      if (parsed == null) {
        _uiState.update { it.copy(cloudStatusMessage = "Could not parse cloud scene payload.") }
      } else {
        pushUndoSnapshot(_uiState.value.sceneData)
        _uiState.update {
          it.copy(
            sceneData = parsed,
            projectName = project.name,
            activeCloudProjectId = project.id,
            activeCloudBaseVersion = project.version,
            cloudSyncState = com.example.engine.cloud.SyncState.SYNCED,
            cloudStatusMessage = "Opened '${project.name}' (v${project.version})",
            hasUnsavedChanges = false,
          )
        }
        attachProjectSubListeners(context.applicationContext, project.id)
      }
    }
  }

  fun deleteCloudProject(context: Context, project: com.example.engine.cloud.CloudProjectDoc) {
    viewModelScope.launch {
      getCloudRepo(context.applicationContext).deleteCloudProject(project.id).fold(
        onSuccess = {
          _uiState.update {
            it.copy(
              activeCloudProjectId = if (it.activeCloudProjectId == project.id) null else it.activeCloudProjectId,
              cloudStatusMessage = "Deleted '${project.name}'",
            )
          }
        },
        onFailure = { err -> _uiState.update { it.copy(cloudStatusMessage = err.localizedMessage ?: "Delete failed") } },
      )
    }
  }

  fun setCloudProjectVisibility(context: Context, project: com.example.engine.cloud.CloudProjectDoc, visibility: com.example.engine.cloud.ProjectVisibility) {
    viewModelScope.launch {
      getCloudRepo(context.applicationContext).setProjectVisibility(project, visibility).fold(
        onSuccess = { _uiState.update { it.copy(cloudStatusMessage = "Visibility set to ${visibility.label}") } },
        onFailure = { err -> _uiState.update { it.copy(cloudStatusMessage = err.localizedMessage ?: "Update failed") } },
      )
    }
  }

  fun inviteCloudCollaborator(context: Context, project: com.example.engine.cloud.CloudProjectDoc, email: String, role: com.example.engine.cloud.CollaboratorRole) {
    viewModelScope.launch {
      getCloudRepo(context.applicationContext).inviteCollaborator(project, email, role).fold(
        onSuccess = { _uiState.update { it.copy(cloudStatusMessage = "Invited $email as ${role.label}") } },
        onFailure = { err -> _uiState.update { it.copy(cloudStatusMessage = err.localizedMessage ?: "Invite failed") } },
      )
    }
  }

  fun restoreCloudVersion(version: com.example.engine.cloud.CloudVersionDoc) {
    viewModelScope.launch {
      val parsed = withContext(Dispatchers.Default) {
        runCatching {
          com.example.engine.scene.SceneManager.deserializeSceneData(org.json.JSONObject(version.sceneJson))
        }.getOrNull()
      }
      if (parsed == null) {
        _uiState.update { it.copy(cloudStatusMessage = "Failed to restore v${version.version}") }
      } else {
        pushUndoSnapshot(_uiState.value.sceneData)
        _uiState.update {
          it.copy(
            sceneData = parsed,
            hasUnsavedChanges = true,
            cloudStatusMessage = "Restored snapshot v${version.version} locally (push to save as latest).",
          )
        }
      }
    }
  }

  fun publishActiveMaterialAsSharedAsset(context: Context, name: String) {
    val mat = _uiState.value.activeMaterial ?: run {
      _uiState.update { it.copy(cloudStatusMessage = "No active material to publish.") }
      return
    }
    val payload = org.json.JSONObject().apply {
      put("name", name)
      put("r", mat.baseColor.getOrElse(0) { 0.8f }.toDouble())
      put("g", mat.baseColor.getOrElse(1) { 0.8f }.toDouble())
      put("b", mat.baseColor.getOrElse(2) { 0.8f }.toDouble())
      put("metallic", mat.metallic.toDouble())
      put("roughness", mat.roughness.toDouble())
    }.toString()
    viewModelScope.launch {
      getCloudRepo(context.applicationContext).publishSharedAsset(name, "Material", payload).fold(
        onSuccess = { _uiState.update { it.copy(cloudStatusMessage = "Published '$name' to Shared Library!") } },
        onFailure = { err -> _uiState.update { it.copy(cloudStatusMessage = err.localizedMessage ?: "Publish failed") } },
      )
    }
  }

  fun importSharedCloudAsset(asset: com.example.engine.cloud.CloudSharedAssetDoc) {
    runCatching {
      val o = org.json.JSONObject(asset.payloadJson)
      val matId = "mat_cloud_${UUID.randomUUID().toString().take(8)}"
      val mat = MaterialData(
        id = matId,
        name = asset.name,
        baseColor = floatArrayOf(
          o.optDouble("r", 0.7).toFloat(),
          o.optDouble("g", 0.7).toFloat(),
          o.optDouble("b", 0.7).toFloat(),
          1f,
        ),
        metallic = o.optDouble("metallic", 0.2).toFloat(),
        roughness = o.optDouble("roughness", 0.45).toFloat(),
        category = "Cloud Shared",
      )
      val cur = _uiState.value.sceneData
      pushUndoSnapshot(cur)
      _uiState.update {
        it.copy(
          sceneData = cur.copy(materials = cur.materials + (matId to mat)),
          activeMaterialId = matId,
          hasUnsavedChanges = true,
          cloudStatusMessage = "Imported '${asset.name}' material.",
        )
      }
    }.onFailure {
      _uiState.update { st -> st.copy(cloudStatusMessage = "Failed to import asset: ${it.message}") }
    }
  }

  fun flushOfflineCloudQueue(context: Context) {
    val appCtx = context.applicationContext
    val q = _uiState.value.offlineCloudQueue
    if (q.isEmpty()) return
    if (!com.example.engine.cloud.CloudCollabRepository.isNetworkAvailable(appCtx)) {
      _uiState.update { it.copy(isNetworkOnline = false, cloudStatusMessage = "Still offline.") }
      return
    }
    viewModelScope.launch {
      val remaining = mutableListOf<com.example.engine.cloud.OfflineQueueEntry>()
      var syncedCount = 0
      for (entry in q) {
        val res = getCloudRepo(appCtx).pushProjectUpdate(entry.projectId, entry.sceneJson, entry.baseVersion, entry.summary)
        val conflict = res.getOrNull()?.second
        if (res.isSuccess && conflict == null) {
          syncedCount++
        } else {
          remaining.add(entry)
          if (conflict != null) _uiState.update { it.copy(cloudConflict = conflict, cloudSyncState = com.example.engine.cloud.SyncState.CONFLICT) }
        }
      }
      withContext(Dispatchers.IO) { com.example.engine.cloud.CloudConflictResolver.saveOfflineQueue(appCtx, remaining) }
      _uiState.update {
        it.copy(
          offlineCloudQueue = remaining,
          cloudStatusMessage = "Synced $syncedCount queued edit(s); ${remaining.size} remaining.",
        )
      }
    }
  }

  fun resolveCloudConflictKeepLocal(context: Context) {
    pushActiveCloudProject(context, "Conflict resolved (kept local)", forceOverwrite = true)
  }

  fun resolveCloudConflictAcceptRemote() {
    val c = _uiState.value.cloudConflict ?: return
    viewModelScope.launch {
      val parsed = withContext(Dispatchers.Default) {
        runCatching {
          com.example.engine.scene.SceneManager.deserializeSceneData(org.json.JSONObject(c.remoteSceneJson))
        }.getOrNull()
      }
      if (parsed != null) {
        pushUndoSnapshot(_uiState.value.sceneData)
        _uiState.update {
          it.copy(
            sceneData = parsed,
            activeCloudBaseVersion = c.remoteVersion,
            cloudConflict = null,
            cloudSyncState = com.example.engine.cloud.SyncState.SYNCED,
            cloudStatusMessage = "Accepted remote v${c.remoteVersion}.",
          )
        }
      }
    }
  }

  fun resolveCloudConflictSaveCopy(context: Context) {
    val c = _uiState.value.cloudConflict ?: return
    _uiState.update { it.copy(cloudConflict = null) }
    uploadNewCloudProject(context, "${c.projectName} (Copy)", "Saved local conflict branch from v${c.localBaseVersion}", com.example.engine.cloud.ProjectVisibility.PRIVATE)
  }

  private fun pushUndo() = pushUndoSnapshot(_uiState.value.sceneData)

  // ==================== NEXORA @CONNECT ====================

  private var nexoraBridge: StudioNexoraBridge? = null

  fun attachNexoraBridge(context: Context) {
    val appCtx = context.applicationContext
    com.example.engine.nexora.NexoraConnectRuntime.initialize(appCtx)
    if (nexoraBridge == null) {
      val bridge = StudioNexoraBridge(this, appCtx)
      nexoraBridge = bridge
      com.example.engine.nexora.NexoraConnectRuntime.attachEngineBridge(bridge)
    }
  }

  fun openNexoraConnectSheet(context: Context) {
    attachNexoraBridge(context)
    com.example.engine.nexora.NexoraConnectRuntime.currentPairingTokenOrRefresh()
    _uiState.update { it.copy(showSettingsSheet = false, showNexoraConnectSheet = true) }
  }

  fun closeNexoraConnectSheet() {
    _uiState.update { it.copy(showNexoraConnectSheet = false) }
  }

  internal fun replaceObjectPrimitivesFromNexora(
    objectId: String,
    primitives: List<MeshPrimitive>,
    status: String,
  ): SceneObject? {
    val cur = _uiState.value.sceneData
    val existing = cur.findObject(objectId) ?: return null
    pushUndoSnapshot(cur)
    val updated = existing.copy(primitives = primitives)
    _uiState.update { st ->
      st.copy(
        sceneData = st.sceneData.copy(objects = st.sceneData.objects.map { if (it.id == objectId) updated else it }),
        hasUnsavedChanges = true,
      )
    }
    showStatus(status)
    return updated
  }

  internal fun addOrUpdateMaterialFromNexora(material: MaterialData) {
    val cur = _uiState.value.sceneData
    pushUndoSnapshot(cur)
    _uiState.update {
      it.copy(
        sceneData = cur.copy(materials = cur.materials + (material.id to material)),
        activeMaterialId = material.id,
        hasUnsavedChanges = true,
      )
    }
  }

  override fun onCleared() {
    nexoraBridge?.let { com.example.engine.nexora.NexoraConnectRuntime.detachEngineBridge(it) }
    nexoraBridge = null
    autoSaveJob?.cancel()
    playbackJob?.cancel()
    statusJob?.cancel()
    simLoopJob?.cancel()
    vfxBakeCancelFlag?.set(true)
    vfxBakeJob?.cancel()
    cancelCloudListeners()
    powerEngineCollectJob?.cancel()
    powerEngineManager?.dispose()
    powerEngineManager = null
    importCancelled.set(true)
    importJob?.cancel()
    universalExportCancelled.set(true)
    universalExportJob?.cancel()
    seqPlaybackJob?.cancel()
    seqExportCancelled.set(true)
    seqExportJob?.cancel()
    ai3dCancelled.set(true)
    ai3dActiveCall.getAndSet(null)?.cancel()
    ai3dJob?.cancel()
    renderCancelled.set(true)
    exportCancelled.set(true)
    renderJob?.cancel()
    exportJob?.cancel()
    com.example.engine.diagnostics.MemoryPressureMonitor.unregister(memoryPressureListener)
    com.example.engine.device.DeviceCapabilityEngine.unregisterListener(deviceProfileListener)
    undoStack.clear()
    redoStack.clear()
    nodeBaseMeshes.clear()
    modifierBasePrimitives.clear()
    sculptVertexMasks.clear()
    compSourceBitmap = null
    super.onCleared()
  }
}

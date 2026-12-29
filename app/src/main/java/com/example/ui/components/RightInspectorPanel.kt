package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Architecture
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.JoinFull
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.math.Vec3
import com.example.engine.scene.AnimationClip
import com.example.engine.scene.CameraSettings
import com.example.engine.scene.LightSettings
import com.example.engine.scene.LightType
import com.example.engine.scene.MaterialData
import com.example.engine.scene.ObjectType
import com.example.engine.scene.SceneData
import com.example.engine.scene.SceneObject
import com.example.engine.scene.SelectionMode
import com.example.engine.physics.PhysicsBodySettings
import com.example.engine.physics.PhysicsWorldSettings
import com.example.engine.rig.RigSettings
import com.example.engine.scene.SceneCollection
import com.example.engine.scene.Transform
import com.example.engine.scene.ViewportSettings
import com.example.engine.sculpt.SculptSettings
import com.example.engine.vfx.VfxSettings
import com.example.ui.theme.AxisBlue
import com.example.ui.theme.AxisGreen
import com.example.ui.theme.AxisRed
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDangerDim
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import com.example.ui.viewmodel.InspectorTab

@Composable
fun RightInspectorPanel(
  sceneData: SceneData,
  selectedObject: SceneObject?,
  selectedObjectIds: Set<String>,
  selectionMode: SelectionMode,
  subSelectionCount: Int,
  activeMaterial: MaterialData?,
  activeClip: AnimationClip?,
  activeTab: InspectorTab,
  isPlaying: Boolean,
  isLooping: Boolean,
  currentFrame: Float,
  startFrame: Int,
  endFrame: Int,
  fps: Int,
  playbackSpeed: Float,
  onSelectTab: (InspectorTab) -> Unit,
  onClose: () -> Unit,
  onSelectObject: (String) -> Unit,
  onToggleVisibility: (String) -> Unit,
  onDuplicateObject: (String) -> Unit,
  onDeleteObject: (String) -> Unit,
  onRenameObject: (String, String) -> Unit,
  onResetTransform: () -> Unit,
  onTransformBegin: () -> Unit,
  onTransformChange: (String, Transform) -> Unit,
  onTransformEnd: () -> Unit,
  onExtrude: () -> Unit,
  onInset: () -> Unit,
  onBevel: () -> Unit,
  onTranslateSubSelection: (Vec3) -> Unit,
  onCombine: () -> Unit,
  onSeparate: () -> Unit,
  onSelectMaterial: (String) -> Unit,
  onCreateMaterial: () -> Unit,
  onAssignMaterial: (String) -> Unit,
  onUpdateMaterial: (baseColor: FloatArray?, metallic: Float?, roughness: Float?, opacity: Float?, normalScale: Float?, recordUndo: Boolean) -> Unit,
  onImportBaseTexture: () -> Unit,
  onImportNormalMap: () -> Unit,
  onRemoveTexture: (Boolean) -> Unit,
  onOpenTexturePainter: () -> Unit,
  onSelectClip: (String) -> Unit,
  onTogglePlay: () -> Unit,
  onStopReset: () -> Unit,
  onToggleLoop: () -> Unit,
  onSetFps: (Int) -> Unit,
  onSetSpeed: (Float) -> Unit,
  onSetFrameRange: (Int, Int) -> Unit,
  onAddKeyframe: () -> Unit,
  onDeleteKeyframe: () -> Unit,
  settings: ViewportSettings,
  onAddCamera: () -> Unit,
  onSwitchCamera: (String, Boolean) -> Unit,
  onToggleUseSceneCamera: (Boolean) -> Unit,
  onUpdateCameraSettings: (String, CameraSettings) -> Unit,
  onAddLight: (LightType) -> Unit,
  onUpdateLightSettings: (String, LightSettings) -> Unit,
  onUpdateSettings: ((ViewportSettings) -> ViewportSettings) -> Unit,
  onImportModel: () -> Unit,
  // Steps 11-14 props
  sculptSettings: SculptSettings = SculptSettings(),
  onUpdateSculptSettings: ((SculptSettings) -> SculptSettings) -> Unit = {},
  onSubdivideForSculpt: () -> Unit = {},
  onVoxelRemeshForSculpt: (() -> Unit)? = null,
  onInvertSculptMask: (() -> Unit)? = null,
  onClearSculptMask: (() -> Unit)? = null,
  sculptMaskedCount: Int = 0,
  rigSettings: RigSettings = RigSettings(),
  hasSavedRig: Boolean = false,
  onCreateHumanArmature: () -> Unit = {},
  onBindSelectedMesh: () -> Unit = {},
  onUpdateRigSettings: ((RigSettings) -> RigSettings) -> Unit = {},
  onSolveArmIk: (Boolean) -> Unit = {},
  onResetRigPose: () -> Unit = {},
  onSaveRig: () -> Unit = {},
  onLoadRig: () -> Unit = {},
  physicsWorld: PhysicsWorldSettings = PhysicsWorldSettings(),
  selectedBodySettings: PhysicsBodySettings = PhysicsBodySettings(),
  onTogglePhysicsSim: (Boolean) -> Unit = {},
  onResetPhysicsSim: () -> Unit = {},
  onUpdatePhysicsWorld: ((PhysicsWorldSettings) -> PhysicsWorldSettings) -> Unit = {},
  onUpdatePhysicsBody: (String, PhysicsBodySettings) -> Unit = { _, _ -> },
  onAddClothSheet: () -> Unit = {},
  vfxSettings: VfxSettings = VfxSettings(),
  onUpdateVfxSettings: ((VfxSettings) -> VfxSettings) -> Unit = {},
  onTriggerExplosion: () -> Unit = {},
  onResetVfx: () -> Unit = {},
  // Step 19 Scene Management props
  activeSceneName: String = "Scene 1",
  collections: List<SceneCollection> = emptyList(),
  onToggleLock: (String) -> Unit = {},
  onSetParent: (childId: String, parentId: String?) -> Unit = { _, _ -> },
  onOpenSceneManager: () -> Unit = {},
  onCreateCollection: () -> Unit = {},
  onAssignToCollection: (objectId: String, collectionId: String) -> Unit = { _, _ -> },
  onToggleCollectionVisibility: (String) -> Unit = {},
  onToggleCollectionLock: (String) -> Unit = {},
  importEnabled: Boolean = true,
  hasSelectedFaces: Boolean = false,
  onOpenMaterialLibrary: () -> Unit = {},
  onAssignMaterialToFaces: (String) -> Unit = {},
  onUpdateExtendedPbr: (Float?, Float?, Float?) -> Unit = { _, _, _ -> },
  savedRigPoses: List<com.example.engine.rig.SavedPose> = emptyList(),
  lastRigDeformationMessage: String? = null,
  onAddRigChildBone: () -> Unit = {},
  onDeleteSelectedRigBone: () -> Unit = {},
  onMirrorSelectedRigBonePose: () -> Unit = {},
  onAddRigLimitConstraint: () -> Unit = {},
  onApplyRigConstraints: () -> Unit = {},
  onClearRigVertexGroup: (String) -> Unit = {},
  onNormalizeRigWeights: () -> Unit = {},
  onMirrorRigVertexWeights: (String) -> Unit = {},
  onSaveRigPose: (String) -> Unit = {},
  onLoadRigPose: (com.example.engine.rig.SavedPose) -> Unit = {},
  onDeleteRigPose: (String) -> Unit = {},
  onRunRigDeformationTest: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var renameTarget by remember { mutableStateOf<SceneObject?>(null) }

  Surface(
    modifier = modifier
      .fillMaxHeight()
      .border(1.dp, StudioBorder, RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)),
    shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
    color = StudioPanel,
    tonalElevation = 6.dp,
    shadowElevation = 10.dp,
  ) {
    Column(modifier = Modifier.fillMaxHeight()) {
      // Scrollable 9-tab studio strip: Scene | Edit | Sculpt | Rig | Mat | Phys | VFX | Cam | Anim
      Row(
        modifier = Modifier.fillMaxWidth().height(48.dp).padding(start = 4.dp, end = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          InspectorTabButton(Icons.Rounded.AccountTree, "Scene", activeTab == InspectorTab.OUTLINER, "inspector_tab_outliner", { onSelectTab(InspectorTab.OUTLINER) }, Modifier.width(50.dp))
          InspectorTabButton(Icons.Rounded.Architecture, "Edit", activeTab == InspectorTab.EDIT, "inspector_tab_edit", { onSelectTab(InspectorTab.EDIT) }, Modifier.width(46.dp))
          InspectorTabButton(Icons.Rounded.Brush, "Sculpt", activeTab == InspectorTab.SCULPT, "inspector_tab_sculpt", { onSelectTab(InspectorTab.SCULPT) }, Modifier.width(52.dp))
          InspectorTabButton(Icons.Rounded.AccessibilityNew, "Rig", activeTab == InspectorTab.RIG, "inspector_tab_rig", { onSelectTab(InspectorTab.RIG) }, Modifier.width(44.dp))
          InspectorTabButton(Icons.Rounded.Palette, "Mat", activeTab == InspectorTab.MATERIAL, "inspector_tab_material", { onSelectTab(InspectorTab.MATERIAL) }, Modifier.width(44.dp))
          InspectorTabButton(Icons.Rounded.Grain, "Phys", activeTab == InspectorTab.PHYSICS, "inspector_tab_physics", { onSelectTab(InspectorTab.PHYSICS) }, Modifier.width(46.dp))
          InspectorTabButton(Icons.Rounded.AutoAwesome, "VFX", activeTab == InspectorTab.VFX, "inspector_tab_vfx", { onSelectTab(InspectorTab.VFX) }, Modifier.width(44.dp))
          InspectorTabButton(Icons.Rounded.Videocam, "Cam", activeTab == InspectorTab.CAMERA_LIGHT, "inspector_tab_camera_light", { onSelectTab(InspectorTab.CAMERA_LIGHT) }, Modifier.width(44.dp))
          InspectorTabButton(Icons.Rounded.Timeline, "Anim", activeTab == InspectorTab.ANIMATION, "inspector_tab_animation", { onSelectTab(InspectorTab.ANIMATION) }, Modifier.width(48.dp))
        }
        IconButton(onClick = onClose, modifier = Modifier.testTag("close_inspector_button")) {
          Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = StudioTextSecondary, modifier = Modifier.size(18.dp))
        }
      }

      Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))

      when (activeTab) {
        InspectorTab.OUTLINER -> OutlinerTab(
          sceneData = sceneData,
          activeSceneName = activeSceneName,
          collections = collections,
          selectedObjectId = selectedObject?.id,
          selectedObjectIds = selectedObjectIds,
          onSelectObject = onSelectObject,
          onToggleVisibility = onToggleVisibility,
          onToggleLock = onToggleLock,
          onSetParent = onSetParent,
          onOpenSceneManager = onOpenSceneManager,
          onCreateCollection = onCreateCollection,
          onAssignToCollection = onAssignToCollection,
          onToggleCollectionVisibility = onToggleCollectionVisibility,
          onToggleCollectionLock = onToggleCollectionLock,
          onDuplicateObject = onDuplicateObject,
          onDeleteObject = onDeleteObject,
          onCombine = onCombine,
          onSeparate = onSeparate,
          onImportModel = onImportModel,
          importEnabled = importEnabled,
          modifier = Modifier.weight(1f),
        )

        InspectorTab.EDIT -> EditModelingTab(
          sceneData = sceneData,
          selectedObject = selectedObject,
          selectedCount = selectedObjectIds.size,
          selectionMode = selectionMode,
          subSelectionCount = subSelectionCount,
          onRequestRename = { renameTarget = it },
          onDuplicate = onDuplicateObject,
          onDelete = onDeleteObject,
          onResetTransform = onResetTransform,
          onTransformBegin = onTransformBegin,
          onTransformChange = onTransformChange,
          onTransformEnd = onTransformEnd,
          onExtrude = onExtrude,
          onInset = onInset,
          onBevel = onBevel,
          onTranslateSubSelection = onTranslateSubSelection,
          onCombine = onCombine,
          onSeparate = onSeparate,
          modifier = Modifier.weight(1f),
        )

        InspectorTab.SCULPT -> SculptTab(
          selectedObject = selectedObject,
          settings = sculptSettings,
          onUpdateSettings = onUpdateSculptSettings,
          onSubdivide = onSubdivideForSculpt,
          onVoxelRemesh = onVoxelRemeshForSculpt,
          onInvertMask = onInvertSculptMask,
          onClearMask = onClearSculptMask,
          maskVertexCount = sculptMaskedCount,
          modifier = Modifier.weight(1f),
        )

        InspectorTab.RIG -> RiggingTab(
          sceneData = sceneData,
          selectedObject = selectedObject,
          rigSettings = rigSettings,
          hasSavedRig = hasSavedRig,
          onCreateHumanArmature = onCreateHumanArmature,
          onBindSelectedMesh = onBindSelectedMesh,
          onUpdateRigSettings = onUpdateRigSettings,
          onSelectBone = onSelectObject,
          onTransformChange = onTransformChange,
          onSolveArmIk = onSolveArmIk,
          onResetPose = onResetRigPose,
          onSaveRig = onSaveRig,
          onLoadRig = onLoadRig,
          savedPoses = savedRigPoses,
          lastDeformationMessage = lastRigDeformationMessage,
          onAddChildBone = onAddRigChildBone,
          onDeleteSelectedBone = onDeleteSelectedRigBone,
          onMirrorSelectedBonePose = onMirrorSelectedRigBonePose,
          onAddLimitConstraint = onAddRigLimitConstraint,
          onApplyConstraints = onApplyRigConstraints,
          onClearVertexGroup = onClearRigVertexGroup,
          onNormalizeWeights = onNormalizeRigWeights,
          onMirrorVertexWeights = onMirrorRigVertexWeights,
          onSavePose = onSaveRigPose,
          onLoadPose = onLoadRigPose,
          onDeletePose = onDeleteRigPose,
          onRunDeformationTest = onRunRigDeformationTest,
          modifier = Modifier.weight(1f),
        )

        InspectorTab.PHYSICS -> PhysicsTab(
          selectedObject = selectedObject,
          worldSettings = physicsWorld,
          selectedBodySettings = selectedBodySettings,
          onToggleSimulation = onTogglePhysicsSim,
          onResetSimulation = onResetPhysicsSim,
          onUpdateWorld = onUpdatePhysicsWorld,
          onUpdateBody = onUpdatePhysicsBody,
          onAddClothSheet = onAddClothSheet,
          modifier = Modifier.weight(1f),
        )

        InspectorTab.VFX -> VfxTab(
          settings = vfxSettings,
          onUpdateSettings = onUpdateVfxSettings,
          onTriggerExplosion = onTriggerExplosion,
          onResetVfx = onResetVfx,
          modifier = Modifier.weight(1f),
        )

        InspectorTab.MATERIAL -> MaterialEditorTab(
          sceneData = sceneData,
          activeMaterial = activeMaterial,
          selectedObject = selectedObject,
          onSelectMaterial = onSelectMaterial,
          onCreateMaterial = onCreateMaterial,
          onAssignMaterial = onAssignMaterial,
          onUpdateMaterial = onUpdateMaterial,
          onImportBaseTexture = onImportBaseTexture,
          onImportNormalMap = onImportNormalMap,
          onRemoveTexture = onRemoveTexture,
          onOpenTexturePainter = onOpenTexturePainter,
          hasSelectedFaces = hasSelectedFaces,
          onOpenMaterialLibrary = onOpenMaterialLibrary,
          onAssignMaterialToFaces = onAssignMaterialToFaces,
          onUpdateExtendedPbr = onUpdateExtendedPbr,
          modifier = Modifier.weight(1f),
        )

        InspectorTab.CAMERA_LIGHT -> CameraLightTab(
          sceneData = sceneData,
          selectedObject = selectedObject,
          settings = settings,
          onAddCamera = onAddCamera,
          onSwitchCamera = onSwitchCamera,
          onToggleUseSceneCamera = onToggleUseSceneCamera,
          onUpdateCameraSettings = onUpdateCameraSettings,
          onAddLight = onAddLight,
          onSelectObject = onSelectObject,
          onUpdateLightSettings = onUpdateLightSettings,
          onTransformChange = onTransformChange,
          onUpdateSettings = onUpdateSettings,
          modifier = Modifier.weight(1f),
        )

        InspectorTab.ANIMATION -> AnimationPanelTab(
          sceneData = sceneData,
          selectedObject = selectedObject,
          activeClip = activeClip,
          isPlaying = isPlaying,
          isLooping = isLooping,
          currentFrame = currentFrame,
          startFrame = startFrame,
          endFrame = endFrame,
          fps = fps,
          playbackSpeed = playbackSpeed,
          onSelectClip = onSelectClip,
          onTogglePlay = onTogglePlay,
          onStopReset = onStopReset,
          onToggleLoop = onToggleLoop,
          onSetFps = onSetFps,
          onSetSpeed = onSetSpeed,
          onSetFrameRange = onSetFrameRange,
          onAddKeyframe = onAddKeyframe,
          onDeleteKeyframe = onDeleteKeyframe,
          onSelectObject = onSelectObject,
          onTransformChange = onTransformChange,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }

  renameTarget?.let { obj ->
    RenameTextDialog(
      title = stringResource(R.string.action_rename),
      initialValue = obj.name,
      onDismiss = { renameTarget = null },
      onConfirm = { newName ->
        onRenameObject(obj.id, newName)
        renameTarget = null
      },
    )
  }
}

@Composable
private fun InspectorTabButton(
  icon: ImageVector,
  label: String,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .height(36.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) StudioOrangeDim else Color.Transparent)
      .clickable(onClick = onClick)
      .padding(horizontal = 2.dp)
      .testTag(testTag),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(icon, contentDescription = label, tint = if (selected) StudioOrange else StudioTextMuted, modifier = Modifier.size(14.dp))
      Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) StudioOrange else StudioTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

private data class OutlinerRowItem(val obj: SceneObject, val depth: Int)

private fun flattenHierarchy(scene: SceneData): List<OutlinerRowItem> {
  val childrenMap = scene.objects.groupBy { it.parentId }
  val out = mutableListOf<OutlinerRowItem>()
  val visited = mutableSetOf<String>()
  fun visit(obj: SceneObject, depth: Int) {
    if (!visited.add(obj.id)) return
    out.add(OutlinerRowItem(obj, depth))
    childrenMap[obj.id]?.forEach { child -> visit(child, depth + 1) }
  }
  scene.objects.filter { it.parentId == null || scene.findObject(it.parentId) == null }.forEach { visit(it, 0) }
  return out
}

@Composable
private fun OutlinerTab(
  sceneData: SceneData,
  activeSceneName: String,
  collections: List<SceneCollection>,
  selectedObjectId: String?,
  selectedObjectIds: Set<String>,
  onSelectObject: (String) -> Unit,
  onToggleVisibility: (String) -> Unit,
  onToggleLock: (String) -> Unit,
  onSetParent: (String, String?) -> Unit,
  onOpenSceneManager: () -> Unit,
  onCreateCollection: () -> Unit,
  onAssignToCollection: (String, String) -> Unit,
  onToggleCollectionVisibility: (String) -> Unit,
  onToggleCollectionLock: (String) -> Unit,
  onDuplicateObject: (String) -> Unit,
  onDeleteObject: (String) -> Unit,
  onCombine: () -> Unit,
  onSeparate: () -> Unit,
  onImportModel: () -> Unit,
  importEnabled: Boolean = true,
  modifier: Modifier = Modifier,
) {
  var filterType by remember { mutableStateOf<ObjectType?>(null) }
  var pendingParentChildId by remember { mutableStateOf<String?>(null) }
  val allRows = remember(sceneData.objects) { flattenHierarchy(sceneData) }
  val rows = remember(allRows, filterType) {
    if (filterType == null) allRows else allRows.filter { it.obj.type == filterType }
  }
  Column(modifier = modifier.fillMaxWidth()) {
    // Active scene bar + Scene Manager trigger
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier
          .weight(1f)
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(8.dp))
          .background(StudioSurface)
          .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
          .clickable(onClick = onOpenSceneManager)
          .padding(horizontal = 8.dp, vertical = 6.dp)
          .testTag("outliner_scene_switcher"),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.Layers, contentDescription = null, tint = StudioOrange, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(6.dp))
        Text(activeSceneName, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      CompactActionButton(Icons.Rounded.FolderOpen, "+Col", onCreateCollection, "outliner_new_collection")
    }

    // Type Filter Chips (All / Mesh / Cam / Light / Bone)
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      listOf(
        null to "All",
        ObjectType.MESH to "Mesh",
        ObjectType.CAMERA to "Cam",
        ObjectType.LIGHT to "Light",
        ObjectType.BONE to "Bone",
      ).forEach { (type, label) ->
        val sel = filterType == type
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(6.dp))
            .background(if (sel) StudioOrangeDim else StudioSurface)
            .clickable { filterType = type }
            .padding(horizontal = 7.dp, vertical = 3.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(label, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioOrange else StudioTextSecondary)
        }
      }
    }

    // Collections Strip
    if (collections.isNotEmpty()) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        collections.forEach { col ->
          Row(
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .background(StudioSurface.copy(alpha = 0.78f))
              .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
              .clickable {
                if (selectedObjectId != null) onAssignToCollection(selectedObjectId, col.id)
              }
              .padding(start = 6.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              "${col.name} (${col.objectIds.size})",
              style = MaterialTheme.typography.labelSmall,
              color = if (col.visible) StudioTextSecondary else StudioTextMuted,
            )
            IconButton(onClick = { onToggleCollectionVisibility(col.id) }) {
              Icon(
                if (col.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = "Toggle collection visibility",
                tint = StudioTextSecondary,
                modifier = Modifier.size(13.dp),
              )
            }
            IconButton(onClick = { onToggleCollectionLock(col.id) }) {
              Icon(
                if (col.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = "Toggle collection lock",
                tint = if (col.locked) StudioOrange else StudioTextMuted,
                modifier = Modifier.size(13.dp),
              )
            }
          }
        }
      }
    }

    if (pendingParentChildId != null) {
      Surface(
        color = StudioOrangeDim,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        shape = RoundedCornerShape(6.dp),
      ) {
        Text(
          "Tap target parent object in list (or tap again to cancel)",
          style = MaterialTheme.typography.labelSmall,
          color = StudioOrange,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp).clickable { pendingParentChildId = null },
        )
      }
    }

    LazyColumn(
      modifier = Modifier.weight(1f),
      contentPadding = PaddingValues(8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      items(rows, key = { it.obj.id }) { row ->
        val obj = row.obj
        val isSel = obj.id in selectedObjectIds || obj.id == selectedObjectId
        val icon = when (obj.type) {
          ObjectType.MESH -> Icons.Rounded.ViewInAr
          ObjectType.CAMERA -> Icons.Rounded.Videocam
          ObjectType.LIGHT -> Icons.Rounded.LightMode
          ObjectType.IMPORTED_ROOT -> Icons.Rounded.FolderOpen
          ObjectType.BONE -> Icons.Rounded.Workspaces
          ObjectType.EMPTY -> Icons.Rounded.AccountTree
        }
        val iconTint = when {
          isSel -> StudioOrange
          obj.type == ObjectType.LIGHT -> Color(0xFFFFD166)
          obj.type == ObjectType.CAMERA -> AxisBlue
          obj.type == ObjectType.BONE -> Color(0xFF4CCDF5)
          obj.type == ObjectType.IMPORTED_ROOT -> StudioOrange
          else -> StudioTextSecondary
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSel) StudioOrangeDim.copy(alpha = 0.72f) else StudioSurface.copy(alpha = 0.65f))
            .border(1.dp, if (isSel) StudioOrange.copy(alpha = 0.65f) else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable {
              val child = pendingParentChildId
              if (child != null && child != obj.id) {
                onSetParent(child, obj.id)
                pendingParentChildId = null
              } else {
                onSelectObject(obj.id)
              }
            }
            .padding(start = (8 + row.depth * 12).dp, end = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(8.dp))
          Text(
            text = obj.name,
            style = MaterialTheme.typography.labelLarge,
            color = if (obj.visible) StudioTextPrimary else StudioTextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
          )
          IconButton(onClick = { onToggleLock(obj.id) }) {
            Icon(
              imageVector = if (obj.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
              contentDescription = if (obj.locked) "Unlock object" else "Lock object",
              tint = if (obj.locked) StudioOrange else StudioTextMuted.copy(alpha = 0.45f),
              modifier = Modifier.size(15.dp),
            )
          }
          IconButton(onClick = { onToggleVisibility(obj.id) }) {
            Icon(
              imageVector = if (obj.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
              contentDescription = stringResource(R.string.action_toggle_visibility),
              tint = if (obj.visible) StudioTextSecondary else StudioTextMuted.copy(alpha = 0.55f),
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }
    }

    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(StudioBorder))
    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (selectedObjectId != null) {
        val selObj = sceneData.findObject(selectedObjectId)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          CompactActionButton(Icons.Rounded.ContentCopy, "Dup", { onDuplicateObject(selectedObjectId) }, "outliner_duplicate_button", Modifier.weight(1f))
          CompactActionButton(Icons.Rounded.DeleteOutline, "Del", { onDeleteObject(selectedObjectId) }, "outliner_delete_button", Modifier.weight(1f), isDanger = true)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          CompactActionButton(Icons.Rounded.Link, "Parent", { pendingParentChildId = selectedObjectId }, "outliner_parent_button", Modifier.weight(1f))
          CompactActionButton(Icons.Rounded.LinkOff, "Unparent", { onSetParent(selectedObjectId, null) }, "outliner_unparent_button", Modifier.weight(1f), isDanger = selObj?.parentId == null)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          CompactActionButton(Icons.Rounded.JoinFull, "Combine", onCombine, "outliner_combine_button", Modifier.weight(1f))
          CompactActionButton(Icons.AutoMirrored.Rounded.CallSplit, "Separate", onSeparate, "outliner_separate_button", Modifier.weight(1f))
        }
      }
      Button(
        onClick = onImportModel,
        enabled = importEnabled,
        modifier = Modifier.fillMaxWidth().height(42.dp).testTag("outliner_import_button"),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = StudioOrange, contentColor = Color(0xFF14161A)),
      ) {
        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.action_import_model), style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}

@Composable
private fun EditModelingTab(
  sceneData: SceneData,
  selectedObject: SceneObject?,
  selectedCount: Int,
  selectionMode: SelectionMode,
  subSelectionCount: Int,
  onRequestRename: (SceneObject) -> Unit,
  onDuplicate: (String) -> Unit,
  onDelete: (String) -> Unit,
  onResetTransform: () -> Unit,
  onTransformBegin: () -> Unit,
  onTransformChange: (String, Transform) -> Unit,
  onTransformEnd: () -> Unit,
  onExtrude: () -> Unit,
  onInset: () -> Unit,
  onBevel: () -> Unit,
  onTranslateSubSelection: (Vec3) -> Unit,
  onCombine: () -> Unit,
  onSeparate: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (selectedObject == null) {
    EmptySelectionState(modifier = modifier)
    return
  }
  val t = selectedObject.transform
  val bounds = remember(sceneData, selectedObject.id) { sceneData.worldBounds(selectedObject.id) }

  Column(
    modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Object header
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(selectedObject.name, style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
          IconButton(onClick = { onRequestRename(selectedObject) }) {
            Icon(Icons.Rounded.Edit, contentDescription = "Rename", tint = StudioTextSecondary, modifier = Modifier.size(16.dp))
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          CompactActionButton(Icons.Rounded.ContentCopy, "Dup", { onDuplicate(selectedObject.id) }, "inspector_duplicate_button", Modifier.weight(1f))
          CompactActionButton(Icons.Rounded.RestartAlt, "Reset", onResetTransform, "inspector_reset_transform_button", Modifier.weight(1f))
          CompactActionButton(Icons.Rounded.DeleteOutline, "Del", { onDelete(selectedObject.id) }, "inspector_delete_button", Modifier.weight(1f), isDanger = true)
        }
      }
    }

    // Mesh Modeling Operations Card (STEP 4)
    if (selectedObject.type == ObjectType.MESH) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = StudioSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange.copy(alpha = 0.4f)),
      ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Modeling Tools", style = MaterialTheme.typography.titleSmall, color = StudioOrange)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ModelingButton("Extrude", onExtrude, "modeling_extrude_button", Modifier.weight(1f))
            ModelingButton("Inset", onInset, "modeling_inset_button", Modifier.weight(1f))
            ModelingButton("Bevel", onBevel, "modeling_bevel_button", Modifier.weight(1f))
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CompactActionButton(Icons.Rounded.JoinFull, if (selectedCount > 1) "Combine ($selectedCount)" else "Combine", onCombine, "modeling_combine_button", Modifier.weight(1f))
            CompactActionButton(Icons.AutoMirrored.Rounded.CallSplit, "Separate", onSeparate, "modeling_separate_button", Modifier.weight(1f))
          }

          if (selectionMode != SelectionMode.OBJECT) {
            Text(
              text = "${selectionMode.name} Edit ($subSelectionCount selected) — Nudge",
              style = MaterialTheme.typography.labelSmall,
              color = StudioTextSecondary,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              NudgeBtn("+X", AxisRed) { onTranslateSubSelection(Vec3(0.15f, 0f, 0f)) }
              NudgeBtn("−X", AxisRed) { onTranslateSubSelection(Vec3(-0.15f, 0f, 0f)) }
              NudgeBtn("+Y", AxisGreen) { onTranslateSubSelection(Vec3(0f, 0.15f, 0f)) }
              NudgeBtn("−Y", AxisGreen) { onTranslateSubSelection(Vec3(0f, -0.15f, 0f)) }
              NudgeBtn("+Z", AxisBlue) { onTranslateSubSelection(Vec3(0f, 0f, 0.15f)) }
              NudgeBtn("−Z", AxisBlue) { onTranslateSubSelection(Vec3(0f, 0f, -0.15f)) }
            }
          }
        }
      }
    }

    Vector3ScrubGroup("Location", t.position, 0.025f, "m", null, onTransformBegin, { onTransformChange(selectedObject.id, t.copy(position = it)) }, onTransformEnd)
    Vector3ScrubGroup("Rotation (°)", t.rotationDeg, 0.6f, "°", null, onTransformBegin, { onTransformChange(selectedObject.id, t.copy(rotationDeg = it)) }, onTransformEnd)
    Vector3ScrubGroup("Scale", t.scale, 0.015f, "x", 0.05f, onTransformBegin, { onTransformChange(selectedObject.id, t.copy(scale = it)) }, onTransformEnd)

    // Object Info
    val subtreeIds = sceneData.subtreeIds(selectedObject.id)
    val vertCount = subtreeIds.sumOf { sceneData.findObject(it)?.vertexCount ?: 0 }
    val triCount = subtreeIds.sumOf { sceneData.findObject(it)?.triangleCount ?: 0 }
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = StudioSurface,
      border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.section_object_info), style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
        InfoRow("Type", selectedObject.type.name)
        InfoRow("Vertices", vertCount.toString())
        InfoRow("Triangles", triCount.toString())
        if (bounds.isValid) {
          val s = bounds.size
          InfoRow("Dimensions", "${fmt(s.x)} × ${fmt(s.y)} × ${fmt(s.z)}")
        }
      }
    }
  }
}

@Composable
private fun ModelingButton(label: String, onClick: () -> Unit, testTag: String, modifier: Modifier = Modifier) {
  Button(
    onClick = onClick,
    modifier = modifier.height(36.dp).testTag(testTag),
    shape = RoundedCornerShape(8.dp),
    colors = ButtonDefaults.buttonColors(containerColor = StudioOrangeDim, contentColor = StudioOrange),
    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
    border = androidx.compose.foundation.BorderStroke(1.dp, StudioOrange.copy(alpha = 0.55f)),
  ) {
    Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
  }
}

@Composable
private fun NudgeBtn(label: String, color: Color, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(6.dp))
      .background(color.copy(alpha = 0.18f))
      .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 5.dp, vertical = 5.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(label, style = StudioMonoStyle, color = color)
  }
}

@Composable
private fun Vector3ScrubGroup(
  title: String,
  value: Vec3,
  sensitivity: Float,
  suffix: String,
  minVal: Float?,
  onDragStart: () -> Unit,
  onValueChange: (Vec3) -> Unit,
  onDragEnd: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(10.dp),
    color = StudioSurface,
    border = androidx.compose.foundation.BorderStroke(1.dp, StudioBorder),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = StudioTextSecondary)
      AxisScrubRow("X", AxisRed, value.x, sensitivity, suffix, minVal, onDragStart, { onValueChange(value.copy(x = it)) }, onDragEnd)
      AxisScrubRow("Y", AxisGreen, value.y, sensitivity, suffix, minVal, onDragStart, { onValueChange(value.copy(y = it)) }, onDragEnd)
      AxisScrubRow("Z", AxisBlue, value.z, sensitivity, suffix, minVal, onDragStart, { onValueChange(value.copy(z = it)) }, onDragEnd)
    }
  }
}

@Composable
private fun AxisScrubRow(
  axis: String,
  axisColor: Color,
  value: Float,
  sensitivity: Float,
  suffix: String,
  minVal: Float?,
  onDragStart: () -> Unit,
  onValueChange: (Float) -> Unit,
  onDragEnd: () -> Unit,
) {
  val latestVal = remember(value) { mutableStateOf(value) }
  latestVal.value = value
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(32.dp)
      .clip(RoundedCornerShape(7.dp))
      .background(StudioSurfaceElevated)
      .border(1.dp, StudioBorder, RoundedCornerShape(7.dp))
      .pointerInput(axis, sensitivity) {
        detectHorizontalDragGestures(
          onDragStart = { onDragStart() },
          onDragEnd = { onDragEnd() },
          onDragCancel = { onDragEnd() },
          onHorizontalDrag = { _, dragAmount ->
            val next = latestVal.value + dragAmount * sensitivity
            onValueChange(if (minVal != null) next.coerceAtLeast(minVal) else next)
          },
        )
      },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(modifier = Modifier.width(24.dp).fillMaxHeight().background(axisColor.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
      Text(axis, style = StudioMonoStyle, color = axisColor)
    }
    Spacer(Modifier.width(8.dp))
    Text("${fmt(value)}$suffix", style = StudioMonoStyle, color = StudioTextPrimary, modifier = Modifier.weight(1f))
    Text("↔", style = MaterialTheme.typography.labelSmall, color = StudioTextMuted, modifier = Modifier.padding(end = 8.dp))
  }
}

@Composable
internal fun CompactActionButton(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
  isDanger: Boolean = false,
) {
  Row(
    modifier = modifier
      .minimumInteractiveComponentSize()
      .height(34.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(if (isDanger) StudioDangerDim else StudioSurfaceElevated)
      .border(1.dp, if (isDanger) StudioDanger.copy(alpha = 0.45f) else StudioBorderBright, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 6.dp)
      .testTag(testTag),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = label, tint = if (isDanger) StudioDanger else StudioTextPrimary, modifier = Modifier.size(13.dp))
    Spacer(Modifier.width(4.dp))
    Text(label, style = MaterialTheme.typography.labelMedium, color = if (isDanger) StudioDanger else StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun InfoRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = StudioTextMuted)
    Text(value, style = StudioMonoStyle, color = StudioTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun EmptySelectionState(modifier: Modifier = Modifier) {
  Column(modifier = modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
    Icon(Icons.Rounded.ViewInAr, contentDescription = null, tint = StudioTextMuted, modifier = Modifier.size(36.dp))
    Spacer(Modifier.height(10.dp))
    Text(stringResource(R.string.label_no_selection), style = MaterialTheme.typography.titleMedium, color = StudioTextPrimary)
    Spacer(Modifier.height(6.dp))
    Text(stringResource(R.string.label_tap_to_select), style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
  }
}

private fun fmt(value: Float): String = String.format("%.2f", value)

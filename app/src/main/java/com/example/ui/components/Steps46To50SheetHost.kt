package com.example.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.example.engine.scene.ObjectType
import com.example.ui.viewmodel.StudioUiState
import com.example.ui.viewmodel.StudioViewModel

/**
 * Modular host for Steps 46–50 bottom sheets and NEXORA @CONNECT to keep StudioScreen bytecode well under the 64 KB JVM method limit.
 */
@Composable
fun Steps46To50SheetHost(
  state: StudioUiState,
  viewModel: StudioViewModel,
  context: Context,
) {
  LaunchedEffect(context) {
    viewModel.attachNexoraBridge(context)
  }

  // Step 46: VFX Studio Sheet
  if (state.showVfxStudioSheet) {
    VfxStudioSheet(
      emitters = state.vfxEmitters,
      sceneObjects = state.sceneData.objects,
      vfxCache = state.vfxCache,
      isBaking = state.vfxBaking,
      bakeProgress = state.vfxBakeProgress,
      scrubFrame = state.vfxScrubFrame,
      chromaSettings = state.chromaKeySettings,
      rotoMask = state.rotoMask,
      lensSettings = state.lensEffectsSettings,
      lastTrackResult = state.lastMotionTrackResult,
      statusMessage = state.vfxStudioStatusMessage,
      onDismiss = { viewModel.closeVfxStudioSheet() },
      onAddEmitter = { viewModel.addVfxEmitter(it) },
      onUpdateEmitter = { viewModel.updateVfxEmitter(it) },
      onDeleteEmitter = { viewModel.deleteVfxEmitter(it) },
      onBakeEmitter = { viewModel.bakeVfxEmitter(it) },
      onCancelBake = { viewModel.cancelVfxBake() },
      onScrubCache = { viewModel.scrubVfxCache(it) },
      onClearCache = { viewModel.clearVfxCache() },
      onUpdateChroma = { viewModel.updateChromaKeySettings(it) },
      onUpdateMask = { viewModel.updateRotoMask(it) },
      onUpdateLens = { viewModel.updateLensEffectsSettings(it) },
      onRun2DTrackDemo = { viewModel.runMotionTrackDemo() },
      onSavePresetsJson = { viewModel.saveVfxPresetsJson(context) },
      onLoadPresetsJson = { viewModel.loadVfxPresetsJson(context) },
      onOpenCompositor = {
        viewModel.closeVfxStudioSheet()
        viewModel.openCompositor(context)
      },
    )
  }

  // Step 47: Advanced Camera Rig & Shots Sheet
  if (state.showCameraRigSheet) {
    CameraRigSheet(
      cameras = state.sceneData.cameras(),
      activeCameraId = state.settings.activeCameraId,
      sceneTargets = state.sceneData.objects.filter { it.type != ObjectType.CAMERA },
      shots = state.cameraShots,
      activePath = state.activeCameraPath,
      activeFramingGuide = state.activeFramingGuide,
      activeAspectRatio = state.cameraAspectRatio,
      currentFrame = state.currentFrame.toInt(),
      statusMessage = state.cameraRigStatusMessage,
      onDismiss = { viewModel.closeCameraRigSheet() },
      onCreateRig = { rig, tgt -> viewModel.createCameraRigPreset(rig, tgt) },
      onSelectCamera = { viewModel.selectSceneCamera(it) },
      onApplyConstraint = { viewModel.applyCameraConstraint(it) },
      onCreateOrbitPath = { camId, r, h, endF -> viewModel.createCameraOrbitPath(camId, r, h, endF) },
      onBakePathToTimeline = { viewModel.bakeCameraPathToTimeline(it) },
      onAddShot = { camId, sF, eF, ar -> viewModel.addCameraShot(camId, sF, eF, ar) },
      onDeleteShot = { viewModel.deleteCameraShot(it) },
      onJumpToShot = { viewModel.jumpToCameraShot(it) },
      onSetFramingGuide = { viewModel.setFramingGuide(it) },
      onSetAspectRatio = { viewModel.setCameraAspectRatio(it) },
      onSaveShotsJson = { viewModel.saveCameraShotsJson(context) },
      onLoadShotsJson = { viewModel.loadCameraShotsJson(context) },
    )
  }

  // Step 49: Sandboxed Plugin Manager Sheet
  if (state.showPluginManagerSheet) {
    PluginManagerSheet(
      installedPlugins = state.installedPlugins,
      errorLogs = state.pluginErrorLogs,
      pendingInstallManifest = state.pendingPluginInstallManifest,
      statusMessage = state.pluginStatusMessage,
      onDismiss = { viewModel.closePluginManagerSheet() },
      onToggleEnabled = { id, en -> viewModel.togglePluginEnabled(context, id, en) },
      onRunPlugin = { id -> viewModel.runInstalledPlugin(context, id) },
      onUninstallPlugin = { id -> viewModel.uninstallPlugin(context, id) },
      onRequestInstallFromJson = { raw -> viewModel.requestInstallPluginFromJson(raw) },
      onConfirmInstall = { approved -> viewModel.confirmInstallPlugin(context, approved) },
      onCancelInstall = { viewModel.cancelPendingPluginInstall() },
    )
  }

  // Step 50: Real Cloud Collaboration Sheet (Google Sign-In + Firestore)
  if (state.showCloudCollabSheet) {
    CloudCollabSheet(
      user = state.cloudUser,
      syncState = state.cloudSyncState,
      isOnline = state.isNetworkOnline,
      projects = state.cloudProjects,
      activeProjectId = state.activeCloudProjectId,
      versions = state.cloudVersions,
      activity = state.cloudActivity,
      sharedAssets = state.cloudSharedAssets,
      offlineQueue = state.offlineCloudQueue,
      conflict = state.cloudConflict,
      autoSync = state.autoCloudSync,
      statusMessage = state.cloudStatusMessage,
      onDismiss = { viewModel.closeCloudCollabSheet() },
      onSignInGoogle = { viewModel.signInGoogleForCloud(context) },
      onSignOut = { viewModel.signOutCloud(context) },
      onToggleAutoSync = { viewModel.toggleAutoCloudSync(it) },
      onUploadNewProject = { n, d, vis -> viewModel.uploadNewCloudProject(context, n, d, vis) },
      onSelectCloudProject = { proj -> viewModel.selectCloudProject(context, proj) },
      onPushActiveProject = { sum -> viewModel.pushActiveCloudProject(context, sum) },
      onDownloadProject = { proj -> viewModel.downloadCloudProject(context, proj) },
      onDeleteProject = { proj -> viewModel.deleteCloudProject(context, proj) },
      onSetVisibility = { proj, vis -> viewModel.setCloudProjectVisibility(context, proj, vis) },
      onInviteCollaborator = { proj, email, role -> viewModel.inviteCloudCollaborator(context, proj, email, role) },
      onRestoreVersion = { ver -> viewModel.restoreCloudVersion(ver) },
      onPublishActiveMaterialAsset = { name -> viewModel.publishActiveMaterialAsSharedAsset(context, name) },
      onImportSharedAsset = { asset -> viewModel.importSharedCloudAsset(asset) },
      onFlushOfflineQueue = { viewModel.flushOfflineCloudQueue(context) },
      onResolveConflictKeepLocal = { viewModel.resolveCloudConflictKeepLocal(context) },
      onResolveConflictAcceptRemote = { viewModel.resolveCloudConflictAcceptRemote() },
      onResolveConflictSaveCopy = { viewModel.resolveCloudConflictSaveCopy(context) },
    )
  }

  // NEXORA @CONNECT: Local AI App Connectivity Sheet
  if (state.showNexoraConnectSheet) {
    NexoraConnectSheet(
      onDismiss = { viewModel.closeNexoraConnectSheet() },
    )
  }
}

package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioTextSecondary

/**
 * Blender-inspired horizontal workspace switcher bar directly beneath TopStudioBar.
 * Provides 1-tap access to Scenes, Save/Recovery, Assets, Mocap, Video Editor, Compositor, Nodes, AI 3D, and Render.
 */
@Composable
fun StudioWorkspaceBar(
  activeSceneName: String,
  hasUnsavedChanges: Boolean,
  onOpenScenes: () -> Unit,
  onOpenSaveRecovery: () -> Unit,
  onOpenAssets: () -> Unit,
  onOpenMocap: () -> Unit,
  onOpenVideoEditor: () -> Unit,
  onOpenCompositor: () -> Unit,
  onOpenNodes: () -> Unit,
  onOpenAi3D: () -> Unit,
  onOpenAiHub: () -> Unit,
  onOpenRender: () -> Unit,
  onOpenImportExport: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxWidth().background(StudioBg.copy(alpha = 0.94f))) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 8.dp, vertical = 2.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      WorkspaceChip(Icons.Rounded.Layers, activeSceneName, onOpenScenes, "ws_scenes_button", highlight = false)
      WorkspaceChip(Icons.Rounded.Save, if (hasUnsavedChanges) "Save*" else "Save", onOpenSaveRecovery, "ws_save_button", highlight = hasUnsavedChanges, useWarningTint = hasUnsavedChanges)
      WorkspaceChip(Icons.Rounded.SwapHoriz, "3D I/O", onOpenImportExport, "ws_universal_io_button", highlight = true)
      WorkspaceChip(Icons.Rounded.Hub, "AI Hub", onOpenAiHub, "ws_ai_hub_button", highlight = true)
      WorkspaceChip(Icons.Rounded.AccessibilityNew, "Mocap", onOpenMocap, "ws_mocap_button", highlight = false)
      WorkspaceChip(Icons.Rounded.Inventory2, "Assets", onOpenAssets, "ws_assets_button", highlight = false)
      WorkspaceChip(Icons.Rounded.VideoLibrary, "Video", onOpenVideoEditor, "ws_video_button", highlight = false)
      WorkspaceChip(Icons.Rounded.AutoAwesomeMosaic, "Comp", onOpenCompositor, "ws_comp_button", highlight = false)
      WorkspaceChip(Icons.Rounded.Hub, "Nodes", onOpenNodes, "ws_nodes_button", highlight = false)
      WorkspaceChip(Icons.Rounded.AutoAwesome, "AI 3D", onOpenAi3D, "ws_ai3d_button", highlight = false)
      WorkspaceChip(Icons.Rounded.MovieCreation, "Render", onOpenRender, "ws_render_button", highlight = false)
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(1.dp)
        .align(Alignment.BottomCenter)
        .background(StudioBorder),
    )
  }
}

@Composable
private fun WorkspaceChip(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  tag: String,
  highlight: Boolean,
  useWarningTint: Boolean = false,
) {
  val accent = if (useWarningTint) StudioGold else StudioCyan
  val bg = when {
    useWarningTint -> StudioGold.copy(alpha = 0.14f)
    highlight -> StudioCyanDim
    else -> StudioBg
  }
  Row(
    modifier = Modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(7.dp))
      .background(bg)
      .border(1.dp, if (highlight || useWarningTint) accent.copy(alpha = 0.7f) else StudioBorder, RoundedCornerShape(7.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 5.dp)
      .testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = label, tint = if (highlight || useWarningTint) accent else StudioCyan.copy(alpha = 0.85f), modifier = Modifier.size(14.dp))
    Spacer(Modifier.width(5.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (highlight || useWarningTint) accent else StudioTextSecondary,
      maxLines = 1,
    )
  }
}

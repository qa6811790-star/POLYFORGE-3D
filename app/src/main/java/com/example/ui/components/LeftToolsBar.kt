package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.scene.TransformTool
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBlueDim
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun LeftToolsBar(
  activeTool: TransformTool,
  isMultiSelect: Boolean,
  hasSelection: Boolean,
  onSelectTool: (TransformTool) -> Unit,
  onToggleMultiSelect: () -> Unit,
  onAddMesh: () -> Unit,
  onFrameSelected: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .border(1.dp, StudioBorder, RoundedCornerShape(14.dp)),
    color = StudioPanel,
    tonalElevation = 4.dp,
    shadowElevation = 6.dp,
  ) {
    Column(
      modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      ToolItem(
        icon = Icons.Rounded.NearMe,
        contentDescription = stringResource(R.string.tool_select),
        selected = activeTool == TransformTool.SELECT,
        testTag = "tool_select_button",
        onClick = { onSelectTool(TransformTool.SELECT) },
      )
      ToolItem(
        icon = Icons.Rounded.OpenWith,
        contentDescription = stringResource(R.string.tool_move),
        selected = activeTool == TransformTool.MOVE,
        testTag = "tool_move_button",
        onClick = { onSelectTool(TransformTool.MOVE) },
      )
      ToolItem(
        icon = Icons.Rounded.RotateRight,
        contentDescription = stringResource(R.string.tool_rotate),
        selected = activeTool == TransformTool.ROTATE,
        testTag = "tool_rotate_button",
        onClick = { onSelectTool(TransformTool.ROTATE) },
      )
      ToolItem(
        icon = Icons.Rounded.ZoomOutMap,
        contentDescription = stringResource(R.string.tool_scale),
        selected = activeTool == TransformTool.SCALE,
        testTag = "tool_scale_button",
        onClick = { onSelectTool(TransformTool.SCALE) },
      )
      ToolItem(
        icon = Icons.Rounded.LibraryAddCheck,
        contentDescription = stringResource(R.string.action_multi_select),
        selected = isMultiSelect,
        activeBg = StudioBlueDim,
        activeAccent = StudioBlue,
        testTag = "tool_multi_select_button",
        onClick = onToggleMultiSelect,
      )

      Box(
        modifier = Modifier
          .padding(vertical = 4.dp)
          .width(24.dp)
          .height(1.dp)
          .background(StudioBorder),
      )

      ToolItem(
        icon = Icons.Rounded.Add,
        contentDescription = stringResource(R.string.action_add_mesh),
        selected = false,
        tintOverride = StudioTextPrimary,
        testTag = "tool_add_mesh_button",
        onClick = onAddMesh,
      )
      ToolItem(
        icon = Icons.Rounded.CenterFocusStrong,
        contentDescription = stringResource(R.string.action_focus),
        selected = false,
        enabled = hasSelection,
        testTag = "tool_frame_button",
        onClick = onFrameSelected,
      )
    }
  }
}

@Composable
private fun ToolItem(
  icon: ImageVector,
  contentDescription: String,
  selected: Boolean,
  testTag: String,
  enabled: Boolean = true,
  activeBg: Color = StudioOrangeDim,
  activeAccent: Color = StudioOrange,
  tintOverride: Color? = null,
  onClick: () -> Unit,
) {
  IconButton(
    onClick = onClick,
    enabled = enabled,
    modifier = Modifier.testTag(testTag),
  ) {
    Box(
      modifier = Modifier
        .size(36.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(if (selected) activeBg else Color.Transparent)
        .border(
          width = if (selected) 1.dp else 0.dp,
          color = if (selected) activeAccent.copy(alpha = 0.72f) else Color.Transparent,
          shape = RoundedCornerShape(10.dp),
        ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = when {
          !enabled -> StudioTextSecondary.copy(alpha = 0.35f)
          selected -> activeAccent
          tintOverride != null -> tintOverride
          else -> StudioTextSecondary
        },
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

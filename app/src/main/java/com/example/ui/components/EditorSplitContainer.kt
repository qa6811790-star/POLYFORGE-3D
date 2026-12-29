package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.workspace.EditorType
import com.example.engine.workspace.SplitOrientation
import com.example.engine.workspace.WorkspaceLayoutConfig
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPanel
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

/**
 * Step 27 — Draggable Horizontal / Vertical Multi-Editor Split Host.
 * Allows switching editor types, splitting H/V, resizing divider, maximizing, restoring, and closing secondary editor.
 */
@Composable
fun EditorSplitContainer(
  config: WorkspaceLayoutConfig,
  onChangePrimary: (EditorType) -> Unit,
  onChangeSecondary: (EditorType?) -> Unit,
  onSplitOrientation: (SplitOrientation) -> Unit,
  onSplitFraction: (Float) -> Unit,
  onToggleMaximize: (EditorType) -> Unit,
  renderEditor: @Composable (EditorType) -> Unit,
  modifier: Modifier = Modifier,
  onSwapPanes: (() -> Unit)? = null,
) {
  val density = LocalDensity.current
  val maxEd = config.maximizedEditor
  if (maxEd != null) {
    Column(modifier = modifier.fillMaxSize()) {
      EditorPaneHeader(
        editor = maxEd,
        isMaximized = true,
        canClose = false,
        onSelectEditor = { next ->
          if (maxEd == config.primaryEditor) onChangePrimary(next) else onChangeSecondary(next)
          onToggleMaximize(maxEd)
        },
        onToggleSplitOrientation = {
          onSplitOrientation(if (config.splitOrientation == SplitOrientation.HORIZONTAL) SplitOrientation.VERTICAL else SplitOrientation.HORIZONTAL)
        },
        onSwapPanes = null,
        onToggleMaximize = { onToggleMaximize(maxEd) },
        onClose = { onToggleMaximize(maxEd) },
      )
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        renderEditor(maxEd)
      }
    }
    return
  }

  val sec = config.secondaryEditor?.takeIf { !config.secondaryCollapsed }
  if (sec == null) {
    Column(modifier = modifier.fillMaxSize()) {
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        renderEditor(config.primaryEditor)
      }
    }
    return
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val totalPxW = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
    val totalPxH = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
    val frac = config.splitFraction.coerceIn(0.22f, 0.78f)

    if (config.splitOrientation == SplitOrientation.HORIZONTAL) {
      Row(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(frac).fillMaxHeight()) {
          renderEditor(config.primaryEditor)
        }
        // Resizable vertical divider handle
        Box(
          modifier = Modifier
            .width(10.dp)
            .fillMaxHeight()
            .background(StudioBg)
            .pointerInput(totalPxW, frac) {
              detectHorizontalDragGestures { _, drag ->
                onSplitFraction((frac + drag / totalPxW).coerceIn(0.22f, 0.78f))
              }
            }
            .testTag("editor_split_divider_h"),
          contentAlignment = Alignment.Center,
        ) {
          Box(modifier = Modifier.width(2.dp).height(36.dp).background(StudioBorder, RoundedCornerShape(2.dp)))
        }
        Column(modifier = Modifier.weight(1f - frac).fillMaxHeight()) {
          EditorPaneHeader(
            editor = sec,
            isMaximized = false,
            canClose = true,
            onSelectEditor = { onChangeSecondary(it) },
            onToggleSplitOrientation = { onSplitOrientation(SplitOrientation.VERTICAL) },
            onSwapPanes = onSwapPanes ?: {
              val oldP = config.primaryEditor
              onChangePrimary(sec)
              onChangeSecondary(oldP)
            },
            onToggleMaximize = { onToggleMaximize(sec) },
            onClose = { onChangeSecondary(null) },
          )
          Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            renderEditor(sec)
          }
        }
      }
    } else {
      Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(frac).fillMaxWidth()) {
          renderEditor(config.primaryEditor)
        }
        // Resizable horizontal divider handle
        Box(
          modifier = Modifier
            .height(10.dp)
            .fillMaxWidth()
            .background(StudioBg)
            .pointerInput(totalPxH, frac) {
              detectVerticalDragGestures { _, drag ->
                onSplitFraction((frac + drag / totalPxH).coerceIn(0.22f, 0.78f))
              }
            }
            .testTag("editor_split_divider_v"),
          contentAlignment = Alignment.Center,
        ) {
          Box(modifier = Modifier.height(2.dp).width(36.dp).background(StudioBorder, RoundedCornerShape(2.dp)))
        }
        Column(modifier = Modifier.weight(1f - frac).fillMaxWidth()) {
          EditorPaneHeader(
            editor = sec,
            isMaximized = false,
            canClose = true,
            onSelectEditor = { onChangeSecondary(it) },
            onToggleSplitOrientation = { onSplitOrientation(SplitOrientation.HORIZONTAL) },
            onSwapPanes = onSwapPanes ?: {
              val oldP = config.primaryEditor
              onChangePrimary(sec)
              onChangeSecondary(oldP)
            },
            onToggleMaximize = { onToggleMaximize(sec) },
            onClose = { onChangeSecondary(null) },
          )
          Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            renderEditor(sec)
          }
        }
      }
    }
  }
}

@Composable
private fun EditorPaneHeader(
  editor: EditorType,
  isMaximized: Boolean,
  canClose: Boolean,
  onSelectEditor: (EditorType) -> Unit,
  onToggleSplitOrientation: () -> Unit,
  onSwapPanes: (() -> Unit)?,
  onToggleMaximize: () -> Unit,
  onClose: () -> Unit,
) {
  var showMenu by remember { mutableStateOf(false) }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(30.dp)
      .background(StudioPanel)
      .border(0.5.dp, StudioBorder)
      .padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Box {
      Box(
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .clip(RoundedCornerShape(4.dp))
          .clickable { showMenu = true }
          .padding(horizontal = 6.dp, vertical = 2.dp)
          .testTag("editor_type_switcher_${editor.name.lowercase()}"),
        contentAlignment = Alignment.Center,
      ) {
        Text("${editor.label} ▾", fontSize = 10.sp, color = StudioOrange)
      }
      DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, modifier = Modifier.background(StudioPanelSolid)) {
        EditorType.entries.forEach { et ->
          DropdownMenuItem(
            text = { Text(et.label, fontSize = 12.sp, color = if (et == editor) StudioOrange else StudioTextPrimary) },
            onClick = { showMenu = false; onSelectEditor(et) },
          )
        }
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (onSwapPanes != null) {
        IconButton(onClick = onSwapPanes, modifier = Modifier.testTag("editor_swap_panes_btn")) {
          Text("⇄", fontSize = 12.sp, color = StudioTextSecondary)
        }
      }
      IconButton(onClick = onToggleSplitOrientation, modifier = Modifier.testTag("editor_split_toggle_btn")) {
        Icon(Icons.Rounded.Splitscreen, contentDescription = "Toggle H/V Split", tint = StudioTextSecondary, modifier = Modifier.size(14.dp))
      }
      IconButton(onClick = onToggleMaximize, modifier = Modifier.testTag("editor_maximize_btn")) {
        Icon(if (isMaximized) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull, contentDescription = if (isMaximized) "Restore" else "Maximize", tint = StudioTextSecondary, modifier = Modifier.size(14.dp))
      }
      if (canClose) {
        IconButton(onClick = onClose, modifier = Modifier.testTag("editor_close_btn")) {
          Icon(Icons.Rounded.Close, contentDescription = "Minimize / Close Editor", tint = StudioTextSecondary, modifier = Modifier.size(14.dp))
        }
      }
    }
  }
}

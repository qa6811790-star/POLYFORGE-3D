package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBlue
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioOrangeDim
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

@Composable
fun TopStudioBar(
  projectName: String,
  canUndo: Boolean,
  canRedo: Boolean,
  isInspectorOpen: Boolean,
  compact: Boolean,
  onRenameProject: () -> Unit,
  onUndo: () -> Unit,
  onRedo: () -> Unit,
  onImport: () -> Unit,
  onOpenRender: () -> Unit,
  onOpenNodeEditor: () -> Unit = {},
  onToggleInspector: () -> Unit,
  onOpenSettings: () -> Unit,
  importEnabled: Boolean = true,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier
      .fillMaxWidth()
      .background(StudioBg.copy(alpha = 0.96f))
      .statusBarsPadding(),
    color = Color.Transparent,
  ) {
    ColumnWithBottomBorder {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(54.dp)
          .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Brand Logo Badge
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(start = 6.dp, end = 4.dp),
        ) {
          StudioLogoMark(modifier = Modifier.size(26.dp))
          if (!compact) {
            Spacer(Modifier.width(8.dp))
            Text(
              text = "POLYFORGE",
              style = MaterialTheme.typography.titleMedium,
              color = StudioTextPrimary,
              maxLines = 1,
            )
          }
        }

        // Editable Project Name Pill
        Row(
          modifier = Modifier
            .weight(1f)
            .padding(horizontal = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(StudioSurface)
            .border(1.dp, StudioBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onRenameProject)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("project_name_button"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Start,
        ) {
          Text(
            text = projectName,
            style = MaterialTheme.typography.labelLarge,
            color = StudioTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          Spacer(Modifier.width(6.dp))
          Icon(
            imageVector = Icons.Rounded.Edit,
            contentDescription = stringResource(R.string.action_rename),
            tint = StudioTextMuted,
            modifier = Modifier.size(13.dp),
          )
        }

        // Undo / Redo group
        IconButton(
          onClick = onUndo,
          enabled = canUndo,
          modifier = Modifier.testTag("undo_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Undo,
            contentDescription = stringResource(R.string.action_undo),
            tint = if (canUndo) StudioTextPrimary else StudioTextMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onRedo,
          enabled = canRedo,
          modifier = Modifier.testTag("redo_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Redo,
            contentDescription = stringResource(R.string.action_redo),
            tint = if (canRedo) StudioTextPrimary else StudioTextMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp),
          )
        }

        // Import GLB/GLTF quick action
        IconButton(
          onClick = onImport,
          enabled = importEnabled,
          modifier = Modifier.testTag("top_import_button"),
        ) {
          Box(
            modifier = Modifier
              .size(32.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(if (importEnabled) StudioOrangeDim else StudioSurface)
              .border(1.dp, if (importEnabled) StudioOrange.copy(alpha = 0.5f) else StudioBorder, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.FileOpen,
              contentDescription = stringResource(R.string.action_import_model),
              tint = if (importEnabled) StudioOrange else StudioTextMuted,
              modifier = Modifier.size(17.dp),
            )
          }
        }

        // Node Editor quick action
        IconButton(
          onClick = onOpenNodeEditor,
          modifier = Modifier.testTag("top_node_editor_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Hub,
            contentDescription = "Open Node Editor",
            tint = StudioTextPrimary,
            modifier = Modifier.size(19.dp),
          )
        }

        // Render & Video Export quick action
        IconButton(
          onClick = onOpenRender,
          modifier = Modifier.testTag("top_render_export_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.MovieCreation,
            contentDescription = "Render and Export Video",
            tint = StudioTextPrimary,
            modifier = Modifier.size(20.dp),
          )
        }

        // Inspector toggle
        IconButton(
          onClick = onToggleInspector,
          modifier = Modifier.testTag("toggle_inspector_button"),
        ) {
          Box(
            modifier = Modifier
              .size(32.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(if (isInspectorOpen) StudioSurfaceElevated else Color.Transparent)
              .border(
                width = if (isInspectorOpen) 1.dp else 0.dp,
                color = if (isInspectorOpen) StudioBorderBright else Color.Transparent,
                shape = RoundedCornerShape(8.dp),
              ),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Rounded.Tune,
              contentDescription = stringResource(R.string.action_toggle_inspector),
              tint = if (isInspectorOpen) StudioOrange else StudioTextSecondary,
              modifier = Modifier.size(19.dp),
            )
          }
        }

        // Settings
        IconButton(
          onClick = onOpenSettings,
          modifier = Modifier.testTag("settings_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = stringResource(R.string.action_settings),
            tint = StudioTextSecondary,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun ColumnWithBottomBorder(content: @Composable () -> Unit) {
  Box(modifier = Modifier.fillMaxWidth()) {
    content()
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
fun StudioLogoMark(modifier: Modifier = Modifier) {
  Image(
    painter = painterResource(id = R.drawable.ic_polyforge_logo),
    contentDescription = "POLYFORGE logo",
    contentScale = ContentScale.Fit,
    modifier = modifier
      .clip(RoundedCornerShape(6.dp))
      .background(Color.Black),
  )
}

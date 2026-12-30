package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.engine.nexora.NexoraConnectConstants
import com.example.engine.nexora.NexoraConnectRuntime
import com.example.engine.nexora.NexoraConnectionState
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDangerDim
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

/**
 * Settings entry card for NEXORA @CONNECT inside StudioSettingsSheet.
 */
@Composable
fun NexoraConnectSettingsSection(
  onOpen: () -> Unit,
) {
  val snapshot by NexoraConnectRuntime.snapshot.collectAsStateWithLifecycle()
  val (badgeBg, badgeFg) = nexoraStateColors(snapshot.connectionState)

  Text(
    text = stringResource(R.string.nexora_connect_section),
    style = MaterialTheme.typography.titleSmall,
    color = StudioTextSecondary,
  )
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = StudioSurface,
    border = BorderStroke(1.dp, StudioBorder),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onOpen)
      .testTag("settings_nexora_connect_entry"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = StudioCyanDim,
          border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.45f)),
          modifier = Modifier.size(40.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Hub,
            contentDescription = stringResource(R.string.nexora_connect_title),
            tint = StudioCyan,
            modifier = Modifier.padding(9.dp),
          )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = stringResource(R.string.nexora_connect_title),
            style = MaterialTheme.typography.labelLarge,
            color = StudioTextPrimary,
          )
          Text(
            text = stringResource(R.string.nexora_connect_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextSecondary,
          )
        }
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
          contentDescription = null,
          tint = StudioTextSecondary,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = NexoraConnectConstants.OFFICIAL_CONNECTION_CODE,
          style = StudioMonoStyle,
          color = StudioCyan,
          modifier = Modifier.testTag("nexora_settings_code_preview"),
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = badgeBg,
          border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.45f)),
        ) {
          Text(
            text = snapshot.connectionState.label,
            style = MaterialTheme.typography.labelSmall,
            color = badgeFg,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            maxLines = 1,
          )
        }
      }

      if (snapshot.pendingActions.isNotEmpty() || snapshot.connectedApps.isNotEmpty()) {
        val online = snapshot.connectedApps.count { it.isOnline }
        Text(
          text = buildString {
            append("${snapshot.connectedApps.size} approved app(s) • $online online")
            if (snapshot.pendingActions.isNotEmpty()) {
              append(" • ${snapshot.pendingActions.size} awaiting approval")
            }
          },
          style = MaterialTheme.typography.labelSmall,
          color = if (snapshot.pendingActions.isNotEmpty()) StudioGold else StudioTextSecondary,
        )
      }
    }
  }
}

internal fun nexoraStateColors(state: NexoraConnectionState): Pair<Color, Color> = when (state) {
  NexoraConnectionState.CONNECTED -> StudioSuccess.copy(alpha = 0.16f) to StudioSuccess
  NexoraConnectionState.DISCOVERING,
  NexoraConnectionState.VERIFICATION_IN_PROGRESS -> StudioCyanDim to StudioCyan
  NexoraConnectionState.PAIRING_REQUIRED -> StudioGold.copy(alpha = 0.18f) to StudioGold
  NexoraConnectionState.PERMISSION_DENIED,
  NexoraConnectionState.CONNECTION_LOST,
  NexoraConnectionState.ERROR -> StudioDangerDim to StudioDanger
  NexoraConnectionState.NOT_CONNECTED -> StudioSurfaceElevated to StudioTextSecondary
}

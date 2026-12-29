package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.engine.power.PowerEngineConnectionState
import com.example.engine.power.PowerEngineSnapshot
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDangerDim
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlin.math.roundToInt

@Composable
fun PowerEngineSettingsSection(
  snapshot: PowerEngineSnapshot,
  onConnect: () -> Unit,
  onDisconnect: () -> Unit,
  onRefreshTelemetry: () -> Unit,
  onRequestProfile: (String) -> Unit,
) {
  val (badgeBg, badgeFg, badgeIcon) = when (snapshot.connectionState) {
    PowerEngineConnectionState.CONNECTED -> Triple(
      StudioSuccess.copy(alpha = 0.16f),
      StudioSuccess,
      Icons.Rounded.CheckCircle,
    )
    PowerEngineConnectionState.CONNECTING -> Triple(
      StudioCyanDim,
      StudioCyan,
      Icons.Rounded.Sync,
    )
    PowerEngineConnectionState.CONNECTION_ERROR -> Triple(
      StudioDangerDim,
      StudioDanger,
      Icons.Rounded.ErrorOutline,
    )
    PowerEngineConnectionState.DISCONNECTED -> Triple(
      StudioSurfaceElevated,
      StudioTextSecondary,
      Icons.Rounded.LinkOff,
    )
  }

  Text(
    text = stringResource(R.string.section_power_engine),
    style = MaterialTheme.typography.titleSmall,
    color = StudioTextSecondary,
  )
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = StudioSurface,
    border = BorderStroke(1.dp, StudioBorder),
    modifier = Modifier.testTag("power_engine_section_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Header + connection status badge
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Bolt,
            contentDescription = null,
            tint = StudioCyan,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = stringResource(R.string.power_engine_title),
            style = MaterialTheme.typography.labelLarge,
            color = StudioTextPrimary,
            maxLines = 1,
          )
        }
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = badgeBg,
          border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.45f)),
          modifier = Modifier.testTag("power_engine_status_badge"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = badgeIcon,
              contentDescription = snapshot.connectionState.label,
              tint = badgeFg,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = snapshot.connectionState.label,
              style = MaterialTheme.typography.labelSmall,
              color = badgeFg,
              maxLines = 1,
            )
          }
        }
      }

      Text(
        text = snapshot.statusMessage,
        style = MaterialTheme.typography.bodySmall,
        color = if (snapshot.connectionState == PowerEngineConnectionState.CONNECTION_ERROR) {
          StudioDanger
        } else {
          StudioTextSecondary
        },
        modifier = Modifier.testTag("power_engine_status_message"),
      )

      // Verification details card
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = StudioPanelSolid,
        border = BorderStroke(1.dp, StudioBorder),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Text(
            text = "Endpoint: ${if (snapshot.isConfigured) snapshot.endpointPackageName else "Not configured"}",
            style = StudioMonoStyle,
            color = if (snapshot.isConfigured) StudioTextPrimary else StudioGold,
          )
          Text(
            text = "Package: ${if (snapshot.isPackageInstalled) "Installed" else "Not detected"} • Cert: ${if (snapshot.certificateVerified) "Verified" else "Unverified"}${snapshot.protocolVersion?.let { " • IPC v$it" } ?: ""}",
            style = StudioMonoStyle,
            color = StudioTextSecondary,
          )
          if (snapshot.reconnectAttempt > 0) {
            Text(
              text = "Auto-reconnect attempt #${snapshot.reconnectAttempt}",
              style = StudioMonoStyle,
              color = StudioTextSecondary,
            )
          }
        }
      }

      // Live telemetry (CPU, RAM, Thermal, Battery)
      val cpu = snapshot.readCpuSummary()
      val ram = snapshot.readRamSummary()
      val thermal = snapshot.readThermalSummary()
      val battery = snapshot.readBatterySummary()

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TelemetryMiniCard(
          icon = Icons.Rounded.Memory,
          label = "CPU",
          value = when {
            cpu?.usagePercent != null -> "${cpu.usagePercent.roundToInt()}%"
            cpu?.coreCount != null -> "${cpu.coreCount} cores"
            else -> "Unavailable"
          },
          sub = cpu?.coreCount?.let { if (cpu.usagePercent != null) "$it cores" else "Usage n/a" }
            ?: "Awaiting service",
          modifier = Modifier.weight(1f),
        )
        TelemetryMiniCard(
          icon = Icons.Rounded.Memory,
          label = "RAM",
          value = when {
            ram?.availableMb != null && ram.totalMb != null -> "${ram.availableMb}/${ram.totalMb} MB"
            ram?.availableMb != null -> "${ram.availableMb} MB"
            ram?.totalMb != null -> "${ram.totalMb} MB"
            else -> "Unavailable"
          },
          sub = if (ram != null) "Available / Total" else "Awaiting service",
          modifier = Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        TelemetryMiniCard(
          icon = Icons.Rounded.DeviceThermostat,
          label = "Thermal",
          value = thermal?.statusLabel ?: "Unavailable",
          sub = thermal?.headroom?.let { "Headroom ${(it * 100).roundToInt()}%" } ?: "Awaiting service",
          modifier = Modifier.weight(1f),
        )
        TelemetryMiniCard(
          icon = if (battery?.charging == true) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
          label = "Battery",
          value = battery?.percent?.let { "$it%" } ?: "Unavailable",
          sub = when {
            battery?.temperatureC != null -> "${"%.1f".format(battery.temperatureC)} °C${if (battery.charging) " • Chg" else ""}"
            battery?.charging == true -> "Charging"
            else -> "Awaiting service"
          },
          modifier = Modifier.weight(1f),
        )
      }

      // Supported performance profiles advertised by the companion service
      if (snapshot.supportedProfiles.isNotEmpty()) {
        Text(
          text = stringResource(R.string.power_engine_profiles_label),
          style = MaterialTheme.typography.labelMedium,
          color = StudioTextSecondary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          snapshot.supportedProfiles.take(4).forEach { profile ->
            val active = snapshot.activeProfileId == profile.id
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = if (active) StudioCyan else StudioSurfaceElevated,
              border = BorderStroke(1.dp, if (active) StudioCyan else StudioBorderBright),
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = snapshot.connectionState == PowerEngineConnectionState.CONNECTED) {
                  onRequestProfile(profile.id)
                }
                .testTag("power_engine_profile_${profile.id}"),
            ) {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 12.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = profile.label,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (active) Color(0xFF14161A) else StudioTextPrimary,
                  maxLines = 1,
                )
              }
            }
          }
        }
      }

      snapshot.lastProfileRequestResult?.let { msg ->
        Text(
          text = msg,
          style = MaterialTheme.typography.bodySmall,
          color = StudioTextSecondary,
        )
      }

      // Actions
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val isConnected = snapshot.connectionState == PowerEngineConnectionState.CONNECTED
        val isConnecting = snapshot.connectionState == PowerEngineConnectionState.CONNECTING
        if (isConnected) {
          OutlinedButton(
            onClick = onRefreshTelemetry,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("power_engine_refresh_button"),
            shape = RoundedCornerShape(9.dp),
            border = BorderStroke(1.dp, StudioBorderBright),
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = StudioTextPrimary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.action_refresh), style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary, maxLines = 1)
          }
          OutlinedButton(
            onClick = onDisconnect,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("power_engine_disconnect_button"),
            shape = RoundedCornerShape(9.dp),
            border = BorderStroke(1.dp, StudioDanger.copy(alpha = 0.55f)),
          ) {
            Text(stringResource(R.string.power_engine_disconnect), style = MaterialTheme.typography.labelMedium, color = StudioDanger, maxLines = 1)
          }
        } else {
          Button(
            onClick = onConnect,
            enabled = snapshot.isConfigured && !isConnecting,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("power_engine_connect_button"),
            shape = RoundedCornerShape(9.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = StudioCyan,
              contentColor = Color(0xFF14161A),
              disabledContainerColor = StudioSurfaceElevated,
              disabledContentColor = StudioTextSecondary,
            ),
          ) {
            Text(
              text = when {
                !snapshot.isConfigured -> stringResource(R.string.power_engine_awaiting_config)
                isConnecting -> stringResource(R.string.power_engine_connecting)
                else -> stringResource(R.string.power_engine_connect)
              },
              style = MaterialTheme.typography.labelMedium,
              maxLines = 1,
            )
          }
        }
      }

      // Honest security & fallback disclosure
      Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Security,
          contentDescription = null,
          tint = StudioTextSecondary,
          modifier = Modifier
            .padding(top = 2.dp)
            .size(14.dp),
        )
        Text(
          text = stringResource(R.string.power_engine_security_note),
          style = MaterialTheme.typography.bodySmall,
          color = StudioTextSecondary,
        )
      }
    }
  }
}

@Composable
private fun TelemetryMiniCard(
  icon: ImageVector,
  label: String,
  value: String,
  sub: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(8.dp),
    color = StudioPanelSolid,
    border = BorderStroke(1.dp, StudioBorder),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(icon, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(13.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      }
      Text(value, style = StudioMonoStyle, color = StudioTextPrimary, maxLines = 1)
      Text(sub, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary, maxLines = 1)
    }
  }
}

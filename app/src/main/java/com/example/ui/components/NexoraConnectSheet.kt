package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.engine.nexora.NexoraConnectConstants
import com.example.engine.nexora.NexoraConnectRuntime
import com.example.engine.nexora.NexoraConnectedApp
import com.example.engine.nexora.NexoraLogLevel
import com.example.engine.nexora.NexoraPendingAction
import com.example.engine.nexora.NexoraPermissionScope
import com.example.engine.nexora.NexoraQrEncoder
import com.example.engine.nexora.NexoraToolCatalog
import com.example.engine.nexora.NexoraToolCategory
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDangerDim
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioOrange
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class NexoraSheetTab(val label: String) {
  IDENTITY("Identity"),
  APPS("Apps"),
  TOOLS("AI Tools"),
  LOGS("Logs"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NexoraConnectSheet(
  onDismiss: () -> Unit,
  onToast: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val snapshot by NexoraConnectRuntime.snapshot.collectAsStateWithLifecycle()
  var selectedTab by remember { mutableStateOf(NexoraSheetTab.IDENTITY) }
  var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

  LaunchedEffect(Unit) {
    NexoraConnectRuntime.initialize(context)
    NexoraConnectRuntime.currentPairingTokenOrRefresh()
    while (true) {
      nowMs = System.currentTimeMillis()
      delay(1000L)
    }
  }

  val (stateBg, stateFg) = nexoraStateColors(snapshot.connectionState)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = StudioPanelSolid,
    contentColor = StudioTextPrimary,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Hub,
            contentDescription = stringResource(R.string.nexora_connect_title),
            tint = StudioCyan,
            modifier = Modifier.size(22.dp),
          )
          Column {
            Text(
              text = stringResource(R.string.nexora_connect_title),
              style = MaterialTheme.typography.titleLarge,
              color = StudioTextPrimary,
            )
            Text(
              text = stringResource(R.string.nexora_connect_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = StudioTextSecondary,
            )
          }
        }
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("nexora_sheet_close_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.action_close),
            tint = StudioTextSecondary,
          )
        }
      }

      // Live Connection Status Banner
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = stateBg,
        border = BorderStroke(1.dp, stateFg.copy(alpha = 0.45f)),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("nexora_connection_status_banner"),
      ) {
        Column(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = snapshot.connectionState.label,
              style = MaterialTheme.typography.labelLarge,
              color = stateFg,
              modifier = Modifier.testTag("nexora_connection_state_label"),
            )
            Text(
              text = "IPC v${NexoraConnectConstants.PROTOCOL_VERSION} • ${snapshot.totalCommandsExecuted} ops",
              style = StudioMonoStyle,
              color = StudioTextSecondary,
            )
          }
          Text(
            text = snapshot.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextPrimary,
          )
        }
      }

      // Pending destructive confirmations (always shown prominently when non-empty)
      if (snapshot.pendingActions.isNotEmpty()) {
        snapshot.pendingActions.forEach { action ->
          PendingActionCard(
            action = action,
            onApprove = {
              val msg = NexoraConnectRuntime.resolvePendingAction(action.actionId, approve = true)
              onToast(msg)
            },
            onDeny = {
              val msg = NexoraConnectRuntime.resolvePendingAction(action.actionId, approve = false)
              onToast(msg)
            },
          )
        }
      }

      // Tabs
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        NexoraSheetTab.entries.forEach { tab ->
          val active = selectedTab == tab
          val label = when (tab) {
            NexoraSheetTab.APPS -> "${tab.label} (${snapshot.connectedApps.size})"
            NexoraSheetTab.TOOLS -> "${tab.label} (${NexoraToolCatalog.tools.size})"
            NexoraSheetTab.LOGS -> "${tab.label} (${snapshot.logs.size})"
            else -> tab.label
          }
          Surface(
            shape = RoundedCornerShape(9.dp),
            color = if (active) StudioCyan else StudioSurfaceElevated,
            border = BorderStroke(1.dp, if (active) StudioCyan else StudioBorderBright),
            modifier = Modifier
              .clip(RoundedCornerShape(9.dp))
              .clickable { selectedTab = tab }
              .testTag("nexora_tab_${tab.name.lowercase()}"),
          ) {
            Box(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) Color(0xFF14161A) else StudioTextPrimary,
                maxLines = 1,
              )
            }
          }
        }
      }

      when (selectedTab) {
        NexoraSheetTab.IDENTITY -> IdentityAndQrSection(
          context = context,
          packageName = snapshot.packageName.ifEmpty { context.packageName },
          appVersion = snapshot.appVersion.ifEmpty { "1.0" },
          pairingToken = snapshot.pairingToken,
          nowMs = nowMs,
          onCopyText = { label, text ->
            copyToClipboard(context, label, text)
            NexoraConnectRuntime.logUiAction("Copied", "$label copied to clipboard.")
            onToast("Copied $label")
          },
          onRegenerate = {
            NexoraConnectRuntime.regeneratePairingToken()
            onToast("Generated fresh QR pairing token")
          },
        )

        NexoraSheetTab.APPS -> ConnectedAppsSection(
          apps = snapshot.connectedApps,
          onUpdateScopes = { pkg, scopes ->
            NexoraConnectRuntime.updateAppPermissions(pkg, scopes)
            onToast("Updated permissions for $pkg")
          },
          onDisconnect = { pkg ->
            NexoraConnectRuntime.disconnectApp(pkg, revokeTrust = false)
            onToast("Disconnected $pkg")
          },
          onRevoke = { pkg ->
            NexoraConnectRuntime.disconnectApp(pkg, revokeTrust = true)
            onToast("Revoked $pkg")
          },
        )

        NexoraSheetTab.TOOLS -> ToolsCatalogSection()

        NexoraSheetTab.LOGS -> LogsSection(
          logs = snapshot.logs,
          onClear = {
            NexoraConnectRuntime.clearLogs()
            onToast("Cleared NEXORA @CONNECT logs")
          },
        )
      }

      // Security disclosure footer
      Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 4.dp, bottom = 18.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Security,
          contentDescription = null,
          tint = StudioTextSecondary,
          modifier = Modifier.padding(top = 2.dp).size(14.dp),
        )
        Text(
          text = "Local Android Bound Service IPC — no internet or cloud server required. Every connecting app is verified by Android UID ownership, SHA-256 signing certificate pinning, short-lived QR pairing token, and HMAC-SHA256 challenge-response handshake.",
          style = MaterialTheme.typography.bodySmall,
          color = StudioTextSecondary,
        )
      }
    }
  }
}

@Composable
private fun IdentityAndQrSection(
  context: Context,
  packageName: String,
  appVersion: String,
  pairingToken: com.example.engine.nexora.NexoraPairingToken?,
  nowMs: Long,
  onCopyText: (String, String) -> Unit,
  onRegenerate: () -> Unit,
) {
  // Official App Identity Card
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = StudioSurface,
    border = BorderStroke(1.dp, StudioBorder),
    modifier = Modifier.fillMaxWidth().testTag("nexora_identity_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Image(
          painter = painterResource(id = R.mipmap.ic_launcher_round),
          contentDescription = NexoraConnectConstants.OFFICIAL_APP_NAME,
          modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(12.dp)),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = NexoraConnectConstants.OFFICIAL_APP_NAME,
            style = MaterialTheme.typography.titleMedium,
            color = StudioTextPrimary,
          )
          Text(
            text = NexoraConnectConstants.COMPANY_NAME,
            style = MaterialTheme.typography.labelMedium,
            color = StudioOrange,
          )
          Text(
            text = "v$appVersion • $packageName",
            style = StudioMonoStyle,
            color = StudioTextSecondary,
          )
        }
      }

      // Official Connection Code Box
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = StudioPanelSolid,
        border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "OFFICIAL CONNECTION CODE",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondary,
          )
          Text(
            text = NexoraConnectConstants.OFFICIAL_CONNECTION_CODE,
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = StudioMonoStyle.fontFamily),
            color = StudioCyan,
            modifier = Modifier.testTag("nexora_connection_code_text"),
          )
          Text(
            text = stringResource(R.string.nexora_code_public_notice),
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextSecondary,
          )
          Button(
            onClick = { onCopyText("Connection Code", NexoraConnectConstants.OFFICIAL_CONNECTION_CODE) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("nexora_copy_code_button"),
            shape = RoundedCornerShape(9.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF14161A)),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.nexora_copy_code), style = MaterialTheme.typography.labelMedium)
          }
        }
      }
    }
  }

  // QR Pairing Card
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = StudioSurface,
    border = BorderStroke(1.dp, StudioBorder),
    modifier = Modifier.fillMaxWidth().testTag("nexora_qr_pairing_card"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
          Text("QR Pairing", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
        }
        val remainingSec = pairingToken?.remainingSeconds(nowMs) ?: 0L
        val mins = remainingSec / 60L
        val secs = remainingSec % 60L
        Text(
          text = if (remainingSec > 0) "Expires ${mins}:${secs.toString().padStart(2, '0')}" else "Expired",
          style = StudioMonoStyle,
          color = if (remainingSec > 30) StudioSuccess else StudioDanger,
          modifier = Modifier.testTag("nexora_qr_expiry_label"),
        )
      }

      val payload = pairingToken?.qrPayloadUri
      val qrMatrix = remember(payload) {
        payload?.let { runCatching { NexoraQrEncoder.encode(it) }.getOrNull() }
      }
      if (qrMatrix != null) {
        Box(
          modifier = Modifier
            .size(216.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(12.dp)
            .testTag("nexora_qr_canvas"),
          contentAlignment = Alignment.Center,
        ) {
          Canvas(modifier = Modifier.size(192.dp)) {
            val cell = size.width / qrMatrix.size.toFloat()
            for (y in 0 until qrMatrix.size) {
              for (x in 0 until qrMatrix.size) {
                if (qrMatrix.get(x, y)) {
                  drawRect(
                    color = Color.Black,
                    topLeft = Offset(x * cell, y * cell),
                    size = Size(cell + 0.5f, cell + 0.5f),
                  )
                }
              }
            }
          }
        }
      }

      pairingToken?.let { tok ->
        Text(
          text = "Token: ${tok.token} (short-lived, single-session pairing)",
          style = StudioMonoStyle,
          color = StudioTextSecondary,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onRegenerate,
          modifier = Modifier.weight(1f).height(48.dp).testTag("nexora_regenerate_qr_button"),
          shape = RoundedCornerShape(9.dp),
          border = BorderStroke(1.dp, StudioBorderBright),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = null, tint = StudioTextPrimary, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.nexora_regenerate_qr), style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary, maxLines = 1)
        }
        OutlinedButton(
          onClick = {
            pairingToken?.qrPayloadUri?.let { onCopyText("Pairing URI", it) }
          },
          enabled = pairingToken != null,
          modifier = Modifier.weight(1f).height(48.dp).testTag("nexora_copy_uri_button"),
          shape = RoundedCornerShape(9.dp),
          border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f)),
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(stringResource(R.string.nexora_copy_pairing_uri), style = MaterialTheme.typography.labelMedium, color = StudioCyan, maxLines = 1)
        }
      }

      Text(
        text = "Bind action: ${NexoraConnectConstants.SERVICE_ACTION}",
        style = StudioMonoStyle,
        color = StudioTextSecondary,
      )
    }
  }
}

@Composable
private fun PendingActionCard(
  action: NexoraPendingAction,
  onApprove: () -> Unit,
  onDeny: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = StudioGold.copy(alpha = 0.14f),
    border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.6f)),
    modifier = Modifier.fillMaxWidth().testTag("nexora_pending_action_${action.actionId}"),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StudioGold, modifier = Modifier.size(18.dp))
        Text("Approval Required: ${action.toolName}", style = MaterialTheme.typography.labelLarge, color = StudioGold)
      }
      Text(action.reason, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = onDeny,
          modifier = Modifier.weight(1f).height(48.dp).testTag("nexora_deny_action_button"),
          shape = RoundedCornerShape(9.dp),
          border = BorderStroke(1.dp, StudioDanger.copy(alpha = 0.6f)),
        ) {
          Text(stringResource(R.string.nexora_deny), style = MaterialTheme.typography.labelMedium, color = StudioDanger)
        }
        Button(
          onClick = onApprove,
          modifier = Modifier.weight(1f).height(48.dp).testTag("nexora_approve_action_button"),
          shape = RoundedCornerShape(9.dp),
          colors = ButtonDefaults.buttonColors(containerColor = StudioGold, contentColor = Color(0xFF14161A)),
        ) {
          Text(stringResource(R.string.nexora_approve), style = MaterialTheme.typography.labelMedium)
        }
      }
    }
  }
}

@Composable
private fun ConnectedAppsSection(
  apps: List<NexoraConnectedApp>,
  onUpdateScopes: (String, Set<NexoraPermissionScope>) -> Unit,
  onDisconnect: (String) -> Unit,
  onRevoke: (String) -> Unit,
) {
  if (apps.isEmpty()) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = StudioSurface,
      border = BorderStroke(1.dp, StudioBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(Icons.Rounded.LinkOff, contentDescription = null, tint = StudioTextSecondary, modifier = Modifier.size(28.dp))
        Text("No Connected Applications", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
        Text(
          "Pair CHAT LUFASH or another authorized NEXORA app using the QR code or short-lived token in the Identity tab.",
          style = MaterialTheme.typography.bodySmall,
          color = StudioTextSecondary,
        )
      }
    }
    return
  }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    apps.forEach { app ->
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, if (app.isOnline) StudioSuccess.copy(alpha = 0.5f) else StudioBorder),
        modifier = Modifier.fillMaxWidth().testTag("nexora_connected_app_${app.packageName}"),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(app.appName, style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
              Text(app.packageName, style = StudioMonoStyle, color = StudioTextSecondary)
              Text("Cert SHA-256: ${app.shortCertFingerprint()}", style = StudioMonoStyle, color = StudioTextSecondary)
            }
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (app.isOnline) StudioSuccess.copy(alpha = 0.16f) else StudioSurfaceElevated,
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                if (app.isOnline) {
                  Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StudioSuccess, modifier = Modifier.size(12.dp))
                }
                Text(
                  text = if (app.isOnline) "Online" else "Offline",
                  style = MaterialTheme.typography.labelSmall,
                  color = if (app.isOnline) StudioSuccess else StudioTextSecondary,
                )
              }
            }
          }

          Text("Permissions", style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
          NexoraPermissionScope.entries.forEach { scope ->
            val checked = app.grantedScopes.contains(scope)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                  val next = app.grantedScopes.toMutableSet()
                  if (checked) next.remove(scope) else next.add(scope)
                  onUpdateScopes(app.packageName, next)
                }
                .padding(vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = checked,
                onCheckedChange = { isChecked ->
                  val next = app.grantedScopes.toMutableSet()
                  if (isChecked) next.add(scope) else next.remove(scope)
                  onUpdateScopes(app.packageName, next)
                },
                colors = CheckboxDefaults.colors(checkedColor = StudioCyan, checkmarkColor = Color(0xFF14161A)),
                modifier = Modifier.testTag("nexora_perm_${app.packageName}_${scope.id}"),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(scope.label, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
                Text(scope.description, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
              }
            }
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { onDisconnect(app.packageName) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("nexora_disconnect_${app.packageName}"),
              shape = RoundedCornerShape(9.dp),
              border = BorderStroke(1.dp, StudioBorderBright),
            ) {
              Text(stringResource(R.string.nexora_disconnect_app), style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
            }
            OutlinedButton(
              onClick = { onRevoke(app.packageName) },
              modifier = Modifier.weight(1f).height(48.dp).testTag("nexora_revoke_${app.packageName}"),
              shape = RoundedCornerShape(9.dp),
              border = BorderStroke(1.dp, StudioDanger.copy(alpha = 0.6f)),
            ) {
              Text(stringResource(R.string.nexora_revoke_app), style = MaterialTheme.typography.labelMedium, color = StudioDanger)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ToolsCatalogSection() {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    NexoraToolCategory.entries.forEach { cat ->
      val catTools = NexoraToolCatalog.tools.filter { it.category == cat }
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "${cat.code}. ${cat.label}",
            style = MaterialTheme.typography.labelLarge,
            color = StudioCyan,
          )
          catTools.forEach { tool ->
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = StudioPanelSolid,
              border = BorderStroke(1.dp, StudioBorder),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(tool.title, style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary)
                  val (pillBg, pillFg, pillText) = when {
                    !tool.supported -> Triple(StudioDangerDim, StudioDanger, "NOT_SUPPORTED")
                    tool.destructive -> Triple(StudioGold.copy(alpha = 0.18f), StudioGold, "Confirm")
                    else -> Triple(StudioSuccess.copy(alpha = 0.16f), StudioSuccess, "Supported")
                  }
                  Surface(shape = RoundedCornerShape(999.dp), color = pillBg) {
                    Text(
                      text = pillText,
                      style = MaterialTheme.typography.labelSmall,
                      color = pillFg,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                }
                Text(tool.name, style = StudioMonoStyle, color = StudioTextSecondary)
                Text(
                  text = tool.unsupportedReason ?: tool.description,
                  style = MaterialTheme.typography.bodySmall,
                  color = StudioTextSecondary,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LogsSection(
  logs: List<com.example.engine.nexora.NexoraLogEntry>,
  onClear: () -> Unit,
) {
  val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Connection & Audit Logs", style = MaterialTheme.typography.labelLarge, color = StudioTextPrimary)
      OutlinedButton(
        onClick = onClear,
        enabled = logs.isNotEmpty(),
        modifier = Modifier.height(48.dp).testTag("nexora_clear_logs_button"),
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, StudioBorderBright),
      ) {
        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = StudioTextSecondary)
        Spacer(Modifier.width(4.dp))
        Text(stringResource(R.string.nexora_clear_logs), style = MaterialTheme.typography.labelMedium, color = StudioTextSecondary)
      }
    }

    if (logs.isEmpty()) {
      Text("No connection events logged yet.", style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
      return
    }

    Surface(
      shape = RoundedCornerShape(12.dp),
      color = StudioSurface,
      border = BorderStroke(1.dp, StudioBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        logs.take(40).forEach { entry ->
          val levelColor = when (entry.level) {
            NexoraLogLevel.INFO -> StudioCyan
            NexoraLogLevel.WARN -> StudioGold
            NexoraLogLevel.ERROR -> StudioDanger
            NexoraLogLevel.SECURITY -> StudioOrange
          }
          Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              Text(fmt.format(Date(entry.timestampMs)), style = StudioMonoStyle, color = StudioTextSecondary)
              Text(entry.event, style = MaterialTheme.typography.labelSmall, color = levelColor)
            }
            Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
          }
        }
      }
    }
  }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

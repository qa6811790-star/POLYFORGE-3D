package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.engine.aiconnect.AiChatMessage
import com.example.engine.aiconnect.AiConnection
import com.example.engine.aiconnect.AiConnectionDraft
import com.example.engine.aiconnect.AiConversation
import com.example.engine.aiconnect.AiProviderType
import com.example.engine.aiconnect.AiToolProposal
import com.example.engine.aiconnect.ChatImageAttachment
import com.example.engine.aiconnect.ChatRole
import com.example.engine.aiconnect.ConnectionState
import com.example.engine.aiconnect.PolyforgeAiToolBridge
import com.example.ui.theme.StudioBg
import com.example.ui.theme.StudioBgDeep
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioCyan
import com.example.ui.theme.StudioCyanDim
import com.example.ui.theme.StudioDanger
import com.example.ui.theme.StudioDangerDim
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioPanelSolid
import com.example.ui.theme.StudioSuccess
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioTextMuted
import com.example.ui.theme.StudioTextPrimary
import com.example.ui.theme.StudioTextSecondary

enum class AiHubTab(val label: String) {
  CHAT("Chat"),
  PROVIDERS("Providers"),
  CONNECT("Connect"),
}

@Composable
fun AiConnectHubSheet(
  connections: List<AiConnection>,
  activeConnectionId: String?,
  conversations: List<AiConversation>,
  activeConversationId: String?,
  draft: AiConnectionDraft,
  isTestingConnection: Boolean,
  isStreaming: Boolean,
  pendingAttachment: ChatImageAttachment?,
  canUndoAiChange: Boolean,
  statusMessage: String?,
  onDismiss: () -> Unit,
  onSelectConnection: (String) -> Unit,
  onUpdateDraft: ((AiConnectionDraft) -> AiConnectionDraft) -> Unit,
  onStartEditConnection: (AiConnection) -> Unit,
  onStartNewConnection: (AiProviderType) -> Unit,
  onSaveConnection: () -> Unit,
  onTestDraftConnection: () -> Unit,
  onTestExistingConnection: (String) -> Unit,
  onToggleConnectionEnabled: (String) -> Unit,
  onDeleteConnection: (String) -> Unit,
  onRemoveDiscoveredModel: (String, String) -> Unit,
  onSelectModelForConnection: (String, String) -> Unit,
  onNewConversation: () -> Unit,
  onSelectConversation: (String) -> Unit,
  onDeleteConversation: (String) -> Unit,
  onPickAttachment: () -> Unit,
  onClearAttachment: () -> Unit,
  onSendMessage: (String) -> Unit,
  onStopStreaming: () -> Unit,
  onApplyToolProposal: (String, String) -> Unit,
  onDismissToolProposal: (String, String) -> Unit,
  onUndoLastAiAction: () -> Unit,
) {
  var activeTab by remember { mutableStateOf(if (connections.isEmpty()) AiHubTab.PROVIDERS else AiHubTab.CHAT) }
  val activeConn = connections.firstOrNull { it.id == activeConnectionId } ?: connections.firstOrNull { it.isEnabled }
  val activeConv = conversations.firstOrNull { it.id == activeConversationId } ?: conversations.firstOrNull()

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxSize()
        .padding(6.dp)
        .testTag("ai_connect_hub_screen"),
      shape = RoundedCornerShape(16.dp),
      color = StudioPanelSolid,
      border = BorderStroke(1.dp, StudioBorder),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        // Branded Header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Image(
            painter = painterResource(id = R.drawable.ic_polyforge_logo),
            contentDescription = "POLYFORGE logo",
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)),
          )
          Spacer(Modifier.width(9.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text("AI CONNECT HUB", style = MaterialTheme.typography.titleMedium, color = StudioCyan, fontWeight = FontWeight.SemiBold)
            Text(
              activeConn?.let { "${it.name} • ${it.modelName}" } ?: "No AI provider connected",
              style = StudioMonoStyle,
              color = StudioTextSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (canUndoAiChange) {
            IconButton(onClick = onUndoLastAiAction, modifier = Modifier.testTag("aihub_undo_button")) {
              Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo AI Change", tint = StudioGold)
            }
          }
          IconButton(onClick = onDismiss, modifier = Modifier.testTag("aihub_close_button")) {
            Icon(Icons.Rounded.Close, contentDescription = "Close AI Connect Hub", tint = StudioTextSecondary)
          }
        }

        // Tab Switcher
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .background(StudioBg)
            .padding(horizontal = 10.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          AiHubTab.entries.forEach { tab ->
            val selected = tab == activeTab
            Box(
              modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .background(if (selected) StudioCyanDim else StudioSurface)
                .border(1.dp, if (selected) StudioCyan else StudioBorder, RoundedCornerShape(8.dp))
                .clickable { activeTab = tab }
                .padding(vertical = 8.dp)
                .testTag("aihub_tab_${tab.name.lowercase()}"),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                if (tab == AiHubTab.PROVIDERS) "Providers (${connections.size})" else tab.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) StudioCyan else StudioTextSecondary,
              )
            }
          }
        }

        statusMessage?.let { msg ->
          Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            shape = RoundedCornerShape(8.dp),
            color = StudioCyanDim.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.45f)),
          ) {
            Text(msg, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
          }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          when (activeTab) {
            AiHubTab.CHAT -> AiChatWorkspaceTab(
              connections = connections,
              activeConn = activeConn,
              conversations = conversations,
              activeConv = activeConv,
              isStreaming = isStreaming,
              pendingAttachment = pendingAttachment,
              onSelectConnection = onSelectConnection,
              onSelectModel = { model -> activeConn?.let { onSelectModelForConnection(it.id, model) } },
              onNewConversation = onNewConversation,
              onSelectConversation = onSelectConversation,
              onDeleteConversation = onDeleteConversation,
              onPickAttachment = onPickAttachment,
              onClearAttachment = onClearAttachment,
              onSendMessage = onSendMessage,
              onStopStreaming = onStopStreaming,
              onApplyToolProposal = onApplyToolProposal,
              onDismissToolProposal = onDismissToolProposal,
              onGoToProviders = { activeTab = AiHubTab.PROVIDERS },
            )
            AiHubTab.PROVIDERS -> AiProvidersManagerTab(
              connections = connections,
              activeConnectionId = activeConnectionId,
              isTestingConnection = isTestingConnection,
              onSelectActive = {
                onSelectConnection(it)
                activeTab = AiHubTab.CHAT
              },
              onNewProvider = { p ->
                onStartNewConnection(p)
                activeTab = AiHubTab.CONNECT
              },
              onEdit = { c ->
                onStartEditConnection(c)
                activeTab = AiHubTab.CONNECT
              },
              onTest = onTestExistingConnection,
              onToggleEnabled = onToggleConnectionEnabled,
              onDelete = onDeleteConnection,
              onRemoveModel = onRemoveDiscoveredModel,
            )
            AiHubTab.CONNECT -> AiConnectionEditorTab(
              draft = draft,
              isTesting = isTestingConnection,
              onUpdateDraft = onUpdateDraft,
              onTest = onTestDraftConnection,
              onSave = {
                onSaveConnection()
                activeTab = AiHubTab.PROVIDERS
              },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun AiChatWorkspaceTab(
  connections: List<AiConnection>,
  activeConn: AiConnection?,
  conversations: List<AiConversation>,
  activeConv: AiConversation?,
  isStreaming: Boolean,
  pendingAttachment: ChatImageAttachment?,
  onSelectConnection: (String) -> Unit,
  onSelectModel: (String) -> Unit,
  onNewConversation: () -> Unit,
  onSelectConversation: (String) -> Unit,
  onDeleteConversation: (String) -> Unit,
  onPickAttachment: () -> Unit,
  onClearAttachment: () -> Unit,
  onSendMessage: (String) -> Unit,
  onStopStreaming: () -> Unit,
  onApplyToolProposal: (String, String) -> Unit,
  onDismissToolProposal: (String, String) -> Unit,
  onGoToProviders: () -> Unit,
) {
  var prompt by remember { mutableStateOf("") }
  var showModelMenu by remember { mutableStateOf(false) }
  var showConvMenu by remember { mutableStateOf(false) }
  val listState = rememberLazyListState()
  val messages = activeConv?.messages.orEmpty()
  val clipboard = LocalClipboardManager.current

  LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
    if (messages.isNotEmpty()) {
      listState.animateScrollToItem(messages.lastIndex)
    }
  }

  Column(modifier = Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    // Top controls: Conversation selector + Active Model switcher
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
      Box {
        OutlinedButton(onClick = { showConvMenu = true }, modifier = Modifier.testTag("aihub_conversations_button")) {
          Text(activeConv?.title?.take(14) ?: "Chats", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary, maxLines = 1)
        }
        DropdownMenu(expanded = showConvMenu, onDismissRequest = { showConvMenu = false }) {
          DropdownMenuItem(
            text = { Text("+ New Chat") },
            onClick = { showConvMenu = false; onNewConversation() },
          )
          conversations.forEach { conv ->
            DropdownMenuItem(
              text = { Text(conv.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              trailingIcon = {
                IconButton(onClick = { onDeleteConversation(conv.id) }) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete chat", tint = StudioDanger, modifier = Modifier.size(16.dp))
                }
              },
              onClick = { showConvMenu = false; onSelectConversation(conv.id) },
            )
          }
        }
      }

      Box(modifier = Modifier.weight(1f)) {
        OutlinedButton(
          onClick = { showModelMenu = true },
          modifier = Modifier.fillMaxWidth().testTag("aihub_model_selector"),
        ) {
          val dotColor = if (activeConn?.isReadyForChat == true) StudioSuccess else StudioGold
          Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
          Spacer(Modifier.width(6.dp))
          Text(
            activeConn?.let { "${it.provider.displayName.substringBefore(' ')}: ${it.modelName}" } ?: "Select Model",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        DropdownMenu(expanded = showModelMenu, onDismissRequest = { showModelMenu = false }) {
          if (connections.isEmpty()) {
            DropdownMenuItem(text = { Text("Add a Provider…") }, onClick = { showModelMenu = false; onGoToProviders() })
          }
          connections.forEach { conn ->
            DropdownMenuItem(
              text = {
                Column {
                  Text("${conn.name} (${conn.state.label})", fontWeight = FontWeight.Medium)
                  Text(conn.modelName, style = StudioMonoStyle, color = StudioTextMuted)
                }
              },
              onClick = { showModelMenu = false; onSelectConnection(conn.id) },
            )
          }
          activeConn?.let { c ->
            val models = (c.discoveredModels + c.provider.suggestedModels).distinct()
            if (models.size > 1) {
              models.take(10).forEach { m ->
                DropdownMenuItem(
                  text = { Text("↳ $m", style = StudioMonoStyle) },
                  onClick = { showModelMenu = false; onSelectModel(m) },
                )
              }
            }
          }
        }
      }

      IconButton(onClick = onNewConversation, modifier = Modifier.testTag("aihub_new_chat_button")) {
        Icon(Icons.Rounded.Add, contentDescription = "New Chat", tint = StudioCyan)
      }
    }

    // Message list
    if (messages.isEmpty()) {
      Box(
        modifier = Modifier
          .weight(1f)
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .background(StudioBgDeep)
          .border(1.dp, StudioBorder, RoundedCornerShape(12.dp))
          .padding(20.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Image(
            painter = painterResource(id = R.drawable.ic_polyforge_logo),
            contentDescription = "POLYFORGE logo",
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
          )
          Text(
            if (activeConn == null) "Connect an AI provider to start chatting" else "Ask ${activeConn.modelName} to model, light, animate, or advise",
            style = MaterialTheme.typography.titleSmall,
            color = StudioTextPrimary,
          )
          Text(
            "AI scene actions always show a preview card first. Destructive actions require confirmation and are undoable.",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextMuted,
          )
          if (activeConn == null) {
            Spacer(Modifier.height(4.dp))
            Button(
              onClick = onGoToProviders,
              colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0B0E12)),
            ) {
              Text("Open Providers")
            }
          }
        }
      }
    } else {
      LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(messages, key = { it.id }) { msg ->
          ChatBubble(
            msg = msg,
            onCopy = { clipboard.setText(AnnotatedString(msg.content)) },
            onApplyTool = { propId -> onApplyToolProposal(msg.id, propId) },
            onDismissTool = { propId -> onDismissToolProposal(msg.id, propId) },
          )
        }
      }
    }

    // Pending image attachment badge
    pendingAttachment?.let { att ->
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = StudioCyanDim,
        border = BorderStroke(1.dp, StudioCyan.copy(alpha = 0.5f)),
      ) {
        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(att.fileName, style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
          IconButton(onClick = onClearAttachment) {
            Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", tint = StudioTextSecondary, modifier = Modifier.size(15.dp))
          }
        }
      }
    }

    // Composer
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      IconButton(onClick = onPickAttachment, modifier = Modifier.testTag("aihub_attach_image_button")) {
        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Attach image", tint = StudioCyan)
      }
      OutlinedTextField(
        value = prompt,
        onValueChange = { prompt = it },
        placeholder = { Text("Ask AI or request a 3D tool action…") },
        maxLines = 4,
        modifier = Modifier.weight(1f).testTag("aihub_prompt_input"),
      )
      if (isStreaming) {
        IconButton(
          onClick = onStopStreaming,
          modifier = Modifier.clip(CircleShape).background(StudioDanger).testTag("aihub_stop_button"),
        ) {
          Icon(Icons.Rounded.Stop, contentDescription = "Stop response", tint = Color.White)
        }
      } else {
        IconButton(
          onClick = {
            val clean = prompt.trim()
            if (clean.isNotEmpty()) {
              prompt = ""
              onSendMessage(clean)
            }
          },
          enabled = activeConn != null && prompt.isNotBlank(),
          modifier = Modifier.clip(CircleShape).background(if (activeConn != null && prompt.isNotBlank()) StudioCyan else StudioSurface).testTag("aihub_send_button"),
        ) {
          Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = if (activeConn != null && prompt.isNotBlank()) Color(0xFF0B0E12) else StudioTextMuted)
        }
      }
    }
  }
}

@Composable
private fun ChatBubble(
  msg: AiChatMessage,
  onCopy: () -> Unit,
  onApplyTool: (String) -> Unit,
  onDismissTool: (String) -> Unit,
) {
  val isUser = msg.role == ChatRole.USER
  val displayText = remember(msg.content, msg.toolProposals) {
    if (!isUser && msg.toolProposals.isNotEmpty()) PolyforgeAiToolBridge.stripToolBlocksForDisplay(msg.content)
    else msg.content
  }
  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 320.dp),
      shape = RoundedCornerShape(12.dp),
      color = when {
        msg.isError -> StudioDangerDim
        isUser -> StudioCyanDim
        else -> StudioSurface
      },
      border = BorderStroke(
        1.dp,
        when {
          msg.isError -> StudioDanger
          isUser -> StudioCyan.copy(alpha = 0.55f)
          else -> StudioBorder
        },
      ),
    ) {
      Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!isUser && msg.modelLabel != null) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(msg.modelLabel, style = StudioMonoStyle, color = StudioCyan, modifier = Modifier.weight(1f))
            if (msg.isStreaming) {
              CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp, color = StudioCyan)
            } else {
              IconButton(onClick = onCopy, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy response", tint = StudioTextSecondary, modifier = Modifier.size(14.dp))
              }
            }
          }
        }
        msg.attachment?.let { att ->
          Text("Attached: ${att.fileName}", style = StudioMonoStyle, color = StudioGold)
        }
        Text(displayText, style = MaterialTheme.typography.bodySmall, color = StudioTextPrimary)
      }
    }

    // Controlled Tool Execution Preview Cards
    msg.toolProposals.forEach { prop ->
      Spacer(Modifier.height(4.dp))
      ToolProposalCard(prop, onApply = { onApplyTool(prop.id) }, onDismiss = { onDismissTool(prop.id) })
    }
  }
}

@Composable
private fun ToolProposalCard(
  proposal: AiToolProposal,
  onApply: () -> Unit,
  onDismiss: () -> Unit,
) {
  val borderColor = when {
    proposal.applied -> StudioSuccess
    proposal.dismissed -> StudioBorder
    proposal.isDestructive -> StudioDanger
    else -> StudioCyan
  }
  Surface(
    modifier = Modifier.fillMaxWidth().padding(end = 24.dp),
    shape = RoundedCornerShape(10.dp),
    color = if (proposal.isDestructive) StudioDangerDim.copy(alpha = 0.65f) else StudioBgDeep,
    border = BorderStroke(1.dp, borderColor.copy(alpha = 0.7f)),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          if (proposal.isDestructive) Icons.Rounded.WarningAmber else Icons.Rounded.Build,
          contentDescription = null,
          tint = borderColor,
          modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("${proposal.category.label} • ${proposal.title}", style = MaterialTheme.typography.labelMedium, color = StudioTextPrimary, modifier = Modifier.weight(1f))
      }
      Text(proposal.previewSummary, style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
      when {
        proposal.applied -> Text(proposal.resultMessage ?: "Applied (undoable)", style = StudioMonoStyle, color = StudioSuccess)
        proposal.dismissed -> Text("Dismissed", style = StudioMonoStyle, color = StudioTextMuted)
        else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = onApply,
            colors = ButtonDefaults.buttonColors(
              containerColor = if (proposal.isDestructive) StudioDanger else StudioCyan,
              contentColor = if (proposal.isDestructive) Color.White else Color(0xFF0B0E12),
            ),
            modifier = Modifier.testTag("aihub_apply_tool_${proposal.toolName}"),
          ) {
            Text(if (proposal.isDestructive) "Confirm Delete" else "Apply Preview", style = MaterialTheme.typography.labelSmall)
          }
          OutlinedButton(onClick = onDismiss) {
            Text("Dismiss", style = MaterialTheme.typography.labelSmall, color = StudioTextSecondary)
          }
        }
      }
    }
  }
}

@Composable
private fun AiProvidersManagerTab(
  connections: List<AiConnection>,
  activeConnectionId: String?,
  isTestingConnection: Boolean,
  onSelectActive: (String) -> Unit,
  onNewProvider: (AiProviderType) -> Unit,
  onEdit: (AiConnection) -> Unit,
  onTest: (String) -> Unit,
  onToggleEnabled: (String) -> Unit,
  onDelete: (String) -> Unit,
  onRemoveModel: (String, String) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Text("Saved Connections (${connections.size})", style = MaterialTheme.typography.titleSmall, color = StudioCyan)
    if (connections.isEmpty()) {
      Surface(shape = RoundedCornerShape(10.dp), color = StudioSurface, border = BorderStroke(1.dp, StudioBorder)) {
        Text(
          "No connections configured yet. Tap any provider below to add your own encrypted API key or connect a local Ollama server.",
          style = MaterialTheme.typography.bodySmall,
          color = StudioTextSecondary,
          modifier = Modifier.padding(12.dp),
        )
      }
    } else {
      connections.forEach { conn ->
        val isActive = conn.id == activeConnectionId
        val stColor = when (conn.state) {
          ConnectionState.CONNECTED -> StudioSuccess
          ConnectionState.TESTING -> StudioCyan
          ConnectionState.FAILED -> StudioDanger
          ConnectionState.DISCONNECTED -> StudioTextMuted
          ConnectionState.UNTESTED -> StudioGold
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (isActive) StudioCyanDim.copy(alpha = 0.4f) else StudioSurface,
          border = BorderStroke(1.dp, if (isActive) StudioCyan else StudioBorder),
          modifier = Modifier.fillMaxWidth().clickable { onSelectActive(conn.id) },
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(Modifier.size(8.dp).clip(CircleShape).background(stColor))
              Spacer(Modifier.width(7.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(conn.name, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
                Text("${conn.provider.displayName} • ${conn.modelName}", style = StudioMonoStyle, color = StudioTextMuted)
              }
              Text(
                conn.latencyMs?.let { "${conn.state.label} ${it}ms" } ?: conn.state.label,
                style = StudioMonoStyle,
                color = stColor,
              )
            }
            if (conn.hasStoredApiKey) {
              Text("Key: ${conn.maskedKeyPreview} (Keystore encrypted)", style = StudioMonoStyle, color = StudioTextMuted)
            }
            conn.lastError?.let { err ->
              Text(err, style = MaterialTheme.typography.labelSmall, color = StudioDanger)
            }
            if (conn.discoveredModels.isNotEmpty()) {
              Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                conn.discoveredModels.take(6).forEach { model ->
                  Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = StudioBgDeep,
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier.clickable { onRemoveModel(conn.id, model) },
                  ) {
                    Text("$model ×", style = StudioMonoStyle, color = StudioTextSecondary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                  }
                }
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              OutlinedButton(onClick = { onTest(conn.id) }, enabled = !isTestingConnection) {
                Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(15.dp), tint = StudioCyan)
                Spacer(Modifier.width(4.dp))
                Text("Test", style = MaterialTheme.typography.labelSmall, color = StudioTextPrimary)
              }
              IconButton(onClick = { onToggleEnabled(conn.id) }) {
                Icon(
                  if (conn.isEnabled) Icons.Rounded.LinkOff else Icons.Rounded.Link,
                  contentDescription = if (conn.isEnabled) "Disconnect" else "Reconnect",
                  tint = if (conn.isEnabled) StudioGold else StudioSuccess,
                )
              }
              IconButton(onClick = { onEdit(conn) }) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit connection", tint = StudioTextSecondary)
              }
              IconButton(onClick = { onDelete(conn.id) }) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete connection", tint = StudioDanger)
              }
            }
          }
        }
      }
    }

    Spacer(Modifier.height(4.dp))
    Text("Add AI Provider", style = MaterialTheme.typography.titleSmall, color = StudioCyan)
    AiProviderType.entries.forEach { provider ->
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = StudioBgDeep,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier
          .fillMaxWidth()
          .clickable { onNewProvider(provider) }
          .testTag("aihub_add_${provider.name.lowercase()}"),
      ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text(provider.displayName, style = MaterialTheme.typography.titleSmall, color = StudioTextPrimary)
            Text(provider.protocolHint, style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)
          }
          Icon(Icons.Rounded.Add, contentDescription = "Configure ${provider.displayName}", tint = StudioCyan)
        }
      }
    }
  }
}

@Composable
private fun AiConnectionEditorTab(
  draft: AiConnectionDraft,
  isTesting: Boolean,
  onUpdateDraft: ((AiConnectionDraft) -> AiConnectionDraft) -> Unit,
  onTest: () -> Unit,
  onSave: () -> Unit,
) {
  var showKey by remember { mutableStateOf(false) }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Text(
      if (draft.editingId == null) "New AI Connection" else "Edit AI Connection",
      style = MaterialTheme.typography.titleMedium,
      color = StudioCyan,
    )

    // Provider selector chips
    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      AiProviderType.entries.forEach { p ->
        val sel = p == draft.provider
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (sel) StudioCyanDim else StudioSurface)
            .border(1.dp, if (sel) StudioCyan else StudioBorder, RoundedCornerShape(8.dp))
            .clickable {
              onUpdateDraft {
                it.copy(
                  provider = p,
                  endpointUrl = p.defaultEndpoint,
                  modelName = p.defaultModel,
                  name = if (it.name.isBlank()) p.displayName else it.name,
                )
              }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(p.displayName, style = MaterialTheme.typography.labelSmall, color = if (sel) StudioCyan else StudioTextSecondary)
        }
      }
    }

    Text(draft.provider.protocolHint, style = MaterialTheme.typography.labelSmall, color = StudioTextMuted)

    OutlinedTextField(
      value = draft.name,
      onValueChange = { v -> onUpdateDraft { it.copy(name = v) } },
      label = { Text("Connection Name") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("aihub_conn_name_input"),
    )

    OutlinedTextField(
      value = draft.endpointUrl,
      onValueChange = { v -> onUpdateDraft { it.copy(endpointUrl = v) } },
      label = { Text(if (draft.provider.allowLocalHttp) "Endpoint URL (local HTTP or HTTPS)" else "HTTPS Endpoint URL") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("aihub_endpoint_input"),
    )

    OutlinedTextField(
      value = draft.apiKeyInput,
      onValueChange = { v -> onUpdateDraft { it.copy(apiKeyInput = v) } },
      label = {
        Text(
          when {
            draft.editingId != null -> "API Key (leave blank to keep stored key)"
            draft.provider.requiresApiKey -> "API Key (stored encrypted in Android Keystore)"
            else -> "API Key (optional)"
          }
        )
      },
      singleLine = true,
      visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
      trailingIcon = {
        IconButton(onClick = { showKey = !showKey }) {
          Icon(if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle key visibility")
        }
      },
      modifier = Modifier.fillMaxWidth().testTag("aihub_apikey_input"),
    )

    OutlinedTextField(
      value = draft.modelName,
      onValueChange = { v -> onUpdateDraft { it.copy(modelName = v) } },
      label = { Text("Model Identifier") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("aihub_model_input"),
    )

    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      draft.provider.suggestedModels.forEach { preset ->
        Box(
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(6.dp))
            .background(StudioBgDeep)
            .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
            .clickable { onUpdateDraft { it.copy(modelName = preset) } }
            .padding(horizontal = 8.dp, vertical = 5.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(preset, style = StudioMonoStyle, color = StudioCyan)
        }
      }
    }

    OutlinedTextField(
      value = draft.customHeadersText,
      onValueChange = { v -> onUpdateDraft { it.copy(customHeadersText = v) } },
      label = { Text("Optional Custom Headers (Header: Value per line)") },
      minLines = 2,
      maxLines = 4,
      modifier = Modifier.fillMaxWidth().testTag("aihub_headers_input"),
    )

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(
        onClick = onTest,
        enabled = !isTesting,
        modifier = Modifier.weight(1f).testTag("aihub_test_connection_button"),
      ) {
        if (isTesting) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = StudioCyan)
        } else {
          Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = StudioCyan, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text("Test Connection", color = StudioTextPrimary)
      }
      Button(
        onClick = onSave,
        colors = ButtonDefaults.buttonColors(containerColor = StudioCyan, contentColor = Color(0xFF0B0E12)),
        modifier = Modifier.weight(1f).testTag("aihub_save_connection_button"),
      ) {
        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Save Connection")
      }
    }
  }
}

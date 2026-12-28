package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.aiconnect.AiChatMessage
import com.example.engine.aiconnect.AiConnectClient
import com.example.engine.aiconnect.AiConnectVault
import com.example.engine.aiconnect.AiConnection
import com.example.engine.aiconnect.AiConnectionDraft
import com.example.engine.aiconnect.AiConversation
import com.example.engine.aiconnect.AiProviderType
import com.example.engine.aiconnect.AiToolProposal
import com.example.engine.aiconnect.ChatImageAttachment
import com.example.engine.aiconnect.ChatRole
import com.example.engine.aiconnect.ConnectionState
import com.example.engine.aiconnect.PolyforgeAiToolBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class AiConnectUiState(
  val isOpen: Boolean = false,
  val connections: List<AiConnection> = emptyList(),
  val activeConnectionId: String? = null,
  val conversations: List<AiConversation> = emptyList(),
  val activeConversationId: String? = null,
  val draft: AiConnectionDraft = AiConnectionDraft(),
  val isTestingConnection: Boolean = false,
  val isStreaming: Boolean = false,
  val pendingAttachment: ChatImageAttachment? = null,
  val statusMessage: String? = null,
)

/**
 * Independent ViewModel managing the POLYFORGE AI Connect Hub lifecycle,
 * encrypted Keystore vault persistence, real multi-provider connection testing,
 * streaming chat, image attachments, and controlled tool proposals.
 */
class AiConnectViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(AiConnectUiState())
  val uiState: StateFlow<AiConnectUiState> = _uiState.asStateFlow()

  private var loadedFromVault = false
  private var streamJob: Job? = null
  private val streamCancelled = AtomicBoolean(false)
  private val activeCall = AtomicReference<Call?>(null)

  fun openHub(context: Context) {
    ensureLoaded(context.applicationContext)
    _uiState.update { it.copy(isOpen = true) }
  }

  fun closeHub() {
    _uiState.update { it.copy(isOpen = false) }
  }

  private fun ensureLoaded(appCtx: Context) {
    if (loadedFromVault) return
    loadedFromVault = true
    viewModelScope.launch {
      val conns = withContext(Dispatchers.IO) { AiConnectVault.loadConnectionsMeta(appCtx) }
      val convs = withContext(Dispatchers.IO) { AiConnectVault.loadConversations(appCtx) }
      _uiState.update {
        it.copy(
          connections = conns,
          activeConnectionId = conns.firstOrNull { c -> c.isEnabled }?.id ?: conns.firstOrNull()?.id,
          conversations = convs,
          activeConversationId = convs.firstOrNull()?.id,
        )
      }
    }
  }

  fun selectConnection(connId: String) {
    _uiState.update { it.copy(activeConnectionId = connId, statusMessage = null) }
  }

  fun selectModelForConnection(context: Context, connId: String, model: String) {
    val appCtx = context.applicationContext
    val next = _uiState.value.connections.map { if (it.id == connId) it.copy(modelName = model) else it }
    _uiState.update { it.copy(connections = next, statusMessage = "Switched model to $model") }
    viewModelScope.launch(Dispatchers.IO) { AiConnectVault.saveConnectionsMeta(appCtx, next) }
  }

  fun removeDiscoveredModel(context: Context, connId: String, model: String) {
    val appCtx = context.applicationContext
    val next = _uiState.value.connections.map {
      if (it.id == connId) it.copy(discoveredModels = it.discoveredModels.filterNot { m -> m == model }) else it
    }
    _uiState.update { it.copy(connections = next) }
    viewModelScope.launch(Dispatchers.IO) { AiConnectVault.saveConnectionsMeta(appCtx, next) }
  }

  fun updateDraft(fn: (AiConnectionDraft) -> AiConnectionDraft) {
    _uiState.update { it.copy(draft = fn(it.draft)) }
  }

  fun startNewConnection(provider: AiProviderType) {
    _uiState.update {
      it.copy(
        draft = AiConnectionDraft(
          provider = provider,
          name = provider.displayName,
          endpointUrl = provider.defaultEndpoint,
          modelName = provider.defaultModel,
        ),
        statusMessage = null,
      )
    }
  }

  fun startEditConnection(conn: AiConnection) {
    _uiState.update {
      it.copy(
        draft = AiConnectionDraft(
          editingId = conn.id,
          provider = conn.provider,
          name = conn.name,
          endpointUrl = conn.endpointUrl,
          modelName = conn.modelName,
          apiKeyInput = "",
          customHeadersText = "",
        ),
        statusMessage = "Editing '${conn.name}'. Leave API key blank to keep stored encrypted key.",
      )
    }
  }

  fun testDraftConnection(context: Context) {
    val appCtx = context.applicationContext
    val d = _uiState.value.draft
    val tempId = d.editingId ?: "draft_temp"
    val parsedHeaders = AiConnectClient.parseCustomHeadersText(d.customHeadersText)
    val apiKeyOverride = d.apiKeyInput.trim().takeIf { it.isNotEmpty() }
      ?: if (d.editingId != null) null else ""
    val headerOverride = parsedHeaders.takeIf { it.isNotEmpty() }
      ?: if (d.editingId != null) null else emptyMap()

    val probe = AiConnection(
      id = tempId,
      name = d.name.ifBlank { d.provider.displayName },
      provider = d.provider,
      endpointUrl = d.endpointUrl.trim(),
      modelName = d.modelName.trim().ifBlank { d.provider.defaultModel },
    )
    _uiState.update { it.copy(isTestingConnection = true, statusMessage = "Testing real API connection…") }
    viewModelScope.launch {
      val res = AiConnectClient.testConnection(appCtx, probe, overrideApiKey = apiKeyOverride, overrideHeaders = headerOverride)
      _uiState.update {
        it.copy(
          isTestingConnection = false,
          statusMessage = if (res.success) "✓ Connected: ${res.message}" else "✗ Test failed: ${res.message}",
        )
      }
    }
  }

  fun saveDraftConnection(context: Context) {
    val appCtx = context.applicationContext
    val d = _uiState.value.draft
    val endpointCheck = AiConnectClient.validateEndpointUrl(d.endpointUrl, d.provider)
    if (endpointCheck.isFailure) {
      _uiState.update { it.copy(statusMessage = "✗ ${endpointCheck.exceptionOrNull()?.message}") }
      return
    }
    val cleanEndpoint = endpointCheck.getOrThrow()
    val cleanModel = d.modelName.trim().ifBlank { d.provider.defaultModel }
    val cleanName = d.name.trim().ifBlank { d.provider.displayName }
    val parsedHeaders = AiConnectClient.parseCustomHeadersText(d.customHeadersText)

    val existing = d.editingId?.let { id -> _uiState.value.connections.firstOrNull { it.id == id } }
    val connId = existing?.id ?: AiConnection(name = cleanName, provider = d.provider, endpointUrl = cleanEndpoint, modelName = cleanModel).id

    val newKeyRaw = d.apiKeyInput.trim()
    val finalKey = if (newKeyRaw.isNotEmpty()) newKeyRaw else if (existing != null) AiConnectVault.getApiKey(appCtx, existing.id) else ""
    val finalHeaders = if (parsedHeaders.isNotEmpty()) parsedHeaders else if (existing != null) AiConnectVault.getCustomHeaders(appCtx, existing.id) else emptyMap()

    val savedConn = AiConnection(
      id = connId,
      name = cleanName,
      provider = d.provider,
      endpointUrl = cleanEndpoint,
      modelName = cleanModel,
      customHeaderKeys = finalHeaders.keys.toList(),
      hasStoredApiKey = finalKey.isNotEmpty(),
      maskedKeyPreview = AiConnectVault.maskApiKey(finalKey),
      state = ConnectionState.UNTESTED,
      isEnabled = true,
    )

    val nextList = if (existing != null) {
      _uiState.value.connections.map { if (it.id == connId) savedConn else it }
    } else {
      listOf(savedConn) + _uiState.value.connections
    }

    _uiState.update {
      it.copy(
        connections = nextList,
        activeConnectionId = connId,
        draft = AiConnectionDraft(),
        statusMessage = "Saved '$cleanName'. Running real connection check…",
      )
    }

    viewModelScope.launch {
      withContext(Dispatchers.IO) {
        AiConnectVault.storeCredentials(appCtx, connId, finalKey, finalHeaders)
        AiConnectVault.saveConnectionsMeta(appCtx, nextList)
      }
      testExistingConnection(appCtx, connId)
    }
  }

  fun testExistingConnection(context: Context, connId: String) {
    val appCtx = context.applicationContext
    val target = _uiState.value.connections.firstOrNull { it.id == connId } ?: return
    _uiState.update { st ->
      st.copy(
        isTestingConnection = true,
        connections = st.connections.map { if (it.id == connId) it.copy(state = ConnectionState.TESTING, lastError = null) else it },
      )
    }
    viewModelScope.launch {
      val res = AiConnectClient.testConnection(appCtx, target)
      val updatedList = _uiState.value.connections.map { c ->
        if (c.id == connId) {
          c.copy(
            state = if (res.success) ConnectionState.CONNECTED else ConnectionState.FAILED,
            lastCheckedAt = System.currentTimeMillis(),
            lastError = if (res.success) null else res.message,
            discoveredModels = if (res.availableModels.isNotEmpty()) res.availableModels else c.discoveredModels,
            latencyMs = res.latencyMs,
          )
        } else c
      }
      _uiState.update {
        it.copy(
          isTestingConnection = false,
          connections = updatedList,
          statusMessage = if (res.success) "✓ ${target.name}: ${res.message}" else "✗ ${target.name}: ${res.message}",
        )
      }
      withContext(Dispatchers.IO) { AiConnectVault.saveConnectionsMeta(appCtx, updatedList) }
    }
  }

  fun toggleConnectionEnabled(context: Context, connId: String) {
    val appCtx = context.applicationContext
    val next = _uiState.value.connections.map { c ->
      if (c.id == connId) {
        val en = !c.isEnabled
        c.copy(isEnabled = en, state = if (en) ConnectionState.UNTESTED else ConnectionState.DISCONNECTED)
      } else c
    }
    _uiState.update { it.copy(connections = next) }
    viewModelScope.launch(Dispatchers.IO) { AiConnectVault.saveConnectionsMeta(appCtx, next) }
  }

  fun deleteConnection(context: Context, connId: String) {
    val appCtx = context.applicationContext
    val next = _uiState.value.connections.filterNot { it.id == connId }
    val nextActive = if (_uiState.value.activeConnectionId == connId) next.firstOrNull()?.id else _uiState.value.activeConnectionId
    _uiState.update { it.copy(connections = next, activeConnectionId = nextActive, statusMessage = "Connection & encrypted key removed") }
    viewModelScope.launch(Dispatchers.IO) {
      AiConnectVault.deleteCredentials(appCtx, connId)
      AiConnectVault.saveConnectionsMeta(appCtx, next)
    }
  }

  fun newConversation(context: Context) {
    val conv = AiConversation(connectionId = _uiState.value.activeConnectionId)
    val next = listOf(conv) + _uiState.value.conversations
    _uiState.update { it.copy(conversations = next, activeConversationId = conv.id) }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) { AiConnectVault.saveConversations(appCtx, next) }
  }

  fun selectConversation(convId: String) {
    _uiState.update { it.copy(activeConversationId = convId) }
  }

  fun deleteConversation(context: Context, convId: String) {
    val appCtx = context.applicationContext
    val next = _uiState.value.conversations.filterNot { it.id == convId }
    val nextActive = if (_uiState.value.activeConversationId == convId) next.firstOrNull()?.id else _uiState.value.activeConversationId
    _uiState.update { it.copy(conversations = next, activeConversationId = nextActive) }
    viewModelScope.launch(Dispatchers.IO) { AiConnectVault.saveConversations(appCtx, next) }
  }

  fun attachImageUri(context: Context, uri: Uri) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      val res = withContext(Dispatchers.IO) { AiConnectClient.encodeImageUri(appCtx, uri) }
      res.onSuccess { att -> _uiState.update { it.copy(pendingAttachment = att) } }
        .onFailure { err -> _uiState.update { it.copy(statusMessage = "Attachment failed: ${err.message}") } }
    }
  }

  fun clearPendingAttachment() {
    _uiState.update { it.copy(pendingAttachment = null) }
  }

  fun sendMessage(context: Context, userText: String, sceneSummary: String) {
    val appCtx = context.applicationContext
    val s = _uiState.value
    val conn = s.connections.firstOrNull { it.id == s.activeConnectionId }
      ?: s.connections.firstOrNull { it.isEnabled }
      ?: run {
        _uiState.update { it.copy(statusMessage = "Please connect an AI provider first.") }
        return
      }
    if (!conn.isEnabled) {
      _uiState.update { it.copy(statusMessage = "'${conn.name}' is disconnected. Reconnect it in Providers.") }
      return
    }

    val existingConv = s.conversations.firstOrNull { it.id == s.activeConversationId }
    val conv = existingConv ?: AiConversation(title = userText.take(28), connectionId = conn.id)
    val userMsg = AiChatMessage(role = ChatRole.USER, content = userText, attachment = s.pendingAttachment)
    val assistantMsg = AiChatMessage(
      role = ChatRole.ASSISTANT,
      content = "",
      modelLabel = "${conn.name} • ${conn.modelName}",
      isStreaming = true,
    )
    val updatedTitle = if (conv.messages.isEmpty()) userText.take(28) else conv.title
    val historyForApi = conv.messages + userMsg
    val nextConv = conv.copy(
      title = updatedTitle,
      connectionId = conn.id,
      messages = conv.messages + userMsg + assistantMsg,
      updatedAt = System.currentTimeMillis(),
    )
    val nextConvs = if (existingConv != null) {
      s.conversations.map { if (it.id == conv.id) nextConv else it }
    } else {
      listOf(nextConv) + s.conversations
    }

    streamCancelled.set(false)
    streamJob?.cancel()
    _uiState.update {
      it.copy(
        conversations = nextConvs,
        activeConversationId = conv.id,
        pendingAttachment = null,
        isStreaming = true,
        statusMessage = null,
      )
    }

    val systemPrompt = PolyforgeAiToolBridge.buildSystemPrompt(sceneSummary)
    streamJob = viewModelScope.launch {
      try {
        val acc = StringBuilder()
        val res = AiConnectClient.streamChat(
          context = appCtx,
          connection = conn,
          history = historyForApi,
          systemPrompt = systemPrompt,
          cancelled = streamCancelled,
          activeCall = activeCall,
          onDelta = { delta ->
            acc.append(delta)
            val snap = acc.toString()
            updateAssistantMessage(conv.id, assistantMsg.id) { it.copy(content = snap, isStreaming = true) }
          },
        )
        res.onSuccess { finalText ->
          val proposals = PolyforgeAiToolBridge.parseToolProposals(finalText)
          updateAssistantMessage(conv.id, assistantMsg.id) {
            it.copy(content = finalText, isStreaming = false, toolProposals = proposals)
          }
          // Mark connection connected after verified real reply
          val syncedConns = _uiState.value.connections.map { c ->
            if (c.id == conn.id) c.copy(state = ConnectionState.CONNECTED, lastCheckedAt = System.currentTimeMillis(), lastError = null) else c
          }
          _uiState.update { it.copy(isStreaming = false, connections = syncedConns) }
          withContext(Dispatchers.IO) {
            AiConnectVault.saveConnectionsMeta(appCtx, syncedConns)
            AiConnectVault.saveConversations(appCtx, _uiState.value.conversations)
          }
        }.onFailure { err ->
          if (err is CancellationException) throw err
          val safeMsg = err.message ?: "Request failed"
          updateAssistantMessage(conv.id, assistantMsg.id) {
            it.copy(content = "Error: $safeMsg", isError = true, isStreaming = false)
          }
          _uiState.update { it.copy(isStreaming = false, statusMessage = safeMsg) }
          withContext(Dispatchers.IO) { AiConnectVault.saveConversations(appCtx, _uiState.value.conversations) }
        }
      } catch (_: CancellationException) {
        updateAssistantMessage(conv.id, assistantMsg.id) {
          it.copy(content = it.content.ifBlank { "[Stopped]" }, isStreaming = false)
        }
        _uiState.update { it.copy(isStreaming = false) }
      }
    }
  }

  fun stopStreaming() {
    streamCancelled.set(true)
    activeCall.getAndSet(null)?.cancel()
    streamJob?.cancel()
  }

  private fun updateAssistantMessage(convId: String, msgId: String, fn: (AiChatMessage) -> AiChatMessage) {
    _uiState.update { st ->
      st.copy(
        conversations = st.conversations.map { conv ->
          if (conv.id == convId) conv.copy(messages = conv.messages.map { m -> if (m.id == msgId) fn(m) else m })
          else conv
        }
      )
    }
  }

  fun markToolProposalApplied(context: Context, msgId: String, propId: String, resultMessage: String) {
    val convId = _uiState.value.activeConversationId ?: return
    updateAssistantMessage(convId, msgId) { m ->
      m.copy(toolProposals = m.toolProposals.map { if (it.id == propId) it.copy(applied = true, resultMessage = resultMessage) else it })
    }
    _uiState.update { it.copy(statusMessage = "✓ $resultMessage") }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) { AiConnectVault.saveConversations(appCtx, _uiState.value.conversations) }
  }

  fun dismissToolProposal(context: Context, msgId: String, propId: String) {
    val convId = _uiState.value.activeConversationId ?: return
    updateAssistantMessage(convId, msgId) { m ->
      m.copy(toolProposals = m.toolProposals.map { if (it.id == propId) it.copy(dismissed = true) else it })
    }
    val appCtx = context.applicationContext
    viewModelScope.launch(Dispatchers.IO) { AiConnectVault.saveConversations(appCtx, _uiState.value.conversations) }
  }

  fun findToolProposal(msgId: String, propId: String): AiToolProposal? {
    val conv = _uiState.value.conversations.firstOrNull { it.id == _uiState.value.activeConversationId } ?: return null
    val msg = conv.messages.firstOrNull { it.id == msgId } ?: return null
    return msg.toolProposals.firstOrNull { it.id == propId }
  }

  override fun onCleared() {
    streamCancelled.set(true)
    activeCall.getAndSet(null)?.cancel()
    streamJob?.cancel()
    super.onCleared()
  }
}

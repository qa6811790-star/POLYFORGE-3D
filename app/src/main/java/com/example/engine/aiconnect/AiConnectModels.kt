package com.example.engine.aiconnect

import org.json.JSONObject
import java.util.UUID

/**
 * Supported external AI providers in the independent POLYFORGE AI Connect Hub.
 * Each provider uses its real official or OpenAI-compatible HTTP API.
 */
enum class AiProviderType(
  val displayName: String,
  val defaultEndpoint: String,
  val defaultModel: String,
  val suggestedModels: List<String>,
  val requiresApiKey: Boolean,
  val allowLocalHttp: Boolean,
  val protocolHint: String,
) {
  OPENAI(
    displayName = "OpenAI ChatGPT",
    defaultEndpoint = "https://api.openai.com/v1",
    defaultModel = "gpt-4o-mini",
    suggestedModels = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "gpt-4.1", "o3-mini"),
    requiresApiKey = true,
    allowLocalHttp = false,
    protocolHint = "OpenAI Chat Completions API (Bearer key, SSE streaming)",
  ),
  GEMINI(
    displayName = "Google Gemini",
    defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta",
    defaultModel = "gemini-2.0-flash",
    suggestedModels = listOf("gemini-2.0-flash", "gemini-2.5-flash", "gemini-2.5-pro", "gemini-1.5-pro"),
    requiresApiKey = true,
    allowLocalHttp = false,
    protocolHint = "Google Generative Language API (x-goog-api-key, SSE streaming)",
  ),
  ANTHROPIC(
    displayName = "Anthropic Claude",
    defaultEndpoint = "https://api.anthropic.com/v1",
    defaultModel = "claude-3-5-sonnet-latest",
    suggestedModels = listOf("claude-3-5-sonnet-latest", "claude-3-5-haiku-latest", "claude-3-7-sonnet-latest"),
    requiresApiKey = true,
    allowLocalHttp = false,
    protocolHint = "Anthropic Messages API (x-api-key, SSE streaming)",
  ),
  META_LLAMA(
    displayName = "Meta Llama (Compatible)",
    defaultEndpoint = "https://api.groq.com/openai/v1",
    defaultModel = "llama-3.3-70b-versatile",
    suggestedModels = listOf(
      "llama-3.3-70b-versatile",
      "llama-3.1-8b-instant",
      "meta-llama/Llama-3.3-70B-Instruct-Turbo",
      "accounts/fireworks/models/llama-v3p3-70b-instruct",
    ),
    requiresApiKey = true,
    allowLocalHttp = false,
    protocolHint = "Meta has no single public REST endpoint; connect via Groq, Together, Fireworks, or any OpenAI-compatible host.",
  ),
  OLLAMA_LOCAL(
    displayName = "Ollama Local AI",
    defaultEndpoint = "http://10.0.2.2:11434",
    defaultModel = "llama3.2",
    suggestedModels = listOf("llama3.2", "qwen2.5-coder", "mistral", "gemma3", "llava"),
    requiresApiKey = false,
    allowLocalHttp = true,
    protocolHint = "Local Ollama server (10.0.2.2 for emulator, or your PC LAN IP on Wi-Fi). No API key needed.",
  ),
  CUSTOM_OPENAI(
    displayName = "Custom OpenAI-Compatible",
    defaultEndpoint = "https://openrouter.ai/api/v1",
    defaultModel = "openai/gpt-4o-mini",
    suggestedModels = listOf("openai/gpt-4o-mini", "deepseek/deepseek-chat", "mistralai/mistral-large-latest"),
    requiresApiKey = false,
    allowLocalHttp = false,
    protocolHint = "Any HTTPS OpenAI-compatible /chat/completions provider (OpenRouter, vLLM, Azure proxy, etc.).",
  ),
}

enum class ConnectionState(val label: String) {
  UNTESTED("Untested"),
  TESTING("Testing…"),
  CONNECTED("Connected"),
  DISCONNECTED("Disconnected"),
  FAILED("Failed"),
}

data class AiConnection(
  val id: String = "conn_${UUID.randomUUID().toString().take(8)}",
  val name: String,
  val provider: AiProviderType,
  val endpointUrl: String,
  val modelName: String,
  /** Custom HTTP headers as key→value (stored encrypted with credentials, never logged). */
  val customHeaderKeys: List<String> = emptyList(),
  val hasStoredApiKey: Boolean = false,
  val maskedKeyPreview: String = "",
  val state: ConnectionState = ConnectionState.UNTESTED,
  val isEnabled: Boolean = true,
  val lastCheckedAt: Long? = null,
  val lastError: String? = null,
  val discoveredModels: List<String> = emptyList(),
  val latencyMs: Long? = null,
) {
  val isReadyForChat: Boolean
    get() = isEnabled && state == ConnectionState.CONNECTED
}

data class ConnectionTestResult(
  val success: Boolean,
  val message: String,
  val latencyMs: Long,
  val availableModels: List<String> = emptyList(),
  val httpStatus: Int? = null,
)

enum class ChatRole { USER, ASSISTANT, SYSTEM }

data class ChatImageAttachment(
  val id: String = UUID.randomUUID().toString().take(8),
  val fileName: String,
  val mimeType: String = "image/jpeg",
  /** Small resized JPEG bytes encoded as Base64 (never logged). */
  val base64Data: String,
)

enum class AiToolCategory(val label: String) {
  OBJECT_CREATION("3D Object Creation"),
  TRANSFORM("Object Transform"),
  MATERIAL("Material Creation"),
  TEXTURE("Texture Assignment"),
  CAMERA("Camera Positioning"),
  LIGHTING("Lighting Setup"),
  ANIMATION("Animation Assist"),
  SCENE("Scene Management"),
  ASSET_LIBRARY("Asset Library"),
}

data class AiToolProposal(
  val id: String = "tool_${UUID.randomUUID().toString().take(8)}",
  val toolName: String,
  val category: AiToolCategory,
  val title: String,
  val previewSummary: String,
  val paramsJson: String,
  val isDestructive: Boolean = false,
  val applied: Boolean = false,
  val dismissed: Boolean = false,
  val resultMessage: String? = null,
) {
  fun params(): JSONObject = runCatching { JSONObject(paramsJson) }.getOrDefault(JSONObject())
}

data class AiChatMessage(
  val id: String = "msg_${UUID.randomUUID().toString().take(8)}",
  val role: ChatRole,
  val content: String,
  val timestampMs: Long = System.currentTimeMillis(),
  val modelLabel: String? = null,
  val attachment: ChatImageAttachment? = null,
  val toolProposals: List<AiToolProposal> = emptyList(),
  val isError: Boolean = false,
  val isStreaming: Boolean = false,
)

data class AiConversation(
  val id: String = "conv_${UUID.randomUUID().toString().take(8)}",
  val title: String = "New Chat",
  val connectionId: String? = null,
  val messages: List<AiChatMessage> = emptyList(),
  val updatedAt: Long = System.currentTimeMillis(),
)

data class AiConnectionDraft(
  val editingId: String? = null,
  val provider: AiProviderType = AiProviderType.OPENAI,
  val name: String = "",
  val endpointUrl: String = AiProviderType.OPENAI.defaultEndpoint,
  val modelName: String = AiProviderType.OPENAI.defaultModel,
  val apiKeyInput: String = "",
  val customHeadersText: String = "", // lines of Header-Name: value
)

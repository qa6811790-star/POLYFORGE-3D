package com.example.engine.aiconnect

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.engine.gltf.GltfLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Real multi-provider AI HTTP client for POLYFORGE AI Connect Hub.
 *
 * Security & Honesty guarantees:
 * - Zero hardcoded API keys.
 * - Strict HTTPS enforcement for all remote providers; HTTP permitted ONLY for
 *   Ollama Local AI pointing to loopback / emulator host / private LAN IP.
 * - Never logs API keys or custom secret header values.
 * - Connection Test only returns success on a real HTTP 2xx API response.
 * - Supports real streaming (SSE / NDJSON) with cancellation.
 */
object AiConnectClient {
  private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
  private val DISALLOWED_HEADER_NAMES = setOf("host", "content-length", "transfer-encoding")

  private val httpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(90, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .followRedirects(false)
    .build()

  /**
   * Validates endpoint URL strictly.
   * Returns normalized base URL without trailing slash, or failure with clear message.
   */
  fun validateEndpointUrl(rawUrl: String, provider: AiProviderType): Result<String> = runCatching {
    val clean = rawUrl.trim().trimEnd('/')
    require(clean.isNotEmpty()) { "Endpoint URL cannot be empty" }
    val uri = URI(clean)
    val scheme = uri.scheme?.lowercase() ?: error("URL must include https:// scheme")
    val host = uri.host?.lowercase() ?: error("Invalid host in endpoint URL")
    require(host != "169.254.169.254" && host != "metadata.google.internal") {
      "Blocked link-local metadata endpoint"
    }

    if (scheme == "https") {
      // Allowed for all providers
    } else if (scheme == "http" && provider.allowLocalHttp) {
      require(isLocalNetworkHost(host)) {
        "Plain HTTP for Ollama is only permitted on local hosts (localhost, 127.0.0.1, 10.0.2.2, or private LAN IP). Use HTTPS for remote servers."
      }
    } else if (scheme == "http") {
      error("HTTPS is required for ${provider.displayName}. Use https:// endpoint.")
    } else {
      error("Unsupported URL scheme '$scheme'. Use https://.")
    }
    clean
  }

  private fun isLocalNetworkHost(host: String): Boolean {
    if (host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || host == "::1" || host.endsWith(".local")) return true
    return runCatching {
      val parts = host.split(".")
      if (parts.size == 4 && parts.all { p -> p.toIntOrNull()?.let { it in 0..255 } == true }) {
        val a = parts[0].toInt()
        val b = parts[1].toInt()
        a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
      } else {
        InetAddress.getByName(host).isLoopbackAddress
      }
    }.getOrDefault(false)
  }

  /** Parses user-entered `Header-Name: value` lines safely. */
  fun parseCustomHeadersText(raw: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    raw.lineSequence().forEach { line ->
      val idx = line.indexOf(':')
      if (idx > 0) {
        val name = line.substring(0, idx).trim()
        val value = line.substring(idx + 1).trim()
        if (name.isNotEmpty() && value.isNotEmpty() && name.lowercase() !in DISALLOWED_HEADER_NAMES && !name.contains('\n') && !value.contains('\n')) {
          out[name] = value
        }
      }
    }
    return out
  }

  private fun applyCustomHeaders(builder: Request.Builder, headers: Map<String, String>) {
    headers.forEach { (k, v) ->
      if (k.lowercase() !in DISALLOWED_HEADER_NAMES && k.isNotBlank() && v.isNotBlank()) {
        runCatching { builder.header(k, v) }
      }
    }
  }

  /**
   * Executes a REAL API verification request checking auth, reachability, and model availability.
   */
  suspend fun testConnection(
    context: Context,
    connection: AiConnection,
    overrideApiKey: String? = null,
    overrideHeaders: Map<String, String>? = null,
  ): ConnectionTestResult = withContext(Dispatchers.IO) {
    val endpointRes = validateEndpointUrl(connection.endpointUrl, connection.provider)
    if (endpointRes.isFailure) {
      return@withContext ConnectionTestResult(false, endpointRes.exceptionOrNull()?.message ?: "Invalid URL", 0L)
    }
    val base = endpointRes.getOrThrow()
    val apiKey = (overrideApiKey ?: AiConnectVault.getApiKey(context, connection.id)).trim()
    val headers = overrideHeaders ?: AiConnectVault.getCustomHeaders(context, connection.id)
    val secrets = buildList {
      if (apiKey.isNotEmpty()) add(apiKey)
      addAll(headers.values)
    }

    if (connection.provider.requiresApiKey && apiKey.isEmpty()) {
      return@withContext ConnectionTestResult(false, "API key is required for ${connection.provider.displayName}.", 0L)
    }

    val startMs = System.currentTimeMillis()
    runCatching {
      val req = buildTestRequest(connection.provider, base, apiKey, connection.modelName, headers)
      httpClient.newCall(req).execute().use { resp ->
        val elapsed = System.currentTimeMillis() - startMs
        val bodyStr = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
          val errDetail = extractErrorMessage(bodyStr).ifBlank { resp.message }
          val safeMsg = AiConnectVault.redactSecrets("HTTP ${resp.code}: $errDetail", secrets)
          return@withContext ConnectionTestResult(false, safeMsg, elapsed, httpStatus = resp.code)
        }
        val models = parseDiscoveredModels(connection.provider, bodyStr)
        val modelNote = if (models.isNotEmpty()) {
          val found = models.any { it.equals(connection.modelName, ignoreCase = true) || it.endsWith("/${connection.modelName}", true) }
          if (found) "Model '${connection.modelName}' verified (${models.size} listed)."
          else "Connected (${models.size} models listed). Selected '${connection.modelName}' was not in list — verify model name."
        } else {
          "Authenticated & responded (${elapsed}ms)."
        }
        ConnectionTestResult(true, modelNote, elapsed, availableModels = models, httpStatus = resp.code)
      }
    }.getOrElse { err ->
      val elapsed = System.currentTimeMillis() - startMs
      val safe = AiConnectVault.redactSecrets(err.message ?: "Network connection failed", secrets)
      ConnectionTestResult(false, safe, elapsed)
    }
  }

  private fun buildTestRequest(
    provider: AiProviderType,
    base: String,
    apiKey: String,
    model: String,
    customHeaders: Map<String, String>,
  ): Request {
    val b = Request.Builder()
    applyCustomHeaders(b, customHeaders)
    return when (provider) {
      AiProviderType.OPENAI, AiProviderType.META_LLAMA, AiProviderType.CUSTOM_OPENAI -> {
        if (apiKey.isNotEmpty()) b.header("Authorization", "Bearer $apiKey")
        b.url("$base/models").get().build()
      }
      AiProviderType.GEMINI -> {
        b.header("x-goog-api-key", apiKey)
        b.url("$base/models").get().build()
      }
      AiProviderType.ANTHROPIC -> {
        b.header("x-api-key", apiKey)
        b.header("anthropic-version", "2023-06-01")
        // Verify auth + model directly with minimal 1-token ping
        val payload = JSONObject().apply {
          put("model", model)
          put("max_tokens", 1)
          put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "ping")))
        }
        b.url("$base/messages").post(payload.toString().toRequestBody(JSON_MEDIA)).build()
      }
      AiProviderType.OLLAMA_LOCAL -> {
        b.url("$base/api/tags").get().build()
      }
    }
  }

  fun parseDiscoveredModels(provider: AiProviderType, body: String): List<String> = runCatching {
    val root = JSONObject(body)
    when (provider) {
      AiProviderType.OPENAI, AiProviderType.META_LLAMA, AiProviderType.CUSTOM_OPENAI -> {
        val arr = root.optJSONArray("data") ?: return emptyList()
        (0 until arr.length()).mapNotNull { arr.getJSONObject(it).optString("id").takeIf { id -> id.isNotBlank() } }.take(60)
      }
      AiProviderType.GEMINI -> {
        val arr = root.optJSONArray("models") ?: return emptyList()
        (0 until arr.length()).mapNotNull {
          arr.getJSONObject(it).optString("name").removePrefix("models/").takeIf { n -> n.isNotBlank() }
        }.take(60)
      }
      AiProviderType.OLLAMA_LOCAL -> {
        val arr = root.optJSONArray("models") ?: return emptyList()
        (0 until arr.length()).mapNotNull { arr.getJSONObject(it).optString("name").takeIf { n -> n.isNotBlank() } }.take(60)
      }
      AiProviderType.ANTHROPIC -> emptyList()
    }
  }.getOrDefault(emptyList())

  /**
   * Streams a real chat completion from the selected provider, emitting incremental text deltas.
   */
  suspend fun streamChat(
    context: Context,
    connection: AiConnection,
    history: List<AiChatMessage>,
    systemPrompt: String,
    cancelled: AtomicBoolean,
    activeCall: AtomicReference<Call?>,
    onDelta: (String) -> Unit,
  ): Result<String> = withContext(Dispatchers.IO) {
    val endpointRes = validateEndpointUrl(connection.endpointUrl, connection.provider)
    if (endpointRes.isFailure) {
      return@withContext Result.failure(endpointRes.exceptionOrNull() ?: IllegalArgumentException("Invalid endpoint URL"))
    }
    val base = endpointRes.getOrThrow()
    val apiKey = AiConnectVault.getApiKey(context, connection.id).trim()
    val customHeaders = AiConnectVault.getCustomHeaders(context, connection.id)
    val secrets = buildList {
      if (apiKey.isNotEmpty()) add(apiKey)
      addAll(customHeaders.values)
    }

    if (connection.provider.requiresApiKey && apiKey.isEmpty()) {
      return@withContext Result.failure(IllegalStateException("Missing API key for ${connection.provider.displayName}. Edit connection to add a key."))
    }

    runCatching {
      val req = buildChatRequest(connection.provider, base, apiKey, connection.modelName, history, systemPrompt, customHeaders)
      val call = httpClient.newCall(req)
      activeCall.set(call)
      try {
        call.execute().use { resp ->
          if (!resp.isSuccessful) {
            val errBody = resp.body?.string().orEmpty()
            val detail = extractErrorMessage(errBody).ifBlank { resp.message }
            error(AiConnectVault.redactSecrets("HTTP ${resp.code}: $detail", secrets))
          }
          val body = resp.body ?: error("Empty response body from provider")
          val acc = StringBuilder()
          val reader = BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8))
          val contentType = resp.header("Content-Type").orEmpty().lowercase()

          if (connection.provider == AiProviderType.OLLAMA_LOCAL || contentType.contains("ndjson")) {
            var line: String?
            while (!cancelled.get()) {
              line = reader.readLine() ?: break
              val trimmed = line.trim()
              if (trimmed.isEmpty()) continue
              val delta = parseOllamaLineDelta(trimmed)
              if (delta.isNotEmpty()) {
                acc.append(delta)
                onDelta(delta)
              }
            }
          } else if (contentType.contains("event-stream")) {
            var line: String?
            while (!cancelled.get()) {
              line = reader.readLine() ?: break
              val trimmed = line.trim()
              if (!trimmed.startsWith("data:")) continue
              val data = trimmed.removePrefix("data:").trim()
              if (data.isEmpty() || data == "[DONE]") continue
              val delta = parseSseDelta(connection.provider, data)
              if (delta.isNotEmpty()) {
                acc.append(delta)
                onDelta(delta)
              }
            }
          } else {
            // Non-streaming JSON fallback
            val fullBody = reader.readText()
            val parsed = parseNonStreamingReply(connection.provider, fullBody)
            acc.append(parsed)
            if (parsed.isNotEmpty()) onDelta(parsed)
          }

          if (cancelled.get()) error("Cancelled")
          val finalText = acc.toString().trim()
          require(finalText.isNotEmpty()) { "Provider returned an empty reply." }
          finalText
        }
      } finally {
        activeCall.compareAndSet(call, null)
      }
    }.recoverCatching { err ->
      throw IllegalStateException(AiConnectVault.redactSecrets(err.message ?: "Request failed", secrets), err)
    }
  }

  private fun buildChatRequest(
    provider: AiProviderType,
    base: String,
    apiKey: String,
    model: String,
    history: List<AiChatMessage>,
    systemPrompt: String,
    customHeaders: Map<String, String>,
  ): Request {
    val b = Request.Builder()
    applyCustomHeaders(b, customHeaders)
    return when (provider) {
      AiProviderType.OPENAI, AiProviderType.META_LLAMA, AiProviderType.CUSTOM_OPENAI -> {
        if (apiKey.isNotEmpty()) b.header("Authorization", "Bearer $apiKey")
        val msgs = JSONArray()
        if (systemPrompt.isNotBlank()) msgs.put(JSONObject().put("role", "system").put("content", systemPrompt))
        history.filterNot { it.isError }.forEach { m ->
          val role = if (m.role == ChatRole.USER) "user" else if (m.role == ChatRole.ASSISTANT) "assistant" else "system"
          if (m.attachment != null && m.role == ChatRole.USER) {
            val contentArr = JSONArray()
              .put(JSONObject().put("type", "text").put("text", m.content))
              .put(
                JSONObject()
                  .put("type", "image_url")
                  .put("image_url", JSONObject().put("url", "data:${m.attachment.mimeType};base64,${m.attachment.base64Data}")),
              )
            msgs.put(JSONObject().put("role", role).put("content", contentArr))
          } else {
            msgs.put(JSONObject().put("role", role).put("content", m.content))
          }
        }
        val payload = JSONObject().apply {
          put("model", model)
          put("stream", true)
          put("messages", msgs)
        }
        b.url("$base/chat/completions").post(payload.toString().toRequestBody(JSON_MEDIA)).build()
      }

      AiProviderType.GEMINI -> {
        b.header("x-goog-api-key", apiKey)
        val contents = JSONArray()
        history.filterNot { it.isError || it.role == ChatRole.SYSTEM }.forEach { m ->
          val role = if (m.role == ChatRole.USER) "user" else "model"
          val parts = JSONArray().put(JSONObject().put("text", m.content))
          if (m.attachment != null && m.role == ChatRole.USER) {
            parts.put(
              JSONObject().put(
                "inline_data",
                JSONObject().put("mime_type", m.attachment.mimeType).put("data", m.attachment.base64Data),
              ),
            )
          }
          contents.put(JSONObject().put("role", role).put("parts", parts))
        }
        val payload = JSONObject().apply {
          if (systemPrompt.isNotBlank()) {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
          }
          put("contents", contents)
        }
        b.url("$base/models/$model:streamGenerateContent?alt=sse").post(payload.toString().toRequestBody(JSON_MEDIA)).build()
      }

      AiProviderType.ANTHROPIC -> {
        b.header("x-api-key", apiKey)
        b.header("anthropic-version", "2023-06-01")
        val msgs = JSONArray()
        history.filterNot { it.isError || it.role == ChatRole.SYSTEM }.forEach { m ->
          val role = if (m.role == ChatRole.USER) "user" else "assistant"
          if (m.attachment != null && m.role == ChatRole.USER) {
            val contentArr = JSONArray()
              .put(
                JSONObject()
                  .put("type", "image")
                  .put(
                    "source",
                    JSONObject()
                      .put("type", "base64")
                      .put("media_type", m.attachment.mimeType)
                      .put("data", m.attachment.base64Data),
                  ),
              )
              .put(JSONObject().put("type", "text").put("text", m.content))
            msgs.put(JSONObject().put("role", role).put("content", contentArr))
          } else {
            msgs.put(JSONObject().put("role", role).put("content", m.content))
          }
        }
        val payload = JSONObject().apply {
          put("model", model)
          put("max_tokens", 2048)
          put("stream", true)
          if (systemPrompt.isNotBlank()) put("system", systemPrompt)
          put("messages", msgs)
        }
        b.url("$base/messages").post(payload.toString().toRequestBody(JSON_MEDIA)).build()
      }

      AiProviderType.OLLAMA_LOCAL -> {
        val msgs = JSONArray()
        if (systemPrompt.isNotBlank()) msgs.put(JSONObject().put("role", "system").put("content", systemPrompt))
        history.filterNot { it.isError }.forEach { m ->
          val role = if (m.role == ChatRole.USER) "user" else if (m.role == ChatRole.ASSISTANT) "assistant" else "system"
          val obj = JSONObject().put("role", role).put("content", m.content)
          if (m.attachment != null && m.role == ChatRole.USER) {
            obj.put("images", JSONArray().put(m.attachment.base64Data))
          }
          msgs.put(obj)
        }
        val payload = JSONObject().apply {
          put("model", model)
          put("stream", true)
          put("messages", msgs)
        }
        b.url("$base/api/chat").post(payload.toString().toRequestBody(JSON_MEDIA)).build()
      }
    }
  }

  fun parseSseDelta(provider: AiProviderType, dataJson: String): String = runCatching {
    val root = JSONObject(dataJson)
    when (provider) {
      AiProviderType.OPENAI, AiProviderType.META_LLAMA, AiProviderType.CUSTOM_OPENAI -> {
        val choices = root.optJSONArray("choices") ?: return ""
        if (choices.length() == 0) return ""
        choices.getJSONObject(0).optJSONObject("delta")?.optString("content", "").orEmpty()
      }
      AiProviderType.GEMINI -> {
        val cands = root.optJSONArray("candidates") ?: return ""
        if (cands.length() == 0) return ""
        val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text", ""))
        sb.toString()
      }
      AiProviderType.ANTHROPIC -> {
        if (root.optString("type") == "content_block_delta") {
          root.optJSONObject("delta")?.optString("text", "").orEmpty()
        } else ""
      }
      AiProviderType.OLLAMA_LOCAL -> parseOllamaLineDelta(dataJson)
    }
  }.getOrDefault("")

  fun parseOllamaLineDelta(lineJson: String): String = runCatching {
    val root = JSONObject(lineJson)
    root.optJSONObject("message")?.optString("content", "").orEmpty()
  }.getOrDefault("")

  fun parseNonStreamingReply(provider: AiProviderType, body: String): String = runCatching {
    val root = JSONObject(body)
    when (provider) {
      AiProviderType.OPENAI, AiProviderType.META_LLAMA, AiProviderType.CUSTOM_OPENAI -> {
        root.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content", "")
      }
      AiProviderType.GEMINI -> {
        val parts = root.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
        (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text", "") }
      }
      AiProviderType.ANTHROPIC -> {
        val arr = root.getJSONArray("content")
        (0 until arr.length()).joinToString("") { arr.getJSONObject(it).optString("text", "") }
      }
      AiProviderType.OLLAMA_LOCAL -> parseOllamaLineDelta(body)
    }
  }.getOrDefault("")

  private fun extractErrorMessage(body: String): String = runCatching {
    val root = JSONObject(body)
    when {
      root.has("error") && root.get("error") is JSONObject -> root.getJSONObject("error").optString("message", body)
      root.has("error") -> root.optString("error", body)
      root.has("message") -> root.optString("message", body)
      else -> body.take(240)
    }
  }.getOrElse { body.take(240) }

  /** Downscales & compresses a user-selected image via zero-permission Photo Picker for AI vision chats. */
  fun encodeImageUri(context: Context, uri: Uri, maxDim: Int = 1024): Result<ChatImageAttachment> = runCatching {
    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
      GltfLoader.readStreamBounded(stream, maxBytes = 20L * 1024L * 1024L)
    } ?: error("Unable to read image")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("Invalid or unsupported image format")
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
      inSampleSize = sample
    }) ?: error("Unable to decode image")
    try {
      val scale = (maxDim.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1)).coerceAtMost(1f)
      val resized = if (scale < 1f) {
        Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
      } else raw
      try {
        val baos = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        ChatImageAttachment(
          fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "image.jpg",
          mimeType = "image/jpeg",
          base64Data = b64,
        )
      } finally {
        if (resized !== raw) resized.recycle()
      }
    } finally {
      raw.recycle()
    }
  }
}

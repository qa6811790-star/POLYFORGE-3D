package com.example.engine.ai3d

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Base64
import com.example.BuildConfig
import com.example.engine.aiconnect.AiConnectVault
import com.example.engine.assets.AssetLibraryEngine
import com.example.engine.gltf.GltfImportResult
import com.example.engine.gltf.GltfLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException

enum class Ai3DMode(val label: String) {
  TEXT_TO_3D("Text to 3D"),
  IMAGE_TO_3D("Image to 3D"),
}

enum class Ai3DFormat(val ext: String, val label: String) {
  GLB("glb", "GLB"),
  GLTF("gltf", "GLTF"),
}

enum class Ai3DStyle(val apiValue: String, val label: String) {
  REALISTIC("realistic", "Realistic"),
  SCULPT("sculpture", "Sculpt"),
  PBR("pbr", "PBR"),
  CARTOON("cartoon", "Stylized"),
}

enum class Ai3DProvider(val label: String) {
  CUSTOM_PROXY("Secure Proxy Backend"),
  MESHY_V2("Meshy Cloud API"),
}

enum class Ai3DConfigState(val label: String) {
  NOT_CONFIGURED("Not Configured"),
  INVALID_URL("Invalid Endpoint URL"),
  CONFIGURED_UNTESTED("Configured • Untested"),
  CONNECTED("Connected"),
  AUTH_FAILED("Authentication Failed"),
  OFFLINE("No Internet"),
  CONNECTION_FAILED("Connection Failed"),
}

data class Ai3DServiceConfig(
  val preferredProvider: Ai3DProvider = Ai3DProvider.CUSTOM_PROXY,
  val backendProxyUrl: String = "",
  val hasStoredProxyToken: Boolean = false,
  val hasStoredMeshyKey: Boolean = false,
  val hasBuildConfigMeshyKey: Boolean = false,
  val maskedProxyToken: String = "",
  val maskedMeshyKey: String = "",
  val configState: Ai3DConfigState = Ai3DConfigState.NOT_CONFIGURED,
  val statusMessage: String = "No cloud 3D service configured yet. Open Service Settings to enter an HTTPS proxy URL or API key.",
) {
  val hasAnyProviderConfigured: Boolean
    get() = configState != Ai3DConfigState.NOT_CONFIGURED && configState != Ai3DConfigState.INVALID_URL
}

enum class Ai3DJobState {
  IDLE,
  SUBMITTING,
  QUEUED,
  IN_PROGRESS,
  DOWNLOADING,
  SUCCEEDED,
  FAILED,
  CANCELLED,
}

data class Ai3DGenerationRequest(
  val mode: Ai3DMode = Ai3DMode.TEXT_TO_3D,
  val prompt: String = "",
  val imageUri: Uri? = null,
  val format: Ai3DFormat = Ai3DFormat.GLB,
  val style: Ai3DStyle = Ai3DStyle.REALISTIC,
  val targetPolycount: Int = 15000,
  val topologyQuad: Boolean = false,
  val backendProxyUrl: String = "",
)

data class Ai3DGeneratedAsset(
  val jobId: String,
  val prompt: String,
  val format: Ai3DFormat,
  val modelBytes: ByteArray,
  val fileName: String,
  val importResult: GltfImportResult.Success,
  val previewThumbnail: Bitmap?,
)

data class Ai3DJobStatus(
  val state: Ai3DJobState = Ai3DJobState.IDLE,
  val jobId: String? = null,
  val progressPercent: Int = 0,
  val message: String = "",
  val error: String? = null,
)

/**
 * Real cloud AI 3D generation client.
 * - Never generates fake 3D models or placeholder previews.
 * - Stores user-entered API keys & proxy tokens encrypted with hardware-backed Android Keystore
 *   AES-256-GCM via AiConnectVault (never plaintext on disk, never logged).
 * - Also honors BuildConfig.AI_3D_BACKEND_URL / BuildConfig.MESHY_API_KEY when set via Secrets.
 * - Clearly distinguishes NOT_CONFIGURED, INVALID_URL, OFFLINE, AUTH_FAILED, and CONNECTION_FAILED.
 */
object Ai3DGeneratorEngine {
  private const val MAX_MODEL_BYTES = 50 * 1024 * 1024L
  private const val MESHY_BASE = "https://api.meshy.ai/openapi"
  private const val CONFIG_FILE = "ai3d_service_config.json"
  private const val VAULT_PROXY_TOKEN_ID = "__ai3d_proxy_token__"
  private const val VAULT_MESHY_KEY_ID = "__ai3d_meshy_key__"
  private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

  private val client = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(40, TimeUnit.SECONDS)
    .build()

  private fun configFile(context: Context): File = File(context.filesDir, CONFIG_FILE)

  fun configuredBackendUrl(overrideUrl: String): String {
    val trimmed = overrideUrl.trim().trimEnd('/')
    if (trimmed.isNotEmpty()) return trimmed
    val fromEnv = runCatching { BuildConfig.AI_3D_BACKEND_URL.trim().trimEnd('/') }.getOrDefault("")
    return if (fromEnv.startsWith("YOUR_") || fromEnv.startsWith("MY_") || fromEnv.isBlank()) "" else fromEnv
  }

  fun hasConfiguredMeshyKey(): Boolean {
    val key = runCatching { BuildConfig.MESHY_API_KEY.trim() }.getOrDefault("")
    return key.isNotBlank() && !key.startsWith("MY_") && !key.contains("YOUR_")
  }

  /** Backwards-compatible static check (BuildConfig + optional proxy URL). */
  fun activeProvider(overrideProxyUrl: String): Ai3DProvider? {
    val proxy = configuredBackendUrl(overrideProxyUrl)
    if (proxy.isNotEmpty() && validateHttpsUrl(proxy) == null) return Ai3DProvider.CUSTOM_PROXY
    if (hasConfiguredMeshyKey()) return Ai3DProvider.MESHY_V2
    return null
  }

  /** Loads persisted non-secret config + encrypted vault presence flags (never returns raw secrets to UI). */
  fun loadConfig(context: Context): Ai3DServiceConfig {
    val meta = runCatching {
      val f = configFile(context)
      if (f.exists()) JSONObject(f.readText(Charsets.UTF_8)) else null
    }.getOrNull()

    val preferred = runCatching {
      Ai3DProvider.valueOf(meta?.optString("preferredProvider").orEmpty())
    }.getOrDefault(Ai3DProvider.CUSTOM_PROXY)
    val savedUrl = meta?.optString("backendProxyUrl").orEmpty().trim().trimEnd('/')
    val effectiveUrl = configuredBackendUrl(savedUrl)

    val proxyToken = AiConnectVault.getApiKey(context, VAULT_PROXY_TOKEN_ID)
    val meshyKey = AiConnectVault.getApiKey(context, VAULT_MESHY_KEY_ID)
    val buildMeshy = hasConfiguredMeshyKey()

    return evaluateConfig(
      preferredProvider = preferred,
      backendProxyUrl = effectiveUrl,
      hasStoredProxyToken = proxyToken.isNotBlank(),
      hasStoredMeshyKey = meshyKey.isNotBlank(),
      hasBuildConfigMeshyKey = buildMeshy,
      maskedProxyToken = AiConnectVault.maskApiKey(proxyToken),
      maskedMeshyKey = AiConnectVault.maskApiKey(meshyKey),
    )
  }

  /** Persists non-secret config to JSON and sensitive credentials strictly to Android Keystore vault. */
  fun saveConfig(
    context: Context,
    preferredProvider: Ai3DProvider,
    proxyUrl: String,
    newProxyToken: String?,
    newMeshyKey: String?,
  ): Ai3DServiceConfig {
    val cleanUrl = proxyUrl.trim().trimEnd('/')
    val meta = JSONObject().apply {
      put("preferredProvider", preferredProvider.name)
      put("backendProxyUrl", cleanUrl)
    }
    runCatching {
      val target = configFile(context)
      val tmp = File(context.filesDir, "$CONFIG_FILE.tmp")
      tmp.writeText(meta.toString(), Charsets.UTF_8)
      if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
      }
    }
    if (!newProxyToken.isNullOrBlank()) {
      AiConnectVault.storeCredentials(context, VAULT_PROXY_TOKEN_ID, newProxyToken.trim(), emptyMap())
    }
    if (!newMeshyKey.isNullOrBlank()) {
      AiConnectVault.storeCredentials(context, VAULT_MESHY_KEY_ID, newMeshyKey.trim(), emptyMap())
    }
    return loadConfig(context)
  }

  fun clearConfig(context: Context): Ai3DServiceConfig {
    runCatching { configFile(context).delete() }
    AiConnectVault.deleteCredentials(context, VAULT_PROXY_TOKEN_ID)
    AiConnectVault.deleteCredentials(context, VAULT_MESHY_KEY_ID)
    return loadConfig(context)
  }

  /** Evaluates configuration completeness without hitting the network. */
  fun evaluateConfig(
    preferredProvider: Ai3DProvider,
    backendProxyUrl: String,
    hasStoredProxyToken: Boolean,
    hasStoredMeshyKey: Boolean,
    hasBuildConfigMeshyKey: Boolean,
    maskedProxyToken: String = "",
    maskedMeshyKey: String = "",
  ): Ai3DServiceConfig {
    val cleanUrl = backendProxyUrl.trim().trimEnd('/')
    val urlError = if (cleanUrl.isNotEmpty()) validateHttpsUrl(cleanUrl) else null
    val hasMeshy = hasStoredMeshyKey || hasBuildConfigMeshyKey

    val (state, msg) = when {
      preferredProvider == Ai3DProvider.CUSTOM_PROXY && cleanUrl.isNotEmpty() && urlError != null ->
        Ai3DConfigState.INVALID_URL to "Proxy URL rejected: $urlError"
      preferredProvider == Ai3DProvider.CUSTOM_PROXY && cleanUrl.isNotEmpty() ->
        Ai3DConfigState.CONFIGURED_UNTESTED to "HTTPS proxy URL saved. Tap Test Connection to verify reachability."
      preferredProvider == Ai3DProvider.MESHY_V2 && hasMeshy ->
        Ai3DConfigState.CONFIGURED_UNTESTED to "Meshy API key configured securely. Tap Test Connection to verify."
      cleanUrl.isNotEmpty() && urlError != null ->
        Ai3DConfigState.INVALID_URL to "Proxy URL rejected: $urlError"
      cleanUrl.isNotEmpty() ->
        Ai3DConfigState.CONFIGURED_UNTESTED to "HTTPS proxy URL saved. Tap Test Connection to verify reachability."
      hasMeshy ->
        Ai3DConfigState.CONFIGURED_UNTESTED to "Meshy API key configured securely. Tap Test Connection to verify."
      else ->
        Ai3DConfigState.NOT_CONFIGURED to "No cloud 3D service configured yet. Enter a secure HTTPS backend proxy URL (recommended) or a Meshy API key below."
    }

    return Ai3DServiceConfig(
      preferredProvider = preferredProvider,
      backendProxyUrl = cleanUrl,
      hasStoredProxyToken = hasStoredProxyToken,
      hasStoredMeshyKey = hasStoredMeshyKey,
      hasBuildConfigMeshyKey = hasBuildConfigMeshyKey,
      maskedProxyToken = maskedProxyToken,
      maskedMeshyKey = maskedMeshyKey,
      configState = state,
      statusMessage = msg,
    )
  }

  private fun resolveMeshyKey(context: Context): String {
    val vaultKey = AiConnectVault.getApiKey(context, VAULT_MESHY_KEY_ID).trim()
    if (vaultKey.isNotEmpty()) return vaultKey
    return if (hasConfiguredMeshyKey()) BuildConfig.MESHY_API_KEY.trim() else ""
  }

  private fun resolveProxyToken(context: Context): String =
    AiConnectVault.getApiKey(context, VAULT_PROXY_TOKEN_ID).trim()

  private fun resolveEffectiveProvider(context: Context, overrideProxyUrl: String): Triple<Ai3DProvider, String, String>? {
    val saved = loadConfig(context)
    val proxy = configuredBackendUrl(overrideProxyUrl.ifBlank { saved.backendProxyUrl })
    val proxyValid = proxy.isNotEmpty() && validateHttpsUrl(proxy) == null
    val meshyKey = resolveMeshyKey(context)
    val proxyToken = resolveProxyToken(context)

    return when {
      saved.preferredProvider == Ai3DProvider.CUSTOM_PROXY && proxyValid ->
        Triple(Ai3DProvider.CUSTOM_PROXY, proxy, proxyToken)
      saved.preferredProvider == Ai3DProvider.MESHY_V2 && meshyKey.isNotEmpty() ->
        Triple(Ai3DProvider.MESHY_V2, "", meshyKey)
      proxyValid ->
        Triple(Ai3DProvider.CUSTOM_PROXY, proxy, proxyToken)
      meshyKey.isNotEmpty() ->
        Triple(Ai3DProvider.MESHY_V2, "", meshyKey)
      else -> null
    }
  }

  /**
   * Performs a real HTTPS connectivity & auth probe against the configured provider.
   * Never reports Connected unless the remote server actually responds successfully.
   */
  suspend fun testConnection(context: Context, config: Ai3DServiceConfig): Pair<Ai3DConfigState, String> = withContext(Dispatchers.IO) {
    if (config.configState == Ai3DConfigState.NOT_CONFIGURED) {
      return@withContext Ai3DConfigState.NOT_CONFIGURED to "No cloud 3D service configured. Enter an HTTPS proxy URL or Meshy API key first."
    }
    if (config.configState == Ai3DConfigState.INVALID_URL) {
      return@withContext Ai3DConfigState.INVALID_URL to config.statusMessage
    }
    if (!isNetworkAvailable(context)) {
      return@withContext Ai3DConfigState.OFFLINE to "No active internet connection. Connect to Wi-Fi or mobile data and try again."
    }

    val resolved = resolveEffectiveProvider(context, config.backendProxyUrl)
      ?: return@withContext Ai3DConfigState.NOT_CONFIGURED to "No valid cloud 3D provider credentials are saved."

    val (provider, proxyBase, secret) = resolved
    val secretsToRedact = listOfNotNull(secret.takeIf { it.isNotBlank() })

    return@withContext try {
      val reqBuilder = if (provider == Ai3DProvider.CUSTOM_PROXY) {
        val urlErr = validateHttpsUrl(proxyBase)
        if (urlErr != null) return@withContext Ai3DConfigState.INVALID_URL to "Proxy URL rejected: $urlErr"
        Request.Builder().url("$proxyBase/health").get().also {
          if (secret.isNotBlank()) it.addHeader("Authorization", "Bearer $secret")
        }
      } else {
        Request.Builder()
          .url("$MESHY_BASE/v2/text-to-3d?page_size=1")
          .addHeader("Authorization", "Bearer $secret")
          .get()
      }

      client.newCall(reqBuilder.build()).execute().use { resp ->
        when (resp.code) {
          in 200..299 -> Ai3DConfigState.CONNECTED to "Connected to ${provider.label} (HTTP ${resp.code})."
          401, 403 -> Ai3DConfigState.AUTH_FAILED to "${provider.label} rejected credentials (HTTP ${resp.code}). Check your API key or auth token."
          404 -> Ai3DConfigState.CONNECTION_FAILED to "${provider.label} reached, but health endpoint returned HTTP 404. Verify your base proxy URL."
          else -> Ai3DConfigState.CONNECTION_FAILED to "${provider.label} returned HTTP ${resp.code}."
        }
      }
    } catch (e: UnknownHostException) {
      Ai3DConfigState.CONNECTION_FAILED to "Host could not be resolved. Verify the endpoint URL and DNS."
    } catch (e: SocketTimeoutException) {
      Ai3DConfigState.CONNECTION_FAILED to "Connection timed out waiting for ${provider.label}."
    } catch (e: SSLException) {
      Ai3DConfigState.CONNECTION_FAILED to "TLS/SSL verification failed: ${AiConnectVault.redactSecrets(e.message ?: "invalid certificate", secretsToRedact)}"
    } catch (t: Throwable) {
      val msg = AiConnectVault.redactSecrets(t.message ?: "network error", secretsToRedact)
      Ai3DConfigState.CONNECTION_FAILED to "Could not reach ${provider.label}: $msg"
    }
  }

  fun isNetworkAvailable(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
      caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
  }

  /**
   * Validates user-supplied or API-returned URLs: requires HTTPS and blocks loopback/private/link-local hosts.
   */
  fun validateHttpsUrl(rawUrl: String): String? {
    val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return "Invalid URL format."
    if (!uri.scheme.equals("https", ignoreCase = true)) return "Only HTTPS endpoints are allowed."
    val host = uri.host?.lowercase() ?: return "URL host is missing."
    if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host.endsWith(".local")) {
      return "Local or loopback URLs are blocked."
    }
    if (host.startsWith("169.254.") || host.startsWith("10.") || host.startsWith("192.168.")) {
      return "Private or link-local addresses are blocked."
    }
    val m172 = Regex("^172\\.(\\d+)\\.").find(host)
    if (m172 != null) {
      val second = m172.groupValues[1].toIntOrNull() ?: -1
      if (second in 16..31) return "Private network addresses are blocked."
    }
    val resolved = runCatching { InetAddress.getByName(host) }.getOrNull()
    if (resolved != null && (resolved.isLoopbackAddress || resolved.isSiteLocalAddress || resolved.isLinkLocalAddress || resolved.isAnyLocalAddress)) {
      return "Host resolves to a blocked private/local address."
    }
    return null
  }

  suspend fun generateModel(
    context: Context,
    request: Ai3DGenerationRequest,
    cancelled: AtomicBoolean,
    activeCall: AtomicReference<Call?>,
    onStatus: (Ai3DJobStatus) -> Unit,
  ): Result<Ai3DGeneratedAsset> = withContext(Dispatchers.IO) {
    val secretsToRedact = mutableListOf<String>()
    runCatching {
      if (request.mode == Ai3DMode.TEXT_TO_3D && request.prompt.trim().length < 3) {
        error("Enter a descriptive 3D prompt (at least 3 characters).")
      }
      if (request.mode == Ai3DMode.IMAGE_TO_3D && request.imageUri == null) {
        error("Select a reference image for Image-to-3D generation.")
      }
      if (!isNetworkAvailable(context)) {
        error("No active internet connection. Cloud 3D generation requires network access.")
      }

      val resolved = resolveEffectiveProvider(context, request.backendProxyUrl)
        ?: error("No cloud 3D service configured. Open Service Settings to enter an HTTPS proxy URL or Meshy API key.")
      val (provider, proxyBase, secret) = resolved
      if (secret.isNotBlank()) secretsToRedact.add(secret)

      val imageDataUri = if (request.mode == Ai3DMode.IMAGE_TO_3D && request.imageUri != null) {
        encodeImageToDataUri(context, request.imageUri) ?: error("Unable to read selected reference image.")
      } else null

      onStatus(Ai3DJobStatus(Ai3DJobState.SUBMITTING, progressPercent = 5, message = "Submitting job to ${provider.label}…"))

      val jobId: String = if (provider == Ai3DProvider.CUSTOM_PROXY) {
        validateHttpsUrl(proxyBase)?.let { error("Proxy URL rejected: $it") }
        submitProxyJob(proxyBase, secret, request, imageDataUri, activeCall)
      } else {
        submitMeshyJob(secret, request, imageDataUri, activeCall)
      }

      if (cancelled.get()) {
        cancelRemoteJob(provider, proxyBase, secret, jobId)
        throw CancellationException("Generation cancelled")
      }

      onStatus(Ai3DJobStatus(Ai3DJobState.QUEUED, jobId = jobId, progressPercent = 12, message = "Job queued ($jobId)…"))

      var modelUrl: String? = null
      var pollAttempts = 0
      while (pollAttempts++ < 180) {
        if (cancelled.get()) {
          cancelRemoteJob(provider, proxyBase, secret, jobId)
          throw CancellationException("Generation cancelled")
        }
        delay(2500L)
        if (cancelled.get()) {
          cancelRemoteJob(provider, proxyBase, secret, jobId)
          throw CancellationException("Generation cancelled")
        }

        val poll = if (provider == Ai3DProvider.CUSTOM_PROXY) {
          pollProxyJob(proxyBase, secret, jobId, activeCall)
        } else {
          pollMeshyJob(secret, request.mode, jobId, request.format, activeCall)
        }

        when (poll.state) {
          Ai3DJobState.SUCCEEDED -> {
            modelUrl = poll.modelUrl
            break
          }
          Ai3DJobState.FAILED -> error(poll.error ?: "Remote 3D generation job failed.")
          Ai3DJobState.CANCELLED -> throw CancellationException("Remote job was cancelled.")
          else -> onStatus(
            Ai3DJobStatus(
              state = poll.state,
              jobId = jobId,
              progressPercent = poll.progress.coerceIn(10, 92),
              message = "Generating 3D mesh (${poll.progress}%)…",
            )
          )
        }
      }

      val finalUrl = modelUrl ?: error("Generation timed out before returning a 3D model URL.")
      validateHttpsUrl(finalUrl)?.let { error("Model download URL rejected: $it") }

      onStatus(Ai3DJobStatus(Ai3DJobState.DOWNLOADING, jobId = jobId, progressPercent = 94, message = "Downloading ${request.format.label} model…"))
      val bytes = downloadModelBytes(finalUrl, activeCall)
      if (cancelled.get()) throw CancellationException("Generation cancelled")

      val ext = when {
        finalUrl.lowercase().contains(".gltf") -> Ai3DFormat.GLTF
        else -> request.format
      }
      val safePrompt = request.prompt.ifBlank { "ai_model" }
        .replace(Regex("[^a-zA-Z0-9_-]"), "_")
        .take(24)
        .trim('_')
        .ifBlank { "ai_model" }
      val fileName = "${safePrompt}_${jobId.take(6)}.${ext.ext}"

      val parsed = GltfLoader.loadFromBytes(bytes, fileName)
      if (parsed is GltfImportResult.Error) {
        error("Downloaded file could not be parsed as valid GLB/GLTF: ${parsed.message}")
      }
      val ok = parsed as GltfImportResult.Success
      val firstPrim = ok.objects.firstNotNullOfOrNull { it.primitives.firstOrNull() }
      val mat = ok.materials.values.firstOrNull()
      val rgb = mat?.baseColor ?: floatArrayOf(0f, 0.83f, 0.9f, 1f)
      val colorHex = Color.rgb((rgb[0] * 255).toInt().coerceIn(0, 255), (rgb[1] * 255).toInt().coerceIn(0, 255), (rgb[2] * 255).toInt().coerceIn(0, 255))
      val thumb = firstPrim?.let { AssetLibraryEngine.renderMeshThumbnail(listOf(it), colorHex, 256) }

      onStatus(Ai3DJobStatus(Ai3DJobState.SUCCEEDED, jobId = jobId, progressPercent = 100, message = "Generated ${ok.triangleCount} triangles"))

      Ai3DGeneratedAsset(
        jobId = jobId,
        prompt = request.prompt.ifBlank { "Image-to-3D" },
        format = ext,
        modelBytes = bytes,
        fileName = fileName,
        importResult = ok,
        previewThumbnail = thumb,
      )
    }.recoverCatching { err ->
      if (err is CancellationException) throw err
      val safeMsg = AiConnectVault.redactSecrets(err.message ?: "Generation failed", secretsToRedact)
      throw IllegalStateException(safeMsg, err)
    }
  }

  private data class PollResult(val state: Ai3DJobState, val progress: Int, val modelUrl: String?, val error: String?)

  private fun submitProxyJob(
    baseUrl: String,
    proxyToken: String,
    req: Ai3DGenerationRequest,
    imageDataUri: String?,
    activeCall: AtomicReference<Call?>,
  ): String {
    val bodyJson = JSONObject().apply {
      put("mode", req.mode.name)
      put("prompt", req.prompt.trim())
      if (imageDataUri != null) put("imageBase64", imageDataUri)
      put("format", req.format.ext)
      put("style", req.style.apiValue)
      put("targetPolycount", req.targetPolycount)
      put("topology", if (req.topologyQuad) "quad" else "triangle")
    }
    val httpReq = Request.Builder()
      .url("$baseUrl/generate")
      .apply { if (proxyToken.isNotBlank()) addHeader("Authorization", "Bearer $proxyToken") }
      .post(bodyJson.toString().toRequestBody(JSON_MEDIA))
      .build()
    val call = client.newCall(httpReq)
    activeCall.set(call)
    call.execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        if (resp.code == 401 || resp.code == 403) error("Proxy rejected authentication (HTTP ${resp.code}). Check your auth token.")
        error("Backend returned HTTP ${resp.code}: ${text.take(180)}")
      }
      val json = JSONObject(text)
      return json.optString("jobId").ifBlank { json.optString("id") }.ifBlank { error("Backend did not return a jobId.") }
    }
  }

  private fun pollProxyJob(baseUrl: String, proxyToken: String, jobId: String, activeCall: AtomicReference<Call?>): PollResult {
    val httpReq = Request.Builder()
      .url("$baseUrl/jobs/${Uri.encode(jobId)}")
      .apply { if (proxyToken.isNotBlank()) addHeader("Authorization", "Bearer $proxyToken") }
      .get()
      .build()
    val call = client.newCall(httpReq)
    activeCall.set(call)
    call.execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) return PollResult(Ai3DJobState.FAILED, 0, null, "Status check failed (HTTP ${resp.code})")
      val json = JSONObject(text)
      val status = json.optString("status").uppercase()
      val state = when (status) {
        "PENDING", "QUEUED" -> Ai3DJobState.QUEUED
        "IN_PROGRESS", "PROCESSING", "RUNNING" -> Ai3DJobState.IN_PROGRESS
        "SUCCEEDED", "COMPLETED", "DONE" -> Ai3DJobState.SUCCEEDED
        "CANCELLED", "CANCELED" -> Ai3DJobState.CANCELLED
        else -> if (status.isBlank()) Ai3DJobState.IN_PROGRESS else Ai3DJobState.FAILED
      }
      return PollResult(
        state = state,
        progress = json.optInt("progress", 25),
        modelUrl = json.optString("modelUrl").takeIf { it.isNotBlank() },
        error = json.optString("error").takeIf { it.isNotBlank() },
      )
    }
  }

  private fun submitMeshyJob(
    apiKey: String,
    req: Ai3DGenerationRequest,
    imageDataUri: String?,
    activeCall: AtomicReference<Call?>,
  ): String {
    val endpoint = if (req.mode == Ai3DMode.TEXT_TO_3D) {
      "$MESHY_BASE/v2/text-to-3d"
    } else {
      "$MESHY_BASE/v1/image-to-3d"
    }
    val payload = JSONObject().apply {
      if (req.mode == Ai3DMode.TEXT_TO_3D) {
        put("mode", "preview")
        put("prompt", req.prompt.trim())
        put("art_style", req.style.apiValue)
      } else {
        put("image_url", imageDataUri ?: "")
        put("enable_pbr", true)
      }
      put("topology", if (req.topologyQuad) "quad" else "triangle")
      put("target_polycount", req.targetPolycount.coerceIn(1000, 100000))
    }
    val httpReq = Request.Builder()
      .url(endpoint)
      .addHeader("Authorization", "Bearer $apiKey")
      .post(payload.toString().toRequestBody(JSON_MEDIA))
      .build()
    val call = client.newCall(httpReq)
    activeCall.set(call)
    call.execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        if (resp.code == 401 || resp.code == 403) error("Meshy API rejected your API key (HTTP ${resp.code}).")
        error("Meshy API returned HTTP ${resp.code}: ${text.take(180)}")
      }
      val json = JSONObject(text)
      return json.optString("result").ifBlank { error("Meshy API did not return a task ID.") }
    }
  }

  private fun pollMeshyJob(
    apiKey: String,
    mode: Ai3DMode,
    jobId: String,
    desiredFormat: Ai3DFormat,
    activeCall: AtomicReference<Call?>,
  ): PollResult {
    val endpoint = if (mode == Ai3DMode.TEXT_TO_3D) {
      "$MESHY_BASE/v2/text-to-3d/${Uri.encode(jobId)}"
    } else {
      "$MESHY_BASE/v1/image-to-3d/${Uri.encode(jobId)}"
    }
    val httpReq = Request.Builder()
      .url(endpoint)
      .addHeader("Authorization", "Bearer $apiKey")
      .get()
      .build()
    val call = client.newCall(httpReq)
    activeCall.set(call)
    call.execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) return PollResult(Ai3DJobState.FAILED, 0, null, "Meshy polling failed (HTTP ${resp.code})")
      val json = JSONObject(text)
      val status = json.optString("status").uppercase()
      val state = when (status) {
        "PENDING" -> Ai3DJobState.QUEUED
        "IN_PROGRESS" -> Ai3DJobState.IN_PROGRESS
        "SUCCEEDED" -> Ai3DJobState.SUCCEEDED
        "EXPIRED", "FAILED" -> Ai3DJobState.FAILED
        else -> Ai3DJobState.IN_PROGRESS
      }
      val urls = json.optJSONObject("model_urls")
      val modelUrl = when (desiredFormat) {
        Ai3DFormat.GLB -> urls?.optString("glb")?.takeIf { it.isNotBlank() }
        Ai3DFormat.GLTF -> urls?.optString("gltf")?.takeIf { it.isNotBlank() } ?: urls?.optString("glb")?.takeIf { it.isNotBlank() }
      }
      val errMsg = json.optJSONObject("task_error")?.optString("message")?.takeIf { it.isNotBlank() }
      return PollResult(state, json.optInt("progress", 25), modelUrl, errMsg)
    }
  }

  private fun cancelRemoteJob(provider: Ai3DProvider, proxyBase: String, proxyToken: String, jobId: String) {
    if (provider != Ai3DProvider.CUSTOM_PROXY || proxyBase.isBlank()) return
    runCatching {
      val req = Request.Builder()
        .url("$proxyBase/jobs/${Uri.encode(jobId)}")
        .apply { if (proxyToken.isNotBlank()) addHeader("Authorization", "Bearer $proxyToken") }
        .delete()
        .build()
      client.newCall(req).execute().close()
    }
  }

  private fun downloadModelBytes(url: String, activeCall: AtomicReference<Call?>): ByteArray {
    val req = Request.Builder().url(url).get().build()
    val call = client.newCall(req)
    activeCall.set(call)
    call.execute().use { resp ->
      if (!resp.isSuccessful) error("Model download failed (HTTP ${resp.code})")
      val body = resp.body ?: error("Empty model response body.")
      val declared = body.contentLength()
      if (declared > MAX_MODEL_BYTES) error("Model file exceeds 50 MB mobile limit.")
      val out = ByteArrayOutputStream()
      val buf = ByteArray(16 * 1024)
      var total = 0L
      body.byteStream().use { ins ->
        while (true) {
          val n = ins.read(buf)
          if (n <= 0) break
          total += n
          if (total > MAX_MODEL_BYTES) error("Model stream exceeded 50 MB mobile limit.")
          out.write(buf, 0, n)
        }
      }
      return out.toByteArray()
    }
  }

  private fun encodeImageToDataUri(context: Context, uri: Uri): String? = runCatching {
    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
      GltfLoader.readStreamBounded(stream, maxBytes = 20L * 1024L * 1024L)
    } ?: return@runCatching null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    val maxDim = 1024
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
      inSampleSize = sample
    }) ?: return@runCatching null
    try {
      val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height).coerceAtLeast(1))
      val resized = if (scale < 1f) {
        Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
      } else bmp
      try {
        val baos = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 88, baos)
        "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
      } finally {
        if (resized !== bmp) resized.recycle()
      }
    } finally {
      bmp.recycle()
    }
  }.getOrNull()
}

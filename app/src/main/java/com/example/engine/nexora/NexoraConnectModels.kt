package com.example.engine.nexora

import org.json.JSONArray
import org.json.JSONObject

/**
 * Official constants and data models for POLYFORGE 3D NEXORA @CONNECT.
 *
 * IMPORTANT: [OFFICIAL_CONNECTION_CODE] is a PUBLIC ecosystem identifier used for
 * discovery and human-readable routing (for example, `@AQZ2AQR5R-POLYFORGE` in
 * CHAT LUFASH). It is NEVER used as an authentication secret.
 */
object NexoraConnectConstants {
  const val OFFICIAL_APP_NAME = "POLYFORGE 3D"
  const val COMPANY_NAME = "NEXORA Labs"
  const val OFFICIAL_CONNECTION_CODE = "AQZ2AQR5R-POLYFORGE"
  const val PROTOCOL_VERSION = "1.0.0"
  const val SERVICE_ACTION = "com.nexora.connect.action.BIND_POLYFORGE"
  const val SERVICE_CLASS_NAME = "com.example.engine.nexora.NexoraConnectService"
  const val PAIRING_URI_SCHEME = "nexora"
  const val PAIRING_URI_HOST = "pair"

  const val MAX_COMMAND_BYTES = 256 * 1024 // 256 KB strict IPC limit
  const val MAX_STRING_ARG_LEN = 256
  const val MAX_LOG_ENTRIES = 120
  const val PAIRING_TOKEN_TTL_MS = 5L * 60L * 1000L // 5 minutes
  const val CHALLENGE_TTL_MS = 2L * 60L * 1000L // 2 minutes
  const val SESSION_TTL_MS = 60L * 60L * 1000L // 1 hour
  const val MAX_REQUESTS_PER_MINUTE = 180
}

/**
 * Real lifecycle connection states for NEXORA @CONNECT.
 * [CONNECTED] is only entered after package + certificate verification and
 * challenge-response handshake succeed.
 */
enum class NexoraConnectionState(val label: String) {
  NOT_CONNECTED("Not Connected"),
  DISCOVERING("Discovering"),
  PAIRING_REQUIRED("Pairing Required"),
  VERIFICATION_IN_PROGRESS("Verification in Progress"),
  CONNECTED("Connected"),
  PERMISSION_DENIED("Permission Denied"),
  CONNECTION_LOST("Connection Lost"),
  ERROR("Error"),
}

/**
 * Least-privilege permission scopes assignable per connected application.
 */
enum class NexoraPermissionScope(
  val id: String,
  val label: String,
  val description: String,
) {
  READ_ONLY(
    id = "read_only",
    label = "Read-only",
    description = "Discover scene objects, tool schemas, and render status.",
  ),
  SCENE_EDIT(
    id = "scene_edit",
    label = "Scene editing",
    description = "Create, select, duplicate, and (with approval) delete scenes or objects.",
  ),
  MODELING(
    id = "modeling",
    label = "Modeling",
    description = "Add primitives, transform objects, edit meshes, and apply modifiers.",
  ),
  MATERIAL_LIGHTING(
    id = "material_lighting",
    label = "Material & lighting",
    description = "Create, edit, assign materials, and manage scene lights.",
  ),
  ANIMATION(
    id = "animation",
    label = "Animation",
    description = "Manage cameras, keyframes, timeline duration, and playback.",
  ),
  RENDER_EXPORT(
    id = "render_export",
    label = "Rendering & exporting",
    description = "Configure renders, trigger still renders, and export supported formats.",
  ),
  FULL_ACCESS(
    id = "full_access",
    label = "Full authorized access",
    description = "Grants all non-destructive tool scopes; destructive actions still require confirmation.",
  );

  companion object {
    fun fromId(id: String): NexoraPermissionScope? = entries.firstOrNull { it.id == id }

    fun defaultPairingScopes(): Set<NexoraPermissionScope> = setOf(
      READ_ONLY,
      SCENE_EDIT,
      MODELING,
      MATERIAL_LIGHTING,
      ANIMATION,
    )
  }
}

enum class NexoraToolCategory(val code: String, val label: String) {
  SCENE("A", "Scene Management"),
  MODELING("B", "Modeling"),
  MATERIALS("C", "Materials"),
  LIGHTING("D", "Lighting"),
  CAMERA("E", "Camera"),
  ANIMATION("F", "Animation"),
  RENDER("G", "Rendering & Export"),
}

data class NexoraToolSpec(
  val name: String,
  val category: NexoraToolCategory,
  val title: String,
  val description: String,
  val requiredScope: NexoraPermissionScope,
  val destructive: Boolean = false,
  val supported: Boolean = true,
  val unsupportedReason: String? = null,
  val argumentsSchema: Map<String, String> = emptyMap(),
) {
  fun toJson(): JSONObject = JSONObject().apply {
    put("name", name)
    put("category", category.code)
    put("categoryLabel", category.label)
    put("title", title)
    put("description", description)
    put("requiredScope", requiredScope.id)
    put("destructive", destructive)
    put("supported", supported)
    if (unsupportedReason != null) put("unsupportedReason", unsupportedReason)
    val schema = JSONObject()
    argumentsSchema.forEach { (k, v) -> schema.put(k, v) }
    put("argumentsSchema", schema)
  }
}

data class NexoraPairingToken(
  val token: String,
  val secretKeyHex: String,
  val issuedAtMs: Long,
  val expiresAtMs: Long,
  val packageName: String,
  val qrPayloadUri: String,
) {
  fun isExpired(nowMs: Long): Boolean = nowMs >= expiresAtMs
  fun remainingSeconds(nowMs: Long): Long = ((expiresAtMs - nowMs).coerceAtLeast(0L) + 999L) / 1000L
}

data class NexoraChallenge(
  val challengeId: String,
  val nonceHex: String,
  val clientPackage: String,
  val clientAppName: String,
  val clientCertSha256: String,
  val issuedAtMs: Long,
  val expiresAtMs: Long,
  val proofKeyHex: String,
) {
  fun isExpired(nowMs: Long): Boolean = nowMs >= expiresAtMs
}

data class NexoraConnectedApp(
  val packageName: String,
  val appName: String,
  val signingCertSha256: String,
  val grantedScopes: Set<NexoraPermissionScope>,
  val approvedAtMs: Long,
  val lastSeenAtMs: Long,
  val isOnline: Boolean = false,
  val activeSessionId: String? = null,
) {
  fun hasScope(required: NexoraPermissionScope): Boolean =
    grantedScopes.contains(NexoraPermissionScope.FULL_ACCESS) || grantedScopes.contains(required)

  fun shortCertFingerprint(): String =
    if (signingCertSha256.length >= 12) {
      "${signingCertSha256.take(6).uppercase()}…${signingCertSha256.takeLast(6).uppercase()}"
    } else signingCertSha256.uppercase()

  fun toPersistJson(): JSONObject = JSONObject().apply {
    put("packageName", packageName)
    put("appName", appName)
    put("signingCertSha256", signingCertSha256)
    put("approvedAtMs", approvedAtMs)
    put("lastSeenAtMs", lastSeenAtMs)
    put("grantedScopes", JSONArray(grantedScopes.map { it.id }))
  }

  companion object {
    fun fromPersistJson(obj: JSONObject): NexoraConnectedApp? {
      val pkg = obj.optString("packageName").trim()
      val cert = obj.optString("signingCertSha256").trim()
      if (pkg.isEmpty() || cert.isEmpty()) return null
      val scopeArr = obj.optJSONArray("grantedScopes") ?: JSONArray()
      val scopes = buildSet {
        for (i in 0 until scopeArr.length()) {
          NexoraPermissionScope.fromId(scopeArr.optString(i))?.let { add(it) }
        }
      }
      return NexoraConnectedApp(
        packageName = pkg,
        appName = obj.optString("appName", pkg),
        signingCertSha256 = cert,
        grantedScopes = scopes.ifEmpty { setOf(NexoraPermissionScope.READ_ONLY) },
        approvedAtMs = obj.optLong("approvedAtMs", 0L),
        lastSeenAtMs = obj.optLong("lastSeenAtMs", 0L),
        isOnline = false,
        activeSessionId = null,
      )
    }
  }
}

data class NexoraSession(
  val sessionId: String,
  val clientPackage: String,
  val clientCertSha256: String,
  val createdAtMs: Long,
  val expiresAtMs: Long,
  val lastActivityAtMs: Long,
  val requestTimestampsMs: ArrayDeque<Long> = ArrayDeque(),
) {
  fun isExpired(nowMs: Long): Boolean = nowMs >= expiresAtMs
}

data class NexoraPendingAction(
  val actionId: String,
  val sessionId: String,
  val clientPackage: String,
  val clientAppName: String,
  val toolName: String,
  val reason: String,
  val requestJson: String,
  val createdAtMs: Long,
)

enum class NexoraLogLevel { INFO, WARN, ERROR, SECURITY }

data class NexoraLogEntry(
  val id: String,
  val timestampMs: Long,
  val level: NexoraLogLevel,
  val event: String,
  val detail: String,
)

object NexoraErrorCodes {
  const val INVALID_JSON = "INVALID_JSON"
  const val PAYLOAD_TOO_LARGE = "PAYLOAD_TOO_LARGE"
  const val UNSUPPORTED_PROTOCOL = "UNSUPPORTED_PROTOCOL"
  const val UNAUTHORIZED = "UNAUTHORIZED"
  const val SESSION_EXPIRED = "SESSION_EXPIRED"
  const val PERMISSION_DENIED = "PERMISSION_DENIED"
  const val CONFIRMATION_REQUIRED = "CONFIRMATION_REQUIRED"
  const val RATE_LIMITED = "RATE_LIMITED"
  const val NOT_SUPPORTED = "NOT_SUPPORTED"
  const val INVALID_ARGUMENTS = "INVALID_ARGUMENTS"
  const val NOT_FOUND = "NOT_FOUND"
  const val ENGINE_UNAVAILABLE = "ENGINE_UNAVAILABLE"
  const val CONCURRENT_MODIFICATION = "CONCURRENT_MODIFICATION"
  const val INTERNAL_ERROR = "INTERNAL_ERROR"
}

data class NexoraCommandRequest(
  val protocolVersion: String,
  val requestId: String,
  val toolName: String,
  val arguments: JSONObject,
  val permissionContext: JSONObject?,
  val sessionId: String,
  val confirmedActionId: String? = null,
)

data class NexoraToolExecutionOutcome(
  val success: Boolean,
  val resultJson: JSONObject = JSONObject(),
  val errorCode: String? = null,
  val errorDescription: String? = null,
  val updatedSceneSummary: JSONObject? = null,
  val requiresConfirmationReason: String? = null,
)

data class NexoraCommandResponse(
  val protocolVersion: String = NexoraConnectConstants.PROTOCOL_VERSION,
  val requestId: String,
  val status: String, // "OK", "ERROR", "CONFIRMATION_REQUIRED"
  val result: JSONObject? = null,
  val errorCode: String? = null,
  val errorDescription: String? = null,
  val sceneInfo: JSONObject? = null,
) {
  fun toJsonString(): String = JSONObject().apply {
    put("protocolVersion", protocolVersion)
    put("requestId", requestId)
    put("status", status)
    if (result != null) put("result", result)
    if (errorCode != null) put("errorCode", errorCode)
    if (errorDescription != null) put("errorDescription", errorDescription)
    if (sceneInfo != null) put("sceneInfo", sceneInfo)
  }.toString()
}

data class NexoraUiSnapshot(
  val connectionState: NexoraConnectionState = NexoraConnectionState.NOT_CONNECTED,
  val statusMessage: String = "Ready for local AI app pairing.",
  val packageName: String = "",
  val appVersion: String = "",
  val pairingToken: NexoraPairingToken? = null,
  val connectedApps: List<NexoraConnectedApp> = emptyList(),
  val pendingActions: List<NexoraPendingAction> = emptyList(),
  val logs: List<NexoraLogEntry> = emptyList(),
  val totalCommandsExecuted: Int = 0,
  val activeSessionCount: Int = 0,
  val lastError: String? = null,
)

/**
 * Verified caller identity supplied by Android Binder or test doubles.
 */
data class NexoraCallerIdentity(
  val uid: Int,
  val packageNames: List<String>,
  val certSha256ByPackage: Map<String, List<String>>,
  val isTrustedSelfCall: Boolean = false,
)

/**
 * Bridge connecting the NEXORA @CONNECT IPC service to the live POLYFORGE 3D engine.
 * Implemented by StudioViewModel (or fake engine in isolated unit tests).
 */
interface NexoraEngineBridge {
  suspend fun getSceneSummary(): JSONObject
  suspend fun executeTool(
    toolName: String,
    args: JSONObject,
    confirmed: Boolean,
  ): NexoraToolExecutionOutcome
}

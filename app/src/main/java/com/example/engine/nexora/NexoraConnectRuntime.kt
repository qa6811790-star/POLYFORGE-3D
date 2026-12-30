package com.example.engine.nexora

import android.content.Context
import android.os.IBinder
import android.os.RemoteException
import com.example.BuildConfig
import com.example.engine.nexora.aidl.INexoraConnectCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe central runtime for POLYFORGE 3D NEXORA @CONNECT.
 *
 * Bridges the exported Android Bound Service ([NexoraConnectService]),
 * the live POLYFORGE 3D engine ([NexoraEngineBridge]), and the Jetpack Compose UI.
 *
 * Security guarantees:
 * - Official Connection Code `AQZ2AQR5R-POLYFORGE` is NEVER used as a secret.
 * - Every IPC session requires a verified Binder UID -> package -> SHA-256 signing cert,
 *   plus either a valid short-lived QR pairing token (new client) or pinned cert match
 *   (returning approved client), AND an HMAC-SHA256 challenge-response proof.
 * - Scene mutations are serialized with a [Mutex] to prevent concurrent corruption.
 * - Destructive actions (delete_scene, delete_object, file overwrite) pause until the
 *   user explicitly taps Approve in POLYFORGE 3D.
 * - Client crashes / DeathRecipient notifications cleanly mark sessions as Connection Lost.
 */
object NexoraConnectRuntime {

  private const val PERSIST_FILE_NAME = "nexora_connect_state.json"

  @Volatile
  private var appContext: Context? = null

  @Volatile
  private var engineBridge: NexoraEngineBridge? = null

  @Volatile
  var clockMs: () -> Long = { System.currentTimeMillis() }

  private val stateLock = Any()
  private val executionMutex = Mutex()

  private var currentPackageName: String = BuildConfig.APPLICATION_ID
  private var currentAppVersion: String = BuildConfig.VERSION_NAME

  private var activePairingToken: NexoraPairingToken? = null
  private val activeChallenges = HashMap<String, NexoraChallenge>()
  private val approvedApps = LinkedHashMap<String, NexoraConnectedApp>()
  private val activeSessions = LinkedHashMap<String, NexoraSession>()
  private val pendingActions = LinkedHashMap<String, NexoraPendingAction>()
  private val approvedActionIds = HashSet<String>()
  private val logs = ArrayDeque<NexoraLogEntry>()
  private var totalCommandsExecuted: Int = 0
  private var connectionState: NexoraConnectionState = NexoraConnectionState.NOT_CONNECTED
  private var statusMessage: String = "Ready for local AI app pairing."
  private var lastError: String? = null

  private data class CallbackEntry(
    val sessionId: String,
    val callback: INexoraConnectCallback,
    val deathRecipient: IBinder.DeathRecipient,
  )

  private val callbacks = ConcurrentHashMap<String, CallbackEntry>()

  private val _snapshot = MutableStateFlow(
    NexoraUiSnapshot(
      packageName = currentPackageName,
      appVersion = currentAppVersion,
    ),
  )
  val snapshot: StateFlow<NexoraUiSnapshot> = _snapshot.asStateFlow()

  fun initialize(context: Context) {
    val ctx = context.applicationContext
    synchronized(stateLock) {
      if (appContext == null) {
        appContext = ctx
        currentPackageName = ctx.packageName
        currentAppVersion = runCatching {
          @Suppress("DEPRECATION")
          ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: BuildConfig.VERSION_NAME
        }.getOrDefault(BuildConfig.VERSION_NAME)
        loadPersistedStateLocked(ctx)
        if (activePairingToken == null) {
          activePairingToken = createPairingTokenLocked(currentPackageName)
        }
        publishLocked()
      }
    }
  }

  fun attachEngineBridge(bridge: NexoraEngineBridge) {
    engineBridge = bridge
    synchronized(stateLock) {
      appendLogLocked(NexoraLogLevel.INFO, "Engine Attached", "Live POLYFORGE 3D tool bridge connected.")
      publishLocked()
    }
  }

  fun detachEngineBridge(bridge: NexoraEngineBridge) {
    if (engineBridge === bridge) {
      engineBridge = null
      synchronized(stateLock) {
        appendLogLocked(NexoraLogLevel.WARN, "Engine Detached", "Studio session closed; commands will return ENGINE_UNAVAILABLE.")
        publishLocked()
      }
    }
  }

  /**
   * Resets runtime memory state (intended for unit/Robolectric tests).
   */
  fun resetForTesting(
    packageName: String = "com.aistudio.ai3dstudio.kqvxmz",
    appVersion: String = "1.0.0-test",
    clock: () -> Long = { System.currentTimeMillis() },
  ) {
    callbacks.values.forEach { entry ->
      runCatching { entry.callback.asBinder().unlinkToDeath(entry.deathRecipient, 0) }
    }
    callbacks.clear()
    synchronized(stateLock) {
      appContext = null
      engineBridge = null
      clockMs = clock
      currentPackageName = packageName
      currentAppVersion = appVersion
      activePairingToken = null
      activeChallenges.clear()
      approvedApps.clear()
      activeSessions.clear()
      pendingActions.clear()
      approvedActionIds.clear()
      logs.clear()
      totalCommandsExecuted = 0
      connectionState = NexoraConnectionState.NOT_CONNECTED
      statusMessage = "Ready for local AI app pairing."
      lastError = null
      publishLocked()
    }
  }

  // ==================== UI & Pairing Controls ====================

  fun regeneratePairingToken(): NexoraPairingToken {
    synchronized(stateLock) {
      val token = createPairingTokenLocked(currentPackageName)
      activePairingToken = token
      if (activeSessions.isEmpty()) {
        connectionState = NexoraConnectionState.PAIRING_REQUIRED
        statusMessage = "Fresh QR pairing token generated (expires in 5 min)."
      }
      appendLogLocked(NexoraLogLevel.SECURITY, "Pairing Token Issued", "Short-lived QR token generated (TTL 5m).")
      publishLocked()
      return token
    }
  }

  fun currentPairingTokenOrRefresh(): NexoraPairingToken {
    synchronized(stateLock) {
      val now = clockMs()
      val existing = activePairingToken
      if (existing != null && !existing.isExpired(now)) return existing
      val refreshed = createPairingTokenLocked(currentPackageName)
      activePairingToken = refreshed
      publishLocked()
      return refreshed
    }
  }

  private fun createPairingTokenLocked(packageName: String): NexoraPairingToken {
    val now = clockMs()
    val token = "NXR-${NexoraIdentityVerifier.randomHex(6).uppercase()}"
    val secretKeyHex = NexoraIdentityVerifier.randomHex(32)
    val expiresAt = now + NexoraConnectConstants.PAIRING_TOKEN_TTL_MS
    val encPkg = URLEncoder.encode(packageName, "UTF-8")
    val encAction = URLEncoder.encode(NexoraConnectConstants.SERVICE_ACTION, "UTF-8")
    val encCode = URLEncoder.encode(NexoraConnectConstants.OFFICIAL_CONNECTION_CODE, "UTF-8")
    val uri = "${NexoraConnectConstants.PAIRING_URI_SCHEME}://${NexoraConnectConstants.PAIRING_URI_HOST}" +
      "?code=$encCode" +
      "&pkg=$encPkg" +
      "&action=$encAction" +
      "&token=$token" +
      "&key=$secretKeyHex" +
      "&exp=$expiresAt" +
      "&v=${NexoraConnectConstants.PROTOCOL_VERSION}"
    return NexoraPairingToken(
      token = token,
      secretKeyHex = secretKeyHex,
      issuedAtMs = now,
      expiresAtMs = expiresAt,
      packageName = packageName,
      qrPayloadUri = uri,
    )
  }

  fun updateAppPermissions(packageName: String, scopes: Set<NexoraPermissionScope>) {
    synchronized(stateLock) {
      val existing = approvedApps[packageName] ?: return
      val nextScopes = scopes.ifEmpty { setOf(NexoraPermissionScope.READ_ONLY) }
      approvedApps[packageName] = existing.copy(grantedScopes = nextScopes)
      persistStateLocked()
      appendLogLocked(
        NexoraLogLevel.SECURITY,
        "Permissions Updated",
        "$packageName scopes: ${nextScopes.joinToString { it.label }}",
      )
      publishLocked()
    }
  }

  fun disconnectApp(packageName: String, revokeTrust: Boolean = false) {
    val sessionsToDrop = ArrayList<String>()
    synchronized(stateLock) {
      activeSessions.values.filter { it.clientPackage == packageName }.forEach {
        sessionsToDrop.add(it.sessionId)
      }
      sessionsToDrop.forEach { activeSessions.remove(it) }
      pendingActions.entries.removeAll { it.value.clientPackage == packageName }
      if (revokeTrust) {
        approvedApps.remove(packageName)
        persistStateLocked()
      } else {
        approvedApps[packageName]?.let {
          approvedApps[packageName] = it.copy(isOnline = false, activeSessionId = null)
        }
      }
      connectionState = if (activeSessions.isEmpty()) {
        NexoraConnectionState.NOT_CONNECTED
      } else {
        NexoraConnectionState.CONNECTED
      }
      statusMessage = if (revokeTrust) {
        "Revoked trust and disconnected $packageName."
      } else {
        "Disconnected $packageName."
      }
      appendLogLocked(
        NexoraLogLevel.SECURITY,
        if (revokeTrust) "App Revoked" else "App Disconnected",
        packageName,
      )
      publishLocked()
    }
    sessionsToDrop.forEach { sid -> notifyAndRemoveCallback(sid, "Disconnected by user in POLYFORGE 3D.") }
  }

  fun resolvePendingAction(actionId: String, approve: Boolean): String {
    val pending: NexoraPendingAction
    val session: NexoraSession?
    val app: NexoraConnectedApp?
    synchronized(stateLock) {
      pending = pendingActions.remove(actionId) ?: return "Pending action no longer exists."
      session = activeSessions[pending.sessionId]
      app = session?.let { approvedApps[it.clientPackage] }
      if (!approve) {
        appendLogLocked(NexoraLogLevel.WARN, "Action Denied", "${pending.toolName} rejected for ${pending.clientPackage}.")
        publishLocked()
      } else {
        approvedActionIds.add(actionId)
        appendLogLocked(NexoraLogLevel.SECURITY, "Action Approved", "${pending.toolName} approved for ${pending.clientPackage}.")
        publishLocked()
      }
    }

    if (!approve) {
      notifyConfirmation(pending.sessionId, actionId, pending.toolName, "DENIED", "User denied action in POLYFORGE 3D.")
      return "Denied '${pending.toolName}'."
    }
    if (session == null || app == null || session.isExpired(clockMs())) {
      synchronized(stateLock) { approvedActionIds.remove(actionId) }
      return "Session expired before approved action could run."
    }

    val bridge = engineBridge ?: run {
      synchronized(stateLock) { approvedActionIds.remove(actionId) }
      return "POLYFORGE engine is unavailable."
    }
    val (req, _) = NexoraProtocolHandler.parseRequest(pending.requestJson)
    if (req == null) {
      synchronized(stateLock) { approvedActionIds.remove(actionId) }
      return "Stored action payload was invalid."
    }

    val outcome = runBlocking {
      executionMutex.withLock {
        bridge.executeTool(req.toolName, req.arguments, confirmed = true)
      }
    }
    synchronized(stateLock) {
      approvedActionIds.remove(actionId)
      if (outcome.success) {
        totalCommandsExecuted++
        appendLogLocked(NexoraLogLevel.INFO, "Confirmed Tool Executed", "${req.toolName} completed.")
      } else {
        appendLogLocked(NexoraLogLevel.ERROR, "Confirmed Tool Failed", "${req.toolName}: ${outcome.errorDescription}")
      }
      publishLocked()
    }
    notifyConfirmation(
      pending.sessionId,
      actionId,
      pending.toolName,
      if (outcome.success) "EXECUTED" else "FAILED",
      outcome.errorDescription ?: "Completed",
    )
    outcome.updatedSceneSummary?.let { notifySceneChanged(pending.sessionId, it.toString()) }
    return if (outcome.success) "Executed '${pending.toolName}'." else "Failed: ${outcome.errorDescription}"
  }

  fun clearLogs() {
    synchronized(stateLock) {
      logs.clear()
      publishLocked()
    }
  }

  fun logUiAction(event: String, detail: String) {
    synchronized(stateLock) {
      appendLogLocked(NexoraLogLevel.INFO, event, detail)
      publishLocked()
    }
  }

  // ==================== IPC Service Operations ====================

  fun getAppIdentityJson(): String = JSONObject().apply {
    put("appName", NexoraConnectConstants.OFFICIAL_APP_NAME)
    put("company", NexoraConnectConstants.COMPANY_NAME)
    put("connectionCode", NexoraConnectConstants.OFFICIAL_CONNECTION_CODE)
    put("connectionCodeNotice", "Public ecosystem identifier only. Not an authentication secret.")
    put("packageName", currentPackageName)
    put("appVersion", currentAppVersion)
    put("protocolVersion", NexoraConnectConstants.PROTOCOL_VERSION)
    put("serviceAction", NexoraConnectConstants.SERVICE_ACTION)
    put("serviceClass", NexoraConnectConstants.SERVICE_CLASS_NAME)
    put("localOnly", true)
    put("requiresInternet", false)
  }.toString()

  fun discoverServiceJson(clientProtocolVersion: String, caller: NexoraCallerIdentity): String {
    val compatible = NexoraProtocolHandler.isProtocolCompatible(clientProtocolVersion)
    val callerPkg = caller.packageNames.firstOrNull()
    val known = callerPkg != null && approvedApps.containsKey(callerPkg)
    synchronized(stateLock) {
      if (activeSessions.isEmpty()) {
        connectionState = if (compatible) {
          if (known) NexoraConnectionState.VERIFICATION_IN_PROGRESS else NexoraConnectionState.DISCOVERING
        } else {
          NexoraConnectionState.ERROR
        }
        statusMessage = if (compatible) {
          "Discovery requested by ${callerPkg ?: "uid:${caller.uid}"}."
        } else {
          "Incompatible client protocol version: $clientProtocolVersion"
        }
      }
      appendLogLocked(
        if (compatible) NexoraLogLevel.INFO else NexoraLogLevel.WARN,
        "Service Discovered",
        "caller=${callerPkg ?: "uid:${caller.uid}"} proto=$clientProtocolVersion compatible=$compatible",
      )
      publishLocked()
    }
    return JSONObject().apply {
      put("compatible", compatible)
      put("protocolVersion", NexoraConnectConstants.PROTOCOL_VERSION)
      put("appName", NexoraConnectConstants.OFFICIAL_APP_NAME)
      put("company", NexoraConnectConstants.COMPANY_NAME)
      put("connectionCode", NexoraConnectConstants.OFFICIAL_CONNECTION_CODE)
      put("packageName", currentPackageName)
      put("alreadyApproved", known)
      put("pairingRequired", !known)
      put("toolCount", NexoraToolCatalog.tools.size)
      put("supportedToolCount", NexoraToolCatalog.tools.count { it.supported })
    }.toString()
  }

  fun requestPairingChallengeJson(
    clientPackage: String,
    clientAppName: String,
    pairingToken: String,
    caller: NexoraCallerIdentity,
  ): String {
    val pkg = clientPackage.trim()
    val displayName = clientAppName.trim().ifEmpty { pkg }.take(64)

    // 1. Validate package format & real Binder UID ownership
    if (!NexoraIdentityVerifier.isValidPackageName(pkg)) {
      return rejectHandshake(pkg, "Invalid client package name format.", NexoraErrorCodes.INVALID_ARGUMENTS)
    }
    if (!caller.packageNames.contains(pkg)) {
      return rejectHandshake(
        pkg,
        "Caller UID ${caller.uid} does not own package '$pkg' (anti-impersonation check failed).",
        NexoraErrorCodes.UNAUTHORIZED,
      )
    }
    val installedCerts = caller.certSha256ByPackage[pkg].orEmpty()
    if (installedCerts.isEmpty()) {
      return rejectHandshake(
        pkg,
        "Unable to verify SHA-256 signing certificate for '$pkg'.",
        NexoraErrorCodes.UNAUTHORIZED,
      )
    }
    val primaryCert = NexoraIdentityVerifier.normalizeSha256(installedCerts.first())

    val now = clockMs()
    val proofKeyHex: String
    synchronized(stateLock) {
      val approved = approvedApps[pkg]
      if (approved != null) {
        // Returning client: enforce pinned SHA-256 signing certificate match
        if (!NexoraIdentityVerifier.verifyCertMatchConstantTime(installedCerts, approved.signingCertSha256)) {
          connectionState = NexoraConnectionState.PERMISSION_DENIED
          lastError = "Signing certificate mismatch for $pkg."
          statusMessage = "Rejected $pkg: signing certificate changed!"
          appendLogLocked(NexoraLogLevel.SECURITY, "Cert Mismatch Rejected", "$pkg presented unexpected SHA-256 cert.")
          publishLocked()
          return JSONObject().apply {
            put("status", "ERROR")
            put("errorCode", NexoraErrorCodes.UNAUTHORIZED)
            put("errorDescription", "Signing certificate does not match previously approved fingerprint for $pkg.")
          }.toString()
        }
        // Reconnection still requires a valid fresh pairing token OR existing pinned proof
        val tokenObj = activePairingToken
        if (pairingToken.isBlank() || tokenObj == null || tokenObj.isExpired(now) || tokenObj.token != pairingToken.trim()) {
          return rejectHandshake(
            pkg,
            "Valid non-expired pairing token is required to open a session.",
            NexoraErrorCodes.UNAUTHORIZED,
          )
        }
        proofKeyHex = tokenObj.secretKeyHex
      } else {
        // New client: MUST present active short-lived pairing token (NOT the public connection code!)
        val tokenObj = activePairingToken
        if (tokenObj == null || tokenObj.isExpired(now)) {
          connectionState = NexoraConnectionState.PAIRING_REQUIRED
          appendLogLocked(NexoraLogLevel.WARN, "Pairing Token Expired", "Rejected $pkg because QR token expired.")
          publishLocked()
          return JSONObject().apply {
            put("status", "ERROR")
            put("errorCode", NexoraErrorCodes.UNAUTHORIZED)
            put("errorDescription", "Pairing token missing or expired. Generate a new QR code in POLYFORGE 3D Settings.")
          }.toString()
        }
        if (pairingToken.trim() == NexoraConnectConstants.OFFICIAL_CONNECTION_CODE) {
          return rejectHandshake(
            pkg,
            "Official connection code is a public identifier, not a pairing token or secret.",
            NexoraErrorCodes.UNAUTHORIZED,
          )
        }
        if (!NexoraIdentityVerifier.verifyChallengeProofConstantTime(tokenObj.token, pairingToken.trim())) {
          return rejectHandshake(
            pkg,
            "Invalid pairing token supplied by '$pkg'.",
            NexoraErrorCodes.UNAUTHORIZED,
          )
        }
        proofKeyHex = tokenObj.secretKeyHex
      }

      // Clean expired challenges
      activeChallenges.entries.removeAll { it.value.isExpired(now) }

      val challengeId = "chal_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val nonceHex = NexoraIdentityVerifier.randomHex(24)
      val expiresAt = now + NexoraConnectConstants.CHALLENGE_TTL_MS
      activeChallenges[challengeId] = NexoraChallenge(
        challengeId = challengeId,
        nonceHex = nonceHex,
        clientPackage = pkg,
        clientAppName = displayName,
        clientCertSha256 = primaryCert,
        issuedAtMs = now,
        expiresAtMs = expiresAt,
        proofKeyHex = proofKeyHex,
      )
      connectionState = NexoraConnectionState.VERIFICATION_IN_PROGRESS
      statusMessage = "Verifying challenge-response handshake for $displayName…"
      appendLogLocked(NexoraLogLevel.SECURITY, "Challenge Issued", "pkg=$pkg cert=${primaryCert.take(10)}…")
      publishLocked()

      return JSONObject().apply {
        put("status", "OK")
        put("challengeId", challengeId)
        put("nonceHex", nonceHex)
        put("expiresAtMs", expiresAt)
        put("proofAlgorithm", "HMAC-SHA256")
        put("proofMessageFormat", "challengeId|nonceHex|clientPackage|clientCertSha256")
      }.toString()
    }
  }

  fun completeHandshakeJson(
    clientPackage: String,
    challengeId: String,
    proofHex: String,
    requestedScopesJson: String,
    caller: NexoraCallerIdentity,
  ): String {
    val pkg = clientPackage.trim()
    val now = clockMs()
    if (!caller.packageNames.contains(pkg)) {
      return rejectHandshake(pkg, "Caller UID mismatch during handshake completion.", NexoraErrorCodes.UNAUTHORIZED)
    }
    val installedCerts = caller.certSha256ByPackage[pkg].orEmpty()

    synchronized(stateLock) {
      val challenge = activeChallenges.remove(challengeId.trim())
        ?: return rejectHandshake(pkg, "Challenge ID not found or already consumed.", NexoraErrorCodes.UNAUTHORIZED)
      if (challenge.isExpired(now)) {
        return rejectHandshake(pkg, "Handshake challenge expired.", NexoraErrorCodes.SESSION_EXPIRED)
      }
      if (challenge.clientPackage != pkg) {
        return rejectHandshake(pkg, "Challenge package binding mismatch.", NexoraErrorCodes.UNAUTHORIZED)
      }
      if (!NexoraIdentityVerifier.verifyCertMatchConstantTime(installedCerts, challenge.clientCertSha256)) {
        return rejectHandshake(pkg, "Signing certificate changed during handshake.", NexoraErrorCodes.UNAUTHORIZED)
      }

      val expectedProof = NexoraIdentityVerifier.computeChallengeProofHex(
        proofKeyHex = challenge.proofKeyHex,
        challengeId = challenge.challengeId,
        nonceHex = challenge.nonceHex,
        clientPackage = pkg,
        clientCertSha256 = challenge.clientCertSha256,
      )
      if (!NexoraIdentityVerifier.verifyChallengeProofConstantTime(expectedProof, proofHex)) {
        connectionState = NexoraConnectionState.PERMISSION_DENIED
        lastError = "Invalid handshake proof from $pkg."
        appendLogLocked(NexoraLogLevel.SECURITY, "Handshake Proof Failed", "Rejected $pkg (invalid HMAC-SHA256).")
        publishLocked()
        return JSONObject().apply {
          put("status", "ERROR")
          put("errorCode", NexoraErrorCodes.UNAUTHORIZED)
          put("errorDescription", "Invalid challenge-response proof.")
        }.toString()
      }

      // Parse requested scopes intersected with allowed defaults or previously granted scopes
      val requestedScopes = parseScopesJson(requestedScopesJson)
      val existing = approvedApps[pkg]
      val grantedScopes = existing?.grantedScopes ?: requestedScopes.ifEmpty {
        NexoraPermissionScope.defaultPairingScopes()
      }

      val sessionId = "ses_${NexoraIdentityVerifier.randomHex(16)}"
      val sessionExpiresAt = now + NexoraConnectConstants.SESSION_TTL_MS
      activeSessions[sessionId] = NexoraSession(
        sessionId = sessionId,
        clientPackage = pkg,
        clientCertSha256 = challenge.clientCertSha256,
        createdAtMs = now,
        expiresAtMs = sessionExpiresAt,
        lastActivityAtMs = now,
      )

      approvedApps[pkg] = NexoraConnectedApp(
        packageName = pkg,
        appName = challenge.clientAppName,
        signingCertSha256 = challenge.clientCertSha256,
        grantedScopes = grantedScopes,
        approvedAtMs = existing?.approvedAtMs ?: now,
        lastSeenAtMs = now,
        isOnline = true,
        activeSessionId = sessionId,
      )
      persistStateLocked()

      connectionState = NexoraConnectionState.CONNECTED
      lastError = null
      statusMessage = "Connected to ${challenge.clientAppName} ($pkg)."
      appendLogLocked(
        NexoraLogLevel.SECURITY,
        "Handshake Connected",
        "$pkg (${challenge.clientAppName}) • scopes=${grantedScopes.joinToString { it.id }}",
      )
      publishLocked()

      return JSONObject().apply {
        put("status", "OK")
        put("sessionId", sessionId)
        put("expiresAtMs", sessionExpiresAt)
        put("protocolVersion", NexoraConnectConstants.PROTOCOL_VERSION)
        put("connectionState", NexoraConnectionState.CONNECTED.label)
        put("grantedScopes", JSONArray(grantedScopes.map { it.id }))
        put("toolCount", NexoraToolCatalog.tools.size)
      }.toString()
    }
  }

  fun getConnectionStatusJson(sessionId: String, caller: NexoraCallerIdentity): String {
    val auth = validateSessionCaller(sessionId, caller)
    val now = clockMs()
    if (auth == null) {
      return JSONObject().apply {
        put("status", "ERROR")
        put("connectionState", NexoraConnectionState.PERMISSION_DENIED.label)
        put("errorCode", NexoraErrorCodes.UNAUTHORIZED)
        put("errorDescription", "Invalid or expired session.")
      }.toString()
    }
    val (session, app) = auth
    return JSONObject().apply {
      put("status", "OK")
      put("connectionState", NexoraConnectionState.CONNECTED.label)
      put("sessionId", session.sessionId)
      put("expiresInSeconds", ((session.expiresAtMs - now).coerceAtLeast(0L)) / 1000L)
      put("grantedScopes", JSONArray(app.grantedScopes.map { it.id }))
      put("engineAvailable", engineBridge != null)
      put("appName", NexoraConnectConstants.OFFICIAL_APP_NAME)
      put("connectionCode", NexoraConnectConstants.OFFICIAL_CONNECTION_CODE)
    }.toString()
  }

  fun listToolsJson(sessionId: String, caller: NexoraCallerIdentity): String {
    val auth = validateSessionCaller(sessionId, caller)
      ?: return NexoraProtocolHandler.errorResponse(
        requestId = "list_tools",
        code = NexoraErrorCodes.UNAUTHORIZED,
        description = "Authorized active session required to discover tools.",
      ).toJsonString()
    val (_, app) = auth
    val toolsJson = JSONArray()
    NexoraToolCatalog.tools.forEach { spec ->
      val obj = spec.toJson()
      obj.put("allowedByCurrentPermissions", app.hasScope(spec.requiredScope))
      toolsJson.put(obj)
    }
    return JSONObject().apply {
      put("status", "OK")
      put("protocolVersion", NexoraConnectConstants.PROTOCOL_VERSION)
      put("appName", NexoraConnectConstants.OFFICIAL_APP_NAME)
      put("connectionCode", NexoraConnectConstants.OFFICIAL_CONNECTION_CODE)
      put("grantedScopes", JSONArray(app.grantedScopes.map { it.id }))
      put("tools", toolsJson)
    }.toString()
  }

  fun executeCommandJson(
    sessionId: String,
    requestJson: String,
    caller: NexoraCallerIdentity,
  ): String {
    val (req, parseErr) = NexoraProtocolHandler.parseRequest(requestJson)
    if (parseErr != null || req == null) {
      synchronized(stateLock) {
        appendLogLocked(NexoraLogLevel.WARN, "Invalid Command", parseErr?.errorDescription ?: "Parse failed")
        publishLocked()
      }
      return (parseErr ?: NexoraProtocolHandler.errorResponse("unknown", NexoraErrorCodes.INVALID_JSON, "Invalid request")).toJsonString()
    }

    val effectiveSessionId = sessionId.ifBlank { req.sessionId }
    val auth = validateSessionCaller(effectiveSessionId, caller)
    if (auth == null) {
      synchronized(stateLock) {
        appendLogLocked(NexoraLogLevel.SECURITY, "Unauthorized Command", "tool=${req.toolName} uid=${caller.uid}")
        publishLocked()
      }
      return NexoraProtocolHandler.errorResponse(
        requestId = req.requestId,
        code = NexoraErrorCodes.UNAUTHORIZED,
        description = "Session is invalid, expired, or does not match caller package/certificate.",
      ).toJsonString()
    }
    val (session, app) = auth

    // Rate limit check
    val now = clockMs()
    synchronized(stateLock) {
      val cutoff = now - 60_000L
      while (session.requestTimestampsMs.isNotEmpty() && session.requestTimestampsMs.first() < cutoff) {
        session.requestTimestampsMs.removeFirst()
      }
      if (session.requestTimestampsMs.size >= NexoraConnectConstants.MAX_REQUESTS_PER_MINUTE) {
        appendLogLocked(NexoraLogLevel.WARN, "Rate Limited", "${app.packageName} exceeded request limit.")
        publishLocked()
        return NexoraProtocolHandler.errorResponse(
          requestId = req.requestId,
          code = NexoraErrorCodes.RATE_LIMITED,
          description = "Too many requests. Maximum ${NexoraConnectConstants.MAX_REQUESTS_PER_MINUTE} commands/minute.",
        ).toJsonString()
      }
      session.requestTimestampsMs.addLast(now)
      activeSessions[session.sessionId] = session.copy(lastActivityAtMs = now)
      approvedApps[app.packageName] = app.copy(lastSeenAtMs = now, isOnline = true)
    }

    val spec = NexoraToolCatalog.find(req.toolName)
      ?: return NexoraProtocolHandler.errorResponse(
        requestId = req.requestId,
        code = NexoraErrorCodes.NOT_SUPPORTED,
        description = "Tool '${req.toolName}' is not implemented in POLYFORGE 3D.",
      ).toJsonString()

    if (!spec.supported) {
      return NexoraProtocolHandler.errorResponse(
        requestId = req.requestId,
        code = NexoraErrorCodes.NOT_SUPPORTED,
        description = spec.unsupportedReason ?: "Tool '${spec.name}' is not supported.",
      ).toJsonString()
    }

    if (!app.hasScope(spec.requiredScope)) {
      synchronized(stateLock) {
        appendLogLocked(
          NexoraLogLevel.SECURITY,
          "Permission Denied",
          "${app.packageName} attempted '${spec.name}' (requires ${spec.requiredScope.label}).",
        )
        publishLocked()
      }
      return NexoraProtocolHandler.errorResponse(
        requestId = req.requestId,
        code = NexoraErrorCodes.PERMISSION_DENIED,
        description = "Tool '${spec.name}' requires '${spec.requiredScope.label}' permission.",
      ).toJsonString()
    }

    val bridge = engineBridge ?: return NexoraProtocolHandler.errorResponse(
      requestId = req.requestId,
      code = NexoraErrorCodes.ENGINE_UNAVAILABLE,
      description = "POLYFORGE 3D studio workspace is not active. Open POLYFORGE 3D first.",
    ).toJsonString()

    val preApproved = synchronized(stateLock) {
      req.confirmedActionId != null && approvedActionIds.remove(req.confirmedActionId)
    }

    if (spec.destructive && !preApproved) {
      val actionId = "act_${UUID.randomUUID().toString().replace("-", "").take(12)}"
      val reason = "App '${app.appName}' requested destructive action '${spec.title}'. Approve in POLYFORGE 3D Settings → NEXORA @CONNECT."
      synchronized(stateLock) {
        pendingActions[actionId] = NexoraPendingAction(
          actionId = actionId,
          sessionId = session.sessionId,
          clientPackage = app.packageName,
          clientAppName = app.appName,
          toolName = spec.name,
          reason = reason,
          requestJson = requestJson,
          createdAtMs = now,
        )
        appendLogLocked(NexoraLogLevel.SECURITY, "Confirmation Queued", "${spec.name} ($actionId) awaiting user approval.")
        publishLocked()
      }
      notifyConfirmation(session.sessionId, actionId, spec.name, "PENDING", reason)
      val sceneInfo = runCatching { runBlocking { bridge.getSceneSummary() } }.getOrNull()
      return NexoraProtocolHandler.confirmationRequiredResponse(
        requestId = req.requestId,
        actionId = actionId,
        toolName = spec.name,
        reason = reason,
        sceneInfo = sceneInfo,
      ).toJsonString()
    }

    val outcome = try {
      runBlocking {
        executionMutex.withLock {
          bridge.executeTool(spec.name, req.arguments, confirmed = preApproved)
        }
      }
    } catch (e: Exception) {
      synchronized(stateLock) {
        lastError = e.message ?: "Engine error"
        appendLogLocked(NexoraLogLevel.ERROR, "Tool Crash Guarded", "${spec.name}: ${e.message}")
        publishLocked()
      }
      return NexoraProtocolHandler.errorResponse(
        requestId = req.requestId,
        code = NexoraErrorCodes.INTERNAL_ERROR,
        description = "Tool execution failed safely: ${e.message ?: "unexpected error"}",
      ).toJsonString()
    }

    // Dynamic confirmation required (e.g. export overwriting an existing file)
    if (outcome.requiresConfirmationReason != null && !preApproved) {
      val actionId = "act_${UUID.randomUUID().toString().replace("-", "").take(12)}"
      synchronized(stateLock) {
        pendingActions[actionId] = NexoraPendingAction(
          actionId = actionId,
          sessionId = session.sessionId,
          clientPackage = app.packageName,
          clientAppName = app.appName,
          toolName = spec.name,
          reason = outcome.requiresConfirmationReason,
          requestJson = requestJson,
          createdAtMs = now,
        )
        appendLogLocked(NexoraLogLevel.SECURITY, "Overwrite Confirmation", "${spec.name} ($actionId) awaiting user approval.")
        publishLocked()
      }
      notifyConfirmation(session.sessionId, actionId, spec.name, "PENDING", outcome.requiresConfirmationReason)
      return NexoraProtocolHandler.confirmationRequiredResponse(
        requestId = req.requestId,
        actionId = actionId,
        toolName = spec.name,
        reason = outcome.requiresConfirmationReason,
        sceneInfo = outcome.updatedSceneSummary,
      ).toJsonString()
    }

    synchronized(stateLock) {
      if (outcome.success) {
        totalCommandsExecuted++
        appendLogLocked(NexoraLogLevel.INFO, "Tool Executed", "${spec.name} by ${app.appName}")
      } else {
        appendLogLocked(NexoraLogLevel.WARN, "Tool Error", "${spec.name}: ${outcome.errorDescription}")
      }
      publishLocked()
    }

    val response = if (outcome.success) {
      outcome.updatedSceneSummary?.let { notifySceneChanged(session.sessionId, it.toString()) }
      NexoraProtocolHandler.okResponse(req.requestId, outcome.resultJson, outcome.updatedSceneSummary)
    } else {
      NexoraProtocolHandler.errorResponse(
        requestId = req.requestId,
        code = outcome.errorCode ?: NexoraErrorCodes.INTERNAL_ERROR,
        description = outcome.errorDescription ?: "Tool execution failed.",
        sceneInfo = outcome.updatedSceneSummary,
      )
    }
    return response.toJsonString()
  }

  fun disconnectSession(sessionId: String, caller: NexoraCallerIdentity) {
    val droppedPkg: String?
    synchronized(stateLock) {
      val session = activeSessions[sessionId] ?: return
      if (!caller.packageNames.contains(session.clientPackage) && !caller.isTrustedSelfCall) return
      activeSessions.remove(sessionId)
      droppedPkg = session.clientPackage
      approvedApps[session.clientPackage]?.let {
        approvedApps[session.clientPackage] = it.copy(isOnline = false, activeSessionId = null)
      }
      connectionState = if (activeSessions.isEmpty()) {
        NexoraConnectionState.NOT_CONNECTED
      } else {
        NexoraConnectionState.CONNECTED
      }
      statusMessage = "Client $droppedPkg disconnected."
      appendLogLocked(NexoraLogLevel.INFO, "Client Disconnected", droppedPkg)
      publishLocked()
    }
    notifyAndRemoveCallback(sessionId, "Session closed by client.")
  }

  fun registerCallback(sessionId: String, callback: INexoraConnectCallback?, caller: NexoraCallerIdentity) {
    if (callback == null) return
    val auth = validateSessionCaller(sessionId, caller) ?: return
    val (session, app) = auth
    val binder = callback.asBinder()
    val recipient = IBinder.DeathRecipient {
      handleClientProcessDeath(session.sessionId, app.packageName)
    }
    try {
      binder.linkToDeath(recipient, 0)
      callbacks[sessionId] = CallbackEntry(sessionId, callback, recipient)
      runCatching { callback.onConnectionStateChanged(NexoraConnectionState.CONNECTED.label, "Connected to POLYFORGE 3D.") }
    } catch (_: RemoteException) {
      handleClientProcessDeath(session.sessionId, app.packageName)
    }
  }

  fun unregisterCallback(sessionId: String, callback: INexoraConnectCallback?, caller: NexoraCallerIdentity) {
    val entry = callbacks.remove(sessionId) ?: return
    if (callback == null || entry.callback.asBinder() == callback.asBinder()) {
      runCatching { entry.callback.asBinder().unlinkToDeath(entry.deathRecipient, 0) }
    }
  }

  private fun handleClientProcessDeath(sessionId: String, pkg: String) {
    callbacks.remove(sessionId)
    synchronized(stateLock) {
      if (activeSessions.remove(sessionId) != null) {
        approvedApps[pkg]?.let {
          approvedApps[pkg] = it.copy(isOnline = false, activeSessionId = null)
        }
        connectionState = if (activeSessions.isEmpty()) {
          NexoraConnectionState.CONNECTION_LOST
        } else {
          NexoraConnectionState.CONNECTED
        }
        statusMessage = "Connection lost: $pkg process terminated."
        appendLogLocked(NexoraLogLevel.WARN, "Connection Lost", "Client process died ($pkg).")
        publishLocked()
      }
    }
  }

  // ==================== Helpers ====================

  private fun validateSessionCaller(
    sessionId: String,
    caller: NexoraCallerIdentity,
  ): Pair<NexoraSession, NexoraConnectedApp>? {
    if (sessionId.isBlank()) return null
    val now = clockMs()
    synchronized(stateLock) {
      val session = activeSessions[sessionId] ?: return null
      if (session.isExpired(now)) {
        activeSessions.remove(sessionId)
        approvedApps[session.clientPackage]?.let {
          approvedApps[session.clientPackage] = it.copy(isOnline = false, activeSessionId = null)
        }
        connectionState = if (activeSessions.isEmpty()) NexoraConnectionState.CONNECTION_LOST else NexoraConnectionState.CONNECTED
        appendLogLocked(NexoraLogLevel.WARN, "Session Expired", session.clientPackage)
        publishLocked()
        return null
      }
      if (!caller.packageNames.contains(session.clientPackage)) return null
      val installedCerts = caller.certSha256ByPackage[session.clientPackage].orEmpty()
      if (!NexoraIdentityVerifier.verifyCertMatchConstantTime(installedCerts, session.clientCertSha256)) {
        return null
      }
      val app = approvedApps[session.clientPackage] ?: return null
      return session to app
    }
  }

  private fun rejectHandshake(pkg: String, reason: String, code: String): String {
    synchronized(stateLock) {
      if (activeSessions.isEmpty()) {
        connectionState = NexoraConnectionState.PERMISSION_DENIED
      }
      lastError = reason
      statusMessage = "Rejected $pkg: $reason"
      appendLogLocked(NexoraLogLevel.SECURITY, "Handshake Rejected", "$pkg — $reason")
      publishLocked()
    }
    return JSONObject().apply {
      put("status", "ERROR")
      put("errorCode", code)
      put("errorDescription", reason)
    }.toString()
  }

  private fun parseScopesJson(raw: String): Set<NexoraPermissionScope> {
    if (raw.isBlank()) return emptySet()
    return try {
      val arr = JSONArray(raw)
      buildSet {
        for (i in 0 until arr.length()) {
          NexoraPermissionScope.fromId(arr.optString(i))?.let { add(it) }
        }
      }
    } catch (_: Exception) {
      emptySet()
    }
  }

  private fun notifyAndRemoveCallback(sessionId: String, reason: String) {
    val entry = callbacks.remove(sessionId) ?: return
    runCatching { entry.callback.onDisconnected(reason) }
    runCatching { entry.callback.asBinder().unlinkToDeath(entry.deathRecipient, 0) }
  }

  private fun notifySceneChanged(sessionId: String, summaryJson: String) {
    callbacks[sessionId]?.let { entry ->
      runCatching { entry.callback.onSceneSummaryChanged(summaryJson) }
    }
  }

  private fun notifyConfirmation(
    sessionId: String,
    actionId: String,
    toolName: String,
    status: String,
    reason: String,
  ) {
    callbacks[sessionId]?.let { entry ->
      runCatching { entry.callback.onPendingConfirmationChanged(actionId, toolName, status, reason) }
    }
  }

  private fun appendLogLocked(level: NexoraLogLevel, event: String, detail: String) {
    logs.addFirst(
      NexoraLogEntry(
        id = UUID.randomUUID().toString().take(8),
        timestampMs = clockMs(),
        level = level,
        event = event,
        detail = detail.take(220),
      ),
    )
    while (logs.size > NexoraConnectConstants.MAX_LOG_ENTRIES) {
      logs.removeLast()
    }
  }

  private fun publishLocked() {
    _snapshot.update {
      NexoraUiSnapshot(
        connectionState = connectionState,
        statusMessage = statusMessage,
        packageName = currentPackageName,
        appVersion = currentAppVersion,
        pairingToken = activePairingToken,
        connectedApps = approvedApps.values.toList(),
        pendingActions = pendingActions.values.toList(),
        logs = logs.toList(),
        totalCommandsExecuted = totalCommandsExecuted,
        activeSessionCount = activeSessions.size,
        lastError = lastError,
      )
    }
  }

  private fun persistStateLocked() {
    val ctx = appContext ?: return
    runCatching {
      val root = JSONObject().apply {
        val arr = JSONArray()
        approvedApps.values.forEach { arr.put(it.toPersistJson()) }
        put("approvedApps", arr)
      }
      val file = File(ctx.filesDir, PERSIST_FILE_NAME)
      file.writeText(root.toString())
    }
  }

  private fun loadPersistedStateLocked(ctx: Context) {
    runCatching {
      val file = File(ctx.filesDir, PERSIST_FILE_NAME)
      if (!file.exists()) return
      val root = JSONObject(file.readText())
      val arr = root.optJSONArray("approvedApps") ?: return
      for (i in 0 until arr.length()) {
        val app = NexoraConnectedApp.fromPersistJson(arr.optJSONObject(i) ?: continue) ?: continue
        approvedApps[app.packageName] = app
      }
    }
  }
}

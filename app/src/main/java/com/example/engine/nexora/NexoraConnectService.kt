package com.example.engine.nexora

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.example.engine.nexora.aidl.INexoraConnectCallback
import com.example.engine.nexora.aidl.INexoraConnectService

/**
 * Real Android Bound Service exposing POLYFORGE 3D NEXORA @CONNECT locally via AIDL.
 *
 * No internet or cloud server is required. Calling packages are authenticated via
 * Android Binder UID -> PackageManager ownership -> SHA-256 signing certificate pinning ->
 * HMAC-SHA256 challenge-response handshake inside [NexoraConnectRuntime].
 */
class NexoraConnectService : Service() {

  override fun onCreate() {
    super.onCreate()
    NexoraConnectRuntime.initialize(applicationContext)
  }

  private val binder = object : INexoraConnectService.Stub() {
    override fun getAppIdentity(): String =
      NexoraConnectRuntime.getAppIdentityJson()

    override fun discoverService(clientProtocolVersion: String?): String =
      NexoraConnectRuntime.discoverServiceJson(
        clientProtocolVersion = clientProtocolVersion.orEmpty(),
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )

    override fun requestPairingChallenge(
      clientPackage: String?,
      clientAppName: String?,
      pairingToken: String?,
    ): String =
      NexoraConnectRuntime.requestPairingChallengeJson(
        clientPackage = clientPackage.orEmpty(),
        clientAppName = clientAppName.orEmpty(),
        pairingToken = pairingToken.orEmpty(),
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )

    override fun completeHandshake(
      clientPackage: String?,
      challengeId: String?,
      proofHex: String?,
      requestedScopesJson: String?,
    ): String =
      NexoraConnectRuntime.completeHandshakeJson(
        clientPackage = clientPackage.orEmpty(),
        challengeId = challengeId.orEmpty(),
        proofHex = proofHex.orEmpty(),
        requestedScopesJson = requestedScopesJson.orEmpty(),
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )

    override fun getConnectionStatus(sessionId: String?): String =
      NexoraConnectRuntime.getConnectionStatusJson(
        sessionId = sessionId.orEmpty(),
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )

    override fun listTools(sessionId: String?): String =
      NexoraConnectRuntime.listToolsJson(
        sessionId = sessionId.orEmpty(),
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )

    override fun executeCommand(sessionId: String?, requestJson: String?): String =
      NexoraConnectRuntime.executeCommandJson(
        sessionId = sessionId.orEmpty(),
        requestJson = requestJson.orEmpty(),
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )

    override fun disconnect(sessionId: String?) {
      NexoraConnectRuntime.disconnectSession(
        sessionId = sessionId.orEmpty(),
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )
    }

    override fun registerCallback(sessionId: String?, callback: INexoraConnectCallback?) {
      NexoraConnectRuntime.registerCallback(
        sessionId = sessionId.orEmpty(),
        callback = callback,
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )
    }

    override fun unregisterCallback(sessionId: String?, callback: INexoraConnectCallback?) {
      NexoraConnectRuntime.unregisterCallback(
        sessionId = sessionId.orEmpty(),
        callback = callback,
        caller = NexoraIdentityVerifier.resolveBinderCaller(applicationContext),
      )
    }
  }

  override fun onBind(intent: Intent?): IBinder = binder
}

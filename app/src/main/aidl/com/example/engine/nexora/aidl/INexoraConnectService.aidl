package com.example.engine.nexora.aidl;

import com.example.engine.nexora.aidl.INexoraConnectCallback;

/**
 * Local Android Bound Service IPC contract for POLYFORGE 3D NEXORA @CONNECT.
 *
 * Security model:
 * - Official Connection Code (AQZ2AQR5R-POLYFORGE) is a PUBLIC identifier, never a secret.
 * - Every mutating or session call enforces calling UID-to-package verification,
 *   SHA-256 signing certificate pinning, challenge-response handshake, session expiry,
 *   least-privilege permission scopes, and user confirmation for destructive actions.
 * - All payloads are strict versioned JSON with hard size caps. No shell, arbitrary file,
 *   or arbitrary code execution is exposed.
 */
interface INexoraConnectService {
    String getAppIdentity();
    String discoverService(String clientProtocolVersion);
    String requestPairingChallenge(String clientPackage, String clientAppName, String pairingToken);
    String completeHandshake(String clientPackage, String challengeId, String proofHex, String requestedScopesJson);
    String getConnectionStatus(String sessionId);
    String listTools(String sessionId);
    String executeCommand(String sessionId, String requestJson);
    void disconnect(String sessionId);
    void registerCallback(String sessionId, INexoraConnectCallback callback);
    void unregisterCallback(String sessionId, INexoraConnectCallback callback);
}

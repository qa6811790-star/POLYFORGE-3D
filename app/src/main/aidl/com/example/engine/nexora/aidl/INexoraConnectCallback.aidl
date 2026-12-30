package com.example.engine.nexora.aidl;

/**
 * Callback interface registered by an authorized NEXORA @CONNECT client
 * (for example, CHAT LUFASH) after completing the authenticated handshake.
 * Calls are oneway so a stalled or crashed client never blocks POLYFORGE 3D.
 */
oneway interface INexoraConnectCallback {
    void onConnectionStateChanged(String state, String message);
    void onSceneSummaryChanged(String sceneSummaryJson);
    void onPendingConfirmationChanged(String actionId, String toolName, String status, String reason);
    void onDisconnected(String reason);
}

package com.example.engine.power.aidl;

import com.example.engine.power.aidl.IPowerEngineCallback;
import com.example.engine.power.aidl.PowerEngineTelemetry;

/**
 * Client-side Bound Service contract placeholder inside POLYFORGE's namespace.
 *
 * IMPORTANT:
 * - POLYFORGE does NOT invent the companion APK's package name or final service contract.
 * - Replace or map this interface via PowerEngineBinderAdapter once the actual
 *   POLYFORGE POWER ENGINE APK publishes its official AIDL specification.
 * - All telemetry and profile controls are limited strictly to standard, permitted
 *   Android APIs exposed by the companion service (no root or unrestricted hardware access).
 */
interface IPowerEngineService {
    int getProtocolVersion();
    String[] getSupportedProfileIds();
    PowerEngineTelemetry getCurrentTelemetry();
    boolean requestPerformanceProfile(String profileId);
    void registerCallback(IPowerEngineCallback callback);
    void unregisterCallback(IPowerEngineCallback callback);
}

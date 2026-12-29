package com.example.engine.power.aidl;

import com.example.engine.power.aidl.PowerEngineTelemetry;

/**
 * Client-side callback contract for asynchronous telemetry and profile notifications
 * pushed by the separate POLYFORGE POWER ENGINE service.
 *
 * NOTE: Align this package and method signatures with the real Power Engine AIDL
 * once the companion APK contract is finalized.
 */
oneway interface IPowerEngineCallback {
    void onTelemetryUpdated(in PowerEngineTelemetry telemetry);
    void onActiveProfileChanged(String profileId);
    void onServiceNotice(String message);
}

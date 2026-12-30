# POLYFORGE 3D — NEXORA @CONNECT Protocol Specification (v1.0.0)

**Company:** NEXORA Labs  
**Target Application:** POLYFORGE 3D  
**Android Package ID:** `com.aistudio.ai3dstudio.kqvxmz`  
**Official Connection Code (Public Identifier):** `AQZ2AQR5R-POLYFORGE`  
**Bound Service Action:** `com.nexora.connect.action.BIND_POLYFORGE`  
**Bound Service Class:** `com.example.engine.nexora.NexoraConnectService`  
**Transport:** Local Android Bound Service (Binder / AIDL) — no internet or cloud server required.

> **Security Notice:** `AQZ2AQR5R-POLYFORGE` is a **public ecosystem identifier** used for discovery and routing (for example, typing `@AQZ2AQR5R-POLYFORGE` in **CHAT LUFASH**). It is **never** accepted as a password, pairing token, or authentication secret.

---

## 1. Android Client Setup (`<queries>`)

Any companion Android AI app (including **CHAT LUFASH**) targeting API 30+ must declare package visibility in its own `AndroidManifest.xml`:

```xml
<queries>
    <package android:name="com.aistudio.ai3dstudio.kqvxmz" />
    <intent>
        <action android:name="com.nexora.connect.action.BIND_POLYFORGE" />
    </intent>
</queries>
```

Bind explicitly:

```kotlin
val intent = Intent("com.nexora.connect.action.BIND_POLYFORGE").apply {
    setPackage("com.aistudio.ai3dstudio.kqvxmz")
}
context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
```

---

## 2. QR Pairing URI Format

Generated inside **POLYFORGE 3D → Settings → NEXORA @CONNECT → QR Pairing** with a 5-minute TTL:

```
nexora://pair?code=AQZ2AQR5R-POLYFORGE&pkg=com.aistudio.ai3dstudio.kqvxmz&action=com.nexora.connect.action.BIND_POLYFORGE&token=NXR-...&key=<64-hex-ephemeral-key>&exp=<epochMs>&v=1.0.0
```

---

## 3. AIDL Interface & Handshake Flow

File: `com/example/engine/nexora/aidl/INexoraConnectService.aidl`

1. **`getAppIdentity()`** — Returns official name, company, public connection code, package name, app version, protocol version, and service action.
2. **`discoverService(clientProtocolVersion)`** — Verifies protocol compatibility (major `1.x`), logs caller UID/package, returns whether pairing is required and total supported tool count.
3. **`requestPairingChallenge(clientPackage, clientAppName, pairingToken)`**
   - Server enforces `Binder.getCallingUid()` → `PackageManager.getPackagesForUid(uid)` ownership (blocks impersonation).
   - Server extracts the caller's real SHA-256 signing certificate digest (API 28+ `GET_SIGNING_CERTIFICATES`, API 24–27 `GET_SIGNATURES`).
   - Returning apps must match their pinned SHA-256 certificate digest.
   - Public connection code `AQZ2AQR5R-POLYFORGE` is explicitly rejected if submitted as `pairingToken`.
   - Returns `{ challengeId, nonceHex, expiresAtMs, proofAlgorithm: "HMAC-SHA256" }`.
4. **Client computes proof:**
   ```
   message = "$challengeId|$nonceHex|$clientPackage|$clientCertSha256LowercaseHex"
   proofHex = HMAC-SHA256(key = ephemeralPairingKeyUtf8, message = message).toLowerHex()
   ```
5. **`completeHandshake(clientPackage, challengeId, proofHex, requestedScopesJson)`**
   - Constant-time HMAC verification (`MessageDigest.isEqual`).
   - Issues a 1-hour `sessionId`, pins the client's SHA-256 signing certificate, and transitions state to **`Connected`**.
6. **`registerCallback(sessionId, INexoraConnectCallback)`** — Oneway callbacks for state changes, scene summary updates, destructive confirmation statuses, and disconnects. Protected with `IBinder.DeathRecipient`.
7. **`listTools(sessionId)`** — Returns all tools across categories A–G with schemas, required scopes, destructive flags, and `supported` flags.
8. **`executeCommand(sessionId, requestJson)`** — Executes a validated versioned JSON command.
9. **`disconnect(sessionId)`** — Immediately closes the session and notifies callbacks.

---

## 4. Connection States

- `Not Connected`
- `Discovering`
- `Pairing Required`
- `Verification in Progress`
- `Connected` *(entered only after real challenge-response handshake succeeds)*
- `Permission Denied`
- `Connection Lost`
- `Error`

---

## 5. Versioned JSON Command Protocol (v1.0.0)

Hard payload cap: **256 KB** (`262,144` bytes). Rate limit: **180 requests/minute/session**.

### Request Envelope
```json
{
  "protocolVersion": "1.0.0",
  "requestId": "req_001",
  "sessionId": "ses_...",
  "toolName": "add_cube",
  "arguments": {
    "name": "HeroCube",
    "position": [0, 1, 2]
  },
  "permissionContext": {
    "requestedBy": "CHAT LUFASH"
  }
}
```

### Success Response
```json
{
  "protocolVersion": "1.0.0",
  "requestId": "req_001",
  "status": "OK",
  "result": { "id": "obj_...", "name": "HeroCube", "type": "MESH", "position": [0, 1, 2] },
  "sceneInfo": { "objectCount": 5, "materialCount": 2, "selectedObjectId": "obj_..." }
}
```

### Confirmation Required (Destructive Actions)
```json
{
  "protocolVersion": "1.0.0",
  "requestId": "req_002",
  "status": "CONFIRMATION_REQUIRED",
  "result": { "actionId": "act_...", "toolName": "delete_object", "requiresUserApproval": true },
  "errorCode": "CONFIRMATION_REQUIRED",
  "errorDescription": "App 'CHAT LUFASH' requested destructive action 'Delete Object'. Approve in POLYFORGE 3D Settings → NEXORA @CONNECT."
}
```

### Error Codes
`INVALID_JSON`, `PAYLOAD_TOO_LARGE`, `UNSUPPORTED_PROTOCOL`, `UNAUTHORIZED`, `SESSION_EXPIRED`, `PERMISSION_DENIED`, `CONFIRMATION_REQUIRED`, `RATE_LIMITED`, `NOT_SUPPORTED`, `INVALID_ARGUMENTS`, `NOT_FOUND`, `ENGINE_UNAVAILABLE`, `CONCURRENT_MODIFICATION`, `INTERNAL_ERROR`.

---

## 6. Permission Scopes

- `read_only` — Read-only (scene listing, render status, tool discovery)
- `scene_edit` — Scene editing (create/select/duplicate; delete requires approval)
- `modeling` — Modeling (primitives, transforms, mesh edits, supported modifiers)
- `material_lighting` — Material & lighting
- `animation` — Animation & cameras
- `render_export` — Rendering & sandboxed export
- `full_access` — Full authorized access (destructive actions still require explicit user confirmation)

---

## 7. Tool Catalog (Categories A–G)

| Category | Tool Name | Status | Scope | Notes |
|---|---|---|---|---|
| A. Scene | `create_scene`, `list_objects`, `select_object`, `duplicate_object` | Supported | `scene_edit` / `read_only` | Wired to `StudioViewModel` |
| A. Scene | `delete_scene`, `delete_object` | Supported (Confirm) | `scene_edit` | Requires user approval in UI |
| B. Modeling | `add_cube`, `add_uv_sphere`, `add_cylinder`, `add_plane`, `move_object`, `rotate_object`, `scale_object`, `edit_mesh`, `apply_modifier` | Supported | `modeling` | Real `PrimitiveGeometry`, `MeshEditor`, `SculptEngine`, `MeshModifiers` |
| B. Modeling | `boolean_csg_modifier` | **`NOT_SUPPORTED`** | `modeling` | No CSG solver bundled |
| C. Materials | `create_material`, `edit_material`, `assign_material`, `update_material_properties` | Supported | `material_lighting` | Real `MaterialData` updates |
| D. Lighting | `add_light`, `change_light_type`, `adjust_light_intensity`, `change_light_color`, `position_light` | Supported | `material_lighting` | Real `LightSettings` |
| E. Camera | `create_camera`, `set_camera_position`, `set_camera_rotation`, `change_focal_length`, `set_camera_active` | Supported | `animation` | Real `CameraSettings` + active camera |
| F. Animation | `create_keyframe`, `change_object_transform`, `set_animation_duration`, `play_animation`, `stop_animation` | Supported | `animation` | Real timeline keyframes & playback |
| G. Render | `configure_render_settings`, `start_render`, `check_render_status` | Supported | `render_export` / `read_only` | Offscreen render engine |
| G. Render | `export_output` | Supported | `render_export` | Sandboxed `filesDir/nexora_exports` (`GLB`, `GLTF`, `OBJ`, `STL`, `PLY`); overwrites require approval |
| G. Render | `path_traced_cycles_render`, `export_fbx_native` | **`NOT_SUPPORTED`** | `render_export` | Honest error returned |

---

## 8. Security Boundaries

- **No shell execution**
- **No arbitrary filesystem access** (exports strictly confined to `filesDir/nexora_exports` with basename sanitization)
- **No arbitrary code execution / dynamic code loading**
- **No cloud AI API keys bundled in APK**
- **Concurrent scene edits serialized via `Mutex`**
- **All connected apps revocable anytime from Settings → NEXORA @CONNECT → Apps**

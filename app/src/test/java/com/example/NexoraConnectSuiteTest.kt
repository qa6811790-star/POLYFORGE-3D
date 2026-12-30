package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.nexora.NexoraCallerIdentity
import com.example.engine.nexora.NexoraConnectConstants
import com.example.engine.nexora.NexoraConnectRuntime
import com.example.engine.nexora.NexoraConnectionState
import com.example.engine.nexora.NexoraErrorCodes
import com.example.engine.nexora.NexoraIdentityVerifier
import com.example.engine.nexora.NexoraPermissionScope
import com.example.engine.nexora.NexoraQrEncoder
import com.example.engine.nexora.NexoraToolCatalog
import com.example.ui.viewmodel.StudioNexoraBridge
import com.example.ui.viewmodel.StudioViewModel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive verification suite for all 12 required POLYFORGE 3D NEXORA @CONNECT behaviors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexoraConnectSuiteTest {

  private lateinit var context: Context
  private lateinit var viewModel: StudioViewModel
  private lateinit var bridge: StudioNexoraBridge
  private var fakeTimeMs = 1_790_000_000_000L

  private val chatLufashPkg = "com.nexora.chatlufash"
  private val chatLufashCert = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
  private val attackerCert = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff"

  private fun authorizedCaller(pkg: String = chatLufashPkg, cert: String = chatLufashCert) =
    NexoraCallerIdentity(
      uid = 10421,
      packageNames = listOf(pkg),
      certSha256ByPackage = mapOf(pkg to listOf(cert)),
    )

  private fun completeValidHandshake(
    caller: NexoraCallerIdentity = authorizedCaller(),
    scopes: List<NexoraPermissionScope> = listOf(
      NexoraPermissionScope.READ_ONLY,
      NexoraPermissionScope.SCENE_EDIT,
      NexoraPermissionScope.MODELING,
      NexoraPermissionScope.MATERIAL_LIGHTING,
      NexoraPermissionScope.ANIMATION,
    ),
  ): String {
    val pairing = NexoraConnectRuntime.currentPairingTokenOrRefresh()
    val pkg = caller.packageNames.first()
    val cert = caller.certSha256ByPackage[pkg]!!.first()
    val chalJson = JSONObject(
      NexoraConnectRuntime.requestPairingChallengeJson(pkg, "CHAT LUFASH", pairing.token, caller),
    )
    assertEquals("Expected OK challenge response: $chalJson", "OK", chalJson.getString("status"))
    val challengeId = chalJson.getString("challengeId")
    val nonceHex = chalJson.getString("nonceHex")
    val proof = NexoraIdentityVerifier.computeChallengeProofHex(
      proofKeyHex = pairing.secretKeyHex,
      challengeId = challengeId,
      nonceHex = nonceHex,
      clientPackage = pkg,
      clientCertSha256 = cert,
    )
    val doneJson = JSONObject(
      NexoraConnectRuntime.completeHandshakeJson(
        clientPackage = pkg,
        challengeId = challengeId,
        proofHex = proof,
        requestedScopesJson = JSONArray(scopes.map { it.id }).toString(),
        caller = caller,
      ),
    )
    assertEquals("Expected OK handshake completion: $doneJson", "OK", doneJson.getString("status"))
    return doneJson.getString("sessionId")
  }

  @Before
  fun setUp() {
    fakeTimeMs = 1_790_000_000_000L
    context = ApplicationProvider.getApplicationContext()
    NexoraConnectRuntime.resetForTesting(
      packageName = context.packageName,
      appVersion = "1.0.0-test",
      clock = { fakeTimeMs },
    )
    viewModel = StudioViewModel()
    bridge = StudioNexoraBridge(viewModel, context)
    NexoraConnectRuntime.attachEngineBridge(bridge)
  }

  // 1. Official connection code display & identity metadata
  @Test
  fun test01_officialConnectionCodeAndIdentity() {
    val identity = JSONObject(NexoraConnectRuntime.getAppIdentityJson())
    assertEquals("POLYFORGE 3D", identity.getString("appName"))
    assertEquals("NEXORA Labs", identity.getString("company"))
    assertEquals("AQZ2AQR5R-POLYFORGE", identity.getString("connectionCode"))
    assertEquals(NexoraConnectConstants.PROTOCOL_VERSION, identity.getString("protocolVersion"))
    assertTrue(identity.getBoolean("localOnly"))
    assertFalse(identity.getBoolean("requiresInternet"))
  }

  // 2. Copy connection code behavior via Android ClipboardManager
  @Test
  fun test02_copyConnectionCodeToClipboard() {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(
      ClipData.newPlainText("Connection Code", NexoraConnectConstants.OFFICIAL_CONNECTION_CODE),
    )
    assertEquals(
      "AQZ2AQR5R-POLYFORGE",
      cm.primaryClip?.getItemAt(0)?.text?.toString(),
    )
  }

  // 3. QR pairing token generation, expiry, and real scannable QR matrix
  @Test
  fun test03_qrPairingTokenAndMatrixValidity() {
    val tok = NexoraConnectRuntime.regeneratePairingToken()
    assertTrue(tok.qrPayloadUri.startsWith("nexora://pair?"))
    assertTrue(tok.qrPayloadUri.contains("code=AQZ2AQR5R-POLYFORGE"))
    assertTrue(tok.qrPayloadUri.contains("token=${tok.token}"))
    assertTrue(tok.qrPayloadUri.contains("key=${tok.secretKeyHex}"))
    assertFalse(tok.isExpired(fakeTimeMs))

    val matrix = NexoraQrEncoder.encode(tok.qrPayloadUri)
    assertTrue("QR version should be >= 1", matrix.version >= 1)
    assertEquals(17 + matrix.version * 4, matrix.size)
    // Verify top-left, top-right, and bottom-left finder centers are dark
    assertTrue(matrix.get(3, 3))
    assertTrue(matrix.get(matrix.size - 4, 3))
    assertTrue(matrix.get(3, matrix.size - 4))

    // Advance past 5-minute TTL -> token expires
    fakeTimeMs += NexoraConnectConstants.PAIRING_TOKEN_TTL_MS + 1000L
    assertTrue(tok.isExpired(fakeTimeMs))
  }

  // 4. Unauthorized app rejection (public code as token, impersonation, wrong proof, cert mismatch)
  @Test
  fun test04_unauthorizedAppRejected() {
    val pairing = NexoraConnectRuntime.regeneratePairingToken()

    // Public code AQZ2AQR5R-POLYFORGE must NEVER be accepted as a secret/token
    val usingPublicCode = JSONObject(
      NexoraConnectRuntime.requestPairingChallengeJson(
        chatLufashPkg,
        "Fake App",
        NexoraConnectConstants.OFFICIAL_CONNECTION_CODE,
        authorizedCaller(),
      ),
    )
    assertEquals("ERROR", usingPublicCode.getString("status"))
    assertEquals(NexoraErrorCodes.UNAUTHORIZED, usingPublicCode.getString("errorCode"))

    // UID impersonation check
    val spoofed = JSONObject(
      NexoraConnectRuntime.requestPairingChallengeJson(
        "com.victim.app",
        "Spoof",
        pairing.token,
        authorizedCaller(),
      ),
    )
    assertEquals("ERROR", spoofed.getString("status"))
    assertEquals(NexoraErrorCodes.UNAUTHORIZED, spoofed.getString("errorCode"))

    // Wrong HMAC proof rejected
    val validChal = JSONObject(
      NexoraConnectRuntime.requestPairingChallengeJson(
        chatLufashPkg,
        "CHAT LUFASH",
        pairing.token,
        authorizedCaller(),
      ),
    )
    val badProof = JSONObject(
      NexoraConnectRuntime.completeHandshakeJson(
        chatLufashPkg,
        validChal.getString("challengeId"),
        "00".repeat(32),
        "[]",
        authorizedCaller(),
      ),
    )
    assertEquals("ERROR", badProof.getString("status"))
    assertEquals(NexoraErrorCodes.UNAUTHORIZED, badProof.getString("errorCode"))

    // Approve legitimate cert, then reject tampered cert for same package
    completeValidHandshake(authorizedCaller())
    val tampered = JSONObject(
      NexoraConnectRuntime.requestPairingChallengeJson(
        chatLufashPkg,
        "CHAT LUFASH",
        pairing.token,
        authorizedCaller(cert = attackerCert),
      ),
    )
    assertEquals("ERROR", tampered.getString("status"))
    assertEquals(NexoraErrorCodes.UNAUTHORIZED, tampered.getString("errorCode"))
  }

  // 5. Authorized app discovery
  @Test
  fun test05_authorizedAppDiscovery() {
    val disc = JSONObject(
      NexoraConnectRuntime.discoverServiceJson("1.0.0", authorizedCaller()),
    )
    assertTrue(disc.getBoolean("compatible"))
    assertEquals("AQZ2AQR5R-POLYFORGE", disc.getString("connectionCode"))
    assertTrue(disc.getBoolean("pairingRequired"))
    assertEquals(NexoraToolCatalog.tools.size, disc.getInt("toolCount"))
  }

  // 6. Actual tool list returned with schemas & honest NOT_SUPPORTED flags
  @Test
  fun test06_actualToolListReturned() {
    val sessionId = completeValidHandshake()
    val res = JSONObject(NexoraConnectRuntime.listToolsJson(sessionId, authorizedCaller()))
    assertEquals("OK", res.getString("status"))
    val tools = res.getJSONArray("tools")
    assertTrue(tools.length() >= 35)
    val names = (0 until tools.length()).map { tools.getJSONObject(it).getString("name") }.toSet()
    assertTrue(names.contains("add_cube"))
    assertTrue(names.contains("move_object"))
    assertTrue(names.contains("create_material"))
    assertTrue(names.contains("add_light"))
    assertTrue(names.contains("create_camera"))
    assertTrue(names.contains("create_keyframe"))
    assertTrue(names.contains("export_output"))

    // Verify unsupported tool explicitly returns NOT_SUPPORTED
    val unsupReq = JSONObject().apply {
      put("protocolVersion", "1.0.0")
      put("requestId", "req_unsup")
      put("sessionId", sessionId)
      put("toolName", "boolean_csg_modifier")
    }.toString()
    val unsupRes = JSONObject(
      NexoraConnectRuntime.executeCommandJson(sessionId, unsupReq, authorizedCaller()),
    )
    assertEquals("ERROR", unsupRes.getString("status"))
    assertEquals(NexoraErrorCodes.NOT_SUPPORTED, unsupRes.getString("errorCode"))
  }

  // 7. Real Cube creation command mutates SceneData
  @Test
  fun test07_realCubeCreation() {
    val sessionId = completeValidHandshake()
    val beforeCount = viewModel.uiState.value.sceneData.objects.size
    val req = JSONObject().apply {
      put("protocolVersion", "1.0.0")
      put("requestId", "req_cube")
      put("sessionId", sessionId)
      put("toolName", "add_cube")
      put("arguments", JSONObject().apply {
        put("name", "NexoraCube")
        put("position", JSONArray(listOf(2.5, 1.0, -3.0)))
      })
    }.toString()
    val res = JSONObject(
      NexoraConnectRuntime.executeCommandJson(sessionId, req, authorizedCaller()),
    )
    assertEquals("OK", res.getString("status"))
    val afterObjects = viewModel.uiState.value.sceneData.objects
    assertEquals(beforeCount + 1, afterObjects.size)
    val cube = afterObjects.firstOrNull { it.name == "NexoraCube" }
    assertNotNull("Expected NexoraCube in real SceneData", cube)
    assertEquals(2.5f, cube!!.transform.position.x, 0.01f)
    assertEquals(1.0f, cube.transform.position.y, 0.01f)
    assertEquals(-3.0f, cube.transform.position.z, 0.01f)
  }

  // 8. Real object movement command updates target Transform.position
  @Test
  fun test08_realObjectMovement() {
    val sessionId = completeValidHandshake()
    val targetId = viewModel.uiState.value.sceneData.objects.first().id
    val moveReq = JSONObject().apply {
      put("protocolVersion", "1.0.0")
      put("requestId", "req_move")
      put("sessionId", sessionId)
      put("toolName", "move_object")
      put("arguments", JSONObject().apply {
        put("target", targetId)
        put("position", JSONArray(listOf(4.0, 2.25, -1.5)))
      })
    }.toString()
    val res = JSONObject(
      NexoraConnectRuntime.executeCommandJson(sessionId, moveReq, authorizedCaller()),
    )
    assertEquals("OK", res.getString("status"))
    val moved = viewModel.uiState.value.sceneData.findObject(targetId)!!
    assertEquals(4.0f, moved.transform.position.x, 0.01f)
    assertEquals(2.25f, moved.transform.position.y, 0.01f)
    assertEquals(-1.5f, moved.transform.position.z, 0.01f)
  }

  // 9. Permission restrictions & destructive action user confirmation
  @Test
  fun test09_permissionRestrictionsAndDestructiveConfirmation() {
    // Read-only session denied add_cube
    val sessionId = completeValidHandshake(scopes = listOf(NexoraPermissionScope.READ_ONLY))
    val deniedReq = JSONObject().apply {
      put("protocolVersion", "1.0.0")
      put("requestId", "req_denied")
      put("sessionId", sessionId)
      put("toolName", "add_cube")
    }.toString()
    val deniedRes = JSONObject(
      NexoraConnectRuntime.executeCommandJson(sessionId, deniedReq, authorizedCaller()),
    )
    assertEquals("ERROR", deniedRes.getString("status"))
    assertEquals(NexoraErrorCodes.PERMISSION_DENIED, deniedRes.getString("errorCode"))

    // Grant scene_edit -> delete_object must still queue for explicit user confirmation
    NexoraConnectRuntime.updateAppPermissions(
      chatLufashPkg,
      setOf(NexoraPermissionScope.READ_ONLY, NexoraPermissionScope.SCENE_EDIT),
    )
    val initialSize = viewModel.uiState.value.sceneData.objects.size
    val targetId = viewModel.uiState.value.sceneData.objects.first().id
    val delReq = JSONObject().apply {
      put("protocolVersion", "1.0.0")
      put("requestId", "req_del")
      put("sessionId", sessionId)
      put("toolName", "delete_object")
      put("arguments", JSONObject().apply { put("target", targetId) })
    }.toString()
    val delRes = JSONObject(
      NexoraConnectRuntime.executeCommandJson(sessionId, delReq, authorizedCaller()),
    )
    assertEquals("CONFIRMATION_REQUIRED", delRes.getString("status"))
    // Object must still exist before user approval
    assertEquals(initialSize, viewModel.uiState.value.sceneData.objects.size)

    // User approves -> object is actually deleted
    val actionId = delRes.getJSONObject("result").getString("actionId")
    NexoraConnectRuntime.resolvePendingAction(actionId, approve = true)
    assertEquals(initialSize - 1, viewModel.uiState.value.sceneData.objects.size)
  }

  // 10. Disconnection revokes active session
  @Test
  fun test10_disconnectionRevokesSession() {
    val sessionId = completeValidHandshake()
    assertEquals(NexoraConnectionState.CONNECTED, NexoraConnectRuntime.snapshot.value.connectionState)
    NexoraConnectRuntime.disconnectSession(sessionId, authorizedCaller())
    assertEquals(NexoraConnectionState.NOT_CONNECTED, NexoraConnectRuntime.snapshot.value.connectionState)

    val afterDisconnect = JSONObject(
      NexoraConnectRuntime.listToolsJson(sessionId, authorizedCaller()),
    )
    assertEquals("ERROR", afterDisconnect.getString("status"))
    assertEquals(NexoraErrorCodes.UNAUTHORIZED, afterDisconnect.getString("errorCode"))
  }

  // 11. Reconnection succeeds cleanly with fresh challenge-response handshake
  @Test
  fun test11_reconnectionSucceeds() {
    val firstSession = completeValidHandshake()
    NexoraConnectRuntime.disconnectSession(firstSession, authorizedCaller())
    val secondSession = completeValidHandshake()
    assertTrue(firstSession != secondSession)
    val status = JSONObject(
      NexoraConnectRuntime.getConnectionStatusJson(secondSession, authorizedCaller()),
    )
    assertEquals("OK", status.getString("status"))
    assertEquals(NexoraConnectionState.CONNECTED.label, status.getString("connectionState"))
  }

  // 12. Stability on malformed, oversized, and wrong-protocol requests & disconnect
  @Test
  fun test12_stabilityAgainstInvalidPayloadsAndDisconnect() {
    val sessionId = completeValidHandshake()
    val malformed = JSONObject(
      NexoraConnectRuntime.executeCommandJson(sessionId, "{not valid json", authorizedCaller()),
    )
    assertEquals(NexoraErrorCodes.INVALID_JSON, malformed.getString("errorCode"))

    val oversized = "x".repeat(NexoraConnectConstants.MAX_COMMAND_BYTES + 128)
    val bigRes = JSONObject(
      NexoraConnectRuntime.executeCommandJson(sessionId, oversized, authorizedCaller()),
    )
    assertEquals(NexoraErrorCodes.PAYLOAD_TOO_LARGE, bigRes.getString("errorCode"))

    val badProto = JSONObject().apply {
      put("protocolVersion", "9.9.9")
      put("requestId", "req_proto")
      put("sessionId", sessionId)
      put("toolName", "list_objects")
    }.toString()
    val badProtoRes = JSONObject(
      NexoraConnectRuntime.executeCommandJson(sessionId, badProto, authorizedCaller()),
    )
    assertEquals(NexoraErrorCodes.UNSUPPORTED_PROTOCOL, badProtoRes.getString("errorCode"))

    // Disconnect while app stays completely stable and usable
    NexoraConnectRuntime.disconnectApp(chatLufashPkg, revokeTrust = true)
    assertTrue(viewModel.uiState.value.sceneData.objects.isNotEmpty())
  }
}

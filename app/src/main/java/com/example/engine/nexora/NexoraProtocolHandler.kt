package com.example.engine.nexora

import org.json.JSONException
import org.json.JSONObject

/**
 * Strict versioned JSON protocol parser and validator for NEXORA @CONNECT v1.0.0.
 */
object NexoraProtocolHandler {

  fun parseRequest(rawJson: String): Pair<NexoraCommandRequest?, NexoraCommandResponse?> {
    val byteSize = rawJson.toByteArray(Charsets.UTF_8).size
    if (byteSize > NexoraConnectConstants.MAX_COMMAND_BYTES) {
      return null to errorResponse(
        requestId = "unknown",
        code = NexoraErrorCodes.PAYLOAD_TOO_LARGE,
        description = "Request exceeds ${NexoraConnectConstants.MAX_COMMAND_BYTES} byte limit ($byteSize bytes).",
      )
    }
    if (rawJson.isBlank()) {
      return null to errorResponse(
        requestId = "unknown",
        code = NexoraErrorCodes.INVALID_JSON,
        description = "Command payload is empty.",
      )
    }

    val obj = try {
      JSONObject(rawJson)
    } catch (e: JSONException) {
      return null to errorResponse(
        requestId = "unknown",
        code = NexoraErrorCodes.INVALID_JSON,
        description = "Malformed JSON command: ${e.message ?: "parse error"}",
      )
    }

    val requestId = obj.optString("requestId", "").trim()
    if (requestId.isEmpty() || requestId.length > NexoraConnectConstants.MAX_STRING_ARG_LEN) {
      return null to errorResponse(
        requestId = requestId.ifEmpty { "unknown" },
        code = NexoraErrorCodes.INVALID_ARGUMENTS,
        description = "Missing or invalid requestId.",
      )
    }

    val version = obj.optString("protocolVersion", "").trim()
    if (!isProtocolCompatible(version)) {
      return null to errorResponse(
        requestId = requestId,
        code = NexoraErrorCodes.UNSUPPORTED_PROTOCOL,
        description = "Unsupported protocolVersion '$version'. Expected major version 1.x (current ${NexoraConnectConstants.PROTOCOL_VERSION}).",
      )
    }

    val toolName = obj.optString("toolName", "").trim()
    if (toolName.isEmpty() || !TOOL_NAME_REGEX.matches(toolName)) {
      return null to errorResponse(
        requestId = requestId,
        code = NexoraErrorCodes.INVALID_ARGUMENTS,
        description = "Missing or invalid toolName '$toolName'.",
      )
    }

    val args = if (obj.has("arguments") && !obj.isNull("arguments")) {
      obj.optJSONObject("arguments") ?: return null to errorResponse(
        requestId = requestId,
        code = NexoraErrorCodes.INVALID_ARGUMENTS,
        description = "Field 'arguments' must be a JSON object.",
      )
    } else {
      JSONObject()
    }

    val sessionId = obj.optString("sessionId", "").trim()
    val permCtx = obj.optJSONObject("permissionContext")
    val confirmedActionId = obj.optString("confirmedActionId", "").trim().ifEmpty { null }

    return NexoraCommandRequest(
      protocolVersion = version,
      requestId = requestId,
      toolName = toolName,
      arguments = args,
      permissionContext = permCtx,
      sessionId = sessionId,
      confirmedActionId = confirmedActionId,
    ) to null
  }

  fun isProtocolCompatible(version: String): Boolean {
    val trimmed = version.trim()
    if (trimmed.isEmpty()) return false
    val major = trimmed.substringBefore('.').toIntOrNull() ?: return false
    return major == 1 && trimmed.matches(SEMVER_REGEX)
  }

  fun okResponse(
    requestId: String,
    result: JSONObject,
    sceneInfo: JSONObject?,
  ): NexoraCommandResponse = NexoraCommandResponse(
    requestId = requestId,
    status = "OK",
    result = result,
    sceneInfo = sceneInfo,
  )

  fun confirmationRequiredResponse(
    requestId: String,
    actionId: String,
    toolName: String,
    reason: String,
    sceneInfo: JSONObject? = null,
  ): NexoraCommandResponse = NexoraCommandResponse(
    requestId = requestId,
    status = "CONFIRMATION_REQUIRED",
    result = JSONObject().apply {
      put("actionId", actionId)
      put("toolName", toolName)
      put("requiresUserApproval", true)
    },
    errorCode = NexoraErrorCodes.CONFIRMATION_REQUIRED,
    errorDescription = reason,
    sceneInfo = sceneInfo,
  )

  fun errorResponse(
    requestId: String,
    code: String,
    description: String,
    sceneInfo: JSONObject? = null,
  ): NexoraCommandResponse = NexoraCommandResponse(
    requestId = requestId,
    status = "ERROR",
    errorCode = code,
    errorDescription = description,
    sceneInfo = sceneInfo,
  )

  /**
   * Sanitizes a requested export file base name so no path traversal characters can escape
   * the app-private nexora_exports directory.
   */
  fun sanitizeExportBaseName(raw: String): String {
    val base = raw.trim()
      .substringAfterLast('/')
      .substringAfterLast('\\')
      .substringBeforeLast('.')
      .replace(Regex("[^a-zA-Z0-9._-]"), "_")
      .trim('.', '_', '-')
      .take(64)
    return base.ifEmpty { "polyforge_export" }
  }

  private val TOOL_NAME_REGEX = Regex("^[a-z][a-z0-9_]{1,63}$")
  private val SEMVER_REGEX = Regex("^\\d+\\.\\d+\\.\\d+$")
}

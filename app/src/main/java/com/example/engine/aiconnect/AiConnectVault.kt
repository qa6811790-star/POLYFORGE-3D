package com.example.engine.aiconnect

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM vault for AI Connect Hub credentials
 * and protected conversation history.
 *
 * - Never writes API keys or secret custom header values in plaintext.
 * - Never logs any key material.
 * - Falls back to in-memory only when AndroidKeyStore is absent (e.g., JVM unit tests).
 */
object AiConnectVault {
  private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
  private const val KEY_ALIAS = "polyforge_aiconnect_aes256_gcm"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val GCM_TAG_BITS = 128
  private const val IV_BYTES = 12

  private const val DIR_NAME = "aiconnect_vault"
  private const val SECRETS_FILE = "secrets.enc"
  private const val CONNECTIONS_FILE = "connections.json"
  private const val CONVERSATIONS_FILE = "conversations.enc"

  private val memoryFallback = HashMap<String, String>()

  private fun vaultDir(context: Context): File = File(context.filesDir, DIR_NAME).apply { mkdirs() }

  private fun getOrCreateKey(): SecretKey? = runCatching {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return@runCatching existing
    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    gen.init(spec)
    gen.generateKey()
  }.getOrNull()

  private fun encrypt(plainText: String): ByteArray? = runCatching {
    val key = getOrCreateKey() ?: return@runCatching null
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, key)
    val iv = cipher.iv
    val ct = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
    val out = ByteArray(1 + iv.size + ct.size)
    out[0] = iv.size.toByte()
    System.arraycopy(iv, 0, out, 1, iv.size)
    System.arraycopy(ct, 0, out, 1 + iv.size, ct.size)
    out
  }.getOrNull()

  private fun decrypt(blob: ByteArray): String? = runCatching {
    val key = getOrCreateKey() ?: return@runCatching null
    if (blob.size < 2) return@runCatching null
    val ivLen = blob[0].toInt() and 0xFF
    if (ivLen != IV_BYTES || blob.size <= 1 + ivLen) return@runCatching null
    val iv = blob.copyOfRange(1, 1 + ivLen)
    val ct = blob.copyOfRange(1 + ivLen, blob.size)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
    String(cipher.doFinal(ct), Charsets.UTF_8)
  }.getOrNull()

  fun maskApiKey(key: String): String {
    val clean = key.trim()
    if (clean.isEmpty()) return ""
    return when {
      clean.length <= 8 -> "••••••••"
      else -> "${clean.take(4)}••••${clean.takeLast(4)}"
    }
  }

  /** Redacts any secret strings from error messages before showing them to UI. */
  fun redactSecrets(message: String, secrets: Collection<String>): String {
    var out = message
    for (s in secrets) {
      val trimmed = s.trim()
      if (trimmed.length >= 6) {
        out = out.replace(trimmed, "[REDACTED]")
      }
    }
    // Also redact generic Bearer / sk- / AIza patterns defensively
    out = out.replace(Regex("Bearer\\s+[A-Za-z0-9._\\-]{8,}"), "Bearer [REDACTED]")
    out = out.replace(Regex("sk-[A-Za-z0-9._\\-]{10,}"), "sk-[REDACTED]")
    out = out.replace(Regex("AIza[A-Za-z0-9._\\-]{12,}"), "AIza[REDACTED]")
    return out
  }

  private fun readSecretsMap(context: Context): MutableMap<String, JSONObject> {
    val f = File(vaultDir(context), SECRETS_FILE)
    if (!f.exists()) return HashMap()
    val plain = decrypt(f.readBytes()) ?: return HashMap()
    return runCatching {
      val root = JSONObject(plain)
      val out = HashMap<String, JSONObject>()
      root.keys().forEach { k -> out[k] = root.getJSONObject(k) }
      out
    }.getOrDefault(HashMap())
  }

  private fun writeSecretsMap(context: Context, map: Map<String, JSONObject>): Boolean {
    val root = JSONObject()
    map.forEach { (k, v) -> root.put(k, v) }
    val enc = encrypt(root.toString()) ?: return false
    val target = File(vaultDir(context), SECRETS_FILE)
    val tmp = File(vaultDir(context), "$SECRETS_FILE.tmp")
    return runCatching {
      tmp.writeBytes(enc)
      if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
      }
      true
    }.getOrDefault(false)
  }

  fun storeCredentials(context: Context, connectionId: String, apiKey: String, customHeaders: Map<String, String>) {
    val obj = JSONObject().apply {
      put("apiKey", apiKey)
      put("headers", JSONObject().apply { customHeaders.forEach { (k, v) -> put(k, v) } })
    }
    val map = readSecretsMap(context)
    map[connectionId] = obj
    if (!writeSecretsMap(context, map)) {
      // Strictly in-memory fallback (never writes plaintext to disk)
      memoryFallback[connectionId] = obj.toString()
    } else {
      memoryFallback.remove(connectionId)
    }
  }

  fun getApiKey(context: Context, connectionId: String): String {
    val obj = readSecretsMap(context)[connectionId]
      ?: memoryFallback[connectionId]?.let { runCatching { JSONObject(it) }.getOrNull() }
      ?: return ""
    return obj.optString("apiKey", "")
  }

  fun getCustomHeaders(context: Context, connectionId: String): Map<String, String> {
    val obj = readSecretsMap(context)[connectionId]
      ?: memoryFallback[connectionId]?.let { runCatching { JSONObject(it) }.getOrNull() }
      ?: return emptyMap()
    val hObj = obj.optJSONObject("headers") ?: return emptyMap()
    val out = LinkedHashMap<String, String>()
    hObj.keys().forEach { k -> out[k] = hObj.optString(k, "") }
    return out
  }

  fun deleteCredentials(context: Context, connectionId: String) {
    memoryFallback.remove(connectionId)
    val map = readSecretsMap(context)
    if (map.remove(connectionId) != null) writeSecretsMap(context, map)
  }

  /** Saves non-secret connection metadata. API keys are NEVER stored in this file. */
  fun saveConnectionsMeta(context: Context, connections: List<AiConnection>) {
    val arr = JSONArray()
    connections.forEach { c ->
      arr.put(
        JSONObject().apply {
          put("id", c.id)
          put("name", c.name)
          put("provider", c.provider.name)
          put("endpointUrl", c.endpointUrl)
          put("modelName", c.modelName)
          put("customHeaderKeys", JSONArray(c.customHeaderKeys))
          put("hasStoredApiKey", c.hasStoredApiKey)
          put("maskedKeyPreview", c.maskedKeyPreview)
          put("state", c.state.name)
          put("isEnabled", c.isEnabled)
          put("lastCheckedAt", c.lastCheckedAt ?: JSONObject.NULL)
          put("lastError", c.lastError ?: JSONObject.NULL)
          put("discoveredModels", JSONArray(c.discoveredModels))
          put("latencyMs", c.latencyMs ?: JSONObject.NULL)
        }
      )
    }
    runCatching {
      val target = File(vaultDir(context), CONNECTIONS_FILE)
      val tmp = File(vaultDir(context), "$CONNECTIONS_FILE.tmp")
      tmp.writeText(arr.toString())
      if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
      }
    }
  }

  fun loadConnectionsMeta(context: Context): List<AiConnection> {
    val f = File(vaultDir(context), CONNECTIONS_FILE)
    if (!f.exists()) return emptyList()
    return runCatching {
      val arr = JSONArray(f.readText())
      (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        val hdrKeys = o.optJSONArray("customHeaderKeys")?.let { ja -> (0 until ja.length()).map { ja.getString(it) } } ?: emptyList()
        val disc = o.optJSONArray("discoveredModels")?.let { ja -> (0 until ja.length()).map { ja.getString(it) } } ?: emptyList()
        AiConnection(
          id = o.getString("id"),
          name = o.getString("name"),
          provider = runCatching { AiProviderType.valueOf(o.getString("provider")) }.getOrDefault(AiProviderType.OPENAI),
          endpointUrl = o.getString("endpointUrl"),
          modelName = o.getString("modelName"),
          customHeaderKeys = hdrKeys,
          hasStoredApiKey = o.optBoolean("hasStoredApiKey", false),
          maskedKeyPreview = o.optString("maskedKeyPreview", ""),
          state = runCatching { ConnectionState.valueOf(o.optString("state")) }.getOrDefault(ConnectionState.UNTESTED),
          isEnabled = o.optBoolean("isEnabled", true),
          lastCheckedAt = if (o.isNull("lastCheckedAt")) null else o.optLong("lastCheckedAt"),
          lastError = o.optString("lastError").takeIf { it.isNotBlank() && it != "null" },
          discoveredModels = disc,
          latencyMs = if (o.isNull("latencyMs")) null else o.optLong("latencyMs"),
        )
      }
    }.getOrDefault(emptyList())
  }

  /** Saves encrypted conversation history (protects user prompts & chat responses). */
  fun saveConversations(context: Context, conversations: List<AiConversation>) {
    val arr = JSONArray()
    conversations.forEach { conv ->
      arr.put(
        JSONObject().apply {
          put("id", conv.id)
          put("title", conv.title)
          put("connectionId", conv.connectionId ?: JSONObject.NULL)
          put("updatedAt", conv.updatedAt)
          val msgs = JSONArray()
          conv.messages.filterNot { it.isStreaming }.forEach { m ->
            msgs.put(
              JSONObject().apply {
                put("id", m.id)
                put("role", m.role.name)
                put("content", m.content)
                put("timestampMs", m.timestampMs)
                put("modelLabel", m.modelLabel ?: JSONObject.NULL)
                put("isError", m.isError)
                // Omit large inline image bytes from persisted history to keep vault fast
                val tpArr = JSONArray()
                m.toolProposals.forEach { tp ->
                  tpArr.put(
                    JSONObject().apply {
                      put("id", tp.id)
                      put("toolName", tp.toolName)
                      put("category", tp.category.name)
                      put("title", tp.title)
                      put("previewSummary", tp.previewSummary)
                      put("paramsJson", tp.paramsJson)
                      put("isDestructive", tp.isDestructive)
                      put("applied", tp.applied)
                      put("dismissed", tp.dismissed)
                      put("resultMessage", tp.resultMessage ?: JSONObject.NULL)
                    }
                  )
                }
                put("toolProposals", tpArr)
              }
            )
          }
          put("messages", msgs)
        }
      )
    }
    val enc = encrypt(arr.toString()) ?: return
    runCatching {
      val target = File(vaultDir(context), CONVERSATIONS_FILE)
      val tmp = File(vaultDir(context), "$CONVERSATIONS_FILE.tmp")
      tmp.writeBytes(enc)
      if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
      }
    }
  }

  fun loadConversations(context: Context): List<AiConversation> {
    val f = File(vaultDir(context), CONVERSATIONS_FILE)
    if (!f.exists()) return emptyList()
    val plain = decrypt(f.readBytes()) ?: return emptyList()
    return runCatching {
      val arr = JSONArray(plain)
      (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        val mArr = o.optJSONArray("messages") ?: JSONArray()
        val msgs = (0 until mArr.length()).map { mi ->
          val mo = mArr.getJSONObject(mi)
          val tpArr = mo.optJSONArray("toolProposals") ?: JSONArray()
          val props = (0 until tpArr.length()).map { ti ->
            val to = tpArr.getJSONObject(ti)
            AiToolProposal(
              id = to.getString("id"),
              toolName = to.getString("toolName"),
              category = runCatching { AiToolCategory.valueOf(to.getString("category")) }.getOrDefault(AiToolCategory.SCENE),
              title = to.getString("title"),
              previewSummary = to.getString("previewSummary"),
              paramsJson = to.getString("paramsJson"),
              isDestructive = to.optBoolean("isDestructive", false),
              applied = to.optBoolean("applied", false),
              dismissed = to.optBoolean("dismissed", false),
              resultMessage = to.optString("resultMessage").takeIf { it.isNotBlank() && it != "null" },
            )
          }
          AiChatMessage(
            id = mo.getString("id"),
            role = runCatching { ChatRole.valueOf(mo.getString("role")) }.getOrDefault(ChatRole.USER),
            content = mo.getString("content"),
            timestampMs = mo.optLong("timestampMs", 0L),
            modelLabel = mo.optString("modelLabel").takeIf { it.isNotBlank() && it != "null" },
            toolProposals = props,
            isError = mo.optBoolean("isError", false),
          )
        }
        AiConversation(
          id = o.getString("id"),
          title = o.optString("title", "Chat"),
          connectionId = o.optString("connectionId").takeIf { it.isNotBlank() && it != "null" },
          messages = msgs,
          updatedAt = o.optLong("updatedAt", 0L),
        )
      }.sortedByDescending { it.updatedAt }
    }.getOrDefault(emptyList())
  }
}

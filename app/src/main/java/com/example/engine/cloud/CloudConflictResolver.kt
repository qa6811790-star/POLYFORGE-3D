package com.example.engine.cloud

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Pure-Kotlin helper for Step 50 Cloud Collaboration:
 * - Deterministic SHA-256 payload checksums
 * - Optimistic concurrency conflict detection (never silently overwrites newer remote versions)
 * - RBAC permission checks mirroring firestore.rules
 * - Durable offline edit queue stored locally in filesDir
 */
object CloudConflictResolver {

  const val MAX_CLOUD_SCENE_BYTES = 700_000
  private const val OFFLINE_QUEUE_FILE = "cloud_offline_queue.json"

  fun sha256(content: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
  }

  /**
   * Detects whether uploading local edits based on [localBaseVersion] conflicts with [remote].
   * Returns a [CloudConflict] when remote moved ahead with different content.
   */
  fun detectConflict(
    projectId: String,
    projectName: String,
    localBaseVersion: Long,
    localSceneJson: String,
    remote: CloudProjectDoc,
  ): CloudConflict? {
    val localHash = sha256(localSceneJson)
    if (remote.checksum == localHash) return null // identical content
    if (remote.version <= localBaseVersion) return null // fast-forward ok
    return CloudConflict(
      projectId = projectId,
      projectName = projectName,
      localBaseVersion = localBaseVersion,
      remoteVersion = remote.version,
      localChecksum = localHash,
      remoteChecksum = remote.checksum,
      remoteAuthorName = remote.lastModifiedByName.ifBlank { "Collaborator" },
      localSceneJson = localSceneJson,
      remoteSceneJson = remote.sceneJson,
    )
  }

  fun canEditContent(role: CollaboratorRole): Boolean =
    role == CollaboratorRole.OWNER || role == CollaboratorRole.EDITOR

  fun canManageMembers(role: CollaboratorRole): Boolean =
    role == CollaboratorRole.OWNER

  fun canDeleteProject(role: CollaboratorRole): Boolean =
    role == CollaboratorRole.OWNER

  fun validateSceneSize(sceneJson: String): String? {
    val bytes = sceneJson.toByteArray(Charsets.UTF_8).size
    if (bytes < 2) return "Scene payload is empty."
    if (bytes > MAX_CLOUD_SCENE_BYTES) {
      return "Project JSON (${bytes / 1024} KB) exceeds Firestore single-document cloud sync limit (700 KB). Reduce embedded mesh/texture size."
    }
    return null
  }

  fun saveOfflineQueue(context: Context, entries: List<OfflineQueueEntry>) {
    runCatching {
      File(context.filesDir, OFFLINE_QUEUE_FILE).writeText(serializeQueue(entries))
    }
  }

  fun loadOfflineQueue(context: Context): List<OfflineQueueEntry> {
    val f = File(context.filesDir, OFFLINE_QUEUE_FILE)
    if (!f.exists()) return emptyList()
    return deserializeQueue(runCatching { f.readText() }.getOrDefault("[]"))
  }

  fun serializeQueue(entries: List<OfflineQueueEntry>): String {
    val arr = JSONArray()
    entries.forEach { e ->
      arr.put(
        JSONObject().apply {
          put("id", e.id); put("projectId", e.projectId); put("projectName", e.projectName)
          put("baseVersion", e.baseVersion); put("checksum", e.checksum)
          put("summary", e.summary); put("sceneJson", e.sceneJson); put("queuedAt", e.queuedAt)
        },
      )
    }
    return arr.toString(2)
  }

  fun deserializeQueue(json: String): List<OfflineQueueEntry> = runCatching {
    val arr = JSONArray(json)
    (0 until arr.length()).map { i ->
      val o = arr.getJSONObject(i)
      OfflineQueueEntry(
        id = o.optString("id", "q_$i"),
        projectId = o.optString("projectId", ""),
        projectName = o.optString("projectName", "Project"),
        baseVersion = o.optLong("baseVersion", 1L),
        checksum = o.optString("checksum", ""),
        summary = o.optString("summary", "Offline edit"),
        sceneJson = o.optString("sceneJson", "{}"),
        queuedAt = o.optLong("queuedAt", System.currentTimeMillis()),
      )
    }
  }.getOrDefault(emptyList())
}

package com.example.engine.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp

enum class CollaboratorRole(val wireValue: String, val label: String) {
  OWNER("owner", "Owner"),
  EDITOR("editor", "Editor"),
  VIEWER("viewer", "Viewer");

  companion object {
    fun fromWire(raw: String?): CollaboratorRole =
      entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: VIEWER
  }
}

enum class ProjectVisibility(val wireValue: String, val label: String) {
  PRIVATE("private", "Private"),
  SHARED("shared", "Shared");

  companion object {
    fun fromWire(raw: String?): ProjectVisibility =
      entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: PRIVATE
  }
}

enum class InviteStatus(val wireValue: String, val label: String) {
  PENDING("pending", "Pending"),
  ACCEPTED("accepted", "Accepted"),
  DECLINED("declined", "Declined");

  companion object {
    fun fromWire(raw: String?): InviteStatus =
      entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: PENDING
  }
}

enum class SyncState(val label: String) {
  SIGNED_OUT("Signed Out"),
  OFFLINE("Offline (Local Mode)"),
  IDLE("Connected"),
  SYNCING("Syncing..."),
  SYNCED("Up to Date"),
  CONFLICT("Conflict Detected"),
  ERROR("Sync Error"),
}

@Keep
@IgnoreExtraProperties
data class CloudProjectDoc(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val name: String = "",
  val description: String = "",
  val sceneJson: String = "{}",
  val version: Long = 1L,
  val checksum: String = "",
  val visibility: String = "private",
  val memberUids: List<String> = emptyList(),
  val memberRoles: Map<String, String> = emptyMap(),
  val lastModifiedBy: String = "",
  val lastModifiedByName: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun roleFor(uid: String?): CollaboratorRole {
    if (uid.isNullOrBlank()) return CollaboratorRole.VIEWER
    if (ownerId == uid) return CollaboratorRole.OWNER
    return CollaboratorRole.fromWire(memberRoles[uid])
  }
}

@Keep
@IgnoreExtraProperties
data class CloudVersionDoc(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val memberUids: List<String> = emptyList(),
  val version: Long = 1L,
  val summary: String = "",
  val checksum: String = "",
  val sceneJson: String = "{}",
  val authorUid: String = "",
  val authorName: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudActivityDoc(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val memberUids: List<String> = emptyList(),
  val action: String = "",
  val detail: String = "",
  val actorUid: String = "",
  val actorName: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudInviteDoc(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val projectName: String = "",
  val inviterName: String = "",
  val inviteeEmail: String = "",
  val role: String = "viewer",
  val status: String = "pending",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudSharedAssetDoc(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val ownerName: String = "",
  val name: String = "",
  val category: String = "Material",
  val payloadJson: String = "{}",
  @get:PropertyName("isShared")
  @PropertyName("isShared")
  val isShared: Boolean = true,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class CloudConflict(
  val projectId: String,
  val projectName: String,
  val localBaseVersion: Long,
  val remoteVersion: Long,
  val localChecksum: String,
  val remoteChecksum: String,
  val remoteAuthorName: String,
  val localSceneJson: String,
  val remoteSceneJson: String,
)

data class OfflineQueueEntry(
  val id: String,
  val projectId: String,
  val projectName: String,
  val baseVersion: Long,
  val checksum: String,
  val summary: String,
  val sceneJson: String,
  val queuedAt: Long = System.currentTimeMillis(),
)

data class CloudUserSummary(
  val uid: String,
  val displayName: String,
  val email: String?,
  val photoUrl: String?,
)

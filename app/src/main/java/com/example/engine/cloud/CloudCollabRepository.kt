package com.example.engine.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Step 50 – Real Cloud Collaboration Repository backed by named Firestore database.
 *
 * All reads/writes require an authenticated Google user (via Credential Manager).
 * Uses `R.string.firestore_database_id` exclusively, never parameterless Firestore instance.
 */
class CloudCollabRepository(private val db: FirebaseFirestore) {

  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id),
    ),
  )

  private val auth = Firebase.auth

  private fun requireUser(): CloudUserSummary {
    val user = auth.currentUser
      ?: throw IllegalStateException("Please sign in with Google before accessing cloud collaboration.")
    return CloudUserSummary(
      uid = user.uid,
      displayName = (user.displayName?.ifBlank { null } ?: user.email?.substringBefore("@") ?: "Creator").take(80),
      email = user.email,
      photoUrl = user.photoUrl?.toString(),
    )
  }

  private fun isSafeId(id: String): Boolean = id.length in 1..128 && ID_REGEX.matches(id)

  companion object {
    private val ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")

    fun isNetworkAvailable(context: Context): Boolean {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
      val net = cm.activeNetwork ?: return false
      val caps = cm.getNetworkCapabilities(net) ?: return false
      return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
  }

  /** Upserts public display profile (no PII) and owner-only private email document. */
  suspend fun syncUserProfile(): Result<Unit> {
    val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
    return try {
      val user = requireUser()
      val pubRef = db.collection("users").document(user.uid)
      val existingPub = pubRef.get().await()
      if (!existingPub.exists()) {
        val pubMap = mutableMapOf<String, Any>(
          "userId" to user.uid,
          "displayName" to user.displayName,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        user.photoUrl?.take(500)?.let { pubMap["photoUrl"] = it }
        pubRef.set(pubMap).await()
      } else {
        val updateMap = mutableMapOf<String, Any>(
          "displayName" to user.displayName,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        user.photoUrl?.take(500)?.let { updateMap["photoUrl"] = it }
        pubRef.update(updateMap).await()
      }

      if (!user.email.isNullOrBlank()) {
        val privRef = pubRef.collection("private").document("info")
        val existingPriv = privRef.get().await()
        if (!existingPriv.exists()) {
          privRef.set(
            mapOf(
              "userId" to user.uid,
              "email" to user.email.take(254),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
        } else {
          privRef.update(
            mapOf(
              "email" to user.email.take(254),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  /** Real-time observation of all projects where the current user is in memberUids. */
  fun observeProjects(): Flow<List<CloudProjectDoc>> = flow {
    val user = requireUser()
    val path = "projects"
    emitAll(
      db.collection(path)
        .whereArrayContains("memberUids", user.uid)
        .snapshots()
        .map { snap ->
          snap.toObjects(CloudProjectDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
        }
        .catch { error ->
          val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
          if (fe == null && error is CancellationException) throw error
          if (auth.currentUser?.uid == user.uid) {
            handleFirestoreError(fe ?: error, OperationType.LIST, path)
          }
          throw error
        },
    )
  }

  fun observeVersions(projectId: String): Flow<List<CloudVersionDoc>> = flow {
    val user = requireUser()
    require(isSafeId(projectId)) { "Invalid project ID" }
    val path = "projects/$projectId/versions"
    emitAll(
      db.collection("projects").document(projectId).collection("versions")
        .whereArrayContains("memberUids", user.uid)
        .snapshots()
        .map { snap ->
          snap.toObjects(CloudVersionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.version }
        }
        .catch { error ->
          val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
          if (fe == null && error is CancellationException) throw error
          if (auth.currentUser?.uid == user.uid) handleFirestoreError(fe ?: error, OperationType.LIST, path)
          throw error
        },
    )
  }

  fun observeActivity(projectId: String): Flow<List<CloudActivityDoc>> = flow {
    val user = requireUser()
    require(isSafeId(projectId)) { "Invalid project ID" }
    val path = "projects/$projectId/activity"
    emitAll(
      db.collection("projects").document(projectId).collection("activity")
        .whereArrayContains("memberUids", user.uid)
        .snapshots()
        .map { snap ->
          snap.toObjects(CloudActivityDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
        }
        .catch { error ->
          val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
          if (fe == null && error is CancellationException) throw error
          if (auth.currentUser?.uid == user.uid) handleFirestoreError(fe ?: error, OperationType.LIST, path)
          throw error
        },
    )
  }

  fun observeSharedAssets(): Flow<List<CloudSharedAssetDoc>> = flow {
    val user = requireUser()
    val path = "sharedAssets"
    emitAll(
      db.collection(path)
        .whereEqualTo("isShared", true)
        .snapshots()
        .map { snap ->
          snap.toObjects(CloudSharedAssetDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
        }
        .catch { error ->
          val fe = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
          if (fe == null && error is CancellationException) throw error
          if (auth.currentUser?.uid == user.uid) handleFirestoreError(fe ?: error, OperationType.LIST, path)
          throw error
        },
    )
  }

  /** Creates a brand-new cloud project document + v1 snapshot + activity log entry. */
  suspend fun createCloudProject(
    name: String,
    description: String,
    sceneJson: String,
    visibility: ProjectVisibility = ProjectVisibility.PRIVATE,
  ): Result<CloudProjectDoc> {
    val projectId = "proj_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    val path = "projects/$projectId"
    return try {
      val user = requireUser()
      CloudConflictResolver.validateSceneSize(sceneJson)?.let { return Result.failure(IllegalArgumentException(it)) }
      val safeName = name.trim().ifBlank { "Untitled Cloud Project" }.take(100)
      val safeDesc = description.trim().take(500)
      val checksum = CloudConflictResolver.sha256(sceneJson)
      val docRef = db.collection("projects").document(projectId)
      val payload = mapOf(
        "ownerId" to user.uid,
        "name" to safeName,
        "description" to safeDesc,
        "sceneJson" to sceneJson,
        "version" to 1L,
        "checksum" to checksum,
        "visibility" to visibility.wireValue,
        "memberUids" to listOf(user.uid),
        "memberRoles" to mapOf(user.uid to CollaboratorRole.OWNER.wireValue),
        "lastModifiedBy" to user.uid,
        "lastModifiedByName" to user.displayName,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      docRef.set(payload).await()
      writeVersionSnapshot(projectId, user, listOf(user.uid), 1L, "Initial cloud upload", checksum, sceneJson)
      logActivity(projectId, user, listOf(user.uid), "PROJECT_CREATED", "Uploaded '$safeName' (v1)")
      val saved = docRef.get().await().toObject(CloudProjectDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        ?: CloudProjectDoc(id = projectId, ownerId = user.uid, name = safeName, version = 1L, checksum = checksum, memberUids = listOf(user.uid))
      Result.success(saved)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  /**
   * Uploads changes with optimistic conflict detection.
   * Returns `Success(Right(updatedVersion))` or `Success(Left(CloudConflict))` when remote is newer.
   */
  suspend fun pushProjectUpdate(
    projectId: String,
    sceneJson: String,
    baseVersion: Long,
    summary: String,
    forceOverwrite: Boolean = false,
  ): Result<Pair<Long?, CloudConflict?>> {
    val path = "projects/$projectId"
    return try {
      val user = requireUser()
      require(isSafeId(projectId)) { "Invalid project ID" }
      CloudConflictResolver.validateSceneSize(sceneJson)?.let { return Result.failure(IllegalArgumentException(it)) }
      val docRef = db.collection("projects").document(projectId)
      val snap = docRef.get().await()
      val remote = snap.toObject(CloudProjectDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        ?: return Result.failure(IllegalStateException("Cloud project no longer exists."))

      if (!forceOverwrite) {
        val conflict = CloudConflictResolver.detectConflict(projectId, remote.name, baseVersion, sceneJson, remote)
        if (conflict != null) return Result.success(null to conflict)
      }

      val nextVersion = remote.version + 1L
      val checksum = CloudConflictResolver.sha256(sceneJson)
      docRef.update(
        mapOf(
          "sceneJson" to sceneJson,
          "version" to nextVersion,
          "checksum" to checksum,
          "lastModifiedBy" to user.uid,
          "lastModifiedByName" to user.displayName,
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      writeVersionSnapshot(projectId, remoteOwner = remote.ownerId, members = remote.memberUids, author = user, version = nextVersion, summary = summary.take(200), checksum = checksum, sceneJson = sceneJson)
      logActivity(projectId, remoteOwner = remote.ownerId, members = remote.memberUids, actor = user, action = "VERSION_SAVED", detail = "v$nextVersion: ${summary.take(120)}")
      Result.success(nextVersion to null)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  /** Creates a pending collaborator invitation for a project owned by the current user. */
  suspend fun inviteCollaborator(
    project: CloudProjectDoc,
    inviteeEmail: String,
    role: CollaboratorRole,
  ): Result<Unit> {
    val cleanEmail = inviteeEmail.trim().lowercase()
    if (!cleanEmail.contains("@") || cleanEmail.length !in 5..254) {
      return Result.failure(IllegalArgumentException("Enter a valid collaborator email address."))
    }
    val inviteRole = if (role == CollaboratorRole.EDITOR) CollaboratorRole.EDITOR else CollaboratorRole.VIEWER
    val inviteId = "inv_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    val path = "projects/${project.id}/invites/$inviteId"
    return try {
      val user = requireUser()
      db.collection("projects").document(project.id).collection("invites").document(inviteId).set(
        mapOf(
          "ownerId" to user.uid,
          "projectName" to project.name.take(100),
          "inviterName" to user.displayName,
          "inviteeEmail" to cleanEmail,
          "role" to inviteRole.wireValue,
          "status" to InviteStatus.PENDING.wireValue,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      logActivity(project.id, user, project.memberUids, "INVITE_SENT", "Invited $cleanEmail as ${inviteRole.label}")
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  /** Updates project visibility (private/shared) for owners. */
  suspend fun setProjectVisibility(project: CloudProjectDoc, visibility: ProjectVisibility): Result<Unit> {
    val path = "projects/${project.id}"
    return try {
      val user = requireUser()
      db.collection("projects").document(project.id).update(
        mapOf(
          "visibility" to visibility.wireValue,
          "lastModifiedBy" to user.uid,
          "lastModifiedByName" to user.displayName,
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      logActivity(project.id, user, project.memberUids, "VISIBILITY_CHANGED", "Set visibility to ${visibility.label}")
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  /** Deletes a project owned by the current user. */
  suspend fun deleteCloudProject(projectId: String): Result<Unit> {
    val path = "projects/$projectId"
    return try {
      requireUser()
      require(isSafeId(projectId)) { "Invalid project ID" }
      db.collection("projects").document(projectId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  /** Publishes a reusable material or asset JSON snippet into the Shared Asset Library. */
  suspend fun publishSharedAsset(name: String, category: String, payloadJson: String): Result<Unit> {
    val assetId = "asset_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    val path = "sharedAssets/$assetId"
    return try {
      val user = requireUser()
      require(payloadJson.toByteArray(Charsets.UTF_8).size <= 240_000) { "Asset payload exceeds 240 KB limit." }
      db.collection("sharedAssets").document(assetId).set(
        mapOf(
          "ownerId" to user.uid,
          "ownerName" to user.displayName,
          "name" to name.trim().ifBlank { "Shared Asset" }.take(100),
          "category" to category.take(40),
          "payloadJson" to payloadJson,
          "isShared" to true,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  private suspend fun writeVersionSnapshot(
    projectId: String,
    author: CloudUserSummary,
    members: List<String>,
    version: Long,
    summary: String,
    checksum: String,
    sceneJson: String,
  ) = writeVersionSnapshot(projectId, author.uid, members, author, version, summary, checksum, sceneJson)

  private suspend fun writeVersionSnapshot(
    projectId: String,
    remoteOwner: String,
    members: List<String>,
    author: CloudUserSummary,
    version: Long,
    summary: String,
    checksum: String,
    sceneJson: String,
  ) {
    val verId = "v_${version}_${UUID.randomUUID().toString().take(8)}"
    db.collection("projects").document(projectId).collection("versions").document(verId).set(
      mapOf(
        "ownerId" to remoteOwner,
        "memberUids" to members,
        "version" to version,
        "summary" to summary.ifBlank { "Snapshot v$version" }.take(200),
        "checksum" to checksum,
        "sceneJson" to sceneJson,
        "authorUid" to author.uid,
        "authorName" to author.displayName,
        "createdAt" to FieldValue.serverTimestamp(),
      ),
    ).await()
  }

  private suspend fun logActivity(
    projectId: String,
    actor: CloudUserSummary,
    members: List<String>,
    action: String,
    detail: String,
  ) = logActivity(projectId, actor.uid, members, actor, action, detail)

  private suspend fun logActivity(
    projectId: String,
    remoteOwner: String,
    members: List<String>,
    actor: CloudUserSummary,
    action: String,
    detail: String,
  ) {
    val actId = "act_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    runCatching {
      db.collection("projects").document(projectId).collection("activity").document(actId).set(
        mapOf(
          "ownerId" to remoteOwner,
          "memberUids" to members,
          "action" to action.take(60),
          "detail" to detail.take(300),
          "actorUid" to actor.uid,
          "actorName" to actor.displayName,
          "createdAt" to FieldValue.serverTimestamp(),
        ),
      ).await()
    }
  }
}

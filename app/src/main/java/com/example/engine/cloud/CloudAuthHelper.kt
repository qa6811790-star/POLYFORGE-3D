package com.example.engine.cloud

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Unwraps Compose ContextThemeWrapper/ContextWrapper chains to the hosting Activity.
 */
tailrec fun Context?.findHostActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findHostActivity()
  else -> null
}

/**
 * Jetpack Credential Manager Google Sign-In helper for Step 50 Cloud Collaboration.
 * - Uses GetSignInWithGoogleOption exclusively for interactive sign-in (one option per request).
 * - Uses GetGoogleIdOption exclusively for silent startup checks (one option per request).
 * - Never calls signInAnonymously() or signInWithEmailAndPassword().
 */
object CloudAuthHelper {

  fun currentUserSummary(): CloudUserSummary? {
    val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return null
    return CloudUserSummary(
      uid = user.uid,
      displayName = user.displayName?.ifBlank { null } ?: user.email?.substringBefore("@") ?: "Creator",
      email = user.email,
      photoUrl = user.photoUrl?.toString(),
    )
  }

  fun attemptSilentSignIn(
    context: Context,
    scope: CoroutineScope,
    onSuccess: (CloudUserSummary) -> Unit,
    onUnauthenticated: () -> Unit,
  ) {
    currentUserSummary()?.let { onSuccess(it); return }
    val activity = context.findHostActivity() ?: run { onUnauthenticated(); return }
    val clientId = try {
      context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
      onUnauthenticated()
      return
    }
    val credentialManager = CredentialManager.create(context)
    val googleIdOption = GetGoogleIdOption.Builder()
      .setFilterByAuthorizedAccounts(true)
      .setServerClientId(clientId)
      .setAutoSelectEnabled(true)
      .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
    scope.launch {
      try {
        val cred = credentialManager.getCredential(activity, request).credential
        if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
          val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
          Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
          currentUserSummary()?.let(onSuccess) ?: onUnauthenticated()
        } else {
          onUnauthenticated()
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        onUnauthenticated()
      }
    }
  }

  fun launchGoogleSignIn(
    context: Context,
    scope: CoroutineScope,
    onSuccess: (CloudUserSummary) -> Unit,
    onCancelled: () -> Unit,
    onError: (String) -> Unit,
  ) {
    val activity = context.findHostActivity() ?: run {
      onError("Unable to launch Google Sign-In without an Activity context.")
      return
    }
    val clientId = try {
      context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
      onError("Google Sign-In configuration missing: default_web_client_id not found.")
      return
    }
    val credentialManager = CredentialManager.create(context)
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
    scope.launch {
      try {
        val cred = credentialManager.getCredential(activity, request).credential
        if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
          val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
          Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
          currentUserSummary()?.let(onSuccess) ?: onError("Sign-in succeeded but no user profile was returned.")
        } else {
          onError("Unexpected credential type received.")
        }
      } catch (e: GetCredentialCancellationException) {
        Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
        onCancelled()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e("Auth", "Google Sign-In failed", e)
        onError(e.localizedMessage ?: "Google Sign-In failed.")
      }
    }
  }

  fun signOut(
    context: Context,
    scope: CoroutineScope,
    onBeforeAuthSignOut: () -> Unit = {},
    onComplete: () -> Unit = {},
  ) {
    val credentialManager = CredentialManager.create(context)
    scope.launch {
      withContext(NonCancellable) {
        onBeforeAuthSignOut()
        try {
          credentialManager.clearCredentialState(ClearCredentialStateRequest())
        } catch (e: Exception) {
          Log.w("Auth", "Failed to clear credential state: ${e.message}")
        } finally {
          runCatching { Firebase.auth.signOut() }
          onComplete()
        }
      }
    }
  }
}

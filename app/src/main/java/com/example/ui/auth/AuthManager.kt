package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCustomException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun resolveWebClientId(context: Context): String? {
    return try {
        context.getString(R.string.default_web_client_id).trim().takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    }
}

private suspend fun finishFirebaseGoogleSignIn(
    credential: androidx.credentials.Credential,
    onAuthSuccess: () -> Unit,
    onAuthError: (String, Boolean) -> Unit
) {
    if (credential is CustomCredential && credential.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
    } else {
        onAuthError("Unexpected credential type returned by Google.", true)
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = resolveWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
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

/**
 * Primary interactive Google Sign-In using Jetpack Credential Manager.
 * Uses exactly ONE option per GetCredentialRequest (Android API 36 safe).
 * If GetSignInWithGoogleOption throws NoCredentialException / UnsupportedException,
 * tries a separate GetGoogleIdOption(filterByAuthorizedAccounts = false) request.
 * On configuration/SHA-1 errors, exposes clear guidance and enables the browser OAuth fallback.
 */
fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (message: String, showBrowserFallback: Boolean) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context.", false)
        return
    }
    val clientId = resolveWebClientId(context) ?: run {
        onAuthError(
            "Google Sign-In configuration missing (default_web_client_id). You can retry using Browser Sign-In below.",
            true
        )
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, primaryRequest).credential
            finishFirebaseGoogleSignIn(cred, onAuthSuccess, onAuthError)
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.w("Auth", "Primary GetSignInWithGoogleOption returned NoCredentialException; trying GetGoogleIdOption fallback", e)
            tryGoogleIdFallback(activity, credentialManager, clientId, onAuthSuccess, onAuthError, onAuthCancelled)
        } catch (e: GetCredentialUnsupportedException) {
            Log.w("Auth", "GetSignInWithGoogleOption unsupported; trying GetGoogleIdOption fallback", e)
            tryGoogleIdFallback(activity, credentialManager, clientId, onAuthSuccess, onAuthError, onAuthCancelled)
        } catch (e: GetCredentialInterruptedException) {
            Log.w("Auth", "Google Sign-In interrupted", e)
            onAuthError("Sign-in was interrupted. Please tap Sign in with Google again.", false)
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.e("Auth", "Credential Manager provider configuration error", e)
            onAuthError(
                "Google Play Services sign-in is unavailable on this device. Tap 'Sign in with Browser' below.",
                true
            )
        } catch (e: GetCredentialCustomException) {
            Log.e("Auth", "Custom credential error for ${context.packageName}: ${e.type} - ${e.message}", e)
            onAuthError(formatConfigMismatchMessage(context.packageName, e), true)
        } catch (e: FirebaseAuthException) {
            Log.e("Auth", "Firebase Auth rejected Google credential: ${e.errorCode}", e)
            onAuthError("Authentication error (${e.errorCode}). Please try again or use Browser Sign-In.", true)
        } catch (e: GetCredentialException) {
            Log.e("Auth", "Credential Manager error for ${context.packageName}: ${e.type} - ${e.message}", e)
            onAuthError(formatConfigMismatchMessage(context.packageName, e), true)
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed for ${context.packageName}", e)
            onAuthError(e.localizedMessage ?: "Sign-in failed. Try Browser Sign-In below.", true)
        }
    }
}

private suspend fun tryGoogleIdFallback(
    activity: Activity,
    credentialManager: CredentialManager,
    clientId: String,
    onAuthSuccess: () -> Unit,
    onAuthError: (String, Boolean) -> Unit,
    onAuthCancelled: () -> Unit
) {
    val fallbackOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(false)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(false)
        .build()
    val fallbackRequest = GetCredentialRequest.Builder()
        .addCredentialOption(fallbackOption)
        .build()
    try {
        val cred = credentialManager.getCredential(activity, fallbackRequest).credential
        finishFirebaseGoogleSignIn(cred, onAuthSuccess, onAuthError)
    } catch (e: GetCredentialCancellationException) {
        Log.w("Auth", "Fallback Google ID flow cancelled: ${e.message}", e)
        onAuthCancelled()
    } catch (e: CancellationException) {
        throw e
    } catch (e: NoCredentialException) {
        Log.w("Auth", "No Google credential matched package ${activity.packageName}", e)
        onAuthError(
            "No matching Google credential found for ${activity.packageName}. Make sure a Google account is signed in on this device, or tap 'Sign in with Browser' below.",
            true
        )
    } catch (e: Exception) {
        Log.e("Auth", "Fallback Google ID sign-in failed for ${activity.packageName}", e)
        onAuthError(formatConfigMismatchMessage(activity.packageName, e), true)
    }
}

/**
 * Genuine Firebase Auth Google OAuth browser flow (Custom Tab).
 * Works cleanly on companion package IDs (com.umboni.initiator / com.umboni.receiver)
 * and devices where Credential Manager cannot match an Android SHA-1 OAuth client yet.
 */
fun onGoogleBrowserSignInClicked(
    context: Context,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to open browser sign-in without an Activity context.")
        return
    }
    val provider = OAuthProvider.newBuilder("google.com")
        .addCustomParameter("prompt", "select_account")
        .build()
    scope.launch {
        try {
            val pending = Firebase.auth.pendingAuthResult
            val result = if (pending != null) {
                pending.await()
            } else {
                Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
            }
            if (result.user != null) {
                onAuthSuccess()
            } else {
                onAuthError("Browser sign-in did not return a user account.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            if (e.errorCode == "ERROR_WEB_CONTEXT_CANCELED") {
                Log.w("Auth", "Browser sign-in cancelled by user")
                onAuthCancelled()
            } else {
                Log.e("Auth", "Browser Google Sign-In failed: ${e.errorCode}", e)
                onAuthError("Browser sign-in failed (${e.errorCode}): ${e.localizedMessage ?: "Please try again."}")
            }
        } catch (e: Exception) {
            Log.e("Auth", "Browser Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Browser sign-in failed. Please try again.")
        }
    }
}

private fun formatConfigMismatchMessage(packageName: String, error: Exception): String {
    val msg = error.localizedMessage.orEmpty()
    val isDevConfigIssue = msg.contains("28444") ||
        msg.contains("10:") ||
        msg.contains("developer", ignoreCase = true) ||
        msg.contains("signature", ignoreCase = true) ||
        msg.contains("mismatch", ignoreCase = true)
    return if (isDevConfigIssue) {
        "Google Play Services requires '$packageName' + its SHA-1 registered in Firebase Console. Tap 'Sign in with Browser' below to sign in right away."
    } else {
        "Google Sign-In failed (${msg.ifBlank { error.javaClass.simpleName }}). Tap 'Sign in with Browser' below to sign in."
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onBeforeSignOut: () -> Unit = {},
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            onBeforeSignOut()
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

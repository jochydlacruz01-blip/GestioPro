package com.gestiopro.app.auth

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.CustomCredential
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Exchanges a Google Credential Manager ID token for a Firebase Auth session.
 *
 * The OAuth Web client ID is supplied by the app configuration at runtime; it is
 * intentionally not embedded here. This class establishes identity only. It does
 * not verify Play purchases, grant subscription entitlements, or unlock paid features.
 */
class FirebaseGoogleAuthenticator(
    private val credentialManager: CredentialManager,
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    suspend fun signIn(
        activity: Activity,
        serverClientId: String
    ): FirebaseUser {
        require(serverClientId.isNotBlank()) { "Google server client ID is not configured." }

        // First try the account chooser flow. Do not restrict it to accounts that
        // previously authorized this app: first-time Demo registration must work.
        val accountChooserOption = GetGoogleIdOption.Builder()
            .setServerClientId(serverClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
        val accountChooserRequest = GetCredentialRequest.Builder()
            .addCredentialOption(accountChooserOption)
            .build()

        // Some devices/providers return NoCredentialException for the account
        // chooser even when a Google account exists on the device. Fall back to
        // Google's explicit sign-in flow so the user can choose/add an account.
        val credential = try {
            credentialManager.getCredential(
                context = activity,
                request = accountChooserRequest
            ).credential
        } catch (_: NoCredentialException) {
            // This API takes the server client ID in its constructor (unlike
            // GetGoogleIdOption.Builder, which exposes setServerClientId()).
            val explicitSignInOption = GetSignInWithGoogleOption.Builder(serverClientId)
                .build()
            val explicitSignInRequest = GetCredentialRequest.Builder()
                .addCredentialOption(explicitSignInOption)
                .build()
            credentialManager.getCredential(
                context = activity,
                request = explicitSignInRequest
            ).credential
        }

        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            throw IllegalStateException("Google did not return a supported ID-token credential.")
        }

        val googleToken = GoogleIdTokenCredential.createFrom(credential.data)
        val firebaseCredential = GoogleAuthProvider.getCredential(googleToken.idToken, null)
        return firebaseAuth.signInWithCredential(firebaseCredential).awaitResult().user
            ?: throw IllegalStateException("Firebase Auth completed without a user.")
    }

    suspend fun signOut() {
        firebaseAuth.signOut()
    }
}

private suspend fun <T> Task<T>.awaitResult(): T =
    suspendCancellableCoroutine { continuation ->
        addOnCompleteListener { completed ->
            if (!continuation.isActive) return@addOnCompleteListener
            if (completed.isSuccessful) {
                continuation.resume(completed.result)
            } else {
                continuation.resumeWithException(
                    completed.exception ?: IllegalStateException("Authentication task failed.")
                )
            }
        }
    }

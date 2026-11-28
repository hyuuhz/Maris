package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "Auth"
private const val AUTH_PREFS_NAME = "para_mari_auth_prefs"
private const val KEY_HAS_PREVIOUS_LOGIN = "has_previous_login"
private const val KEY_EXPLICIT_SIGN_OUT = "explicit_sign_out"
private const val KEY_LAST_UID = "last_user_uid"

object AuthPreferences {
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(AUTH_PREFS_NAME, Context.MODE_PRIVATE)

    fun hasPreviousLogin(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HAS_PREVIOUS_LOGIN, false)

    fun wasExplicitlySignedOut(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EXPLICIT_SIGN_OUT, false)

    fun markSignedIn(context: Context, uid: String? = null) {
        prefs(context).edit {
            putBoolean(KEY_HAS_PREVIOUS_LOGIN, true)
            putBoolean(KEY_EXPLICIT_SIGN_OUT, false)
            if (!uid.isNullOrBlank()) {
                putString(KEY_LAST_UID, uid)
            }
        }
    }

    fun markExplicitSignOut(context: Context) {
        prefs(context).edit {
            putBoolean(KEY_EXPLICIT_SIGN_OUT, true)
        }
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit
) {
    val existingUser = Firebase.auth.currentUser
    if (existingUser != null) {
        AuthPreferences.markSignedIn(context, existingUser.uid)
        onAuthSuccess()
        return
    }

    if (AuthPreferences.wasExplicitlySignedOut(context)) {
        onUnauthenticated()
        return
    }

    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }

    val credentialContext: Context = (context as? Activity) ?: context
    val authorizedRequest = GetCredentialRequest.Builder()
        .addCredentialOption(
            GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
        )
        .build()

    scope.launch {
        try {
            val cred = try {
                withTimeoutOrNull(4_500L) {
                    credentialManager.getCredential(credentialContext, authorizedRequest)
                }?.credential
            } catch (_: NoCredentialException) {
                if (AuthPreferences.hasPreviousLogin(context)) {
                    val returningRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(
                            GetGoogleIdOption.Builder()
                                .setFilterByAuthorizedAccounts(false)
                                .setServerClientId(clientId)
                                .setAutoSelectEnabled(true)
                                .build()
                        )
                        .build()
                    withTimeoutOrNull(6_000L) {
                        credentialManager.getCredential(credentialContext, returningRequest)
                    }?.credential
                } else {
                    null
                }
            }

            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                AuthPreferences.markSignedIn(context, authResult.user?.uid)
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: GetCredentialCancellationException) {
            onUnauthenticated()
        } catch (_: NoCredentialException) {
            onUnauthenticated()
        } catch (_: GetCredentialException) {
            onUnauthenticated()
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onAuthCancelled: () -> Unit
) {
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Configuração de login Google ausente (default_web_client_id).")
        return
    }

    val activity = context as? Activity
    if (activity == null) {
        onAuthError("Contexto inválido para exibir o seletor de conta Google.")
        return
    }

    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    // Single option per GetCredentialRequest
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                AuthPreferences.markSignedIn(context, authResult.user?.uid)
                onAuthSuccess()
            } else {
                onAuthError("Tipo de credencial inesperado.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credentials available on device: ${e.message}", e)
            onAuthError("Nenhuma conta Google encontrada neste celular. Adicione uma conta Google nas configurações do aparelho.")
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Google CredentialManager failed", e)
            onAuthError(e.localizedMessage ?: "Não foi possível abrir o login com o Google.")
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Não foi possível entrar com o Google.")
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    context: Context? = null,
    onSignOutComplete: () -> Unit = {}
) {
    context?.let { AuthPreferences.markExplicitSignOut(it) }
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

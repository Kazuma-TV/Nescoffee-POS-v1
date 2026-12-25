package com.example.data.backup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

sealed interface FirebaseSignInOutcome {
    data class Success(val user: FirebaseUser) : FirebaseSignInOutcome
    data object Cancelled : FirebaseSignInOutcome
    data class Error(val message: String) : FirebaseSignInOutcome
}

class FirebaseAuthHelper(private val context: Context) {

    private val auth: FirebaseAuth by lazy { Firebase.auth }
    private val credentialManager: CredentialManager by lazy { CredentialManager.create(context) }

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    suspend fun forceRefreshIdToken(): Result<String?> {
        val user = auth.currentUser
            ?: return Result.failure(NotSignedInException())
        return try {
            val tokenResult = user.getIdToken(true).await()
            Result.success(tokenResult.token)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    suspend fun signInWithGoogle(activityContext: Context): FirebaseSignInOutcome {
        if (!isNetworkAvailable()) {
            return FirebaseSignInOutcome.Error("Tidak ada koneksi internet")
        }
        val activity = activityContext.findActivity()
            ?: return FirebaseSignInOutcome.Error("Tidak dapat membuka dialog akun Google")

        val webClientId = context.getString(R.string.default_web_client_id).trim()
        if (webClientId.isEmpty()) {
            return FirebaseSignInOutcome.Error("Konfigurasi Google Sign-In belum lengkap")
        }

        val option = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        return try {
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleId = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleId.idToken, null)
                val authResult = auth.signInWithCredential(firebaseCred).await()
                val user = authResult.user
                    ?: return FirebaseSignInOutcome.Error("Gagal masuk akun Google")
                FirebaseSignInOutcome.Success(user)
            } else {
                FirebaseSignInOutcome.Error("Kredensial Google tidak valid")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(
                "FirebaseAuthHelper",
                "Google Sign-In cancelled (check registered SHA-1/SHA-256 or user dismissal)",
                e
            )
            FirebaseSignInOutcome.Cancelled
        } catch (e: GetCredentialException) {
            Log.e("FirebaseAuthHelper", "Credential Manager error", e)
            FirebaseSignInOutcome.Error("Gagal masuk akun Google: ${e.message ?: "coba lagi"}")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("FirebaseAuthHelper", "Firebase Google sign-in error", e)
            FirebaseSignInOutcome.Error(FirestoreErrorHandler.mapToIndonesianMessage(e))
        }
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            auth.signOut()
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }

    private tailrec fun Context?.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

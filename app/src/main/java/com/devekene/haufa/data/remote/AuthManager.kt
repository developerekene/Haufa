package com.devekene.haufa.data.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.devekene.haufa.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    val existingUser = runCatching { Firebase.auth.currentUser }.getOrNull()
    if (existingUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = runCatching {
        context.getString(R.string.default_web_client_id)
    }.getOrNull()?.trim()
    if (clientId.isNullOrEmpty()) {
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
            val cred = credentialManager.getCredential(context, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val clientId = runCatching {
        context.getString(R.string.default_web_client_id)
    }.getOrNull()?.trim()
    if (clientId.isNullOrEmpty()) {
        onAuthError("Google Sign-In is not configured: enable Google provider in Firebase Console and update app/google-services.json, or verify with your Phone Number below.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val activity = context.findActivity()
            if (activity == null) {
                onAuthError("Activity context required for Google Sign-In")
                return@launch
            }
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Sign in failed")
        }
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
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

sealed interface PhoneVerificationState {
    data object Idle : PhoneVerificationState
    data object SendingCode : PhoneVerificationState
    data class CodeSent(
        val verificationId: String,
        val resendToken: PhoneAuthProvider.ForceResendingToken?
    ) : PhoneVerificationState
    data object VerifyingOtp : PhoneVerificationState
    data object Verified : PhoneVerificationState
    data class Error(val message: String) : PhoneVerificationState
}

/**
 * Firebase Phone Authentication helper implementing the official Android Phone Auth flow
 * (`PhoneAuthOptions` + `PhoneAuthProvider.OnVerificationStateChangedCallbacks` + OTP verification).
 */
object PhoneAuthHelper {

    fun startPhoneVerification(
        activity: Activity,
        phoneNumber: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onStateChanged: (PhoneVerificationState) -> Unit,
        onAutoSignedIn: () -> Unit
    ) {
        val cleaned = phoneNumber.trim()
        if (!cleaned.startsWith("+") || cleaned.length < 8) {
            onStateChanged(PhoneVerificationState.Error("Enter phone number with country code, e.g. +15551234567"))
            return
        }
        onStateChanged(PhoneVerificationState.SendingCode)

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                Firebase.auth.signInWithCredential(credential)
                    .addOnSuccessListener {
                        onStateChanged(PhoneVerificationState.Verified)
                        onAutoSignedIn()
                    }
                    .addOnFailureListener { e ->
                        onStateChanged(PhoneVerificationState.Error(e.localizedMessage ?: "Auto verification failed"))
                    }
            }

            override fun onVerificationFailed(e: FirebaseException) {
                val raw = "${(e as? FirebaseAuthException)?.errorCode.orEmpty()} ${e.message.orEmpty()}"
                val hint = when {
                    raw.contains("BILLING_NOT_ENABLED", ignoreCase = true) ||
                        raw.contains("17499") -> {
                        "Live SMS OTP requires Firebase Blaze billing. For free testing, add a Test Phone Number & code in Firebase Console > Authentication > Sign-in method > Phone."
                    }
                    raw.contains("INVALID_CERT_HASH", ignoreCase = true) ||
                        raw.contains("APP_NOT_AUTHORIZED", ignoreCase = true) -> {
                        "App SHA-1/SHA-256 certificate is not registered in Firebase Console Project Settings for com.devekene.haufa."
                    }
                    raw.contains("OPERATION_NOT_ALLOWED", ignoreCase = true) ||
                        raw.contains("17006") -> {
                        "Phone Sign-In is disabled in Firebase Console. Enable Phone under Authentication > Sign-in method."
                    }
                    raw.contains("TOO_MANY_REQUESTS", ignoreCase = true) ||
                        raw.contains("QUOTA_EXCEEDED", ignoreCase = true) -> {
                        "SMS quota exceeded for this number. Wait a few minutes or use a Firebase Test Phone Number."
                    }
                    raw.contains("canceled by the user", ignoreCase = true) ||
                        raw.contains("CAPTCHA_CHECK_FAILED", ignoreCase = true) ||
                        raw.contains("MISSING_CLIENT_IDENTIFIER", ignoreCase = true) ||
                        raw.contains("17048") ||
                        raw.contains("RECAPTCHA", ignoreCase = true) ||
                        raw.contains("Integrity API", ignoreCase = true) -> {
                        "Verification check was canceled or Play Store integrity is unavailable on this device. Let the browser check finish when prompted, update Google Play Store, or sign in with Google above."
                    }
                    else -> {
                        e.localizedMessage ?: "Phone verification failed. Check Firebase Console settings."
                    }
                }
                onStateChanged(PhoneVerificationState.Error(hint))
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                onStateChanged(PhoneVerificationState.CodeSent(verificationId, token))
            }
        }

        runCatching {
            val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
                .setPhoneNumber(cleaned)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(callbacks)
            if (resendToken != null) {
                builder.setForceResendingToken(resendToken)
            }
            PhoneAuthProvider.verifyPhoneNumber(builder.build())
        }.onFailure { e ->
            onStateChanged(PhoneVerificationState.Error(e.localizedMessage ?: "Unable to start phone verification"))
        }
    }

    suspend fun verifyOtpCode(
        verificationId: String,
        otpCode: String
    ): Result<Unit> {
        return try {
            val credential = PhoneAuthProvider.getCredential(verificationId, otpCode.trim())
            Firebase.auth.signInWithCredential(credential).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

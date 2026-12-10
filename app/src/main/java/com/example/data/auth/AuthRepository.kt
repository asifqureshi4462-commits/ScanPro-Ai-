package com.example.data.auth

import android.app.Activity
import android.util.Patterns
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class UserProfile(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String? = null,
    val isPremium: Boolean = false,
    val cloudUsageBytes: Long = 0L,
    val storageLimitBytes: Long = 5_000_000_000L // 5 GB free tier
)

/**
 * Handles authentication against Firebase.
 *
 * Fail-closed: If Firebase is not configured (no app/google-services.json)
 * or a Firebase call fails, the user is NOT silently logged in.
 */
class AuthRepository {

    private val _currentUser = MutableStateFlow<UserProfile?>(null)
    val currentUser: StateFlow<UserProfile?> = _currentUser.asStateFlow()

    // Holds the verification ID between sendOtp() and verifyOtp()
    private var pendingVerificationId: String? = null
    private var resendToken: PhoneAuthProvider.ForceResendingToken? = null

    init {
        // Restore an already signed-in Firebase user when the app starts.
        getAuth()?.currentUser?.let { publishUser(it) }
    }

    private fun getAuth(): FirebaseAuth? = try {
        FirebaseAuth.getInstance()
    } catch (e: Exception) {
        null
    }

    private fun isValidEmail(email: String): Boolean =
        Patterns.EMAIL_ADDRESS.matcher(email).matches()

    private fun firebaseUnavailableMessage() =
        "Sign-in service is not configured yet (missing google-services.json). " +
            "Add your Firebase config to app/ to enable real accounts, or continue as Guest."

    fun loginWithEmail(email: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val cleanEmail = email.trim()
        if (!isValidEmail(cleanEmail)) {
            onError("Please enter a valid email address.")
            return
        }
        if (pass.length < 6) {
            onError("Password must be at least 6 characters.")
            return
        }
        val auth = getAuth()
        if (auth == null) {
            onError(firebaseUnavailableMessage())
            return
        }
        auth.signInWithEmailAndPassword(cleanEmail, pass)
            .addOnSuccessListener { authResult ->
                val user = authResult.user
                if (user == null) {
                    onError("Login failed: no user returned.")
                    return@addOnSuccessListener
                }
                publishUser(user, fallbackEmail = cleanEmail)
                onSuccess()
            }
            .addOnFailureListener { e ->
                onError(e.message ?: "Login failed. Please check your credentials and try again.")
            }
    }

    fun signupWithEmail(name: String, email: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val cleanName = name.trim()
        val cleanEmail = email.trim()
        if (cleanName.isBlank()) {
            onError("Please enter your name.")
            return
        }
        if (!isValidEmail(cleanEmail)) {
            onError("Please enter a valid email address.")
            return
        }
        if (pass.length < 6) {
            onError("Password must be at least 6 characters.")
            return
        }
        val auth = getAuth()
        if (auth == null) {
            onError(firebaseUnavailableMessage())
            return
        }
        auth.createUserWithEmailAndPassword(cleanEmail, pass)
            .addOnSuccessListener { authResult ->
                val user = authResult.user
                if (user == null) {
                    onError("Signup failed: no user created.")
                    return@addOnSuccessListener
                }
                val profileUpdates = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName)
                    .build()
                user.updateProfile(profileUpdates)
                    .addOnCompleteListener {
                        _currentUser.value = UserProfile(
                            uid = user.uid,
                            displayName = cleanName,
                            email = user.email ?: cleanEmail,
                            photoUrl = user.photoUrl?.toString(),
                            isPremium = false
                        )
                        onSuccess()
                    }
            }
            .addOnFailureListener { e ->
                onError(e.message ?: "Could not create account. Please try again.")
            }
    }

    fun sendPasswordReset(email: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val cleanEmail = email.trim()
        if (!isValidEmail(cleanEmail)) {
            onError("Please enter a valid email address.")
            return
        }
        val auth = getAuth()
        if (auth == null) {
            onError(firebaseUnavailableMessage())
            return
        }
        auth.sendPasswordResetEmail(cleanEmail)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e ->
                onError(e.message ?: "Could not send reset email. Please try again.")
            }
    }

    /**
     * Google Sign-In using Credential Manager + Firebase Authentication.
     *
     * Requires, in the Firebase console: Google provider enabled, and the
     * app's SHA-1 added (then re-download google-services.json into app/).
     *
     * Returns null on success, or a user-readable error message.
     */
    suspend fun signInWithGoogle(activity: Activity): String? {
        val auth = getAuth() ?: return firebaseUnavailableMessage()

        val resId = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        if (resId == 0) {
            return "Google Sign-In is not configured (default_web_client_id missing). " +
                "Check that app/google-services.json contains a web OAuth client."
        }
        val webClientId = activity.getString(resId)

        return try {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()

            val response = CredentialManager.create(activity).getCredential(activity, request)
            val credential = response.credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                return "Unexpected credential type returned. Please try again."
            }

            val googleToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val firebaseCredential = GoogleAuthProvider.getCredential(googleToken, null)
            val authResult = auth.signInWithCredential(firebaseCredential).awaitTask()
            val user = authResult.user ?: return "Google sign-in failed: no user returned."
            publishUser(user)
            null
        } catch (e: GetCredentialCancellationException) {
            "Google sign-in was cancelled."
        } catch (e: NoCredentialException) {
            "No Google account found on this device. Add a Google account and try again."
        } catch (e: GetCredentialException) {
            e.message ?: "Google sign-in failed. Make sure SHA-1 & Google sign-in are enabled in Firebase Console."
        } catch (e: GoogleIdTokenParsingException) {
            "Could not read the Google account token. Please try again."
        } catch (e: Exception) {
            e.message ?: "Google sign-in failed. Please try again."
        }
    }

    private fun publishUser(user: FirebaseUser, fallbackEmail: String = "") {
        val resolvedEmail = user.email?.takeIf { it.isNotBlank() }
            ?: fallbackEmail.takeIf { it.isNotBlank() }
            ?: user.phoneNumber?.let { "$it@scanpro.ai" }
            ?: ""
        val resolvedName = user.displayName?.takeIf { it.isNotBlank() }
            ?: resolvedEmail.substringBefore("@").takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() }
            ?: user.phoneNumber?.let { "User ($it)" }
            ?: "User"

        _currentUser.value = UserProfile(
            uid = user.uid,
            displayName = resolvedName,
            email = resolvedEmail,
            photoUrl = user.photoUrl?.toString(),
            isPremium = false
        )
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
        addOnFailureListener { e -> if (cont.isActive) cont.resumeWith(Result.failure(e)) }
        addOnCanceledListener { cont.cancel() }
    }

    fun loginAsGuest() {
        _currentUser.value = UserProfile(
            uid = "guest_${System.currentTimeMillis()}",
            displayName = "Guest User",
            email = "guest@scanpro.ai",
            isPremium = false
        )
    }

    fun sendOtp(
        phone: String,
        activity: Activity,
        onCodeSent: () -> Unit,
        onAutoVerified: () -> Unit,
        onError: (String) -> Unit
    ) {
        val auth = getAuth()
        if (auth == null) {
            onError(firebaseUnavailableMessage())
            return
        }
        val cleanPhone = phone.trim().replace(" ", "")
        if (!cleanPhone.startsWith("+") || cleanPhone.length < 10) {
            onError("Please enter phone number with country code (e.g. +919876543210).")
            return
        }
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                signInWithPhoneCredential(credential, onAutoVerified, onError)
            }

            override fun onVerificationFailed(e: com.google.firebase.FirebaseException) {
                onError(e.message ?: "Phone verification failed.")
            }

            override fun onCodeSent(verificationId: String, token: PhoneAuthProvider.ForceResendingToken) {
                pendingVerificationId = verificationId
                resendToken = token
                onCodeSent()
            }
        }

        val options = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(cleanPhone)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
            .build()
        PhoneAuthProvider.verifyPhoneNumber(options)
    }

    fun verifyOtp(phone: String, otp: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val auth = getAuth()
        if (auth == null) {
            onError(firebaseUnavailableMessage())
            return
        }
        val verificationId = pendingVerificationId
        if (verificationId == null) {
            onError("Please request an OTP code first.")
            return
        }
        val cleanOtp = otp.trim()
        if (cleanOtp.length < 6) {
            onError("Please enter the 6-digit verification code.")
            return
        }
        val credential = PhoneAuthProvider.getCredential(verificationId, cleanOtp)
        signInWithPhoneCredential(credential, onSuccess, onError)
    }

    fun resetOtpState() {
        pendingVerificationId = null
        resendToken = null
    }

    private fun signInWithPhoneCredential(
        credential: PhoneAuthCredential,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val auth = getAuth() ?: run {
            onError(firebaseUnavailableMessage())
            return
        }
        auth.signInWithCredential(credential)
            .addOnSuccessListener { authResult ->
                val user = authResult.user
                if (user == null) {
                    onError("Verification failed: no user returned.")
                    return@addOnSuccessListener
                }
                publishUser(user)
                pendingVerificationId = null
                onSuccess()
            }
            .addOnFailureListener { e ->
                onError(e.message ?: "Invalid or expired code. Please try again.")
            }
    }

    fun logout() {
        getAuth()?.signOut()
        pendingVerificationId = null
        resendToken = null
        _currentUser.value = null
    }

    fun upgradeToPremium() {
        _currentUser.value = _currentUser.value?.copy(
            isPremium = true,
            storageLimitBytes = 100_000_000_000L // 100 GB
        )
    }
}

package app.unbuilt.sync

import android.content.Context
import android.content.Intent
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import app.unbuilt.BuildConfig
import app.unbuilt.data.settings.AppSettings
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.providers.builtin.OTP
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Where the Supabase project lives. Settings overrides win over build-time values. */
data class CloudConfig(val url: String, val anonKey: String, val googleWebClientId: String) {
    companion object {
        fun from(s: AppSettings): CloudConfig? {
            val url = s.supabaseUrl.ifBlank { BuildConfig.SUPABASE_URL }.trim().trimEnd('/')
            val key = s.supabaseAnonKey.ifBlank { BuildConfig.SUPABASE_ANON_KEY }.trim()
            val google = s.googleWebClientId.ifBlank { BuildConfig.GOOGLE_WEB_CLIENT_ID }.trim()
            if (!url.startsWith("https://") || key.isBlank()) return null
            return CloudConfig(url, key, google)
        }
    }
}

/**
 * Owns the Supabase client. The client is rebuilt only when the configuration
 * changes; until then every call reuses the same session.
 */
class Cloud {
    private var current: Pair<CloudConfig, SupabaseClient>? = null
    private val _config = MutableStateFlow<CloudConfig?>(null)
    val config: StateFlow<CloudConfig?> = _config

    @Synchronized
    fun configure(cfg: CloudConfig?): SupabaseClient? {
        _config.value = cfg
        if (cfg == null) { current = null; return null }
        current?.let { (c, client) -> if (c == cfg) return client }
        val client = createSupabaseClient(cfg.url, cfg.anonKey) {
            install(Auth) {
                scheme = SCHEME
                host = HOST
                flowType = FlowType.PKCE
            }
            install(Postgrest)
            install(Storage)
        }
        current = cfg to client
        return client
    }

    val client: SupabaseClient? get() = current?.second

    fun sessionStatus(): Flow<SessionStatus> = client?.auth?.sessionStatus ?: emptyFlow()

    fun userEmail(): String? = client?.auth?.currentUserOrNull()?.email
    fun userId(): String? = client?.auth?.currentUserOrNull()?.id

    /** Emails a sign-in link that also contains a 6-digit code. */
    suspend fun sendEmailLink(email: String) {
        val c = client ?: error("Cloud sync isn't set up")
        c.auth.signInWith(OTP, redirectUrl = "$SCHEME://$HOST") { this.email = email.trim() }
    }

    suspend fun verifyEmailCode(email: String, code: String) {
        val c = client ?: error("Cloud sync isn't set up")
        c.auth.verifyEmailOtp(OtpType.Email.EMAIL, email.trim(), code.trim())
    }

    /**
     * Google sign-in through Credential Manager, exchanged for a Supabase
     * session. [activityContext] must be an Activity so the account picker can show.
     */
    suspend fun signInWithGoogle(activityContext: Context) {
        val c = client ?: error("Cloud sync isn't set up")
        val webClientId = _config.value?.googleWebClientId?.takeIf { it.isNotBlank() }
            ?: error("Google sign-in needs a web client ID. Add it in Settings → Cloud sync.")
        val rawNonce = ByteArray(24).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        val hashed = MessageDigest.getInstance("SHA-256").digest(rawNonce.toByteArray()).joinToString("") { "%02x".format(it) }
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(false)
            .setNonce(hashed)
            .build()
        val result = try {
            CredentialManager.create(activityContext)
                .getCredential(activityContext, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch (e: NoCredentialException) {
            throw IllegalStateException("No Google account is available on this device. Add one in system Settings, or use the email link instead.", e)
        }
        val cred = result.credential
        require(cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Unexpected credential type" }
        val google = GoogleIdTokenCredential.createFrom(cred.data)
        c.auth.signInWith(IDToken) {
            idToken = google.idToken
            provider = Google
            nonce = rawNonce
        }
    }

    suspend fun signOut() { client?.auth?.signOut() }

    /** Completes a magic-link sign-in. Returns true if the intent was a login callback. */
    fun handleDeeplink(intent: Intent, onError: (Throwable) -> Unit): Boolean {
        val data = intent.data ?: return false
        if (data.scheme != SCHEME || data.host != HOST) return false
        client?.handleDeeplinks(intent, onError = onError)
        return true
    }

    companion object {
        const val SCHEME = "unbuilt"
        const val HOST = "login-callback"
        const val BUCKET = "project-assets"
        const val TABLE = "projects"
    }
}

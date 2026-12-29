package app.unbuilt.ui.account

import android.content.Context
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.unbuilt.AppContainer
import app.unbuilt.sync.CloudConfig
import app.unbuilt.sync.SyncController
import app.unbuilt.sync.SyncStatus
import io.github.jan.supabase.auth.exception.AuthRestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountUi(
    val configured: Boolean = false,
    val googleAvailable: Boolean = false,
    val email: String? = null,
    val status: SyncStatus = SyncStatus.NotConfigured,
    val pending: Int = 0,
    val autoSync: Boolean = true,
    val wifiOnly: Boolean = false,
    val form: Form = Form(),
)

/** Sign-in form state. */
data class Form(
    val busy: Boolean = false,
    val linkSentTo: String? = null,
    val error: String? = null,
    val message: String? = null,
)

class AccountViewModel(private val c: AppContainer) : ViewModel() {

    private val form = MutableStateFlow(Form())

    val ui: StateFlow<AccountUi> = combine(c.settings.settings, c.syncStatus, c.projects.pendingSyncCount, form) { s, status, pending, f ->
        val cfg = CloudConfig.from(s)
        AccountUi(
            configured = cfg != null,
            googleAvailable = cfg?.googleWebClientId?.isNotBlank() == true,
            email = if (status is SyncStatus.SignedOut || status is SyncStatus.NotConfigured) null else c.cloud.userEmail(),
            status = status, pending = pending, autoSync = s.autoSync, wifiOnly = s.syncOnWifiOnly, form = f,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AccountUi())

    fun sendLink(email: String) = act {
        val e = email.trim()
        require(EMAIL.matches(e)) { "That doesn't look like an email address." }
        c.cloud.sendEmailLink(e)
        form.update { it.copy(linkSentTo = e, message = null) }
    }

    fun verifyCode(code: String) = act {
        val email = form.value.linkSentTo ?: error("Send a sign-in email first.")
        require(code.trim().length in 6..10) { "Enter the code from the email." }
        c.cloud.verifyEmailCode(email, code)
        form.update { Form(message = "Signed in") }
    }

    fun google(activityContext: Context) = act {
        c.cloud.signInWithGoogle(activityContext)
        form.update { Form(message = "Signed in") }
    }

    fun signOut() = act { c.cloud.signOut(); form.value = Form() }

    fun syncNow() = act {
        when (val o = c.sync.runOnce()) {
            is SyncController.Outcome.Done -> form.update { it.copy(message = "Synced · ${o.report.pushed} up, ${o.report.pulled} down") }
            is SyncController.Outcome.Failed -> throw IllegalStateException(o.message)
            is SyncController.Outcome.Skipped -> Unit
        }
    }

    fun setAutoSync(v: Boolean) = viewModelScope.launch { c.settings.update { it.copy(autoSync = v) }; if (v) c.sync.requestSync(0) }
    fun setWifiOnly(v: Boolean) = viewModelScope.launch { c.settings.update { it.copy(syncOnWifiOnly = v) } }
    fun resetForm() { form.value = Form() }

    /** Called when a magic link failed to complete in the activity. */
    fun linkFailed(t: Throwable) = form.update { it.copy(busy = false, error = friendly(t)) }

    private fun act(block: suspend () -> Unit) = viewModelScope.launch {
        form.update { it.copy(busy = true, error = null, message = null) }
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            // The user closed the account picker; nothing to report.
        } catch (e: Exception) {
            form.update { it.copy(error = friendly(e)) }
        } finally {
            form.update { it.copy(busy = false) }
        }
    }

    private fun friendly(t: Throwable): String = when (t) {
        is AuthRestException -> t.errorDescription.ifBlank { t.error }
        is IllegalArgumentException, is IllegalStateException -> t.message ?: "Something went wrong."
        is java.io.IOException -> "Network problem. Check your connection."
        else -> t.message?.lineSequence()?.firstOrNull()?.take(160) ?: "Something went wrong."
    }

    companion object {
        private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}

package app.unbuilt.ui.account

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.unbuilt.sync.SyncStatus
import app.unbuilt.ui.haptics.Haptic
import app.unbuilt.ui.haptics.haptics

data class AccountActions(
    val onBack: () -> Unit,
    val onSettings: () -> Unit,
    val vm: AccountViewModel?,
)

@Composable
fun AccountScreen(ui: AccountUi, actions: AccountActions) {
    val haptic = haptics()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Account & sync") },
                navigationIcon = { IconButton(onClick = { haptic(Haptic.TAP); actions.onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(20.dp)) {
            when {
                !ui.configured -> NotConfigured(actions.onSettings)
                ui.email == null -> SignIn(ui, actions.vm)
                else -> SignedIn(ui, actions.vm)
            }
            ui.form.error?.let {
                Spacer(Modifier.height(12.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Row(Modifier.padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(10.dp))
                        Text(it, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "Projects, photos and art sync to your own Supabase project. API keys stay on this device and are never synced.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NotConfigured(onSettings: () -> Unit) {
    Icon(Icons.Rounded.CloudOff, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(12.dp))
    Text("Working offline", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    Text(
        "Everything works on this device. To sync projects across your devices, connect a Supabase project: add its URL and anon key in Settings → Cloud sync. The README walks through the setup.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Spacer(Modifier.height(16.dp))
    FilledTonalButton(onClick = onSettings) { Text("Open Settings") }
}

@Composable
private fun SignIn(ui: AccountUi, vm: AccountViewModel?) {
    val haptic = haptics()
    val context = LocalContext.current
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    val busy = ui.form.busy

    Icon(Icons.Rounded.CloudSync, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(12.dp))
    Text("Sync your workspace", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    Text("Sign in to keep projects, remixes and art in step across your phone and tablet.", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(20.dp))

    if (ui.googleAvailable) {
        Button(onClick = { haptic(Haptic.TAP); vm?.google(context) }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Continue with Google")
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f))
            Text("  or  ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(Modifier.weight(1f))
        }
    }

    val sentTo = ui.form.linkSentTo
    if (sentTo == null) {
        OutlinedTextField(
            email, { email = it.take(120) }, label = { Text("Email") }, singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Email, null) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { haptic(Haptic.TAP); vm?.sendLink(email) }, enabled = !busy && email.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Email me a sign-in link")
        }
    } else {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(16.dp)) {
                Text("Check your inbox", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("We sent a link to $sentTo. Open it on this phone, or type the code from the email here.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            code, { code = it.filter(Char::isDigit).take(10) }, label = { Text("Code") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { haptic(Haptic.CONFIRM); vm?.verifyCode(code) }, enabled = !busy && code.length >= 6) { Text("Verify") }
            TextButton(onClick = { vm?.resetForm() }) { Text("Use another email") }
        }
    }
}

@Composable
private fun SignedIn(ui: AccountUi, vm: AccountViewModel?) {
    val haptic = haptics()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Text(ui.email.orEmpty().take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(ui.email.orEmpty(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(statusLine(ui.status, ui.pending), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.height(16.dp))
    val running = ui.status is SyncStatus.Running || ui.form.busy
    Button(onClick = { haptic(Haptic.TAP); vm?.syncNow() }, enabled = !running, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        if (running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else { Icon(if (ui.pending > 0) Icons.Rounded.Sync else Icons.Rounded.CloudDone, null); Spacer(Modifier.width(8.dp)); Text("Sync now") }
    }
    ui.form.message?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
    Spacer(Modifier.height(12.dp))
    ListItem(
        headlineContent = { Text("Sync automatically") },
        supportingContent = { Text("After every change and every few hours") },
        trailingContent = { Switch(ui.autoSync, { haptic(if (it) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); vm?.setAutoSync(it) }) },
    )
    ListItem(
        headlineContent = { Text("Only on Wi-Fi") },
        supportingContent = { Text("Photos and art can be several megabytes") },
        trailingContent = { Switch(ui.wifiOnly, { haptic(if (it) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF); vm?.setWifiOnly(it) }) },
    )
    Spacer(Modifier.height(12.dp))
    OutlinedButton(onClick = { haptic(Haptic.TAP); vm?.signOut() }, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
    Text(
        "Signing out keeps your projects on this device.",
        Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun statusLine(s: SyncStatus, pending: Int): String = when (s) {
    SyncStatus.Running -> "Syncing…"
    is SyncStatus.Failed -> "Last sync failed: ${s.message}"
    is SyncStatus.Idle -> buildString {
        append(s.lastSyncMs?.let { "Synced " + DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) } ?: "Not synced yet")
        if (pending > 0) append(" · $pending waiting")
    }
    else -> ""
}

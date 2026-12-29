package app.unbuilt.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.unbuilt.AppContainer
import app.unbuilt.ai.KeyTester
import app.unbuilt.data.secure.KeyVault
import app.unbuilt.data.secure.SecretKind
import app.unbuilt.data.settings.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    private val keyUi = MutableStateFlow<Map<SecretKind, KeyUiState>>(emptyMap())
    private val masks = MutableStateFlow<Map<SecretKind, String>>(emptyMap())

    val state: StateFlow<SettingsUiState> = combine(c.settings.settings, c.vault.present, keyUi, masks) { s, present, ui, m ->
        SettingsUiState(
            s,
            SecretKind.entries.associateWith { k -> (ui[k] ?: KeyUiState()).copy(present = k in present, masked = m[k] ?: "") },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init {
        viewModelScope.launch { refreshMasks() }
    }

    private suspend fun refreshMasks() {
        masks.value = SecretKind.entries.mapNotNull { k -> c.vault.get(k)?.let { k to KeyVault.mask(it) } }.toMap()
    }

    fun update(f: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(f) }

    fun save(kind: SecretKind, value: String) = viewModelScope.launch {
        c.vault.put(kind, value)
        refreshMasks()
        test(kind)
    }

    fun clear(kind: SecretKind) = viewModelScope.launch {
        c.vault.clear(kind)
        keyUi.update { it - kind }
        refreshMasks()
    }

    fun test(kind: SecretKind) = viewModelScope.launch {
        val key = c.vault.get(kind) ?: return@launch
        keyUi.update { it + (kind to KeyUiState(testing = true)) }
        val r = when (kind) {
            SecretKind.ANTHROPIC -> KeyTester.anthropic(key)
            SecretKind.GEMINI -> KeyTester.gemini(key, c.settings.current().geminiModel)
        }
        keyUi.update {
            it + (kind to when (r) {
                is KeyTester.Result.Ok -> KeyUiState(result = r.detail, ok = true)
                is KeyTester.Result.Bad -> KeyUiState(result = r.message, ok = false)
            })
        }
    }
}

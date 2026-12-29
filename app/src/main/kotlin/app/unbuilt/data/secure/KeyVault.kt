package app.unbuilt.data.secure

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.vaultStore: DataStore<Preferences> by preferencesDataStore(name = "vault")

enum class SecretKind(val label: String) { ANTHROPIC("Anthropic API key"), GEMINI("Google Gemini API key") }

/** Encrypts and decrypts small secrets. Split out so tests can run without the Android Keystore. */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}

/**
 * AES-256-GCM with a non-exportable key held in the Android Keystore (hardware-backed where the
 * device supports it). Output is IV (12 bytes) followed by ciphertext and tag.
 */
class KeystoreCipher(private val alias: String = "unbuilt.vault.v1") : SecretCipher {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    override fun decrypt(blob: ByteArray): ByteArray {
        require(blob.size > IV) { "Ciphertext too short" }
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob, 0, IV))
        return c.doFinal(blob, IV, blob.size - IV)
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

/**
 * Bring-your-own-key storage. Keys never leave the device: they are encrypted at rest, excluded
 * from backups (see data_extraction_rules.xml) and never synced to the cloud.
 */
class KeyVault(context: Context, private val cipher: SecretCipher = KeystoreCipher()) {
    private val store = context.applicationContext.vaultStore

    private fun pref(kind: SecretKind) = stringPreferencesKey("k_${kind.name.lowercase()}")

    /** Emits which keys are present, without decrypting them. */
    val present: Flow<Set<SecretKind>> = store.data.map { p -> SecretKind.entries.filter { p[pref(it)] != null }.toSet() }

    suspend fun get(kind: SecretKind): String? {
        val b64 = store.data.first()[pref(kind)] ?: return null
        return runCatching { String(cipher.decrypt(Base64.decode(b64, Base64.NO_WRAP)), Charsets.UTF_8) }.getOrNull()
    }

    suspend fun put(kind: SecretKind, value: String) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return clear(kind)
        val blob = Base64.encodeToString(cipher.encrypt(trimmed.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        store.edit { it[pref(kind)] = blob }
    }

    suspend fun clear(kind: SecretKind) {
        store.edit { it.remove(pref(kind)) }
    }

    companion object {
        /** Shows only the start and end of a key, e.g. "sk-ant-…a1B2". */
        fun mask(key: String): String = if (key.length <= 12) "•".repeat(key.length) else key.take(7) + "…" + key.takeLast(4)
    }
}

package com.connor.agentinbox.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts/decrypts a stored secret at rest. */
interface SecretCipher {
    fun encrypt(plain: String): String
    fun decrypt(encoded: String): String
}

/** AES-256-GCM under an AndroidKeyStore master key. Output:
 *  base64(iv || ciphertext). Same pattern as the notes app's and
 *  the file manager's connection-secret ciphers. */
class KeystoreCipher(
    private val keyAlias: String = "agentinbox_app_key",
) : SecretCipher {

    private fun masterKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + ct, Base64.NO_WRAP)
    }

    override fun decrypt(encoded: String): String {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, raw, 0, 12))
        return String(cipher.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }
}

/** The server settings, all user-entered on device in Settings and
 *  persisted in app-private SharedPreferences across updates; the
 *  API key and dictation token are Keystore-encrypted at rest.
 *  Nothing is baked into the build: a fresh install is unconfigured
 *  until the user fills these in, and the inbox list and the voice
 *  reply button stay hidden until then. */
data class InboxSettings(
    val baseUrl: String = "",
    val apiKey: String = "",
    val dictationUrl: String = "",
    val dictationToken: String = "",
) {
    /** The inbox routes answer only when a base URL and a key are set. */
    val configured: Boolean get() = baseUrl.isNotBlank() && apiKey.isNotBlank()

    /** The voice reply needs the dictation endpoint and its token. */
    val dictationConfigured: Boolean get() = dictationUrl.isNotBlank() && dictationToken.isNotBlank()
}

class SettingsStore(context: Context, private val cipher: SecretCipher = KeystoreCipher()) {
    private val prefs = context.getSharedPreferences("agent_inbox_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<InboxSettings> = _settings.asStateFlow()

    private fun read(): InboxSettings = InboxSettings(
        baseUrl = prefs.getString("base_url", "").orEmpty(),
        apiKey = prefs.getString("api_key_enc", null)?.let { runCatching { cipher.decrypt(it) }.getOrNull() }.orEmpty(),
        dictationUrl = prefs.getString("dictation_url", "").orEmpty(),
        dictationToken = prefs.getString("dictation_token_enc", null)?.let { runCatching { cipher.decrypt(it) }.getOrNull() }.orEmpty(),
    )

    fun save(current: InboxSettings, baseUrl: String, apiKey: String, dictationUrl: String, dictationToken: String) {
        // Only re-encrypt a secret when it changed, so a base-URL-only
        // edit does not rewrite the ciphertexts.
        val editor = prefs.edit()
        editor.putString("base_url", baseUrl.trim())
        editor.putString("dictation_url", dictationUrl.trim())
        if (apiKey != current.apiKey) editor.putString("api_key_enc", encryptIfNotBlank(apiKey))
        if (dictationToken != current.dictationToken) editor.putString("dictation_token_enc", encryptIfNotBlank(dictationToken))
        editor.apply()
        _settings.value = read()
    }

    private fun encryptIfNotBlank(value: String): String? =
        if (value.isBlank()) null else cipher.encrypt(value)
}

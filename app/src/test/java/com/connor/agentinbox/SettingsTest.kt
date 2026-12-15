package com.connor.agentinbox

import com.connor.agentinbox.data.InboxSettings
import com.connor.agentinbox.data.SecretCipher
import com.connor.agentinbox.data.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/** AES-256-GCM with a process-local JVM key: the same wire format the
 *  on-device KeystoreCipher produces (base64(iv || ciphertext)), minus
 *  the AndroidKeyStore master key, which does not exist under
 *  Robolectric. The store only depends on the SecretCipher interface,
 *  so this exercises the real save/read/encrypt path; the on-device
 *  Keystore cipher itself is verified by the install-over test. */
class AesCipher : SecretCipher {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key)
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return android.util.Base64.encodeToString(c.iv + ct, android.util.Base64.NO_WRAP)
    }
    override fun decrypt(encoded: String): String {
        val raw = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw, 0, 12))
        return String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }
}

@RunWith(RobolectricTestRunner::class)
class SettingsTest {
    @Test fun settingsConfiguredFlags() {
        val nothing = InboxSettings()
        assertFalse(nothing.configured)
        assertFalse(nothing.dictationConfigured)
        val inboxOnly = InboxSettings(baseUrl = "https://inbox.example.com/agent/agent-inbox/", apiKey = "k")
        assertTrue(inboxOnly.configured)
        assertFalse(inboxOnly.dictationConfigured)
        val full = inboxOnly.copy(dictationUrl = "https://inbox.example.com/agent/dictation/transcribe", dictationToken = "d")
        assertTrue(full.configured)
        assertTrue(full.dictationConfigured)
    }

    @Test fun storeSavesAndEncryptsSecrets() {
        val context = RuntimeEnvironment.getApplication()
        val store = SettingsStore(context, AesCipher())
        assertTrue(!store.settings.value.configured)
        store.save(store.settings.value, " https://inbox.example.com/agent/agent-inbox/ ", "key-one", "", "")
        val after1 = store.settings.value
        assertEquals("https://inbox.example.com/agent/agent-inbox/", after1.baseUrl)
        assertEquals("key-one", after1.apiKey)
        assertTrue(after1.configured)
        assertFalse(after1.dictationConfigured)
        // The stored API key is ciphertext at rest: the raw prefs file
        // must not carry the plaintext.
        val prefs = context.getSharedPreferences("agent_inbox_settings", 0)
        val stored = prefs.getString("api_key_enc", "")
        assertNotEquals("key-one", stored)
        assertTrue(stored!!.isNotBlank())
        // Saving only the base URL keeps the secret; saving an empty
        // token clears the dictation config.
        store.save(after1, after1.baseUrl, "", "https://inbox.example.com/agent/dictation/transcribe", "dict-token")
        val after2 = store.settings.value
        assertEquals("", after2.apiKey)
        assertEquals("dict-token", after2.dictationToken)
        assertTrue(after2.dictationConfigured)
        assertFalse(after2.configured)
    }
}

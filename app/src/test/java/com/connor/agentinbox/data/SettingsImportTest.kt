package com.connor.agentinbox.data

import android.content.Context
import com.connor.agentinbox.AesCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The settings bundle: parse (format, app-id rejection, scalar
 * coercion) and apply through the same store save the settings
 * screen uses (the secrets encrypted at rest, surviving a rebuild).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsImportTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearPrefs() {
        context.getSharedPreferences("agent_inbox_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    // One cipher per test: the ciphertext only decrypts with its own key,
    // so the rebuild reads through the SAME instance (the app's real
    // Keystore key persists across launches; a JVM key cannot).
    private val sharedCipher = AesCipher()
    private fun store() = SettingsStore(context, sharedCipher)

    private fun bundle(fields: String, appId: String = SettingsImport.APP_ID) = """
        {"appId": "$appId", "formatVersion": 1, "fields": {$fields}}
    """.trimIndent()

    @Test
    fun parseValidBundle() {
        val parsed = SettingsImport.parse(
            bundle("\"API base URL\": \"https://api.example.com\", \"Dictation token\": \"tok-1\"")
        )
        assertEquals(SettingsImport.APP_ID, parsed.appId)
        assertEquals(1, parsed.formatVersion)
        assertEquals("https://api.example.com", parsed.fields["API base URL"])
        assertEquals("tok-1", parsed.fields["Dictation token"])
    }

    @Test
    fun wrongAppIsRejectedByName() {
        try {
            SettingsImport.parse(
                bundle("\"API base URL\": \"x\"", appId = "com.connor.notes")
            )
            fail("expected WrongAppException")
        } catch (e: WrongAppException) {
            assertEquals("com.connor.notes", e.bundleAppId)
            assertTrue(e.message!!.contains("com.connor.notes"))
        }
    }

    @Test
    fun malformedAndUnversionedFilesAreRefused() {
        for (text in listOf(
            "not json at all",
            "{\"fields\": {}}",
            "{\"appId\": \"${SettingsImport.APP_ID}\"}",
            "{\"appId\": \"${SettingsImport.APP_ID}\", \"formatVersion\": 2, \"fields\": {}}",
            "{\"appId\": \"${SettingsImport.APP_ID}\", \"formatVersion\": 1}",
            "{\"appId\": \"${SettingsImport.APP_ID}\", \"formatVersion\": 1, " +
                "\"fields\": {\"Dictation token\": {\"nested\": true}}}",
        )) {
            try {
                SettingsImport.parse(text)
                fail("expected InvalidBundleException for: $text")
            } catch (expected: InvalidBundleException) {
                // one of the six malformed shapes above
            } catch (wrong: WrongAppException) {
                fail("wrong-app rejection must not fire for: $text")
            }
        }
    }

    @Test
    fun applyWritesTheSameStoreTheSettingsScreenSaves() {
        val s = store()
        val parsed = SettingsImport.parse(
            bundle(
                "\"API base URL\": \"https://api.example.com\"," +
                    "\"API key\": \"key-1\"," +
                    "\"Dictation URL\": \"https://api.example.com/agent/dictation/transcribe\"," +
                    "\"Dictation token\": \"tok-1\"," +
                    "\"futureField\": \"ignored\""
            )
        )
        val applied = SettingsImport.apply(parsed, s)
        assertEquals(
            listOf("API base URL", "API key", "Dictation URL", "Dictation token"),
            applied,
        )
        val p = s.settings.value
        assertEquals("https://api.example.com", p.baseUrl)
        assertEquals("key-1", p.apiKey)
        assertEquals("https://api.example.com/agent/dictation/transcribe", p.dictationUrl)
        assertEquals("tok-1", p.dictationToken)
    }

    @Test
    fun importedSecretsSurviveARebuild() {
        val parsed = SettingsImport.parse(
            bundle("\"API key\": \"key-1\", \"Dictation token\": \"tok-1\"")
        )
        SettingsImport.apply(parsed, store())
        val p = store().settings.value
        assertEquals("key-1", p.apiKey)
        assertEquals("tok-1", p.dictationToken)
    }

    @Test
    fun fieldSectionsCoverEveryKnownField() {
        assertEquals(
            setOf("API base URL", "API key", "Dictation URL", "Dictation token"),
            SettingsImport.FIELD_SECTIONS.keys,
        )
        assertEquals(
            setOf("Inbox server", "Voice replies"),
            SettingsImport.FIELD_SECTIONS.values.toSet(),
        )
    }
}

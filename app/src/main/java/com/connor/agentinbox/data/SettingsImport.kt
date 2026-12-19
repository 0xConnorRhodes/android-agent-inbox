package com.connor.agentinbox.data

import org.json.JSONObject

/**
 * Settings import: a settings bundle is a small JSON file with this
 * app's server values, so first setup is one file open and one
 * approval tap instead of typing each value by hand. The file lives
 * in the synced settings folder and carries only the values the
 * settings screen itself stores.
 *
 * Format (generic across apps, version 1):
 *
 *     {
 *       "appId": "com.connor.agentinbox",
 *       "formatVersion": 1,
 *       "fields": { "API base URL": "https://…", … }
 *     }
 *
 * A bundle for another app is rejected outright: importing the wrong
 * app's file would silently write nonsense into the server settings.
 */
data class ImportBundle(
    val appId: String,
    val formatVersion: Int,
    val fields: Map<String, String>,
)

/** The file exists but is not a readable settings bundle. */
class InvalidBundleException(message: String) : Exception(message)

/** The bundle parses but belongs to a different app. */
class WrongAppException(val bundleAppId: String) : Exception(
    "This settings file is for $bundleAppId, not for this app."
)

object SettingsImport {

    const val FORMAT_VERSION = 1
    const val APP_ID = "com.connor.agentinbox"

    /** The settings-screen fields this app consumes, grouped by the
     *  section each one belongs to. The import summary is driven from
     *  this. */
    val FIELD_SECTIONS: Map<String, String> = mapOf(
        "API base URL" to "Inbox server",
        "API key" to "Inbox server",
        "Dictation URL" to "Voice replies",
        "Dictation token" to "Voice replies",
    )

    /** Parses and validates bundle text. Throws [WrongAppException]
     *  for another app's bundle, [InvalidBundleException] for
     *  anything that is not a version-1 bundle at all. */
    fun parse(text: String): ImportBundle {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw InvalidBundleException("Not a settings file: $e")
        }
        val appId = root.optString("appId", "")
        if (appId.isEmpty()) {
            throw InvalidBundleException("The settings file has no appId.")
        }
        if (appId != APP_ID) throw WrongAppException(appId)
        val version = root.optInt("formatVersion", -1)
        if (version != FORMAT_VERSION) {
            throw InvalidBundleException(
                "Unsupported settings format version: $version"
            )
        }
        val fieldsJson = root.optJSONObject("fields")
            ?: throw InvalidBundleException("The settings file has no fields object.")
        val fields = LinkedHashMap<String, String>()
        for (key in fieldsJson.keys()) {
            when (val value = fieldsJson.get(key)) {
                is String -> fields[key] = value
                is Boolean -> fields[key] = value.toString()
                is Int -> fields[key] = value.toString()
                is Long -> fields[key] = value.toString()
                is Double -> fields[key] = value.toString()
                else -> throw InvalidBundleException(
                    "Field \"$key\" is not a simple value."
                )
            }
        }
        return ImportBundle(appId, version, fields)
    }

    /** Writes the bundle's known fields through the same store save
     *  the settings screen uses (the secrets land Keystore-encrypted
     *  through it), and returns the applied field names. Unknown
     *  fields are skipped. Secrets never pass through any visible
     *  state: the section UI shows field names only. */
    fun apply(bundle: ImportBundle, store: SettingsStore): List<String> {
        val applied = mutableListOf<String>()
        val current = store.settings.value
        var baseUrl = current.baseUrl
        var apiKey = current.apiKey
        var dictationUrl = current.dictationUrl
        var dictationToken = current.dictationToken
        for ((name, value) in bundle.fields) {
            when (name) {
                "API base URL" -> { baseUrl = value.trim(); applied.add(name) }
                "API key" -> { apiKey = value; applied.add(name) }
                "Dictation URL" -> { dictationUrl = value.trim(); applied.add(name) }
                "Dictation token" -> { dictationToken = value; applied.add(name) }
                else -> continue
            }
        }
        if (applied.isNotEmpty()) {
            store.save(current, baseUrl, apiKey, dictationUrl, dictationToken)
        }
        return applied
    }
}

/** One post-import probe outcome, shown verbatim. */
data class ImportSectionResult(
    val section: String,
    val ok: Boolean,
    val detail: String,
)

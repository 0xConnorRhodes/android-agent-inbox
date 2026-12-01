import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Version is read from version.properties (gitignored, bumped by
// the release tooling). See the android-build-files skill.
val versionProps = Properties().apply {
    val f = rootProject.file("version.properties")
    if (f.isFile) f.inputStream().use { load(it) }
}

apply(from = rootProject.file("../service-secrets.gradle"))

fun serviceSecret(property: String, extract: String): String =
    (extra["serviceSecretLiteral"] as groovy.lang.Closure<*>).call(property, extract) as String

android {
    namespace = "com.connor.agentinbox"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.connor.agentinbox"
        minSdk = 26
        targetSdk = 35
        versionCode = (versionProps.getProperty("versionCode") ?: "1").toInt()
        versionName = versionProps.getProperty("versionName") ?: "1.0"
        vectorDrawables { useSupportLibrary = true }

        // Agent Inbox API (inbox.example.com, served by its
        // backend session): GET/POST /agent/agent-inbox/*. Auth follows
        // the sibling apps: a configured API key sent on every
        // request. This app sends it as x-api-key (the FastAPI master-key
        // convention, service/apiKey, the same key the Notes app bakes)
        // and as x-agent-inbox-token, so a backend that gates on a
        // scoped header name reads the same value. See README.
        buildConfigField(
            "String", "AGENT_INBOX_KEY",
            serviceSecret("apiServerKey", """["service"]["apiKey"]""")
        )
        // The backend gates /agent/agent-inbox/* on the extra
        // auth header allowlist (x-extra-auth-header, the configured extraToken); the app
        // sends it alongside x-api-key so either gate accepts it.
        buildConfigField(
            "String", "EXTRA_AUTH_TOKEN",
            serviceSecret("extraToken", """["service"]["extraToken"]""")
        )
        // Shared Groq dictation token (the configured dictationToken), the
        // the dictation app pattern: POST /agent/dictation/transcribe with
        // x-dictation-token transcribes the Agent voice reply clip.
        buildConfigField(
            "String", "DICTATION_TOKEN",
            serviceSecret("dictationToken", """["service"]["dictationToken"]""")
        )
        // E2E builds (scripts/bin/android-e2e passes -Papp.e2e=true)
        // point both backends at the scenario test double on the host
        // loopback alias, so write tests never touch the real inbox and
        // transcription is stubbed. Cleartext to 10.0.2.2 only.
        val e2e = providers.gradleProperty("app.e2e").orNull == "true"
        buildConfigField("boolean", "E2E", "$e2e")
        buildConfigField(
            "String", "AGENT_INBOX_BASE_URL",
            if (e2e) "\"http://10.0.2.2:8791/agent/agent-inbox/\""
            else "\"https://inbox.example.com/agent/agent-inbox/\""
        )
        buildConfigField(
            "String", "DICTATION_URL",
            if (e2e) "\"http://10.0.2.2:8791/agent/dictation/transcribe\""
            else "\"https://inbox.example.com/agent/dictation/transcribe\""
        )
        buildConfigField(
            "String", "SOURCE_HASH",
            "\"SRCHASH:" + providers.gradleProperty("app.sourceHash").getOrElse("dev") + "\""
        )
    }

    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests { isIncludeAndroidResources = true } }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // UnifiedPush connector, same version as the other UnifiedPush apps (3.0.10).
    implementation("org.unifiedpush.android:connector:3.0.10")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/*
 * What the phone, TV and watch apps share: YouTube Music and the other
 * services, the library and settings, downloads, and the player service.
 * No UI lives here.
 *
 * The app's version is set in app/build.gradle.kts, where releases change it;
 * it's read from there so this module reports the same one.
 */
val envVersionName = providers.environmentVariable("APP_VERSION_NAME").orNull
val envVersionCode = providers.environmentVariable("APP_VERSION_CODE").orNull

val appBuild = rootProject.file("app/build.gradle.kts").readText()
val defaultVersionName = Regex("""versionName = [^\n"]*"([^"]+)"""").find(appBuild)?.groupValues?.get(1) ?: "1.1.0"
val defaultVersionCode = Regex("""versionCode = [^\n]*(\d+)""").find(appBuild)?.groupValues?.get(1) ?: "47"

val appVersionName = envVersionName ?: defaultVersionName
val appVersionCode = envVersionCode ?: defaultVersionCode

// Registered OpenTune application credentials are supplied by the build owner.
// Last.fm mobile authentication requires these; listeners only enter their login.
fun lastFmCredential(name: String): String {
    val value = providers.environmentVariable(name).orNull.orEmpty().trim()
    require(value.isEmpty() || value.matches(Regex("[a-fA-F0-9]{32}"))) { "$name must be a Last.fm application credential" }
    return "\"$value\""
}

android {
    namespace = "com.opentune.core"
    ndkVersion = "27.2.12479018"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }
    compileSdk = 37

    defaultConfig {
        minSdk = 26

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")

        buildConfigField("String", "VERSION_NAME", "\"$appVersionName\"")
        buildConfigField("String", "VERSION_CODE", "\"$appVersionCode\"")
        buildConfigField("String", "LASTFM_API_KEY", lastFmCredential("LASTFM_API_KEY"))
        buildConfigField("String", "LASTFM_API_SECRET", lastFmCredential("LASTFM_API_SECRET"))
        buildConfigField("String", "DISCORD_APP_ID", "\"" + (providers.environmentVariable("DISCORD_APP_ID").orNull.orEmpty().trim().takeIf { it.matches(Regex("\\d{17,20}")) } ?: "") + "\"")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // ---- Compose (UI models and color quantizing only; no Compose UI) ----
    val composeBom = platform("androidx.compose:compose-bom:2026.03.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui-graphics")
    implementation("com.materialkolor:material-kolor:4.0.0")

    // ---- Network & Parsing ----
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // ---- Media, Player & WorkManager ----
    implementation("androidx.media3:media3-exoplayer:1.5.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.0")
    implementation("androidx.media3:media3-session:1.5.0")
    // Audio DSP: 10-band parametric equalizer, bass boost, spatializer.
    implementation("androidx.media3:media3-effect:1.5.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // ---- Database ----
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")

    // ---- Coroutines & Lifecycle ----
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

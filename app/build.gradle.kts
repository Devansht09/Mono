import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
// Optional: a Client ID baked in for your own builds. Published APKs leave it empty and ask for
// one on first launch instead.
val spotifyClientId: String = localProps.getProperty("spotify.clientId", "").trim()

// Release signing: from environment variables (CI) or local.properties. Every release must be
// signed with the same key, or phones refuse to install it as an update.
fun signingValue(env: String, prop: String): String? =
    System.getenv(env)?.ifBlank { null } ?: localProps.getProperty(prop)?.trim()?.ifBlank { null }
val releaseKeystore = signingValue("MONO_KEYSTORE", "release.keystore")

android {
    namespace = "dev.mono.remote"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.mono.remote"
        minSdk = 26
        targetSdk = 35
        // CI passes the run number and the git tag (v1.2.0 -> 1.2.0).
        versionCode = System.getenv("MONO_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("MONO_VERSION_NAME")?.removePrefix("v") ?: "1.0"

        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$spotifyClientId\"")
        // Login redirect and name; test builds override these so they don't collide with the release.
        buildConfigField("String", "REDIRECT_URI", "\"mono-remote://callback\"")
        manifestPlaceholders["redirectScheme"] = "mono-remote"
        manifestPlaceholders["appLabel"] = "Mono"
    }

    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = signingValue("MONO_KEYSTORE_PASSWORD", "release.storePassword")
                keyAlias = signingValue("MONO_KEY_ALIAS", "release.keyAlias")
                keyPassword = signingValue("MONO_KEY_PASSWORD", "release.keyPassword")
            }
        }
    }

    buildTypes {
        // Test builds are a separate app, "Mono Dev", installed next to the released Mono: its own
        // ID, data and login redirect (add mono-remote-dev://callback in the Spotify dashboard too).
        debug {
            applicationIdSuffix = ".dev"
            buildConfigField("String", "REDIRECT_URI", "\"mono-remote-dev://callback\"")
            manifestPlaceholders["redirectScheme"] = "mono-remote-dev"
            manifestPlaceholders["appLabel"] = "Mono Dev"
        }
        release {
            // R8 + Compose's bundled baseline profiles: much smoother than a debug build.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Your release key if one is configured; otherwise the debug key (fine for your own phone).
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        // This lifecycle-library check crashes with this AGP version's lint, and Mono doesn't use LiveData.
        disable += "NullSafeMutableLiveData"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    // Spotify auth library: used only for PKCE helpers and the code-for-token exchange.
    implementation("com.spotify.android:auth:5.0.0")
    implementation("androidx.browser:browser:1.8.0")

    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("dev.chrisbanes.haze:haze:1.6.10")
    // Animated album covers (silent looping HLS videos).
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}

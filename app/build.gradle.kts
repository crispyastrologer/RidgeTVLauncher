import java.util.Properties

// The release key's location and passwords live in keystore.properties (git-ignored, never committed).
// Without it, release builds fall back to the debug key, so anyone can still build from source.
val keystore = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "app.ridge.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.ridge.launcher"
        minSdk = 30
        targetSdk = 35
        versionCode = 11
        versionName = "1.5.0"
        // Trakt and TMDB keys for the Library, from keystore.properties (git-ignored). Blank id: the Library is hidden. The secret is optional (newer Trakt apps have none).
        buildConfigField("String", "TRAKT_ID", "\"${keystore.getProperty("traktClientId", "")}\"")
        buildConfigField("String", "TRAKT_SECRET", "\"${keystore.getProperty("traktClientSecret", "")}\"")
        buildConfigField("String", "TMDB_KEY", "\"${keystore.getProperty("tmdbKey", "")}\"")
    }

    signingConfigs {
        if (keystore.isNotEmpty()) {
            create("release") {
                storeFile = file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    // Installs the Compose libraries' baseline profiles, so cold starts after an update run compiled code.
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
}

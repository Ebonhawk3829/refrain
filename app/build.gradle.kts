plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// CI passes these; local builds fall back to a dev version.
val versionCodeEnv = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
val versionNameEnv = System.getenv("VERSION_NAME") ?: "0.1.0-dev"
val keystorePath: String? = System.getenv("REFRAIN_KEYSTORE")

android {
    namespace = "dev.ebonhawk.refrain"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.ebonhawk.refrain"
        minSdk = 31
        targetSdk = 35
        versionCode = versionCodeEnv
        versionName = versionNameEnv
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storeType = "pkcs12"
                storePassword = System.getenv("REFRAIN_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("REFRAIN_KEY_ALIAS")
                keyPassword = System.getenv("REFRAIN_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.google.guava:guava:33.3.1-android")

    testImplementation("junit:junit:4.13.2")
}

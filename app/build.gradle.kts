plugins {
    id("com.android.application")
}

val ciBuildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
val isPreviewBuild = providers.gradleProperty("previewBuild").orNull == "true"

android {
    namespace = "com.subhadip.shieldlite"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = if (isPreviewBuild) "com.subhadip.shieldlite.preview" else "com.subhadip.shieldlite"
        minSdk = 26
        targetSdk = 35
        versionCode = ciBuildNumber
        versionName = "2.0.$ciBuildNumber"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/*.version",
                "META-INF/*.kotlin_module"
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core:1.16.0")
    implementation("org.mozilla.geckoview:geckoview:161.0.20261118180411")
}

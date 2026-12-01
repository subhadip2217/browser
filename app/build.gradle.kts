plugins {
    id("com.android.application")
}

val ciBuildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.subhadip.shieldlite"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.subhadip.shieldlite"
        minSdk = 26
        targetSdk = 35
        versionCode = ciBuildNumber
        versionName = "1.1.$ciBuildNumber"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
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
    implementation("io.github.mlm-games:adblock:0.1.3")
    implementation("androidx.webkit:webkit:1.14.0")
}

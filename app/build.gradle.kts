plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Composables skip when their inputs have not changed, unstable ones (the game's data classes)
// included: the panels then redraw only when what they show changes, not on every 20 Hz tick.
composeCompiler {
    enableStrongSkippingMode = true
}

android {
    namespace = "com.pico.theelectricfactory.vibelab"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pico.theelectricfactory.vibelab.snackstackdelishop"
        minSdk = 35
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"

        ndk { abiFilters.add("arm64-v8a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    androidResources {
        // Without this the packed Spatial Editor bundle cannot be loaded at runtime.
        noCompress += listOf(".bundle")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.bom))
    implementation(libs.core)
    implementation(libs.platform)
    implementation(libs.foundation)
    implementation(libs.design)
    // HMD tracking: the head pose (the table choice follows the player; effects face them).
    implementation(libs.tracking)
    // Plane detection: play on a real table.
    implementation(libs.sense)
    implementation(project(":editor-asset"))
}

// Load-bearing: SpatialUI ships its own fork of compose.ui / compose.foundation under
// com.pico.spatial.ui:*. Letting AndroidX's versions onto the classpath causes duplicate-class
// failures. These excludes are also why app code can import androidx.compose.ui.* at all.
configurations.all {
    resolutionStrategy {
        exclude("androidx.compose.ui", "ui")
        exclude("androidx.compose.ui", "ui-graphics")
        exclude("androidx.compose.ui", "ui-text")
        exclude("androidx.compose.foundation", "foundation")
    }
}

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.riviamigo.core.maps"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 29
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(projects.core.model)
    api(projects.core.designsystem)
    api(projects.core.network)
    implementation(libs.maplibre.compose)
    implementation(libs.maplibre.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}

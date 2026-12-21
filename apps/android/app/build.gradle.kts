plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "app.odometrix.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "app.odometrix.android"
        minSdk = 29
        targetSdk = 37
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull()
            ?: System.getenv("ODOMETRIX_VERSION_CODE")?.toIntOrNull()
            ?: 1
        versionName = (project.findProperty("versionName") as String?)
            ?: System.getenv("ODOMETRIX_VERSION_NAME")
            ?: "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseKeystorePath = System.getenv("ODOMETRIX_KEYSTORE_PATH")
    signingConfigs {
        if (!releaseKeystorePath.isNullOrBlank()) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = System.getenv("ODOMETRIX_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ODOMETRIX_KEY_ALIAS")
                keyPassword = System.getenv("ODOMETRIX_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (!releaseKeystorePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    flavorDimensions += "environment"
    productFlavors {
        create("staging") {
            dimension = "environment"
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            resValue("string", "app_name", "Odometrix Staging")
            buildConfigField("String", "ENVIRONMENT_NAME", "\"staging\"")
            buildConfigField("String", "DEFAULT_API_BASE_URL", "\"https://pi5.tailfb40bd.ts.net:8443\"")
            buildConfigField("String", "DEFAULT_SERVER_LABEL", "\"Odometrix (Staging)\"")
        }
        create("production") {
            dimension = "environment"
            resValue("string", "app_name", "Odometrix")
            buildConfigField("String", "ENVIRONMENT_NAME", "\"production\"")
            buildConfigField("String", "DEFAULT_API_BASE_URL", "\"https://odometrix-production.up.railway.app\"")
            buildConfigField("String", "DEFAULT_SERVER_LABEL", "\"Odometrix\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.network)
    implementation(projects.core.data)
    implementation(projects.core.designsystem)
    implementation(projects.core.charts)
    implementation(projects.core.maps)
    implementation(projects.feature.auth)
    implementation(projects.feature.connect)
    implementation(projects.feature.dashboards)
    implementation(projects.feature.battery)
    implementation(projects.feature.charging)
    implementation(projects.feature.trips)
    implementation(projects.feature.efficiency)
    implementation(projects.feature.health)
    implementation(projects.feature.ownership)
    implementation(projects.feature.settings)
    implementation(projects.feature.users)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.zeno.assistant"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.zeno.assistant"
        minSdk = 29
        targetSdk = 36
        versionCode = 4
        versionName = "0.4.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // Optional persistent release/CI keystore (loaded from env vars when present in GitHub Actions)
        val ksPath = System.getenv("ZENO_KEYSTORE_PATH")
        if (!ksPath.isNullOrBlank()) {
            create("zenoRelease") {
                storeFile = file(ksPath)
                storePassword = System.getenv("ZENO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ZENO_KEY_ALIAS")
                keyPassword = System.getenv("ZENO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            val persistent = signingConfigs.findByName("zenoRelease")
            if (persistent != null) signingConfig = persistent
        }
        release {
            val persistent = signingConfigs.findByName("zenoRelease")
            if (persistent != null) signingConfig = persistent
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    flavorDimensions += "control"
    productFlavors {
        create("standard") {
            dimension = "control"
            buildConfigField("boolean", "ADVANCED_SERVICES_ENABLED", "false")
        }
        create("advanced") {
            dimension = "control"
            buildConfigField("boolean", "ADVANCED_SERVICES_ENABLED", "true")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
}

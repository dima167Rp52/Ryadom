plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val ryadomApiUrl = providers.gradleProperty("RYADOM_API_BASE_URL")
    .orElse("http://10.0.2.2:8000/")
    .get()

android {
    namespace = "app.ryadom"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.ryadom"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "API_BASE_URL", "\"$ryadomApiUrl\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        debug {
            manifestPlaceholders["allowCleartextTraffic"] = "true"
        }
        release {
            manifestPlaceholders["allowCleartextTraffic"] = "false"
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // The 2026.07 BOM stays on Compose 1.11.x, which supports compileSdk 36.
    // Compose 1.12+ moved to API 37, which is not available in this CI SDK image yet.
    implementation(platform("androidx.compose:compose-bom:2026.07.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Keep Core on the API 36-compatible line for this first build.
    implementation("androidx.core:core:1.17.0")
    implementation("androidx.core:core-ktx:1.17.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

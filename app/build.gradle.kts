plugins {
    id("com.android.application") version "9.5.2"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

android {
    namespace = "bot.demo.xy"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    ndkVersion = "30.0.16248370"

    defaultConfig {
        ndk.abiFilters += "arm64-v8a"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        applicationId = "bot.demo.xy"
        minSdk = 24
        targetSdk = 37
        versionCode = 3
        versionName = "0.1.4"
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            optimization { enable = true }
        }
    }
}

dependencies {
    implementation(project(":lazymatrix"))
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.11.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
}

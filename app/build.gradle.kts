plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.oxkrish.glyphiq"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.oxkrish.glyphiq"
        minSdk = 33 // Glyph Matrix SDK requires 33; Glyph features themselves need Nothing OS on Android 14+
        targetSdk = 37
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
                keepRules { files.add(file("proguard-rules.pro")) }
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    // Shared, phone-independent rendering: the same scenes run here, on the desktop previewer and in tests.
    implementation(project(":glyph-core"))
    // Nothing Glyph Matrix SDK (not redistributable): run ./scripts/fetch-glyph-sdk.sh
    implementation(fileTree("libs") { include("*.aar") })

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
tasks.named("preBuild") {
    val sdkPresent = fileTree("libs").matching { include("*.aar") }.files.isNotEmpty()
    doFirst {
        if (!sdkPresent) throw GradleException("Glyph Matrix SDK missing from app/libs. Run ./scripts/fetch-glyph-sdk.sh")
    }
}

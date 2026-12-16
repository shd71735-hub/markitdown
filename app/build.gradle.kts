plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

android {
    namespace = "com.markitdown.mobile"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.markitdown.mobile"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            // Target modern 64-bit ARM Android phones to keep APK size compact.
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            // Shrink unused Kotlin/Compose/material-icons-extended code & resources
            // and sign with the debug keystore for direct personal installation.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            // Deflate-compress native .so libraries (Python, lxml, Pillow, cryptography)
            // inside the APK to dramatically reduce download size.
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

chaquopy {
    defaultConfig {
        version = "3.11"

        pip {
            // Lightweight Android-safe shims satisfying markitdown & pdfplumber
            // without desktop-only native C++ binaries (onnxruntime, pypdfium2).
            install(file("python_stubs/magika-0.6.2-py3-none-any.whl").absolutePath)
            install(file("python_stubs/pypdfium2-5.13.0-py3-none-any.whl").absolutePath)

            // Microsoft MarkItDown with PDF, DOCX, PPTX extras.
            // XLSX is handled by our lightweight pure-Python openpyxl converter
            // in converter.py, avoiding ~30 MB of pandas + numpy native binaries.
            install("markitdown[pdf,docx,pptx]==0.1.10")
            install("openpyxl")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.10.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

import java.util.Properties
import java.io.FileInputStream
import java.io.FileOutputStream

val versionPropsFile = file("version.properties")
val versionProps = Properties()
if (versionPropsFile.exists()) {
    versionProps.load(FileInputStream(versionPropsFile))
}
val versionMajor = (versionProps["VERSION_MAJOR"] as? String)?.toIntOrNull() ?: 3
val versionMinor = (versionProps["VERSION_MINOR"] as? String)?.toIntOrNull() ?: 0
val versionPatch = (versionProps["VERSION_PATCH"] as? String)?.toIntOrNull() ?: 0
val versionCode = (versionProps["VERSION_CODE"] as? String)?.toIntOrNull() ?: 300

val newVersionCode = versionCode + 1
val newVersionPatch = if (versionPatch >= 9) 0 else versionPatch + 1
val newVersionMinor = if (versionPatch >= 9) versionMinor + 1 else versionMinor
versionProps.setProperty("VERSION_CODE", newVersionCode.toString())
versionProps.setProperty("VERSION_PATCH", newVersionPatch.toString())
versionProps.setProperty("VERSION_MINOR", newVersionMinor.toString())
versionProps.store(FileOutputStream(versionPropsFile), "Auto-incremented on build")
println("Build: $versionMajor.$newVersionMinor.$newVersionPatch ($newVersionCode)")

val finalVersionCode = newVersionCode
val finalVersionName = "$versionMajor.$newVersionMinor.$newVersionPatch"

android {
    namespace = "ai.frankenai.nativeapp"
    compileSdk = 35

    defaultConfig {
        applicationId = "ai.frankenai.nativeapp"
        minSdk = 26
        targetSdk = 35
        versionCode = finalVersionCode
        versionName = finalVersionName

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DCMAKE_BUILD_TYPE=Release"
                arguments += "-DBUILD_SHARED_LIBS=ON"
                arguments += "-DLLAMA_BUILD_COMMON=ON"
                arguments += "-DLLAMA_OPENSSL=OFF"
                arguments += "-DGGML_NATIVE=OFF"
                arguments += "-DGGML_BACKEND_DL=OFF"
                arguments += "-DGGML_LLAMAFILE=OFF"
                arguments += "-DGGML_OPENMP=OFF"
                arguments += "-DGGML_CUDA=OFF"
                arguments += "-DGGML_METAL=OFF"
                arguments += "-DGGML_VULKAN=OFF"
                arguments += "-DGGML_BLAS=OFF"
                arguments += "-DGGML_RPC=OFF"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    applicationVariants.all {
        val variant = this
        variant.outputs.all {
            val output = this as com.android.build.gradle.internal.api.ApkVariantOutputImpl
            output.outputFileName = "frankenAI-v${variant.versionName}.apk"
        }
    }

    val keystorePropertiesFile = rootProject.file("keystore.properties")
    val keystoreProperties = Properties()
    if (keystorePropertiesFile.exists()) {
        keystoreProperties.load(FileInputStream(keystorePropertiesFile))
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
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
        buildConfig = true
    }
    packaging {
        jniLibs {
            pickFirsts += listOf(
                "lib/arm64-v8a/libonnxruntime.so",
                "lib/x86_64/libonnxruntime.so",
                "lib/armeabi-v7a/libonnxruntime.so",
                "lib/x86/libonnxruntime.so"
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.compose.navigation)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.material.icon.extended)
    implementation(libs.androidx.datastore)
    implementation(libs.datastore.preferences)
    implementation(libs.com.google.code.gson)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.litertlm)
    implementation(libs.okhttp)
    implementation(libs.java.websocket)
    implementation(libs.commons.compress)
    implementation(libs.zxing.core)
    implementation(libs.zxing.android.embedded) { isTransitive = false }
    implementation(libs.nanohttpd.websocket)
    implementation(libs.onnxruntime.android) {
        exclude("**/libonnxruntime.so")
    }
    debugImplementation(libs.androidx.ui.tooling)
}

val sherpaAarFile = file("libs/sherpa-onnx-1.12.18.aar")
if (sherpaAarFile.exists()) {
    dependencies {
        implementation(files(sherpaAarFile.absolutePath))
    }
}

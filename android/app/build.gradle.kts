plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.openspades.android"
    compileSdk = 34
    ndkVersion = "26.3.11579264"

    defaultConfig {
        applicationId = "org.openspades.android"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.3-android.1"

        ndk { abiFilters += listOf("arm64-v8a") }   // ARM64 ONLY
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DCMAKE_BUILD_TYPE=Release",           // game must be optimized even in the debug-signed APK
                    "-DCMAKE_C_COMPILER_LAUNCHER=ccache",
                    "-DCMAKE_CXX_COMPILER_LAUNCHER=ccache",
                    "-DCMAKE_POLICY_VERSION_MINIMUM=3.5"
                )
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    buildTypes {
        debug { isDebuggable = true; isJniDebuggable = false }
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { jniLibs { useLegacyPackaging = true } }   // libs extracted to nativeLibraryDir (needed to dlopen libopenal.so by name)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}

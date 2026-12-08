plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Signing is optional: without these variables the release APK is signed with a temporary key (CI logs a warning).
val keystorePath: String? = System.getenv("PVZ_KEYSTORE")

// SDL3's Java side (org.libsdl.app.SDLActivity) comes from the ReXGlue SDK build: the folder that contains
// org/libsdl/app. The workflow passes it with -Psdl.java.dir=...
val sdlJavaDir: String = providers.gradleProperty("sdl.java.dir").orNull
    ?: throw GradleException("Falta -Psdl.java.dir=<carpeta que contiene org/libsdl/app>")

android {
    namespace = "com.pvz.hd"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pvz.hd"
        minSdk = 29
        targetSdk = 35
        versionCode = (System.getenv("PVZ_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("PVZ_VERSION_NAME") ?: "0.7.0-android"
        // arm64 only: every Mali (Valhall and newer) and Immortalis phone is arm64 with Vulkan 1.1 or newer.
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("PVZ_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PVZ_KEY_ALIAS")
                keyPassword = System.getenv("PVZ_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    sourceSets["main"].jniLibs.srcDirs("src/main/jniLibs")
    // Extract the native libraries as real files: the GPU plugin (librexgpu-xenos.so) must be found on disk.
    packaging { jniLibs { useLegacyPackaging = true } }
    sourceSets["main"].java.srcDir(sdlJavaDir)

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

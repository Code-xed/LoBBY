plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersionCode = providers.gradleProperty("versionCode").orElse("9").get().toInt()
val appVersionName = providers.gradleProperty("versionName").orElse("0.9.0-alpha").get()

// Native Direct P2P is always bundled in both debug and release builds.
val remoteP2pRootDir = rootProject.layout.projectDirectory.dir("remote-p2p")
val remoteP2pGeneratedDir = layout.buildDirectory.dir("generated/remoteP2p/kotlin")
val remoteP2pJniLibsDir = layout.buildDirectory.dir("generated/remoteP2p/jniLibs")
val remoteP2pNativeSourceDir = layout.projectDirectory.dir("src/remoteP2pNative/java").asFile
val skipNativeBuild = providers.gradleProperty("lobbySkipNativeBuild").orElse("false").get().equals("true", ignoreCase = true)
val remoteP2pNativeInputs = fileTree(remoteP2pRootDir.asFile) {
    include("Cargo.toml", "Cargo.lock", "**/Cargo.toml", "**/Cargo.lock", "**/*.rs", "**/*.toml")
    exclude("target/**")
}

val releaseKeystorePath = System.getenv("LOBBY_KEYSTORE_PATH")?.let { file(it) }
val releaseKeystorePassword = System.getenv("KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("KEY_ALIAS")
val releaseKeyPassword = System.getenv("KEY_PASSWORD")

android {
    namespace = "app.localbridge"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.codexed.lobby"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseKeystorePath != null) {
            create("release") {
                storeFile = releaseKeystorePath
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "app_name", "LoBBY")
            signingConfig = signingConfigs.getByName("debug")
        }
        getByName("release") {
            resValue("string", "app_name", "LoBBY")
            if (releaseKeystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("debug") {
            java.srcDir(remoteP2pNativeSourceDir)
            java.srcDir(remoteP2pGeneratedDir.get().asFile)
            jniLibs.srcDir(remoteP2pJniLibsDir.get().asFile)
        }
        getByName("release") {
            java.srcDir(remoteP2pNativeSourceDir)
            java.srcDir(remoteP2pGeneratedDir.get().asFile)
            jniLibs.srcDir(remoteP2pJniLibsDir.get().asFile)
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation(platform("androidx.compose:compose-bom:2025.01.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.adamglin:phosphor-icon:1.0.0")
    // Native Direct P2P runtime (Rust UniFFI bindings, JNA, coroutines).
    implementation(project(":plugins:remote-connectivity"))
    implementation("net.java.dev.jna:jna:5.15.0@aar")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
}

val remoteP2pCargoNdk = tasks.register<Exec>("remoteP2pCargoNdk") {
    group = "remote p2p"
    description = "Cross-compiles lobby-p2p-ffi for Android ABIs using cargo-ndk"
    workingDir(remoteP2pRootDir.asFile)
    val outputDir = remoteP2pJniLibsDir.get().asFile
    inputs.files(remoteP2pNativeInputs)
    outputs.dir(outputDir)
    onlyIf { !skipNativeBuild }
    doFirst {
        outputDir.mkdirs()
    }
    commandLine(
        "cargo", "ndk",
        "--platform", "26",
        "-t", "arm64-v8a",
        "-t", "armeabi-v7a",
        "-t", "x86_64",
        "-o", outputDir.absolutePath,
        "build",
        "--release",
        "-p", "lobby-p2p-ffi"
    )
}

val remoteP2pGenerateBindings = tasks.register<Exec>("remoteP2pGenerateBindings") {
    dependsOn(remoteP2pCargoNdk)
    group = "remote p2p"
    description = "Generates Kotlin UniFFI bindings for lobby-p2p-ffi"
    workingDir(remoteP2pRootDir.asFile)
    val outDir = remoteP2pGeneratedDir.get().asFile
    val libraryFile = remoteP2pJniLibsDir
        .get()
        .file("arm64-v8a/liblobby_p2p_ffi.so")
        .asFile
    inputs.files(remoteP2pNativeInputs)
    inputs.file(libraryFile)
    inputs.file(rootProject.file("remote-p2p/lobby-p2p-ffi/uniffi.toml"))
    inputs.file(rootProject.file("remote-p2p/uniffi/android.toml"))
    outputs.dir(outDir)
    onlyIf { !skipNativeBuild }
    doFirst {
        outDir.deleteRecursively()
        outDir.mkdirs()
    }
    commandLine(
        "cargo", "run", "--quiet", "-p", "lobby-p2p-ffi", "--bin", "uniffi-bindgen", "--",
        "generate",
        "--language", "kotlin",
        "--out-dir", outDir.absolutePath,
        "--config", rootProject.file("remote-p2p/uniffi/android.toml").absolutePath,
        "--no-format",
        "--metadata-no-deps",
        libraryFile.absolutePath
    )
}

tasks.configureEach {
    val nativeVariant = name.contains("Debug") || name.contains("Release")
    if (nativeVariant) {
        when {
            name.startsWith("pre") && name.endsWith("Build") ->
                dependsOn(remoteP2pGenerateBindings)
            (name.startsWith("compile") && name.contains("Kotlin")) ||
                (name.startsWith("merge") && name.contains("JniLibFolders")) ->
                dependsOn(remoteP2pCargoNdk, remoteP2pGenerateBindings)
        }
    }
}

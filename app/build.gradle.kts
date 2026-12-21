plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersionCode = providers.gradleProperty("versionCode").orElse("8").get().toInt()
val appVersionName = providers.gradleProperty("versionName").orElse("0.8.0-alpha").get()

val experimentalRemoteP2p = providers.gradleProperty("lobby.experimental.remoteP2p")
    .orNull
    ?.equals("true", ignoreCase = true) == true
val remoteP2pRootDir = rootProject.layout.projectDirectory.dir("remote-p2p")
val remoteP2pGeneratedDir = layout.buildDirectory.dir("generated/remoteP2p/kotlin")
val remoteP2pJniLibsDir = layout.buildDirectory.dir("generated/remoteP2p/jniLibs")
val remoteP2pPlatformSourceDir = layout.projectDirectory.dir(
    if (experimentalRemoteP2p) "src/remoteP2pNative/java"
    else "src/remoteP2pStub/java"
).asFile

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
        create("release") {
            if (releaseKeystorePath != null) {
                storeFile = releaseKeystorePath
            }
            storePassword = releaseKeystorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = if (experimentalRemoteP2p) ".debug.p2p" else ".debug"
            versionNameSuffix = if (experimentalRemoteP2p) "-debug-p2p" else "-debug"
            resValue("string", "app_name", if (experimentalRemoteP2p) "LoBBY P2P" else "LoBBY")
            signingConfig = signingConfigs.getByName("debug")
        }
        getByName("release") {
            resValue("string", "app_name", "LoBBY")
            signingConfig = signingConfigs.getByName("release")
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

    sourceSets.getByName("main") {
        java.srcDir(remoteP2pPlatformSourceDir)
        if (experimentalRemoteP2p) {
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
    if (experimentalRemoteP2p) {
        // Public plugin API contract + UniFFI runtime dependencies.
        implementation(project(":plugins:remote-connectivity"))
        implementation("net.java.dev.jna:jna:5.15.0@aar")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    }
}

if (experimentalRemoteP2p) {
    val remoteP2pCargoNdk = tasks.register<Exec>("remoteP2pCargoNdk") {
        group = "remote p2p"
        description = "Cross-compiles lobby-p2p-ffi for Android ABIs using cargo-ndk"
        workingDir(remoteP2pRootDir.asFile)
        val outputDir = remoteP2pJniLibsDir.get().asFile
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
        outputs.upToDateWhen { false }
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
        inputs.file(libraryFile)
        inputs.file(rootProject.file("remote-p2p/lobby-p2p-ffi/uniffi.toml"))
        inputs.file(rootProject.file("remote-p2p/uniffi/android.toml"))
        outputs.dir(outDir)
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
        when {
            name == "preBuild" -> dependsOn(remoteP2pGenerateBindings)
            (name.startsWith("compile") && name.contains("Kotlin")) ||
                (name.startsWith("merge") && name.contains("JniLibFolders")) ->
                dependsOn(remoteP2pCargoNdk, remoteP2pGenerateBindings)
        }
    }
}

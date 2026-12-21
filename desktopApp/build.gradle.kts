import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

val desktopVersionName = providers.gradleProperty("versionName").orElse("0.8.0-alpha").get()
val desktopPackageVersion = desktopVersionName.substringBefore('-')

val experimentalRemoteP2p = providers.gradleProperty("lobby.experimental.remoteP2p")
    .orNull
    ?.equals("true", ignoreCase = true) == true
val remoteP2pRoot = rootProject.layout.projectDirectory.dir("remote-p2p")
val remoteP2pGeneratedDir = layout.buildDirectory.dir("generated/remoteP2p/kotlin")
val remoteP2pAppResourcesDir = layout.buildDirectory.dir("remoteP2p/appResources")
val remoteP2pHostLibraryName = System.mapLibraryName("lobby_p2p_ffi")
val remoteP2pHostLibrary = remoteP2pRoot.dir("target/debug").file(remoteP2pHostLibraryName)
val remoteP2pHostOsName = System.getProperty("os.name").orEmpty().lowercase()
val remoteP2pHostOsId = when {
    remoteP2pHostOsName.startsWith("windows") -> "windows"
    remoteP2pHostOsName.startsWith("mac") -> "macos"
    else -> "linux"
}
val remoteP2pHostArchId = when (System.getProperty("os.arch").orEmpty().lowercase()) {
    "x86_64", "amd64" -> "x64"
    "aarch64", "arm64" -> "arm64"
    else -> System.getProperty("os.arch").orEmpty().lowercase()
}
val remoteP2pHostTargetId = "$remoteP2pHostOsId-$remoteP2pHostArchId"
val remoteP2pAppResourcesTargetDir =
    layout.buildDirectory.dir("remoteP2p/appResources/$remoteP2pHostTargetId")
val remoteP2pPlatformSourceDir = layout.projectDirectory.dir(
    if (experimentalRemoteP2p) "src/remoteP2pNative/kotlin"
    else "src/remoteP2pStub/kotlin"
).asFile
val remoteP2pPlatformTestSourceDir =
    layout.projectDirectory.dir("src/remoteP2pNativeTest/kotlin").asFile

kotlin {
    jvmToolchain(17)
}

// WebDAV-UI/scripts/build-interfaces.mjs writes the offline browser bundle to
// app/src/main/assets/webdav. Reuse the generated folder as classpath
// resources so desktop packages ship the same rich UI as Android.
sourceSets {
    main {
        resources.srcDir(rootProject.file("app/src/main/assets"))
        kotlin.srcDir(remoteP2pPlatformSourceDir)
        if (experimentalRemoteP2p) {
            kotlin.srcDir(remoteP2pGeneratedDir.get().asFile)
        }
    }
    if (experimentalRemoteP2p) {
        test {
            kotlin.srcDir(remoteP2pPlatformTestSourceDir)
        }
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("com.adamglin:phosphor-icon:1.0.0")
    implementation("org.jmdns:jmdns:3.5.9")
    implementation("org.json:json:20240303")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    testImplementation("org.jetbrains.compose.ui:ui-test:1.7.3")
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    if (experimentalRemoteP2p) {
        // Public plugin API contract + UniFFI runtime dependencies.
        implementation(project(":plugins:remote-connectivity"))
        implementation("net.java.dev.jna:jna:5.15.0")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty(
        "lobby.screenshotDir",
        layout.buildDirectory.dir("screenshots").get().asFile.absolutePath
    )
}

if (experimentalRemoteP2p) {
    val remoteP2pHostCargo = tasks.register<Exec>("remoteP2pHostCargo") {
        group = "remote p2p"
        description = "Builds the host lobby-p2p-ffi native library"
        workingDir(remoteP2pRoot.asFile)
        commandLine("cargo", "build", "-p", "lobby-p2p-ffi")
        outputs.upToDateWhen { false }
    }

    val remoteP2pGenerateBindings = tasks.register<Exec>("remoteP2pGenerateBindings") {
        dependsOn(remoteP2pHostCargo)
        group = "remote p2p"
        description = "Generates Kotlin UniFFI bindings for the desktop runtime"
        workingDir(remoteP2pRoot.asFile)
        val outDir = remoteP2pGeneratedDir.get().asFile
        inputs.file(remoteP2pHostLibrary)
        inputs.file(rootProject.file("remote-p2p/lobby-p2p-ffi/uniffi.toml"))
        inputs.file(rootProject.file("remote-p2p/uniffi/desktop.toml"))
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
            "--config", rootProject.file("remote-p2p/uniffi/desktop.toml").absolutePath,
            "--no-format",
            "--metadata-no-deps",
            remoteP2pHostLibrary.asFile.absolutePath
        )
    }

    val remoteP2pStageResources = tasks.register<Copy>("remoteP2pStageResources") {
        group = "remote p2p"
        description = "Stages the native P2P library into Compose app resources"
        dependsOn(remoteP2pHostCargo)
        from(remoteP2pHostLibrary)
        into(remoteP2pAppResourcesTargetDir)
    }

    tasks.named("compileKotlin") {
        dependsOn(remoteP2pGenerateBindings)
    }
    tasks.named("compileTestKotlin") {
        dependsOn(remoteP2pGenerateBindings)
    }
    tasks.test {
        dependsOn(remoteP2pHostCargo, remoteP2pGenerateBindings)
        systemProperty("lobby.p2p.native.dir", remoteP2pHostLibrary.asFile.absolutePath)
    }
    // Compose registers prepareAppResources during afterEvaluate.
    tasks.matching { it.name == "prepareAppResources" }.configureEach {
        dependsOn(remoteP2pStageResources)
    }
}

compose.desktop {
    application {
        mainClass = "app.localbridge.desktop.MainKt"

        nativeDistributions {
            if (experimentalRemoteP2p) {
                appResourcesRootDir.set(remoteP2pAppResourcesDir)
            }
            targetFormats(TargetFormat.Msi, TargetFormat.Deb, TargetFormat.Rpm)
            modules("jdk.httpserver", "jdk.crypto.ec")
            packageName = "LoBBY"
            packageVersion = desktopPackageVersion
            description = "Local-first file sharing for Android, Windows, and Linux"
            vendor = "Code-xed"
            windows {
                menuGroup = "LoBBY"
                shortcut = true
                perUserInstall = true
                upgradeUuid = "061712b5-f572-52c2-a8d1-00a12cc805bb"
            }
            linux {
                iconFile.set(project.file("icons/lobby.png"))
                shortcut = true
                menuGroup = "Network"
                appCategory = "net"
                appRelease = "1"
                debMaintainer = "28662600+Code-xed@users.noreply.github.com"
                rpmLicenseType = "Apache-2.0"
            }
        }
    }
}

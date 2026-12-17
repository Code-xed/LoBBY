import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

val desktopVersionName = providers.gradleProperty("versionName").orElse("0.8.0-alpha").get()
val desktopPackageVersion = desktopVersionName.substringBefore('-')

kotlin {
    jvmToolchain(17)
}

// WebDAV-UI/scripts/build-interfaces.mjs writes the offline browser bundle to
// app/src/main/assets/webdav. Reuse the generated folder as classpath
// resources so desktop packages ship the same rich UI as Android.
sourceSets {
    main {
        resources.srcDir(rootProject.file("app/src/main/assets"))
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
}

tasks.test {
    useJUnitPlatform()
    systemProperty(
        "lobby.screenshotDir",
        layout.buildDirectory.dir("screenshots").get().asFile.absolutePath
    )
}

compose.desktop {
    application {
        mainClass = "app.localbridge.desktop.MainKt"

        nativeDistributions {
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

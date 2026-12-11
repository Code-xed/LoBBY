import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("com.adamglin:phosphor-icon:1.0.0")
    implementation("org.jmdns:jmdns:3.5.9")
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "app.localbridge.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            modules("jdk.httpserver", "jdk.crypto.ec")
            packageName = "LoBBY"
            packageVersion = "0.8.0"
            description = "Local-first Android and Windows file sharing"
            vendor = "Code-xed"
            windows {
                menuGroup = "LoBBY"
                shortcut = true
                perUserInstall = true
            }
        }
    }
}

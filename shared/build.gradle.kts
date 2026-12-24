plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "LoBBYShared"
            isStatic = true
        }
    }

    sourceSets {
        // JVM-only code shared by Android and desktop (JCA crypto, java.io, etc.).
        // Keeping this out of commonMain is what lets the iOS targets compile.
        val jvmSharedMain = create("jvmSharedMain") {
            dependsOn(getByName("commonMain"))
        }
        getByName("androidMain").dependsOn(jvmSharedMain)
        getByName("desktopMain").dependsOn(jvmSharedMain)

        // Wire the shared iOS source set explicitly because the default
        // hierarchy template is skipped when custom dependsOn edges are used.
        val iosMain = maybeCreate("iosMain")
        iosMain.dependsOn(getByName("commonMain"))
        getByName("iosArm64Main").dependsOn(iosMain)
        getByName("iosSimulatorArm64Main").dependsOn(iosMain)
        getByName("iosX64Main").dependsOn(iosMain)
        jvmSharedMain.dependencies {
            // Provided by android.jar on Android and by desktopApp's runtime dependency.
            compileOnly("org.json:json:20240303")
        }

        androidMain.dependencies {
            implementation("androidx.core:core-ktx:1.15.0")
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.components.resources)
            implementation("com.adamglin:phosphor-icon:1.0.0")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

android {
    namespace = "app.localbridge.shared"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "app.localbridge.shared.resources"
}
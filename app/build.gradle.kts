import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.baselineprofile)
}

// Release signing is read from an untracked keystore.properties (see docs/RELEASE_GUIDE.md).
// Without it, release artifacts are produced unsigned — never with a made-up key.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Backend base URL baked into the build (no secrets — only an address).
// Debug defaults to the emulator's host loopback; release must be given explicitly.
val releaseBackendUrl = providers.gradleProperty("efai.backendUrl").orNull ?: ""
val debugBackendUrl = providers.gradleProperty("efai.debugBackendUrl").orNull ?: "http://10.0.2.2:8080"

android {
    namespace = "app.efai"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.ahmetefe.efai"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "0.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                // Passwords may be left out of the file and given per build through the environment
                // (scripts/sign-release.ps1 asks for them and never writes them to disk).
                storePassword = keystoreProps.getProperty("storePassword") ?: System.getenv("EFAI_STORE_PASSWORD")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword") ?: System.getenv("EFAI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            resValue("string", "efai_backend_url", debugBackendUrl)
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            resValue("string", "efai_backend_url", releaseBackendUrl)
            signingConfig = signingConfigs.findByName("release")
        }
        // Release code (R8, not debuggable) signed with the local debug key, installed next to the
        // real app. Only for performance measurements (gfxinfo/Perfetto); never uploaded anywhere.
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".bench"
            versionNameSuffix = "-bench"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isProfileable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        resValues = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/io.netty.versions.properties", "DebugProbesKt.bin")
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // A rare CriticalFlowsTest failure was lost when the next run overwrote the report: failed
        // tests now print their name and full stack trace to the build log.
        unitTests.all {
            it.testLogging {
                events("failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                showStandardStreams = false
            }
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    // Installs the bundled Baseline Profile on devices without Play's cloud profiles (sideloads).
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:scene"))
    implementation(project(":feature:home"))
    implementation(project(":feature:chat"))
    implementation(project(":feature:universe"))
    implementation(project(":feature:games"))
    implementation(project(":feature:avatar"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.okio.fakefilesystem)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.androidx.datastore.preferences)
}

// Build types the Baseline Profile plugin adds for generation/measurement only are installed on
// the local emulator, so they use the debug key, never the upload key. finalizeDsl runs after the
// plugin has created and configured them.
androidComponents {
    finalizeDsl { ext ->
        ext.buildTypes
            .filter { it.name.startsWith("nonMinified") || (it.name.startsWith("benchmark") && it.name != "benchmark") }
            .forEach { it.signingConfig = ext.signingConfigs.getByName("debug") }
    }
}

// Baseline Profile: generated on a connected device/emulator (API 33+) with
//   ./gradlew :app:generateReleaseBaselineProfile
// and committed under app/src/release/generated/baselineProfiles. Builds only read the file.
baselineProfile {
    automaticGenerationDuringBuild = false
    saveInSrc = true
}

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.baselineprofile)
    alias(libs.plugins.roborazzi)
    alias(libs.plugins.compose.stability.analyzer)
}

// Release signing is read from the environment only; no release secret lives in the repo.
// The preview signing config below uses a committed, public test key on purpose.
val releaseKeystore: String? = System.getenv("EVO_KEYSTORE_PATH")

android {
    namespace = "in.evorez.browser"
    compileSdk = libs.versions.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.compileSdkMinor.get().toInt()

    defaultConfig {
        applicationId = "in.evorez.evo"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 32
        versionName = "0.6.0-legacy.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Preview (test) builds: one permanent, public test key, so every preview APK
        // installs as an update over the previous one instead of failing with a signing
        // mismatch. This key signs ONLY the ".preview" application id — a separate app
        // from the signed release — so being public costs nothing: it can never sign an
        // update to the real app. Never use it for the release build type.
        create("preview") {
            storeFile = rootProject.file("gradle/evo-preview.p12")
            storeType = "PKCS12"
            storePassword = "evo-preview-test"
            keyAlias = "evo-preview"
            keyPassword = "evo-preview-test"
        }
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("EVO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("EVO_KEY_ALIAS")
                keyPassword = System.getenv("EVO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            enableUnitTestCoverage = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // Release code path (R8 + resource shrinking) signed with the permanent preview
        // test key so it can be installed for size, startup and smoke testing, and so
        // each published test build updates over the last. It is only ever published as
        // a marked test pre-release (.github/workflows/release.yml).
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            signingConfig = signingConfigs.getByName("preview")
            matchingFallbacks += "release"
        }
        // Baseline-profile generation variant: release code without obfuscation,
        // so recorded rules match the shipped signatures.
        create("benchmark") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release", "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
    }

    testOptions {
        unitTests {
            // Robolectric (screenshot tests) needs the merged debug manifest,
            // which declares the ComponentActivity compose hosts tests in.
            isIncludeAndroidResources = true
        }
    }
}

// Batch 3: bundle the publishers' EasyList/EasyPrivacy so protection is
// complete on the first frame of a fresh install or an upgrade. Runtime
// downloads still refresh them (BlockerManager prefers a downloaded file
// when present). The build fails loudly if neither publisher URL answers —
// shipping baseline-only silently is exactly the Batch-2 device failure.
val bundleFilterLists by tasks.registering {
    val outDir = layout.buildDirectory.dir("generated/filterlists/assets/filters")
    outputs.dir(outDir)
    doLast {
        val targets = mapOf(
            "easylist.txt" to listOf(
                "https://easylist.to/easylist/easylist.txt",
                "https://easylist-downloads.adblockplus.org/easylist.txt",
            ),
            "easyprivacy.txt" to listOf(
                "https://easylist.to/easylist/easyprivacy.txt",
                "https://easylist-downloads.adblockplus.org/easyprivacy.txt",
            ),
        )
        val dir = outDir.get().asFile.apply { mkdirs() }
        for ((name, urls) in targets) {
            val dest = File(dir, name)
            var done = false
            for (urlText in urls) {
                try {
                    val conn = (URL(urlText).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 30_000
                        readTimeout = 180_000
                        instanceFollowRedirects = true
                        setRequestProperty(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36",
                        )
                    }
                    conn.inputStream.use { input -> dest.outputStream().use { input.copyTo(it) } }
                    val lines = dest.readLines()
                    val first = lines.firstOrNull { it.isNotBlank() }.orEmpty()
                    check(lines.size > 10_000 && !first.startsWith("<")) { "not a filter list" }
                    done = true
                    break
                } catch (e: Exception) {
                    logger.warn("bundleFilterLists: $urlText failed (${e.message})")
                }
            }
            check(done) { "bundleFilterLists: could not fetch $name from any publisher URL" }
        }
    }
}

android {
    sourceSets {
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated/filterlists/assets").get().asFile)
        }
    }
}

tasks.named("preBuild") { dependsOn(bundleFilterLists) }

composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_compiler")
}

composeStabilityAnalyzer {
    enabled.set(true)
    stabilityValidation {
        enabled.set(true)
        outputDir.set(layout.projectDirectory.dir("stability"))
        failOnStabilityChange.set(true)
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// Hilt's processor reads Kotlin metadata, and the reader it ships with is older than this compiler.
configurations.configureEach {
    if (name.startsWith("hiltAnnotationProcessor") || name.startsWith("ksp")) {
        resolutionStrategy.force(libs.kotlin.metadata)
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:navigation"))
    implementation(project(":core:privacy"))
    implementation(project(":core:blocker"))
    implementation(project(":core:tabs"))
    implementation(project(":core:dns"))
    implementation(project(":core:reader"))
    implementation(project(":core:backup"))
    implementation(project(":core:downloads"))
    implementation(project(":core:engine"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.zxing.core)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.hilt.android)
    implementation(libs.androidx.profileinstaller)
    ksp(libs.hilt.compiler)
    baselineProfile(project(":baselineprofile"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.robolectric)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.espresso.web)
    androidTestImplementation(libs.androidx.test.uiautomator)
    debugImplementation(libs.compose.ui.test.manifest)
}

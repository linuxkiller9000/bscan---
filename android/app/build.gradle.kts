plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "com.scanfi.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.scanfi.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "0.1.9"

        // Realme 5 Pro is arm64. Dropping 32-bit and x86 keeps the APK about 3x smaller.
        ndk { abiFilters += listOf("arm64-v8a") }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // The release key lives in GitHub Actions secrets and is decoded to a temp file at build
        // time. Nothing about it is in the repo. Without those variables the release build stays
        // unsigned, so a build can never quietly fall back to a throwaway debug key: that is what
        // made every APK before v0.5.6 impossible to install over the previous one.
        create("release") {
            val keyStorePath = System.getenv("BSCAN_KEYSTORE_PATH")
            if (keyStorePath != null && File(keyStorePath).exists()) {
                storeFile = File(keyStorePath)
                storePassword = System.getenv("BSCAN_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BSCAN_KEY_ALIAS")
                keyPassword = System.getenv("BSCAN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release").takeIf {
                System.getenv("BSCAN_KEYSTORE_PATH") != null
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        // Models live in /models (single source of truth). Only the files below are shipped.
        getByName("main").assets.srcDir(rootProject.file("../models"))
    }

    androidResources {
        noCompress += listOf("onnx")
        // Ship the derived grid model only, not the 31 MB unmodified export it was cut from.
        ignoreAssetsPattern = "!.svn:!.git:.*:!CVS:!thumbs.db:!picasa.ini:uvdoc.onnx"
    }

    testOptions {
        unitTests {
            // Robolectric needs the app's resources to render a real screen on the JVM.
            isIncludeAndroidResources = true
            all { test ->
                // Screenshot tests write PNGs to look at; without this Roborazzi only compares.
                test.systemProperty("roborazzi.test.record", "true")
                // The full-size delta harness reads its inputs from the command line; forward them to the test JVM.
                listOf(
                    "delta.old", "delta.patch", "delta.new", "delta.sha256", "delta.report", "otsu.dir", "otsu.report",
                    "gutter.dir", "gutter.report", "split.photo",
                ).forEach { key ->
                    System.getProperty(key)?.let { test.systemProperty(key, it) }
                }
                // Compose and Robolectric keep process-wide state, and a render test that ran after a dozen
                // others once failed inside Compose's own layout with "unmeasured layout modifier" - green alone,
                // green on the next full run, red on one run in three. A suite that has to be re-run until it
                // passes is worse than no suite: it teaches the habit that buries a real failure.
                //
                // So the render classes always get one JVM per class (-Pisolate, UI package only) and the logic
                // tests, which touch no Compose, share one JVM because a fresh JVM each would cost a minute for
                // nothing. tools/check.sh runs both halves; running plain `testDebugUnitTest` deliberately skips
                // the render classes rather than running them unsafely.
                test.maxParallelForks = 1
                if (project.hasProperty("isolate")) {
                    test.forkEvery = 1
                    // Two forks at a time: the same isolation, half the wall clock. Each fork is a Robolectric
                    // JVM of its own, so nothing is shared between the classes that matters.
                    test.maxParallelForks = 2
                    test.filter { includeTestsMatching("com.scanfi.app.ui.*") }
                } else {
                    test.filter { excludeTestsMatching("com.scanfi.app.ui.*") }
                }
            }
        }
    }

    packaging {
        jniLibs { useLegacyPackaging = false }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.core)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.exifinterface)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.onnxruntime.android)
    implementation(libs.tesseract4android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}


import com.android.compose.screenshot.tasks.PreviewScreenshotValidationTask

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.screenshot)
    alias(libs.plugins.ksp)
}

android {
    namespace = "io.github.jpcottin.excusemyfrench"
    // AppFunctions requires compileSdk 37+ and targetSdk 36+
    compileSdk = 37

    // Required by the Compose Preview Screenshot Testing plugin (screenshotTest source set)
    experimentalProperties["android.experimental.enableScreenshotTest"] = true

    defaultConfig {
        applicationId = "io.github.jpcottin.excusemyfrench"
        minSdk = 30
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField(
            "String",
            "INSULT_API_URL",
            "\"https://excusemyfrench.herokuapp.com/api/v1/img\""
        )
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                test.jvmArgs("-Xmx2g")
            }
        }
    }
    packaging {
        resources.excludes += "META-INF/LICENSE.md"
        resources.excludes += "META-INF/LICENSE-notice.md"
    }
}

kotlin {
    compilerOptions {
        // The Compose Styles API (androidx.compose.foundation.style) is experimental.
        freeCompilerArgs.add("-opt-in=androidx.compose.foundation.style.ExperimentalFoundationStyleApi")
    }
}

ksp {
    arg("appfunctions:aggregateAppFunctions", "true")
}

// References are recorded on macOS but validated on Linux in CI; allow up to 1% of
// pixels to differ to absorb cross-platform text antialiasing and bitmap resampling.
// The plugin no longer has a screenshotTests extension, so the threshold goes on the task.
tasks.withType<PreviewScreenshotValidationTask>().configureEach {
    testEngineInput.threshold.set(0.01f)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    // Pin the app's coroutines to the version the Compose test libraries need at runtime
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.appfunctions)
    implementation(libs.androidx.appfunctions.service)
    ksp(libs.androidx.appfunctions.compiler)
    implementation(libs.okhttp)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    screenshotTestImplementation(platform(libs.androidx.compose.bom))
    screenshotTestImplementation(libs.androidx.ui.tooling)
    screenshotTestImplementation(libs.screenshot.validation.api)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.core.testing)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.core.ktx)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.mockk.android)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.core.testing)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

// connectedDebugAndroidTest resolves the Unified Test Platform (the Gradle work
// action that drives the device and its runtime libraries) only when the task
// starts, after the emulator has booted, so a Maven Central 429 at that point
// fails the leg with no retry. CI runs this task with the APK build instead,
// where gradle-retry.sh retries a failed download before the boot. Every
// configuration whose name says it belongs to the test platform is taken, so a
// plugin version that splits it over more configurations stays covered.
tasks.register("resolveTestPlatformDependencies") {
    description = "Downloads the Unified Test Platform dependencies of the instrumented tests."
    val testPlatform = files(
        configurations.matching { it.isCanBeResolved && it.name.contains("unified-test-platform") }
    )
    inputs.files(testPlatform)
    doLast { logger.lifecycle("Test platform: ${testPlatform.files.size} files") }
}

// Robolectric downloads its Android runtime jars from Maven Central itself, when
// the first test starts, outside Gradle: a 429 there fails the test run, and the
// jars are neither in the Gradle cache nor retried. Gradle resolves them here
// instead and the tests run Robolectric offline against that directory. The
// versions are the ones Robolectric (libs.versions.toml) maps to the SDK levels
// the tests ask for in @Config (30 and 34); after a Robolectric bump, a missing
// jar fails with the name of the version to put here.
// One configuration per jar: in a single one, Gradle would keep only the
// highest of the two versions of the same module.
val robolectricRuntime = listOf(
    "11-robolectric-6757853-i7",
    "14-robolectric-10818077-i7",
).mapIndexed { i, version ->
    configurations.create("robolectricRuntime$i") {
        isTransitive = false
        dependencies.add(project.dependencies.create("org.robolectric:android-all-instrumented:$version"))
    }
}
val syncRobolectricRuntime = tasks.register<Sync>("syncRobolectricRuntime") {
    from(robolectricRuntime)
    into(layout.buildDirectory.dir("robolectric-runtime"))
}
tasks.withType<Test>().configureEach {
    dependsOn(syncRobolectricRuntime)
    systemProperty("robolectric.offline", "true")
    systemProperty(
        "robolectric.dependency.dir",
        layout.buildDirectory.dir("robolectric-runtime").get().asFile.absolutePath,
    )
}

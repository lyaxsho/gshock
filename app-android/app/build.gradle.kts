plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Every CI build gets a higher versionCode (the GitHub Actions run number), so a new APK installs over the old one.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

// Fixed signing key, so each new build installs over the old one.
// The key file is encrypted with a password that lives only in the repo secret SHOCKPING_KEY_PASSWORD.
val signingPassword: String? = System.getenv("SHOCKPING_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val signingFile = rootProject.file("signing/shockping.p12")

android {
    namespace = "dev.lyaxsh.shockping"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.lyaxsh.shockping"
        minSdk = 33
        targetSdk = 35
        versionCode = buildNumber
        versionName = "0.4.$buildNumber"
    }

    signingConfigs {
        if (signingPassword != null && signingFile.exists()) {
            create("shockping") {
                storeFile = signingFile
                storeType = "PKCS12"
                storePassword = signingPassword
                keyAlias = "shockping"
                keyPassword = signingPassword
            }
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("shockping")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = false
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
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("roborazzi.test.record", "true") }
    }
    // Screenshot tests (Robolectric + Roborazzi) only run with -Pscreens, so a problem there never blocks the APK.
    if (project.hasProperty("screens")) {
        sourceSets["test"].java.srcDir("src/screenshotTest/java")
    }

    // APK file named with its version, e.g. ShockPing-v0.3.12-debug.apk
    applicationVariants.all {
        val variant = this
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "ShockPing-v${variant.versionName}-${variant.buildType.name}.apk"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    if (project.hasProperty("screens")) {
        testImplementation("org.robolectric:robolectric:4.14.1")
        testImplementation("io.github.takahirom.roborazzi:roborazzi:1.26.0")
        testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.26.0")
        testImplementation("androidx.test.ext:junit:1.2.1")
        testImplementation(composeBom)
        testImplementation("androidx.compose.ui:ui-test-junit4")
        debugImplementation("androidx.compose.ui:ui-test-manifest")
    }
}

plugins { id("com.android.application") }

android {
    namespace = "io.github.tellyskin"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.tellyskin"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    // Only the release workflow has the key. Without it, a release build is not signed.
    val keystore = providers.environmentVariable("TELLYSKIN_KEYSTORE").orNull
    if (keystore != null) signingConfigs.create("release") {
        storeFile = file(keystore)
        storePassword = providers.environmentVariable("TELLYSKIN_KEYSTORE_PASSWORD").get()
        keyAlias = providers.environmentVariable("TELLYSKIN_KEY_ALIAS").get()
        keyPassword = providers.environmentVariable("TELLYSKIN_KEY_PASSWORD").get()
    }
    buildTypes { release { signingConfig = signingConfigs.findByName("release") } }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The tests also read these. Without this line Gradle would skip them when only a theme changed.
tasks.withType<Test>().configureEach { inputs.files(rootProject.fileTree("themes"), rootProject.file("docs/theme-format.md")) }

dependencies {
    // The camera player. Android's own cannot play these streams with little delay.
    implementation("androidx.media3:media3-exoplayer-rtsp:1.11.2")
    testImplementation("junit:junit:4.13.2")
    // Android includes org.json, but its copy for tests on a computer is empty.
    testImplementation("org.json:json:20261213")
    // Draws real Android views on a computer, so every theme can be checked without a TV.
    testImplementation("org.robolectric:robolectric:4.18.1")
}

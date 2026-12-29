import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

plugins { id("com.android.application") }

android {
    namespace = "io.github.tellyskin"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.tellyskin"
        minSdk = 26
        targetSdk = 36
        // The only place with the version. A release tag has to match it. Android compares the code: 1.2.3 is 10203.
        versionName = "0.1.1"
        versionCode = versionName!!.split('.').fold(0) { code, part -> code * 100 + part.toInt() }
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

/** Packs the themes that come with the app out of the theme library, so each exists only once. */
abstract class PackThemes : DefaultTask() {
    @get:Input abstract val names: ListProperty<String>
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val library: DirectoryProperty
    @get:OutputDirectory abstract val assets: DirectoryProperty

    @TaskAction fun pack() {
        val into = assets.get().asFile.resolve("themes")
        into.deleteRecursively()
        into.mkdirs()
        for (name in names.get()) ZipOutputStream(into.resolve("$name.tvtheme").outputStream()).use { zip ->
            val folder = library.get().asFile.resolve(name)
            for (file in folder.walk().filter { it.isFile && it.name != "README.md" && !it.name.startsWith(".") }.sorted()) {
                // Always the same time, so the same files give the same app.
                zip.putNextEntry(ZipEntry(file.relativeTo(folder).invariantSeparatorsPath).apply { time = 1767225600000 })
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}

val packThemes = tasks.register<PackThemes>("packThemes") {
    // The same as BUILT_IN in ThemeStore.kt.
    names = listOf("abyss", "black-silk", "city-rain", "deep-field", "dot-matrix", "eclipse", "high-ridge", "peacock", "silk", "stage")
    library = rootProject.layout.projectDirectory.dir("themes")
}
androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(packThemes, PackThemes::assets) }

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

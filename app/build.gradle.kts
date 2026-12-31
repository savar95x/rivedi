import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Single source of truth for the app version: version.properties at the repo root.
val appVersionName: String = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}.getProperty("VERSION_NAME").trim()

// 1.2.3 -> 10203. Always increases with the version, so every release installs as an update.
val appVersionCode: Int = appVersionName.split(".").map { it.toInt() }.let { (major, minor, patch) ->
    require(minor < 100 && patch < 100) { "Keep MINOR and PATCH below 100" }
    major * 10_000 + minor * 100 + patch
}

// The changelog inside the app (Settings → About → What's new): CHANGELOG.md copied into the APK's assets.
abstract class ChangelogAsset : DefaultTask() {
    @get:InputFile abstract val source: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun copy() {
        val dir = outputDir.get().asFile
        dir.mkdirs()
        source.get().asFile.copyTo(File(dir, "CHANGELOG.md"), overwrite = true)
    }
}

val changelogAsset = tasks.register<ChangelogAsset>("changelogAsset") {
    source.set(rootProject.layout.projectDirectory.file("CHANGELOG.md"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(changelogAsset, ChangelogAsset::outputDir)
    }
}

android {
    namespace = "dev.savar.rivedi"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.savar.rivedi"
        minSdk = 29
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        // Parakeet's native library (sherpa-onnx) is about 29 MB per kind of phone: only the one every current phone has.
        ndk { abiFilters += "arm64-v8a" }
    }

    // The release key is never in the repo (the old one, app/release.jks, was public and retired in 0.95.29).
    // CI writes it from the RIVEDI_KEYSTORE_* secrets and points RIVEDI_KEYSTORE_FILE at it. Without it (a local
    // build) the release build is signed with the debug key, which can't update a real install.
    val releaseKeystore = System.getenv("RIVEDI_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("RIVEDI_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RIVEDI_KEY_ALIAS")
                keyPassword = System.getenv("RIVEDI_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
        // Rivedi Dev: the release build under its own id, so it sits beside the real app on the owner's phone with
        // its own data. Built and installed from the laptop (scripts/dev.sh), never published. Its name, icon tile
        // and shortcut are in src/dev/res. Optimised like the release, so animations feel the same.
        create("dev") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    packaging {
        jniLibs {
            // Compressed in the APK, so an update is a much smaller download.
            useLegacyPackaging = true
            excludes += setOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so") // for C and C++ apps
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                test.maxHeapSize = "4g"
                test.systemProperty("shots.dir", layout.buildDirectory.dir("shots").get().asFile.absolutePath)
                // Robolectric fetches its Android runtime from Maven Central itself, outside Gradle's repositories:
                // send it through Google's mirror too (Sonatype's rate limit broke a test run in 0.58).
                test.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            }
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    // Pinned past the BOM: the BOM's stable material3 keeps the Expressive APIs internal.
    implementation("androidx.compose.material3:material3:1.5.0-alpha27")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.graphics:graphics-shapes:1.0.1")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Google sign-in for voice memos in the user's own Drive (app folder only); the Drive calls are plain REST.
    implementation("com.google.android.gms:play-services-auth:22.0.0")

    // Parakeet, speech to text on the phone (Parakeet.kt), and the bzip2 its model comes in.
    implementation("k2-fsa:sherpa-onnx:2.0.4@aar")
    implementation("org.apache.commons:commons-compress:1.26.1")

    // Unit tests (model, journal JSON, sync merge) and screenshot rendering (Robolectric, native graphics) in CI.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.voicetranslator"
    // Current AndroidX libraries require API 37.1 or newer to compile against.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.voicetranslator"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        // arm64 for phones, x86_64 for the emulator (CLAUDE.md).
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        // Where the language list is downloaded from, tried in order. jsDelivr serves the same
        // file from the GitHub repository through another network, so one host being down is not
        // enough to stop downloads. Comma-separated because buildConfigField has no list type.
        buildConfigField(
            "String",
            "CATALOG_URLS",
            "\"" + listOf(
                "https://raw.githubusercontent.com/tomassoderstrom-cmd/offline-voice-translator/main/catalog.json",
                "https://cdn.jsdelivr.net/gh/tomassoderstrom-cmd/offline-voice-translator@main/catalog.json",
            ).joinToString(",") + "\"",
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// sherpa-onnx (speech recognition and Piper TTS) is not on Maven Central. Rather than commit a
// 50 MB binary, the build downloads the release AAR once and checks its sha256 (docs/models.md).
// Pinned to 1.13.8: 2.x removed espeak-ng, which the Spanish Piper voice needs.
val sherpaAar: File = file("libs/sherpa-onnx-1.13.8.aar").also { aar ->
    if (aar.exists()) return@also
    val url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.8/sherpa-onnx-1.13.8.aar"
    val expected = "633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96"
    logger.lifecycle("Downloading $url")
    aar.parentFile.mkdirs()
    val tmp = File(aar.path + ".tmp")
    URI(url).toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
    val actual = MessageDigest.getInstance("SHA-256").digest(tmp.readBytes())
        .joinToString("") { "%02x".format(it) }
    if (actual != expected) {
        tmp.delete()
        throw GradleException("sherpa-onnx AAR checksum mismatch: $actual")
    }
    tmp.renameTo(aar)
}

// A copy of the repository's catalog.json goes into the APK as an asset, so a fresh install can
// show the language list and start downloads even when no catalog address can be reached.
abstract class BundleCatalogTask : DefaultTask() {
    @get:InputFile
    abstract val catalog: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        catalog.get().asFile.copyTo(File(out, "catalog.json"))
    }
}

val bundleCatalog = tasks.register<BundleCatalogTask>("bundleCatalog") {
    catalog.set(rootProject.layout.projectDirectory.file("catalog.json"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleCatalog, BundleCatalogTask::outputDir)
    }
}

dependencies {
    implementation(files(sherpaAar))
    // Bergamot translation, prebuilt (approved in M0, docs/models.md).
    implementation(libs.translatekit)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

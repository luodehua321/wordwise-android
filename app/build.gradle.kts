import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val releaseKeystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun releaseSigningProp(propKey: String, envKey: String): String? =
    releaseKeystoreProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

val useLegacyDebugSigning = providers.gradleProperty("legacyDebugSigning").orNull == "true"
val releaseStoreFilePath = releaseSigningProp("storeFile", "WORDWISE_RELEASE_STORE_FILE")
val releaseStorePassword = releaseSigningProp("storePassword", "WORDWISE_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = releaseSigningProp("keyAlias", "WORDWISE_RELEASE_KEY_ALIAS")
val releaseKeyPassword = releaseSigningProp("keyPassword", "WORDWISE_RELEASE_KEY_PASSWORD")
val hasReleaseSigning = !useLegacyDebugSigning &&
    releaseStoreFilePath != null &&
    rootProject.file(releaseStoreFilePath).isFile &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

android {
    namespace = "com.yuxuan.lingo"
    compileSdk = 35
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "com.yuxuan.lingo"
        minSdk = 26
        targetSdk = 35
        versionCode = 60
        versionName = "2.0.35"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        getByName("debug") {
            // The same debug certificate as v1.x. Keeping the key byte-identical
            // lets legacy debug installs update in place via -PlegacyDebugSigning=true.
            val existingKey = rootProject.file("keystore/wordwise-debug.keystore")
            if (existingKey.isFile) storeFile = existingKey
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    buildTypes {
        release {
            // Use the private release certificate when configured; fall back to debug
            // only on fresh clones without local credentials or when -PlegacyDebugSigning=true.
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    sourceSets {
        // Keep editable source data in the repository/debug build. Shipping the
        // same dictionary as JSON, SQLite and binary wastes ~13 MB compressed.
        getByName("main").assets.setSrcDirs(emptyList<String>())
        if (providers.gradleProperty("compactAssets").orNull != "true") {
            getByName("debug").assets.srcDir("src/main/assets")
        }
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// Large derived assets are excluded from Git; rebuild them from tracked inputs.
val prepareVocabulary by tasks.registering(Exec::class) {
    workingDir(rootProject.projectDir)
    commandLine(providers.gradleProperty("pythonExecutable").getOrElse("python3"), "tools/prepare_vocabulary.py")
    inputs.files(
        rootProject.file("tools/prepare_vocabulary.py"),
        file("src/main/assets/vocabulary.json"),
        file("src/main/assets/dictionary_sources.json"),
        file("src/main/assets/inflection_headwords.json"),
        file("src/main/assets/related_pronunciations.json"),
    )
    inputs.dir(file("schemas"))
    outputs.files(file("src/main/assets/prepared_vocabulary.db"), file("src/main/assets/prepared_vocabulary.bin"), file("src/main/assets/prepared_vocabulary.json"), file("src/main/assets/vocabulary_credits.dat"))
}
tasks.named("preBuild") { dependsOn(prepareVocabulary) }

abstract class StageCompactAssets : DefaultTask() {
    @get:InputDirectory abstract val inputDirectory: DirectoryProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction fun stage() {
        project.sync {
            from(inputDirectory)
            into(outputDirectory)
            // Learning fields only in SQLite/binary; credits remain in a separate archive.
            // Keep runtime assets, license notices and attribution files; exclude build-time scripts/raw dumps.
            exclude(
                "vocabulary.json",
                "**/*.py",
                "american_ipa_corrections.json",
                "meaning_references_v17.json",
                "oewn_detail_completions.json",
                "project_review_v13.json",
                "public_content_v17_applied.json",
                "public_pronunciations_v15.json",
                "public_relations_v17_applied.json",
                "british_ipa/en_UK.txt",
                "british_ipa/*.json",
                "british_ipa/*.json.gz",
                "level_sources/level_corrections.json",
                "level_sources/level_review_*.json",
                "level_sources/data/*.json",
            )
        }
    }
}
val stageCompactAssets by tasks.registering(StageCompactAssets::class) {
    dependsOn(prepareVocabulary)
    inputDirectory.set(layout.projectDirectory.dir("src/main/assets"))
    outputDirectory.set(layout.buildDirectory.dir("generated/compactAssets"))
}
androidComponents.onVariants { variant ->
    if (variant.buildType == "release" || providers.gradleProperty("compactAssets").orNull == "true") {
        variant.sources.assets?.addGeneratedSourceDirectory(stageCompactAssets, StageCompactAssets::outputDirectory)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}

plugins {
    id("com.android.application") version "8.13.0" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.28" apply false
}

// Keep ephemeral Gradle build outputs out of macOS Desktop/Documents/iCloud Drive
// so iCloud sync never creates "* 2.*" conflict copies inside intermediate build dirs.
val isMacCloudFolder = System.getProperty("os.name").startsWith("Mac", ignoreCase = true) &&
    rootProject.projectDir.absolutePath.let {
        it.contains("/Desktop/") || it.contains("/Documents/") || it.contains("/Mobile Documents/")
    }
if (isMacCloudFolder && providers.gradleProperty("inTreeBuildDir").orNull != "true") {
    val externalBuildRoot = file("${System.getProperty("user.home")}/Library/Caches/wordwise-android-build")
    layout.buildDirectory.set(externalBuildRoot.resolve("root"))
    subprojects {
        layout.buildDirectory.set(externalBuildRoot.resolve(name))
    }
}

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "EfAi"

// Pure Kotlin/JVM modules (build without the Android SDK).
include(":shared:protocol")
include(":core:domain")
include(":backend")

// Android modules. Set efai.jvmOnly=true to configure only the JVM modules
// (useful on CI runners or servers that build the backend without an Android SDK).
if (providers.gradleProperty("efai.jvmOnly").orNull != "true") {
    listOf(
        ":app", ":core:designsystem", ":core:data", ":core:scene",
        ":feature:home", ":feature:chat", ":feature:universe", ":feature:games",
        ":feature:avatar", ":feature:settings", ":baselineprofile",
    ).forEach { path ->
        // Only include modules that exist on disk (keeps partial checkouts configurable).
        if (file(path.removePrefix(":").replace(':', '/')).resolve("build.gradle.kts").exists()) include(path)
    }
}

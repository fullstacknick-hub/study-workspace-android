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

rootProject.name = "study-workspace-android"

// :core is plain Kotlin and builds anywhere. :app needs the Android SDK, so it is
// included only when one is configured (ANDROID_HOME or sdk.dir in local.properties).
include(":core")

val localProps = file("local.properties")
val hasSdk = System.getenv("ANDROID_HOME") != null ||
    (localProps.exists() && localProps.readText().contains("sdk.dir"))
if (hasSdk) include(":app")

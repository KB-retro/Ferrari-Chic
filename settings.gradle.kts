// Maven Central through Google's mirror first: Maven Central itself answers
// GitHub's runners with 429 (Too Many Requests) at times, failing the build.
pluginManagement { repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral() }
}
rootProject.name = "FerrariChic"
include(":app")
project(":app").projectDir = file("android/app")

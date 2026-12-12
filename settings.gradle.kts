pluginManagement {
    repositories {
        google()
        // Maven Central GCS mirror as a fallback for transient HTTP 429 responses.
        maven {
            name = "GoogleCloudMavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Maven Central GCS mirror as a fallback for transient HTTP 429 responses.
        maven {
            name = "GoogleCloudMavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
    }
}

rootProject.name = "bili-download"
include(":app", ":bilivdl-ui", ":bilimiao-grpc", ":bilimiao-grpc:proto", ":bilimiao-grpc:generator")

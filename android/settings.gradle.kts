// Normal builds use Google Maven / Maven Central / Gradle Plugin Portal.
// On Misal's build machine Java networking is blocked, so build-apk.sh
// pre-downloads dependencies into a local file repo and passes
// -Darjuna.localMirror=file:///path/to/local-maven. Default is unchanged.
pluginManagement {
    repositories {
        val localMirror = System.getProperty("arjuna.localMirror")
        if (localMirror != null) {
            maven { url = uri(localMirror) }
        } else {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        val localMirror = System.getProperty("arjuna.localMirror")
        if (localMirror != null) {
            maven { url = uri(localMirror) }
        } else {
            google()
            mavenCentral()
        }
    }
}
rootProject.name = "Arjuna"
include(":app")

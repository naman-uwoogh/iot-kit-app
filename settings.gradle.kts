pluginManagement {
    repositories {
        google ()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven ( uri("https://jitpack.io") )
        maven (  uri("https://repo.eclipse.org/content/repositories/paho-releases/") )
    }
}

rootProject.name = "ni"
include (":app")

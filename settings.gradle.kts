pluginManagement {
    repositories { google();
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "folio"
include(":reading")
include(":app")

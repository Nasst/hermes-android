pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "hermes-android"
include(":app")
include(":olimpo")
include(":comun")
include(":escritorio")

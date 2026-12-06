pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "Thirty"

include(":app")

// core:* is shared; each feature:* is a part of the app with its own screens (README.md).
include(":core:common")
include(":core:model")
include(":core:network")
include(":core:datastore")
include(":core:database")
include(":core:data")
include(":core:designsystem")
include(":core:ui")
include(":core:testing")
include(":feature:signin")
include(":feature:today")
include(":feature:thread")

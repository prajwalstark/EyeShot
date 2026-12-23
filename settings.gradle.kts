pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        // Google-hosted mirror of Maven Central (used first to avoid Central rate limits).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

rootProject.name = "EyeShot"

include(":app")

include(":core:common")
include(":core:designsystem")
include(":core:navigation")
include(":core:database")
include(":core:media")
include(":core:data")

include(":domain:models")
include(":domain:repository")
include(":domain:usecases")

include(":camera:pocket3")
include(":camera:action5pro")
include(":camera:integration")

include(":analysis:framedetection")
include(":analysis:scenedetection")
include(":analysis:movementanalysis")

include(":feature:home")
include(":feature:explore")
include(":feature:shotlibrary")
include(":feature:recreate")
include(":feature:shootmode")
include(":feature:projects")
include(":feature:settings")
include(":feature:references")

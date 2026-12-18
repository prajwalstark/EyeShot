plugins {
    id("eyeshot.android.library")
    id("eyeshot.android.compose")
    id("eyeshot.kotlin.serialization")
}

dependencies {
    "implementation"(project(":core:common"))
    "implementation"(project(":core:designsystem"))
    "implementation"(project(":core:navigation"))
    "implementation"(project(":domain:models"))
    "implementation"(project(":domain:repository"))
    "implementation"(project(":domain:usecases"))
    "implementation"(catalog.lib("androidx-core-ktx"))
    "implementation"(catalog.lib("androidx-lifecycle-runtime-compose"))
    "implementation"(catalog.lib("androidx-lifecycle-viewmodel-compose"))
    "implementation"(catalog.lib("androidx-navigation-compose"))
    "implementation"(catalog.lib("kotlinx-serialization-json"))
    "implementation"(catalog.lib("kotlinx-coroutines-android"))
    "implementation"(catalog.lib("coil-compose"))
    "implementation"(catalog.lib("androidx-activity-compose"))
}

plugins {
    id("eyeshot.android.library")
    id("eyeshot.android.compose")
    id("eyeshot.kotlin.serialization")
}
android { namespace = "com.eyeshot.core.navigation" }
dependencies {
    api(project(":domain:repository"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.navigation.compose)
}

plugins {
    id("eyeshot.android.library")
    id("eyeshot.android.compose")
}
android { namespace = "com.eyeshot.core.designsystem" }
dependencies {
    api(project(":domain:models"))
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.coil.compose)
}

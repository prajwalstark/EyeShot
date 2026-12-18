plugins { id("eyeshot.android.feature") }
android { namespace = "com.eyeshot.feature.shootmode" }
dependencies {
    implementation(project(":analysis:movementanalysis"))
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
}

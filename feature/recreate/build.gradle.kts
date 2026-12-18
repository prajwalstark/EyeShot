plugins { id("eyeshot.android.feature") }
android { namespace = "com.eyeshot.feature.recreate" }
dependencies {
    implementation(project(":core:media"))
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
}

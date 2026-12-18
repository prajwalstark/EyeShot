plugins { id("eyeshot.android.feature") }
android { namespace = "com.eyeshot.feature.settings" }
dependencies {
    implementation(project(":core:media"))
}

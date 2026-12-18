plugins { id("eyeshot.android.feature") }
android { namespace = "com.eyeshot.feature.projects" }
dependencies {
    implementation(project(":core:media"))
}

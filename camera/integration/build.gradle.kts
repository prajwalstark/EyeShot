plugins { id("eyeshot.android.library") }
android { namespace = "com.eyeshot.camera.integration" }
dependencies {
    api(project(":domain:models"))
    api(project(":domain:repository"))
    api(project(":camera:pocket3"))
    api(project(":camera:action5pro"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}

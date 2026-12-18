plugins { id("eyeshot.android.library") }
android { namespace = "com.eyeshot.analysis.frames" }
dependencies {
    api(project(":domain:models"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.litert)
}

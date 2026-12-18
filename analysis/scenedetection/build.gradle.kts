plugins { id("eyeshot.android.library") }
android { namespace = "com.eyeshot.analysis.scene" }
dependencies {
    api(project(":domain:models"))
    implementation(libs.kotlinx.coroutines.core)
}

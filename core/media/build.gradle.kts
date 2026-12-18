plugins { id("eyeshot.android.library") }
android { namespace = "com.eyeshot.core.media" }
dependencies {
    implementation(project(":domain:models"))
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
dependencies { testImplementation(libs.junit) }

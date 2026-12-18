plugins {
    id("eyeshot.android.library")
    id("eyeshot.android.room")
}
android { namespace = "com.eyeshot.core.database" }
dependencies {
    implementation(libs.kotlinx.coroutines.android)
}

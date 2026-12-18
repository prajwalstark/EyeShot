plugins { id("eyeshot.jvm.library") }
dependencies {
    api(project(":domain:models"))
    api(libs.kotlinx.coroutines.core)
}

plugins { id("eyeshot.android.library") }
android { namespace = "com.eyeshot.analysis.movement" }
dependencies {
    api(project(":domain:models"))
    api(project(":analysis:scenedetection"))
    implementation(libs.opencv)
    implementation(libs.kotlinx.coroutines.core)
}
android {
    sourceSets["test"].java.srcDir("../scenedetection/src/test/kotlin")
}

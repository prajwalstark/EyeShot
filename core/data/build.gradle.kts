plugins {
    id("eyeshot.android.library")
    id("eyeshot.kotlin.serialization")
}
android { namespace = "com.eyeshot.core.data" }
dependencies {
    api(project(":domain:repository"))
    implementation(project(":domain:usecases"))
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:media"))
    implementation(project(":camera:integration"))
    implementation(project(":analysis:framedetection"))
    implementation(project(":analysis:scenedetection"))
    implementation(project(":analysis:movementanalysis"))
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
}

android { testOptions { unitTests { isIncludeAndroidResources = true } } }

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.work.testing)
}

plugins {
    id("eyeshot.jvm.library")
    id("eyeshot.kotlin.serialization")
}
dependencies {
    api(libs.kotlinx.serialization.json)
}

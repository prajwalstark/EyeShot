plugins { id("eyeshot.jvm.library") }
dependencies {
    api(project(":domain:models"))
    implementation(project(":core:common"))
    testImplementation(project(":camera:pocket3"))
    testImplementation(project(":camera:action5pro"))
    testImplementation(libs.kotlin.reflect)
}

// Plugins are provided by the build-logic included build (see build-logic/convention).
// Each module applies convention plugins such as `eyeshot.android.library`.
tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}

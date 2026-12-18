plugins {
    id("org.jetbrains.kotlin.jvm")
}
configureJvm()
dependencies {
    "testImplementation"(catalog.lib("junit"))
}

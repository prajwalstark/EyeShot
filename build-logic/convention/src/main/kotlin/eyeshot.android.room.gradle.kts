plugins { id("com.google.devtools.ksp") }
extensions.configure<com.google.devtools.ksp.gradle.KspExtension> {
    arg("room.schemaLocation", "$projectDir/schemas")
}
dependencies {
    "api"(catalog.lib("room-runtime"))
    "implementation"(catalog.lib("room-ktx"))
    "ksp"(catalog.lib("room-compiler"))
}

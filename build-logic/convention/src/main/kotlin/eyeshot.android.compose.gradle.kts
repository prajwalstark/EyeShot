import com.android.build.api.dsl.LibraryExtension

plugins {
    id("org.jetbrains.kotlin.plugin.compose")
}

extensions.findByType(LibraryExtension::class.java)?.buildFeatures?.compose = true
extensions.findByType(com.android.build.api.dsl.ApplicationExtension::class.java)?.buildFeatures?.compose = true

dependencies {
    val bom = platform(catalog.lib("compose-bom"))
    "implementation"(bom)
    "implementation"(catalog.lib("compose-ui"))
    "implementation"(catalog.lib("compose-ui-graphics"))
    "implementation"(catalog.lib("compose-foundation"))
    "implementation"(catalog.lib("compose-material3"))
    "implementation"(catalog.lib("compose-material-icons-extended"))
    "implementation"(catalog.lib("compose-animation"))
    "implementation"(catalog.lib("compose-ui-tooling-preview"))
    "debugImplementation"(catalog.lib("compose-ui-tooling"))
}

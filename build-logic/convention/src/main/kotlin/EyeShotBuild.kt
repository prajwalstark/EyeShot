import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

val Project.catalog: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun VersionCatalog.version(alias: String): String = findVersion(alias).get().requiredVersion
fun VersionCatalog.lib(alias: String) = findLibrary(alias).get()

internal fun Project.configureAndroidCommon(ext: CommonExtension<*, *, *, *, *, *>) {
    ext.compileSdk = catalog.version("compileSdk").toInt()
    ext.defaultConfig.minSdk = catalog.version("minSdk").toInt()
    ext.compileOptions.sourceCompatibility = JavaVersion.VERSION_17
    ext.compileOptions.targetCompatibility = JavaVersion.VERSION_17
    ext.testOptions.unitTests.isReturnDefaultValues = true
    ext.lint.abortOnError = false
    extensions.getByType<KotlinAndroidProjectExtension>().apply {
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        compilerOptions.freeCompilerArgs.addAll(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
        )
    }
}

internal fun Project.configureJvm() {
    extensions.getByType<org.gradle.api.plugins.JavaPluginExtension>().apply {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    extensions.getByType<KotlinJvmProjectExtension>().apply {
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }
}

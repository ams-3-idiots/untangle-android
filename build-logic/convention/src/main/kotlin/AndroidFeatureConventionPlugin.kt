import com.untangle.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.project

/**
 * Convention for vertical-slice feature modules. Applies the Compose library +
 * Hilt conventions and injects the shared core dependencies every feature is
 * allowed to use per the module-dependency-contract. Features access datasources
 * (`core:database` / `core:datastore` / `core:network`) directly from their own
 * `data/` package and declare those coordinates in their own build file only when
 * actually used — there is no shared Repository layer (`core:data` was removed,
 * YAGNI). Features never depend on each other.
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        with(pluginManager) {
            apply("untangle.android.library.compose")
            apply("untangle.android.hilt")
        }
        dependencies {
            add("implementation", project(":core:model"))
            add("implementation", project(":core:common"))
            add("implementation", project(":core:designsystem"))
            add("implementation", project(":core:ui"))
            add("implementation", project(":core:navigation"))
            add("implementation", project(":core:analytics"))

            add("implementation", libs.findLibrary("androidx-hilt-navigation-compose").get())
            add("implementation", libs.findLibrary("androidx-lifecycle-viewmodel-compose").get())
            add("implementation", libs.findLibrary("androidx-lifecycle-runtime-compose").get())
            add("implementation", libs.findLibrary("androidx-navigation3-runtime").get())
            add("implementation", libs.findLibrary("androidx-navigation3-ui").get())
            add("implementation", libs.findLibrary("androidx-lifecycle-viewmodel-navigation3").get())
        }
    }
}

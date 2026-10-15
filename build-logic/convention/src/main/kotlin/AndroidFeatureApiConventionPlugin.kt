import com.untangle.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.project

class AndroidFeatureApiConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        with(pluginManager) {
            apply("untangle.android.library")
            apply("org.jetbrains.kotlin.plugin.serialization")
        }
        dependencies {
            add("api", project(":core:navigation"))
        }
    }
}

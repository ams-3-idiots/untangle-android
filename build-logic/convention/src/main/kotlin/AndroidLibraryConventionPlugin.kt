import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import com.untangle.FlavorDimension
import com.untangle.UntangleFlavor
import com.untangle.configureFlavors
import com.untangle.configureKotlinAndroid
import com.untangle.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        with(pluginManager) {
            apply("com.android.library")
        }
        extensions.configure<LibraryExtension> {
            configureKotlinAndroid(this)
            configureFlavors()
        }
        // prod는 스토어 빌드(release)만 존재한다 — prodDebug는 태스크 자체를 만들지 않는다.
        extensions.configure<LibraryAndroidComponentsExtension> {
            beforeVariants(
                selector()
                    .withFlavor(FlavorDimension.env.name, UntangleFlavor.prod.name)
                    .withBuildType("debug"),
            ) { it.enable = false }
        }
        dependencies {
            add("implementation", libs.findLibrary("androidx-core-ktx").get())
        }
    }
}

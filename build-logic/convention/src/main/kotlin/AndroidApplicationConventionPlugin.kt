import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.untangle.FlavorDimension
import com.untangle.UntangleFlavor
import com.untangle.configureFlavors
import com.untangle.configureKotlinAndroid
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        with(pluginManager) {
            apply("com.android.application")
        }
        extensions.configure<ApplicationExtension> {
            configureKotlinAndroid(this)
            configureFlavors()
            defaultConfig {
                targetSdk = 36
            }
        }
        // prod는 스토어 빌드(release)만 존재한다 — prodDebug는 태스크 자체를 만들지 않는다.
        extensions.configure<ApplicationAndroidComponentsExtension> {
            beforeVariants(
                selector()
                    .withFlavor(FlavorDimension.env.name, UntangleFlavor.prod.name)
                    .withBuildType("debug"),
            ) { it.enable = false }
        }
    }
}

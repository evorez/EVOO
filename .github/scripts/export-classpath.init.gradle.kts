import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.attributes.Attribute

// Copies every external class jar on the compile/test classpaths into build/export/cp.
gradle.projectsEvaluated {
    rootProject.allprojects {
        val typeAttr = Attribute.of("artifactType", String::class.java)
        val android = plugins.hasPlugin("com.android.library") || plugins.hasPlugin("com.android.application")
        val views = listOf(
            "debugCompileClasspath", "debugUnitTestRuntimeClasspath", "debugAndroidTestCompileClasspath",
            "compileClasspath", "testRuntimeClasspath",
        ).mapNotNull { configurations.findByName(it) }.map { cfg ->
            cfg.incoming.artifactView {
                isLenient = true
                componentFilter { it is ModuleComponentIdentifier }
                if (android) attributes { attribute(typeAttr, "android-classes-jar") }
            }.artifacts
        }
        val out = rootProject.layout.buildDirectory.dir("export/cp")
        tasks.register("exportClasspath") {
            notCompatibleWithConfigurationCache("development tool")
            doLast {
                val dir = out.get().asFile.apply { mkdirs() }
                views.forEach { arts ->
                    arts.artifacts.forEach { a ->
                        val id = a.id.componentIdentifier as ModuleComponentIdentifier
                        a.file.copyTo(dir.resolve("${id.group}__${id.module}__${id.version}.jar"), overwrite = true)
                    }
                }
            }
        }
    }
}

import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

val composeStabilityConfig = layout.projectDirectory.file("compose_compiler_config.conf")

subprojects {
    plugins.withId("org.jetbrains.kotlin.plugin.compose") {
        extensions.configure(ComposeCompilerGradlePluginExtension::class.java) {
            stabilityConfigurationFiles.add(composeStabilityConfig)
        }
    }

    afterEvaluate {
        val toolchains = extensions.findByType(JavaToolchainService::class.java)
        if (toolchains != null) {
            tasks.withType(JavaCompile::class.java).configureEach {
                javaCompiler.set(
                    toolchains.compilerFor {
                        languageVersion.set(JavaLanguageVersion.of(21))
                    },
                )
            }
        }
    }
}

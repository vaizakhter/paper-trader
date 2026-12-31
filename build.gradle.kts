plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.skie) apply false
}

val ktlint by configurations.creating

dependencies {
    ktlint(libs.ktlint.cli) {
        attributes {
            attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        }
    }
}

val kotlinFiles = listOf("**/*.kt", "**/*.kts", "!**/build/**")

tasks.register<JavaExec>("ktlintCheck") {
    description = "Checks the Kotlin style without changing files"
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    args(kotlinFiles)
}

tasks.register<JavaExec>("ktlintFormat") {
    description = "Formats the Kotlin files"
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    args(listOf("-F") + kotlinFiles)
}

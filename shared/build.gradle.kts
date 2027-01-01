import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.skie)
}

kotlin {
    jvmToolchain(17)
    compilerOptions { allWarningsAsErrors = true }

    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.getTest("DEBUG").linkerOpts("-lsqlite3")
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            binaryOption("bundleId", "io.github.vaizakhter.papertrader.kotlin")
            linkTaskProvider.configure { toolOptions.allWarningsAsErrors = true }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
            implementation(libs.ktor.client.core)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.sqldelight.native)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.sqldelight.jvm)
            implementation(libs.ktor.client.cio)
            implementation(libs.ktor.server.cio)
        }
    }
}

sqldelight {
    databases {
        create("PaperTraderDatabase") {
            packageName = "io.github.vaizakhter.papertrader.storage"
        }
    }
}

skie {
    analytics { disableUpload = true }
}

// Gradle has own settings for -q, which the gates use, and names no failing test there.
tasks.withType<Test>().configureEach {
    testLogging.quiet {
        events(TestLogEvent.FAILED)
        exceptionFormat = TestExceptionFormat.FULL
    }
}

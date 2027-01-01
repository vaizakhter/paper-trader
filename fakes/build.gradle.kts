import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.skie)
}

// The same name as in `shared`, because Swift imports `Shared` in every build (N-23).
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
            export(projects.shared)
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.shared)
            implementation(libs.coroutines.core)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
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

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.skie)
}

// Debug and Profile link this framework, and Release links the one of `shared` (N-23).
// Both have the same name, so Swift imports `Shared` in every build.
kotlin {
    jvmToolchain(17)
    compilerOptions { allWarningsAsErrors = true }

    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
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
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
    }
}

skie {
    analytics { disableUpload = true }
}

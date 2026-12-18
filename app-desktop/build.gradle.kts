import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.detekt)
}

kotlin {
    jvm()

    sourceSets {
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(project(":core:ui"))
            implementation(project(":core:math-engine"))
            implementation(project(":core:i18n-calendar"))
            implementation(project(":core:database"))
            implementation(project(":core:export-bi"))
        }
    }
}

compose.desktop {
    application {
        mainClass = "np.com.sudip.desktop.MainKt"
        nativeDistributions {
            targetFormats(
                TargetFormat.Dmg,
                TargetFormat.Pkg,
                TargetFormat.Msi,
                TargetFormat.Exe,
                TargetFormat.Deb,
                TargetFormat.Rpm,
                TargetFormat.AppImage,
            )
            packageName = "SUDIP-ERP"
            packageVersion = "1.0.0"
            description = "SUDIP — Smart Unified Digital Integrated Platform"
            vendor = "SUDIP Contributors"
            licenseFile.set(rootProject.file("LICENSE"))
        }
    }
}

detekt {
    config.setFrom(files("${rootProject.projectDir}/detekt.yml"))
    buildUponDefaultConfig = true
}

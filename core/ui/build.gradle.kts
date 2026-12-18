plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.detekt)
}

kotlin {
    jvm()
    js {
        browser()
    }
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(project(":core:math-engine"))
            implementation(project(":core:i18n-calendar"))
            implementation(project(":core:database"))
            implementation(project(":core:local-ai"))
            implementation(project(":core:export-bi"))
            implementation(project(":sudip-plugin-api"))
            implementation(project(":extensions:samples"))
            implementation(project(":sector:accounting-erp"))
            implementation(project(":sector:agritech"))
            implementation(project(":sector:healthcare"))
            implementation(project(":sector:logistics"))
            implementation(project(":sector:energy-utility"))
            implementation(project(":sector:hospitality"))
            implementation(project(":sector:education"))
            implementation(project(":sector:construction"))
            implementation(project(":sector:cooperative"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmTest.dependencies {
            implementation(compose.desktop.uiTestJUnit4)
            implementation(compose.desktop.currentOs)
        }
    }
}

detekt {
    config.setFrom(files("${rootProject.projectDir}/detekt.yml"))
    buildUponDefaultConfig = true
}

tasks.withType<Test> {
    systemProperty("user.home", "/data/user/0/com.vscodroid/files/home")
    systemProperty("skiko.library.path", "/data/user/0/com.vscodroid/files/home/.skiko")
}

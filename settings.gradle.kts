rootProject.name = "sudip-erp"

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(
    ":core:math-engine",
    ":core:i18n-calendar",
    ":core:database",
    ":core:local-ai",
    ":core:export-bi",
    ":core:ui",
    ":sudip-plugin-api",
    ":extensions:samples",
    ":sector:accounting-erp",
    ":sector:agritech",
    ":sector:healthcare",
    ":sector:logistics",
    ":sector:energy-utility",
    ":sector:hospitality",
    ":sector:education",
    ":sector:construction",
    ":sector:cooperative",
    ":app-desktop",
    ":app-web",
)

val hasAndroidSdk = System.getenv("ANDROID_HOME") != null ||
    System.getenv("ANDROID_SDK_ROOT") != null ||
    file("local.properties").takeIf { it.exists() }?.readText()?.contains("sdk.dir") == true ||
    providers.gradleProperty("sudip.enableAndroid").orNull == "true"

if (hasAndroidSdk) {
    include(":app-android")
}

val isMacOs = System.getProperty("os.name").lowercase().contains("mac")
val enableIos = isMacOs || providers.gradleProperty("sudip.enableIos").orNull == "true"
if (enableIos) {
    include(":app-ios")
}

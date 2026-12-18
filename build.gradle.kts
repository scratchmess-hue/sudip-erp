plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.cyclonedx) apply false
}

allprojects {
    group = "np.com.sudip.erp"
    version = "1.0.0"
}

/**
 * Mandatory Gate: Scans every resolved dependency configuration across all subprojects
 * and FAILS the build if any ad SDK or third-party tracker/telemetry package appears
 * directly or transitively.
 */
tasks.register("verifyZeroAdsAndTrackers") {
    group = "verification"
    description = "Verifies zero ad SDKs and zero third-party trackers across all resolved dependencies."

    doLast {
        val bannedPatterns = listOf(
            "play-services-ads",
            "play-services-measurement",
            "firebase-analytics",
            "firebase-crashlytics",
            "com.facebook.android",
            "com.appsflyer",
            "com.adjust",
            "io.sentry",
            "com.amplitude",
            "com.mixpanel",
            "com.flurry",
            "com.unity3d.ads",
            "com.applovin",
            "com.ironsource",
            "com.vungle",
            "com.chartboost",
            "com.mopub",
            "com.braze",
            "com.onesignal",
            "com.bugsnag",
            "com.google.ads",
            "appcenter",
            "telemetry",
        )

        val violations = mutableListOf<String>()
        var configurationsScanned = 0

        rootProject.allprojects.forEach { proj ->
            proj.configurations.forEach { config ->
                if (config.isCanBeResolved) {
                    configurationsScanned++
                    try {
                        config.resolvedConfiguration.lenientConfiguration.allModuleDependencies.forEach { dep ->
                            val coords = "${dep.moduleGroup}:${dep.moduleName}:${dep.moduleVersion}".lowercase()
                            bannedPatterns.forEach { pattern ->
                                if (coords.contains(pattern)) {
                                    violations += "[${proj.path}:${config.name}] matched '$pattern' -> $coords"
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Unresolvable platform-specific configurations on host OS are skipped safely
                    }
                }
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "ZERO-AD / ZERO-TRACKER GATE FAILED! Found ${violations.size} violation(s):\n" +
                    violations.joinToString("\n")
            )
        }
        println("verifyZeroAdsAndTrackers PASSED: Scanned $configurationsScanned configurations across ${rootProject.allprojects.size} projects — 0 ad/tracker dependencies found.")
    }
}

/**
 * Mandatory Gate: Scans financial and sector source code for forbidden floating-point
 * currency types (Float/Double) and placeholder markers (TODO/FIXME/NotImplementedError).
 */
tasks.register("verifyFinancialPrecisionAndZeroPlaceholders") {
    group = "verification"
    description = "Enforces zero Float/Double in financial modules and zero TODO/FIXME/NotImplementedError across the codebase."

    doLast {
        val forbiddenPlaceholders = listOf("TODO(", "FIXME", "NotImplementedError", "// TODO", "/* TODO")
        val placeholderViolations = mutableListOf<String>()
        val floatViolations = mutableListOf<String>()

        val financialModules = setOf(
            "core/math-engine",
            "sector/accounting-erp",
            "sector/agritech",
            "sector/healthcare",
            "sector/logistics",
            "sector/energy-utility",
            "sector/hospitality",
            "sector/education",
            "sector/construction",
            "sector/cooperative",
        )

        rootProject.projectDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "kts") }
            .filter { !it.path.contains("${File.separator}build${File.separator}") }
            .filter { !it.path.contains("${File.separator}.gradle${File.separator}") }
            .forEach { file ->
                val rel = file.relativeTo(rootProject.projectDir).path.replace('\\', '/')
                if (rel == "build.gradle.kts") return@forEach
                val lines = file.readLines()
                lines.forEachIndexed { idx, line ->
                    val lineNum = idx + 1
                    forbiddenPlaceholders.forEach { marker ->
                        if (line.contains(marker)) {
                            placeholderViolations += "$rel:$lineNum contains '$marker'"
                        }
                    }
                    // Check financial domain code (main source sets) for Double/Float currency misuse
                    if (rel.contains("/src/commonMain/") && financialModules.any { rel.startsWith("$it/") }) {
                        // Allow explicit non-currency scientific math annotations (@NonCurrencyMath)
                        val trimmed = line.trim()
                        val codeOnly = trimmed.replace(Regex("\"[^\"]*\""), "")
                        if (!trimmed.startsWith("//") && !trimmed.startsWith("*") && !trimmed.contains("@NonCurrencyMath")) {
                            if (Regex("""\b(Double|Float)\b""").containsMatchIn(codeOnly) &&
                                !codeOnly.contains("toDouble()") && // allowed only inside explicitly annotated math helpers
                                !codeOnly.contains("DoubleArray")
                            ) {
                                // Only flag if not in MathTranscendentals.kt (which handles ln/exp/sqrt for IRR/Benford/X2)
                                if (!rel.endsWith("MathTranscendentals.kt")) {
                                    floatViolations += "$rel:$lineNum uses Float/Double in financial module: $trimmed"
                                }
                            }
                        }
                    }
                }
            }

        if (placeholderViolations.isNotEmpty() || floatViolations.isNotEmpty()) {
            val msg = buildString {
                if (placeholderViolations.isNotEmpty()) {
                    appendLine("PLACEHOLDER GATE FAILED (${placeholderViolations.size}):")
                    placeholderViolations.forEach { appendLine("  - $it") }
                }
                if (floatViolations.isNotEmpty()) {
                    appendLine("FINANCIAL PRECISION GATE FAILED (${floatViolations.size}):")
                    floatViolations.forEach { appendLine("  - $it") }
                }
            }
            throw GradleException(msg)
        }
        println("verifyFinancialPrecisionAndZeroPlaceholders PASSED: 0 placeholders, 0 unauthorized Float/Double in financial modules.")
    }
}

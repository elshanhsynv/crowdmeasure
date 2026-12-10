package com.crowdmeasure.sdk.internal.measurement.collectors

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Guards against the Android 10 crash
 * `AbstractMethodError: abstract method "void android.location.LocationListener.onProviderDisabled"`.
 *
 * On API 29 (our minSdk) all four LocationListener methods are abstract; onProviderEnabled /
 * onProviderDisabled only became default methods in API 30. The code compiles against a newer
 * android.jar and lint does not flag it, and JVM unit tests also see the newer stubs, so a
 * behavioural test cannot catch it. Instead this scans every module's sources and requires each
 * LocationListener implementation to override all of its methods explicitly.
 */
class LocationListenerApi29GuardTest {

    private val requiredOverrides = listOf(
        "onLocationChanged",
        "onStatusChanged",
        "onProviderEnabled",
        "onProviderDisabled",
    )

    private val implementationPattern =
        Regex("""(object|class)\b[^{=]*:\s*[^{=]*\b(android\.location\.)?LocationListener\b""")

    @Test
    fun everyLocationListenerOverridesAllApi29AbstractMethods() {
        val repoRoot = findRepoRoot()
        val sources = repoRoot.walkTopDown()
            .onEnter { it.name != "build" && it.name != ".gradle" && !it.name.startsWith(".") }
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { "/src/test/" !in it.invariantSeparatorsPath }
            .toList()
        assertTrue("No sources found under $repoRoot", sources.isNotEmpty())

        val problems = mutableListOf<String>()
        var implementations = 0
        for (file in sources) {
            val text = file.readText()
            val count = implementationPattern.findAll(text).count()
            if (count == 0) continue
            implementations += count
            for (method in requiredOverrides) {
                val overrides = Regex("""override\s+fun\s+$method\b|\b$method\s*\(""").findAll(text).count()
                if (overrides < count) {
                    problems += "${file.relativeTo(repoRoot)}: $count LocationListener implementation(s) " +
                        "but only $overrides '$method' override(s)"
                }
            }
        }

        assertTrue("Expected at least one LocationListener (LocationCollector)", implementations > 0)
        if (problems.isNotEmpty()) {
            fail(
                "LocationListener implementations must override every method; on API 29 they are " +
                    "abstract and a missing one crashes with AbstractMethodError:\n" +
                    problems.joinToString("\n"),
            )
        }
    }

    private fun findRepoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").exists() || File(dir, "settings.gradle").exists()) return dir
            dir = dir.parentFile
        }
        error("Could not locate the Gradle root from ${File("").absolutePath}")
    }
}

/*
 * Copyright 2026 HushPine contributors
 * https://github.com/SysAdminDoc/HushPine
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Keeps duplicated build-graph pins and target hashes across Gradle scripts, the version catalog,
 * verification scripts, and README.md from drifting apart silently.
 */
class BuildConfigConsistencyTest {
    private fun repoRoot(): File {
        val here = File(".").canonicalFile
        return if (File(here, "settings.gradle.kts").isFile) here else here.parentFile
    }

    @Test
    fun `settings classpath Bouncy Castle and Guava pins match libs versions toml`() {
        val root = repoRoot()
        val toml = File(root, "gradle/libs.versions.toml").readText()
        val settings = File(root, "settings.gradle.kts").readText()

        val tomlBc = Regex("""(?m)^bouncycastle\s*=\s*"([^"]+)"""").find(toml)?.groupValues?.get(1)
        val tomlGuava = Regex("""(?m)^guava\s*=\s*"([^"]+)"""").find(toml)?.groupValues?.get(1)
        assertNotNull("bouncycastle missing from gradle/libs.versions.toml", tomlBc)
        assertNotNull("guava missing from gradle/libs.versions.toml", tomlGuava)

        val settingsBc = Regex("""requested\.group == "org\.bouncycastle"\)\s*\{\s*useVersion\("([^"]+)"\)""")
            .find(settings)?.groupValues?.get(1)
        val settingsGuava = Regex("""requested\.name == "guava"\)\s*\{\s*useVersion\("([^"]+)"\)""")
            .find(settings)?.groupValues?.get(1)

        assertEquals(
            "settings.gradle.kts Bouncy Castle pin must match gradle/libs.versions.toml",
            tomlBc,
            settingsBc,
        )
        assertEquals(
            "settings.gradle.kts Guava pin must match gradle/libs.versions.toml",
            tomlGuava,
            settingsGuava,
        )
    }

    @Test
    fun `gradle properties configures MaxMetaspaceSize for Gradle 9 daemons`() {
        val props = File(repoRoot(), "gradle.properties").readText()
        assertTrue(
            "gradle.properties must set -XX:MaxMetaspaceSize so standalone ./gradlew runs do not OOM",
            Regex("""(?m)^org\.gradle\.jvmargs\s*=.*-XX:MaxMetaspaceSize=\d+[mMgG]""").containsMatchIn(props),
        )
    }

    @Test
    fun `verify-injected-registers clean APK sha256 matches README supported target`() {
        val root = repoRoot()
        val readme = File(root, "README.md").readText()
        val verifier = File(root, "scripts/verify-injected-registers.ps1").readText()

        val readmeSha = Regex("""SHA-256 of the APK every patch was verified against:\s*`([0-9a-f]{64})`""")
            .find(readme)?.groupValues?.get(1)
        val verifierSha = Regex("""\${'$'}CleanApkSha256\s*=\s*'([0-9a-f]{64})'""")
            .find(verifier)?.groupValues?.get(1)

        assertNotNull("Could not find verified APK SHA-256 in README.md", readmeSha)
        assertNotNull("Could not find CleanApkSha256 in scripts/verify-injected-registers.ps1", verifierSha)
        assertEquals(
            "scripts/verify-injected-registers.ps1 CleanApkSha256 must match README.md",
            readmeSha,
            verifierSha,
        )
    }
}

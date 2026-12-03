package com.villain.mirc.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateManagerTest {

    @Test
    fun semanticVersionComparison_detectsNewerVersions() {
        assertTrue(GitHubReleaseParser.isNewerVersion("1.0.1", "1.0.0"))
        assertTrue(GitHubReleaseParser.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(GitHubReleaseParser.isNewerVersion("v1.1.0", "1.0.9"))
        assertTrue(GitHubReleaseParser.isNewerVersion("V2.0.0", "1.9.9"))
        assertTrue(GitHubReleaseParser.isNewerVersion("1.0.10", "1.0.9"))
        assertTrue(GitHubReleaseParser.isNewerVersion("1.0.0.1", "1.0.0"))
        assertTrue(GitHubReleaseParser.isNewerVersion("1.0.1", "1.0.1-beta1"))
    }

    @Test
    fun semanticVersionComparison_equalAndOlderAreNotNewer() {
        assertEquals(0, GitHubReleaseParser.compareVersions("1.0.0", "v1.0.0"))
        assertFalse(GitHubReleaseParser.isNewerVersion("1.0.0", "v1.0.0"))
        assertFalse(GitHubReleaseParser.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(GitHubReleaseParser.isNewerVersion("1.0.0", "1.0.1"))
        assertFalse(GitHubReleaseParser.isNewerVersion("v1.0.9", "1.1.0"))
        assertFalse(GitHubReleaseParser.isNewerVersion("1.0.1-beta1", "1.0.1"))
    }

    @Test
    fun parseLatestReleaseJson_prefersSignedReleaseApkOverDebug() {
        val rawJson = """
            {
              "tag_name": "v1.0.1",
              "name": "ViLLaiN Irc v1.0.1",
              "html_url": "https://github.com/sakfi/ViLLaiN-irc/releases/tag/v1.0.1",
              "body": "## What's New\n- In-app GitHub Releases auto-updater\n- Faster IRC reconnects",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 512,
                  "browser_download_url": "https://github.com/sakfi/ViLLaiN-irc/releases/download/v1.0.1/checksums.txt"
                },
                {
                  "name": "ViLLaiN-Irc-v1.0.1-debug.apk",
                  "size": 24500000,
                  "browser_download_url": "https://github.com/sakfi/ViLLaiN-irc/releases/download/v1.0.1/ViLLaiN-Irc-v1.0.1-debug.apk"
                },
                {
                  "name": "ViLLaiN-Irc-v1.0.1-release-unsigned.apk",
                  "size": 18200000,
                  "browser_download_url": "https://github.com/sakfi/ViLLaiN-irc/releases/download/v1.0.1/ViLLaiN-Irc-v1.0.1-release-unsigned.apk"
                },
                {
                  "name": "ViLLaiN-Irc-v1.0.1-release.apk",
                  "size": 18500000,
                  "browser_download_url": "https://github.com/sakfi/ViLLaiN-irc/releases/download/v1.0.1/ViLLaiN-Irc-v1.0.1-release.apk"
                }
              ]
            }
        """.trimIndent()

        val info = GitHubReleaseParser.parseLatestReleaseJson(rawJson)
        assertEquals("v1.0.1", info.tagName)
        assertEquals("1.0.1", info.version)
        assertEquals("ViLLaiN Irc v1.0.1", info.title)
        assertTrue(info.releaseNotes.contains("auto-updater"))
        val apk = requireNotNull(info.selectedApk)
        assertEquals("ViLLaiN-Irc-v1.0.1-release.apk", apk.name)
        assertEquals(18500000L, apk.sizeBytes)
        assertTrue(apk.downloadUrl.endsWith("ViLLaiN-Irc-v1.0.1-release.apk"))
    }

    @Test
    fun parseLatestReleaseJson_fallsBackToDebugAndGenericApk() {
        val debugOnlyJson = """
            {
              "tag_name": "v1.0.2",
              "name": "",
              "body": "Hotfix",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "size": 20000000,
                  "browser_download_url": "https://example.com/app-debug.apk"
                }
              ]
            }
        """.trimIndent()

        val debugInfo = GitHubReleaseParser.parseLatestReleaseJson(debugOnlyJson)
        assertEquals("ViLLaiN Irc v1.0.2", debugInfo.title)
        assertEquals("app-debug.apk", debugInfo.selectedApk?.name)

        val noApkJson = """
            {
              "tag_name": "v1.0.3",
              "name": "Source only",
              "body": "No APK attached",
              "assets": [
                {
                  "name": "notes.md",
                  "size": 120,
                  "browser_download_url": "https://example.com/notes.md"
                }
              ]
            }
        """.trimIndent()

        val noApkInfo = GitHubReleaseParser.parseLatestReleaseJson(noApkJson)
        assertNull(noApkInfo.selectedApk)
    }

    @Test
    fun formatByteSize_formatsHumanReadableUnits() {
        assertEquals("Unknown size", GitHubReleaseParser.formatByteSize(0L))
        assertEquals("512 B", GitHubReleaseParser.formatByteSize(512L))
        assertEquals("256 KB", GitHubReleaseParser.formatByteSize(256L * 1024L))
        assertEquals("18.5 MB", GitHubReleaseParser.formatByteSize((18.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun httpsValidation_allowsHttpsAndRejectsHttpRedirects() {
        val base = GitHubUpdateManager.validateHttpsUrl("https://github.com/sakfi/ViLLaiN-irc/releases/latest")
        assertEquals("https", base.protocol)

        val httpsRedirect = GitHubUpdateManager.resolveAndValidateHttpsRedirect(
            base,
            "https://objects.githubusercontent.com/release.apk",
        )
        assertEquals("https", httpsRedirect.protocol)

        val relativeRedirect = GitHubUpdateManager.resolveAndValidateHttpsRedirect(
            base,
            "/sakfi/ViLLaiN-irc/releases/download/v1.0.1/app.apk",
        )
        assertEquals("https", relativeRedirect.protocol)

        var httpUrlBlocked = false
        try {
            GitHubUpdateManager.validateHttpsUrl("http://github.com/sakfi/ViLLaiN-irc")
        } catch (_: java.io.IOException) {
            httpUrlBlocked = true
        }
        assertTrue("Expected http:// update URL to be blocked", httpUrlBlocked)

        var httpRedirectBlocked = false
        try {
            GitHubUpdateManager.resolveAndValidateHttpsRedirect(
                base,
                "http://evil.example.com/fake.apk",
            )
        } catch (_: java.io.IOException) {
            httpRedirectBlocked = true
        }
        assertTrue("Expected http:// redirect to be blocked", httpRedirectBlocked)
    }
}

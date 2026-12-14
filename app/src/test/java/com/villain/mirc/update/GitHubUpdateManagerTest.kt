package com.villain.mirc.update

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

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
        } catch (_: IOException) {
            httpUrlBlocked = true
        }
        assertTrue("Expected http:// update URL to be blocked", httpUrlBlocked)

        var httpRedirectBlocked = false
        try {
            GitHubUpdateManager.resolveAndValidateHttpsRedirect(
                base,
                "http://evil.example.com/fake.apk",
            )
        } catch (_: IOException) {
            httpRedirectBlocked = true
        }
        assertTrue("Expected http:// redirect to be blocked", httpRedirectBlocked)
    }

    @Test
    fun extractTagFromReleaseUrl_extractsTagAndRejectsNonTagUrls() {
        assertEquals(
            "v1.3.1",
            GitHubReleaseParser.extractTagFromReleaseUrl(
                "https://github.com/sakfi/ViLLaiN-irc/releases/tag/v1.3.1"
            ),
        )
        assertEquals(
            "v1.3.1-rc1",
            GitHubReleaseParser.extractTagFromReleaseUrl(
                "https://github.com/sakfi/ViLLaiN-irc/releases/tag/v1.3.1-rc1?ref=app#notes"
            ),
        )
        assertNull(
            GitHubReleaseParser.extractTagFromReleaseUrl(
                "https://github.com/sakfi/ViLLaiN-irc/releases"
            ),
        )
    }

    @Test
    fun checkForUpdate_sendsRequiredGitHubHeadersAndParsesValidApiResponse() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var capturedApiUrl: String? = null
        var capturedHeaders: Map<String, String> = emptyMap()
        var redirectCalled = false

        val fakeTransport = object : GitHubUpdateTransport {
            override fun getText(urlString: String, headers: Map<String, String>): GitHubHttpResponse {
                capturedApiUrl = urlString
                capturedHeaders = headers
                return GitHubHttpResponse(
                    statusCode = 200,
                    body = """
                        {
                          "tag_name": "v1.3.1",
                          "name": "ViLLaiN Irc v1.3.1",
                          "html_url": "https://github.com/sakfi/ViLLaiN-irc/releases/tag/v1.3.1",
                          "body": "Stability & V-Colors fixes",
                          "assets": [
                            {
                              "name": "ViLLaiN-Irc-v1.3.1-release.apk",
                              "size": 19400000,
                              "browser_download_url": "https://github.com/sakfi/ViLLaiN-irc/releases/download/v1.3.1/ViLLaiN-Irc-v1.3.1-release.apk"
                            }
                          ]
                        }
                    """.trimIndent(),
                    headers = mapOf("X-RateLimit-Remaining" to "59"),
                )
            }

            override fun resolveRedirect(urlString: String, headers: Map<String, String>): GitHubRedirectResponse {
                redirectCalled = true
                error("Redirect fallback should not be called on HTTP 200")
            }
        }

        val manager = GitHubUpdateManager(
            context = null,
            ioDispatcher = dispatcher,
            transport = fakeTransport,
        )

        val state = manager.checkForUpdate(currentVersion = "1.3.0", silent = false)

        assertEquals(GitHubReleaseParser.LATEST_RELEASE_API_URL, capturedApiUrl)
        assertEquals("ViLLaiN-irc-Android/1.3.0", capturedHeaders[GitHubUpdateManager.HEADER_USER_AGENT])
        assertEquals("application/vnd.github+json", capturedHeaders[GitHubUpdateManager.HEADER_ACCEPT])
        assertFalse("Redirect fallback must not trigger on 200 OK", redirectCalled)

        assertTrue("Expected UpdateAvailable, got $state", state is UpdateState.UpdateAvailable)
        val available = state as UpdateState.UpdateAvailable
        assertEquals("1.3.1", available.latestVersion)
        assertEquals("v1.3.1", available.tagName)
        assertEquals("ViLLaiN-Irc-v1.3.1-release.apk", available.apkFileName)
        assertEquals(
            "https://github.com/sakfi/ViLLaiN-irc/releases/download/v1.3.1/ViLLaiN-Irc-v1.3.1-release.apk",
            available.apkUrl,
        )
        assertEquals(19400000L, available.apkSizeBytes)
    }

    @Test
    fun checkForUpdate_recoversFromHttp403ViaGitHubLatestRedirectFallback() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var capturedRedirectUrl: String? = null
        var capturedRedirectHeaders: Map<String, String> = emptyMap()

        val fakeTransport = object : GitHubUpdateTransport {
            override fun getText(urlString: String, headers: Map<String, String>): GitHubHttpResponse {
                return GitHubHttpResponse(
                    statusCode = 403,
                    body = """{"message":"API rate limit exceeded for 203.0.113.10."}""",
                    headers = mapOf("X-RateLimit-Remaining" to "0"),
                )
            }

            override fun resolveRedirect(urlString: String, headers: Map<String, String>): GitHubRedirectResponse {
                capturedRedirectUrl = urlString
                capturedRedirectHeaders = headers
                return GitHubRedirectResponse(
                    statusCode = 302,
                    finalUrl = "https://github.com/sakfi/ViLLaiN-irc/releases/tag/v1.3.1",
                )
            }
        }

        val manager = GitHubUpdateManager(
            context = null,
            ioDispatcher = dispatcher,
            transport = fakeTransport,
        )

        val state = manager.checkForUpdate(currentVersion = "1.3.0", silent = false)

        assertEquals(GitHubReleaseParser.LATEST_RELEASE_HTML_URL, capturedRedirectUrl)
        assertEquals("ViLLaiN-irc-Android/1.3.0", capturedRedirectHeaders[GitHubUpdateManager.HEADER_USER_AGENT])

        assertTrue("Expected UpdateAvailable after 403 fallback, got $state", state is UpdateState.UpdateAvailable)
        val available = state as UpdateState.UpdateAvailable
        assertEquals("1.3.1", available.latestVersion)
        assertEquals("v1.3.1", available.tagName)
        assertEquals("ViLLaiN-Irc-v1.3.1-release.apk", available.apkFileName)
        assertEquals(
            "https://github.com/sakfi/ViLLaiN-irc/releases/download/v1.3.1/ViLLaiN-Irc-v1.3.1-release.apk",
            available.apkUrl,
        )
        assertEquals(
            "https://github.com/sakfi/ViLLaiN-irc/releases/tag/v1.3.1",
            available.htmlUrl,
        )
    }

    @Test
    fun checkForUpdate_recoversFromHttp429AndReturnsUpToDateWhenAlreadyLatest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)

        val fakeTransport = object : GitHubUpdateTransport {
            override fun getText(urlString: String, headers: Map<String, String>): GitHubHttpResponse {
                return GitHubHttpResponse(
                    statusCode = 429,
                    body = """{"message":"You have exceeded a secondary rate limit."}""",
                    headers = mapOf("X-RateLimit-Remaining" to "0"),
                )
            }

            override fun resolveRedirect(urlString: String, headers: Map<String, String>): GitHubRedirectResponse {
                return GitHubRedirectResponse(
                    statusCode = 302,
                    finalUrl = "https://github.com/sakfi/ViLLaiN-irc/releases/tag/v1.3.1",
                )
            }
        }

        val manager = GitHubUpdateManager(
            context = null,
            ioDispatcher = dispatcher,
            transport = fakeTransport,
        )

        val state = manager.checkForUpdate(currentVersion = "1.3.1", silent = false)
        assertEquals(UpdateState.UpToDate("1.3.1"), state)
    }

    @Test
    fun checkForUpdate_surfacesRateLimitHeaderAndFallbackDetailWhenBothFail() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)

        val fakeTransport = object : GitHubUpdateTransport {
            override fun getText(urlString: String, headers: Map<String, String>): GitHubHttpResponse {
                return GitHubHttpResponse(
                    statusCode = 403,
                    body = """{"message":"API rate limit exceeded"}""",
                    headers = mapOf("X-RateLimit-Remaining" to "0"),
                )
            }

            override fun resolveRedirect(urlString: String, headers: Map<String, String>): GitHubRedirectResponse {
                throw IOException("Network unreachable")
            }
        }

        val manager = GitHubUpdateManager(
            context = null,
            ioDispatcher = dispatcher,
            transport = fakeTransport,
        )

        val state = manager.checkForUpdate(currentVersion = "1.3.0", silent = false)
        assertTrue("Expected UpdateState.Error, got $state", state is UpdateState.Error)
        val message = (state as UpdateState.Error).message
        assertTrue("Expected HTTP 403 in diagnostic: $message", message.contains("HTTP 403"))
        assertTrue("Expected X-RateLimit-Remaining in diagnostic: $message", message.contains("X-RateLimit-Remaining: 0"))
        assertTrue("Expected fallback error detail in diagnostic: $message", message.contains("Network unreachable"))
    }
}

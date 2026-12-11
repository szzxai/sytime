package cn.szzxai.sytime.android

import cn.szzxai.sytime.android.core.ApiError
import cn.szzxai.sytime.android.core.AppUpdatePolicy
import cn.szzxai.sytime.android.core.AppUpdateRelease
import cn.szzxai.sytime.android.core.JsonValue
import cn.szzxai.sytime.android.core.SytimeApiClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class AppUpdateTests {

    private val validSha256 = "a".repeat(64)

    private fun sampleReleaseJson(
        versionCode: Int = 6,
        versionName: String = "1.0.5",
        downloadPath: String = "/downloads/sytime-android-1.0.5.apk",
        sha256: String = validSha256,
        minSdk: Int = 26,
        minSupported: Int = 1,
        forceUpdate: Boolean = false,
    ): JsonValue = JsonValue.parse(
        """
        {
          "platform": "android",
          "version_code": $versionCode,
          "version_name": "$versionName",
          "tag": "v$versionName",
          "published_at": "2026-12-07",
          "notes": "新增自动更新功能",
          "requirement": "Android 8.0 及以上",
          "min_sdk": $minSdk,
          "download_path": "$downloadPath",
          "file_name": "sytime-android-$versionName.apk",
          "size_label": "4.0 MB",
          "size_bytes": 4194304,
          "sha256": "$sha256",
          "min_supported_version_code": $minSupported,
          "force_update": $forceUpdate
        }
        """.trimIndent(),
    )

    @Test
    fun releaseJsonParsingEnforcesSafePathsAndChecksums() {
        val parsed = AppUpdateRelease.fromJson(sampleReleaseJson())
        assertNotNull(parsed)
        assertEquals(6, parsed!!.versionCode)
        assertEquals("1.0.5", parsed.versionName)
        assertEquals("v1.0.5", parsed.displayVersion)
        assertEquals("/downloads/sytime-android-1.0.5.apk", parsed.downloadPath)
        assertEquals(validSha256, parsed.sha256)
        assertEquals(4194304L, parsed.sizeBytes)
        assertEquals("4.0 MB", parsed.displaySize)

        // Unsafe download paths must be rejected
        val unsafePaths = listOf(
            "https://evil.example.com/sytime.apk",
            "//evil.example.com/sytime.apk",
            "/downloads/../etc/passwd.apk",
            "/downloads/nested/sytime.apk",
            "/downloads/sytime.zip",
            "/downloads/sytime.apk?foo=bar",
            "/other/sytime.apk",
            "",
        )
        for (badPath in unsafePaths) {
            assertNull("Expected unsafe path to be rejected: $badPath", AppUpdateRelease.fromJson(sampleReleaseJson(downloadPath = badPath)))
        }

        // Invalid checksum or version must be rejected
        assertNull(AppUpdateRelease.fromJson(sampleReleaseJson(sha256 = "not-a-valid-sha")))
        assertNull(AppUpdateRelease.fromJson(sampleReleaseJson(versionCode = 0)))
        assertNull(AppUpdateRelease.fromJson(sampleReleaseJson(versionName = "")))
    }

    @Test
    fun updatePolicyEvaluatesVersionCompatibilityAndPromptRules() {
        assertTrue(AppUpdatePolicy.compareVersionNames("1.0.5", "1.0.4") > 0)
        assertTrue(AppUpdatePolicy.compareVersionNames("1.1.0", "1.0.9") > 0)
        assertEquals(0, AppUpdatePolicy.compareVersionNames("v1.0.4-debug", "1.0.4"))
        assertTrue(AppUpdatePolicy.compareVersionNames("2.0", "1.9.9") > 0)

        val optional = AppUpdateRelease.fromJson(sampleReleaseJson(versionCode = 6, versionName = "1.0.5"))!!
        assertTrue(AppUpdatePolicy.isNewer(optional, currentVersionCode = 5, currentVersionName = "1.0.4"))
        assertFalse(AppUpdatePolicy.isNewer(optional, currentVersionCode = 6, currentVersionName = "1.0.5"))
        assertFalse(AppUpdatePolicy.isNewer(optional, currentVersionCode = 7, currentVersionName = "1.0.6"))
        // Same versionCode with higher versionName still recognized
        assertTrue(AppUpdatePolicy.isNewer(optional, currentVersionCode = 6, currentVersionName = "1.0.4"))

        assertTrue(AppUpdatePolicy.isCompatible(optional, deviceSdkInt = 26))
        assertFalse(AppUpdatePolicy.isCompatible(optional, deviceSdkInt = 25))

        // Optional update respects ignoredVersionCode
        assertTrue(AppUpdatePolicy.shouldAutoPrompt(optional, 5, "1.0.4", deviceSdkInt = 34, ignoredVersionCode = 0))
        assertFalse(AppUpdatePolicy.shouldAutoPrompt(optional, 5, "1.0.4", deviceSdkInt = 34, ignoredVersionCode = 6))

        // Mandatory update (via forceUpdate or minSupportedVersionCode) overrides ignoredVersionCode
        val forced = AppUpdateRelease.fromJson(sampleReleaseJson(versionCode = 6, forceUpdate = true))!!
        assertTrue(AppUpdatePolicy.isMandatory(forced, currentVersionCode = 5))
        assertTrue(AppUpdatePolicy.shouldAutoPrompt(forced, 5, "1.0.4", deviceSdkInt = 34, ignoredVersionCode = 6))

        val belowMin = AppUpdateRelease.fromJson(sampleReleaseJson(versionCode = 6, minSupported = 5))!!
        assertTrue(AppUpdatePolicy.isMandatory(belowMin, currentVersionCode = 4))
        assertFalse(AppUpdatePolicy.isMandatory(belowMin, currentVersionCode = 5))

        assertEquals(5, AppUpdatePolicy.parseCachedVersionCode("sytime-android-5.apk"))
        assertNull(AppUpdatePolicy.parseCachedVersionCode("random.apk"))
        assertEquals("512 B", AppUpdatePolicy.formatFileSize(512))
        assertEquals("2 KB", AppUpdatePolicy.formatFileSize(2048))
        assertEquals("4.0 MB", AppUpdatePolicy.formatFileSize(4L * 1024L * 1024L))
    }

    @Test
    fun downloadFileStreamsWithProgressVerifiesSha256AndRejectsCrossOrigin() = runTest {
        val tempDir = Files.createTempDirectory("sytime-update-test-").toFile()
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val client = SytimeApiClient(baseUrl)

            // Fake APK payload starting with ZIP magic bytes PK\x03\x04
            val payload = ByteArray(128 * 1024) { idx -> (idx % 251).toByte() }
            payload[0] = 0x50
            payload[1] = 0x4B
            payload[2] = 0x03
            payload[3] = 0x04
            val expectedSha = MessageDigest.getInstance("SHA-256")
                .digest(payload)
                .joinToString("") { "%02x".format(it) }

            // 1. Successful download with same-origin redirect + SHA-256 verification + progress callbacks
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/downloads/actual.apk"))
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/vnd.android.package-archive")
                    .setBody(Buffer().write(payload)),
            )

            val dest = File(tempDir, "sytime-android-6.apk")
            val progressReports = mutableListOf<Pair<Long, Long>>()
            val result = client.downloadFile(
                path = "/downloads/sytime-android-1.0.5.apk",
                destination = dest,
                expectedSha256 = expectedSha,
                onProgress = { read, total -> progressReports.add(read to total) },
            )
            assertEquals(payload.size.toLong(), result.sizeBytes)
            assertEquals(expectedSha, result.sha256)
            assertTrue(dest.isFile)
            assertFalse(File(tempDir, "${dest.name}.part").exists())
            assertTrue(AppUpdatePolicy.isValidApkMagic(dest))
            assertEquals(expectedSha, AppUpdatePolicy.computeSha256(dest))
            assertTrue(progressReports.isNotEmpty())
            assertEquals(payload.size.toLong(), progressReports.last().first)

            // 2. SHA-256 mismatch cleans up .part file and fails with 502
            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
            val mismatchDest = File(tempDir, "sytime-android-mismatch.apk")
            var mismatchErr: ApiError? = null
            try {
                client.downloadFile(
                    path = "/downloads/sytime-android-1.0.5.apk",
                    destination = mismatchDest,
                    expectedSha256 = "0".repeat(64),
                )
            } catch (e: ApiError) {
                mismatchErr = e
            }
            assertNotNull(mismatchErr)
            assertEquals(502, mismatchErr?.status)
            assertFalse(mismatchDest.exists())
            assertFalse(File(tempDir, "${mismatchDest.name}.part").exists())

            // 3. Cross-origin redirect must be rejected
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .addHeader("Location", "https://evil.example.com/malware.apk"),
            )
            val evilDest = File(tempDir, "sytime-android-evil.apk")
            var redirectErr: ApiError? = null
            try {
                client.downloadFile(
                    path = "/downloads/sytime-android-1.0.5.apk",
                    destination = evilDest,
                )
            } catch (e: ApiError) {
                redirectErr = e
            }
            assertNotNull(redirectErr)
            assertEquals(502, redirectErr?.status)
            assertFalse(evilDest.exists())

            // 4. Oversized payload rejected with 413
            server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(payload)))
            val oversizedDest = File(tempDir, "sytime-android-oversized.apk")
            var sizeErr: ApiError? = null
            try {
                client.downloadFile(
                    path = "/downloads/sytime-android-1.0.5.apk",
                    destination = oversizedDest,
                    maxBytes = 1024L,
                )
            } catch (e: ApiError) {
                sizeErr = e
            }
            assertNotNull(sizeErr)
            assertEquals(413, sizeErr?.status)
            assertFalse(oversizedDest.exists())
        } finally {
            server.shutdown()
            tempDir.deleteRecursively()
        }
    }
}

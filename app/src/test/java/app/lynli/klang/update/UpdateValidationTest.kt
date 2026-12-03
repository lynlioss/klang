package app.lynli.klang.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UpdateValidationTest {
    private val digest = "ab".repeat(32)
    private val installed = UpdateIdentity("io.github.lynlioss.klang", "1.0.28", 51, setOf("release-key"))
    private val updated = installed.copy(version = "1.0.29", versionCode = 52)

    private fun release(assetName: String = "klang-v1.0.29.apk") = JSONObject().put("tag_name", "v1.0.29").put("draft", false).put("prerelease", false)
        .put("assets", JSONArray().put(JSONObject().put("name", assetName)
            .put("browser_download_url", "https://github.com/lynlioss/klang/releases/download/v1.0.29/$assetName")
            .put("digest", "sha256:$digest").put("size", 100)))

    @Test fun acceptsOfficialNewerReleaseAndMatchingPackage() {
        val info = requireNotNull(parseUpdateRelease(release(), "1.0.28"))
        assertEquals("1.0.29", info.version)
        verifyUpdateDownload(info, 100, digest)
        validateUpdateIdentity(installed, updated, info.version)

        val legacy = requireNotNull(parseUpdateRelease(release("klang.apk"), "1.0.28"))
        assertEquals("1.0.29", legacy.version)
    }

    @Test fun ignoresDraftsPrereleasesAndOlderReleases() {
        assertNull(parseUpdateRelease(release().put("draft", true), "1.0.28"))
        assertNull(parseUpdateRelease(release().put("prerelease", true), "1.0.28"))
        assertNull(parseUpdateRelease(release(), "1.0.29"))
        assertNull(parseUpdateRelease(release(), "1.1.0"))
    }

    @Test fun neverFallsBackToAnUnrelatedApk() {
        val release = release()
        release.getJSONArray("assets").getJSONObject(0).put("name", "another-app.apk")
        assertNull(parseUpdateRelease(release, "1.0.28"))
    }

    @Test fun rejectsAnApkOutsideTheExactRelease() {
        for (url in listOf(
            "https://example.com/klang.apk",
            "https://github.com/another/klang/releases/download/v1.0.29/klang.apk",
            "https://github.com/lynlioss/klang/releases/download/v1.0.28/klang.apk",
        )) {
            val release = release()
            release.getJSONArray("assets").getJSONObject(0).put("browser_download_url", url)
            assertThrows(IllegalArgumentException::class.java) { parseUpdateRelease(release, "1.0.28") }
        }
    }

    @Test fun rejectsMissingChecksumAndUnboundedSize() {
        val withoutDigest = release()
        withoutDigest.getJSONArray("assets").getJSONObject(0).put("digest", JSONObject.NULL)
        assertThrows(org.json.JSONException::class.java) { parseUpdateRelease(withoutDigest, "1.0.28") }
        for (size in listOf(0, MAX_UPDATE_BYTES + 1)) {
            val release = release()
            release.getJSONArray("assets").getJSONObject(0).put("size", size)
            assertThrows(IllegalArgumentException::class.java) { parseUpdateRelease(release, "1.0.28") }
        }
    }

    @Test fun rejectsInsecureAndForeignRedirects() {
        for (url in listOf(
            "http://github.com/file", "https://github.com.evil.example/file",
            "https://github.com@evil.example/file", "https://github.com:444/file", "https://github.com/file#fragment",
        )) assertThrows(IllegalArgumentException::class.java) { validateUpdateUrl(url) }
        validateUpdateUrl("https://release-assets.githubusercontent.com/file?signature=example")
    }

    @Test fun rejectsTruncatedAndModifiedDownloads() {
        val info = requireNotNull(parseUpdateRelease(release(), "1.0.28"))
        assertThrows(IllegalArgumentException::class.java) { verifyUpdateDownload(info, 99, digest) }
        assertThrows(IllegalArgumentException::class.java) { verifyUpdateDownload(info, 101, digest) }
        assertThrows(IllegalArgumentException::class.java) { verifyUpdateDownload(info, 100, "cd".repeat(32)) }
    }

    @Test fun rejectsAnotherAppDifferentSignerAndUnsignedArchives() {
        for (apk in listOf(
            updated.copy(packageName = "another.app"), updated.copy(signers = setOf("other-key")),
            updated.copy(signers = emptySet()), updated.copy(signers = setOf("release-key", "other-key")),
        )) assertThrows(IllegalArgumentException::class.java) { validateUpdateIdentity(installed, apk, "1.0.29") }
    }

    @Test fun rejectsWrongVersionAndDowngrades() {
        for (apk in listOf(updated.copy(version = "1.0.30"), updated.copy(versionCode = 51), updated.copy(versionCode = 50))) {
            assertThrows(IllegalArgumentException::class.java) { validateUpdateIdentity(installed, apk, "1.0.29") }
        }
    }
}

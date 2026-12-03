package app.lynli.klang.update

import org.json.JSONObject
import java.net.URI

internal const val MAX_UPDATE_BYTES = 64L * 1024 * 1024

/** A specific APK published by Klang's release repository. */
data class UpdateInfo(val version: String, val url: String, val sha256: String, val size: Long) {
    init {
        require(version.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))) { "Invalid update version." }
        val allowedUrls = setOf(
            "https://github.com/lynlioss/klang/releases/download/v$version/klang-v$version.apk",
            "https://github.com/lynlioss/klang/releases/download/v$version/klang.apk",
        )
        require(url in allowedUrls) {
            "The update must come from Klang's official release."
        }
        require(sha256.matches(Regex("[a-fA-F0-9]{64}"))) { "The update has no valid checksum." }
        require(size in 1..MAX_UPDATE_BYTES) { "The update is too large or empty." }
    }
}

internal fun parseUpdateRelease(release: JSONObject, currentVersion: String): UpdateInfo? {
    if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null
    val tag = release.getString("tag_name")
    val version = tag.removePrefix("v")
    if (tag != "v$version" || !isNewerVersion(version, currentVersion)) return null
    val assets = release.getJSONArray("assets")
    val assetList = (0 until assets.length()).map(assets::getJSONObject)
    val apk = assetList.singleOrNull { it.optString("name") == "klang-v$version.apk" }
        ?: assetList.singleOrNull { it.optString("name") == "klang.apk" }
        ?: return null
    val digest = apk.getString("digest")
    require(digest.startsWith("sha256:")) { "The update has no SHA-256 checksum." }
    return UpdateInfo(version, apk.getString("browser_download_url"), digest.removePrefix("sha256:"), apk.getLong("size"))
}

/** GitHub redirects release downloads to its asset CDN, with a signed query string. */
internal fun validateUpdateUrl(value: String) {
    val uri = URI(value)
    require(uri.scheme == "https" && uri.userInfo == null && uri.fragment == null &&
        (uri.port == -1 || uri.port == 443) && uri.host in setOf(
            "api.github.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
        )) { "The update redirected outside GitHub." }
}

internal fun verifyUpdateDownload(info: UpdateInfo, bytes: Long, sha256: String) {
    require(bytes == info.size) { "The update download is incomplete. Try again." }
    require(sha256.equals(info.sha256, ignoreCase = true)) { "The update failed its checksum check. Try again." }
}

internal data class UpdateIdentity(val packageName: String, val version: String?, val versionCode: Long, val signers: Set<String>)

internal fun validateUpdateIdentity(installed: UpdateIdentity, downloaded: UpdateIdentity, releaseVersion: String) {
    require(downloaded.packageName == installed.packageName) { "This download is not a Klang update." }
    require(downloaded.version == releaseVersion && downloaded.versionCode > installed.versionCode) {
        "The downloaded APK is not the expected newer version."
    }
    require(installed.signers.isNotEmpty() && downloaded.signers == installed.signers) {
        "The update was not signed with the installed app's signing key."
    }
}

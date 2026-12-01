package app.lynli.klang.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import app.lynli.klang.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/** Only downloads Klang itself. Installation always goes through Android's confirmation screen. */
object Updater {
    private const val RELEASES = "https://api.github.com/repos/lynlioss/klang/releases/latest"

    suspend fun latest(): UpdateInfo? = runInterruptible(Dispatchers.IO) {
        connection(RELEASES) { response ->
            val source = response.inputStream.use { it.readNBytes(1_000_001) }
            require(source.size <= 1_000_000) { "Update metadata is too large." }
            parseUpdateRelease(JSONObject(source.toString(Charsets.UTF_8)), BuildConfig.VERSION_NAME)
        }
    }

    /** Called only after the user taps Update; no APK is downloaded before permission is granted. */
    fun requestInstallPermission(context: Context): Boolean {
        if (context.packageManager.canRequestPackageInstalls()) return true
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        return false
    }

    suspend fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit = {}): File =
        runInterruptible(Dispatchers.IO) {
            val directory = File(context.cacheDir, "updates").apply { mkdirs() }
            directory.listFiles()?.filter { it.isFile && it.extension == "apk" }?.forEach { it.delete() }
            val target = File.createTempFile("klang-${info.version}-", ".apk", directory)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                var lastPercent = -1
                connection(info.url) { response ->
                    response.inputStream.use { input -> target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (Thread.interrupted()) throw InterruptedException()
                            val count = input.read(buffer)
                            if (count < 0) break
                            copied += count
                            require(copied <= info.size) { "The update exceeds its published size." }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            val percent = (copied * 100 / info.size).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress((copied.toFloat() / info.size).coerceIn(0f, 1f))
                            }
                        }
                    } }
                }
                verifyUpdateDownload(info, copied, digest.digest().hex())
                target
            } catch (error: Exception) {
                target.delete()
                throw error
            }
        }

    /** Check package, release version and signing identity before offering this APK to Android. */
    suspend fun installUpdate(context: Context, apk: File, info: UpdateInfo) {
        withContext(Dispatchers.IO) {
            try {
                val manager = context.packageManager
                val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                val installed = manager.getPackageInfo(context.packageName, flags)
                val downloaded = manager.getPackageArchiveInfo(apk.absolutePath, flags)
                    ?: throw IOException("The downloaded APK could not be verified.")
                validateUpdateIdentity(installed.identity(), downloaded.identity(), info.version)
            } catch (error: Exception) {
                apk.delete()
                throw error
            }
        }
        withContext(Dispatchers.Main) {
            check(context.packageManager.canRequestPackageInstalls()) { "Allow Klang to install app updates, then tap Update again." }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    /** Also removes any plugin APKs left in the old downloader's private cache. */
    suspend fun clearDownloads(context: Context) = withContext(Dispatchers.IO) {
        File(context.cacheDir, "updates").listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun PackageInfo.identity() = UpdateIdentity(packageName, versionName, longVersionCode,
        signingInfo?.apkContentsSigners.orEmpty().map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).hex() }.toSet())

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private fun <T> connection(url: String, read: (HttpURLConnection) -> T): T {
        var current = url
        repeat(6) {
            if (Thread.interrupted()) throw InterruptedException()
            validateUpdateUrl(current)
            val response = URI(current).toURL().openConnection() as HttpURLConnection
            try {
                response.instanceFollowRedirects = false
                response.connectTimeout = 15_000
                response.readTimeout = 30_000
                response.setRequestProperty("User-Agent", "Klang/${BuildConfig.VERSION_NAME}")
                response.setRequestProperty("Accept", if (current == RELEASES) "application/vnd.github+json" else "application/octet-stream")
                when (val status = response.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        val location = response.getHeaderField("Location") ?: throw IOException("Invalid update redirect.")
                        current = URI(current).resolve(location).toString()
                    }
                    in 200..299 -> return read(response)
                    else -> throw IOException("Couldn't download the update (HTTP $status). Try again later.")
                }
            } finally {
                response.disconnect()
            }
        }
        throw IOException("Too many update redirects.")
    }
}

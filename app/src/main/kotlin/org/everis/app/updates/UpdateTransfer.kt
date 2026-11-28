package org.everis.app.updates

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.*
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.*
import org.everis.app.BuildConfig
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.net.ssl.HttpsURLConnection

internal enum class UpdateStage { OFFER, DOWNLOADING, DOWNLOADED, PERMISSION, READY, FAILED }

class UpdateTransfer(private val context: Context, private val scope: CoroutineScope, private val saved: SavedStateHandle) {
    private val folder get() = File(context.cacheDir, "updates/verified")
    internal fun artifact(update: AppUpdate): File {
        require(AppVersion.parse(update.version) != null)
        return File(folder, "Everis-${update.version}.apk")
    }

    internal var stage by mutableStateOf(when (saved.get<String>("apkStage")) {
        "PERMISSION" -> UpdateStage.PERMISSION
        "READY", "DOWNLOADED" -> UpdateStage.READY
        "DOWNLOADING" -> UpdateStage.FAILED
        else -> UpdateStage.OFFER
    })
        private set
    internal var percent by mutableIntStateOf(-1)
        private set
    private var job: Job? = null

    internal fun move(next: UpdateStage) { stage = next; saved["apkStage"] = next.name }

    internal fun start(update: AppUpdate) {
        if (job?.isActive == true) return
        percent = -1
        move(UpdateStage.DOWNLOADING)
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    require(trustedDownload(update.downloadUrl, BuildConfig.UPDATE_REPOSITORY))
                    folder.mkdirs()
                    val file = File.createTempFile("everis-", ".apk", folder.parentFile)
                    try {
                        download(update.downloadUrl, file)
                        verify(file, update.version)
                        ensureActive()
                        Files.move(file.toPath(), artifact(update).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                        folder.listFiles()?.filter { it != artifact(update) && it.extension == "apk" }?.forEach { it.delete() }
                    } finally { file.delete() }
                }
                move(UpdateStage.DOWNLOADED)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { move(UpdateStage.FAILED) }
        }
    }

    internal fun verify(file: File, version: String) {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = requireNotNull(pm.getPackageArchiveInfo(file.path, flags))
        val installed = pm.getPackageInfo(context.packageName, flags)
        require(archive.packageName == installed.packageName && archive.longVersionCode > installed.longVersionCode &&
            archive.versionName == version)
        val signers = requireNotNull(archive.signingInfo).apkContentsSigners.toSet()
        require(signers.isNotEmpty() && signers == requireNotNull(installed.signingInfo).apkContentsSigners.toSet())
    }

    private suspend fun download(url: String, file: File) {
        val maxBytes = 150L * 1024 * 1024
        var uri = URI(url)
        repeat(5) {
            currentCoroutineContext().ensureActive()
            require(uri.scheme == "https" && uri.host in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com") &&
                uri.userInfo == null && uri.port in setOf(-1, 443))
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 20_000
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (connection.responseCode) {
                    301, 302, 303, 307, 308 -> uri = uri.resolve(requireNotNull(connection.getHeaderField("Location")))
                    200 -> {
                        val size = connection.contentLengthLong
                        require(size <= maxBytes)
                        var received = 0L
                        var last = -1
                        connection.inputStream.use { input -> file.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                received += count
                                require(received <= maxBytes)
                                output.write(buffer, 0, count)
                                val next = if (size > 0) (received * 100 / size).toInt().coerceAtMost(99) else -1
                                if (next != last) { last = next; withContext(Dispatchers.Main) { percent = next } }
                            }
                        } }
                        require(received > 0 && (size < 0 || received == size))
                        return
                    }
                    else -> error("Download unavailable")
                }
            } finally { connection.disconnect() }
        }
        error("Too many redirects")
    }

    internal fun cancel() { job?.cancel(); move(UpdateStage.OFFER) }
}

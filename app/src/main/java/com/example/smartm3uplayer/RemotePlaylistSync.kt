package com.example.smartm3uplayer

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object RemotePlaylistSync {

    private const val DEFAULT_USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"
    private const val CONNECT_TIMEOUT_MS = 12000
    private const val READ_TIMEOUT_MS = 20000

    fun sanitizeDeviceId(rawId: String): String =
        rawId.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9_-]"), "")

    fun cacheFileForId(context: Context, deviceId: String): File {
        val cleanId = sanitizeDeviceId(deviceId).ifEmpty { "DEFAULT" }
        val dir = File(context.filesDir, "remote_playlists").apply { mkdirs() }
        return File(dir, "$cleanId.m3u")
    }

    suspend fun syncById(
        context: Context,
        deviceId: String,
        baseEndpointUrl: String
    ): Result<File> = withContext(Dispatchers.IO) {
        val cleanId = sanitizeDeviceId(deviceId)
        if (cleanId.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Device ID invalid"))
        }

        val cleanBase = baseEndpointUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Endpoint URL lipsă"))
        }

        val targetUrl = if (cleanBase.endsWith(".m3u", ignoreCase = true)) {
            cleanBase
        } else {
            "$cleanBase/$cleanId.m3u"
        }

        var conn: HttpURLConnection? = null
        try {
            var currentUrl = targetUrl
            var redirects = 0

            while (redirects < 6) {
                val request = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", DEFAULT_USER_AGENT)
                    setRequestProperty("Accept", "*/*")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                conn = request
                request.connect()

                val code = request.responseCode
                if (code in 300..308 && code != 304) {
                    val location = request.getHeaderField("Location")?.trim()
                    request.disconnect()
                    if (location.isNullOrEmpty()) {
                        return@withContext Result.failure(Exception("Redirect gol (HTTP $code)"))
                    }
                    currentUrl = if (location.contains("://")) {
                        location
                    } else {
                        URL(URL(currentUrl), location).toString()
                    }
                    redirects++
                    continue
                }

                if (code !in 200..299) {
                    request.disconnect()
                    return@withContext Result.failure(Exception("HTTP $code pentru $cleanId"))
                }

                val bytes = request.inputStream.use { it.readBytes() }
                val textCheck = String(bytes.take(256).toByteArray(), Charsets.UTF_8).trim().lowercase(Locale.US)
                if (bytes.isEmpty() || textCheck.startsWith("<!doctype html") || textCheck.startsWith("<html")) {
                    return@withContext Result.failure(Exception("Răspuns invalid (nu este M3U)"))
                }

                val outFile = cacheFileForId(context, cleanId)
                val tempFile = File(outFile.parentFile, "${outFile.name}.tmp")
                FileOutputStream(tempFile).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                if (outFile.exists()) outFile.delete()
                if (!tempFile.renameTo(outFile)) {
                    tempFile.copyTo(outFile, overwrite = true)
                    tempFile.delete()
                }

                return@withContext Result.success(outFile)
            }

            Result.failure(Exception("Prea multe redirect-uri"))
        } catch (ex: Exception) {
            Result.failure(ex)
        } finally {
            conn?.disconnect()
        }
    }
}

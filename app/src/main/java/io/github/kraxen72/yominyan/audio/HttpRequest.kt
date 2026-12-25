package io.github.kraxen72.yominyan.audio

import io.github.kraxen72.yominyan.BuildConfig
import io.github.kraxen72.yominyan.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/** A request the results page makes to find a recording; web/src/bridge.js is the other side. */
@Serializable
class HttpRequest(val url: String, val method: String, val contentType: String? = null, val body: String? = null) {

    /** @return null when there is no connection */
    suspend fun send(): HttpAnswer? = withContext(Dispatchers.IO) {
        try {
            val connection = URL(url).openConnection() as? HttpURLConnection ?: return@withContext null
            try {
                exchange(connection)
            } finally {
                connection.disconnect()
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun exchange(connection: HttpURLConnection): HttpAnswer {
        connection.requestMethod = method
        connection.connectTimeout = Config.AUDIO_TIMEOUT_MS
        connection.readTimeout = Config.AUDIO_TIMEOUT_MS
        // Android's own names the phone's model; Wikimedia asks for one that names the app
        connection.setRequestProperty("User-Agent", "Yominyan/${BuildConfig.VERSION_NAME} (${Config.REPOSITORY_URL})")
        contentType?.let { connection.setRequestProperty("Content-Type", it) }
        body?.let { text ->
            connection.doOutput = true
            connection.outputStream.use { it.write(text.toByteArray()) }
        }

        val status = connection.responseCode
        // null for an error without a body
        val stream = if (status < HttpURLConnection.HTTP_BAD_REQUEST) connection.inputStream else connection.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        return HttpAnswer(connection.url.toString(), status, connection.contentType, Base64.getEncoder().encodeToString(bytes))
    }
}

/**
 * @property url the address after redirects
 * @property body in Base64
 */
@Serializable
class HttpAnswer(val url: String, val status: Int, val contentType: String?, val body: String)

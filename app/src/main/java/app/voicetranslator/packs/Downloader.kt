package app.voicetranslator.packs

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Opens a file for download. An interface so tests can serve bytes without a network. */
fun interface Downloader {
    /**
     * Starts reading [url] at byte [offset]. The server may ignore the offset; then
     * [Download.startsAt] is 0 and the caller must start the file over.
     */
    fun open(url: String, offset: Long): Download
}

class Download(val stream: InputStream, val startsAt: Long) : Closeable {
    override fun close() = stream.close()
}

/** Plain HTTPS download using Android's built-in HttpURLConnection, resuming with a Range header. */
class HttpDownloader : Downloader {
    override fun open(url: String, offset: Long): Download {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
        val code = conn.responseCode
        return when (code) {
            HttpURLConnection.HTTP_PARTIAL -> Download(conn.inputStream, offset)
            HttpURLConnection.HTTP_OK -> Download(conn.inputStream, 0)
            else -> {
                conn.disconnect()
                throw IOException("HTTP $code for $url")
            }
        }
    }
}

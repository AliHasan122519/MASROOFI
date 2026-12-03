package com.masroofi.app.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Network access, isolated so tests can replace it and so this is the single place in the app that touches the network. */
interface UpdateTransport {
    suspend fun getBytes(url: String, maxBytes: Long): ByteArray
    suspend fun download(url: String, dest: File, maxBytes: Long, onProgress: (Int) -> Unit)
}

class HttpsTransport : UpdateTransport {
    private fun open(url: String): HttpURLConnection {
        require(UpdatePolicy.isAllowed(url)) { "blocked url" }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            instanceFollowRedirects = false           // a redirect could leave the allowed host
            useCaches = false
            requestMethod = "GET"
            setRequestProperty("Accept", "*/*"); setRequestProperty("User-Agent", "Masroofi")      // nothing about the user or device is sent
        }
    }

    override suspend fun getBytes(url: String, maxBytes: Long): ByteArray = withContext(Dispatchers.IO) {
        val c = open(url)
        try {
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            c.inputStream.use { ins ->
                val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8 * 1024)
                while (true) {
                    val n = ins.read(buf); if (n < 0) break
                    out.write(buf, 0, n)
                    check(out.size() <= maxBytes) { "too large" }
                }
                out.toByteArray()
            }
        } finally { c.disconnect() }
    }

    override suspend fun download(url: String, dest: File, maxBytes: Long, onProgress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        val c = open(url)
        try {
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            val total = c.contentLengthLong
            check(total <= maxBytes) { "too large" }
            var done = 0L; var last = -1
            c.inputStream.use { ins -> dest.outputStream().use { out ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = ins.read(buf); if (n < 0) break
                    done += n; check(done <= maxBytes) { "too large" }
                    out.write(buf, 0, n)
                    if (total > 0) { val p = (done * 100 / total).toInt(); if (p != last) { last = p; onProgress(p) } }
                }
            } }
        } finally { c.disconnect() }
    }
}

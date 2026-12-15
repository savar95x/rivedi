package dev.savar.rivedi

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** [retryAfter]: seconds from a 429 / 503's Retry-After header, when it gives a number. */
class HttpStatusException(val code: Int, val body: String = "", val retryAfter: Long? = null) : IOException("HTTP $code")

/** Plain HttpURLConnection: a few small JSON calls and poster downloads, no need for a client library. */
object Http {
    // Wikimedia asks every client for a descriptive User-Agent with a way to reach the author.
    private const val UA = "Rivedi/0.2 (https://github.com/savar95x/rivedi; personal watch journal for Android)"

    private fun open(url: String, headers: Map<String, String>, method: String = "GET"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            requestMethod = method
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "application/json, */*")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }

    private fun HttpURLConnection.readBody(): String {
        val ok = responseCode in 200..299
        val stream = if (ok) inputStream else errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (!ok) throw HttpStatusException(responseCode, text)
        return text
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val c = open(url, headers)
        try {
            return c.readBody()
        } finally {
            c.disconnect()
        }
    }

    /** POST / PATCH / DELETE with a JSON body. */
    fun send(method: String, url: String, body: String?, headers: Map<String, String> = emptyMap()): String {
        val c = open(url, headers, method)
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            return c.readBody()
        } finally {
            c.disconnect()
        }
    }

    /** A small download kept in memory (0.94.48: posters that never go to disk). */
    fun bytes(url: String): ByteArray {
        val c = open(url, emptyMap())
        try {
            if (c.responseCode != 200) throw HttpStatusException(c.responseCode, retryAfter = c.getHeaderField("Retry-After")?.trim()?.toLongOrNull())
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    fun download(url: String, dest: File) {
        val c = open(url, emptyMap())
        try {
            if (c.responseCode != 200) throw HttpStatusException(c.responseCode, retryAfter = c.getHeaderField("Retry-After")?.trim()?.toLongOrNull())
            val tmp = File(dest.parentFile, dest.name + ".part")
            c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        } finally {
            c.disconnect()
        }
    }
}

/**
 * Settings → "Use mobile data for sync" (0.52): one switch for everything Rivedi fetches in the background, Drive
 * sync and the weekly IMDb ratings file. On (the default) they run on any network; off, they wait for Wi-Fi or
 * another unmetered network. Replaces 0.x's separate IMDb switch.
 */
object Net {
    private val mobile = androidx.compose.runtime.mutableStateOf(true)
    val mobileData: Boolean get() = mobile.value

    private fun prefs(ctx: android.content.Context) = ctx.getSharedPreferences("net", android.content.Context.MODE_PRIVATE)

    fun load(ctx: android.content.Context) {
        mobile.value = prefs(ctx).getBoolean("mobile", true)
    }

    fun setMobileData(ctx: android.content.Context, on: Boolean) {
        mobile.value = on
        prefs(ctx).edit().putBoolean("mobile", on).apply()
        if (on) {
            Drive.syncSoon(ctx)
            Imdb.refreshIfDue(ctx)
        }
    }

    /** Whether background fetching may run now. */
    fun allowed(ctx: android.content.Context): Boolean = mobileData || unmetered(ctx)

    fun unmetered(ctx: android.content.Context): Boolean {
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}

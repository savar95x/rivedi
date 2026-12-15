package dev.savar.rivedi

import android.content.Context

/**
 * The changelog inside the app (0.94.42, Settings → About → What's new). The build copies the repo's CHANGELOG.md
 * into the APK's assets (`changelogAsset` in app/build.gradle.kts), so it works offline and always matches the
 * installed version. [parse] is pure and tested.
 */
object Changelog {
    data class Item(val text: String, val depth: Int)
    data class Release(val version: String, val date: String, val items: List<Item>)

    private val HEADING = Regex("""^##\s*\[([^\]]+)\]\s*(?:-\s*(.+))?$""")
    private val BULLET = Regex("""^(\s*)[-*]\s+(.*)$""")

    fun load(ctx: Context): List<Release> =
        runCatching { ctx.assets.open("CHANGELOG.md").bufferedReader().use { parse(it.readText()) } }.getOrDefault(emptyList())

    fun parse(md: String): List<Release> {
        val out = ArrayList<Release>()
        var version: String? = null
        var date = ""
        var items = ArrayList<Item>()
        fun flush() { version?.let { out += Release(it, date, items) } }
        for (raw in md.lines()) {
            val line = raw.trimEnd()
            val h = HEADING.find(line.trim())
            if (h != null) {
                flush()
                version = h.groupValues[1].trim()
                date = h.groupValues[2].trim()
                items = ArrayList()
                continue
            }
            if (version == null || line.isBlank()) continue
            val b = BULLET.find(line)
            if (b != null) {
                items += Item(plain(b.groupValues[2]), if (b.groupValues[1].length >= 2) 1 else 0)
            } else if (items.isNotEmpty()) {
                // A wrapped line belongs to the bullet above it.
                val last = items.removeAt(items.size - 1)
                items += last.copy(text = last.text + " " + plain(line.trim()))
            }
        }
        flush()
        return out
    }

    /** Markdown marks out: **bold**, `code`, [text](link). */
    internal fun plain(s: String): String = s
        .replace(Regex("""\[([^\]]+)\]\([^)]*\)"""), "$1")
        .replace("**", "")
        .replace("`", "")
        .trim()

    /** "2026-12-15" → "15 Dec 2026"; anything else as it is. */
    fun day(date: String): String = runCatching {
        java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH))
    }.getOrDefault(date)
}

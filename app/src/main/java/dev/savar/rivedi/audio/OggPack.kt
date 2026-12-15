package dev.savar.rivedi

import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Opus memos packed tightly (0.94.64). Android's Ogg writer (MediaMuxer) gives every 20 ms Opus packet its own Ogg
 * page, and each page's 28-byte header plus its lacing byte came to about 40 % of a memo (measured on the owner's
 * memos: 26.8 kbps on disk for 15.6 kbps of voice). [repack] rewrites the same packets, byte for byte, into pages of
 * about a second each ([PER_PAGE] packets): nothing is decoded or encoded, so the memo sounds exactly the same.
 * The recorder packs every new memo this way (the owner's older memos were repacked by a one-off migration in
 * 0.94.64, removed in 0.94.66). Pure, tested.
 */
object OggPack {
    /** Packets per page: 50 × 20 ms ≈ a second, which also keeps every page well under its 255 lacing values. */
    const val PER_PAGE = 50

    /** One Opus packet and the granule position of the page it ended on, or -1 when that page ended another. */
    class Packet(val bytes: ByteArray, val granule: Long)

    class Stream(val serial: Int, val packets: List<Packet>)

    /** The packets of a single Ogg stream, or null for anything else (bad CRC, cut off, two streams). */
    fun read(b: ByteArray): Stream? {
        var p = 0
        var serial: Int? = null
        val packets = ArrayList<Packet>()
        val cur = ByteArrayOutputStream()
        while (p < b.size) {
            if (p + 27 > b.size) return null
            if (b[p] != 'O'.code.toByte() || b[p + 1] != 'g'.code.toByte() || b[p + 2] != 'g'.code.toByte() || b[p + 3] != 'S'.code.toByte()) return null
            if (b[p + 4].toInt() != 0) return null
            val granule = le64(b, p + 6)
            val ser = le32(b, p + 14)
            val n = b[p + 26].toInt() and 0xff
            if (p + 27 + n > b.size) return null
            var len = 0
            for (i in 0 until n) len += b[p + 27 + i].toInt() and 0xff
            val end = p + 27 + n + len
            if (end > b.size) return null
            if (crc(b, p, end - p, skip = p + 22) != le32(b, p + 22)) return null
            if (serial == null) serial = ser else if (ser != serial) return null
            var q = p + 27 + n
            var last = -1
            for (i in 0 until n) {
                val s = b[p + 27 + i].toInt() and 0xff
                cur.write(b, q, s)
                q += s
                if (s < 255) {
                    packets += Packet(cur.toByteArray(), -1)
                    cur.reset()
                    last = packets.lastIndex
                }
            }
            if (last >= 0) packets[last] = Packet(packets[last].bytes, granule)
            p = end
        }
        if (cur.size() > 0 || serial == null) return null
        return Stream(serial, packets)
    }

    /**
     * [s] as Ogg Opus: OpusHead and OpusTags on their own pages, then the audio [perPage] packets to a page. A page
     * only ends where the source said where it was (a known granule), so every page keeps a true position. Null when
     * [s] isn't Opus or a run of packets wouldn't fit a page.
     */
    fun write(s: Stream, perPage: Int = PER_PAGE): ByteArray? {
        val ps = s.packets
        if (ps.size < 3 || !starts(ps[0].bytes, "OpusHead") || !starts(ps[1].bytes, "OpusTags")) return null
        val out = ByteArrayOutputStream()
        var seq = 0
        fun page(flags: Int, granule: Long, group: List<Packet>): Boolean {
            val lacing = ArrayList<Int>()
            for (pk in group) lacing += segments(pk.bytes.size)
            if (lacing.size > 255) return false
            val body = group.sumOf { it.bytes.size }
            val pg = ByteArray(27 + lacing.size + body)
            "OggS".forEachIndexed { i, c -> pg[i] = c.code.toByte() }
            pg[5] = flags.toByte()
            put64(pg, 6, granule)
            put32(pg, 14, s.serial)
            put32(pg, 18, seq++)
            pg[26] = lacing.size.toByte()
            lacing.forEachIndexed { i, v -> pg[27 + i] = v.toByte() }
            var q = 27 + lacing.size
            for (pk in group) { pk.bytes.copyInto(pg, q); q += pk.bytes.size }
            put32(pg, 22, crc(pg, 0, pg.size, skip = -1))
            out.write(pg)
            return true
        }
        if (!page(0x02, 0, listOf(ps[0]))) return null
        if (!page(0, 0, listOf(ps[1]))) return null
        // Runs of packets that end on a known granule: the only places a page may end.
        val units = ArrayList<List<Packet>>()
        var run = ArrayList<Packet>()
        for (pk in ps.drop(2)) {
            run += pk
            if (pk.granule != -1L) { units += run; run = ArrayList() }
        }
        if (run.isNotEmpty() || units.isEmpty()) return null
        var group = ArrayList<Packet>()
        var segs = 0
        for ((i, u) in units.withIndex()) {
            val us = u.sumOf { segments(it.bytes.size).size }
            if (us > 255) return null
            if (group.isNotEmpty() && (segs + us > 255 || group.size >= perPage)) {
                if (!page(0, group.last().granule, group)) return null
                group = ArrayList(); segs = 0
            }
            group.addAll(u); segs += us
            if (i == units.lastIndex && !page(0x04, group.last().granule, group)) return null
        }
        return out.toByteArray()
    }

    /** [b] repacked, only when the result holds exactly the same packets and ends at the same position; else null. */
    fun repack(b: ByteArray, perPage: Int = PER_PAGE): ByteArray? {
        val s = read(b) ?: return null
        val out = write(s, perPage) ?: return null
        val back = read(out) ?: return null
        if (back.packets.size != s.packets.size) return null
        for (i in s.packets.indices) if (!back.packets[i].bytes.contentEquals(s.packets[i].bytes)) return null
        if (back.packets.last().granule != s.packets.last().granule) return null
        return out
    }

    /** The memo's length from its last position and OpusHead's pre-skip (48 kHz), or null if [s] isn't Opus. */
    fun durationMs(s: Stream): Long? {
        val head = s.packets.firstOrNull()?.bytes ?: return null
        if (!starts(head, "OpusHead") || head.size < 19) return null
        val preSkip = (head[10].toInt() and 0xff) or ((head[11].toInt() and 0xff) shl 8)
        val end = s.packets.last().granule
        if (end < preSkip) return null
        return (end - preSkip) / 48
    }

    /** Number of Ogg pages in [b] (by their headers). */
    fun pages(b: ByteArray): Int {
        var p = 0
        var n = 0
        while (p + 27 <= b.size) {
            val segs = b[p + 26].toInt() and 0xff
            var len = 0
            for (i in 0 until segs) len += b[p + 27 + i].toInt() and 0xff
            p += 27 + segs + len
            n++
        }
        return n
    }

    /** Repacks [src] into [dest] (via a .part file). False leaves [dest] untouched and nothing behind. */
    fun repackFile(src: File, dest: File): Boolean {
        val tmp = File(dest.parentFile, dest.name + ".part")
        tmp.delete()
        val out = runCatching { repack(src.readBytes()) }.getOrNull() ?: return false
        return runCatching {
            tmp.writeBytes(out)
            if (dest.exists() && dest != src) dest.delete()
            tmp.renameTo(dest)
        }.getOrDefault(false).also { if (!it) tmp.delete() }
    }

    private fun segments(len: Int): List<Int> = List(len / 255) { 255 } + (len % 255)

    private fun starts(b: ByteArray, tag: String) = b.size >= tag.length && tag.indices.all { b[it] == tag[it].code.toByte() }

    private val TABLE = IntArray(256) { i ->
        var r = i shl 24
        repeat(8) { r = if (r and 0x80000000.toInt() != 0) (r shl 1) xor 0x04c11db7 else r shl 1 }
        r
    }

    /** Ogg's CRC-32 (polynomial 0x04c11db7, no reflection, start 0) over [len] bytes at [off]; the 4 bytes at [skip] count as 0. */
    internal fun crc(b: ByteArray, off: Int, len: Int, skip: Int): Int {
        var c = 0
        for (i in off until off + len) {
            val v = if (skip >= 0 && i >= skip && i < skip + 4) 0 else b[i].toInt() and 0xff
            c = (c shl 8) xor TABLE[((c ushr 24) xor v) and 0xff]
        }
        return c
    }

    private fun le32(b: ByteArray, p: Int) =
        (b[p].toInt() and 0xff) or ((b[p + 1].toInt() and 0xff) shl 8) or ((b[p + 2].toInt() and 0xff) shl 16) or ((b[p + 3].toInt() and 0xff) shl 24)

    private fun le64(b: ByteArray, p: Int): Long =
        (le32(b, p).toLong() and 0xffffffffL) or (le32(b, p + 4).toLong() shl 32)

    private fun put32(b: ByteArray, p: Int, v: Int) { for (i in 0 until 4) b[p + i] = (v ushr (8 * i)).toByte() }

    private fun put64(b: ByteArray, p: Int, v: Long) { for (i in 0 until 8) b[p + i] = (v ushr (8 * i)).toByte() }
}

package dev.savar.rivedi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OggPackTest {
    private fun res(name: String): ByteArray = javaClass.classLoader!!.getResourceAsStream("ogg/$name")!!.readBytes()

    @Test fun crcIsOggs() {
        // Ogg's CRC is CRC-32/CKSUM without the final inversion: check value 0x89A1897F.
        val b = "123456789".toByteArray()
        assertEquals(0x89A1897F.toInt(), OggPack.crc(b, 0, b.size, skip = -1))
    }

    @Test fun onePacketAPageIsPackedWithTheSamePackets() {
        // 4 s of Opus at 16 kbps written one 20 ms packet a page, as Android's MediaMuxer does.
        val src = res("one-per-page.ogg")
        val before = OggPack.read(src)!!
        assertEquals(OggPack.pages(src), before.packets.size)
        val out = OggPack.repack(src)!!
        val after = OggPack.read(out)!!
        assertEquals(before.packets.size, after.packets.size)
        before.packets.indices.forEach { assertArrayEquals(before.packets[it].bytes, after.packets[it].bytes) }
        assertEquals(before.packets.last().granule, after.packets.last().granule)
        assertEquals(OggPack.durationMs(before), OggPack.durationMs(after))
        // OpusHead, OpusTags, then about a second a page.
        assertEquals(2 + (before.packets.size - 2 + OggPack.PER_PAGE - 1) / OggPack.PER_PAGE, OggPack.pages(out))
        assertTrue("${out.size} vs ${src.size}", out.size < src.size * 0.7)
    }

    @Test fun matchesTheReferencePacking() {
        // packed.ogg: the same file packed by an independent script, checked to decode to identical audio.
        assertArrayEquals(res("packed.ogg"), OggPack.repack(res("one-per-page.ogg")))
    }

    @Test fun packedAgainChangesNothing() {
        val once = OggPack.repack(res("one-per-page.ogg"))!!
        assertArrayEquals(once, OggPack.repack(once))
    }

    @Test fun lengthComesFromTheLastPosition() {
        val ms = OggPack.durationMs(OggPack.read(res("one-per-page.ogg"))!!)!!
        assertTrue("$ms", ms in 3_990..4_030)
    }

    @Test fun anythingElseIsLeftAlone() {
        val src = res("one-per-page.ogg")
        assertNull(OggPack.repack(src.copyOf(src.size - 10))) // cut off
        val bad = src.copyOf().also { it[200] = (it[200] + 1).toByte() }
        assertNull(OggPack.repack(bad)) // CRC no longer matches
        assertNull(OggPack.repack("not an ogg file at all, just text".toByteArray()))
        assertNotNull(OggPack.repack(src))
    }
}

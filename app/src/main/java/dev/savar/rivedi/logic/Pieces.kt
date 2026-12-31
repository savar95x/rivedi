package dev.savar.rivedi

/**
 * A long recording cut into pieces short enough for a speech model on a phone (five minutes at once takes about 5 GB of
 * memory, 24 seconds about 1). Each cut falls in the quietest moment it can find, so no word is split. Pure, tested.
 */
object Pieces {
    const val MAX_S = 24
    private const val MIN_S = 12
    private const val FRAME_MS = 20
    /** A pause between phrases is about this long. */
    private const val QUIET_MS = 300

    fun cut(pcm: ShortArray, rate: Int = SAMPLE_RATE): List<IntRange> {
        val out = ArrayList<IntRange>()
        var from = 0
        while (pcm.size - from > MAX_S * rate) {
            val at = quietest(pcm, from + MIN_S * rate, from + MAX_S * rate, rate)
            out += from until at
            from = at
        }
        if (from < pcm.size) out += from until pcm.size
        return out
    }

    private fun quietest(pcm: ShortArray, from: Int, to: Int, rate: Int): Int {
        val frame = rate * FRAME_MS / 1000
        val loud = LongArray((to - from) / frame) { f ->
            var sum = 0L
            for (i in from + f * frame until from + (f + 1) * frame) sum += kotlin.math.abs(pcm[i].toInt())
            sum
        }
        val span = QUIET_MS / FRAME_MS
        var sum = 0L
        for (i in 0 until span) sum += loud[i]
        var best = sum
        var at = 0
        for (i in span until loud.size) {
            sum += loud[i] - loud[i - span]
            if (sum < best) { best = sum; at = i - span + 1 }
        }
        return from + (at + span / 2) * frame
    }
}

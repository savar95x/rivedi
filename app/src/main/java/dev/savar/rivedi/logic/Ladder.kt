package dev.savar.rivedi

/**
 * Your rated films on one score, sorted, for the "nearest to this" line under a slider
 * ("Black Panther 7.5 · Shutter Island 8.0"). Built once when a slider appears, then each move is a binary search,
 * so it stays instant however long the diary gets (the in-memory stand-in for an index on the score).
 */
class Ladder(entries: List<Rung>) {
    data class Rung(val name: String, val score: Int, val day: Long)

    private val rungs = entries.sortedWith(compareBy<Rung> { it.score }.thenByDescending { it.day })

    val size get() = rungs.size

    /** The [n] films closest to [t] (ties: the more recently watched), lowest score first. */
    fun near(t: Int, n: Int = 3): List<Rung> {
        if (rungs.isEmpty()) return emptyList()
        // First rung with score >= t, then widen both ways.
        var lo = 0
        var hi = rungs.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (rungs[mid].score < t) lo = mid + 1 else hi = mid
        }
        var left = lo - 1
        var right = lo
        val out = ArrayList<Rung>(n)
        while (out.size < n && (left >= 0 || right < rungs.size)) {
            val l = rungs.getOrNull(left)
            val r = rungs.getOrNull(right)
            val takeLeft = when {
                l == null -> false
                r == null -> true
                else -> t - l.score < r.score - t || (t - l.score == r.score - t && l.day > r.day)
            }
            if (takeLeft) { out.add(l!!); left-- } else { out.add(r!!); right++ }
        }
        return out.sortedBy { it.score }
    }

    companion object {
        /** One rung per film: its latest watch with this score. [except] is the watch being edited. */
        fun of(axis: String, watches: List<Watch>, titles: Map<String, Title>, except: String?): Ladder =
            Ladder(
                watches.asSequence()
                    .filter { !it.deleted && it.id != except && axis in it.scores }
                    .groupBy { it.titleId }
                    .mapNotNull { (id, ws) ->
                        val w = ws.maxWith(compareBy<Watch> { it.day }.thenBy { it.createdAt })
                        val t = titles[id]?.takeIf { !it.deleted } ?: return@mapNotNull null
                        Rung(t.name, w.scores.getValue(axis), w.day)
                    },
            )
    }
}

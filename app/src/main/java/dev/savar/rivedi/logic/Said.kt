package dev.savar.rivedi

/**
 * What you said, note by note, and what you typed. A watch's `thoughts` holds all of it as one text (typed, then each
 * voice note's words), because search, Rewind, Export and the web app read it there. The log and the entry page show it
 * apart: each note's words under that note. Pure, tested in ModelTest.
 */
object Said {
    /** [typed]: your own typing. [spoken]: a memo's file → its words. A memo whose words can't be told apart isn't in it. */
    data class Parts(val typed: String, val spoken: Map<String, String>)

    fun split(thoughts: String, memos: List<Memo>): Parts {
        val spoken = HashMap<String, String>()
        val taken = ArrayList<IntRange>()
        // Notes were added in order, so the last note is looked for from the end.
        var end = thoughts.length
        for (m in memos.asReversed()) {
            val t = m.transcript.trim()
            if (t.isEmpty()) continue
            val at = find(thoughts, t, end, taken) ?: find(thoughts, t, thoughts.length, taken) ?: continue
            taken += at until at + t.length
            end = at
            spoken[m.file] = t
        }
        // What's left between the notes: your typing, or a note you corrected by hand before notes had their own words.
        val left = ArrayList<String>()
        var from = 0
        for (r in taken.sortedBy { it.first }) { left += thoughts.substring(from, r.first); from = r.last + 1 }
        left += thoughts.substring(from)
        val paras = left.flatMap { it.split("\n\n") }.map { p -> p.trim().trimStart('.', ',', ';').trim() }
            .filter { p -> p.any(Char::isLetterOrDigit) }.toMutableList()
        for (m in memos) {
            if (m.transcript.isBlank() || m.file in spoken) continue
            val i = paras.indexOfFirst { Tidy.covered(m.transcript, it) && Tidy.covered(it, m.transcript) }
            if (i >= 0) spoken[m.file] = paras.removeAt(i)
        }
        val typed = paras.joinToString("\n\n")
        // Never put into Thoughts at all: shown tidied. In there but mixed with other words: it stays where it is.
        for (m in memos) {
            if (m.transcript.isBlank() || m.file in spoken || Tidy.covered(m.transcript, typed)) continue
            spoken[m.file] = Tidy.tidy(m.transcript)
        }
        return Parts(typed, spoken)
    }

    private fun find(text: String, t: String, end: Int, taken: List<IntRange>): Int? {
        var at = if (end < t.length) -1 else text.lastIndexOf(t, end - t.length)
        while (at >= 0) {
            val whole = (at == 0 || !text[at - 1].isLetterOrDigit()) && (at + t.length == text.length || !text[at + t.length].isLetterOrDigit())
            if (whole && taken.none { at <= it.last && it.first < at + t.length }) return at
            at = if (at == 0) -1 else text.lastIndexOf(t, at - 1)
        }
        return null
    }

    /** One text again, for saving. [inTyped]: memos whose words are already somewhere in [typed]. */
    fun whole(typed: String, memos: List<Memo>, inTyped: Set<String> = emptySet()): String =
        (listOf(typed) + memos.filter { it.file !in inTyped }.map { it.transcript }).map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n\n")

    /** [w] with [words] as what the memo [file] says; the other memos and your typing as they are. */
    fun put(w: Watch, file: String, words: String): Watch {
        val p = split(w.thoughts, w.memos)
        val hidden = w.memos.filter { it.transcript.isNotBlank() && it.file !in p.spoken && it.file != file }.map { it.file }.toSet()
        val memos = w.memos.map { m -> if (m.file == file) m.copy(transcript = words) else p.spoken[m.file]?.let { m.copy(transcript = it) } ?: m }
        return w.copy(thoughts = whole(p.typed, memos, hidden), memos = memos)
    }

    /**
     * The next piece of speech after [soFar]. The recognizer ends a piece at every pause, which isn't the end of a
     * sentence ("As. He did."). With its own punctuation, that's kept; without, a full stop goes in only after a run
     * of [RUN] words that doesn't stop on a word like "the" or "because".
     */
    fun join(soFar: String, piece: String): String {
        val raw = piece.trim()
        val tidy = Tidy.tidy(raw).let { if (raw.endsWith(',') && it.isNotEmpty() && it.last().isLetterOrDigit()) "$it," else it }
        if (tidy.isEmpty()) return soFar
        val cur = soFar.trimEnd()
        if (cur.isEmpty()) return tidy
        if (cur.last() in ".!?…") return "$cur $tidy"
        val lower = if (raw.first().isLowerCase() && !I.containsMatchIn(tidy)) tidy.replaceFirstChar { it.lowercase() } else tidy
        val run = WORD.findAll(cur.substring(cur.indexOfLast { it in ".!?…" } + 1)).map { it.value.lowercase() }.toList()
        val ends = cur.last().isLetterOrDigit() && run.size >= RUN && run.last() !in OPEN
        return if (ends) "$cur. $tidy" else "$cur $lower"
    }

    const val RUN = 8
    private val I = Regex("""^I(?![\p{L}\p{N}])""")
    private val WORD = Regex("""[\p{L}\p{N}'’]+""")
    /** Words a sentence doesn't end on. */
    private val OPEN = setOf(
        "a", "an", "the", "and", "or", "but", "so", "because", "as", "if", "than", "of", "to", "in", "on", "at", "for", "from", "with", "by", "into", "about",
        "is", "are", "was", "were", "be", "been", "am", "i", "he", "she", "we", "they", "my", "your", "his", "their", "our", "its", "this", "these", "those",
        "very", "really", "just", "like", "that", "which", "who", "when", "where", "while", "has", "have", "had", "will", "would", "can", "could", "should", "i'm", "it's", "that's", "he's", "she's",
    )
}

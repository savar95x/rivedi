package dev.savar.rivedi

/**
 * Transcripts tidied for reading (0.74, the owner's ask), on the phone, by rules: nothing leaves the device. The
 * stored transcript is never changed (an opened transcript has an "Original" toggle, and Export keeps the original);
 * this is only how it's shown. Pure, tested in ModelTest.
 *
 * What it does: drops fillers ("uh", "um", "erm", "hmm"), "you know" where it's filler (not "do you know", "you know
 * what I mean"), collapses stuttered repeats ("the the", "I I"), and fixes spacing, stray commas, a lone "i", and
 * capitals at the start of each sentence.
 */
object Tidy {
    private val FILLER = Regex("""(?i)(?:,\s*)?(?<![\p{L}\p{N}'])(?:u+h+m*|u+m+|e+r+m+|e+r+|h+m+)(?![\p{L}\p{N}'])\s*,?""")

    // "you know" as filler: not after a word that makes it a question or a real clause ("do you know", "if you know",
    // "we know"... the "you" there isn't this one), and not before a word that makes it the real verb ("you know what
    // I mean", "you know that", "you know him").
    private val YOU_KNOW = Regex(
        """(?i)(?:,\s*)?(?<!\b(?:do|did|don't|didn't|does|if|as|would|will|could|might|should|we|they|i|you|that|what|how)\s)""" +
            """\byou know\b(?!\s+(?:what|that|how|why|where|when|who|whom|whether|if|it|him|her|them|me|us|this|these|those|the|a|an|about|anything|nothing|everything|someone|somebody|anyone|anybody|any|some|more|better|exactly|each|everyone)\b)\s*,?""",
    )
    private val REPEAT = Regex("""(?i)(?<![\p{L}\p{N}'])([\p{L}\p{N}']+)(?:\s+\1)+(?![\p{L}\p{N}'])""")
    private val SPACE_BEFORE_PUNCT = Regex("""\s+([,.!?;:])""")
    private val NO_SPACE_AFTER = Regex("""([,!?;:]|\.(?!\d))(?=\p{L})""")
    private val SPACES = Regex("""[ \t]{2,}""")
    private val DOUBLE_COMMA = Regex(""",(\s*,)+""")
    private val COMMA_BEFORE_END = Regex(""",\s*([.!?])""")
    private val COMMA_AFTER_START = Regex("""(^|[.!?]\s+),\s*""")
    private val LONE_I = Regex("""(?<![\p{L}\p{N}'])i(?=['’]|(?![\p{L}\p{N}]))""")
    private val SENTENCE_START = Regex("""(^|[.!?]\s+)(\p{Ll})""")

    fun tidy(raw: String): String {
        if (raw.isBlank()) return raw
        var s = raw.replace('\n', ' ')
        s = FILLER.replace(s, " ")
        s = YOU_KNOW.replace(s, " ")
        s = REPEAT.replace(s) { it.groupValues[1] }
        s = SPACES.replace(s, " ")
        s = SPACE_BEFORE_PUNCT.replace(s, "$1")
        s = DOUBLE_COMMA.replace(s, ",")
        s = COMMA_BEFORE_END.replace(s, "$1")
        s = s.trim()
        s = COMMA_AFTER_START.replace(s, "$1")
        s = s.trim().trimEnd(',').trim()
        s = NO_SPACE_AFTER.replace(s, "$1 ")
        s = LONE_I.replace(s, "I")
        s = SENTENCE_START.replace(s) { it.groupValues[1] + it.groupValues[2].uppercase() }
        return s
    }

    private val WORD = Regex("""[\p{L}\p{N}']+""")

    private fun words(s: String) = WORD.findAll(s.lowercase()).map { it.value }.toList()

    /**
     * Is this memo's transcript already in [thoughts]? True when nearly all its words (85 %, counting repeats) are
     * there: the transcript went into Thoughts when it was recorded, maybe lightly edited since. Then the card doesn't
     * offer it again: the same words are never shown twice.
     */
    fun covered(transcript: String, thoughts: String): Boolean {
        val t = words(transcript)
        if (t.isEmpty()) return true
        val pool = HashMap<String, Int>()
        words(thoughts).forEach { pool[it] = (pool[it] ?: 0) + 1 }
        var hit = 0
        t.forEach { w -> val n = pool[w] ?: 0; if (n > 0) { hit++; pool[w] = n - 1 } }
        return hit >= t.size * 0.85
    }
}

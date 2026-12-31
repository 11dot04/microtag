package com.microtag.rules

/**
 * A sequence: one app's run of notifications (ordered, out for delivery, arriving...) turned into one live progress
 * chip. The person confirms the stages once; after that a notification that matches a later stage moves the bar
 * forward, never back. Pure Kotlin, tested on the JVM.
 */
/** [icon] is a Material icon name for this stage's chip, or blank to use the rule's own icon. */
data class SeqStage(val label: String, val regex: String, val icon: String = "")

object Sequence {
    const val MIN_STAGES = 2
    const val MAX_STAGES = 8
    /** A run that has not moved for this long starts over, so an old order does not hold the bar of the next one. */
    const val IDLE_RESET_MS = 12 * 60 * 60_000L
    /** How long the finished chip stays up. */
    const val DONE_SHOW_SECONDS = 25

    /** What the chip shows after a notification. [stage] is the 0-based stage reached; [filled] is how many segments are filled. */
    class Update(val stage: Int, val total: Int, val label: String, val finished: Boolean, val etaMin: Int?, val moved: Boolean) {
        val filled: Int get() = stage + 1
        val percent: Int get() = filled * 100 / total
    }

    /** The saved position of one sequence rule. */
    class State(val stage: Int, val atMs: Long) {
        fun encode() = "$stage,$atMs"
        companion object {
            val NONE = State(-1, 0L)
            fun decode(s: String?): State {
                val p = s?.split(',') ?: return NONE
                if (p.size != 2) return NONE
                return State(p[0].toIntOrNull() ?: return NONE, p[1].toLongOrNull() ?: return NONE)
            }
        }
    }

    /** The one pattern the ordinary rule machinery matches with: any stage. */
    fun combined(stages: List<SeqStage>): String = stages.joinToString("|") { "(?:${it.regex})" }

    private val ETA = Regex("""(?i)\b(\d{1,3})\s*(?:-\s*\d{1,3}\s*)?(min|mins|minutes?)\b""")
    fun eta(text: String): Int? = ETA.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..600 }

    /**
     * Moves [state] on for a notification whose text is [text]. Returns the update to show and the new state, or null when
     * the notification fits no stage, or fits one that is not ahead of where the run is. [stageMatches] tells whether stage
     * i matches (so the caller owns regex safety and which field it reads).
     */
    fun advance(count: Int, state: State, now: Long, stageMatches: (Int) -> Boolean, text: String): Pair<Update, State>? {
        val done = state.stage >= count - 1 && state.stage >= 0
        val stale = state.stage < 0 || now - state.atMs > IDLE_RESET_MS
        // The furthest stage that matches wins, so a notification that covers several stages lands on the last one.
        var hit = -1
        for (i in count - 1 downTo 0) if (stageMatches(i)) { hit = i; break }
        if (hit < 0) return null
        // A finished run ignores repeats of its last stage; an earlier stage, or a long wait, starts the next run.
        if (done && !stale && hit == count - 1) return null
        val from = if (stale || done) -1 else state.stage
        if (hit <= from) return null
        return Update(hit, count, "", hit == count - 1, eta(text), moved = true) to State(hit, now)
    }

    /**
     * A phrase that identifies a stage from a sample notification, as a pattern: the longest run of plain words (up to
     * five) within one sentence, since the words that stay the same between orders are the lowercase ones; names, numbers
     * and times change. Only a sentence's first word may start with a capital. Falls back to the first words. The person
     * can edit it.
     */
    fun phrase(title: String, text: String): String {
        val source = text.ifBlank { title }
        var best: List<String> = emptyList()
        for (sentence in source.split(Regex("""[.!?\n]+"""))) {
            val words = sentence.split(Regex("""\s+""")).map { it.trim(',', ':', ';', '"', '\'', '(', ')') }.filter { it.isNotEmpty() }
            var i = 0
            while (i < words.size) {
                if (!plain(words[i], i == 0)) { i++; continue }
                var j = i + 1
                while (j < words.size && plain(words[j], false) && j - i < 5) j++
                if (j - i > best.size) best = words.subList(i, j)
                i = j
            }
        }
        if (best.size < 2) best = source.split(Regex("""[.!?\n]+""")).firstOrNull().orEmpty().split(Regex("""\s+"""))
            .map { it.trim(',', ':', ';', '"', '\'', '(', ')') }.filter { w -> w.length in 2..14 && w.all(Char::isLetter) }.take(3)
        return best.joinToString("""\W+""")
    }

    /**
     * [phrase] for each of a sequence's samples (title to text), leaving out sentences two of them share ("Tap to view
     * details"), which would make one step answer for another.
     */
    fun phrases(samples: List<Pair<String, String>>): List<String> {
        fun sentences(t: String) = t.split(Regex("""[.!?\n]+""")).map { it.trim() }.filter { it.isNotEmpty() }
        val all = samples.map { sentences(it.second) }
        return samples.mapIndexed { i, (title, _) ->
            val others = all.filterIndexed { k, _ -> k != i }.flatten().map { it.lowercase() }.toSet()
            phrase(title, all[i].filter { it.lowercase() !in others }.joinToString(". "))
        }
    }

    private fun plain(w: String, first: Boolean) = w.length in 2..14 && w.all(Char::isLetter) && (first || w.all { it.isLowerCase() })

    /**
     * The pattern for the words the person tapped ([picked], out of the notification's [words]): each word literally
     * (numbers as any number), in the order they appear; words that sit next to each other are joined by a gap of
     * punctuation or spaces, the rest by anything. Case does not matter.
     */
    fun pattern(words: List<String>, picked: Collection<String>): String {
        val at = words.indices.filter { words[it] in picked }
        if (at.isEmpty()) return ""
        val sb = StringBuilder("(?i)")
        at.forEachIndexed { k, i ->
            if (k > 0) sb.append(if (i == at[k - 1] + 1) """\W+""" else ".*?")
            val w = words[i]
            if (w.all(Char::isDigit)) sb.append("""\d+""") else w.forEach { c -> if (c.isLetterOrDigit()) sb.append(c) else sb.append('\\').append(c) }
        }
        return sb.toString()
    }

    /** A pattern as plain words for display: no escapes, numbers as #, gaps as an ellipsis. */
    fun friendly(regex: String): String = regex
        .replace("(?i)", "").replace("""\p{L}+""", "…").replace("""\W+""", " ").replace("""\d+""", "#")
        .replace(".*?", " … ").replace(Regex("""\\(.)"""), "$1").replace(Regex("""[()?:|*]"""), " ")
        .replace(Regex("""\s+"""), " ").trim()

    /** A short stage label from a sample: its title, or the first words of its text. */
    fun labelOf(title: String, text: String): String {
        val t = title.trim().ifBlank { text.trim() }
        val words = t.split(Regex("""\s+""")).take(4).joinToString(" ")
        return if (words.length > 22) words.take(21).trimEnd() + "…" else words
    }
}

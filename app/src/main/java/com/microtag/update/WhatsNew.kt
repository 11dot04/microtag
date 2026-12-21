package com.microtag.update

/**
 * The "what's new" text: the `## x.y.z` sections of CHANGELOG.md (copied into the app's assets at build time),
 * cut down to the ones between the version the person last saw and the one now installed.
 * Pure Kotlin, so it is tested off the phone.
 */
object WhatsNew {

    class Item(val title: String, val body: String)
    class Section(val version: String, val items: List<Item>)

    private val HEADING = Regex("""^##\s+v?(\d+(?:\.\d+)*)\s*$""")
    private val NEXT = Regex("""(?i)^##\s+next\s*$""")
    private val BOLD = Regex("""^\*\*(.+?)\*\*\s*(.*)$""")

    /** Every numbered section, newest first as written. "## Next" and prose outside a section are ignored. */
    fun parse(text: String): List<Section> {
        val out = ArrayList<Section>()
        var version: String? = null
        var items = ArrayList<Item>()
        fun flush() { version?.let { out.add(Section(it, items)) }; items = ArrayList() }
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.startsWith("## ")) {
                flush()
                // "## Next" is kept as "next": never part of an update's list, but a preview can show it.
                version = HEADING.matchEntire(line)?.groupValues?.get(1) ?: if (NEXT.matches(line)) "next" else null
            } else if (version != null) {
                when {
                    line.startsWith("- ") -> items.add(item(line.removePrefix("- ").trim()))
                    line.isNotEmpty() && items.isEmpty() -> items.add(Item("", line))   // a lead sentence, as under 1.0.0
                    line.isNotEmpty() -> {}                                              // wrapped text is not used
                }
            }
        }
        flush()
        return out
    }

    private fun item(s: String): Item {
        val m = BOLD.matchEntire(s) ?: return Item("", s)
        return Item(m.groupValues[1].trim().trimEnd('.', ':'), m.groupValues[2].trim())
    }

    /** > 0 when [a] is newer than [b]. Missing parts count as 0. */
    fun compare(a: String, b: String): Int {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-', '+').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val x = parts(a); val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /**
     * What to show after an update: sections newer than [lastSeen] up to and including [current], newest first.
     * With no [lastSeen] (an update from a build that did not record it) only the current version's section.
     */
    fun between(sections: List<Section>, lastSeen: String?, current: String): List<Section> =
        sections.filter { compare(it.version, current) <= 0 && (if (lastSeen == null) compare(it.version, current) == 0 else compare(it.version, lastSeen) > 0) }
            .sortedWith { a, b -> compare(b.version, a.version) }
            .filter { it.items.isNotEmpty() }
}

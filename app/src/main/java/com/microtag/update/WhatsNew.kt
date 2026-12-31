package com.microtag.update

/**
 * Parses `## x.y.z` sections from CHANGELOG.md for the post-update sheet.
 * Pure Kotlin for JVM unit testing.
 */
object WhatsNew {

    enum class Kind { ENTRY, HEADING, BULLET }

    class Item(val title: String, val body: String, val kind: Kind = Kind.ENTRY)
    class Section(val version: String, val items: List<Item>)

    private val HEADING = Regex("""^##\s+v?(\d+(?:\.\d+)*)\s*$""")
    private val NEXT = Regex("""(?i)^##\s+next\s*$""")
    private val BOLD = Regex("""^\*\*(.+?)\*\*\s*(.*)$""")

    /** Returns numbered sections (plus `## Next` as "next") in file order. */
    fun parse(text: String): List<Section> {
        val out = ArrayList<Section>()
        var version: String? = null
        var inSub = false
        var items = ArrayList<Item>()
        fun flush() { version?.let { out.add(Section(it, items)) }; items = ArrayList(); inSub = false }
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.startsWith("## ")) {
                flush()
                version = HEADING.matchEntire(line)?.groupValues?.get(1) ?: if (NEXT.matches(line)) "next" else null
            } else if (version != null) {
                when {
                    line.startsWith("### ") -> {
                        inSub = true
                        items.add(Item(line.removePrefix("### ").trim(), "", Kind.HEADING))
                    }
                    line.startsWith("- ") -> items.add(item(line.removePrefix("- ").trim(), inSub))
                    line.isNotEmpty() && items.isEmpty() -> items.add(Item("", line))
                }
            }
        }
        flush()
        return out
    }

    private fun item(s: String, bullet: Boolean): Item {
        val m = BOLD.matchEntire(s) ?: return Item("", s, if (bullet) Kind.BULLET else Kind.ENTRY)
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

    /** Sections in (lastSeen, current], newest first; only [current] when [lastSeen] is null. */
    fun between(sections: List<Section>, lastSeen: String?, current: String): List<Section> =
        sections.filter { compare(it.version, current) <= 0 && (if (lastSeen == null) compare(it.version, current) == 0 else compare(it.version, lastSeen) > 0) }
            .sortedWith { a, b -> compare(b.version, a.version) }
            .filter { it.items.isNotEmpty() }
}

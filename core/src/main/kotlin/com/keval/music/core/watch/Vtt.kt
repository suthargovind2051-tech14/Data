package com.keval.music.core.watch

/** One line of captions and when it shows. */
data class Cue(val fromMs: Long, val toMs: Long, val text: String)

/** Reads a captions file (WebVTT) into lines a watch can show over the picture. */
object Vtt {
    private val TIME = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{3})""")
    private val ENTITIES = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&nbsp;" to " ", "&#39;" to "'", "&quot;" to "\"")

    fun read(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        for (block in text.replace("\r", "").split(Regex("\n[ \t]*\n"))) {
            val lines = block.lines()
            val at = lines.indexOfFirst { "-->" in it }
            if (at < 0) continue
            val t = TIME.findAll(lines[at]).take(2).map(::ms).toList()
            if (t.size < 2 || t[1] <= t[0]) continue
            val words = lines.drop(at + 1).map { l -> ENTITIES.entries.fold(l.replace(Regex("<[^>]*>"), "")) { a, (k, v) -> a.replace(k, v) }.trim() }.filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            // YouTube's own captions roll: each line comes again above the next one. Only what's new shows.
            val fresh = words.filter { w -> out.lastOrNull()?.text?.lines()?.contains(w) != true }
            if (fresh.isEmpty()) out[out.lastIndex] = out.last().copy(toMs = maxOf(out.last().toMs, t[1])) else out += Cue(t[0], t[1], fresh.joinToString("\n"))
        }
        return out
    }

    private fun ms(m: MatchResult): Long { val (h, min, s, ms) = m.destructured; return (((h.ifEmpty { "0" }.toLong() * 60) + min.toLong()) * 60 + s.toLong()) * 1000 + ms.toLong() }

    fun at(cues: List<Cue>, ms: Long): String = cues.lastOrNull { it.fromMs <= ms && ms < it.toMs }?.text.orEmpty()
}

package com.keval.vids.data

import com.keval.music.core.vids.Hit
import com.keval.music.core.vids.PlaylistItem
import com.keval.music.core.vids.Video
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** One entry of a kept list: a video, a Mix or playlist, or a row of Shorts. */
@Serializable
private data class KeptHit(val v: Video? = null, val p: PlaylistItem? = null, val s: List<Video>? = null)

@Serializable
private data class KeptHome(val at: Long, val who: String, val topics: List<String>, val hits: List<KeptHit>)

/** The first page of Home as it was last time, so the app opens with pictures instead of grey blocks. */
class LastHome(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val json = Json { ignoreUnknownKeys = true }

    class Page(val topics: List<String>, val hits: List<Hit>)

    /** [who] is whose list it is: another account never sees it. */
    fun save(who: String, topics: List<String>, hits: List<Hit>) {
        val kept = hits.take(40).mapNotNull {
            when (it) {
                is Hit.V -> KeptHit(v = it.video)
                is Hit.P -> KeptHit(p = it.playlist)
                is Hit.S -> KeptHit(s = it.shorts)
                is Hit.C -> null
            }
        }
        if (kept.isEmpty()) return
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.encodeToString(KeptHome.serializer(), KeptHome(clock(), who, topics, kept)))
            tmp.renameTo(file)
        }
    }

    fun load(who: String, maxAgeMs: Long): Page? {
        val k = runCatching { json.decodeFromString(KeptHome.serializer(), file.readText()) }.getOrNull() ?: return null
        if (k.who != who || clock() - k.at !in 0..maxAgeMs) return null
        return Page(k.topics, k.hits.mapNotNull { h -> h.v?.let { Hit.V(it) } ?: h.p?.let { Hit.P(it) } ?: h.s?.let { Hit.S(it) } })
    }

    fun clear() { file.delete() }
}

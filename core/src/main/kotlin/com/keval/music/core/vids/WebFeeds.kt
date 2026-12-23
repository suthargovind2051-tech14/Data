package com.keval.music.core.vids

import com.keval.music.core.yt.WebPage
import com.keval.music.core.yt.WebVideo

/** A video from your account as the app shows it. */
fun WebVideo.toVideo(now: Long = System.currentTimeMillis()) = Video(
    id = id, title = title, channel = channel,
    channelUrl = if (channelId.isNotBlank()) "https://www.youtube.com/channel/$channelId" else "",
    channelAvatar = avatar, thumb = thumb, durationSec = seconds, views = VidsText.number(views),
    uploaded = published, uploadedAt = VidsText.time(published, now), live = live, short = short,
)

/**
 * One of YouTube's own lists, loading more as you go: [read] picks the videos from a page and
 * [more] fetches the page after it. A page with nothing to show is skipped.
 */
fun feedOf(first: WebPage, more: (String) -> WebPage, read: (WebPage) -> List<WebVideo> = { it.videos }): Feed<Video> {
    var page = first
    var tries = 0
    while (read(page).isEmpty() && page.next != null && tries++ < 3) page = more(page.next!!)
    val next = page.next
    return Feed(read(page).map { it.toVideo() }, if (next != null) { { feedOf(more(next), more, read) } } else null)
}

/** Your YouTube history from the top, stopping where the part you cleared here begins. */
fun historyFeed(first: WebPage, more: (String) -> WebPage, hidden: HiddenHistory): Feed<Video> {
    val videos = first.videos.map { it.toVideo() }
    val shown = WatchHistory.visible(videos, hidden) { it.id }
    val kept = videos.filter { it.id !in hidden.removed }
    val cut = WatchHistory.clearedFrom(kept.map { it.id }, hidden.cleared) < kept.size
    val next = first.next
    return Feed(shown, if (next != null && !cut) { { historyFeed(more(next), more, hidden) } } else null)
}

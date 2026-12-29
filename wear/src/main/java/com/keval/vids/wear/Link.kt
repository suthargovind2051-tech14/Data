package com.keval.vids.wear

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.keval.music.core.watch.Ask
import com.keval.music.core.watch.FileDone
import com.keval.music.core.watch.FileStream
import com.keval.music.core.watch.ListAnswer
import com.keval.music.core.watch.ListAsk
import com.keval.music.core.watch.PhoneNow
import com.keval.music.core.watch.WatchLink
import com.keval.music.core.watch.WatchLists
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The way to Duet on the phone. A stand-in in tests. */
interface Link {
    /** The phone with Duet can be reached. */
    val near: StateFlow<Boolean>
    /** What it said last; null until it has. */
    val now: StateFlow<PhoneNow?>
    /** Sends [bytes] under [path]; false when it didn't get there. */
    suspend fun send(path: String, bytes: ByteArray = ByteArray(0)): Boolean
    /** Opens one of the phone's lists; null when no answer comes. */
    suspend fun open(id: String): ListAnswer?
    /** Looks again whether the phone is there. */
    fun look()
}
suspend fun Link.ask(a: Ask) = send(WatchLink.DO, WatchLink.pack(a))

class RealLink(private val context: Context, private val scope: CoroutineScope) : Link {
    override val near = MutableStateFlow(false)
    override val now = MutableStateFlow<PhoneNow?>(null)
    @Volatile private var phone: String? = null
    private val number = AtomicInteger()
    private val waiting = ConcurrentHashMap<Int, CompletableDeferred<ListAnswer>>()

    init {
        runCatching {
            Wearable.getCapabilityClient(context).addListener({ info -> found(info.nodes.map { it.id to it.isNearby }) }, WatchLink.ON_PHONE)
        }
        look()
    }

    private fun found(nodes: List<Pair<String, Boolean>>) {
        phone = (nodes.firstOrNull { it.second } ?: nodes.firstOrNull())?.first
        near.value = phone != null
        if (phone == null) now.value = null
    }

    override fun look() {
        scope.launch(Dispatchers.IO) {
            runCatching { Tasks.await(Wearable.getCapabilityClient(context).getCapability(WatchLink.ON_PHONE, CapabilityClient.FILTER_REACHABLE), 5, TimeUnit.SECONDS) }
                .onSuccess { i -> found(i.nodes.map { it.id to it.isNearby }) }.onFailure { found(emptyList()) }
        }
    }

    override suspend fun send(path: String, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val to = phone ?: return@withContext false
        runCatching { Tasks.await(Wearable.getMessageClient(context).sendMessage(to, path, bytes), 6, TimeUnit.SECONDS) }.onFailure { look() }.isSuccess
    }

    override suspend fun open(id: String): ListAnswer? {
        val n = number.incrementAndGet()
        val d = CompletableDeferred<ListAnswer>()
        waiting[n] = d
        return try { if (send(WatchLink.OPEN, WatchLink.pack(ListAsk(id, n)))) withTimeoutOrNull(25_000) { d.await() } else null } finally { waiting.remove(n) }
    }

    fun received(path: String, bytes: ByteArray) {
        when (path) {
            WatchLink.NOW -> WatchLink.read<PhoneNow>(bytes)?.let { now.value = it }
            WatchLink.LIST -> WatchLink.read<ListAnswer>(bytes)?.let { waiting[it.number]?.complete(it) }
        }
    }
}

/** Woken by Google's services when the phone sends something. */
class LinkService : WearableListenerService() {
    private val app get() = application as WatchApp

    override fun onMessageReceived(e: MessageEvent) { (app.link as? RealLink)?.received(e.path, e.data) }

    override fun onDataChanged(events: DataEventBuffer) {
        for (e in events) {
            if (e.type != DataEvent.TYPE_CHANGED || e.dataItem.uri.path != WatchLink.LISTS) continue
            val asset = DataMapItem.fromDataItem(e.dataItem).dataMap.getAsset(WatchLink.LISTS_ASSET) ?: continue
            runCatching {
                val bytes = Tasks.await(Wearable.getDataClient(this).getFdForAsset(asset), 20, TimeUnit.SECONDS).inputStream.use { it.readBytes() }
                WatchLink.read<WatchLists>(bytes)?.let { app.store.lists(it); app.store.save() }
            }
        }
    }

    /** One of your own songs arrives. This isn't the main thread, and Google's services wait for it. */
    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (!channel.path.startsWith(WatchLink.FILE)) return
        val client = Wearable.getChannelClient(this)
        val id = channel.path.removePrefix(WatchLink.FILE)
        val done = runCatching {
            val info = Tasks.await(client.getInputStream(channel), 20, TimeUnit.SECONDS).use { FileStream.read(it, app.store.songs) }
            app.store.arrived(info); app.store.save()
        }.fold({ FileDone(id, true) }, { FileDone(id, false, it.message.orEmpty()) })
        runCatching { Tasks.await(client.close(channel), 5, TimeUnit.SECONDS) }
        runCatching { Tasks.await(Wearable.getMessageClient(this).sendMessage(channel.nodeId, WatchLink.FILE_DONE, WatchLink.pack(done)), 5, TimeUnit.SECONDS) }
    }
}

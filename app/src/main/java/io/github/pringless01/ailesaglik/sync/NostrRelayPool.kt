package io.github.pringless01.ailesaglik.sync

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class RelayState {
    CONNECTING,
    CONNECTED,
    DISCONNECTED
}

data class RelayPoolStatus(
    val connectedCount: Int = 0,
    val totalCount: Int = 0,
    val statuses: Map<String, RelayState> = emptyMap()
)

data class IncomingRelayEvent(
    val relayUrl: String,
    val event: NostrEvent,
    val isAfterEose: Boolean
)

/**
 * Manages concurrent WebSocket connections to multiple public Nostr relays with auto-reconnect,
 * event publishing with OK acknowledgements, and one-shot background fetches.
 */
class NostrRelayPool(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val activeSockets = ConcurrentHashMap<String, WebSocket>()
    private val relayStates = ConcurrentHashMap<String, RelayState>()
    private val reconnectJobs = ConcurrentHashMap<String, Job>()
    private val eoseReceivedRelays = ConcurrentHashMap.newKeySet<String>()
    private val pendingAcks = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    @Volatile
    private var currentRelays: List<String> = emptyList()

    @Volatile
    private var currentTopicTags: List<String> = emptyList()

    @Volatile
    private var currentSinceEpochSec: Long? = null

    @Volatile
    private var isActiveSession: Boolean = false

    /**
     * Incremented on every [disconnect]. Socket callbacks capture the generation they were opened
     * in, so late `onClosed`/`onFailure` callbacks from a previous session cannot evict the new
     * session's socket or schedule a duplicate reconnect.
     */
    private val sessionGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    private val _poolStatus = MutableStateFlow(RelayPoolStatus())
    val poolStatus: StateFlow<RelayPoolStatus> = _poolStatus.asStateFlow()

    private val _incomingEvents = MutableSharedFlow<IncomingRelayEvent>(extraBufferCapacity = 128)
    val incomingEvents: SharedFlow<IncomingRelayEvent> = _incomingEvents.asSharedFlow()

    fun connectAndSubscribe(
        relays: List<String>,
        topicTag: String,
        sinceEpochSec: Long? = null
    ) = connectAndSubscribe(relays, listOf(topicTag), sinceEpochSec)

    fun connectAndSubscribe(
        relays: List<String>,
        topicTags: List<String>,
        sinceEpochSec: Long? = null
    ) {
        val normalized = relays.distinct()
        val normalizedTopics = topicTags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        if (normalized.isEmpty() || normalizedTopics.isEmpty()) {
            disconnect()
            return
        }
        val sameConfig = isActiveSession &&
            currentRelays == normalized &&
            currentTopicTags == normalizedTopics &&
            activeSockets.isNotEmpty()
        if (sameConfig) return

        disconnect()
        isActiveSession = true
        currentRelays = normalized
        currentTopicTags = normalizedTopics
        currentSinceEpochSec = sinceEpochSec
        eoseReceivedRelays.clear()

        normalized.forEach { url ->
            relayStates[url] = RelayState.CONNECTING
            openSocket(url, attempt = 0)
        }
        publishStatus()
    }

    fun disconnect() {
        sessionGeneration.incrementAndGet()
        isActiveSession = false
        currentTopicTags = emptyList()
        reconnectJobs.values.forEach { it.cancel() }
        reconnectJobs.clear()
        activeSockets.values.forEach { socket ->
            runCatching { socket.close(1000, "Session closed") }
        }
        activeSockets.clear()
        relayStates.clear()
        eoseReceivedRelays.clear()
        publishStatus()
    }

    suspend fun publishEvent(
        event: NostrEvent,
        fallbackRelays: List<String>,
        timeoutMs: Long = 6_000L
    ): Boolean {
        val message = NostrProtocol.buildEventMessage(event)
        val deferred = CompletableDeferred<Boolean>()
        pendingAcks[event.id] = deferred

        val openSockets = activeSockets.values.toList()
        if (openSockets.isNotEmpty()) {
            var sentAny = false
            openSockets.forEach { socket ->
                if (socket.send(message)) sentAny = true
            }
            if (sentAny) {
                val acked = withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
                pendingAcks.remove(event.id)
                if (acked) return true
            }
        }
        pendingAcks.remove(event.id)

        // Fallback: open temporary one-shot sockets to publish directly
        return publishOneShot(event, fallbackRelays, timeoutMs)
    }

    suspend fun publishOneShot(
        event: NostrEvent,
        relays: List<String>,
        timeoutMs: Long = 7_000L
    ): Boolean {
        val uniqueRelays = relays.distinct()
        if (uniqueRelays.isEmpty()) return false
        val message = NostrProtocol.buildEventMessage(event)
        val result = CompletableDeferred<Boolean>()
        val failedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val tempSockets = mutableListOf<WebSocket>()

        uniqueRelays.forEach { url ->
            val request = Request.Builder().url(url).build()
            val ws = okHttpClient.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send(message)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        when (val parsed = NostrProtocol.parseRelayMessage(text)) {
                            is RelayMessage.OkMsg -> {
                                if (parsed.eventId == event.id && parsed.accepted) {
                                    result.complete(true)
                                }
                            }
                            else -> Unit
                        }
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (failedCount.incrementAndGet() >= uniqueRelays.size) {
                            result.complete(false)
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (failedCount.incrementAndGet() >= uniqueRelays.size) {
                            result.complete(false)
                        }
                    }
                }
            )
            tempSockets.add(ws)
        }

        return try {
            withTimeoutOrNull(timeoutMs) { result.await() } ?: false
        } finally {
            tempSockets.forEach { it.close(1000, "Done") }
        }
    }

    suspend fun fetchOnce(
        relays: List<String>,
        topicTag: String,
        sinceEpochSec: Long?,
        timeoutMs: Long = 7_000L
    ): List<NostrEvent> = fetchOnce(relays, listOf(topicTag), sinceEpochSec, timeoutMs)

    suspend fun fetchOnce(
        relays: List<String>,
        topicTags: List<String>,
        sinceEpochSec: Long?,
        timeoutMs: Long = 7_000L
    ): List<NostrEvent> {
        val cleanTopics = topicTags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        if (relays.isEmpty() || cleanTopics.isEmpty()) return emptyList()
        val subId = "sync-${System.currentTimeMillis()}"
        val reqMsg = NostrProtocol.buildSubscribeMessage(subId, cleanTopics, sinceEpochSec)
        val collected = ConcurrentHashMap<String, NostrEvent>()
        val eoseCount = java.util.concurrent.atomic.AtomicInteger(0)
        val done = CompletableDeferred<Unit>()
        val uniqueRelays = relays.distinct()
        val tempSockets = mutableListOf<WebSocket>()

        uniqueRelays.forEach { url ->
            val request = Request.Builder().url(url).build()
            val ws = okHttpClient.newWebSocket(
                request,
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        webSocket.send(reqMsg)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        when (val parsed = NostrProtocol.parseRelayMessage(text)) {
                            is RelayMessage.EventMsg -> {
                                if (NostrProtocol.verifyEvent(parsed.event)) {
                                    collected[parsed.event.id] = parsed.event
                                }
                            }
                            is RelayMessage.EoseMsg -> {
                                webSocket.send(NostrProtocol.buildCloseMessage(subId))
                                if (eoseCount.incrementAndGet() >= uniqueRelays.size) {
                                    done.complete(Unit)
                                }
                            }
                            else -> Unit
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        if (eoseCount.incrementAndGet() >= uniqueRelays.size) {
                            done.complete(Unit)
                        }
                    }
                }
            )
            tempSockets.add(ws)
        }

        withTimeoutOrNull(timeoutMs) { done.await() }
        tempSockets.forEach { runCatching { it.close(1000, "Fetch complete") } }
        return collected.values.sortedBy { it.createdAt }
    }

    private fun openSocket(url: String, attempt: Int) {
        if (!isActiveSession) return
        val generation = sessionGeneration.get()
        relayStates[url] = RelayState.CONNECTING
        publishStatus()

        val request = Request.Builder().url(url).build()
        val ws = okHttpClient.newWebSocket(
            request,
            object : WebSocketListener() {
                @Volatile
                private var opened = false

                private fun isStale(): Boolean =
                    !isActiveSession || generation != sessionGeneration.get()

                // A socket that connected successfully resets the backoff for its next reconnect.
                private fun nextAttempt(): Int = if (opened) 0 else attempt + 1

                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (isStale()) {
                        webSocket.close(1000, "Inactive")
                        return
                    }
                    opened = true
                    activeSockets[url] = webSocket
                    relayStates[url] = RelayState.CONNECTED
                    publishStatus()

                    val topics = currentTopicTags
                    if (topics.isEmpty()) return
                    val subHash = CircleCrypto.sha256(
                        topics.joinToString(",").toByteArray(Charsets.UTF_8)
                    ).toHexString().take(16)
                    val req = NostrProtocol.buildSubscribeMessage(
                        subscriptionId = "live-$subHash",
                        topicTags = topics,
                        sinceEpochSec = currentSinceEpochSec
                    )
                    webSocket.send(req)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (isStale()) return
                    when (val msg = NostrProtocol.parseRelayMessage(text)) {
                        is RelayMessage.EventMsg -> {
                            if (NostrProtocol.verifyEvent(msg.event)) {
                                val afterEose = eoseReceivedRelays.contains(url)
                                _incomingEvents.tryEmit(
                                    IncomingRelayEvent(
                                        relayUrl = url,
                                        event = msg.event,
                                        isAfterEose = afterEose
                                    )
                                )
                            }
                        }
                        is RelayMessage.OkMsg -> {
                            if (msg.accepted) {
                                pendingAcks[msg.eventId]?.complete(true)
                            }
                        }
                        is RelayMessage.EoseMsg -> {
                            eoseReceivedRelays.add(url)
                        }
                        is RelayMessage.NoticeMsg -> {
                            Log.d(TAG, "Relay notice [$url]: ${msg.message}")
                        }
                        RelayMessage.UnknownMsg -> Unit
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    handleDisconnect(url, nextAttempt(), webSocket, generation)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "Relay failure [$url]: ${t.message}")
                    handleDisconnect(url, nextAttempt(), webSocket, generation)
                }
            }
        )
        activeSockets[url] = ws
    }

    private fun handleDisconnect(url: String, nextAttempt: Int, socket: WebSocket, generation: Long) {
        if (generation != sessionGeneration.get()) return
        activeSockets.remove(url, socket)
        if (activeSockets.containsKey(url)) return
        relayStates[url] = RelayState.DISCONNECTED
        publishStatus()

        if (!isActiveSession) return
        reconnectJobs[url]?.cancel()
        reconnectJobs[url] = scope.launch {
            val backoffMs = (2_000L * (1L shl (nextAttempt - 1).coerceIn(0, 5))).coerceAtMost(60_000L)
            delay(backoffMs)
            if (isActiveSession && generation == sessionGeneration.get() && url in currentRelays) {
                openSocket(url, nextAttempt)
            }
        }
    }

    private fun publishStatus() {
        val snapshot = relayStates.toMap()
        val connected = snapshot.values.count { it == RelayState.CONNECTED }
        _poolStatus.value = RelayPoolStatus(
            connectedCount = connected,
            totalCount = currentRelays.size,
            statuses = snapshot
        )
    }

    companion object {
        private const val TAG = "NostrRelayPool"
    }
}

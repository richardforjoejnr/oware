package com.richardforjoe.matchkit

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

/**
 * An in-memory transport for tests, UI tests and the demo player. Connect two with
 * [connect]; set [isQuiet] to drop everything both ways, like walking out of range.
 */
class LoopbackTransport(override val me: PeerID = PeerID()) : MatchTransport {
    private val out = Channel<TransportEvent>(Channel.UNLIMITED)
    override val events: ReceiveChannel<TransportEvent> get() = out

    private val lock = Any()
    private val links = mutableMapOf<PeerID, LoopbackTransport>()
    private var quiet = false
    private var closed = false

    var isQuiet: Boolean
        get() = synchronized(lock) { quiet }
        set(value) = synchronized(lock) { quiet = value }

    /** Links the two, and each sees the other connect. */
    fun connect(other: LoopbackTransport) {
        synchronized(lock) { links[other.me] = other }
        synchronized(other.lock) { other.links[me] = this }
        out.trySend(TransportEvent.Connected(other.me))
        other.out.trySend(TransportEvent.Connected(me))
    }

    override suspend fun send(data: ByteArray, to: PeerID?) {
        val targets: List<LoopbackTransport> = synchronized(lock) {
            when {
                quiet || closed -> emptyList()
                to != null -> listOfNotNull(links[to])
                else -> links.values.toList()
            }
        }
        for (target in targets) target.deliver(data, me)
    }

    private fun deliver(data: ByteArray, from: PeerID) {
        val ok = synchronized(lock) { !quiet && !closed }
        if (ok) out.trySend(TransportEvent.Received(data, from))
    }

    private fun unlink(peer: PeerID) {
        val had = synchronized(lock) { links.remove(peer) != null }
        if (had) out.trySend(TransportEvent.Disconnected(peer))
    }

    /**
     * Breaks every link, both ways, as a dropped connection does; unlike [close] it can be
     * connected again.
     */
    fun drop() {
        val others = synchronized(lock) { links.values.toList().also { links.clear() } }
        for (other in others) {
            other.unlink(me)
            out.trySend(TransportEvent.Disconnected(other.me))
        }
    }

    override fun close() {
        val others = synchronized(lock) {
            closed = true
            links.values.toList().also { links.clear() }
        }
        for (other in others) other.unlink(me)
        out.close()
    }
}

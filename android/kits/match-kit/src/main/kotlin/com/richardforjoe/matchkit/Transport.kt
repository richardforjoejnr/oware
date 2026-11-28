package com.richardforjoe.matchkit

import java.util.UUID
import kotlinx.coroutines.channels.ReceiveChannel

/** A phone in a match, as its transport knows it. Not shown to players. */
data class PeerID(val raw: String = UUID.randomUUID().toString().uppercase()) {
    override fun toString(): String = raw
}

sealed interface TransportEvent {
    /**
     * A peer is reachable. Sent again for the same peer when the link to it is new (after a
     * reconnect): messages in between may have been lost, so the room catches up.
     */
    data class Connected(val peer: PeerID) : TransportEvent
    data class Disconnected(val peer: PeerID) : TransportEvent

    /**
     * A peer left for good, as the carrier itself knows (the relay's `left`). The room's own
     * goodbye says the same; either is enough, and it may be lost.
     */
    data class Left(val peer: PeerID) : TransportEvent
    class Received(val data: ByteArray, val from: PeerID) : TransportEvent
}

/**
 * Moves whole messages between phones. Tests and demos use [LoopbackTransport]; online play uses
 * `OnlineTransport`, which talks to the relay ([RelayRequest]). (Nearby play is iOS only.)
 */
interface MatchTransport {
    val me: PeerID

    /**
     * What happens on this transport, in order, for one reader (Swift: an `AsyncStream`). Nothing
     * is dropped while nobody reads; it ends when the transport is closed.
     */
    val events: ReceiveChannel<TransportEvent>

    /** To one peer, or everyone when `to` is null. */
    suspend fun send(data: ByteArray, to: PeerID?)

    fun close()
}

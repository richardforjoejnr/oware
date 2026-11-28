package com.richardforjoe.matchkit

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Every message between phones. `protocolVersion` keeps its name and place in every version:
 * it is how a phone with any version of the app knows it cannot read the rest.
 */
data class Envelope<Body>(
    val protocolVersion: Int,
    /** Per sender, so repeats and stale messages are dropped. */
    val sequence: Int,
    val body: Body,
) {
    fun toJson(body: (Body) -> JsonElement): JsonObject = buildJsonObject {
        put("protocolVersion", protocolVersion)
        put("sequence", sequence)
        put("body", body(this@Envelope.body))
    }

    companion object {
        /** Throws [Unreadable], or whatever `body` throws, when the JSON is not this kind of envelope. */
        fun <Body> fromJson(json: JsonElement, body: (JsonElement) -> Body): Envelope<Body> {
            val o = json.asObject()
            return Envelope(o.int("protocolVersion"), o.int("sequence"), body(o.need("body")))
        }
    }
}

/** Read first, so a message from a newer app is recognised before its body is misread. */
data class EnvelopeHeader(val protocolVersion: Int) {
    companion object {
        fun fromJson(json: JsonElement): EnvelopeHeader = EnvelopeHeader(json.asObject().int("protocolVersion"))

        /** Null when the bytes are not an envelope at all. */
        fun decode(data: ByteArray): EnvelopeHeader? = try {
            fromJson(parseJson(data))
        } catch (_: Unreadable) {
            null
        }
    }
}

/**
 * Drops repeats and messages far older than the newest heard from that sender.
 *
 * A message that arrives a little late is still taken. Through the relay two messages sent
 * close together can swap places (each is handled on its own), and dropping the earlier one lost
 * a player's sowing speed sent just before Ready, or a move sent beside a ping. Order does not
 * matter to a room: the host checks every intent against the rules, and a guest takes a snapshot
 * only if it carries the match further.
 */
class SequenceFilter {
    private class Heard(var newest: Int, val recent: MutableSet<Int>)

    private val heard = mutableMapOf<PeerID, Heard>()

    fun accept(sequence: Int, from: PeerID): Boolean {
        val mine = heard[from]
        if (mine == null) {
            heard[from] = Heard(sequence, mutableSetOf(sequence))
            return true
        }
        if (sequence <= mine.newest - WINDOW || sequence in mine.recent) return false
        mine.recent.add(sequence)
        if (sequence > mine.newest) {
            mine.newest = sequence
            mine.recent.retainAll { it > sequence - WINDOW }
        }
        return true
    }

    fun forget(peer: PeerID) {
        heard.remove(peer)
    }

    companion object {
        /** How far behind the newest a late message may be. */
        const val WINDOW = 64
    }
}

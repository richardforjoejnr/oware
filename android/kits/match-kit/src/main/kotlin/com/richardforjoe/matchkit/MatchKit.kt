package com.richardforjoe.matchkit

/** The twin of the Swift `MatchKit` namespace (ios/packages/MatchKit/Sources/MatchKit/Envelope.swift). */
object MatchKit {
    /**
     * The room protocol. Bump when messages change; a phone refuses every other version and the
     * players are told who should update. Version 2 (November 2026) gave the messages a plain
     * JSON form that other languages can write (`shared/vectors/room-v2`).
     */
    const val PROTOCOL_VERSION = 2

    /**
     * The largest room message, in bytes: Game Center's turn-based limit, so whatever fits nearby
     * fits online too. In Swift this is `Framer.maxMessageBytes`; the framer itself is for nearby
     * play and is not ported.
     */
    const val MAX_MESSAGE_BYTES = 64 * 1024
}

/** The room protocol version this kit speaks (shared/vectors/room-v2). */
const val ROOM_PROTOCOL_VERSION = MatchKit.PROTOCOL_VERSION

/** A message over the limit is not sent. The twin of Swift's `Framer.Failure.tooLarge`. */
class MessageTooLarge(val bytes: Int) : Exception("a message of $bytes bytes is too large to send")

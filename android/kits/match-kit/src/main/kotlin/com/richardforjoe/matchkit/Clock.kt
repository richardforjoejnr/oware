package com.richardforjoe.matchkit

/** Seconds, for heartbeats. Injected so tests and the demo can move time on by hand. */
interface RoomClock {
    val now: Double
}

/** Seconds since this clock was made. */
class SystemClock : RoomClock {
    private val start = System.nanoTime()

    override val now: Double get() = (System.nanoTime() - start) / 1e9
}

/** A clock that moves only when told to. */
class ManualClock(now: Double = 0.0) : RoomClock {
    private var seconds = now

    override val now: Double get() = synchronized(this) { seconds }

    fun advance(by: Double) {
        synchronized(this) { seconds += by }
    }
}

package com.richardforjoe.matchkit.online

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/**
 * The real connection: a WebSocket to the relay over OkHttp. The twin of
 * `URLSessionRelaySocket.swift`.
 *
 * OkHttp, because the JDK's own `java.net.http.WebSocket` is not part of Android. This file is
 * the only one in the kit that touches OkHttp: everything else talks to [RelaySocket].
 *
 * The connection is made in the background, as in Swift: what is sent before it is up waits in
 * OkHttp's queue, and a connection that cannot be made ends [incoming] (the transport then dials
 * again).
 *
 * @param client keeps the connection alive: use one made with [client], or your own with a
 *   `pingInterval`, so a dead link is found within seconds.
 */
class OkHttpRelaySocket(url: String, client: OkHttpClient = shared) : RelaySocket {
    private val out = Channel<String>(Channel.UNLIMITED)
    override val incoming: ReceiveChannel<String> get() = out

    private val closed = AtomicBoolean(false)

    private val socket: WebSocket = client.newWebSocket(
        Request.Builder().url(url).build(),
        object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                out.trySend(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                out.trySend(bytes.utf8())
            }

            // The relay's end is closing: nothing more will arrive. Say so back, and it is over.
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                finish()
                webSocket.close(code, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                finish()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                finish()
            }
        },
    )

    override suspend fun send(text: String) {
        if (closed.get() || !socket.send(text)) throw IOException("the connection to the relay is closed")
    }

    override fun close() {
        if (!finish()) return
        // Going away. If the close cannot be said (the link is dead), drop the connection.
        if (!socket.close(GOING_AWAY, null)) socket.cancel()
    }

    /** Ends [incoming], once. True the first time. */
    private fun finish(): Boolean {
        if (!closed.compareAndSet(false, true)) return false
        out.close()
        return true
    }

    companion object {
        private const val GOING_AWAY = 1001

        /**
         * A client for the relay.
         *
         * @param pingEvery a WebSocket ping this often (seconds) finds a dead link within seconds.
         *   The relay's gateway answers these itself and does not charge for them.
         */
        fun client(pingEvery: Double = 15.0): OkHttpClient = OkHttpClient.Builder()
            .pingInterval((pingEvery * 1_000).toLong(), TimeUnit.MILLISECONDS)
            .build()

        /** One client for every connection the app makes, made when first needed. */
        val shared: OkHttpClient by lazy { client() }

        /** Connections to the relay at `url` (`wss://…`), for `OnlineTransport(dial = …)`. */
        fun dial(url: String, client: OkHttpClient = shared): Dial = { OkHttpRelaySocket(url, client) }
    }
}

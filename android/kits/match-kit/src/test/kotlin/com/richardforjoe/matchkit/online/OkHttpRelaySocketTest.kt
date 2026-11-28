package com.richardforjoe.matchkit.online

import com.richardforjoe.matchkit.rooms
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * The real socket, against a WebSocket server on this machine (no relay, no internet). Swift has
 * no twin of this: `URLSessionRelaySocket` is tried only through `LiveRelayTests`.
 */
class OkHttpRelaySocketTest {
    private class Server(val said: MutableList<String> = CopyOnWriteArrayList(), val closes: MutableList<Int> = CopyOnWriteArrayList()) :
        WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send("""{"type":"pong"}""")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            said.add(text)
            if (text == "bye") webSocket.close(1000, null) else webSocket.send("heard $text")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            closes.add(code)
            webSocket.close(code, null)
        }
    }

    private fun MockWebServer.wsUrl() = url("/").toString().replaceFirst("http", "ws")

    @Test
    fun `messages go both ways in order and the stream ends when the relay closes`() = rooms {
        MockWebServer().use { server ->
            val relay = Server()
            server.enqueue(MockResponse.Builder().webSocketUpgrade(relay).build())
            server.start()
            val socket = OkHttpRelaySocket.dial(server.wsUrl())()
            // Sent at once, before the connection is up, as the transport sends its first request.
            socket.send("one")
            socket.send("two")
            socket.send("bye")
            val heard = withTimeout(10_000) { buildList { for (text in socket.incoming) add(text) } }
            assertEquals(listOf("""{"type":"pong"}""", "heard one", "heard two"), heard)
            assertEquals(listOf("one", "two", "bye"), relay.said.toList())
            assertFailsWith<java.io.IOException> { socket.send("too late") }
        }
    }

    @Test
    fun `closing says going away and ends the stream`() = rooms {
        MockWebServer().use { server ->
            val relay = Server()
            server.enqueue(MockResponse.Builder().webSocketUpgrade(relay).build())
            server.start()
            val socket = OkHttpRelaySocket.dial(server.wsUrl())()
            assertEquals("""{"type":"pong"}""", withTimeout(10_000) { socket.incoming.receive() })
            socket.close()
            assertTrue(withTimeout(10_000) { socket.incoming.receiveCatching() }.isClosed)
            withTimeout(10_000) { eventually("the relay hears the close") { relay.closes.isNotEmpty() } }
            assertEquals(listOf(1001), relay.closes.toList())
            socket.close()   // twice is fine
        }
    }

    @Test
    fun `a relay that cannot be reached ends the stream`() = rooms {
        val server = MockWebServer()
        server.start()
        val url = server.wsUrl()
        server.close()   // nothing listens there now
        val socket = OkHttpRelaySocket.dial(url)()
        assertTrue(withTimeout(10_000) { socket.incoming.receiveCatching() }.isClosed)
        assertFailsWith<java.io.IOException> { socket.send("anyone?") }
    }
}

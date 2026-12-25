package io.github.bertuz.buntestrunner.inspector

import com.intellij.util.net.NetUtils
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

private const val RETRY_DELAY_IN_MILLIS = 30L

// Bun sends each response to all the clients, so these IDs must be different from the IDs of a debugger.
private const val FIRST_REQUEST_ID = 1_000_000_000

private val subscriptions = listOf("Inspector.enable", "TestReporter.enable", "LifecycleReporter.enable")

/** `--inspect-wait` stops Bun until a client sends this message. */
private const val START_TESTS = "Inspector.initialized"

/**
 * Connects to the inspector of a Bun process and receives its messages.
 *
 * With [isDebuggerExpected], this client does not start the tests, because the debugger must first set its breakpoints.
 */
class BunInspectorClient(private val isDebuggerExpected: Boolean) {
    // The random path prevents access from other programs, such as web pages in a browser.
    val url = "ws://127.0.0.1:${NetUtils.findAvailableSocketPort()}/${UUID.randomUUID()}"

    private val httpClient = HttpClient.newBuilder().proxy(DirectConnection).build()
    private val disconnected = CompletableFuture<Unit>()

    /** Fails if Bun exits before the connection. */
    val connected = CompletableFuture<Unit>()

    @Volatile
    private var isStopped = false

    /** Bun opens the port some time after its process starts, so this method tries again until it connects. */
    fun connect(onMessage: (String) -> Unit) {
        if (isStopped) return
        httpClient.newWebSocketBuilder().buildAsync(URI(url), Listener(onMessage)).whenComplete { _, error ->
            if (error == null) return@whenComplete
            CompletableFuture.delayedExecutor(RETRY_DELAY_IN_MILLIS, TimeUnit.MILLISECONDS)
                .execute { connect(onMessage) }
        }
    }

    /** Call this after the process exits, to receive the messages that are still in the socket. */
    fun drainAndStop(timeoutInMillis: Long) {
        isStopped = true
        val wasNeverConnected = connected.completeExceptionally(IOException("Bun exited before the connection"))
        try {
            if (!wasNeverConnected) disconnected.get(timeoutInMillis, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            // The JUnit report supplies the missing results.
        } finally {
            httpClient.shutdownNow()
        }
    }

    private inner class Listener(private val onMessage: (String) -> Unit) : WebSocket.Listener {
        private val partialMessage = StringBuilder()

        override fun onOpen(webSocket: WebSocket) {
            val methods = if (isDebuggerExpected) subscriptions else subscriptions + START_TESTS
            methods.foldIndexed(CompletableFuture.completedFuture(webSocket)) { index, previous, method ->
                previous.thenCompose {
                    it.sendText("""{"id":${FIRST_REQUEST_ID + index},"method":"$method"}""", true)
                }
            }.thenRun { connected.complete(Unit) }
            webSocket.request(1)
        }

        override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            partialMessage.append(data)
            if (last) {
                val message = partialMessage.toString()
                partialMessage.clear()
                onMessage(message)
            }
            webSocket.request(1)
            return null
        }

        override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
            disconnected.complete(Unit)
            return null
        }

        override fun onError(webSocket: WebSocket, error: Throwable) {
            disconnected.complete(Unit)
        }
    }

    private object DirectConnection : ProxySelector() {
        override fun select(uri: URI): List<Proxy> = listOf(Proxy.NO_PROXY)

        override fun connectFailed(uri: URI, address: SocketAddress, error: IOException) = Unit
    }
}

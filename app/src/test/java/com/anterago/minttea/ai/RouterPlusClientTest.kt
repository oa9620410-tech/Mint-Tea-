package com.anterago.minttea.ai

import android.app.Application
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RouterPlusClientTest {
    private data class RecordedRequest(val path: String, val authorization: String?, val body: String)

    private lateinit var server: HttpServer
    private val requests = Collections.synchronizedList(mutableListOf<RecordedRequest>())
    private var responder: (HttpExchange) -> Unit = {}

    @Before fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.bufferedReader().use { it.readText() }
            requests += RecordedRequest(
                exchange.requestURI.path,
                exchange.requestHeaders.getFirst("Authorization"),
                body,
            )
            responder(exchange)
        }
        server.start()
    }

    @After fun tearDown() {
        server.stop(0)
    }

    private fun baseUrl() = "http://127.0.0.1:${server.address.port}/v1"

    private fun respond(
        exchange: HttpExchange,
        status: Int,
        body: String,
        headers: Map<String, String> = emptyMap(),
    ) {
        headers.forEach { (k, v) -> exchange.responseHeaders.add(k, v) }
        exchange.responseHeaders.add("Content-Type", "application/json")
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    @Test fun chatSendsMaxTokensAndReadsReply() = runBlocking {
        responder = { ex ->
            respond(
                ex,
                200,
                """{"choices":[{"message":{"role":"assistant","content":"OK"}}],"usage":{"cost":0.00012}}""",
                mapOf("x-request-id" to "req_1", "x-tm-provider" to "openai"),
            )
        }
        val client = RouterPlusClient(apiKey = "test-key", baseUrl = baseUrl())
        val reply = client.chat("Reply with OK", maxTokens = 16)

        assertEquals("OK", reply.text)
        assertEquals(0.00012, reply.costUsd!!, 0.0)
        assertEquals("req_1", reply.requestId)
        assertEquals("openai", reply.provider)

        assertEquals(1, requests.size)
        val req = requests.single()
        assertEquals("/v1/chat/completions", req.path)
        assertEquals("Bearer test-key", req.authorization)
        val body = JSONObject(req.body)
        assertEquals("gpt-4o-mini", body.getString("model"))
        assertEquals(16, body.getInt("max_tokens"))
        assertEquals("Reply with OK", body.getJSONArray("messages").getJSONObject(0).getString("content"))
    }

    @Test fun insufficientQuotaStopsAndAsksForCredit() = runBlocking {
        responder = { ex ->
            respond(
                ex,
                429,
                """{"error":{"message":"Insufficient quota","metadata":{"error_type":"insufficient_quota"}}}""",
            )
        }
        val sleeps = mutableListOf<Long>()
        val client = RouterPlusClient(apiKey = "test-key", baseUrl = baseUrl(), sleep = { sleeps += it })
        try {
            client.chat("hello")
            fail("expected RouterPlusException")
        } catch (e: RouterPlusException) {
            assertEquals("insufficient_quota", e.errorType)
            assertTrue(e.message!!.contains(RouterPlusClient.ADD_CREDIT_URL))
        }
        assertEquals(1, requests.size)
        assertTrue(sleeps.isEmpty())
    }

    @Test fun rateLimitRetriesOnce() = runBlocking {
        var calls = 0
        responder = { ex ->
            calls++
            if (calls == 1) {
                respond(
                    ex,
                    429,
                    """{"error":{"message":"slow down","metadata":{"error_type":"rate_limit"}}}""",
                    mapOf("retry-after" to "0"),
                )
            } else {
                respond(ex, 200, """{"choices":[{"message":{"content":"OK"}}],"usage":{"cost":0.00001}}""")
            }
        }
        val sleeps = mutableListOf<Long>()
        val client = RouterPlusClient(apiKey = "test-key", baseUrl = baseUrl(), sleep = { sleeps += it })
        val reply = client.chat("hello")
        assertEquals("OK", reply.text)
        assertEquals(2, requests.size)
        assertEquals(listOf(0L), sleeps)
    }

    @Test fun blankKeyFailsBeforeAnyRequest() = runBlocking {
        val client = RouterPlusClient(apiKey = "", baseUrl = baseUrl())
        try {
            client.chat("hello")
            fail("expected RouterPlusException")
        } catch (e: RouterPlusException) {
            assertEquals("missing_api_key", e.errorType)
        }
        assertTrue(requests.isEmpty())
    }
}

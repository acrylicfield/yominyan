package io.github.kraxen72.yominyan.audio

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
class HttpRequestTest {

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply { start() }
    private val address = "http://127.0.0.1:${server.address.port}"

    @After
    fun stopServer() = server.stop(0)

    private fun decode(answer: HttpAnswer?) = Base64.getDecoder().decode(answer!!.body)

    @Test
    fun `posts a form and returns the bytes with their type`() = runBlocking {
        var received = ""
        var userAgent = ""
        server.createContext("/dictionary") { exchange ->
            received = "${exchange.requestMethod} ${exchange.requestHeaders.getFirst("Content-Type")} ${exchange.requestBody.reader().readText()}"
            userAgent = exchange.requestHeaders.getFirst("User-Agent")
            exchange.responseHeaders.add("Content-Type", "audio/mpeg")
            exchange.sendResponseHeaders(200, 3)
            exchange.responseBody.use { it.write(byteArrayOf(0, -1, 7)) }
        }

        val answer = HttpRequest("$address/dictionary", "POST", "application/x-www-form-urlencoded", "search_query=%E4%BD%A0%E5%A5%BD").send()

        assertEquals("POST application/x-www-form-urlencoded search_query=%E4%BD%A0%E5%A5%BD", received)
        assertTrue(userAgent, userAgent.startsWith("Yominyan/"))
        assertEquals("audio/mpeg", answer?.contentType)
        assertEquals(listOf<Byte>(0, -1, 7), decode(answer).toList())
    }

    @Test
    fun `returns the address after a redirect, and errors with their status`() = runBlocking {
        server.createContext("/old") { exchange ->
            exchange.responseHeaders.add("Location", "/new")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/new") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }

        val answer = HttpRequest("$address/old", "GET").send()

        assertEquals("$address/new" to 404, answer?.run { url to status })
        assertEquals(0, decode(answer).size)
    }

    @Test
    fun `returns nothing without a connection or for an address that is not on the web`() = runBlocking {
        server.stop(0)

        assertNull(HttpRequest("$address/", "GET").send())
        assertNull(HttpRequest("file:///etc/hosts", "GET").send())
        assertNull(HttpRequest("intent://scan", "GET").send())
    }
}

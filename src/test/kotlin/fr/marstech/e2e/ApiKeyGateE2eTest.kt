package fr.marstech.e2e

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Creating links and pastes needs an API key, from the header or the `/api-key` cookie (MLS-292). */
internal class ApiKeyGateE2eTest : E2eTest() {

    private val html = mapOf("Accept" to "text/html")

    @Test
    fun shouldRefuseAnonymousCreation() {
        assertEquals(401, postJson("/api/url-shortener", """{"url":"https://example.com/anon"}""").statusCode())
        assertEquals(401, get("/api/url-shortener/shorten?url=${enc("https://example.com/anon")}").statusCode())
        // Spring binds 1, yes and on as true, and reads shorten[] as shorten: each must hit the gate
        for (shorten in listOf("shorten=true", "shorten=1", "shorten=yes", "shorten=on", "shorten=%20true", "shorten%5B%5D=true")) {
            assertEquals(401, get("/api/spray?$shorten&inputLinkList=${enc("https://example.com/anon")}").statusCode(), shorten)
        }
        assertEquals(401, postJson("/api/dashboard", """{"name":"anon","items":[]}""").statusCode())
        assertEquals(401, postJson("/api/paste", """{"content":"anon"}""").statusCode())
        assertEquals(401, postJson("/api/paste", """{"content":"anon"}""", mapOf("X-Api-Key" to "nope.nope")).statusCode())

        val form = postForm("/shortener", listOf("input-link" to "https://example.com/anon"), html)
        assertEquals(401, form.statusCode())
        assertTrue(form.body().contains("/api-key"), form.body())
        assertEquals(401, postForm("/paste", listOf("inputPasteBinTextArea" to "anon"), html).statusCode())
        assertEquals(401, postForm("/spray/shorten", listOf("inputLinkList" to "https://example.com/anon"), html).statusCode())
    }

    @Test
    fun shouldKeepReadsAndPlainSpraysOpen() {
        assertEquals(200, get("/api/spray?inputLinkList=${enc("https://example.com/plain")}").statusCode())
        assertEquals(200, get("/api/spray?shorten=false&inputLinkList=${enc("https://example.com/plain")}").statusCode())
        assertEquals(200, get("/shortener", html).statusCode())
        assertEquals(200, get("/api-key", html).statusCode())
    }

    @Test
    fun shouldCreateFromFormsWithTheKeyCookie() {
        val refused = postForm("/api-key", listOf("apiKey" to "nope.nope"), html)
        assertEquals(401, refused.statusCode())
        assertTrue(refused.body().contains("/api-key"), refused.body())

        val saved = postForm("/api-key", listOf("apiKey" to writer.values.single()), html)
        assertEquals(200, saved.statusCode(), saved.body())
        val setCookie = saved.header("Set-Cookie")!!
        assertTrue(setCookie.startsWith("sol4_api_key=") && "HttpOnly" in setCookie && "SameSite=Strict" in setCookie, setCookie)
        val cookie = mapOf("Cookie" to setCookie.substringBefore(';'))

        val shortened = postForm("/shortener", listOf("input-link" to "https://example.com/cookie"), html + cookie)
        assertEquals(200, shortened.statusCode(), shortened.body())

        val cleared = postForm("/api-key/clear", emptyList(), html + cookie)
        assertTrue(cleared.header("Set-Cookie")!!.contains("Max-Age=0"), cleared.header("Set-Cookie"))
    }
}

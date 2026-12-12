package fr.marstech.e2e

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class ShortenerE2eTest : E2eTest() {

    private fun createShortLink(target: String): String {
        val created = postJson("/api/url-shortener", """{"url":"$target"}""", writer)
        assertEquals(201, created.statusCode(), created.body())
        return created.header("Location")!!.substringAfterLast('/')
    }

    @Test
    fun shouldCreateRedirectAndCountClicks() {
        val uid = createShortLink("https://example.com/e2e")

        val redirect = get("/$uid", mapOf("User-Agent" to "Mozilla/5.0 (Macintosh) Firefox/140.0"))
        assertEquals(302, redirect.statusCode())
        assertEquals("https://example.com/e2e", redirect.header("Location"))

        val stats = get("/api/url-shortener/$uid/stats").json()
        assertEquals(1, stats["clickCount"].asInt())
        assertEquals(0, stats["botClickCount"].asInt())
    }

    @Test
    fun shouldTakeALinkDownThroughTheAdminPage() {
        // Given a working short link (MLS-17)
        val uid = createShortLink("https://example.com/takedown")
        val admin = Admin()
        val browser = mapOf("User-Agent" to "Mozilla/5.0 (Macintosh) Firefox/140.0")
        assertEquals(302, get("/$uid", browser).statusCode())

        // When the admin looks it up by its short URL and disables it
        val page = Jsoup.parse(admin.get("/admin/links?id=${enc("http://localhost/$uid")}").body())
        val toggle = page.selectFirst("form[action$=/toggle]")!!.attr("action")
        assertEquals(302, admin.post(toggle, listOf("isEnabled" to "false")).statusCode())

        // Then it and its stats answer 404 like an unknown link, without counting the click, until re-enabled
        assertEquals(404, get("/$uid", browser).statusCode())
        assertEquals(404, get("/api/url-shortener/$uid/stats").statusCode())
        // A repeated submission (already disabled) still succeeds: the update modifies nothing but the link exists
        assertEquals(302, admin.post(toggle, listOf("isEnabled" to "false")).statusCode())
        assertEquals(302, admin.post(toggle, listOf("isEnabled" to "true")).statusCode())
        assertEquals(302, get("/$uid", browser).statusCode())
        assertEquals(2, get("/api/url-shortener/$uid/stats").json()["clickCount"].asInt())
    }

    @Test
    fun shouldAnswer303BehindTheProxy() {
        // Behind DO's proxy (X-Forwarded-*), Boot 4.2's relative redirects answer 303 See Other (MLS-282)
        val uid = createShortLink("https://example.com/proxied")

        val redirect = get("/$uid", mapOf("X-Forwarded-Proto" to "https", "X-Forwarded-Host" to "sol4.space"))
        assertEquals(303, redirect.statusCode())
        assertEquals("https://example.com/proxied", redirect.header("Location"))
    }

    @Test
    fun shouldCountHeadAsBotClick() {
        val uid = createShortLink("https://example.com/head")

        assertEquals(302, send("HEAD", "/$uid").statusCode())

        val stats = get("/api/url-shortener/$uid/stats").json()
        assertEquals(0, stats["clickCount"].asInt())
        assertEquals(1, stats["botClickCount"].asInt())
    }

    /** Behind the App Platform proxy: short URLs must carry the public scheme and host (framework strategy). */
    @Test
    fun shouldBuildShortUrlFromForwardedHeaders() {
        val response = get(
            "/api/url-shortener/shorten?url=${enc("https://example.com/forwarded")}",
            writer + mapOf("X-Forwarded-Proto" to "https", "X-Forwarded-Host" to "sol4.space"),
        )
        assertEquals(200, response.statusCode(), response.body())
        assertTrue(response.body().trim().startsWith("https://sol4.space/"), response.body())
    }

    @Test
    fun shouldShortenThroughGet() {
        val response = get("/api/url-shortener/shorten?url=${enc("https://example.com/get")}", writer)
        assertEquals(200, response.statusCode(), response.body())
        assertEquals("https://example.com/get", redirectOf(response.body()))
    }

    @Test
    fun shouldRejectInvalidUrl() {
        assertEquals(400, postJson("/api/url-shortener", """{"url":"not a url"}""", writer).statusCode())
        assertEquals(400, get("/api/url-shortener/shorten?url=${enc("ftp//nope")}", writer).statusCode())
    }

    @Test
    fun shouldAnswer404ForUnknownCode() {
        assertEquals(404, get("/api/url-shortener/zzzzzzzz/stats").statusCode())
        assertEquals(404, get("/zzzzzzzz").statusCode())
    }
}

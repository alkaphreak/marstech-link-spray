package fr.marstech.e2e

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

internal class DevToolsE2eTest : E2eTest() {

    @Test
    fun shouldServeVersionAndUuid() {
        assertEquals(200, get("/api/version").statusCode())
        UUID.fromString(get("/api/uuid").body().trim())
    }

    @Test
    fun shouldDrawRandomNumberInRange() {
        val value = get("/api/random?min=5&max=6").json()["value"].asInt()
        assertTrue(value in 5..6)
        assertEquals(400, get("/api/random").statusCode())
        assertEquals(400, get("/api/random?min=9&max=1").statusCode())
        assertEquals(400, get("/api/random?max=abc").statusCode())
    }

    @Test
    fun shouldComputeSleepCycles() {
        val response = get("/api/sleep?wakeAt=07:00")
        assertEquals(200, response.statusCode(), response.body())
        assertTrue(response.json()["options"].size() > 0)
        assertEquals(400, get("/api/sleep").statusCode())
        assertEquals(400, get("/api/sleep?wakeAt=07:00&sleepAt=23:00").statusCode())
        assertEquals(400, get("/api/sleep?wakeAt=7h").statusCode())
    }

    @Test
    fun shouldRenderQrCodes() {
        val png = sendBytes("GET", "/api/qr?text=${enc("https://sol4.space")}&size=128")
        assertEquals(200, png.statusCode())
        assertEquals("image/png", png.headers().firstValue("Content-Type").orElse(null))

        val svg = get("/api/qr?text=hello&format=svg")
        assertTrue(svg.body().contains("<svg"))

        val zip = sendBytes("POST", "/api/qr/bulk?text=${enc("one\ntwo")}")
        assertEquals(200, zip.statusCode())
        assertEquals("application/zip", zip.headers().firstValue("Content-Type").orElse(null))

        assertEquals(400, get("/api/qr?text=hello&size=10").statusCode())
        assertEquals(400, get("/api/qr?text=hello&fg=red").statusCode())
        assertEquals(400, send("POST", "/api/qr/bulk?text=").statusCode())
    }

    @Test
    fun shouldHashText() {
        val hashApi = "/api/hash"
        val abc = postForm(hashApi, listOf("text" to "abc"))
        assertEquals(200, abc.statusCode(), abc.body())
        assertEquals("900150983cd24fb0d6963f7d28e17f72", abc.json()["md5"].asString())
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", abc.json()["sha256"].asString()
        )
        // UTF-8 bytes: sha256 of "\u00e9t\u00e9"
        val utf8 = postForm(hashApi, listOf("text" to "\u00e9t\u00e9"))
        assertEquals("bd010c64132bf5cae8aea89f6762515727dcf68a5dd1de813c87f50a16c4513c", utf8.json()["sha256"].asString())
        assertEquals(400, postForm(hashApi, emptyList()).statusCode())
        assertEquals(400, postForm(hashApi, listOf("text" to "a".repeat(100_001))).statusCode())

        // The page hashes a textarea CRLF as LF, like sha256sum on a Unix file
        val page = postForm("/hash", listOf("text" to "a\r\nb", "expected" to "8cdeb44417f3c26826595d5820cf5700"))
        assertEquals(200, page.statusCode())
        assertTrue(page.body().contains("id=\"hash-match\""), page.body())
        val tooLong = postForm("/hash", listOf("text" to "a".repeat(100_001)))
        assertEquals(200, tooLong.statusCode())
        assertTrue(tooLong.body().contains("id=\"hash-error\""))
    }

    @Test
    fun shouldLookUpIpInTestDatabase() {
        val response = get("/api/ip?ip=8.8.8.8")
        assertEquals(200, response.statusCode(), response.body())
        assertEquals("8.8.8.8", response.json()["ip"].asString())
        assertEquals(400, get("/api/ip?ip=999.1.1.1").statusCode())
    }

    /** Needs outbound DNS to public resolvers. */
    @Test
    fun shouldResolveDns() {
        val response = get("/api/dns?name=example.com&type=A")
        assertEquals(200, response.statusCode(), response.body())
        assertEquals("example.com", response.json()["name"].asString().trimEnd('.'))
        assertTrue(response.json()["records"].size() > 0, response.body())
        assertEquals(400, get("/api/dns?name=example.com&type=BOGUS").statusCode())
        val reverse = get("/api/dns/reverse?ip=1.1.1.1")
        assertEquals(200, reverse.statusCode())
        assertTrue(reverse.json()["records"].size() > 0, reverse.body())
        assertEquals(400, get("/api/dns/reverse?ip=nope").statusCode())

        val propagation = get("/api/dns/propagation?name=example.com&type=A")
        assertEquals(200, propagation.statusCode(), propagation.body())
        assertEquals(4, propagation.json()["results"].size())
        assertTrue(propagation.json()["complete"].asBoolean(), propagation.body())
        for (i in 0 until 4) assertTrue(propagation.json()["results"][i]["records"].size() > 0, propagation.body())
        assertEquals(400, get("/api/dns/propagation?name=example.com&type=BOGUS").statusCode())
    }

    /** htmx fragments of the pages (MLS-289); the DNS success case needs outbound DNS, as shouldResolveDns. */
    @Test
    fun shouldServeHtmxFragments() {
        val dns = get("/dns/results?name=example.com&type=A&mode=lookup")
        assertEquals(200, dns.statusCode(), dns.body())
        assertTrue("<html" !in dns.body() && "dnsResultsTable" in dns.body(), dns.body())
        assertEquals(400, get("/dns/results?name=example.com&type=BOGUS").statusCode())

        val ip = get("/ip/results?ip=8.8.8.8")
        assertEquals(200, ip.statusCode(), ip.body())
        assertTrue("8.8.8.8 (IPv4)" in ip.body(), ip.body())
        assertEquals(400, get("/ip/results?ip=999.1.1.1").statusCode())

        val sleep = get("/sleep/results?sleepMode=wakeAt&time=07:00")
        assertEquals(200, sleep.statusCode(), sleep.body())
        assertEquals("/sleep?wakeAt=07:00", sleep.headers().firstValue("HX-Replace-Url").orElse(null))
        assertEquals(400, get("/sleep/results?sleepMode=wakeAt&time=7h").statusCode())

        val random = get("/random/results?min=5&max=5")
        assertEquals(200, random.statusCode(), random.body())
        assertTrue("value=\"5\"" in random.body(), random.body())
        val refused = get("/random/results?min=9&max=1")
        assertEquals(400, refused.statusCode())
        assertEquals("#randomAlert", refused.headers().firstValue("HX-Retarget").orElse(null))

        assertEquals("no-store", get("/ip").headers().firstValue("Cache-Control").orElse(null))
    }

    /** The htmx script the pages load must resolve, or every htmx form silently stops working (MLS-289). */
    @Test
    fun shouldServeTheHtmxScriptThePagesReference() {
        val src = Regex("src=\"(/webjars/htmx\\.org/[^\"]+)\"").find(get("/dns").body())?.groupValues?.get(1)
        assertTrue(src != null, "no htmx script tag on /dns")
        assertEquals(200, get(src!!).statusCode(), src)
    }

    @Test
    fun shouldBuildSprays() {
        val plain = get("/api/spray?inputLinkList=${enc("https://a.example")}&inputLinkList=${enc("https://b.example")}")
        assertEquals(200, plain.statusCode(), plain.body())
        val sprayPage = get(pathOf(plain.body()))
        assertEquals(200, sprayPage.statusCode(), plain.body())
        assertTrue(sprayPage.body().contains("https://a.example") && sprayPage.body().contains("https://b.example"))

        val shortened = get("/api/spray?shorten=true&inputLinkList=${enc("https://c.example")}", writer)
        assertEquals(200, shortened.statusCode(), shortened.body())
        // The spray link is shortened, and so is each URL in it
        val sprayTarget = redirectOf(shortened.body())
        assertTrue(sprayTarget.contains("/spray/open?spray="), sprayTarget)
        assertEquals("https://c.example", redirectOf(sprayTarget.substringAfter("spray=").let(::decode)))

        assertEquals(400, get("/api/spray?inputLinkList=${enc("not a url")}").statusCode())
        val tooMany = (1..101).joinToString("&") { "inputLinkList=${enc("https://x$it.example")}" }
        assertEquals(400, get("/api/spray?shorten=true&$tooMany", writer).statusCode())
    }

    @Test
    fun shouldReportHealth() {
        assertEquals(200, get("/actuator/health").statusCode())
    }
}

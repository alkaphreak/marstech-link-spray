package fr.marstech.e2e

import org.bson.Document
import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Date
import java.util.UUID

/** Content recorded with the API key that created it, and taken down with it (MLS-295). */
internal class ApiKeyContentE2eTest : E2eTest() {

    private val admin by lazy { Admin() }

    /** A key, the headers that use it and its admin paths. */
    private inner class Key {
        private val namespace = "content-${UUID.randomUUID()}"
        val headers = mapOf("X-Api-Key" to admin.createApiKey(namespace))
        val cookie = mapOf("Cookie" to "sol4_api_key=${headers.values.single()}")
        private val row = Jsoup.parse(admin.get("/admin/api-keys").body())
            .select("tr").first { tr -> tr.select("td").any { it.text() == namespace } }
        private val toggle = row.selectFirst("form[action$=/toggle]")!!.attr("action")
        val content: String = row.selectFirst("a[href$=/content]")!!.attr("href")

        fun setEnabled(isEnabled: Boolean) =
            assertEquals(302, admin.post(toggle, listOf("isEnabled" to "$isEnabled")).statusCode())

        fun page(query: String = "") = Jsoup.parse(admin.get(content + query).also { assertEquals(200, it.statusCode()) }.body())

        fun disableContent(vararg fields: Pair<String, String>) = admin.post("$content/disable", fields.toList())
        fun restoreContent() = admin.post("$content/restore", emptyList())
    }

    private fun shortLink(headers: Map<String, String>): String =
        postJson("/api/url-shortener", """{"url":"https://example.com/key"}""", headers).header("Location")!!.substringAfterLast('/')

    private fun paste(headers: Map<String, String>): String =
        postJson("/api/paste", """{"title":"key paste","content":"secret body"}""", headers).json()["id"].asString()

    private fun linkPage(id: String) = Jsoup.parse(admin.get("/admin/links?id=$id").body())
    private fun linkStatus(id: String) = get("/$id").statusCode()
    private fun pasteStatuses(id: String) =
        listOf("/api/paste/$id", "/api/paste/$id/raw", "/paste/$id", "/paste/$id/raw").map { get(it).statusCode() }.toSet()

    @Test
    fun shouldListEveryWayAKeyCreatesContent() {
        // Given: one item per creating route, with the key in the header or in the browser cookie
        val key = Key()
        shortLink(key.headers)
        assertEquals(200, get("/api/url-shortener/shorten?url=${enc("https://example.com/get")}", key.headers).statusCode())
        assertEquals(200, postForm("/shortener", listOf("input-link" to "https://example.com/form"), key.cookie).statusCode())
        assertEquals(200, get("/api/spray?inputLinkList=${enc("https://example.com/s1")}", key.headers).statusCode())
        assertEquals(200, postForm("/spray", listOf("inputLinkList" to "https://example.com/s2"), key.cookie).statusCode())
        assertEquals(200, postForm("/spray/shorten", listOf("inputLinkList" to "https://example.com/s3"), key.cookie).statusCode())
        assertEquals(200, send("HEAD", "/api/url-shortener/shorten?url=${enc("https://example.com/head")}", headers = key.headers).statusCode())
        paste(key.headers)
        assertEquals(302, postForm("/paste", listOf("inputPasteBinTextArea" to "form body"), key.cookie).statusCode())
        shortLink(Key().headers) // another key's link

        // When
        val page = key.page()

        // Then: a spray stores one link per URL and the spray link itself
        assertEquals(listOf("2 pastes, 2 enabled", "10 short links, 10 enabled"), page.select("h5").map { it.text() })
        listOf("get", "form", "s1", "s2", "s3", "head", "key").forEach { assertTrue(page.text().contains("https://example.com/$it"), it) }
        assertTrue(page.text().contains("key paste"))
        assertFalse(page.text().contains("secret body"))
        assertTrue(page.getElementById("not-covered")!!.text().contains("Dashboards and images"))
    }

    @Test
    fun shouldDisableAndRestoreTheContentOfADisabledKey() {
        // Given: a link taken down on its own before the leak, and another key's content
        val key = Key()
        val other = Key()
        val link = shortLink(key.headers)
        val takenDown = shortLink(key.headers)
        val pasteId = paste(key.headers)
        val otherLink = shortLink(other.headers)
        val otherPaste = paste(other.headers)
        val older = "old-${UUID.randomUUID()}" // stored before keys were recorded
        val target = Document("targetUrl", "https://example.com/old")
        mongo.insert(Document("_id", older).append("target", target).append("creationDate", Date()), "mt-link-spray-items")
        assertEquals(302, admin.post("/admin/links/$takenDown/toggle", listOf("isEnabled" to "false")).statusCode())

        // When / Then: refused while the key can still create content
        assertNotNull(key.page().getElementById("key-enabled"))
        assertNull(key.page().getElementById("disable-content"))
        assertEquals(409, key.disableContent().statusCode())
        assertEquals(302, linkStatus(link))

        // When / Then: disabled with the key
        key.setEnabled(false)
        assertEquals("Disable 1 pastes, 1 short links, whatever their date", key.page().getElementById("disable-content")!!.text())
        assertEquals(302, key.disableContent().statusCode())
        assertEquals(404, linkStatus(link))
        assertEquals(setOf(404), pasteStatuses(pasteId))
        assertEquals(302, linkStatus(otherLink))
        assertEquals(302, linkStatus(older))
        assertEquals(setOf(200), pasteStatuses(otherPaste))
        assertNull(key.page().getElementById("disable-content"))

        // When / Then: undone, except the link taken down on its own
        assertEquals(302, key.restoreContent().statusCode())
        assertEquals(302, linkStatus(link))
        assertEquals(setOf(200), pasteStatuses(pasteId))
        assertEquals(404, linkStatus(takenDown))
        assertNull(key.page().getElementById("restore-content"))
    }

    @Test
    fun shouldKeepALinkDisabledByHandAfterTheKeyContentWasDisabled() {
        // Given
        val key = Key()
        val link = shortLink(key.headers)
        key.setEnabled(false)
        key.disableContent()

        // When: the admin decides on this link alone, then undoes the rest
        val keep = linkPage(link).getElementById("keep-disabled")!!.closest("form")!!
        val fields = keep.select("input[name=isEnabled]").map { "isEnabled" to it.attr("value") }
        assertEquals(302, admin.post(keep.attr("action"), fields).statusCode())
        assertNull(linkPage(link).getElementById("keep-disabled"))
        key.restoreContent()

        // Then
        assertEquals(404, linkStatus(link))
    }

    @Test
    fun shouldOnlyDisableContentCreatedSinceTheGivenDate() {
        // Given
        val key = Key()
        val old = shortLink(key.headers)
        Thread.sleep(20)
        // The date the page shows for the second link, as an admin would pick it
        val recent = shortLink(key.headers)
        val since = key.page().select("tr").first { it.text().contains(recent) }.select("td")[2].text()
        key.setEnabled(false)
        val button = key.page("?since=${enc(since)}").getElementById("disable-content")!!
        assertEquals("Disable 0 pastes, 1 short links created since $since", button.text())

        // When / Then: the filter applies to the counts, then to the disabling, and survives the redirect
        assertEquals("1 short links, 1 enabled", key.page("?since=${enc(since)}").select("h5").last()!!.text())
        val disabled = key.disableContent("since" to since)
        assertEquals("since=$since", decode(java.net.URI(disabled.headers().firstValue("Location").get()).rawQuery))
        assertEquals(302, linkStatus(old))
        assertEquals(404, linkStatus(recent))

        // An emptied date field means everything
        assertEquals("2 short links, 1 enabled", key.page("?since=").select("h5").last()!!.text())
    }

    @Test
    fun shouldProtectTheContentPage() {
        val content = Key().content
        assertEquals(401, get(content).statusCode())
        assertEquals(403, admin.post("$content/disable", emptyList(), withCsrf = false).statusCode())
        assertEquals(403, admin.post("$content/restore", emptyList(), withCsrf = false).statusCode())
        assertEquals(400, admin.get("$content?since=yesterday").statusCode())
        assertEquals(404, admin.get("/admin/api-keys/unknown/content").statusCode())
        assertEquals(404, admin.post("/admin/api-keys/unknown/content/disable", emptyList()).statusCode())
        assertEquals(404, admin.post("/admin/api-keys/unknown/content/restore", emptyList()).statusCode())
    }

    @Test
    fun shouldGiveADashboardFromTheFormToItsKey() {
        // Given
        val key = Key()
        val created = postForm("/dashboard", listOf("input-dashboard-name" to "Form board"), key.cookie)
        val id = created.header("Location")!!.substringAfterLast('/')
        val update = """{"id":"$id","name":"Renamed"}"""

        // When / Then
        assertEquals(403, sendJson("PUT", "/api/dashboard/$id", update, Key().headers).statusCode())
        assertEquals(200, sendJson("PUT", "/api/dashboard/$id", update, key.headers).statusCode())
    }
}

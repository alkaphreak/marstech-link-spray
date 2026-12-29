package fr.marstech.mtlinkspray.domain.devtools
import fr.marstech.mtlinkspray.domain.devtools.PublicDnsResolver
import fr.marstech.mtlinkspray.domain.shared.BusyException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS

class DnsServiceTest {

    @Test
    fun shouldRefusePropagationsBeyondTheLimitThenAcceptAgain() {
        val limit = DnsService.MAX_PROPAGATIONS
        val started = CountDownLatch(limit * PublicDnsResolver.entries.size)
        val release = CountDownLatch(1)
        val service = DnsService { _, _, _ -> started.countDown(); release.await(); listOf("a") }

        val callers = (1..limit).map { Thread.ofPlatform().start { service.propagation(EXAMPLE, "A") } }
        try {
            assertTrue(started.await(20, SECONDS), "every resolver of the accepted propagations runs at once")
            assertThrows(BusyException::class.java) { service.propagation(EXAMPLE, "A") }
        } finally {
            release.countDown()
        }
        callers.forEach(Thread::join)
        assertTrue(service.propagation(EXAMPLE, "A").complete)
    }

    @Test
    fun shouldRefuseLookupsBeyondTheLimitThenAcceptAgain() {
        // Given
        val started = CountDownLatch(DnsService.MAX_LOOKUPS)
        val release = CountDownLatch(1)
        val service = DnsService { _, _, _ -> started.countDown(); release.await(); listOf("a") }
        val callers = (1..DnsService.MAX_LOOKUPS).map {
            Thread.ofPlatform().start { if (it % 2 == 0) service.lookup(EXAMPLE, "A") else service.reverse("8.8.8.8") }
        }

        // When / Then
        try {
            assertTrue(started.await(20, SECONDS), "lookups up to the limit run at once")
            assertThrows(BusyException::class.java) { service.lookup(EXAMPLE, "A") }
            assertThrows(BusyException::class.java) { service.reverse("8.8.8.8") }
        } finally {
            release.countDown()
        }
        callers.forEach(Thread::join)
        assertEquals(listOf("a"), service.lookup(EXAMPLE, "A").records)
    }

    @Test
    fun shouldFreeThePlaceOfAFailedLookup() {
        // Given
        val service = DnsService { _, name, _ ->
            if (name == EXAMPLE) listOf("a") else throw IllegalArgumentException("Invalid DNS name")
        }

        // When
        repeat(DnsService.MAX_LOOKUPS + 1) {
            assertThrows(IllegalArgumentException::class.java) { service.lookup("bad name", "A") }
        }

        // Then
        assertEquals(listOf("a"), service.lookup(EXAMPLE, "A").records)
    }

    @Test
    fun shouldReturnRecordsFromCloudflareWithUppercasedType() {
        // Given
        val calls = mutableListOf<Triple<String, String, String>>()
        val service = DnsService { server, name, type -> calls += Triple(server, name, type); listOf("93.184.215.14") }

        // When
        val response = service.lookup(EXAMPLE, "a")

        // Then
        assertEquals(listOf(Triple("1.1.1.1", EXAMPLE, "A")), calls)
        assertEquals("Cloudflare", response.resolver)
        assertEquals(listOf("93.184.215.14"), response.records)
        assertNull(response.error)
    }

    @Test
    fun shouldReportNamingErrorInsteadOfThrowing() {
        // Given
        val service = DnsService { _, _, _ -> throw DnsQueryException("DNS name not found", nxdomain = true) }

        // When
        val response = service.lookup("nope.example", "MX")

        // Then
        assertTrue(response.records.isEmpty())
        assertEquals("DNS name not found", response.error)
        assertTrue(response.nxdomain)
    }

    @Test
    fun shouldQueryEveryPublicResolverAndReportConsistency() {
        // Given
        val service = DnsService { _, _, _ -> listOf("b", "a") }

        // When
        val response = service.propagation(EXAMPLE, "txt")

        // Then
        assertEquals(PublicDnsResolver.entries.map { it.label }, response.results.map { it.resolver })
        assertEquals("TXT", response.type)
        assertTrue(response.complete)
        assertTrue(response.consistent)
    }

    @Test
    fun shouldReportInconsistentWhenOneResolverStillAnswersNxdomain() {
        // Given
        val service = DnsService { server, _, _ ->
            if (server == PublicDnsResolver.QUAD9.address) throw DnsQueryException("DNS name not found", nxdomain = true)
            listOf("new")
        }

        // When
        val response = service.propagation(EXAMPLE, "A")

        // Then
        assertTrue(response.complete)
        assertFalse(response.consistent)
    }

    @Test
    fun shouldReportConsistentWhenEveryResolverAnswersNxdomain() {
        // Given
        val service = DnsService { _, _, _ -> throw DnsQueryException("DNS name not found", nxdomain = true) }

        // When / Then
        assertTrue(service.propagation(EXAMPLE, "A").consistent)
    }

    @Test
    fun shouldReportIncompleteWhenAResolverFails() {
        // Given
        val service = DnsService { server, _, _ ->
            if (server == PublicDnsResolver.GOOGLE.address) throw DnsQueryException("timeout", nxdomain = false)
            listOf("same")
        }

        // When
        val response = service.propagation(EXAMPLE, "A")

        // Then
        assertFalse(response.complete)
        assertFalse(response.consistent)
        assertFalse(response.results.first { it.resolver == "Google" }.nxdomain)
    }

    @Test
    fun shouldQueryPtrRecordOfReversedIpv4() {
        // Given
        val service = DnsService { _, name, type -> listOf("$type $name") }

        // When
        val response = service.reverse("8.8.4.4")

        // Then
        assertEquals("PTR", response.type)
        assertEquals(listOf("PTR 4.4.8.8.in-addr.arpa"), response.records)
    }

    @Test
    fun shouldBuildIp6ArpaNameFromIpv6() {
        // Given / When
        val name = DnsService.ptrName("2001:db8::1")

        // Then
        assertEquals("1." + "0.".repeat(23) + "8.b.d.0.1.0.0.2.ip6.arpa", name)
    }

    @Test
    fun shouldRejectInvalidIpLiteral() {
        // Given / When / Then
        assertThrows(IllegalArgumentException::class.java) { DnsService.ptrName("2001:::zz") }
    }

    companion object {
        private const val EXAMPLE = "example.com"
    }
}

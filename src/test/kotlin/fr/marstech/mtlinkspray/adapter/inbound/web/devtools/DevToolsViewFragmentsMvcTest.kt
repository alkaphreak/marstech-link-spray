package fr.marstech.mtlinkspray.adapter.inbound.web.devtools
import fr.marstech.mtlinkspray.MtLinkSprayApplication
import fr.marstech.mtlinkspray.adapter.inbound.web.common.GlobalRestExceptionHandler
import fr.marstech.mtlinkspray.adapter.inbound.web.common.RootApiController
import fr.marstech.mtlinkspray.config.SecurityConfig
import fr.marstech.mtlinkspray.config.ValidationConfig
import fr.marstech.mtlinkspray.domain.devtools.DnsLookupResult
import fr.marstech.mtlinkspray.domain.devtools.DnsPropagationResult
import fr.marstech.mtlinkspray.domain.devtools.DnsService
import fr.marstech.mtlinkspray.domain.devtools.IpInfo
import fr.marstech.mtlinkspray.domain.devtools.IpService
import fr.marstech.mtlinkspray.domain.devtools.RandomNumber
import fr.marstech.mtlinkspray.domain.devtools.RandomNumberService
import fr.marstech.mtlinkspray.domain.shared.BusyException
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.ContextConfiguration
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant

// MLS-289: the htmx fragment routes of the dns, ip, sleep and random pages (one slice for the four controllers)
// RootApiController: the full page layout reads @rootApiController.version
@WebMvcTest(
    controllers = [
        ViewDnsController::class, ViewIpController::class, ViewSleepController::class,
        RandomViewController::class, RootApiController::class,
    ]
)
@ContextConfiguration(classes = [MtLinkSprayApplication::class])
@Import(GlobalRestExceptionHandler::class, SecurityConfig::class, ValidationConfig::class)
class DevToolsViewFragmentsMvcTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @MockitoBean
    lateinit var dnsService: DnsService

    @MockitoBean
    lateinit var ipService: IpService

    @MockitoBean
    lateinit var randomNumberService: RandomNumberService

    @Test
    fun shouldRenderDnsLookupFragment() {
        // Given
        whenever(dnsService.lookup("example.com", "MX")).thenReturn(dnsResult(listOf("10 mail.example.com.")))

        // When / Then
        mockMvc.perform(get("/dns/results").param("name", " example.com ").param("type", "MX").param("mode", "lookup"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("10 mail.example.com.")))
            .andExpect(content().string(not(containsString("<html"))))
    }

    @Test
    fun shouldRenderDnsPropagationFragmentWithNote() {
        // Given
        whenever(dnsService.propagation("example.com", "A"))
            .thenReturn(DnsPropagationResult("example.com", "A", listOf(dnsResult(emptyList())), complete = true, consistent = false))

        // When / Then
        mockMvc.perform(get("/dns/results").param("name", "example.com").param("type", "A").param("mode", "propagation"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("(no record)")))
            .andExpect(content().string(containsString("Resolvers disagree")))
    }

    @Test
    fun shouldRenderBusyFragmentWith503WhenTooManyPropagationsRun() {
        // Given
        whenever(dnsService.propagation("example.com", "A")).thenThrow(BusyException("Too many propagation checks"))

        // When / Then
        mockMvc.perform(get("/dns/results").param("name", "example.com").param("type", "A").param("mode", "propagation"))
            .andExpect(status().isServiceUnavailable)
            .andExpect(content().string(containsString("Too many propagation checks")))
            .andExpect(content().string(not(containsString("<html"))))
    }

    @Test
    fun shouldRenderBusyFragmentWith503WhenTooManyLookupsRun() {
        // Given
        whenever(dnsService.lookup("example.com", "A")).thenThrow(BusyException("Too many DNS lookups"))

        // When / Then
        mockMvc.perform(get("/dns/results").param("name", "example.com").param("type", "A").param("mode", "lookup"))
            .andExpect(status().isServiceUnavailable)
            .andExpect(content().string(containsString("Too many DNS lookups")))
            .andExpect(content().string(not(containsString("<html"))))
    }

    @Test
    fun shouldLookUpIpInReverseWhateverTheButton() {
        // Given
        whenever(dnsService.reverse("1.1.1.1")).thenReturn(dnsResult(listOf("one.one.one.one.")))

        // When / Then
        mockMvc.perform(get("/dns/results").param("name", "1.1.1.1").param("mode", "propagation"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("one.one.one.one.")))
        verify(dnsService, never()).propagation(any(), any())
    }

    @Test
    fun shouldRenderDnsValidationErrorWith400() {
        mockMvc.perform(get("/dns/results").param("name", "example.com").param("type", "BOGUS"))
            .andExpect(status().isBadRequest)
            .andExpect(content().string(containsString("Type must be one of")))
    }

    @Test
    fun shouldRenderDnsServiceParseErrorAsFragmentWith400() {
        // Given: ":" passes the IP pattern but the service cannot parse it
        whenever(dnsService.reverse(":")).thenThrow(IllegalArgumentException("Invalid IP address: :"))

        // When / Then
        mockMvc.perform(get("/dns/results").param("name", ":"))
            .andExpect(status().isBadRequest)
            .andExpect(content().string(containsString("Invalid IP address: :")))
            .andExpect(content().string(containsString("dnsResultsTable")))
    }

    @Test
    fun shouldRenderOwnIpWithThePage() {
        // Given
        whenever(ipService.lookup("127.0.0.1")).thenReturn(IpInfo("127.0.0.1", 4, null, null, null, null, false))

        // When / Then
        mockMvc.perform(get("/ip"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("127.0.0.1 (IPv4)")))
            .andExpect(content().string(containsString("data-http-ip=\"127.0.0.1\"")))
            .andExpect(content().string(not(containsString("hx-swap-oob"))))
    }

    @Test
    fun shouldRenderIpFragment() {
        // Given
        whenever(ipService.lookup("8.8.8.8")).thenReturn(IpInfo("8.8.8.8", 4, "US", "United States", 15169, "Google", true))

        // When / Then
        mockMvc.perform(get("/ip/results").param("ip", "8.8.8.8"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("AS15169 Google")))
            .andExpect(content().string(containsString("United States (US)")))
            .andExpect(content().string(containsString("Likely (datacenter ASN)")))
            .andExpect(content().string(not(containsString("hx-swap-oob"))))
    }

    @Test
    fun shouldRefreshWebrtcButtonOutOfBandOnOwnIp() {
        // Given
        whenever(ipService.lookup("127.0.0.1")).thenReturn(IpInfo("127.0.0.1", 4, null, null, null, null, false))

        // When / Then
        mockMvc.perform(get("/ip/results"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("id=\"webrtcCheck\"")))
            .andExpect(content().string(containsString("hx-swap-oob=\"true\"")))
            .andExpect(content().string(containsString("data-http-ip=\"127.0.0.1\"")))
    }

    @Test
    fun shouldRenderIpValidationErrorWith400() {
        mockMvc.perform(get("/ip/results").param("ip", "999.1.1.1"))
            .andExpect(status().isBadRequest)
            .andExpect(content().string(containsString("IP must be an IPv4 or IPv6 address")))
    }

    @Test
    fun shouldRenderSleepFragmentAndReplaceUrl() {
        mockMvc.perform(get("/sleep/results").param("sleepMode", "sleepAt").param("time", "23:00"))
            .andExpect(status().isOk)
            .andExpect(header().string("HX-Replace-Url", "/sleep?sleepAt=23:00"))
            .andExpect(content().string(containsString("Wake up at")))
            .andExpect(content().string(containsString("cycles")))
    }

    @Test
    fun shouldRenderSharedSleepLinkWithResults() {
        mockMvc.perform(get("/sleep").param("wakeAt", "07:00"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("Go to bed at")))
            .andExpect(content().string(containsString("sleepCopyBtn")))
    }

    @Test
    fun shouldRenderSleepErrorWith400() {
        mockMvc.perform(get("/sleep/results").param("sleepMode", "wakeAt").param("time", "7h"))
            .andExpect(status().isBadRequest)
            .andExpect(header().doesNotExist("HX-Replace-Url"))
            .andExpect(content().string(containsString("Time must be HH:mm")))
    }

    @Test
    fun shouldRenderRandomFragment() {
        // Given
        whenever(randomNumberService.generate("5", "6")).thenReturn(RandomNumber(6, 5, 6, Instant.now()))

        // When / Then
        mockMvc.perform(get("/random/results").param("min", "5").param("max", "6"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("value=\"6\"")))
            .andExpect(content().string(containsString("Random value generated")))
    }

    @Test
    fun shouldRetargetRandomErrorToAlert() {
        // Given
        whenever(randomNumberService.generate("9", "1"))
            .thenThrow(IllegalArgumentException("Min value must be less than or equal to Max value"))

        // When / Then
        mockMvc.perform(get("/random/results").param("min", "9").param("max", "1"))
            .andExpect(status().isBadRequest)
            .andExpect(header().string("HX-Retarget", "#randomAlert"))
            .andExpect(content().string(containsString("Min value must be less than or equal to Max value")))
            .andExpect(content().string(not(containsString("randomFormValue"))))
    }

    private fun dnsResult(records: List<String>) = DnsLookupResult("example.com", "A", "1.1.1.1", records, 12)
}

package fr.marstech.mtlinkspray.domain.shortener
import fr.marstech.mtlinkspray.domain.shared.ForbiddenException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime

@Service
class ShortenerService(
    private val shortLinkStore: ShortLinkStore,
    private val randomIdGeneratorService: RandomIdGeneratorService,
    private val botUserAgents: BotUserAgents,
    private val urlReputation: UrlReputationPort,
) {

    /**
     * Get the shortened URL of the target URL. Never overwrites: an ID handed out twice draws a new
     * one instead (MLS-246).
     *
     * @param url   the target URL
     * @param links builds the short URL from the new link's id
     * @param apiKeyId the key that creates the link, recorded to take its content down by key (MLS-295)
     * @return the shortened URL
     * @throws ForbiddenException (403) for a listed malware URL (MLS-120)
     */
    fun shorten(url: String, links: LinkUrls, apiKeyId: String?): String? {
        rejectMalicious(listOf(url))
        return store(url, links, apiKeyId)
    }

    /** Stores [url] without the reputation check: for URLs already passed to [rejectMalicious] (a spray). */
    fun store(url: String, links: LinkUrls, apiKeyId: String?): String? =
        links.shortLink(
            shortLinkStore.createWithFreeId(url, apiKeyId, MAX_INSERT_ATTEMPTS, randomIdGeneratorService::getGeneratedFreeId).id
        )

    /** Throws [ForbiddenException] (403) when any of [urls] is a listed malware URL (MLS-120). */
    fun rejectMalicious(urls: Collection<String>) {
        if (urlReputation.anyMalicious(urls)) throw ForbiddenException(MALICIOUS_URL)
    }

    /**
     * Get the target URL from the shortened UID and count the click, as a robot's when the User-Agent says so.
     * A disabled or expired link answers as an unknown one, with no click counted (MLS-17).
     *
     * @param uid       the shortened UID
     * @param userAgent the request's User-Agent, read in memory and never stored (MLS-273)
     * @return the target URL
     * @throws NoSuchElementException (404) when the link does not exist, is disabled or has expired
     */
    fun getTarget(
        uid: String,
        userAgent: String?,
    ): String = findActiveLink(uid).targetUrl
        .also {
            if (botUserAgents.isBot(userAgent)) shortLinkStore.countBotClick(uid)
            else shortLinkStore.countClick(uid, LocalDateTime.now())
        }

    /**
     * Click counts (people, robots) and last click date of a short link (MLS-261, MLS-273). A disabled or expired
     * link answers 404 here too, or the public stats would tell a takedown from an unknown id (MLS-17).
     */
    fun getStats(uid: String): LinkStats =
        findActiveLink(uid).let { LinkStats(it.clickCount, it.lastClickedAt, it.botClickCount) }

    /** The link as stored, disabled or expired included: for the admin page (MLS-17). */
    fun getLink(uid: String): ShortLink = findLink(uid)

    /** Enables or disables a link, e.g. to take it down after an abuse report (MLS-17). */
    fun setEnabled(uid: String, isEnabled: Boolean): ShortLink {
        if (!shortLinkStore.setEnabled(uid, isEnabled)) throw notFound(uid)
        // Logs the stored id, never the raw request value (log injection)
        return findLink(uid).also { log.info("Short link enabled set: id={}, enabled={}", it.id, it.isEnabled) }
    }

    private fun findLink(uid: String): ShortLink = shortLinkStore.findById(uid) ?: throw notFound(uid)

    /** A disabled or expired link answers as an unknown one (MLS-17). */
    private fun findActiveLink(uid: String): ShortLink =
        findLink(uid).takeIf { it.isActiveAt(LocalDateTime.now()) } ?: throw notFound(uid)

    private fun notFound(uid: String) = NoSuchElementException("Short link '$uid' does not exist")

    companion object {
        private val log = LoggerFactory.getLogger(ShortenerService::class.java)
        private const val MAX_INSERT_ATTEMPTS = 3
        const val MALICIOUS_URL = "This URL is listed as a malware URL and cannot be shortened"
    }
}

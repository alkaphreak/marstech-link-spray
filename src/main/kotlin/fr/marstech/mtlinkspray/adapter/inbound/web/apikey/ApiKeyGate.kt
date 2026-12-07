package fr.marstech.mtlinkspray.adapter.inbound.web.apikey
import fr.marstech.mtlinkspray.adapter.inbound.web.common.API_KEY_HEADER
import fr.marstech.mtlinkspray.adapter.inbound.web.common.ApiKeyRequiredException
import fr.marstech.mtlinkspray.domain.shared.ApiKeyResolver
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.ObjectProvider
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.HandlerInterceptor
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/** The cookie in which the `/api-key` page keeps a browser's API key (MLS-292). */
const val API_KEY_COOKIE = "sol4_api_key"

/** The request's API key: the `X-Api-Key` header, else the cookie set on `/api-key`. */
fun HttpServletRequest.apiKey(): String? =
    getHeader(API_KEY_HEADER) ?: cookies?.firstOrNull { it.name == API_KEY_COOKIE }?.value

/** Resolves [rawApiKey], throwing [ApiKeyRequiredException] (401, `/api-key` hint in a browser) when it is not valid. */
fun ApiKeyResolver.requireKey(rawApiKey: String?) {
    try {
        resolve(rawApiKey)
    } catch (e: IllegalAccessException) {
        throw ApiKeyRequiredException(e.message)
    }
}

/**
 * Refuses (401) a request that creates a short link or a paste without a valid API key (MLS-292):
 * anonymous creation let phishing links in, and Google Registry flagged sol4.app for them.
 */
class ApiKeyGate(
    private val resolver: ObjectProvider<ApiKeyResolver>,
    private val methods: Set<String>,
) : HandlerInterceptor {
    override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
        // getObject, not ifAvailable: a missing resolver fails the request instead of letting it through
        if (request.method in methods) resolver.getObject().requireKey(request.apiKey())
        return true
    }
}

/**
 * Every route that stores a short link, a paste or a dashboard (it publishes links on a sol4 page), API and form alike: a new one must be added here.
 * The resolver is looked up per request, so `@WebMvcTest` slices without one still start.
 */
@Configuration
class ApiKeyGateConfig(private val resolver: ObjectProvider<ApiKeyResolver>) : WebMvcConfigurer {
    override fun addInterceptors(registry: InterceptorRegistry) {
        registry.addInterceptor(ApiKeyGate(resolver, setOf("POST")))
            .addPathPatterns(
                "/api/url-shortener", "/api/paste", "/api/dashboard",
                "/shortener", "/paste", "/spray", "/spray/shorten", "/dashboard",
            )
        // Spring MVC sends HEAD to the GET handler, which writes too; a spray is always shortened (MLS-293)
        registry.addInterceptor(ApiKeyGate(resolver, setOf("GET", "HEAD")))
            .addPathPatterns("/api/url-shortener/shorten", "/api/spray")
    }
}

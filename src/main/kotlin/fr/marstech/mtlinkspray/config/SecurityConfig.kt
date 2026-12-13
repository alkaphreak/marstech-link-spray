package fr.marstech.mtlinkspray.config
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.core.userdetails.User
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.provisioning.InMemoryUserDetailsManager
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.csrf.CookieCsrfTokenRepository
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.security.web.util.matcher.NegatedRequestMatcher

/**
 * HTTP Basic auth restricted to the "/admin" path tree (the API keys page - MLS-203, the short links
 * page - MLS-17, ...).
 * Every other route stays publicly accessible, matching the app's current behaviour before this
 * config was introduced. CSRF protection applies to the admin path tree only: a browser that has
 * cached the Basic credentials could otherwise be driven cross-site to create or toggle API keys or links.
 * The admin forms use th:action, so Spring Security injects the token automatically. The public
 * forms (spray, paste, dashboard, ...) are unauthenticated and carry no token, so they stay exempt.
 * The token lives in a cookie, not the HTTP session, so a form served by one public instance posts
 * fine to another behind the load balancer (ADR 0008 step E, MLS-285).
 */
@Configuration
@EnableWebSecurity
class SecurityConfig(
    @Value("\${mt.link-spray.admin.username}") private val adminUsername: String,
    @Value("\${mt.link-spray.admin.password}") private val adminPassword: String,
) {

    @Bean
    fun filterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .csrf {
                it.csrfTokenRepository(CookieCsrfTokenRepository())
                    .ignoringRequestMatchers(NegatedRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher("/admin/**")))
            }
            .authorizeHttpRequests {
                it.requestMatchers("/admin/**").authenticated()
                it.anyRequest().permitAll()
            }
            .httpBasic { }
            // The default request cache opens an HTTP session on every unauthenticated /admin hit,
            // which a second instance would not share; HTTP Basic never reads it back (MLS-285)
            .requestCache { it.disable() }
            .headers { it.contentSecurityPolicy { csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY) } }
        return http.build()
    }

    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    @Bean
    fun userDetailsService(passwordEncoder: PasswordEncoder): UserDetailsService {
        val admin = User.withUsername(adminUsername)
            .password(passwordEncoder.encode(adminPassword))
            .roles("ADMIN")
            .build()
        return InMemoryUserDetailsManager(admin)
    }

    companion object {
        /**
         * Enforced on every response (MLS-269): no inline script or style, so templates keep their code in
         * static files (TemplateCspComplianceTest). Images allow any https origin for dashboard avatars.
         */
        const val CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; " +
            "style-src 'self'; font-src 'self'; " +
            "img-src 'self' data: https:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; " +
            "form-action 'self'; object-src 'none'"
    }
}

# AGENTS.md — marstech-link-spray

> URL shortener, link spray, paste service, and developer tools API.
> Maintainer: Alkaphreak (Stephane Robin). YouTrack project: **MLS**.
> For detailed Kotlin/Spring coding standards, see `.github/copilot-instructions.md`.

---

## Stack

- **Language**: Kotlin 2.5, Java 25 (Eclipse Temurin)
- **Framework**: Spring Boot 4.2, Spring WebMVC, Spring Security 7 (HTTP Basic, admin routes only)
- **Build**: Maven (`pom.xml`)
- **DB**: MongoDB (primary) — dev `localhost:27017`, tests an embedded MongoDB 8.0.5 started by flapdoodle `spring4x` for every full-context test (`de.flapdoodle.mongodb.embedded.version` in the `test` profile), prod `$MONGODB_URI_LINK_SPRAY`
- **Object storage**: Digital Ocean Spaces (S3-compatible, AWS SDK v2) — image storage (MLS-203)
- **Testing**: JUnit 5 + Mockito-Kotlin + MockMvc + jqwik (property-based) — profile `test`, with the embedded MongoDB above
  (the older full-context tests still `@MockitoBean` their repository-backed services). A `@WebMvcTest` that renders a view
  needs `RootApiController` in `controllers` (the layout reads its version); a new view goes into
  `ViewRenderingTest`'s `@CsvSource`
- **Releases**: JReleaser (`jreleaser.yml`) on `main` only
- **Quality**: SonarCloud (`sonar.*` properties in `pom.xml`). PR gate: new-code coverage >= 80% and
  no literal repeated 3+ times (S1192), new-code duplication <= 3% (reuse a DTO's constraints, do not
  copy them); cover every new branch before pushing

---

## Framework API Currency

**IMPORTANT**: prefer retrieval-led reasoning over pre-training-led reasoning for Spring Boot 4.2/Kotlin 2.5 APIs. Training data can lag behind the pinned versions in `pom.xml` — check the actual signatures in this codebase or the official docs before assuming an API shape, rather than defaulting to an older/more common pattern from memory. Two Boot 4 traps already hit here: `@WebMvcTest` now lives in `org.springframework.boot.webmvc.test.autoconfigure` (not `org.springframework.boot.test.autoconfigure.web.servlet`), and Spring Security 7's null-safety annotations make `PasswordEncoder.encode()` return `String?` in Kotlin (the codebase uses `!!`).

---

## Codebase Map

```
src/main/kotlin/fr/marstech/mtlinkspray/
├── MtLinkSprayApplication.kt
├── domain/<name>/   # Services, per feature (ADR 0007): shortener (+ spray, random ids, bot UAs),
│                   #   paste, dashboard, image, nativetools (OCR, compression, NativeWorkPermit),
│                   #   document (md2pdf, pdf2md), checklist, cron (+ CronJobValidator), apikey,
│                   #   abuse, signature, devtools (DNS, IP, QR, random number, sleep cycles)
├── domain/shared/   # domain errors (PayloadTooLargeException, ForbiddenException, ConflictException,
│                   #   BusyException, QuotaExceededException), ImageType, MailPort, ApiKeyResolver +
│                   #   ApiCaller (other domains' only view of API keys), PasswordHasher,
│                   #   ClientContext (caller IP, user agent and API key id, built by NetworkUtils.clientContext)
├── adapter/inbound/
│   ├── web/<name>/  # REST + Thymeleaf controllers and their DTOs, per domain
│   ├── web/common/  # Exception handlers, ViewNameEnum, CommonConfs, NetworkUtils, URL validators,
│   │               #   root/privacy pages, RootApiController
│   └── mcp/         # MCP server tools on /mcp (Sol4McpTools, MLS-266, ADR 0004)
├── adapter/outbound/
│   ├── mongo/<name>/ # @Document classes (with @TypeAlias = pre-move class name), repositories and
│   │               #   port implementations (MongoApiKeyStore, MongoPasteStore, MongoAbuseReportStore, MongoShortLinkStore, MongoDashboardStore, MongoChecklistStore, MongoCronStore, MongoWriteSignatureStore
│   │               #   with its TTL index)
│   ├── security/    # BCryptPasswordHasher
│   ├── s3/ dns/ geoip/ botagents/ mail/ native/ ratelimit/ scheduler/ http/ web/ urlhaus/  # DigitalOcean Spaces, JNDI DNS,
│   │               #   DB-IP GeoIP, bot User-Agent lists, SMTP, Bucket4j AnonymousQuota, SpringCronScheduler, JdkWebhookClient (cron webhooks),
│   │               #   ReservedPaths (ReservedPathsPort), UrlhausReputation (UrlReputationPort, MLS-120)
└── config/          # Security, CSP, rate limit, S3, JSON body cap, DocumentConfig (md2pdf/pdf2md
                     #   services with their limits), NativeToolsConfig (OCR and image compression
                     #   services with their limits and quotas), ImageConfig (image upload limit),
                     #   ShortenerConfig (random id generator with mt.link-spray.random-id.*),
                     #   ChecklistConfig (checklist limits, mt.link-spray.checklist.*),
                     #   CronJobConfig (cron job limit and startup scheduling),
                     #   MongoConfig (managed types for
                    #   @TypeAlias resolution of polymorphic items, ADR 0007)
```

**Key entry points**:

- `MtLinkSprayApplication.kt` — Spring Boot main
- `ShortenerApiController` → `ShortenerService` → `ShortLinkStore` (`MongoShortLinkStore` over `LinkItemRepository`, core URL shortener flow)
- `SprayApiController` → `SprayService` — multi-URL spray
- `PasteApiController` → `PasteService` → `PasteStore` (`MongoPasteStore` → `PasteRepository`) — paste CRUD
- `DashboardApiController` → `DashboardService` → `DashboardStore` (`MongoDashboardStore`, which also creates the unique slug index) — collection management
- `ImageApiController` → `ImageService` → `ImageStore` (`MongoImageStore`) and `ImageStoragePort` (`DigitalOceanSpacesImageStorage`) — image storage (MLS-203)
- `AdminApiKeyViewController` → `ApiKeyService` → `ApiKeyStore` (`MongoApiKeyStore` → `ApiKeyRepository`) — admin page to create/list/enable-disable per-app API keys (`/admin/api-keys`, HTTP Basic protected)
- `AdminShortLinkViewController` → `ShortenerService` → `ShortLinkStore` — admin page to look up a short link (id or short URL) and disable/re-enable it, e.g. an abuse takedown (`/admin/links`, HTTP Basic protected, MLS-17)
- `AdminApiKeyContentViewController` → `ApiKeyContentService` → every `ApiKeyContent` (`domain/shared`; `ShortLinkApiKeyContent`, `PasteApiKeyContent` on `MongoApiKeyContent`) — admin page of what an API key created (`/admin/api-keys/{id}/content`, HTTP Basic protected, MLS-295)
- `Md2PdfApiController` → `MarkdownToPdfService` — raw Markdown body to PDF, `X-Api-Key` (MLS-223)
- `Pdf2MdApiController` → `PdfToMarkdownService` — raw PDF body to Markdown (PDFBox), `X-Api-Key` (MLS-196)
- `OcrApiController` → `OcrService` — raw PNG/JPEG body, or a scanned PDF of one page rendered at 300 dpi (MLS-253), to text through a `tesseract` subprocess behind the `OcrEngine` port (`adapter/outbound/native/TesseractOcrEngine`, apt package in both Dockerfiles), one OCR at a time (503 when busy), anonymous per-IP quota lifted by `X-Api-Key` (429), web page `/ocr` (MLS-252) posting multipart to `ViewOcrController` `POST /ocr/results`, which renders a fragment through the same `OcrService` (htmx, MLS-289)
- `ImageCompressionApiController` → `ImageCompressionService` — `POST /api/img/compress`, raw PNG/JPEG body compressed or converted through `cwebp` (WebP) and `caesiumclt` (JPEG/PNG) subprocesses behind the `ImageEncoder` port (`adapter/outbound/native/NativeImageEncoder`, installed in both Dockerfiles, ADR 0002), sharing the `NativeWorkPermit` with OCR, pixel caps 8 MP WebP / 8 MP JPEG / 3 MP PNG, anonymous per-IP quota lifted by `X-Api-Key` (MLS-108)
- `CronJobApiController` → `CronJobService` → `CronStore` (`MongoCronStore`, which also creates the lookup and TTL indexes), `CronSchedulerPort` (`SpringCronScheduler`) and `WebhookClient` (`JdkWebhookClient`) — cron jobs per `X-Api-Key` namespace (MLS-220, ADR 0003): HTTP webhook on a Spring 6-field cron (min 1 min), scheduled in memory by `SpringCronScheduler` and re-registered at `ApplicationReadyEvent` (`CronJobConfig`), runs in `cron_runs` (TTL `mt.link-spray.cron.run-retention-days`), one alert mail when consecutive failures reach the threshold; `CronJobValidator` rejects non-public targets (SSRF) at creation, on an update that changes the URL, and again at each run, redirects are not followed. Several instances share the schedule through the NATS lease (see **NATS** below); without NATS, one instance only, a second one runs every job twice
- `ChecklistApiController` → `ChecklistService` → `ChecklistStore` (`MongoChecklistStore`, which also creates the namespace indexes) — checklist templates and instances per `X-Api-Key` namespace on `/api/checklists` (MLS-222, ADR 0005): an instance copies its template's items at creation and never resyncs; template replace carries the `version` read (`@Version`, stale -> 409 via `ConflictException`); item status is one atomic `updateFirst` with `arrayFilters`; progress `DONE / (total - SKIPPED)` computed, not stored; limits under `mt.link-spray.checklist.*`
- `Sol4McpTools` → `DnsService`, `IpService`, `QrCodeService`, `RandomNumberService` — MCP server on `/mcp`, stateless Streamable HTTP, no session kept (Spring AI, MLS-266, ADR 0004): 6 read-only `@McpTool` methods (uuid, random_number, dns_lookup, dns_reverse, ip_lookup, qr_code as base64 PNG), inputs refused exactly as by the REST API, no authentication, no DNS propagation

**Critical flows**:

- Shorten URL: `GET /api/url-shortener/shorten?url=` (or `POST /api/url-shortener`, 201 Created, MLS-258) → `ShortenerApiController` → `ShortenerService` → `ShortLinkStore` (MongoDB)
- Resolve short code: `GET /{code}` → `UrlRedirectController` → `ShortenerService` → redirect; the User-Agent is matched in memory by `BotUserAgents` (vendored patterns in `resources/bot-user-agents/`, refresh steps in its README): robots bump `botClickCount`, people `clickCount` and `lastClickedAt` (MLS-273); a disabled (`isEnabled`) or expired (`expiresAt`) link answers 404 like an unknown one, its stats too, with no click counted (MLS-17)
- Create paste: `POST /api/paste` → `PasteApiController` (`PasteRequest.toDraft()`, `ClientContext`) → `PasteService` → `PasteStore`
- Read paste: every read route goes through `PasteService.getPaste`, where a disabled or expired paste (`Paste.isReadableAt`)
  answers as an unknown one, 404. Expired pastes stay in the database, nothing deletes them (MLS-302)
- API key on creation (MLS-292): `ApiKeyGateConfig` (`adapter/inbound/web/apikey`) registers `ApiKeyGate` on every route that
  stores a short link, a paste or a dashboard (`POST /api/url-shortener`, `GET`/`HEAD /api/url-shortener/shorten`, `GET /api/spray` (always
  shortened since MLS-293, `/spray/open` lists this host's short links only), `POST /spray`, `POST /api/paste`, `/api/dashboard`, `/shortener`, `/spray/shorten`, `/paste`, `/dashboard`): a valid key from the `X-Api-Key` header or the `sol4_api_key` cookie,
  else `ApiKeyRequiredException`, 401 (error page pointing to `/api-key` for `Accept: text/html`). `/api-key` (`ApiKeyCookieController`) checks a key and sets that cookie (HttpOnly, Secure, SameSite=Strict). A new route
  that stores a link, a paste or a dashboard must be added to `ApiKeyGateConfig`
- Abuse report: `POST /abuse` (form) → `ViewAbuseController` (`ClientContext`) → `ReportAbuseService` → `AbuseReportStore` (`MongoAbuseReportStore`), then `SmtpMailSender`
- Rate limit (MLS-161, ADR 0006): `RateLimitConfig` registers a `HandlerInterceptor` on the public write routes, API and form (`/api/url-shortener`, `GET`/`HEAD /api/url-shortener/shorten`, `/api/paste`, `/api/dashboard[/*]`, `/shortener`, `/paste`, `/dashboard`: one shared `writeQuota` bean per client) and on `POST /abuse` (own budget, it sends a mail); a shortened spray pays one token per link in `SprayService`. `AnonymousQuota` is a Bucket4j token bucket per IPv4 or IPv6 /64 in a bounded Caffeine cache, shared by every instance through the NATS KV bucket `sol4-ratelimit` when NATS is configured (`NatsKvProxyManager`, ADR 0008 step C, MLS-284; local buckets again when NATS fails; the Synadia user needs stream `KV_sol4-ratelimit`, `$KV.sol4-ratelimit.>`), 429 with `Retry-After` (JSON, or the error page for `Accept: text/html`); limits under `mt.link-spray.rate-limit.*`, a window of 0 disables them (test profile). A new public write route must be added to `RateLimitConfig`
- Upload image: `POST /api/images` (header `X-Api-Key: {keyId}.{secret}`) → `ImageApiController` → `ImageService` (key checked through `ApiKeyResolver`) → `DigitalOceanSpacesImageStorage` → DO Spaces bucket `mt-mls-img-storage`
- Download image: `GET /api/images/{id}` → `ImageApiController` streams bytes from DO Spaces (no redirect), enforces visibility/ownership
- Manage API keys: `GET/POST /admin/api-keys` (HTTP Basic) → `AdminApiKeyViewController` → `ApiKeyService` (create/list/enable-disable)
- Take a short link down: `GET /admin/links?id=` and `POST /admin/links/{id}/toggle` (HTTP Basic, CSRF) → `AdminShortLinkViewController` → `ShortenerService.setEnabled` → atomic `$set` of `isEnabled` (MLS-17)
- Take down the content of a leaked key (MLS-295): `ApiKeyGate` leaves the id of the checked key in a request attribute → `NetworkUtils.clientContext` → `ClientContext.apiKeyId` → stored as `apiKeyId` on the link or paste. `POST /admin/api-keys/{id}/content/disable?since=` (409 while the key is enabled) sets `isEnabled=false` and `disabledWithKeyAt` in one `updateMulti` per collection; `/restore` only re-enables what carries `disabledWithKeyAt`, so an individual takedown stays ("Keep disabled" on `/admin/links` drops the mark). Pastes have no individual takedown: their undo is all or nothing. A new kind of content joins by implementing `ApiKeyContent` in its module; images and dashboards have an `apiKeyId` but are not covered
- Cron page: `GET /cron` → `ViewCronController` (no model); the page's JS calls `/api/cron/jobs` with the key typed in the page (sessionStorage), toggling a job is a `PUT` of the whole job with `isEnabled` flipped, API values rendered with `textContent` only (MLS-265)
- Fingerprint page: `GET /fingerprint` → `ViewFingerprintController` (User-Agent, Accept-Language from the request) + client-side signals (Canvas, WebGL, audio, Intl, navigator, screen) hashed with `crypto.subtle`; nothing is sent or stored (MLS-254 phase A)

---

## AI Exclusions

Never auto-scan or modify:

- `target/` — Maven build output
- `.local/llm/` — LLM-generated docs (read when explicitly requested)
- `**/secrets/**`, `application-prod.properties` — credentials

---

## LLM Documentation Convention

All AI-generated specs, analyses, and session notes go in **`.local/llm/`** — never in the project root.

| Type                   | Pattern                            | Example                      |
|------------------------|------------------------------------|------------------------------|
| Specification          | `{ISSUE-ID}-specification.md`      | `MLS-129-specification.md`   |
| Implementation summary | `{ISSUE-ID}-{PHASE}-COMPLETE.md`   | `MLS-129-PHASE2-COMPLETE.md` |
| Progress tracking      | `{ISSUE-ID}-progress.md`           | `MLS-139-progress.md`        |
| Session notes          | `{ISSUE-ID}-session{N}-{topic}.md` | `MLS-129-session1-auth.md`   |

See `.local/llm/README.md` for complete conventions.

---

## Key Rules for Agents

- **Prefer Kotlin to Java** for all new code
- **Merging to `main`** requires a code-owner review, signed commits and linear history: an
  unsigned agent commit leaves the PR BLOCKED even when approved. Check `git log --show-signature`;
  with the user's agreement, `gh pr merge <n> --squash --delete-branch --admin`
- **No Lombok** — the project is 100% Kotlin: a ticket proposing a Lombok annotation is closed as obsolete
- **Constructor injection** — never `@Autowired` on fields
- **Test method names**: camelCase only — `shouldReturnUrlWhenCodeExists()`. No backticks.
- **Test structure**: Given-When-Then
- **Property-based tests** (jqwik, MARSTECH-847): for pure functions with invariants (parsers,
  validators, generators), in a `*PropertyTest` class next to the unit test. Always pin
  `@Property(seed = ...)` so runs are deterministic; defaults live in
  `src/test/resources/junit-platform.properties`
- **E2E regression suite** (MLS-277, ADR 0007 prerequisite): `src/test/kotlin/fr/marstech/e2e/`, black-box HTTP
  against a RANDOM_PORT app and the embedded MongoDB, profile `e2e` alone: `src/test/resources/application-e2e.properties`
  holds every value it relies on, not `application-test.properties` (FakeS3 in-memory object storage, stand-in
  scripts in `src/test/resources/e2e-bin/` for tesseract/cwebp/caesiumclt, test DB-IP files). It imports no production class except `MtLinkSprayApplication` (`ArchitectureE2eTest`), so a
  refactor cannot rewrite it: a change that breaks it is a behaviour change, not a test to adapt. API keys are
  created through the admin page (`E2eTest.Admin`). `MongoCompatibilityE2eTest` reads documents stored with
  today's `_class` values on a cold context; `QuotaE2eTest` runs with small buckets in its own context.
  A new public route gets a success and an error case there. Field injection in `E2eTest` (port,
  `MongoTemplate`) is the one exception to constructor injection, to keep subclasses free of constructors
- **Architecture rules** (ADR 0007, MLS-276): `ArchitectureTest` checks the hexagonal boundaries with no
  freeze: any violation fails the build. New code goes where the ADR says
- **Modules** (ADR 0008, MLS-23): `mt.link-spray.modules` (env `MODULES`, blank = all) lists the modules an
  instance runs; `config/module/Module` holds the list and its dependency graph. A disabled module's
  `domain.<m>` and `adapter.**.<m>` packages are left out of the scan; a bean elsewhere that uses a
  module's domain needs `@ConditionalOnModule` (checked by `ArchitectureTest`). A new module gets an
  entry in `Module`, with its `dependsOn`
- **NATS** (ADR 0008 step A2, MLS-286): `config/NatsConfig` connects only when
  `mt.link-spray.nats.credentials` (env `MT_LINK_SPRAY_NATS_CREDENTIALS`, the instance's Synadia creds: a file path, or the file
  content itself for DO App Platform, which only injects env vars) is set; `mt.link-spray.nats.url` defaults to `tls://connect.ngs.global`. The connection is made in the
  background with endless retries (startup and `/` never wait on it); shutdown drains it, or closes it while reconnecting. The instance
  registers as one Service API service `sol4` (version = `build.version`, metadata
  `modules=<id>:<contract>,...`, e.g. `apikey:v1,cron:v1`), listed by `$SRV.PING`; never one service per module, each costs 9 of the 100
  subscriptions a Synadia Personal connection allows. A first connect that retried reports `RECONNECTED`, never `CONNECTED`.
  `NatsModuleRegistry.connection()` hands out the connection only while it is `CONNECTED`
- **Cron lease** (ADR 0008 step B, MLS-283): with NATS, `NatsCronCluster` holds key `cron` of the KV bucket
  `sol4-leases` (30 s TTL, created by the app when missing), checked every 10 s by `CronJobService.tick`; only the
  holder schedules, a lost lease cancels every job, NATS down means no holder. Writes publish the job id on
  `sol4.cron.changed.v1`, and the holder re-reads all jobs every 5 min. Without NATS, `LocalCronCluster` always
  holds it. Setting the NATS credentials makes cron depend on Synadia: only worth it once a second instance runs. The Synadia user needs JetStream (stream `KV_sol4-leases`, `$KV.sol4-leases.>`) and pub/sub on
  `sol4.cron.changed.v1`
- **Settings**: a group of `mt.link-spray.*` keys is a `@ConfigurationProperties` data class next to the
  config that uses it, with the defaults in the class; `@Value` is left for single keys in adapters and
  for the S3 keys (required only when `S3Config` is active) and the admin credentials (`@Value` fails
  startup on an unresolved `${...}`, the properties binder would keep it as a literal). The API key header name is
  `API_KEY_HEADER` (`adapter/inbound/web/common`)
- **Logs** (MARSTECH-1024): log identifiers read from the database, not the text a caller sent. `logback-spring.xml`
  escapes the control characters of every `fr.marstech` message (`SingleLineMessageConverter`), so no per-call
  sanitizer; stack traces are not covered. That file is console-only plain text
  (`logging.file.*` and `logging.structured.*` are ignored). Sonar does not know this
  converter: a raw value in a log call still raises S5145 (`kotlinsecurity:`), log an identifier instead
- **Sonar false positives**: a `kotlin:` rule is excluded with `@Suppress("kotlin:Sxxxx")` and its reason; a
  `kotlinsecurity:` one is marked in SonarCloud with its reason
- **DTOs for all API responses** — never return raw entities from controllers
- **Schema-first**: data classes with validation annotations are the contract, not comments
- **ADRs**: architecture decisions live in `docs/adr/` (MADR; create it from the Marstech-Configs
  `project-init` template with the first ADR). Read them before changing a design they cover
- **API versioning**: content negotiation (`Accept: application/json;version=N`, 1.0 by default,
  ADR 0001). A breaking change adds a `version = "2"` method next to the v1 one; URLs never change
- **Spring Security is scoped to `/admin/**` only** (HTTP Basic) — `SecurityConfig` `permitAll()`s everything else. CSRF is enforced on `/admin/**` only: admin forms must use `th:action` so Spring Security injects the token; the public forms (spray, paste, dashboard) carry no token and stay exempt. `SecurityConfig` also sends the Content-Security-Policy on every response (`CONTENT_SECURITY_POLICY`, enforced since MLS-269): a new external origin (CDN, API, image host) must be added there, or the browser blocks it. Any new `@WebMvcTest` must `@Import(SecurityConfig::class)`, otherwise Spring Boot falls back to its default security autoconfig (login form + CSRF) and breaks the test.
- **No inline script or style in templates** (MLS-269, Content-Security-Policy): a page script goes in
  `static/assets/js/pages/<view>.js`, CSS in `static/assets/css/sol4.css`, and a behavior that would be an
  `on*=` handler is a `data-*` attribute handled in `mt-script.js` (`data-copy-input`, `data-copy-key`,
  `data-reload`, `data-no-submit`, `data-confirm`). Build DOM with `textContent`, never `innerHTML`.
  `TemplateCspComplianceTest` fails the build otherwise
- **htmx 4 for server calls from a page** (MLS-289, Marstech standard MARSTECH-977): the form carries
  `hx-get` to a view route next to the page (`GET /<view>/results` on its `View*Controller`) and `hx-target`
  on its own element (htmx 4 does not inherit attributes); the route renders a `th:fragment` of the same page
  template, with the JSON API's validation (request DTO through the `Validator`, or the same service exception)
  and a 400 fragment on error. An upload posts `hx-post` + `hx-encoding="multipart/form-data"` (`POST /ocr/results`)
  and maps every domain error to the fragment with its status (413, 429 + `Retry-After`, 503). htmx 4 swaps every
  status but 204/304, so an error the route leaves to `GlobalRestExceptionHandler` would show its JSON in the page:
  the controller also has `@ExceptionHandler`s rendering the fragment (multipart is resolved lazily for that,
  `spring.servlet.multipart.resolve-lazily`). Headers through `HtmxResponse` (`setReplaceUrl`, `setRetarget`).
  No `hx-on` / `js:` (they need `Function()`, blocked by the CSP); htmx is loaded once in
  `index.html :: html-head` from the `htmx.org` webjar, versionless path (`webjars-locator-lite`). Pages migrated:
  dns, ip (WebRTC check stays JS), sleep, random, ocr (size check before sending stays JS); qr and cron still
  use `fetch()`
- **No Bootstrap, no CDN** (MLS-271): the UI is MarsTech-Skin (`static/assets/skin/`, synced from the
  MarsTech-Skin repo, never edited only here). The Bootstrap class names the markup still uses are
  re-implemented on the Skin tokens in `sol4.css`; a new such class needs a rule there
  (`BootstrapSubsetCoverageTest`). Icons are self-hosted in `static/assets/vendor/bootstrap-icons/`. The
  burger and alert close buttons run from `mt-script.js` (`data-menu-toggle`, `data-dismiss="alert"`).
  Every page wraps its content in one `<main id="main">`, the skip link's target (`TemplateCspComplianceTest`)
- **Request-param validation**: `ValidationConfig` sets `adaptConstraintViolations`, so a `@Validated`
  controller throws `MethodValidationException` (mapped to 400, MLS-244). To reproduce it in a test, use
  `@WebMvcTest` with `@Import(ValidationConfig::class)`: a standalone MockMvc never runs that validation
- **Typed request params**: a typed `@RequestParam` (`Int`, `LocalTime`, ...) that fails to convert is already a 400
  (`GlobalRestExceptionHandler.handleMethodArgumentTypeMismatch`): check that handler before claiming a 500 (MLS-213)
- **Kotlin KDoc comments nest** — never write a literal `/**` sequence inside a `/** ... */` comment body (e.g. avoid `` `/admin/**` ``); it opens a nested comment and causes "Unclosed comment" compile errors. Rephrase instead (e.g. "the /admin path tree").
- **Conventional commits** for all commit messages — append ticket ID and full YouTrack URL on a trailing line when available:
  ```
  feat(shortener): add expiry support

  MLS-142 https://marstech.myjetbrains.com/youtrack/issue/MLS-142
  ```

---

## Terminal Commands

From the project root and using rtk :

```bash
# Build + test
rtk mvn clean verify -f pom.xml

# Run dev: MongoDB from docker-compose.dev.yml (container marstech-mongodb-dev, port 27019), app on :8096
docker compose -f docker-compose.dev.yml up -d
rtk mvn spring-boot:run -f pom.xml -Dspring-boot.run.profiles=dev

# Run tests only
rtk mvn test -f pom.xml
```

---

## External Integrations

- **YouTrack**: project key `MLS` — `https://marstech.myjetbrains.com/youtrack`
- **SonarCloud**: `alkaphreak_marstech-link-spray`
- **Docker Hub**: `alkaphreak/marstech-link-spray`
- **Deploy**: `release.yml` (manual dispatch) pushes Docker Hub `:latest`, then its last step runs
  `doctl apps create-deployment 2d09a478-5b7b-4151-aac6-8fb721bcb442 --force-rebuild --wait`
  (secret `DIGITALOCEAN_ACCESS_TOKEN`, app read/update only). DO has no autodeploy for Docker Hub images,
  and without `--force-rebuild` it reuses the cached `:latest`. Never print `doctl apps spec get`
  unfiltered: env values appear in clear
- **Prod instance**: `apps-s-1vcpu-0.5gb` (512 MB, 1 shared vCPU): time any native or subprocess workload
  with `docker run --cpus=1 --memory=512m` on the prod image before setting its timeout (MLS-252: OpenMP
  threads sized on the host cores made OCR twice as slow). No local Docker daemon: run it on AlkaNaz
  (`sudo -n /usr/local/bin/docker`, Marstech-Configs `llm/instructions/runners.md`), then confirm on prod after
  the release. App Platform cuts a request at about 30 s with a 504 (MLS-253)
- **No virtual threads** (MLS-300): prod has 1 vCPU, so one carrier thread; on Java 25 a virtual thread waiting inside
  a static initializer still pins it and the whole app can hang with no log. Use `Thread.ofPlatform().daemon()`
  (`ArchitectureTest` fails otherwise)
- **Hung instance** (MLS-300): `health_check` only stops the traffic, `liveness_health_check` restarts the instance.
  `.do/deploy.template.yaml` is only read when an app is created: the prod app's own spec is changed separately.
  To find the cause of a hang (never tried yet): `doctl apps console <app id> alkaphreak-marstech-link-spray`, then
  `kill -3 1`, and read the thread dump in `doctl apps logs <app id> --type run`
  (`run_restarted` once it has restarted). The liveness check leaves about
  2 min for it; if hangs come back, remove that check from the prod spec for the time of a capture
- **Check after a release**: one request at a time, a few seconds apart, for the first two minutes (`/api/version`,
  `/actuator/health`, then the pages): never a burst on a cold instance (2026-12-26 outage, MLS-300)
- **Rollback** (never tried): set the image tag of the prod app to the previous `vX.Y.Z` instead of `latest` (App
  Platform settings, or the app spec), which redeploys it; put `latest` back with the next release, otherwise
  `release.yml` redeploys the old image. Images up to `v2.1.1` run on virtual threads: also set the
  `SPRING_THREADS_VIRTUAL_ENABLED=false` variable (it covers the requests, not the five uses hard-coded there). Images up to `v2.1.2` ignore
  `isEnabled` on pastes: those disabled with their API key are readable again (MLS-295). Short links stay disabled with images `v2.1.0`
  to `v2.1.2` only, older ones ignore the flag (MLS-17); these three do not clear `disabledWithKeyAt`, so a link enabled
  then disabled by hand during the rollback would be enabled again by a later "Undo" of its key's content (MLS-304).
  Images up to `v2.1.2` ignore `expiresAt` on pastes too: expired pastes are readable again (MLS-302)
- **Changelog**: move `[Unreleased]` into `[X.Y.Z]` (changelogger skill) and merge it before dispatching
  `release.yml`, which never edits `CHANGELOG.md` (v0.6.6, v0.7.0 and v0.8.0 shipped without a section, MLS-254)
- **Release bump**: choose `release.yml`'s `bump` input by semver from what the release holds, never the
  `patch` default unchecked: any new feature or endpoint `minor` (0.y.z included), fixes only `patch`, a
  breaking API change `major` (rule in Marstech-Configs `llm/shared/context.md`; v0.3.0 added pdf2md)
- **Release ownership**: before dispatching `release.yml`, run `ListAgents`, message every peer session
  that this one owns the release, wait for replies (or 2 min) and check
  `gh run list --workflow release.yml -L 1`. The owner alone triggers, re-runs and cancels: two sessions
  dispatched it 7 s apart, then each cancelled its own run
- **CDN**: sol4.space sits behind DigitalOcean App Platform's own Cloudflare CDN (DNS at DigitalOcean, no
  zone in our Cloudflare account): no purge by URL, only a redeploy clears it. Cache lifetime is set with
  `Cache-Control` (public images: `s-maxage=300` for the CDN, MLS-237)
- **URL Shortener (self)**: `GET https://sol4.space/api/url-shortener/shorten?url={url}` with an `X-Api-Key` header (MLS-292)

---

## Living Documentation

When adding or modifying a feature, update this file:

- Add new controllers/services to the Codebase Map
- Update Critical flows if a new flow is introduced
- Record any new naming conventions or project-specific patterns

---

## Graphify Knowledge Graph

If `graphify-out/` exists at the repo root:

~~~bash
MyGraphify .
/graphify query "find all callers of ShortenerService"
/graphify explain "URL resolution flow"
~~~

---

## Maintaining This File

This file is **living documentation**. Any agent (or human) making changes to the project MUST keep it up to date in the same commit or PR.

| Change type                              | What to update                                                     |
|------------------------------------------|--------------------------------------------------------------------|
| New controller or service                | Add to `## Codebase Map` and `## Critical flows` if flow changes   |
| New external integration                 | Add to `## External Integrations`                                  |
| New naming convention or coding pattern  | Add to `## Key Rules for Agents`                                   |
| New build/run command                    | Add to `## Terminal Commands`                                      |
| Stack version bump (Kotlin, Spring, etc) | Update `## Stack` with new version                                 |
| New AI-exclusion path                    | Add to `## AI Exclusions`                                          |

**Rule**: Never leave this file describing a state that no longer reflects the repository.

---

_Last updated: 2026-11-23 — apikey, paste, signature, document and abuse domains on ports (MLS-276)_

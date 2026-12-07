| POST   | `/api/hash`                  | MD5/SHA digests, form field `text`  |
# Marstech - Link Spray

**Marstech - Link Spray** is a web application that allows you to open multiple URLs with a single click. Follow a few
simple steps to generate a unique link that will open all the specified URLs.

## Badges

[![SonarQube Cloud](https://sonarcloud.io/images/project_badges/sonarcloud-dark.svg)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![SonarQube](https://github.com/alkaphreak/marstech-link-spray/actions/workflows/maven-sonar.yml/badge.svg)](https://github.com/alkaphreak/marstech-link-spray/actions/workflows/maven-sonar.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Bugs](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=bugs)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Code Smells](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=code_smells)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=coverage)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Duplicated Lines (%)](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=duplicated_lines_density)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Lines of Code](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=ncloc)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Reliability Rating](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=reliability_rating)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Security Rating](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=security_rating)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Technical Debt](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=sqale_index)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Maintainability Rating](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=sqale_rating)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=alkaphreak_marstech-link-spray&metric=vulnerabilities)](https://sonarcloud.io/summary/new_code?id=alkaphreak_marstech-link-spray)
[![Docker Image Version](https://img.shields.io/docker/v/alkaphreak/marstech-link-spray/latest?label=Docker%20Hub)](https://hub.docker.com/r/alkaphreak/marstech-link-spray)
[![Docker Pulls](https://img.shields.io/docker/pulls/alkaphreak/marstech-link-spray)](https://hub.docker.com/r/alkaphreak/marstech-link-spray)

[![Deploy to DigitalOcean](https://www.deploytodo.com/do-btn-blue.svg)](https://cloud.digitalocean.com/apps/new?repo=https://github.com/alkaphreak/marstech-link-spray/tree/main&refcode=be389fc15e1a)

New to DigitalOcean? The button above uses a referral link that gives you free credits. See
[Deploy your own copy](#deploy-your-own-copy) for what to prepare.

## Features

- **Link Spray**: Enter multiple URLs and generate a single link to open them all at once.
- **URL Shortener**: Shorten long URLs and resolve short codes back to their original targets.
- **Paste Service**: Create, retrieve, and password-protect text pastes with syntax highlighting support.
- **Dashboard**: Manage collections of links and pastes via a personal dashboard.
- **Abuse Reporting**: Report abusive or malicious links directly from the interface.
- **Random Number Generator**: Generate random numbers within a configurable range via API.
- **UUID Generator**: Generate random UUIDs via API.
- **Random ID Cache**: Pre-generated ID cache for high-throughput short link creation.
- **Cron Jobs**: Schedule HTTP health pings per API key, with run history and an alert mail after repeated failures; page `/cron` lists a key's jobs, their runs, and pauses or resumes them.
- **Mail Notifications**: Email notification support via configurable SMTP settings.
- **Actuator**: Health check and endpoint mapping exposed via Spring Actuator.

## Technologies used

| Technology                  | Version        |
|-----------------------------|----------------|
| Kotlin                      | 2.3.21         |
| Java                        | 21 (Temurin)   |
| Spring Boot                 | 3.5.14         |
| Spring WebMVC               | (via Boot)     |
| Spring Data MongoDB         | (via Boot)     |
| Spring Security Crypto      | (via Boot)     |
| Spring Boot Actuator        | (via Boot)     |
| Thymeleaf                   | (via Boot)     |
| MarsTech-Skin               | (frontend)     |
| Maven                       | Build tool     |
| MongoDB                     | Database       |
| Docker                      | Dev/test       |
| JUnit 5 / Mockito           | Testing        |
| Flapdoodle Embed Mongo      | 4.21.0 (tests) |
| Apache Commons Lang3        | 3.20.0         |
| Apache Commons Collections4 | 4.4            |
| Jackson Kotlin Module       | 2.20.0         |
| Kotlinx Coroutines          | 1.10.2         |
| JReleaser                   | Releases       |

## Project Structure

```
src/main/kotlin/fr/marstech/mtlinkspray/
├── conf/           # Configuration classes and event handlers
├── controller/
│   ├── api/        # REST API endpoints
│   │   ├── CronJobApiController.kt
│   │   ├── DashboardApiController.kt
│   │   ├── PasteApiController.kt
│   │   ├── RandomNumberApiController.kt
│   │   ├── RootApiController.kt
│   │   ├── ShortenerApiController.kt
│   │   ├── SprayApiController.kt
│   │   └── UuidApiController.kt
│   └── view/       # Thymeleaf view controllers
│       ├── DashboardViewController.kt
│       ├── PasteViewController.kt
│       ├── UrlRedirectController.kt
│       ├── ViewAbuseController.kt
│       ├── ViewRootController.kt
│       ├── ViewShortenerController.kt
│       ├── ViewSprayController.kt
│       └── ViewUuidController.kt
├── dto/            # Data Transfer Objects
├── entity/         # MongoDB document entities
├── enums/          # Enumerations
├── exception/      # Custom exceptions
├── objects/        # Shared objects and constants
├── repository/     # Spring Data MongoDB repositories
├── service/        # Business logic interfaces and implementations
├── utils/          # Utility classes
└── validation/     # Custom validation annotations and validators
```

## API Endpoints

| Method | Path                         | Description                         |
|--------|------------------------------|-------------------------------------|
| GET    | `/api/version`               | Returns current application version |
| GET    | `/api/spray`                 | Generate a Link Spray URL           |
| GET    | `/api/url-shortener/shorten` | Shorten a URL                       |
| POST   | `/api/url-shortener`         | Shorten a URL (JSON, 201 Created)   |
| GET    | `/api/paste/{pasteId}`       | Retrieve a paste                    |
| POST   | `/api/paste`                 | Create a new paste                  |
| GET    | `/api/dashboard/{id}`        | Get a dashboard by ID               |
| POST   | `/api/dashboard`             | Create a new dashboard              |
| PUT    | `/api/dashboard/{id}`        | Update an existing dashboard        |
| GET    | `/api/random`                | Generate a random number            |
| GET    | `/api/uuid`                  | Generate a random UUID              |
| POST   | `/api/md2pdf`                | Markdown body to PDF (`X-Api-Key`)  |
| POST   | `/api/pdf2md`                | PDF body to Markdown (`X-Api-Key`)  |
| POST   | `/api/cron/jobs`             | Create a cron job (201 Created)     |
| GET    | `/api/cron/jobs`             | List the key's cron jobs            |
| GET    | `/api/cron/jobs/{id}`        | Get a cron job                      |
| PUT    | `/api/cron/jobs/{id}`        | Replace a cron job                  |
| DELETE | `/api/cron/jobs/{id}`        | Delete a cron job and its runs      |
| GET    | `/api/cron/jobs/{id}/runs`   | Run history, newest first (`limit`) |
| POST   | `/api/checklists/templates`  | Create a checklist template         |
| GET    | `/api/checklists/templates`  | List the key's templates (paged)    |
| GET    | `/api/checklists/templates/{id}` | Get a template                  |
| PUT    | `/api/checklists/templates/{id}` | Replace a template (`version`)  |
| DELETE | `/api/checklists/templates/{id}` | Delete a template               |
| POST   | `/api/checklists/instances`  | Start a checklist from a template   |
| GET    | `/api/checklists/instances`  | List instances (paged, filters)     |
| GET    | `/api/checklists/instances/{id}` | Get an instance and its progress |
| DELETE | `/api/checklists/instances/{id}` | Delete an instance              |
| PATCH  | `/api/checklists/instances/{id}/items/{itemId}` | Set an item's status |
| GET    | `/{shortUrlUid}`             | Redirect to the target URL          |

Creating a short link, a shortened spray, a paste or a dashboard needs an `X-Api-Key` header (MLS-292); in the
browser, the `/api-key` page stores the key in a cookie that the site's forms send.

The `/api/cron/jobs` endpoints need an `X-Api-Key` header: each job belongs to that key's namespace. A job
calls a public http(s) URL on a Spring cron schedule (6 fields, UTC, at most once a minute) and sends one alert
mail after `failureThreshold` consecutive failures (MLS-220, ADR 0003). Headers are stored and returned in clear,
a disabled key pauses its jobs, and a job due during a deploy can run twice: keep job calls idempotent.

The `/api/checklists` endpoints need an `X-Api-Key` header too (MLS-222, ADR 0005). An instance copies its
template's items when it starts; editing or deleting the template never changes it. Item statuses are `TODO`,
`DONE` and `SKIPPED`, and `progressPercent` is `DONE / (total - SKIPPED)`. A `PUT` on a template sends the
`version` it read: a stale one answers 409. Lists take `page` (from 0) and `size` (1-100, default 20), newest
first; a page shorter than `size` is the last. Limits: 50 templates and 500 instances per key, 200 items per list.

## SDK Version Management

This project uses [SDKMan](https://sdkman.io/) to manage SDK versions consistently across environments.
A `.sdkmanrc` file at the project root pins the exact versions used:

```properties
java=25.0.5.1+2-tem
maven=3.10.2
kotlin=2.5.0
springboot=4.2.0
```

### Enable automatic SDK switching

1. Install SDKMan if not already installed:
    ```bash
    curl -s "https://get.sdkman.io" | bash
    source "$HOME/.sdkman/bin/sdkman-init.sh"
    ```

2. Enable auto-env switching in `~/.sdkman/etc/config`:
    ```properties
    sdkman_auto_env=true
    ```

3. SDKMan will automatically switch to the correct SDK versions when entering the project directory:
    ```bash
    cd marstech-link-spray
    # SDKMan applies .sdkmanrc automatically
    java -version  # Should show Java 25 (Temurin)
    ```

4. To apply manually without auto-env:
    ```bash
    sdk env install  # Install all versions declared in .sdkmanrc
    sdk env          # Apply versions for current session
    ```

See [docs/setup-guide.md](docs/setup-guide.md) for full environment setup instructions.

## Installation

1. Clone the repository:
    ```bash
    git clone https://github.com/alkaphreak/marstech-link-spray.git
    ```

2. Configure MongoDB:
    - Ensure that MongoDB is installed and running on your machine or set up a MongoDB instance using Docker, or on a
      cloud platform, a [MongoDB Atlas free tier is available](https://www.mongodb.com/pricing).
    - Set the `MONGODB_URI_LINK_SPRAY` environment variable with the connection URI to your MongoDB database. For
      example:
        ```sh
        # On Linux/macOS, in ~/.profile or ~/.bash_profile or ...
        export MONGODB_URI_LINK_SPRAY="mongodb://localhost:27017/mydatabase"
        ```
    - Reload your shell configuration file (e.g., `~/.profile` or `~/.bash_profile`):
        ```sh
        source ~/.profile
        ```    
    - You can also need this command to avoid restarting your Mac:
        ```sh
        launchctl setenv MONGODB_URI_LINK_SPRAY "$MONGODB_URI_LINK_SPRAY"
        ```
    - Alternatively, you can set the `MONGODB_URI_LINK_SPRAY` property in the `application.properties` file.
    - You may be forced to restart your IDE to take into account the new environment variable.

3. Build and run the application:
    ```bash
    mvn clean install
    mvn spring-boot:run
    ```

4. Access the application in your browser, by default at:
    ```
    http://localhost:8096
    ```

## Deploy your own copy

The **Deploy to DigitalOcean** button creates an App Platform app from the published Docker Hub image
(`alkaphreak/marstech-link-spray:latest`) using [`.do/deploy.template.yaml`](.do/deploy.template.yaml), on the
smallest instance (512 MB). App Platform asks for these values at creation:

| Variable                                                 | What to provide                                        |
|----------------------------------------------------------|--------------------------------------------------------|
| `MONGODB_URI_LINK_SPRAY`                                 | MongoDB URI: MongoDB Atlas or DigitalOcean managed (1) |
| `LINK_SPRAY_ADMIN_USERNAME`, `LINK_SPRAY_ADMIN_PASSWORD` | Credentials for the admin pages                        |

(1) App Platform has no MongoDB dev database.

Image storage and mail notifications are optional: add their variables later in the app's **Settings >
Environment Variables**, which redeploys it.

| Optional feature (`LINK_SPRAY_` prefix omitted) | Variables                                                                                                  | Without them                |
|-------------------------------------------------|------------------------------------------------------------------------------------------------------------|-----------------------------|
| Image storage (DigitalOcean Spaces)             | `DO_SPACES_ENDPOINT`, `_ACCESS_KEY`, `_SECRET_KEY`, `_BUCKET`                                              | Image API answers 503       |
| Mail notifications (abuse reports, cron alerts) | `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS`, `SENDER`, `RECEIVER` | Reports saved, no mail sent |

The Spaces endpoint and keys go together: an endpoint without keys stops the app at startup. Mail is enabled by
`SMTP_USER`: an SMTP relay without authentication is not supported. The app logs a warning at startup for each
disabled feature. It does not redeploy itself on new releases: trigger a
redeploy (with "force rebuild") to pull the latest image.

## Configuration

The application can be configured through the `application.properties` file or environment variables.

| Property / Variable                      | Description                            | Default              |
|------------------------------------------|----------------------------------------|----------------------|
| `MONGODB_URI_LINK_SPRAY`                 | MongoDB connection URI (prod profile)  | -                    |
| `LINK_SPRAY_ADMIN_USERNAME`              | Admin Basic-auth user (required)       | -                    |
| `LINK_SPRAY_ADMIN_PASSWORD`              | Admin Basic-auth password (required)   | -                    |
| `LINK_SPRAY_DO_SPACES_ENDPOINT`          | DO Spaces endpoint (optional)          | -                    |
| `LINK_SPRAY_DO_SPACES_ACCESS_KEY`        | DO Spaces access key (optional)        | -                    |
| `LINK_SPRAY_DO_SPACES_SECRET_KEY`        | DO Spaces secret key (optional)        | -                    |
| `LINK_SPRAY_DO_SPACES_REGION`            | DO Spaces region                       | `tor1`               |
| `LINK_SPRAY_DO_SPACES_BUCKET`            | DO Spaces bucket for images            | `mt-mls-img-storage` |
| `server.port`                            | HTTP server port                       | `8096`               |
| `mt.link-spray.protocol`                 | Public protocol (http/https)           | `http`               |
| `mt.link-spray.host`                     | Public hostname                        | `localhost`          |
| `mt.link-spray.port`                     | Public port                            | `${server.port}`     |
| `mt.link-spray.random-id.charset`        | Character set for random ID generation | alphanumeric         |
| `mt.link-spray.random-id.length`         | Length of generated short IDs          | `5`                  |
| `mt.link-spray.random-id.cache.enabled`  | Enable pre-generated ID cache          | `true`               |
| `mt.link-spray.random-id.cache.depth`    | Number of IDs to pre-generate in cache | `100`                |
| `mt.link-spray.random-id.cache.treshold` | Threshold to trigger cache refill      | `10`                 |
| `LINK_SPRAY_SMTP_HOST`                   | SMTP server host                       | `mailtrap.io`        |
| `LINK_SPRAY_SMTP_PORT`                   | SMTP server port                       | `2525`               |
| `LINK_SPRAY_SMTP_USER`                   | SMTP username (empty: mail disabled)   | -                    |
| `LINK_SPRAY_SMTP_PASSWORD`               | SMTP password                          | -                    |
| `LINK_SPRAY_SMTP_AUTH`                   | Enable SMTP authentication             | `false`              |
| `LINK_SPRAY_SMTP_STARTTLS`               | Enable STARTTLS                        | `false`              |
| `LINK_SPRAY_SENDER`                      | Notification sender email address      | `sender@localhost`   |
| `LINK_SPRAY_RECEIVER`                    | Notification receiver email address    | `receiver@localhost` |

### Spring Profiles

| Profile | MongoDB URI                  | Notes                     |
|---------|------------------------------|---------------------------|
| `dev`   | `localhost:27017`            | Local development         |
| `test`  | `localhost:27018` (embedded) | Integration tests         |
| `prod`  | `${MONGODB_URI_LINK_SPRAY}`  | Production (env variable) |

## Usage

1. Enter the URLs you want to open, one per line, in the text field.
2. Click the "Generate URL" button.
3. Use the generated link to open all the URLs with a single click.

## Performance

A simple test to retrieve 10 000 ids with and without the cache.

- With cache: 473ms
- Without cache: 11 327 ms
- Difference: 10 854 ms
- Test range: 10 000
- Cache depth: 100
- Cache treshold: 10

## Test containers

If you experience a message like this:

> Reuse was requested, but the environment does not support the reuse of containers
> To enable reuse of containers, you must set 'testcontainers.reuse.enable=true' in a file located at $
> HOME/.testcontainers.properties

Run this in shell or do it manually:

```shell
echo "testcontainers.reuse.enable=true" >> $HOME/.testcontainers.properties
```

## Releases

This project uses **JReleaser** for automated, professional releases. Current version: **0.2.0**

### Quick Release
1. Go to GitHub Actions → "Release" workflow
2. Click "Run workflow" and select bump type (`patch`, `minor`, or `major`)
3. Automated release with changelog and artifacts

See [RELEASE.md](RELEASE.md) for detailed release documentation.

## Docker

The application is available as a multi-arch Docker image (`linux/amd64`, `linux/arm64`) on Docker Hub.

- Docker Hub repository: https://hub.docker.com/r/alkaphreak/marstech-link-spray
- All tags and versions: https://hub.docker.com/r/alkaphreak/marstech-link-spray/tags

### Pull and run

```bash
# Pull latest
docker pull alkaphreak/marstech-link-spray:latest

# Pull a specific version
docker pull alkaphreak/marstech-link-spray:v0.2.0

# Run (replace with your MongoDB URI)
docker run -d \
  --name marstech-link-spray \
  --restart unless-stopped \
  -p 8096:8096 \
  -e MONGODB_URI_LINK_SPRAY="mongodb://your-mongo-host:27017/linkspray" \
  alkaphreak/marstech-link-spray:latest
```

## Contributing

Contributions are welcome! To contribute:

1. Fork the project.
2. Create a branch for your feature (`git checkout -b feature/AmazingFeature`).
3. Commit your changes (`git commit -m 'Add some AmazingFeature'`).
4. Push your branch (`git push origin feature/AmazingFeature`).
5. Open a Pull Request.

## License

This project is licensed under the MIT License. See the [LICENSE](LICENSE) file for details.

## Authors

- **Stéphane ROBIN** - *Creator* - [Link](https://linktr.ee/StephaneRobinJob)

---

\© 2024 Marstech. All rights reserved.

---

## Hi there

Here is my Linktree: https://linktr.ee/StephaneRobinJob

Here is my referral link on DigitalOcean: https://m.do.co/c/be389fc15e1a

Get $200 in free DigitalOcean credits to deploy your next project! Perfect for developers starting their cloud journey.

[![DigitalOcean Referral Badge](https://web-platforms.sfo2.cdn.digitaloceanspaces.com/WWW/Badge%201.svg)](https://www.digitalocean.com/?refcode=be389fc15e1a&utm_campaign=Referral_Invite&utm_medium=Referral_Program&utm_source=badge)

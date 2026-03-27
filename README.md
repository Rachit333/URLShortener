# URL Shortener API

A production-deployed URL shortener REST API built with Spring Boot. Shortens URLs into 6-character Base62 codes with support for custom slugs, password-protected links, expiry, and per-user analytics.

**Live at:** `snip.rachit.site` &nbsp;|&nbsp; **Package:** `com.spidlily.urlshortener`

---

## Tech Stack

| Concern | Tool |
|---|---|
| Framework | Spring Boot |
| Security | Spring Security (stateless JWT) |
| ORM | Spring Data JPA (Hibernate) |
| Cache / Sessions | Redis (Lettuce) |
| Rate Limiting | Bucket4j distributed |
| HTML Scraping | Jsoup |

---

## API Reference

### Auth — `/auth`

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/auth/register` | — | Register; returns `{ token, refreshToken }` |
| `POST` | `/auth/login` | — | Login; returns `{ token, refreshToken }` |
| `POST` | `/auth/refresh` | — | Rotate refresh token |
| `POST` | `/auth/logout` | — | Invalidate refresh token |
| `PUT` | `/auth/password` | Bearer | Change password |
| `DELETE` | `/auth/account` | Bearer | Delete account and all URLs |

### URLs

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/shorten` | Bearer | Create a short URL |
| `GET` | `/urls` | Bearer | List own URLs (paginated, searchable) |
| `GET` | `/{shortCode}/stats` | Bearer | URL stats |
| `GET` | `/{shortCode}/analytics` | Bearer | Click analytics |
| `PATCH` | `/{shortCode}` | Bearer | Update URL properties |
| `PATCH` | `/{shortCode}/deactivate` | Bearer | Deactivate a URL |
| `DELETE` | `/{shortCode}` | Bearer | Delete a URL |
| `GET` | `/{shortCode}` | — | Redirect to frontend |
| `GET` | `/{shortCode}/resolve` | — | Resolve short code → original URL |
| `GET` | `/preview?url=...` | — | Fetch OG metadata for any URL |

#### `POST /shorten` — Request Body

```json
{
  "url": "https://example.com/very-long-path",
  "expirable": false,
  "expiresAt": "2026-12-31T23:59:59+05:30",
  "passwordProtected": false,
  "password": null,
  "customSlug": "my-link"
}
```

- `url` — must start with `http://` or `https://`
- `customSlug` — optional; `3–32` chars, letters/numbers/hyphens; stored lowercase
- `expiresAt` — optional; must be timezone-aware ISO 8601, in the future, within 365 days

**Response:** `{ "shortCode": "aB3dEf" }`

Duplicate URLs for the same user return the existing short code without creating a new record.

---

## Key Features

### Short Code Generation
SHA-256 hash of `url + userId` → Base62 → 6-character sliding window. Collisions advance the window by 1. Custom slugs are validated against a reserved-word blocklist (`api`, `auth`, `admin`, `dashboard`, etc.).

### Caching
URL resolutions are cached in Redis with TTL equal to either `url.cache.ttl.minutes` (non-expiring links) or the remaining time until expiry. Password verification runs against the cached hash — no extra DB round trip.

### Click Tracking
Clicks increment a Redis counter atomically. A `ClickEvent` record (device, browser, referrer, timestamp) is written to the DB asynchronously. A scheduled job flushes Redis counters to the DB `click_count` column every 60 seconds.

### Rate Limiting (Bucket4j + Redis)

| Route | Keyed by |
|---|---|
| `POST /auth/register` | Client IP |
| `POST /auth/login` | Client IP |
| `POST /shorten` | Authenticated username |
| `GET /{shortCode}/resolve` | Client IP |

Limits are fully configurable via `rate-limit.*` properties.

### Security
- **JWT** (HS256): stateless access tokens + Redis-backed refresh tokens with single-use rotation.
- **Login lockout**: configurable max attempts + lockout duration, tracked per username in Redis.
- **BCrypt**: used for both account passwords and URL link passwords.
- **SSRF prevention**: URL inputs are validated against private/loopback IP ranges and DNS-resolved before use.

### Redis Circuit Breaker
A custom in-memory circuit breaker (`CLOSED → OPEN → HALF_OPEN`) protects URL resolution cache calls. When open, the service falls back to direct DB reads. Thresholds: 5 failures to open, 2 successes to close, 30s recovery window.

---

## Configuration

```properties
jwt.secret=
jwt.expiration=                          # ms
jwt.refresh-expiration=                  # ms

url.expiry.minutes=
url.expiry.max-days=365
url.cache.ttl.minutes=

app.frontend.url=

rate-limit.register.requests=
rate-limit.register.hours=
rate-limit.login.requests=
rate-limit.login.hours=
rate-limit.shorten.requests=
rate-limit.shorten.hours=
rate-limit.resolve.requests=
rate-limit.resolve.minutes=
rate-limit.lockout.max-attempts=
rate-limit.lockout.minutes=
```

---

## Known Limitations

- **No geo-IP analytics** — `country` and `city` fields exist in the schema but are always `null`.
- **No access token blacklisting** — stolen access tokens remain valid until expiry; only refresh tokens can be invalidated.
- **In-memory circuit breaker** — state is not shared across instances and resets on restart.

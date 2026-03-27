# URL Shortener — Full Technical Documentation

> **Package root:** `com.spidlily.urlshortener`

> **Production domain:** `snip.rachit.site`

> **Framework:** Spring Boot · Spring Security · Spring Data JPA · Spring Data Redis

---

## Table of Contents

1. [Project Overview](#1-project-overview)
2. [Technology Stack](#2-technology-stack)
3. [Package Structure](#3-package-structure)
4. [Data Model](#4-data-model)
5. [API Reference](#5-api-reference)
6. [Authentication & Security](#6-authentication--security)
7. [URL Shortening Logic](#7-url-shortening-logic)
8. [Caching Strategy](#8-caching-strategy)
9. [Click Tracking & Analytics](#9-click-tracking--analytics)
10. [Rate Limiting](#10-rate-limiting)
11. [Redis Circuit Breaker](#11-redis-circuit-breaker)
12. [URL Safety Validation](#12-url-safety-validation)
13. [URL Preview Service](#13-url-preview-service)
14. [Redis Key Schema](#14-redis-key-schema)
15. [Configuration Properties](#15-configuration-properties)
16. [Exception Handling](#16-exception-handling)
17. [Design Notes & Known Gaps](#17-design-notes--known-gaps)

---

## 1. Project Overview

This is a production-deployed URL shortener REST API. It shortens long URLs into 6-character Base62 codes, supports custom slugs, password-protected links, expiring links, per-user analytics, and a link-preview scraper. The entire backend is stateless — sessions are replaced by JWT access tokens and Redis-backed refresh tokens.

The application entry point is `UrlShortenerApplication`, which enables `@EnableScheduling` (for periodic click-count flushing) and `@EnableAsync` (for non-blocking click event recording).

---

## 2. Technology Stack

| Concern | Library / Tool |
|---|---|
| Framework | Spring Boot |
| Security | Spring Security (stateless, JWT) |
| ORM | Spring Data JPA (Hibernate) |
| Database | Relational DB (JPA entity mappings; exact dialect not in source) |
| Cache / Session store | Redis via `spring-data-redis` (Lettuce driver) |
| JWT | `io.jsonwebtoken` (jjwt), HMAC-SHA256 |
| Rate limiting | Bucket4j distributed, `LettuceBasedProxyManager` |
| HTML scraping | Jsoup |
| JSON | Jackson with `JavaTimeModule` (ISO 8601 dates, no timestamps) |
| Boilerplate reduction | Lombok (`@Getter`, `@Setter`, `@Builder`, etc.) |
| Validation | Jakarta Bean Validation (`@NotBlank`, `@Pattern`) |

---

## 3. Package Structure

```
com.spidlily.urlshortener/
├── UrlShortenerApplication.java       Entry point
├── circuitbreaker/
│   └── RedisCircuitBreaker.java       Custom in-memory circuit breaker for Redis
├── config/
│   ├── AppConfig.java                 ObjectMapper + BCryptPasswordEncoder beans
│   └── SecurityConfig.java            Security filter chain, CORS config
├── controller/
│   ├── AuthController.java            /auth/** endpoints
│   ├── PreviewController.java         /preview endpoint
│   └── UrlController.java             All URL CRUD + resolve + analytics
├── dto/
│   ├── AnalyticsResponse.java         Analytics response payload
│   ├── AuthRequest.java               Login/register request
│   ├── CachedUrl.java                 Redis-cached URL state
│   ├── ChangePasswordRequest.java     Change password request
│   ├── CreateShortUrlRequest.java     URL creation request with validation
│   ├── RefreshTokenRequest.java       Refresh/logout request
│   ├── UpdateUrlRequest.java          PATCH URL request
│   └── UrlStatsResponse.java          URL stats payload
├── entity/
│   ├── ClickEvent.java                Click event record (with DB indexes)
│   ├── Url.java                       Shortened URL entity
│   └── User.java                      User entity
├── exception/
│   ├── GlobalExceptionHandler.java    @RestControllerAdvice catch-all
│   └── [11 custom exception classes]
├── filter/
│   ├── JwtFilter.java                 JWT validation + SecurityContext population
│   └── RateLimitFilter.java           Route-aware rate limit enforcement
├── repository/
│   ├── ClickEventRepository.java      Analytics queries
│   ├── UrlRepository.java             URL CRUD + bulk operations
│   └── UserRepository.java            User lookup
├── service/
│   ├── AnalyticsService.java          Scheduled Redis→DB click count flush
│   ├── AuthService.java               Register, login, refresh, logout, delete
│   ├── ClickEventService.java         Async click recording + analytics
│   ├── PreviewService.java            OG tag scraping with Redis cache
│   ├── RateLimitService.java          Bucket4j bucket management
│   ├── UrlService.java                Core URL logic (create/resolve/update/delete)
│   └── UserDetailsServiceImpl.java    Spring Security UserDetailsService
├── util/
│   ├── ExpiryParser.java              ISO 8601 timezone-aware expiry parser
│   └── JwtUtil.java                   JWT generation + validation
└── validator/
    └── UrlSafetyValidator.java        SSRF-prevention validator
```

---

## 4. Data Model

### `users` table

| Column | Type | Constraints |
|---|---|---|
| `id` | BIGINT | PK, auto-generated |
| `username` | VARCHAR | UNIQUE, NOT NULL |
| `password` | VARCHAR | NOT NULL (BCrypt hash) |

The `User` entity has a `@OneToMany` to `Url` with `CascadeType.ALL` and `orphanRemoval = true`. Deleting a user cascades to all their URLs. The `urls` list is annotated `@JsonIgnore` to prevent serialization in responses.

### `urls` table

| Column | Type | Constraints |
|---|---|---|
| `id` | BIGINT | PK, auto-generated |
| `user_id` | BIGINT | FK → users.id, NOT NULL, LAZY loaded |
| `original_url` | TEXT | NOT NULL |
| `short_code` | VARCHAR(255) | UNIQUE, NOT NULL |
| `is_expirable` | BOOLEAN | NOT NULL |
| `is_active` | BOOLEAN | NOT NULL |
| `password_protected` | BOOLEAN | |
| `password_hash` | VARCHAR | BCrypt hash, nullable |
| `click_count` | BIGINT | |
| `expires_at` | TIMESTAMP | nullable |
| `created_at` | TIMESTAMP | |

### `click_events` table

| Column | Type | Notes |
|---|---|---|
| `id` | BIGINT | PK |
| `short_code` | VARCHAR | Indexed (`idx_click_events_short_code`) |
| `clicked_at` | TIMESTAMP | NOT NULL, Indexed (`idx_click_events_clicked_at`) |
| `referrer` | TEXT | HTTP Referer header |
| `device_type` | VARCHAR(50) | `Mobile`, `Tablet`, or `Desktop` |
| `browser` | VARCHAR(100) | Detected from User-Agent |
| `country` | VARCHAR(100) | Always `null` — not implemented |
| `city` | VARCHAR(100) | Always `null` — not implemented |

> **Note:** The `country` and `city` columns exist in the schema and entity but are always persisted as `null`. No geo-IP lookup is implemented.

---

## 5. API Reference

### Authentication (`/auth`)

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/auth/register` | None | Register new user, returns token pair |
| `POST` | `/auth/login` | None | Login, returns token pair |
| `POST` | `/auth/refresh` | None | Rotate refresh token, returns new token pair |
| `POST` | `/auth/logout` | None | Invalidate refresh token |
| `PUT` | `/auth/password` | Bearer | Change password; invalidates all refresh tokens |
| `DELETE` | `/auth/account` | Bearer | Delete account and all associated data |

**Register / Login response:**
```json
{ "token": "<access_jwt>", "refreshToken": "<refresh_jwt>" }
```

**Refresh request body:**
```json
{ "refreshToken": "<refresh_jwt>" }
```

**Change password request body:**
```json
{ "currentPassword": "...", "newPassword": "..." }
```

---

### URL Operations

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/shorten` | Bearer | Create a short URL |
| `GET` | `/urls` | Bearer | List own URLs (paginated, searchable) |
| `GET` | `/{shortCode}/stats` | Bearer | Get stats for one URL |
| `GET` | `/{shortCode}/analytics` | Bearer | Get click analytics for one URL |
| `PATCH` | `/{shortCode}` | Bearer | Update URL properties |
| `PATCH` | `/{shortCode}/deactivate` | Bearer | Deactivate a URL |
| `DELETE` | `/{shortCode}` | Bearer | Permanently delete a URL |
| `GET` | `/{shortCode}` | None | Browser redirect to `${app.frontend.url}/{shortCode}` |
| `GET` | `/{shortCode}/resolve` | None | Resolve short code to original URL |
| `GET` | `/preview` | None | Fetch OG metadata for a given URL |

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

| Field | Validation |
|---|---|
| `url` | `@NotBlank`; must match `^(http\|https)://.*$` |
| `customSlug` | Optional; `^[a-zA-Z0-9-]{3,32}$` — 3–32 chars, letters/numbers/hyphens |
| `expiresAt` | Optional; timezone-aware ISO 8601 (e.g. `2026-03-25T18:00:00Z`). Bare `LocalDateTime` strings are rejected. Must be in the future and within `url.expiry.max-days` (default 365). |

**Response:** `{ "shortCode": "aB3dEf" }`

If the same `originalUrl` already exists for the user, the existing `shortCode` is returned without creating a duplicate.

#### `GET /urls` — Query Parameters

| Param | Default | Notes |
|---|---|---|
| `page` | `0` | Zero-indexed |
| `size` | `20` | |
| `search` | — | Case-insensitive LIKE match on `originalUrl` |
| `sortBy` | `createdAt` | Allowed: `createdAt`, `clickCount`, `expiresAt`, `shortCode`, `originalUrl` |
| `sortDir` | `desc` | `asc` or `desc` |

Any `sortBy` value not in the allowed set silently falls back to `createdAt`.

#### `GET /{shortCode}/resolve`

Accepted headers:

| Header | Purpose |
|---|---|
| `X-URL-Password` | Password for password-protected links |
| `User-Agent` | Device/browser detection for analytics |
| `Referer` | Referrer tracking for analytics |

Response: `{ "originalUrl": "https://..." }`

Possible error responses: `401 Password required`, `401 Invalid password`, `404 Not found`, `410 Expired`, `410 Inactive`.

#### `GET /{shortCode}` — Redirect Behavior

This endpoint does **not** resolve the short code. It issues an HTTP redirect to `${app.frontend.url}/{shortCode}`. The frontend is then expected to call `/{shortCode}/resolve`. This design offloads resolution to the client-side application.

#### `GET /preview?url=https://...`

Returns OG metadata for any URL:
```json
{
  "title": "Page title",
  "description": "Meta description",
  "image": "https://example.com/og-image.png",
  "favicon": "https://example.com/favicon.ico"
}
```

The URL is safety-validated (SSRF check) before fetching. Results are cached in Redis for 24 hours.

---

## 6. Authentication & Security

### Filter Chain Order

```
Request
  │
  ├─ JwtFilter          (runs before UsernamePasswordAuthenticationFilter)
  │    Validates Bearer token → populates SecurityContext
  │
  └─ RateLimitFilter    (runs after JwtFilter)
       Uses SecurityContext to get userId for shorten limit
```

### JWT

- **Algorithm:** HMAC-SHA256 (`HS256`)
- **Access token:** short-lived, expiry from `${jwt.expiration}` (milliseconds)
- **Refresh token:** longer-lived, expiry from `${jwt.refresh-expiration}` (milliseconds)
- Both tokens are plain JWTs with `sub` = username; there is no role or claims beyond that.

### JwtFilter Behavior

- Extracts `Authorization: Bearer <token>` header.
- If the token is structurally invalid or expired, responds immediately with `401 {"error": "Invalid or expired token"}` — does not continue the filter chain.
- If the username from the token cannot be found in the database, also responds with `401`.
- If the SecurityContext already has an authentication object, token processing is skipped (idempotency).

### Refresh Token Rotation

Refresh tokens are stored in Redis as:
```
refresh:{username}:{token}  →  {username}   (TTL = refreshExpiration seconds)
```

The `refresh` endpoint uses Redis `GETDEL` (atomic read + delete). This means:
- A refresh token can only be used **once**. Each use produces a completely new access + refresh token pair.
- Replay attacks are blocked: a reused token will find no key in Redis.

### Login Lockout

Failed login attempts are tracked in Redis per username:
- `attempts:{username}` — incremented on each `BadCredentialsException`, TTL reset to `lockoutMinutes` on each increment.
- When attempts reach `maxAttempts`, the attempts key is deleted and a `lockout:{username}` key is set for `lockoutMinutes`.
- Any login attempt while `lockout:{username}` exists returns `423 Locked` with remaining TTL in seconds.
- Successful login clears the `attempts:{username}` key.

### CORS Configuration

Allowed origins (using `setAllowedOriginPatterns`):
- `http://localhost:*` (any port — for development)
- `https://*.rachit.site`
- `https://snip.rachit.site`

Allowed methods: `GET`, `POST`, `PATCH`, `DELETE`, `OPTIONS`.
`OPTIONS` requests on all paths are unconditionally permitted in Spring Security before authentication runs.

`allowCredentials` is `false` — cookies are not used.

### Password Security

- User account passwords: BCrypt via `BCryptPasswordEncoder`.
- URL link passwords: also BCrypt-hashed before storage. Password verification uses `passwordEncoder.matches()`.

---

## 7. URL Shortening Logic

### Short Code Generation (Auto)

The algorithm in `UrlService.generateHash()` + `createShortUrl()`:

1. Compute `SHA-256(originalUrl + ":" + userId)`.
2. Interpret the raw hash bytes as a positive `BigInteger`.
3. Convert to Base62 (`abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789`).
4. Take a **6-character sliding window** starting at offset 0. If that substring is already taken in the database, advance the offset by 1 and retry.
5. The window can slide up to `(hash_length - 6)` times before giving up with a `RuntimeException`.
6. Concurrent collision during insert is handled: `@Transactional(noRollbackFor = DataIntegrityViolationException.class)` allows the transaction to survive a DB unique constraint violation, then tries the next offset.

### Custom Slugs

- Input is lowercased before use.
- Must match `^[a-zA-Z0-9-]{3,32}$` (validated at DTO level).
- Checked against a hardcoded reserved-word set: `{"api", "auth", "admin", "dashboard", "static", "shorten", "urls", "preview", "resolve", "deactivate"}`.
- Checked for existence in the DB (`existsByShortCode`).

### Deduplication

Before generating any code, the service checks `findByOriginalUrlAndUserId(originalUrl, userId)`. If a record already exists, the existing `shortCode` is returned immediately. A race-condition path also handles the case where two concurrent requests for the same URL both pass the initial check — the DB unique constraint on `(user_id, original_url)` (implied by `uq_user_original_url`) catches it, and the loser resolves to the winner's shortCode.

### Expiry Logic

Priority (from highest to lowest):

1. `expiresAt` field is provided → parsed via `ExpiryParser` (must be timezone-aware ISO 8601, must be in the future, must be ≤ `url.expiry.max-days` days ahead). Sets `expirable = true`.
2. `expirable = true` with no explicit `expiresAt` → sets `expiresAt = now + url.expiry.minutes`.
3. Neither → `expirable = false`, `expiresAt = null`.

`ExpiryParser` explicitly rejects bare `LocalDateTime` strings (strings without a timezone offset). For example, `"2026-03-25T18:00:00"` is rejected; `"2026-03-25T18:00:00Z"` or `"2026-03-25T18:00:00+05:30"` are accepted.

### Deactivation vs Deletion

- **Deactivate** (`PATCH /{shortCode}/deactivate`): Sets `is_active = false` using an optimistic DB query (`deactivateIfActive` — only updates if currently active, returns 0 if already inactive). The Redis cache for that key is evicted. The record is preserved.
- **Delete** (`DELETE /{shortCode}`): Permanently removes from the DB. Also deletes `url:{shortCode}` and `click:{shortCode}` from Redis.

---

## 8. Caching Strategy

### URL Resolution Cache

When resolving a short code, `UrlService.getOriginalUrl()` follows this flow:

```
Check RedisCircuitBreaker
  │
  ├─ PERMITTED → Try Redis GET "url:{shortCode}"
  │    ├─ HIT  → Deserialize CachedUrl, record success
  │    └─ MISS → Load from DB, serialize to Redis with TTL, record success
  │
  └─ NOT PERMITTED (circuit OPEN) → Load from DB directly (no cache)
```

**Cache TTL logic:**
- If the URL is expirable: `TTL = max(1, minutes_until_expiry)` — never caches past the expiry time.
- If not expirable: `TTL = url.cache.ttl.minutes`.

**What is cached (`CachedUrl`):**
- `originalUrl`, `active`, `expirable`, `expiresAt`, `passwordProtected`, `passwordHash`

Password verification happens against the **cached** `passwordHash`, so there is no extra DB round trip for password-protected links.

### Preview Cache

`PreviewService` caches OG metadata in Redis at key `preview:{url}` with a 24-hour TTL. Cache misses trigger a live Jsoup HTTP fetch. If Redis is unavailable, the fetch still proceeds and the result is returned (write failure is silently swallowed).

---

## 9. Click Tracking & Analytics

### Click Recording Flow

On a successful resolution:

1. `UrlService` calls `redisTemplate.opsForValue().increment("click:{shortCode}")` — increments the Redis counter atomically (no DB write at this point).
   - If Redis is unavailable (circuit open or exception), falls back to `urlRepository.incrementClickCount(shortCode, 1L)` directly.
2. `clickEventService.recordClick(shortCode, userAgent, referrer)` is called `@Async` — runs on a separate thread pool, does not block the HTTP response.
   - Creates a `ClickEvent` record with timestamp, referrer, device type, and browser — saved to the DB.

### Scheduled Flush

`AnalyticsService.flushClickCounts()` runs every **60 seconds** (`@Scheduled(fixedRate = 60000)`):

1. Scans Redis for all keys matching `click:*`.
2. For each key, uses `getAndDelete` (atomic read + delete) to get the accumulated count.
3. Calls `urlRepository.incrementClickCount(shortCode, clicks)` to add the delta to the DB `click_count`.

This means the `click_count` in the DB may be up to ~60 seconds behind the true count. The per-event `ClickEvent` records are always immediately accurate.

### Browser & Device Detection

Performed in `ClickEventService` by simple User-Agent string matching (case-insensitive `contains` checks):

**Device:**
- `Tablet` — contains `tablet` or `ipad`
- `Mobile` — contains `mobile`, `android`, or `iphone`
- `Desktop` — everything else

**Browser** (evaluated in priority order):
1. `Edge` — contains `edg/`
2. `Opera` — contains `opr/` or `opera`
3. `Chrome` — contains `chrome` but not `chromium`
4. `Firefox` — contains `firefox`
5. `Safari` — contains `safari` but not `chrome`
6. `IE` — contains `msie` or `trident`
7. `Other` — fallback

### Analytics Response

`GET /{shortCode}/analytics` returns:

```json
{
  "totalClicks": 142,
  "byDevice": { "Desktop": 100, "Mobile": 40, "Tablet": 2 },
  "byBrowser": { "Chrome": 90, "Firefox": 30, "Safari": 22 },
  "recentClicks": [
    {
      "clickedAt": "2026-03-20T12:34:56",
      "referrer": "https://twitter.com",
      "deviceType": "Desktop",
      "browser": "Chrome"
    }
  ]
}
```

`totalClicks` is sourced from the `click_events` table row count (not the `click_count` column), so it is always accurate. `recentClicks` shows the 20 most recent events.

Ownership is enforced: `urlService.getStats(shortCode, userId)` is called first to verify the authenticated user owns the URL before analytics are returned.

---

## 10. Rate Limiting

Rate limiting uses **Bucket4j** distributed mode backed by Redis via `LettuceBasedProxyManager`. Each limit has its own Redis key; buckets are created lazily on first request.

`RateLimitFilter` inspects the request path and method to decide which check to apply:

| Route | Keyed by | Limit (configurable) |
|---|---|---|
| `POST /auth/register` | Client IP | `rate-limit.register.requests` per `rate-limit.register.hours` hours |
| `POST /auth/login` | Client IP | `rate-limit.login.requests` per `rate-limit.login.hours` hours |
| `POST /shorten` | Authenticated username | `rate-limit.shorten.requests` per `rate-limit.shorten.hours` hours |
| `GET /{shortCode}/resolve` | Client IP | `rate-limit.resolve.requests` per `rate-limit.resolve.minutes` minutes |

**IP extraction:** `X-Forwarded-For` header is used first (taking the first IP in the comma-separated list). Falls back to `request.getRemoteAddr()`.

**Shorten limit:** Uses the authenticated username (from `SecurityContextHolder`), not the IP. This is possible because `RateLimitFilter` runs after `JwtFilter`, which has already populated the `SecurityContext`. Unauthenticated calls to `/shorten` skip the shorten rate limit entirely (the endpoint still requires authentication via Spring Security).

**Exceeded limit response:** `429` with `{"error": "<message>"}`.

---

## 11. Redis Circuit Breaker

`RedisCircuitBreaker` is a custom, in-memory implementation with three states:

```
CLOSED ──(5 failures)──► OPEN ──(30s elapsed)──► HALF_OPEN ──(2 successes)──► CLOSED
                                                      │
                                              (any failure)──► OPEN
```

| Constant | Value |
|---|---|
| `FAILURE_THRESHOLD` | 5 |
| `SUCCESS_THRESHOLD` | 2 |
| `OPEN_DURATION_SECONDS` | 30 |

**Thread safety:** State transitions use `AtomicReference<State>`; counters use `AtomicInteger`; `openedAt` is `volatile`.

**Scope of protection:** Only the URL resolution Redis calls (`UrlService.getOriginalUrl`) are guarded by this breaker. Rate limiting (Bucket4j) and refresh token storage use Redis directly without the circuit breaker.

**Fallback behavior:** When the circuit is OPEN, `getOriginalUrl` falls back to loading the URL from the database. The URL is served but not cached.

**Important limitation:** This is in-memory. The circuit state is not shared across multiple application instances and resets to `CLOSED` on every application restart.

---

## 12. URL Safety Validation

`UrlSafetyValidator.validate(url)` guards against SSRF (Server-Side Request Forgery) on two levels:

**Level 1 — Pattern matching (no DNS):**
- Rejects hosts matching `localhost`, `local`, `localdomain` (case-insensitive).
- Rejects hosts matching private IP ranges: `10.x.x.x`, `172.16–31.x.x`, `192.168.x.x`, `127.x.x.x`, `169.254.x.x`, `::1`.

**Level 2 — DNS resolution:**
- Resolves the hostname via `InetAddress.getByName(host)`.
- Rejects if resolved address is loopback (`isLoopbackAddress()`).
- Rejects if resolved address is site-local/private (`isSiteLocalAddress()`).
- Rejects if resolved address is link-local (`isLinkLocalAddress()`).
- Rejects if the hostname cannot be resolved at all (`UnknownHostException`).

This validator is applied in three places:
1. `UrlService.createShortUrl()` — on creation.
2. `UrlService.updateUrl()` — when the original URL is being changed.
3. `PreviewController.preview()` — before scraping any URL for OG metadata.

---

## 13. URL Preview Service

`PreviewService.fetchPreview(url)` uses Jsoup to fetch and parse the target page:

- **HTTP fetch:** 5000 ms timeout; custom User-Agent `Mozilla/5.0 (compatible; URLShortener/1.0)`.
- **Metadata extraction priority:**
  - `title`: `og:title` → `<title>` tag
  - `description`: `og:description` → `<meta name="description">`
  - `image`: `og:image`
  - `favicon`: `<link rel="icon">` (absolute href) → falls back to `{scheme}://{host}/favicon.ico`
- **Partial results:** If fetching fails partway, whatever metadata was collected is returned. All fields default to `null`.
- **Caching:** Successful and partial results are both cached in Redis at `preview:{url}` for 24 hours.

---

## 14. Redis Key Schema

| Key Pattern | Value | TTL | Purpose |
|---|---|---|---|
| `url:{shortCode}` | JSON (`CachedUrl`) | `cacheTtlMinutes` or remaining expiry | URL resolution cache |
| `click:{shortCode}` | Integer string | None (cleared on flush) | Accumulated click counter |
| `refresh:{username}:{token}` | `{username}` | `refreshExpiration` seconds | Refresh token store |
| `attempts:{username}` | Integer string | `lockoutMinutes` | Failed login counter |
| `lockout:{username}` | `"locked"` | `lockoutMinutes` | Login lockout flag |
| `rl:register:{ip}` | Bucket4j binary | Managed by Bucket4j | Register rate limit |
| `rl:login:{ip}` | Bucket4j binary | Managed by Bucket4j | Login rate limit |
| `rl:shorten:{username}` | Bucket4j binary | Managed by Bucket4j | Shorten rate limit |
| `rl:resolve:{ip}` | Bucket4j binary | Managed by Bucket4j | Resolve rate limit |
| `preview:{url}` | JSON (Map) | 24 hours | Preview metadata cache |

---

## 15. Configuration Properties

These properties must be defined in `application.properties` / `application.yml` (or environment overrides):

| Property | Type | Description |
|---|---|---|
| `jwt.secret` | String | HMAC-SHA256 signing key |
| `jwt.expiration` | Long (ms) | Access token lifetime |
| `jwt.refresh-expiration` | Long (ms) | Refresh token lifetime |
| `url.expiry.minutes` | Long | Default expiry duration when `expirable=true` and no explicit `expiresAt` |
| `url.expiry.max-days` | Long | Default: `365`. Maximum allowed `expiresAt` distance from now |
| `url.cache.ttl.minutes` | Long | Redis TTL for non-expiring URLs |
| `app.frontend.url` | String | Base URL of frontend (used in redirect) |
| `rate-limit.register.requests` | Int | Max register calls per window |
| `rate-limit.register.hours` | Int | Window size in hours |
| `rate-limit.login.requests` | Int | Max login calls per window |
| `rate-limit.login.hours` | Int | Window size in hours |
| `rate-limit.shorten.requests` | Int | Max shorten calls per window |
| `rate-limit.shorten.hours` | Int | Window size in hours |
| `rate-limit.resolve.requests` | Int | Max resolve calls per window |
| `rate-limit.resolve.minutes` | Int | Window size in minutes |
| `rate-limit.lockout.max-attempts` | Int | Failed logins before lockout |
| `rate-limit.lockout.minutes` | Long | Lockout duration |

---

## 16. Exception Handling

`GlobalExceptionHandler` (`@RestControllerAdvice`) maps all exceptions to `{"error": "..."}` JSON responses:

| Exception | HTTP Status |
|---|---|
| `MethodArgumentNotValidException` | `400` — field-level errors map |
| `MissingServletRequestParameterException` | `400` |
| `UnsafeUrlException` | `400` |
| `HttpMediaTypeNotSupportedException` | `415` |
| `BadCredentialsException` | `401` — generic message (no username leak) |
| `UsernameNotFoundException` | `401` — generic message |
| `InvalidRefreshTokenException` | `401` |
| `IncorrectPasswordException` | `401` |
| `PasswordRequiredException` | `401` |
| `InvalidPasswordException` | `401` |
| `AccessDeniedException` | `401` |
| `UsernameAlreadyTakenException` | `409` |
| `SlugConflictException` | `409` |
| `DataIntegrityViolationException` | `409` |
| `AccountLockedException` | `423` |
| `UrlNotFoundException` | `404` |
| `UrlExpiredException` | `410` |
| `UrlInactiveException` | `410` |
| `TooManyRequestsException` | `429` |
| `Exception` (catch-all) | `500` — generic message, full exception logged |

`BadCredentialsException` and `UsernameNotFoundException` both return the same response body (`"Invalid username or password"`) to prevent username enumeration.

`SecurityConfig` also defines inline entry point and access denied handlers that return JSON `401`/`403` — these fire for requests rejected before the controller is reached (i.e., when Spring Security blocks the request itself rather than a controller exception being thrown).

---

## 17. Design Notes & Known Gaps

**Commented-out code in source files:** `SecurityConfig.java`, `JwtFilter.java`, and `UrlRepository.java` each contain a fully commented-out previous version of themselves. This appears to be intentional version history left in-source during active development. The active (uncommented) versions are what run.

**No geographic analytics:** The `ClickEvent` entity has `country` and `city` columns, and `ClickEventService.recordClick()` explicitly sets both to `null`. No geo-IP library is integrated.

**Circuit breaker scope:** The custom `RedisCircuitBreaker` only wraps URL resolution cache calls. Auth flows (refresh tokens, lockout) and Bucket4j rate limiting hit Redis directly and will throw exceptions if Redis is fully down.

**`AnalyticsService.flushClickCounts()` race:** `redisTemplate.keys("click:*")` is not atomic with the subsequent `getAndDelete`. In a Redis Cluster environment, `keys` also does not work across slots. In a high-traffic single-node setup, a click incremented between the `keys` scan and the `getAndDelete` for a given key would be counted correctly because `getAndDelete` clears whatever is there. However, a click arriving after `getAndDelete` but before the next scheduled flush would be buffered correctly in Redis for the next cycle.

**Sort injection prevention:** The `ALLOWED_SORT_FIELDS` whitelist in `UrlController` ensures that arbitrary sort field names cannot reach the JPA layer, preventing potential JPQL injection through sort parameters.

**Slug case normalization:** Custom slugs are lowercased server-side (`customSlug.toLowerCase()`), even if the user provides mixed-case input. The DTO regex (`^[a-zA-Z0-9-]{3,32}$`) allows mixed case at the validation layer, but the stored value is always lowercase.

**`isExpirable` vs `expirable` naming:** The DB column is `is_expirable`, but the Java field on the entity is `expirable` (mapped explicitly with `@Column(name = "is_expirable")`). This was a refactor from the commented-out version which used `isExpirable` as the field name — a Lombok/JPA incompatibility that was corrected.

**No token blacklisting for access tokens:** Only refresh tokens are invalidated. If an access token is stolen, it remains valid until its natural expiry (`jwt.expiration`). Password change and account deletion invalidate all refresh tokens but cannot invalidate already-issued access tokens.

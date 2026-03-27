package com.spidlily.urlshortener.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.spidlily.urlshortener.circuitbreaker.RedisCircuitBreaker;
import com.spidlily.urlshortener.dto.CachedUrl;
import com.spidlily.urlshortener.dto.UpdateUrlRequest;
import com.spidlily.urlshortener.dto.UrlStatsResponse;
import com.spidlily.urlshortener.entity.Url;
import com.spidlily.urlshortener.entity.User;
import com.spidlily.urlshortener.exception.*;
import com.spidlily.urlshortener.repository.UrlRepository;
import com.spidlily.urlshortener.repository.UserRepository;
import com.spidlily.urlshortener.util.ExpiryParser;
import com.spidlily.urlshortener.validator.UrlSafetyValidator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class UrlService {
    private static final String BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int SHORT_CODE_LENGTH = 6;
    private static final Set<String> RESERVED_SLUGS = Set.of(
            "api", "auth", "admin", "dashboard", "static",
            "shorten", "urls", "preview", "resolve", "deactivate"
    );
    private final UrlRepository urlRepository;
    private final StringRedisTemplate redisTemplate;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final PasswordEncoder passwordEncoder;
    private final UrlSafetyValidator urlSafetyValidator;
    private final RedisCircuitBreaker redisCircuitBreaker;
    private final ClickEventService clickEventService;
    private final ExpiryParser expiryParser;

    @Value("${url.expiry.minutes}")
    private long expiryMinutes;

    @Value("${url.cache.ttl.minutes}")
    private long cacheTtlMinutes;

    public UrlService(UrlRepository urlRepository, StringRedisTemplate redisTemplate,
                      UserRepository userRepository, ObjectMapper objectMapper,
                      PasswordEncoder passwordEncoder, UrlSafetyValidator urlSafetyValidator,
                      RedisCircuitBreaker redisCircuitBreaker, ClickEventService clickEventService, ExpiryParser expiryParser) {
        this.urlRepository = urlRepository;
        this.redisTemplate = redisTemplate;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.passwordEncoder = passwordEncoder;
        this.urlSafetyValidator = urlSafetyValidator;
        this.redisCircuitBreaker = redisCircuitBreaker;
        this.clickEventService = clickEventService;
        this.expiryParser = expiryParser;
    }

    private String toBase62(BigInteger number) {
        StringBuilder sb = new StringBuilder();
        while (number.compareTo(BigInteger.ZERO) > 0) {
            BigInteger[] divmod = number.divideAndRemainder(BigInteger.valueOf(62));
            sb.append(BASE62.charAt(divmod[1].intValue()));
            number = divmod[0];
        }
        return sb.reverse().toString();
    }

    private String generateHash(String originalUrl, Long userId) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String saltedInput = originalUrl + ":" + userId;
            byte[] hashBytes = digest.digest(saltedInput.getBytes(StandardCharsets.UTF_8));
            BigInteger number = new BigInteger(1, hashBytes);
            return toBase62(number);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("Error generating hash");
        }
    }

    @Transactional(noRollbackFor = DataIntegrityViolationException.class)
    public String createShortUrl(String originalUrl, Long userId, boolean isExpirable,
                                 boolean passwordProtected, String password,
                                 String customSlug, String expiresAtRaw) {
        try {
            urlSafetyValidator.validate(originalUrl);
        } catch (IllegalArgumentException e) {
            throw new UnsafeUrlException(e.getMessage());
        }

        LocalDateTime expiresAt;
        try {
            expiresAt = expiryParser.parse(expiresAtRaw);
        } catch (IllegalArgumentException e) {
            throw new UnsafeUrlException(e.getMessage());
        }

        Optional<Url> existing = urlRepository.findByOriginalUrlAndUserId(originalUrl, userId);
        if (existing.isPresent()) {
            return existing.get().getShortCode();
        }

        if (passwordProtected && (password == null || password.isBlank())) {
            throw new InvalidPasswordException("Password must be provided for protected URL");
        }

        if (!passwordProtected && password != null && !password.isBlank()) {
            throw new InvalidPasswordException("Password provided but passwordProtected is false");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User not found"));

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String shortCode;

        if (customSlug != null && !customSlug.isBlank()) {
            String slug = customSlug.toLowerCase();

            if (RESERVED_SLUGS.contains(slug)) {
                throw new SlugConflictException("'" + customSlug + "' is a reserved word and cannot be used as a slug");
            }

            if (urlRepository.existsByShortCode(slug)) {
                throw new SlugConflictException("Short code '" + customSlug + "' is already taken");
            }

            shortCode = slug;
        } else {
            String base62Hash = generateHash(originalUrl, userId);
            shortCode = null;
            int offset = 0;
            int maxAttempts = base62Hash.length() - SHORT_CODE_LENGTH;

            while (offset <= maxAttempts) {
                String candidate = base62Hash.substring(offset, offset + SHORT_CODE_LENGTH);
                try {
                    if (!urlRepository.existsByShortCode(candidate)) {
                        shortCode = candidate;
                        break;
                    }
                } catch (DataIntegrityViolationException e) {
                    // concurrent insert claimed this code — try next offset
                }
                offset++;
            }

            if (shortCode == null) {
                throw new RuntimeException("Could not generate a unique short code, please try again");
            }
        }

        Url url = new Url();
        url.setUser(user);
        url.setOriginalUrl(originalUrl);
        url.setShortCode(shortCode);
        url.setClickCount(0L);
        url.setCreatedAt(now);
        url.setActive(true);

        if (expiresAt != null) {
            url.setExpirable(true);
            url.setExpiresAt(expiresAt);
        } else if (isExpirable) {
            url.setExpirable(true);
            url.setExpiresAt(now.plusMinutes(expiryMinutes));
        } else {
            url.setExpirable(false);
            url.setExpiresAt(null);
        }

        if (passwordProtected) {
            url.setPasswordProtected(true);
            url.setPasswordHash(passwordEncoder.encode(password));
        } else {
            url.setPasswordProtected(false);
            url.setPasswordHash(null);
        }

        try {
            urlRepository.save(url);
        } catch (DataIntegrityViolationException e) {
            String msg = e.getMessage() != null ? e.getMessage() : "";
            if (msg.contains("uq_user_original_url")) {
                return urlRepository.findByOriginalUrlAndUserId(originalUrl, userId)
                        .map(Url::getShortCode)
                        .orElseThrow(() -> new RuntimeException("Could not resolve duplicate URL"));
            }
            throw new RuntimeException("Short code collision, please retry");
        }
        return shortCode;
    }

    public Page<UrlStatsResponse> getUserUrls(Long userId, String search, Pageable pageable) {
        String pattern = (search != null && !search.isBlank())
                ? "%" + search.toLowerCase() + "%"
                : null;
        return urlRepository.findAllByUserIdWithSearch(userId, pattern, pageable)
                .map(url -> new UrlStatsResponse(
                        url.getShortCode(),
                        url.getOriginalUrl(),
                        url.getClickCount(),
                        url.getCreatedAt(),
                        url.getExpiresAt(),
                        url.isActive(),
                        url.isExpirable(),
                        url.isPasswordProtected()
                ));
    }

    @Transactional
    public void deleteUrl(String shortCode, Long userId) {
        if (!urlRepository.findByShortCodeAndUserId(shortCode, userId).isPresent()) {
            throw new UrlNotFoundException("URL not found");
        }

        urlRepository.deleteByShortCodeAndUserId(shortCode, userId);
        redisTemplate.delete("url:" + shortCode);
        redisTemplate.delete("click:" + shortCode);
    }

    @Transactional
    public UrlStatsResponse updateUrl(String shortCode, Long userId, UpdateUrlRequest request) {
        Url url = urlRepository.findByShortCodeAndUserId(shortCode, userId)
                .orElseThrow(() -> new UrlNotFoundException("URL not found"));

        if (request.getUrl() != null && !request.getUrl().isBlank()) {
            try {
                urlSafetyValidator.validate(request.getUrl());
            } catch (IllegalArgumentException e) {
                throw new UnsafeUrlException(e.getMessage());
            }
            url.setOriginalUrl(request.getUrl());
        }

        if (request.getExpiresAt() != null) {
            LocalDateTime parsedExpiry;
            try {
                parsedExpiry = expiryParser.parse(request.getExpiresAt());
            } catch (IllegalArgumentException e) {
                throw new UnsafeUrlException(e.getMessage());
            }
            url.setExpirable(true);
            url.setExpiresAt(parsedExpiry);
        } else if (request.getExpirable() != null) {
            if (request.getExpirable()) {
                url.setExpirable(true);
                url.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(expiryMinutes));
            } else {
                url.setExpirable(false);
                url.setExpiresAt(null);
            }
        }

        if (request.getPasswordProtected() != null) {
            if (request.getPasswordProtected()) {
                if (request.getPassword() == null || request.getPassword().isBlank()) {
                    throw new InvalidPasswordException("Password must be provided when enabling password protection");
                }
                url.setPasswordProtected(true);
                url.setPasswordHash(passwordEncoder.encode(request.getPassword()));
            } else {
                url.setPasswordProtected(false);
                url.setPasswordHash(null);
            }
        }

        urlRepository.save(url);
        redisTemplate.delete("url:" + shortCode);

        return new UrlStatsResponse(
                url.getShortCode(),
                url.getOriginalUrl(),
                url.getClickCount(),
                url.getCreatedAt(),
                url.getExpiresAt(),
                url.isActive(),
                url.isExpirable(),
                url.isPasswordProtected()
        );
    }

    @Transactional
    public void deactivate(String shortCode, Long userId) {
        if (!urlRepository.findByShortCodeAndUserId(shortCode, userId).isPresent()) {
            throw new UrlNotFoundException("URL not found");
        }

        int updated = urlRepository.deactivateIfActive(shortCode, userId);
        if (updated == 0) {
            throw new UrlInactiveException("URL is already inactive");
        }

        redisTemplate.delete("url:" + shortCode);
    }

    public UrlStatsResponse getStats(String shortCode, Long userId) {
        Url url = urlRepository.findByShortCodeAndUserId(shortCode, userId)
                .orElseThrow(() -> new UrlNotFoundException("URL not found"));

        return new UrlStatsResponse(
                url.getShortCode(),
                url.getOriginalUrl(),
                url.getClickCount(),
                url.getCreatedAt(),
                url.getExpiresAt(),
                url.isActive(),
                url.isExpirable(),
                url.isPasswordProtected()
        );
    }

    public String getOriginalUrl(String shortCode, String password, String userAgent, String referrer) {
        String redisKey = "url:" + shortCode;
        CachedUrl cached = null;

        if (redisCircuitBreaker.isCallPermitted()) {
            try {
                String cachedJson = redisTemplate.opsForValue().get(redisKey);

                if (cachedJson != null) {
                    cached = objectMapper.readValue(cachedJson, CachedUrl.class);
                } else {
                    Url url = urlRepository.findByShortCode(shortCode)
                            .orElseThrow(() -> new UrlNotFoundException("Short URL not found"));

                    cached = new CachedUrl();
                    cached.setOriginalUrl(url.getOriginalUrl());
                    cached.setActive(url.isActive());
                    cached.setExpirable(url.isExpirable());
                    cached.setExpiresAt(url.getExpiresAt());
                    cached.setPasswordProtected(url.isPasswordProtected());
                    cached.setPasswordHash(url.getPasswordHash());

                    long ttl = url.isExpirable()
                            ? Math.max(1,ChronoUnit.MINUTES.between(LocalDateTime.now(ZoneOffset.UTC), url.getExpiresAt()))
                            : cacheTtlMinutes;

                    redisTemplate.opsForValue().set(
                            redisKey,
                            objectMapper.writeValueAsString(cached),
                            ttl,
                            TimeUnit.MINUTES
                    );
                }
                redisCircuitBreaker.recordSuccess();

            } catch (UrlNotFoundException e) {
                redisCircuitBreaker.recordSuccess();
                throw e;
            } catch (JsonProcessingException e) {
                redisCircuitBreaker.recordFailure();
                throw new RuntimeException("Cache serialization error", e);
            } catch (Exception e) {
                redisCircuitBreaker.recordFailure();
                cached = null;
            }
        }

        if (cached == null) {
            Url url = urlRepository.findByShortCode(shortCode)
                    .orElseThrow(() -> new UrlNotFoundException("Short URL not found"));

            cached = new CachedUrl();
            cached.setOriginalUrl(url.getOriginalUrl());
            cached.setActive(url.isActive());
            cached.setExpirable(url.isExpirable());
            cached.setExpiresAt(url.getExpiresAt());
            cached.setPasswordProtected(url.isPasswordProtected());
            cached.setPasswordHash(url.getPasswordHash());
        }

        if (!cached.isActive()) {
            throw new UrlInactiveException("URL is no longer active");
        }

        if (cached.isExpirable()
                && cached.getExpiresAt() != null
                && cached.getExpiresAt().isBefore(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new UrlExpiredException("URL has expired");
        }

        if (cached.isPasswordProtected()) {
            if (password == null || password.isBlank()) {
                throw new PasswordRequiredException("Password required");
            }
            if (!passwordEncoder.matches(password, cached.getPasswordHash())) {
                throw new InvalidPasswordException("Invalid password");
            }
        }

        try {
            if (redisCircuitBreaker.isCallPermitted()) {
                redisTemplate.opsForValue().increment("click:" + shortCode);
                redisCircuitBreaker.recordSuccess();
            } else {
                urlRepository.incrementClickCount(shortCode, 1L);
            }
        } catch (Exception e) {
            redisCircuitBreaker.recordFailure();
            urlRepository.incrementClickCount(shortCode, 1L);
        }

        clickEventService.recordClick(shortCode, userAgent, referrer);
        return cached.getOriginalUrl();
    }
}
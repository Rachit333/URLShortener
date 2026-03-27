package com.spidlily.urlshortener.controller;

import com.spidlily.urlshortener.dto.AnalyticsResponse;
import com.spidlily.urlshortener.service.ClickEventService;
import com.spidlily.urlshortener.dto.CreateShortUrlRequest;
import com.spidlily.urlshortener.dto.UpdateUrlRequest;
import com.spidlily.urlshortener.dto.UrlStatsResponse;
import com.spidlily.urlshortener.entity.User;
import com.spidlily.urlshortener.repository.UserRepository;
import com.spidlily.urlshortener.service.UrlService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
public class UrlController {
    private final UrlService urlService;
    private final UserRepository userRepository;

    @Value("${app.frontend.url}")
    private String frontendUrl;

    private final ClickEventService clickEventService;

    public UrlController(UrlService urlService, UserRepository userRepository, ClickEventService clickEventService) {
        this.urlService = urlService;
        this.userRepository = userRepository;
        this.clickEventService = clickEventService;
    }


    private User getAuthenticatedUser(UserDetails userDetails) {
        if (userDetails == null) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication required");
        }
        return userRepository.findByUsername(userDetails.getUsername())
                .orElseThrow(() -> new RuntimeException("User not found"));
    }

    @PostMapping("/shorten")
    public Map<String, String> createShortUrl(
            @Valid @RequestBody CreateShortUrlRequest request,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        User user = getAuthenticatedUser(userDetails);

        String shortCode = urlService.createShortUrl(
                request.getUrl(),
                user.getId(),
                request.isExpirable(),
                request.isPasswordProtected(),
                request.getPassword(),
                request.getCustomSlug(),
                request.getExpiresAt()
        );

        return Map.of("shortCode", shortCode);
    }

    @DeleteMapping("/{shortCode}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUrl(
            @PathVariable String shortCode,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        User user = getAuthenticatedUser(userDetails);
        urlService.deleteUrl(shortCode, user.getId());
    }

    @PatchMapping("/{shortCode}/deactivate")
    public Map<String, String> deactivate(
            @PathVariable String shortCode,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        User user = getAuthenticatedUser(userDetails);

        urlService.deactivate(shortCode, user.getId());

        return Map.of("message", "URL deactivated successfully");
    }

    @PatchMapping("/{shortCode}")
    public UrlStatsResponse updateUrl(
            @PathVariable String shortCode,
            @Valid @RequestBody UpdateUrlRequest request,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        User user = getAuthenticatedUser(userDetails);
        return urlService.updateUrl(shortCode, user.getId(), request);
    }

    @GetMapping("/{shortCode}/analytics")
    public AnalyticsResponse getAnalytics(
            @PathVariable String shortCode,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        User user = getAuthenticatedUser(userDetails);
        urlService.getStats(shortCode, user.getId()); // ownership check
        return clickEventService.getAnalytics(shortCode);
    }

    @GetMapping("/{shortCode}/stats")
    public UrlStatsResponse getStats(
            @PathVariable String shortCode,
            @AuthenticationPrincipal UserDetails userDetails
    ) {
        User user = getAuthenticatedUser(userDetails);

        return urlService.getStats(shortCode, user.getId());
    }

    private static final java.util.Set<String> ALLOWED_SORT_FIELDS =
            java.util.Set.of("createdAt", "clickCount", "expiresAt", "shortCode", "originalUrl");

    @GetMapping("/urls")
    public Page<UrlStatsResponse> getUserUrls(
            @AuthenticationPrincipal UserDetails userDetails,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        User user = getAuthenticatedUser(userDetails);

        String safeSortBy = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";

        Sort sort = sortDir.equalsIgnoreCase("asc")
                ? Sort.by(safeSortBy).ascending()
                : Sort.by(safeSortBy).descending();

        Pageable pageable = PageRequest.of(page, size, sort);

        return urlService.getUserUrls(user.getId(), search, pageable);
    }

    @GetMapping("/{shortCode}")
    public void redirect(
            @PathVariable String shortCode,
            HttpServletResponse response
    ) throws IOException {
        response.sendRedirect(frontendUrl + "/" + shortCode);
    }

    @GetMapping("/{shortCode}/resolve")
    public Map<String, String> resolve(
            @PathVariable String shortCode,
            @RequestHeader(value = "X-URL-Password", required = false) String password,
            @RequestHeader(value = "User-Agent", required = false) String userAgent,
            @RequestHeader(value = "Referer", required = false) String referrer
    ) {
        String originalUrl = urlService.getOriginalUrl(shortCode, password, userAgent, referrer);
        return Map.of("originalUrl", originalUrl);
    }
}
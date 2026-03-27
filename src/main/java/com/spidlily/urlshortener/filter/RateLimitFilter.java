package com.spidlily.urlshortener.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spidlily.urlshortener.exception.TooManyRequestsException;
import com.spidlily.urlshortener.service.RateLimitService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimitService rateLimitService;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(RateLimitService rateLimitService, ObjectMapper objectMapper) {
        this.rateLimitService = rateLimitService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        String method = request.getMethod();
        String ip = getClientIp(request);

        try {
            if (method.equals("POST") && path.equals("/auth/register")) {
                rateLimitService.checkRegisterLimit(ip);

            } else if (method.equals("POST") && path.equals("/auth/login")) {
                rateLimitService.checkLoginLimit(ip);

            } else if (method.equals("POST") && path.equals("/shorten")) {
                String userId = getAuthenticatedUserId();
                if (userId != null) {
                    rateLimitService.checkShortenLimit(userId);
                }

            } else if (method.equals("GET") && path.matches("^/[^/]+/resolve$")) {
                rateLimitService.checkResolveLimit(ip);
            }

            filterChain.doFilter(request, response);

        } catch (TooManyRequestsException e) {
            response.setStatus(429);
            response.setContentType("application/json");
            response.getWriter().write(
                    objectMapper.writeValueAsString(Map.of("error", e.getMessage()))
            );
        }
    }

    private String getClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String getAuthenticatedUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !auth.getName().equals("anonymousUser")) {
            return auth.getName();
        }
        return null;
    }
}
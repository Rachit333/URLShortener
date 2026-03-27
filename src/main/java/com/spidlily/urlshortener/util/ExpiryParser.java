package com.spidlily.urlshortener.util;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

@Component
public class ExpiryParser {

    @Value("${url.expiry.max-days:365}")
    private long maxExpiryDays;

    public LocalDateTime parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }

        OffsetDateTime offsetDateTime;
        try {
            offsetDateTime = OffsetDateTime.parse(raw);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                    "expiresAt must be a timezone-aware ISO 8601 datetime " +
                            "(e.g. 2026-03-25T18:00:00Z or 2026-03-25T18:00:00+05:30)"
            );
        }

        LocalDateTime utc = offsetDateTime.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        if (!utc.isAfter(now)) {
            throw new IllegalArgumentException("expiresAt must be in the future");
        }

        LocalDateTime upperBound = now.plusDays(maxExpiryDays);
        if (utc.isAfter(upperBound)) {
            throw new IllegalArgumentException(
                    "expiresAt cannot be more than " + maxExpiryDays + " days in the future"
            );
        }

        return utc;
    }
}
package com.spidlily.urlshortener.service;

import com.spidlily.urlshortener.dto.AnalyticsResponse;
import com.spidlily.urlshortener.entity.ClickEvent;
import com.spidlily.urlshortener.repository.ClickEventRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ClickEventService {

    private final ClickEventRepository clickEventRepository;

    public ClickEventService(ClickEventRepository clickEventRepository) {
        this.clickEventRepository = clickEventRepository;
    }

    @Async
    public void recordClick(String shortCode, String userAgent, String referrer) {
        ClickEvent event = new ClickEvent();
        event.setShortCode(shortCode);
        event.setClickedAt(LocalDateTime.now(ZoneOffset.UTC));
        event.setReferrer(referrer != null && !referrer.isBlank() ? referrer : null);
        event.setDeviceType(detectDevice(userAgent));
        event.setBrowser(detectBrowser(userAgent));
        event.setCountry(null);
        event.setCity(null);
        clickEventRepository.save(event);
    }

    public AnalyticsResponse getAnalytics(String shortCode) {
        long totalClicks = clickEventRepository.countByShortCode(shortCode);

        Map<String, Long> byDevice = new LinkedHashMap<>();
        for (Object[] row : clickEventRepository.countByDevice(shortCode)) {
            String label = row[0] != null ? (String) row[0] : "Unknown";
            Long count = (Long) row[1];
            byDevice.put(label, count);
        }

        Map<String, Long> byBrowser = new LinkedHashMap<>();
        for (Object[] row : clickEventRepository.countByBrowser(shortCode)) {
            String label = row[0] != null ? (String) row[0] : "Unknown";
            Long count = (Long) row[1];
            byBrowser.put(label, count);
        }

        List<AnalyticsResponse.RecentClick> recentClicks = clickEventRepository
                .findTop20ByShortCodeOrderByClickedAtDesc(shortCode)
                .stream()
                .map(e -> new AnalyticsResponse.RecentClick(
                        e.getClickedAt(),
                        e.getReferrer(),
                        e.getDeviceType(),
                        e.getBrowser()
                ))
                .toList();

        return new AnalyticsResponse(totalClicks, byDevice, byBrowser, recentClicks);
    }

    private String detectDevice(String userAgent) {
        if (userAgent == null) return "Unknown";
        String ua = userAgent.toLowerCase();
        if (ua.contains("tablet") || ua.contains("ipad")) return "Tablet";
        if (ua.contains("mobile") || ua.contains("android") || ua.contains("iphone")) return "Mobile";
        return "Desktop";
    }

    private String detectBrowser(String userAgent) {
        if (userAgent == null) return "Unknown";
        String ua = userAgent.toLowerCase();
        if (ua.contains("edg/")) return "Edge";
        if (ua.contains("opr/") || ua.contains("opera")) return "Opera";
        if (ua.contains("chrome") && !ua.contains("chromium")) return "Chrome";
        if (ua.contains("firefox")) return "Firefox";
        if (ua.contains("safari") && !ua.contains("chrome")) return "Safari";
        if (ua.contains("msie") || ua.contains("trident")) return "IE";
        return "Other";
    }
}
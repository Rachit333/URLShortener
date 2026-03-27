package com.spidlily.urlshortener.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@AllArgsConstructor
public class AnalyticsResponse {

    private long totalClicks;
    private Map<String, Long> byDevice;
    private Map<String, Long> byBrowser;
    private List<RecentClick> recentClicks;

    @Getter
    @Setter
    @AllArgsConstructor
    public static class RecentClick {
        private LocalDateTime clickedAt;
        private String referrer;
        private String deviceType;
        private String browser;
    }
}
package com.spidlily.urlshortener.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Service
public class PreviewService {

    private static final long CACHE_TTL_HOURS = 24;
    private static final String CACHE_PREFIX = "preview:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public PreviewService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public Map<String, String> fetchPreview(String url) {
        String redisKey = CACHE_PREFIX + url;

        try {
            String cached = redisTemplate.opsForValue().get(redisKey);
            if (cached != null) {
                return objectMapper.readValue(cached, Map.class);
            }
        } catch (Exception e) {
            // cache miss or Redis down — proceed to fetch
        }

        Map<String, String> preview = fetchFromUrl(url);

        try {
            redisTemplate.opsForValue().set(
                    redisKey,
                    objectMapper.writeValueAsString(preview),
                    CACHE_TTL_HOURS,
                    TimeUnit.HOURS
            );
        } catch (Exception e) {
            // cache write failed — return preview anyway
        }

        return preview;
    }

    private Map<String, String> fetchFromUrl(String url) {
        Map<String, String> preview = new HashMap<>();
        preview.put("title", null);
        preview.put("description", null);
        preview.put("image", null);
        preview.put("favicon", null);

        try {
            Document doc = Jsoup.connect(url)
                    .userAgent("Mozilla/5.0 (compatible; URLShortener/1.0)")
                    .timeout(5000)
                    .get();

            // title — OG first, fallback to <title>
            String title = getMetaContent(doc, "og:title");
            if (title == null) title = doc.title();
            preview.put("title", title);

            // description — OG first, fallback to meta description
            String description = getMetaContent(doc, "og:description");
            if (description == null) description = getMetaName(doc, "description");
            preview.put("description", description);

            // image — OG image
            String image = getMetaContent(doc, "og:image");
            preview.put("image", image);

            // favicon
            String favicon = getFavicon(doc, url);
            preview.put("favicon", favicon);

        } catch (Exception e) {
            // return whatever we have — partial preview is better than nothing
        }

        return preview;
    }

    private String getMetaContent(Document doc, String property) {
        Element el = doc.selectFirst("meta[property=" + property + "]");
        if (el != null) return el.attr("content");
        el = doc.selectFirst("meta[name=" + property + "]");
        return el != null ? el.attr("content") : null;
    }

    private String getMetaName(Document doc, String name) {
        Element el = doc.selectFirst("meta[name=" + name + "]");
        return el != null ? el.attr("content") : null;
    }

    private String getFavicon(Document doc, String pageUrl) {
        Element link = doc.selectFirst("link[rel~=(?i)icon]");
        if (link != null) {
            String href = link.attr("abs:href");
            if (!href.isBlank()) return href;
        }
        try {
            java.net.URI uri = java.net.URI.create(pageUrl);
            return uri.getScheme() + "://" + uri.getHost() + "/favicon.ico";
        } catch (Exception e) {
            return null;
        }
    }
}
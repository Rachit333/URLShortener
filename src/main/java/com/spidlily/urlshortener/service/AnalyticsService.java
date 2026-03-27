package com.spidlily.urlshortener.service;

import com.spidlily.urlshortener.repository.UrlRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.Set;

@Service
public class AnalyticsService {

    private final StringRedisTemplate redisTemplate;
    private final UrlRepository urlRepository;

    public AnalyticsService(StringRedisTemplate redisTemplate,
                            UrlRepository urlRepository) {
        this.redisTemplate = redisTemplate;
        this.urlRepository = urlRepository;
    }

    @Scheduled(fixedRate = 60000)
    public void flushClickCounts() {

        Set<String> keys = redisTemplate.keys("click:*");

        if (keys == null || keys.isEmpty()) {
            return;
        }

        for (String key : keys) {

            String shortCode = key.replace("click:", "");

            String value = redisTemplate.opsForValue().getAndDelete(key);

            if (value == null) continue;

            long clicks = Long.parseLong(value);

            urlRepository.incrementClickCount(shortCode, clicks);

            redisTemplate.delete(key);
        }
    }
}
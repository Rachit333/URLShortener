package com.spidlily.urlshortener.service;

import com.spidlily.urlshortener.exception.TooManyRequestsException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.function.Supplier;

@Service
public class RateLimitService {

    private final LettuceConnectionFactory lettuceConnectionFactory;
    private ProxyManager<byte[]> proxyManager;

    @Value("${rate-limit.register.requests}")
    private int registerRequests;

    @Value("${rate-limit.register.hours}")
    private int registerHours;

    @Value("${rate-limit.login.requests}")
    private int loginRequests;

    @Value("${rate-limit.login.hours}")
    private int loginHours;

    @Value("${rate-limit.shorten.requests}")
    private int shortenRequests;

    @Value("${rate-limit.shorten.hours}")
    private int shortenHours;

    @Value("${rate-limit.resolve.requests}")
    private int resolveRequests;

    @Value("${rate-limit.resolve.minutes}")
    private int resolveMinutes;

    public RateLimitService(LettuceConnectionFactory lettuceConnectionFactory) {
        this.lettuceConnectionFactory = lettuceConnectionFactory;
    }

    @PostConstruct
    public void init() {
        io.lettuce.core.RedisClient nativeClient = (io.lettuce.core.RedisClient)
                lettuceConnectionFactory.getNativeClient();

        StatefulRedisConnection<byte[], byte[]> connection =
                nativeClient.connect(ByteArrayCodec.INSTANCE);

        proxyManager = LettuceBasedProxyManager.builderFor(connection)
                .build();
    }

    private Bucket resolveBucket(String key, Supplier<BucketConfiguration> configSupplier) {
        return proxyManager.builder()
                .build(key.getBytes(), configSupplier);
    }

    private void consume(String key, Supplier<BucketConfiguration> configSupplier, String message) {
        Bucket bucket = resolveBucket(key, configSupplier);
        if (!bucket.tryConsume(1)) {
            throw new TooManyRequestsException(message);
        }
    }

    public void checkRegisterLimit(String ip) {
        consume(
                "rl:register:" + ip,
                () -> BucketConfiguration.builder()
                        .addLimit(Bandwidth.builder()
                                .capacity(registerRequests)
                                .refillGreedy(registerRequests, Duration.ofHours(registerHours))
                                .build())
                        .build(),
                "Too many registration attempts. Try again later."
        );
    }

    public void checkLoginLimit(String ip) {
        consume(
                "rl:login:" + ip,
                () -> BucketConfiguration.builder()
                        .addLimit(Bandwidth.builder()
                                .capacity(loginRequests)
                                .refillGreedy(loginRequests, Duration.ofHours(loginHours))
                                .build())
                        .build(),
                "Too many login attempts. Try again later."
        );
    }

    public void checkShortenLimit(String userId) {
        consume(
                "rl:shorten:" + userId,
                () -> BucketConfiguration.builder()
                        .addLimit(Bandwidth.builder()
                                .capacity(shortenRequests)
                                .refillGreedy(shortenRequests, Duration.ofHours(shortenHours))
                                .build())
                        .build(),
                "Too many URL shortening requests. Try again later."
        );
    }

    public void checkResolveLimit(String ip) {
        consume(
                "rl:resolve:" + ip,
                () -> BucketConfiguration.builder()
                        .addLimit(Bandwidth.builder()
                                .capacity(resolveRequests)
                                .refillGreedy(resolveRequests, Duration.ofMinutes(resolveMinutes))
                                .build())
                        .build(),
                "Too many redirect requests. Try again later."
        );
    }
}
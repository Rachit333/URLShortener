package com.spidlily.urlshortener.service;

import com.spidlily.urlshortener.entity.User;
import com.spidlily.urlshortener.exception.AccountLockedException;
import com.spidlily.urlshortener.exception.IncorrectPasswordException;
import com.spidlily.urlshortener.exception.InvalidRefreshTokenException;
import com.spidlily.urlshortener.exception.UsernameAlreadyTakenException;
import com.spidlily.urlshortener.repository.UrlRepository;
import com.spidlily.urlshortener.repository.UserRepository;
import com.spidlily.urlshortener.util.JwtUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final AuthenticationManager authenticationManager;
    private final StringRedisTemplate redisTemplate;
    private final UrlRepository urlRepository;

    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

    @Value("${rate-limit.lockout.max-attempts}")
    private int maxAttempts;

    @Value("${rate-limit.lockout.minutes}")
    private long lockoutMinutes;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       JwtUtil jwtUtil,
                       AuthenticationManager authenticationManager,
                       StringRedisTemplate redisTemplate,
                       UrlRepository urlRepository) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.authenticationManager = authenticationManager;
        this.redisTemplate = redisTemplate;
        this.urlRepository = urlRepository;
    }

    public Map<String, String> register(String username, String password) {
        if (userRepository.findByUsername(username).isPresent()) {
            throw new UsernameAlreadyTakenException("Username already taken");
        }

        User user = User.builder()
                .username(username)
                .password(passwordEncoder.encode(password))
                .build();

        try {
            userRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            throw new UsernameAlreadyTakenException("Username already taken");
        }

        String accessToken = jwtUtil.generateToken(username);
        String refreshToken = generateAndStoreRefreshToken(username);

        return Map.of("token", accessToken, "refreshToken", refreshToken);
    }

    public Map<String, String> login(String username, String password) {
        String lockoutKey = "lockout:" + username;

        if (Boolean.TRUE.equals(redisTemplate.hasKey(lockoutKey))) {
            Long ttl = redisTemplate.getExpire(lockoutKey, TimeUnit.SECONDS);
            throw new AccountLockedException(
                    "Account is locked. Try again in " + (ttl != null ? ttl : "?") + " seconds."
            );
        }

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, password)
            );
        } catch (BadCredentialsException e) {
            String attemptsKey = "attempts:" + username;
            Long attempts = redisTemplate.opsForValue().increment(attemptsKey);
            redisTemplate.expire(attemptsKey, lockoutMinutes, TimeUnit.MINUTES);

            if (attempts != null && attempts >= maxAttempts) {
                redisTemplate.delete(attemptsKey);
                redisTemplate.opsForValue().set(lockoutKey, "locked", lockoutMinutes, TimeUnit.MINUTES);
                throw new AccountLockedException(
                        "Too many failed attempts. Account locked for " + lockoutMinutes + " minutes."
                );
            }

            throw e;
        }

        redisTemplate.delete("attempts:" + username);

        String accessToken = jwtUtil.generateToken(username);
        String refreshToken = generateAndStoreRefreshToken(username);

        return Map.of("token", accessToken, "refreshToken", refreshToken);
    }

    public Map<String, String> refresh(String refreshToken) {
        String username;
        try {
            username = jwtUtil.extractUsername(refreshToken);
        } catch (Exception e) {
            throw new InvalidRefreshTokenException("Invalid or expired refresh token");
        }

        String redisKey = "refresh:" + username + ":" + refreshToken;

        // GETDEL is atomic — reads and deletes in one operation.
        // If the key didn't exist, returns null (token already used or never existed).
        String storedValue = redisTemplate.opsForValue().getAndDelete(redisKey);
        if (storedValue == null) {
            throw new InvalidRefreshTokenException("Invalid or expired refresh token");
        }

        String newAccessToken = jwtUtil.generateToken(username);
        String newRefreshToken = generateAndStoreRefreshToken(username);

        return Map.of("token", newAccessToken, "refreshToken", newRefreshToken);
    }


    public void logout(String refreshToken) {
        try {
            String username = jwtUtil.extractUsername(refreshToken);
            redisTemplate.delete("refresh:" + username + ":" + refreshToken);
        } catch (Exception e) {
            throw new InvalidRefreshTokenException("Invalid refresh token");
        }
    }

    public void changePassword(String username, String currentPassword, String newPassword) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        if (!passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new IncorrectPasswordException("Current password is incorrect");
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);

        invalidateAllRefreshTokens(username);
    }

    @Transactional
    public void deleteAccount(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        List<String> shortCodes = urlRepository.findAllByUserId(user.getId());
        shortCodes.forEach(code -> redisTemplate.delete("url:" + code));

        invalidateAllRefreshTokens(username);

        userRepository.delete(user);
    }

    private String generateAndStoreRefreshToken(String username) {
        String refreshToken = jwtUtil.generateRefreshToken(username);
        long ttlSeconds = refreshExpiration / 1000;
        redisTemplate.opsForValue().set(
                "refresh:" + username + ":" + refreshToken,
                username,
                ttlSeconds,
                TimeUnit.SECONDS
        );
        return refreshToken;
    }

    private void invalidateAllRefreshTokens(String username) {
        Set<String> keys = redisTemplate.keys("refresh:" + username + ":*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }
}
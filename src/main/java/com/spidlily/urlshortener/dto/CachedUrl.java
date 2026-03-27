package com.spidlily.urlshortener.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CachedUrl {

    private String originalUrl;
    private boolean active;
    private boolean expirable;
    private LocalDateTime expiresAt;
    private boolean passwordProtected;
    private String passwordHash;
}
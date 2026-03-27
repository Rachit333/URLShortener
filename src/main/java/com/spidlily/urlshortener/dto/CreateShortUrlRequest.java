package com.spidlily.urlshortener.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CreateShortUrlRequest {

    @NotBlank(message = "URL cannot be empty")
    @Pattern(
            regexp = "^(http|https)://.*$",
            message = "URL must start with http:// or https://"
    )
    private String url;

    private boolean expirable;
    private String expiresAt;
    private boolean passwordProtected;
    private String password;

    @Pattern(
            regexp = "^[a-zA-Z0-9-]{3,32}$",
            message = "Custom slug must be 3-32 characters and contain only letters, numbers, or hyphens"
    )
    private String customSlug;
}
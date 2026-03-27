package com.spidlily.urlshortener.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class UpdateUrlRequest {

    @Pattern(
            regexp = "^(http|https)://.*$",
            message = "URL must start with http:// or https://"
    )
    private String url;

    private Boolean passwordProtected;
    private String password;
    private Boolean expirable;
    private String expiresAt;
}
package com.spidlily.urlshortener.controller;

import com.spidlily.urlshortener.service.PreviewService;
import com.spidlily.urlshortener.validator.UrlSafetyValidator;
import com.spidlily.urlshortener.exception.UnsafeUrlException;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
public class PreviewController {

    private final PreviewService previewService;
    private final UrlSafetyValidator urlSafetyValidator;

    public PreviewController(PreviewService previewService, UrlSafetyValidator urlSafetyValidator) {
        this.previewService = previewService;
        this.urlSafetyValidator = urlSafetyValidator;
    }

    @GetMapping("/preview")
    public Map<String, String> preview(@RequestParam String url) {
        try {
            urlSafetyValidator.validate(url);
        } catch (IllegalArgumentException e) {
            throw new UnsafeUrlException(e.getMessage());
        }
        return previewService.fetchPreview(url);
    }
}
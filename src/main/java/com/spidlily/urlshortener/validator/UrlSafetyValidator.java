package com.spidlily.urlshortener.validator;

import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

@Component
public class UrlSafetyValidator {

    private static final Pattern PRIVATE_IP_PATTERN = Pattern.compile(
            "^(10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|" +
                    "172\\.(1[6-9]|2[0-9]|3[0-1])\\.\\d{1,3}\\.\\d{1,3}|" +
                    "192\\.168\\.\\d{1,3}\\.\\d{1,3}|" +
                    "127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|" +
                    "169\\.254\\.\\d{1,3}\\.\\d{1,3}|" +
                    "::1|0:0:0:0:0:0:0:1)$"
    );

    private static final Pattern LOCALHOST_PATTERN = Pattern.compile(
            "^(localhost|local|localdomain)$",
            Pattern.CASE_INSENSITIVE
    );

    public void validate(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();

            if (host == null || host.isBlank()) {
                throw new IllegalArgumentException("URL has no valid host");
            }

            if (LOCALHOST_PATTERN.matcher(host).matches()) {
                throw new IllegalArgumentException("URL points to a forbidden host");
            }

            if (PRIVATE_IP_PATTERN.matcher(host).matches()) {
                throw new IllegalArgumentException("URL points to a private IP address");
            }

            try {
                InetAddress address = InetAddress.getByName(host);

                if (address.isLoopbackAddress()) {
                    throw new IllegalArgumentException("URL resolves to a loopback address");
                }

                if (address.isSiteLocalAddress()) {
                    throw new IllegalArgumentException("URL resolves to a private network address");
                }

                if (address.isLinkLocalAddress()) {
                    throw new IllegalArgumentException("URL resolves to a link-local address");
                }

            } catch (UnknownHostException e) {
                throw new IllegalArgumentException("URL host could not be resolved");
            }

        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("URL is malformed or unsafe");
        }
    }
}
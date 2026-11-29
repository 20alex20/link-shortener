package ru.promoit.shortener.core;

import java.time.Duration;

public record LinkSettings(String baseUrl, Duration ttl, long defaultLimit, long maxLimit) {
    public LinkSettings {
        if (ttl.toMillis() < 1 || defaultLimit < 1 || maxLimit < defaultLimit) {
            throw new IllegalArgumentException("TTL должен быть положительным, 1 <= лимит <= максимум.");
        }
        baseUrl = baseUrl.replaceAll("/+$", "");
    }
}

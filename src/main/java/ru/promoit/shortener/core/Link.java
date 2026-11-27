package ru.promoit.shortener.core;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

public record Link(String code, UUID owner, URI target, Instant expiresAt, long limit, long visits) {
}

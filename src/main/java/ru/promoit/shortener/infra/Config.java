package ru.promoit.shortener.infra;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Properties;
import ru.promoit.shortener.core.LinkSettings;

public record Config(LinkSettings links, Duration cleanupInterval, Path dataFile) {
    public Config {
        if (cleanupInterval.toMillis() < 1) {
            throw new IllegalArgumentException("Интервал очистки должен быть положительным.");
        }
    }

    public static Config load(Path file) throws IOException {
        Properties p = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(reader);
        }
        return new Config(new LinkSettings(p.getProperty("short.baseUrl", "http://short.local"),
                Duration.parse(p.getProperty("links.ttl", "PT24H")),
                Long.parseLong(p.getProperty("links.defaultLimit", "5")),
                Long.parseLong(p.getProperty("links.maxLimit", "1000000"))),
                Duration.parse(p.getProperty("cleanup.interval", "PT5S")),
                file.toAbsolutePath().getParent().resolve(p.getProperty("storage.file", "data/links.properties")));
    }
}

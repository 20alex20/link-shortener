package ru.promoit.shortener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.promoit.shortener.core.LinkService;
import ru.promoit.shortener.core.LinkSettings;
import ru.promoit.shortener.core.StateStore;
import ru.promoit.shortener.infra.Config;
import ru.promoit.shortener.infra.Storage;
import ru.promoit.shortener.ui.Console;

class LinkServiceTest {
    private static final String URL = "https://example.com/article";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final LinkService.Browser NO_BROWSER = uri -> { };

    @TempDir
    Path directory;
    private LinkSettings settings;
    private StateStore storage;
    private LinkService service;

    @BeforeEach
    void setUp() throws IOException {
        settings = new LinkSettings("http://short.local", Duration.ofHours(1), 5, 1000);
        storage = new StateStore() {
            private State state = new State();
            @Override public State load() { return state; }
            @Override public void save(State value) { state = value; }
        };
        restart(NOW);
    }

    @Test
    void createsUserOnFirstLink() {
        assertNull(service.user());
        var link = service.create(URL, null);
        assertEquals(link.owner(), service.user());
        assertEquals(5, link.limit());
    }

    @Test
    void separatesUsers() {
        var first = service.create(URL, null);
        service.switchUser(null);
        var second = service.create(URL, null);
        assertNotEquals(first.code(), second.code());
        assertNotEquals(first.owner(), second.owner());
        assertEquals(List.of(second), service.list());
        service.switchUser(first.owner());
        assertEquals(List.of(first), service.list());
    }

    @Test
    void supportsMultipleLinks() {
        var first = service.create(URL, null);
        var second = service.create(URL, null);
        assertEquals(first.owner(), second.owner());
        assertNotEquals(first.code(), second.code());
        assertEquals(2, service.list().size());
    }

    @Test
    void blocksAfterVisitLimit() throws IOException {
        var link = service.create(URL, 2L);
        var opened = new ArrayList<URI>();
        service.visit(link.code(), opened::add);
        service.visit(link.code(), opened::add);
        assertThrows(IllegalArgumentException.class, () -> service.visit(link.code(), opened::add));
        assertEquals(2, opened.size());
        assertEquals(2, service.list().get(0).visits());
    }

    @Test
    void restrictsEditingAndDeletionToOwner() {
        var link = service.create(URL, null);
        service.switchUser(null);
        service.create(URL, null);
        assertThrows(IllegalArgumentException.class, () -> service.edit(link.code(), 3, null));
        assertThrows(IllegalArgumentException.class, () -> service.delete(link.code()));
        service.switchUser(link.owner());
        service.delete(link.code());
        assertThrows(IllegalArgumentException.class, () -> service.visit(link.code(), NO_BROWSER));
    }

    @Test
    void editsLink() {
        var link = service.create(URL, null);
        var edited = service.edit(link.code(), 10, "https://example.org/new");
        assertEquals(10, edited.limit());
        assertEquals(URI.create("https://example.org/new"), edited.target());
    }

    @Test
    void reopensAfterLimitIncrease() throws IOException {
        var link = service.create(URL, 1L);
        service.visit(link.code(), NO_BROWSER);
        service.edit(link.code(), 2, null);
        assertEquals(2, service.visit(link.code(), NO_BROWSER).visits());
    }

    @Test
    void rejectsInvalidUrlAndLimits() {
        assertThrows(IllegalArgumentException.class, () -> service.create("file:///tmp/a", 1L));
        assertThrows(IllegalArgumentException.class, () -> service.create("https://example.com:99999/page", 1L));
        assertThrows(IllegalArgumentException.class, () -> service.create(URL, 0L));
        assertThrows(IllegalArgumentException.class, () -> service.create(URL, 1001L));
    }

    @Test
    void expiresAfterOneHour() throws IOException {
        var link = service.create(URL, null);
        restart(NOW.plus(Duration.ofHours(1)));
        assertTrue(service.list().isEmpty());
        assertTrue(service.notifications().get(0).contains("Срок жизни истёк"));
        assertThrows(IllegalArgumentException.class, () -> service.visit(link.code(), NO_BROWSER));
    }

    @Test
    void usesOneDayTtl() throws IOException {
        settings = new LinkSettings(settings.baseUrl(), Duration.ofDays(1), 5, 1000);
        restart(NOW);
        var link = service.create(URL, null);
        assertEquals(NOW.plus(Duration.ofDays(1)), link.expiresAt());
        restart(link.expiresAt());
        assertTrue(service.list().isEmpty());
    }

    @Test
    void notifiesOnlyOwner() throws IOException {
        var link = service.create(URL, 1L);
        service.switchUser(null);
        service.create(URL, null);
        service.visit(link.code(), NO_BROWSER);
        assertTrue(service.notifications().isEmpty());
        service.switchUser(link.owner());
        assertTrue(service.notifications().get(0).contains("Лимит переходов исчерпан"));
    }

    @Test
    void restoresData() throws IOException {
        storage = new Storage(directory.resolve("links.properties"));
        restart(NOW);
        var link = service.create(URL, 2L);
        link = service.visit(link.code(), NO_BROWSER);
        restart(NOW);
        assertEquals(link.owner(), service.user());
        assertEquals(List.of(link), service.list());
    }

    @Test
    void opensOriginalUrl() throws IOException {
        var link = service.create(URL, null);
        var opened = new ArrayList<URI>();
        service.visit(service.shortUrl(link), opened::add);
        assertEquals(List.of(URI.create(URL)), opened);
    }

    @Test
    void handlesConsoleCommandsAndInvalidInput() throws IOException {
        var link = service.create(URL, 1L);
        var opened = new ArrayList<URI>();
        String output = console("help\ncreate " + URL + " abc\nuser zzzzzzzz-zzzz-zzzz-zzzz-zzzzzzzzzzzz\n"
                + service.shortUrl(link) + "\nlist\nexit\n", opened::add);
        assertEquals(List.of(link.target()), opened);
        assertTrue(output.contains("Ошибка: лимит должен быть целым числом."));
        assertTrue(output.contains("Ошибка: Некорректный UUID пользователя."));
        assertTrue(output.contains("Уведомление:"));
    }

    @Test
    void loadsConfig() throws IOException {
        Path file = directory.resolve("config.properties");
        Files.writeString(file, "links.ttl=PT2H\nlinks.defaultLimit=3\nlinks.maxLimit=9\n");
        var loaded = Config.load(file).links();
        assertEquals(Duration.ofHours(2), loaded.ttl());
        assertEquals(3, loaded.defaultLimit());
        assertEquals(9, loaded.maxLimit());
    }

    private void restart(Instant now) throws IOException {
        service = new LinkService(settings, storage, Clock.fixed(now, ZoneOffset.UTC));
    }

    private String console(String commands, LinkService.Browser browser) throws IOException {
        StringWriter text = new StringWriter();
        new Console(service, new StringReader(commands), new PrintWriter(text, true), browser).run();
        return text.toString();
    }
}

package ru.promoit.shortener.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class LinkService {
    private static final String LIMIT_REACHED = "Лимит переходов исчерпан. Создайте новую ссылку или увеличьте лимит командой edit.";

    public interface Browser {
        void open(URI target) throws IOException;
    }

    private final LinkSettings settings;
    private final StateStore storage;
    private final Clock clock;
    private final StateStore.State state;

    public LinkService(LinkSettings settings, StateStore storage, Clock clock) throws IOException {
        this.settings = settings;
        this.storage = storage;
        this.clock = clock;
        state = storage.load();
        cleanup();
    }

    public synchronized UUID user() {
        return state.user;
    }

    public synchronized void switchUser(UUID user) {
        if (user != null && !state.users.contains(user)) {
            throw new IllegalArgumentException("Неизвестный UUID пользователя.");
        }
        state.user = user;
        save();
    }

    public synchronized Link create(String url, Long limit) {
        URI target = parseUrl(url);
        long actualLimit = checkedLimit(limit == null ? settings.defaultLimit() : limit);
        cleanup();
        String code;
        do {
            code = UUID.randomUUID().toString().substring(0, 8);
        } while (state.links.containsKey(code) || state.retired.containsKey(code));
        UUID owner = state.user == null ? UUID.randomUUID() : state.user;
        Link link = new Link(code, owner, target, clock.instant().plus(settings.ttl()), actualLimit, 0);
        state.user = owner;
        state.users.add(owner);
        return saveLink(link);
    }

    public synchronized List<Link> list() {
        cleanup();
        return state.links.values().stream().filter(link -> link.owner().equals(state.user)).toList();
    }

    public synchronized Link edit(String reference, long limit, String url) {
        Link link = owned(reference);
        checkedLimit(limit);
        if (limit < link.visits()) {
            throw new IllegalArgumentException("Новый лимит меньше числа уже выполненных переходов: " + link.visits());
        }
        return saveLink(new Link(link.code(), link.owner(), url == null ? link.target() : parseUrl(url),
                link.expiresAt(), limit, link.visits()));
    }

    public synchronized void delete(String reference) {
        Link link = owned(reference);
        state.links.remove(link.code());
        state.retired.put(link.code(), "Ссылка удалена владельцем. Создайте новую командой create.");
        save();
    }

    public synchronized Link visit(String reference, Browser browser) throws IOException {
        Link link = find(reference);
        if (link.visits() >= link.limit()) {
            throw new IllegalArgumentException(LIMIT_REACHED);
        }
        browser.open(link.target());
        return saveLink(new Link(link.code(), link.owner(), link.target(), link.expiresAt(), link.limit(), link.visits() + 1));
    }

    public synchronized int cleanup() {
        List<Link> expired = state.links.values().stream()
                .filter(link -> !clock.instant().isBefore(link.expiresAt())).toList();
        for (Link link : expired) {
            String message = "Срок жизни истёк, ссылка удалена. Создайте новую командой create.";
            state.links.remove(link.code());
            state.retired.put(link.code(), message);
            notify(link, message);
        }
        if (!expired.isEmpty()) {
            save();
        }
        return expired.size();
    }

    public synchronized List<String> notifications() {
        cleanup();
        List<String> messages = state.notices.remove(state.user);
        if (messages == null) {
            return new ArrayList<>();
        }
        save();
        return messages;
    }

    public String shortUrl(Link link) {
        return settings.baseUrl() + "/" + link.code();
    }

    private Link find(String reference) {
        cleanup();
        String prefix = settings.baseUrl() + "/";
        String code = reference.startsWith(prefix) ? reference.substring(prefix.length()) : reference;
        Link link = state.links.get(code);
        if (link == null) {
            throw new IllegalArgumentException(state.retired.getOrDefault(code, "Ссылка не найдена. Создайте новую командой create."));
        }
        return link;
    }

    private Link owned(String reference) {
        Link link = find(reference);
        if (!link.owner().equals(state.user)) {
            throw new IllegalArgumentException("Изменять и удалять ссылку может только её владелец: user <UUID>.");
        }
        return link;
    }

    private long checkedLimit(long limit) {
        if (limit < 1 || limit > settings.maxLimit()) {
            throw new IllegalArgumentException("Лимит должен быть от 1 до " + settings.maxLimit() + ".");
        }
        return limit;
    }

    private static URI parseUrl(String text) {
        URI uri = URI.create(text);
        if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null) {
            throw new IllegalArgumentException("Укажите полный HTTP(S) URL, например https://example.com/page.");
        }
        if (uri.getPort() == 0 || uri.getPort() > 65535) {
            throw new IllegalArgumentException("Порт должен быть от 1 до 65535.");
        }
        return uri;
    }

    private Link saveLink(Link link) {
        Link previous = state.links.put(link.code(), link);
        if (link.visits() == link.limit() && previous != null && previous.visits() < previous.limit()) {
            notify(link, LIMIT_REACHED);
        }
        save();
        return link;
    }

    private void notify(Link link, String message) {
        state.notices.computeIfAbsent(link.owner(), owner -> new ArrayList<>()).add(shortUrl(link) + ": " + message);
    }

    private void save() {
        try {
            storage.save(state);
        } catch (IOException e) {
            throw new UncheckedIOException("Не удалось сохранить данные.", e);
        }
    }
}

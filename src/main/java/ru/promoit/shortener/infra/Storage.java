package ru.promoit.shortener.infra;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Collectors;
import ru.promoit.shortener.core.Link;
import ru.promoit.shortener.core.StateStore;
import ru.promoit.shortener.core.StateStore.State;

public final class Storage implements StateStore {
    private final Path file;

    public Storage(Path file) throws IOException {
        this.file = file.toAbsolutePath();
        Files.createDirectories(this.file.getParent());
    }

    @Override
    public State load() throws IOException {
        State state = new State();
        if (!Files.exists(file)) {
            return state;
        }
        Properties p = new Properties();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(reader);
            for (String id : p.getProperty("users").split(",")) {
                if (!id.isEmpty()) {
                    state.users.add(UUID.fromString(id));
                }
            }
            String user = p.getProperty("user");
            state.user = user.isEmpty() ? null : UUID.fromString(user);
            for (String key : p.stringPropertyNames()) {
                if (key.startsWith("link.")) {
                    String code = key.substring(5);
                    String[] v = p.getProperty(key).split("\t");
                    state.links.put(code, new Link(code, UUID.fromString(v[0]), URI.create(v[1]),
                            Instant.parse(v[2]), Long.parseLong(v[3]), Long.parseLong(v[4])));
                } else if (key.startsWith("retired.")) {
                    state.retired.put(key.substring(8), p.getProperty(key));
                } else if (key.startsWith("notice.")) {
                    var messages = new ArrayList<String>();
                    Collections.addAll(messages, p.getProperty(key).split("\n"));
                    state.notices.put(UUID.fromString(key.substring(7)), messages);
                }
            }
            return state;
        } catch (RuntimeException e) {
            throw new IOException("Не удалось прочитать хранилище " + file + ". Исходный файл не изменён.", e);
        }
    }

    @Override
    public void save(State state) throws IOException {
        Properties p = new Properties();
        p.setProperty("user", state.user == null ? "" : state.user.toString());
        p.setProperty("users", state.users.stream().map(UUID::toString).sorted().collect(Collectors.joining(",")));
        state.links.forEach((code, link) -> p.setProperty("link." + code,
                link.owner() + "\t" + link.target() + "\t" + link.expiresAt() + "\t" + link.limit() + "\t" + link.visits()));
        state.retired.forEach((code, message) -> p.setProperty("retired." + code, message));
        state.notices.forEach((owner, messages) -> p.setProperty("notice." + owner, String.join("\n", messages)));
        Path temp = file.getParent().resolve(".shortener.tmp");
        Files.deleteIfExists(temp);
        Files.createFile(temp);
        try {
            try (var writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                p.store(writer, null);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}

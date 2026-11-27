package ru.promoit.shortener.core;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public interface StateStore {
    final class State {
        public UUID user;
        public final Set<UUID> users = new HashSet<>();
        public final Map<String, Link> links = new LinkedHashMap<>();
        public final Map<String, String> retired = new HashMap<>();
        public final Map<UUID, List<String>> notices = new HashMap<>();
    }

    State load() throws IOException;

    void save(State state) throws IOException;
}

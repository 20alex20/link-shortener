package ru.promoit.shortener.ui;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Reader;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import ru.promoit.shortener.core.Link;
import ru.promoit.shortener.core.LinkService;

public final class Console {
    private final LinkService service;
    private final BufferedReader input;
    private final PrintWriter out;
    private final LinkService.Browser browser;

    public Console(LinkService service, Reader input, PrintWriter out, LinkService.Browser browser) {
        this.service = service;
        this.input = new BufferedReader(input);
        this.out = out;
        this.browser = browser;
    }

    public void run() throws IOException {
        out.println("Сервис коротких ссылок. Справка: help. Выход: exit.");
        out.println(user());
        notifications();
        while (true) {
            out.print("> ");
            out.flush();
            String line = input.readLine();
            if (line == null || line.trim().equalsIgnoreCase("exit")) break;
            if (line.isBlank()) continue;
            try {
                out.println(execute(line.trim().split("\\s+")));
            } catch (ArrayIndexOutOfBoundsException e) {
                out.println("Недостаточно аргументов. Справка: help.");
            } catch (NumberFormatException e) {
                out.println("Ошибка: лимит должен быть целым числом.");
            } catch (IllegalArgumentException | IOException e) {
                out.println("Ошибка: " + e.getMessage());
            }
            notifications();
        }
        out.println("До свидания! Данные сохранены.");
    }

    private String execute(String[] args) throws IOException {
        return switch (args[0].toLowerCase(Locale.ROOT)) {
            case "create" -> {
                var link = service.create(args[1], args.length > 2 ? Long.valueOf(args[2]) : null);
                yield "UUID владельца: " + link.owner() + ". Сохраните его.\nСоздана ссылка: " + describe(link);
            }
            case "open" -> open(args[1]);
            case "list" -> {
                var links = service.list();
                yield links.isEmpty() ? "У текущего пользователя нет ссылок. Создать: create <URL> [лимит]."
                        : links.stream().map(this::describe).collect(Collectors.joining("\n"));
            }
            case "edit" -> describe(service.edit(args[1], Long.parseLong(args[2]), args.length > 3 ? args[3] : null));
            case "delete" -> {
                service.delete(args[1]);
                yield "Ссылка удалена.";
            }
            case "user" -> {
                if (args.length > 1) service.switchUser(args[1].equalsIgnoreCase("new") ? null : parseUuid(args[1]));
                yield user();
            }
            case "notifications" -> "";
            case "help" -> """
                    create <URL> [лимит]                  Создать ссылку и получить UUID
                    open <ссылка или код>                 Открыть исходный URL (можно ввести ссылку без open)
                    list                                  Мои ссылки и статистика
                    edit <ссылка или код> <лимит> [URL]   Изменить свою ссылку, TTL не меняется
                    delete <ссылка или код>               Удалить свою ссылку
                    user [new|UUID]                       Показать/сменить пользователя
                    notifications                         Получить уведомления
                    help / exit                           Справка / выход
                    Пример: create https://example.com/article 3
                    """;
            default -> open(args[0]);
        };
    }

    private String describe(Link link) {
        return service.shortUrl(link) + " -> " + link.target() + " | переходы: " + link.visits() + "/" + link.limit()
                + " | до: " + link.expiresAt() + (link.visits() == link.limit() ? " | ЗАБЛОКИРОВАНА" : " | АКТИВНА");
    }

    private String open(String reference) throws IOException {
        var link = service.visit(reference, browser);
        return "Открыт URL: " + link.target() + ". Осталось переходов: " + (link.limit() - link.visits())
                + (link.visits() == link.limit() ? ". Создайте новую ссылку командой create." : "");
    }

    private String user() {
        return service.user() == null ? "UUID появится при первом create. Для возврата: user <UUID>."
                : "Текущий UUID: " + service.user();
    }

    private static UUID parseUuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Некорректный UUID пользователя.");
        }
    }

    private void notifications() {
        service.notifications().forEach(message -> out.println("Уведомление: " + message));
    }
}

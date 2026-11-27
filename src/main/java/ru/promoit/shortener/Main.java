package ru.promoit.shortener;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import ru.promoit.shortener.core.LinkService;
import ru.promoit.shortener.infra.Config;
import ru.promoit.shortener.infra.DesktopBrowser;
import ru.promoit.shortener.infra.Storage;
import ru.promoit.shortener.ui.Console;

public final class Main {
    public static void main(String[] args) {
        if (!(args.length == 0 || args.length == 2 && args[0].equals("--config"))) {
            System.err.println("Запуск: ./gradlew --quiet --console=plain run [--args=\"--config <файл>\"]");
            System.exit(1);
        }
        PrintWriter out = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
        try {
            Config config = Config.load(Path.of(args.length == 0 ? "config.properties" : args[1]));
            LinkService service = new LinkService(config.links(), new Storage(config.dataFile()), Clock.systemUTC());
            var scheduler = Executors.newSingleThreadScheduledExecutor();
            try {
                scheduler.scheduleWithFixedDelay(() -> {
                    try {
                        int removed = service.cleanup();
                        if (removed > 0) {
                            out.println("(Срок жизни истёк: автоматически удалено ссылок: " + removed
                                    + ". Владельцам сохранены уведомления.)");
                        }
                    } catch (java.io.UncheckedIOException e) {
                        out.println("Ошибка автоудаления: " + e.getMessage());
                    }
                }, config.cleanupInterval().toMillis(), config.cleanupInterval().toMillis(), TimeUnit.MILLISECONDS);
                new Console(service, new InputStreamReader(System.in, StandardCharsets.UTF_8),
                        out, new DesktopBrowser()).run();
            } finally {
                scheduler.shutdown();
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Ошибка: " + e.getMessage());
            System.exit(1);
        }
    }
}

package ru.promoit.shortener.infra;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import ru.promoit.shortener.core.LinkService;

public final class DesktopBrowser implements LinkService.Browser {
    @Override
    public void open(URI target) throws IOException {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            throw new IOException("Браузер недоступен: запустите сервис в графической среде.");
        }
        Desktop.getDesktop().browse(target);
    }
}

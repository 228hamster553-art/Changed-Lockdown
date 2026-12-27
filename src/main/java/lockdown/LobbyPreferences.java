package lockdown;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraftforge.fml.loading.FMLPaths;

final class LobbyPreferences {
    enum Palette {
        GRAPHITE("Графит", 0xff101214, 0xff16191c, 0xff25292e, 0xffa8c1be),
        COLD("Холодная", 0xff0d151c, 0xff141e27, 0xff22313c, 0xff99bfd8),
        AMBER("Янтарная", 0xff171310, 0xff201a15, 0xff322820, 0xffd7b58c);

        final String label;
        final int background;
        final int panel;
        final int border;
        final int accent;

        Palette(String label, int background, int panel, int border, int accent) {
            this.label = label;
            this.background = background;
            this.panel = panel;
            this.border = border;
            this.accent = accent;
        }
    }

    private static final System.Logger LOG = System.getLogger("Lockdown");
    private static LobbyPreferences instance;
    private static final String FILE = "lockdown-client.properties";

    Palette palette = Palette.GRAPHITE;
    int volume = 28;
    int disabledTracks;
    boolean voiceKeysConfigured;

    static LobbyPreferences get() {
        if (instance == null) instance = new LobbyPreferences();
        return instance;
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE);
    }

    private LobbyPreferences() {
        if (!Files.isRegularFile(file())) return;
        var settings = new Properties();
        try (var input = Files.newInputStream(file())) {
            settings.load(input);
            palette = Palette.values()[readNumber(settings, "palette", 0, Palette.values().length - 1)];
            volume = readNumber(settings, "volume", 28, 100);
            disabledTracks = readNumber(settings, "disabledTracks", 0, 31);
            voiceKeysConfigured = Boolean.parseBoolean(settings.getProperty("voiceKeysConfigured"));
        } catch (IOException | IllegalArgumentException e) {
            LOG.log(System.Logger.Level.WARNING, "Unable to load Lockdown client settings", e);
        }
    }

    private static int readNumber(Properties settings, String key, int fallback, int max) {
        try {
            return Math.max(0, Math.min(max, Integer.parseInt(settings.getProperty(key))));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    void save() {
        var settings = new Properties();
        settings.setProperty("palette", Integer.toString(palette.ordinal()));
        settings.setProperty("volume", Integer.toString(volume));
        settings.setProperty("disabledTracks", Integer.toString(disabledTracks));
        settings.setProperty("voiceKeysConfigured", Boolean.toString(voiceKeysConfigured));
        try {
            Files.createDirectories(file().getParent());
            try (var output = Files.newOutputStream(file())) {
                settings.store(output, "Changed: Lockdown");
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Unable to save Lockdown client settings", e);
        }
    }
}

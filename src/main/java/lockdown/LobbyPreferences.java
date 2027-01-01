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
        AMBER("Янтарная", 0xff171310, 0xff201a15, 0xff322820, 0xffd7b58c),
        MINT("Мята", 0xff0f1815, 0xff15241e, 0xff203a30, 0xff95dbc0),
        VIOLET("Сирень", 0xff15111b, 0xff20172a, 0xff352644, 0xffcbb0ed),
        CRIMSON("Бордовая", 0xff1a1014, 0xff25171d, 0xff442831, 0xffeda9b8),
        STEEL("Сталь", 0xff131418, 0xff1c1e23, 0xff333741, 0xffc8ccd5),
        COBALT("Кобальт", 0xff101523, 0xff161e33, 0xff253656, 0xffa4bdff),
        CUSTOM("Свой цвет", 0xff101214, 0xff16191c, 0xff25292e, 0xffa8c1be);

        final String label;
        final Theme theme;

        Palette(String label, int background, int panel, int border, int accent) {
            this.label = label;
            theme = new Theme(background, panel, border, accent);
        }
    }

    static final class Theme {

        final int background;
        final int panel;
        final int border;
        final int accent;

        Theme(int background, int panel, int border, int accent) {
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
    private int customColor = 0xa8c1be;
    private Theme customTheme = tinted(customColor);
    int volume = 28;

    Theme theme() {
        return palette == Palette.CUSTOM ? customTheme : palette.theme;
    }

    int customColor() {
        return customColor;
    }

    void selectColor(int rgb) {
        palette = Palette.CUSTOM;
        customColor = rgb;
        customTheme = tinted(rgb);
    }

    private static Theme tinted(int rgb) {
        var color = new java.awt.Color(rgb);
        float[] hsv = java.awt.Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        int background = java.awt.Color.HSBtoRGB(hsv[0], hsv[1] * .46f, .09f);
        int panel = java.awt.Color.HSBtoRGB(hsv[0], hsv[1] * .52f, .15f);
        int border = java.awt.Color.HSBtoRGB(hsv[0], hsv[1] * .52f, .29f);
        int accent = java.awt.Color.HSBtoRGB(hsv[0], hsv[1] * .65f, Math.max(.80f, hsv[2]));
        return new Theme(background, panel, border, accent);
    }
    int disabledTracks;
    boolean voiceKeysConfigured;
    boolean autoUpdate;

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
            customColor = readNumber(settings, "customColor", customColor, 0xffffff);
            customTheme = tinted(customColor);
            volume = readNumber(settings, "volume", 28, 100);
            disabledTracks = readNumber(settings, "disabledTracks", 0, (1 << LobbyMusic.Track.values().length) - 1);
            voiceKeysConfigured = Boolean.parseBoolean(settings.getProperty("voiceKeysConfigured"));
            autoUpdate = Boolean.parseBoolean(settings.getProperty("autoUpdate"));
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
        settings.setProperty("customColor", Integer.toString(customColor));
        settings.setProperty("volume", Integer.toString(volume));
        settings.setProperty("disabledTracks", Integer.toString(disabledTracks));
        settings.setProperty("voiceKeysConfigured", Boolean.toString(voiceKeysConfigured));
        settings.setProperty("autoUpdate", Boolean.toString(autoUpdate));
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

package lockdown;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.locale.Language;

final class BindingLabel {
    private static final Map<String, String> ENGLISH = loadEnglish();

    private BindingLabel() {}

    static String of(KeyMapping binding) {
        return fromId(binding.m_90865_());
    }

    static String fromId(String id) {
        return switch (id) {
            case "key.mouse.left" -> "ЛКМ";
            case "key.mouse.right" -> "ПКМ";
            case "key.mouse.middle" -> "СКМ";
            default -> {
                String english = ENGLISH.get(id);
                if (english != null) yield english;
                String prefix = "key.keyboard.";
                if (id.startsWith(prefix) && id.length() == prefix.length() + 1) {
                    yield id.substring(prefix.length()).toUpperCase(Locale.ROOT);
                }
                if (id.startsWith("key.mouse.")) yield "Mouse " + id.substring("key.mouse.".length());
                if (id.startsWith("scancode.")) yield "Scan Code " + id.substring("scancode.".length());
                yield id;
            }
        };
    }

    private static Map<String, String> loadEnglish() {
        var labels = new HashMap<String, String>();
        try (var stream = Language.class.getResourceAsStream("/assets/minecraft/lang/en_us.json")) {
            if (stream == null) return Map.of();
            Language.m_128108_(stream, (key, value) -> {
                if (key.startsWith("key.")) labels.put(key, value);
            });
        } catch (IOException error) {
            System.getLogger("Lockdown").log(System.Logger.Level.WARNING, "Could not read English key names", error);
        }
        return Map.copyOf(labels);
    }
}

package lockdown;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipInputStream;
import net.minecraft.nbt.NbtIo;

final class MapTemplate {
    static final Set<String> DATA = Set.of("lockdown_layout", "lockdown_arena", "lockdown_access",
            "lockdown_floor_loot", "lockdown_vents", "lockdown_intercom", "lockdown_facility_wiring");

    private MapTemplate() {}

    static boolean allowed(String name) {
        if (name.matches("region/r\\.-?\\d+\\.-?\\d+\\.mca")) return true;
        return name.startsWith("data/") && name.endsWith(".dat")
                && DATA.contains(name.substring(5, name.length() - 4));
    }

    static MapLayout install(Path root) throws IOException {
        InputStream custom = MapTemplate.class.getResourceAsStream("/lockdown/main-map.zip");
        boolean packaged = custom != null;
        InputStream source = packaged ? custom : MapTemplate.class.getResourceAsStream("/lockdown/b01.zip");
        if (source == null) throw new IOException("Отсутствует шаблон карты");
        var created = new ArrayList<Path>();
        var names = new HashSet<String>();
        try (var zip = new ZipInputStream(source)) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                String name = entry.getName();
                if (entry.isDirectory() || !allowed(name) || !names.add(name) || names.size() > 512) {
                    throw new IOException("Недопустимый файл шаблона: " + name);
                }
                Path destination = root.resolve(name);
                Files.createDirectories(destination.getParent());
                try (var stream = Files.newOutputStream(destination, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                    created.add(destination);
                    long length = 0;
                    byte[] buffer = new byte[16384];
                    for (int count; (count = zip.read(buffer)) != -1; ) {
                        length += count;
                        if (length > 512 * 1024 * 1024L) throw new IOException("Слишком большой файл шаблона");
                        stream.write(buffer, 0, count);
                    }
                }
            }
            if (!names.contains("data/lockdown_arena.dat") || names.stream().noneMatch(n -> n.startsWith("region/"))) {
                throw new IOException("Шаблон не содержит арену");
            }
            if (!packaged) return null;
            Path settings = root.resolve("data/" + MapLayout.ID + ".dat");
            if (!Files.isRegularFile(settings)) throw new IOException("Шаблон не содержит разметку");
            var layout = new MapLayout(NbtIo.m_128937_(settings.toFile()).m_128469_("data"));
            if (layout.arena == null || layout.lobby == null || layout.lobbyEntry == null
                    || layout.training == null || layout.trainingEntry == null) {
                throw new IOException("Не настроены комплекс, лобби или полигон");
            }
            return layout;
        } catch (IOException | RuntimeException error) {
            for (var path : created) {
                try { Files.deleteIfExists(path); }
                catch (IOException failure) { error.addSuppressed(failure); }
            }
            throw error;
        }
    }
}

package lockdown;

import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

final class MapExport {
    private static final int SECTOR = 4096;
    private static final int HEADER = SECTOR * 2;
    private record Region(int x, int z) {
        String name() { return "region/r." + x + "." + z + ".mca"; }
    }

    private MapExport() {}

    static Path export(ServerLevel level, MapLayout map) throws IOException {
        var server = level.m_7654_();
        var regions = new LinkedHashMap<Region, BitSet>();
        for (var area : map.exportAreas()) {
            for (int x = area.min().m_123341_() >> 4; x <= area.max().m_123341_() >> 4; x++) {
                for (int z = area.min().m_123343_() >> 4; z <= area.max().m_123343_() >> 4; z++) {
                    var region = new Region(x >> 5, z >> 5);
                    regions.computeIfAbsent(region, ignored -> new BitSet(1024)).set((x & 31) + (z & 31) * 32);
                    level.m_6325_(x, z);
                }
            }
        }
        InteractiveLobby.captureNpcs(level, map);
        map.m_77762_();
        if (!server.m_129885_(true, true, true)) throw new IOException("Не удалось сохранить мир.");
        Path root = server.m_129843_(LevelResource.f_78182_);
        Path directory = root.resolve("lockdown-exports");
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "building-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(temporary))) {
                for (var region : regions.entrySet()) writeRegion(root, zip, region);
                for (String id : MapTemplate.DATA) {
                    String name = "data/" + id + ".dat";
                    var file = root.resolve(name);
                    if (Files.isRegularFile(file)) {
                        zip.putNextEntry(new ZipEntry(name));
                        if (id.equals("lockdown_arena") || id.equals("lockdown_access")) writePortableData(id, file, zip);
                        else Files.copy(file, zip);
                        zip.closeEntry();
                    }
                }
            }
            Path result = directory.resolve("lockdown-map-" + Instant.now().toEpochMilli() + ".zip");
            return Files.move(temporary, result).toAbsolutePath();
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void writePortableData(String id, Path file, ZipOutputStream zip) throws IOException {
        var saved = net.minecraft.nbt.NbtIo.m_128937_(file.toFile());
        var data = saved.m_128469_("data");
        if (id.equals("lockdown_arena")) {
            for (String flag : java.util.List.of("Training", "NewTrainingLayout", "StandardInstalled", "ExitsInstalled")) {
                data.m_128473_(flag);
            }
        } else data.m_128473_("B01");
        var bytes = new java.io.ByteArrayOutputStream();
        net.minecraft.nbt.NbtIo.m_128947_(saved, bytes);
        bytes.writeTo(zip);
    }

    private static void writeRegion(Path root, ZipOutputStream zip, Map.Entry<Region, BitSet> region) throws IOException {
        String name = region.getKey().name();
        try (var source = new RandomAccessFile(root.resolve(name).toFile(), "r")) {
            var header = ByteBuffer.allocate(HEADER);
            int nextSector = 2;
            for (int slot = region.getValue().nextSetBit(0); slot >= 0; slot = region.getValue().nextSetBit(slot + 1)) {
                source.seek(slot * 4L);
                int address = source.readInt();
                int count = address & 255;
                if (count == 0) throw new IOException("Не сохранён чанк " + chunk(region.getKey(), slot));
                header.putInt(slot * 4, (nextSector << 8) | count);
                nextSector += count;
            }
            zip.putNextEntry(new ZipEntry(name));
            zip.write(header.array());
            for (int slot = region.getValue().nextSetBit(0); slot >= 0; slot = region.getValue().nextSetBit(slot + 1)) {
                source.seek(slot * 4L);
                int address = source.readInt();
                int count = address & 255;
                source.seek((long) (address >>> 8) * SECTOR);
                int length = source.readInt();
                if (length <= 0 || length > count * SECTOR - 4) throw new IOException("Повреждён чанк " + chunk(region.getKey(), slot));
                byte[] data = new byte[count * SECTOR];
                ByteBuffer.wrap(data).putInt(length);
                try { source.readFully(data, 4, length); }
                catch (EOFException e) { throw new IOException("Неполный чанк " + chunk(region.getKey(), slot), e); }
                if ((data[4] & 128) != 0) throw new IOException("Слишком большой чанк " + chunk(region.getKey(), slot));
                zip.write(data);
            }
            zip.closeEntry();
        }
    }

    private static String chunk(Region region, int slot) {
        return (region.x() * 32 + slot % 32) + ", " + (region.z() * 32 + slot / 32);
    }
}

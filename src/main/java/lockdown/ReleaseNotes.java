package lockdown;

import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import net.minecraft.client.Minecraft;

final class ReleaseNotes {
    static final String REPOSITORY = "https://github.com/228hamster553-art/Changed-Lockdown";
    private static final String RELEASE_API = "https://api.github.com/repos/228hamster553-art/Changed-Lockdown/releases?per_page=30";
    record Release(String version, String date, String body, String link, String name, String summary) {
        String title() { return name == null || name.isBlank() ? "Обновление " + version : name; }

        String description() {
            if (summary != null && !summary.isBlank()) return summary;
            String intro = body.strip().split("\\R", 2)[0].strip();
            if (!intro.matches("^[#*+\\->].*")) return intro;
            return body.lines().map(String::strip).filter(line -> line.matches("^[-*]\\s+.+"))
                    .map(line -> line.substring(2).strip()).findFirst().orElse("");
        }

        String changes() {
            String text = body.strip();
            String description = description();
            if ((summary == null || summary.isBlank()) && !description.isEmpty() && text.startsWith(description))
                return text.substring(description.length()).strip();
            return text;
        }
    }
    private record Published(String tag_name, String published_at, String body, String html_url, boolean draft, String name) {}
    static final String INSTALLED = DirectoryHttp.VERSION;
    private static String seen = "";
    private static List<Release> notes = List.of();
    private static long nextCheck;
    private static boolean initialized, checking, offline;

    static List<Release> notes() { return notes; }
    static Release installed() { return notes.stream().filter(r -> compare(r.version, INSTALLED) == 0).findFirst().orElse(null); }
    static Release available() { return notes.stream().filter(r -> compare(r.version, INSTALLED) > 0).findFirst().orElse(null); }
    static boolean unseen() { return installed() != null && !INSTALLED.equals(seen); }

    static void markSeen() {
        seen = INSTALLED;
        try { DirectoryHttp.save(DirectoryHttp.file("release-seen.txt"), seen); } catch (IOException ignored) {}
    }

    private static int compare(String a, String b) {
        String[] left = a.split("-", 2), right = b.split("-", 2);
        String[] x = left[0].split("\\."), y = right[0].split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            var lhs = new java.math.BigInteger(i < x.length ? x[i] : "0");
            var rhs = new java.math.BigInteger(i < y.length ? y[i] : "0");
            int order = lhs.compareTo(rhs);
            if (order != 0) return order;
        }
        if (left.length != right.length) return Integer.compare(right.length, left.length);
        return left.length == 1 ? 0 : left[1].compareToIgnoreCase(right[1]);
    }

    private static void merge(Release[] incoming) {
        var all = new TreeMap<String, Release>((a, b) -> compare(b, a));
        notes.forEach(r -> all.put(r.version, r));
        if (incoming != null) for (var r : incoming) {
            if (r != null && r.version != null && r.version.matches("[0-9]+(?:\\.[0-9]+){1,4}(?:-[0-9A-Za-z.]+)?")
                    && r.date != null && r.date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")
                    && r.body != null && !r.body.isBlank() && r.body.length() <= 30000
                    && r.link != null && r.link.startsWith(REPOSITORY + "/releases")) all.put(r.version, r);
        }
        notes = all.values().stream().limit(40).toList();
    }

    static void refresh(Minecraft client) {
        if (!initialized) {
            initialized = true;
            try (var stream = ReleaseNotes.class.getResourceAsStream("/assets/lockdown/releases.json")) {
                if (stream != null) merge(DirectoryHttp.JSON.fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), Release[].class));
            } catch (Exception ignored) {}
            try {
                merge(DirectoryHttp.JSON.fromJson(Files.readString(DirectoryHttp.file("release-cache.json")), Release[].class));
            } catch (Exception ignored) {}
            try { seen = Files.readString(DirectoryHttp.file("release-seen.txt")).strip(); } catch (IOException ignored) {}
        }
        if (checking || System.nanoTime() < nextCheck && nextCheck != 0) return;
        checking = true;
        String directory = ServerDirectory.url();
        var result = directory.isBlank() ? java.util.concurrent.CompletableFuture.<Release[]>failedFuture(new IOException())
                : DirectoryHttp.request(DirectoryHttp.endpoint(directory, "/v1/releases"), "", null, 1024 * 1024)
                        .thenApply(raw -> DirectoryHttp.JSON.fromJson(raw, Release[].class));
        result.exceptionallyCompose(error -> DirectoryHttp.request(URI.create(RELEASE_API), "", null, 1024 * 1024)
                .thenApply(raw -> Arrays.stream(DirectoryHttp.JSON.fromJson(raw, Published[].class))
                        .filter(r -> !r.draft && r.tag_name != null && r.published_at != null && r.published_at.length() >= 10)
                        .map(r -> new Release(r.tag_name.replaceFirst("^[vV]", ""), r.published_at.substring(0, 10), r.body, r.html_url, r.name, ""))
                        .toArray(Release[]::new))).whenComplete((releases, error) -> client.execute(() -> {
            checking = false;
            offline = error != null;
            nextCheck = System.nanoTime() + (offline ? 60L : 900L) * 1_000_000_000L;
            if (error == null) {
                merge(releases);
                try { DirectoryHttp.save(DirectoryHttp.file("release-cache.json"), DirectoryHttp.JSON.toJson(notes)); } catch (IOException ignored) {}
            }
        }));
    }

    private ReleaseNotes() {}
}

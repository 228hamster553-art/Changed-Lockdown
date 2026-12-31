package lockdown;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import lockdown.updater.SignedRelease;
import lockdown.updater.SignedRelease.Build;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.fml.ModList;
import org.apache.maven.artifact.versioning.ComparableVersion;

final class ModUpdates {
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private static final Path PATH = DirectoryHttp.file("updates");
    private static final Path STAGE = PATH.resolve("pending.jar");
    private static List<Build> builds = List.of();
    private static Build ready, downloading;
    private static boolean checking, started, reconnectChecked;
    private static long next;
    private static String notice = "";

    static Build ready() { return ready; }
    static String notice() { return notice; }

    static String dependencies(Build build) {
        if (build == null) return "";
        var missing = new ArrayList<String>();
        if (!DirectoryHttp.installed("changed").equals(build.changed())) missing.add("Changed " + build.changed());
        if (!DirectoryHttp.installed("changed_addon").equals(build.addon())) missing.add("Changed Addon " + build.addon());
        return missing.isEmpty() ? "" : "Требуются " + String.join(" · ", missing);
    }

    static Build latest() {
        var current = new ComparableVersion(DirectoryHttp.VERSION);
        return builds.stream().filter(b -> new ComparableVersion(b.version()).compareTo(current) > 0)
                .max(Comparator.comparing(b -> new ComparableVersion(b.version()))).orElse(null);
    }

    private static InputStream get(URI uri) throws Exception {
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(40))
                .header("User-Agent", "Changed-Lockdown/" + DirectoryHttp.VERSION).build();
        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200 || !"https".equals(response.uri().getScheme())) {
            response.body().close();
            throw new IOException("Official release unavailable");
        }
        return response.body();
    }

    static void check(Minecraft client) {
        if (!started) {
            started = true;
            try {
                Files.createDirectories(PATH);
                Files.writeString(PATH.resolve("started.txt"), DirectoryHttp.VERSION);
            } catch (IOException ignored) {}
        }
        if (checking || downloading != null || next != 0 && System.nanoTime() < next) return;
        checking = true;
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                byte[] channel;
                try (var in = get(URI.create(SignedRelease.CHANNEL))) {
                    channel = in.readNBytes(65537);
                }
                List<Build> releases = SignedRelease.verify(channel);
                DirectoryHttp.save(PATH.resolve("channel.txt"), new String(channel, java.nio.charset.StandardCharsets.US_ASCII));
                client.execute(() -> apply(client, releases, false));
            } catch (Exception e) {
                try {
                    var path = PATH.resolve("channel.txt");
                    var cached = Files.size(path) <= 65536 ? SignedRelease.verify(Files.readAllBytes(path)) : List.<Build>of();
                    client.execute(() -> apply(client, cached, true));
                } catch (Exception ignored) {
                    client.execute(() -> apply(client, List.of(), true));
                }
            }
        });
    }

    private static void apply(Minecraft client, List<Build> releases, boolean offline) {
        checking = false;
        next = System.nanoTime() + TimeUnit.SECONDS.toNanos(offline ? 90 : 900);
        builds = releases;
        notice = offline ? "Официальный канал недоступен" : "";
        Build candidate = latest();
        if (candidate == null) return;
        if (Files.isRegularFile(STAGE)) {
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    SignedRelease.verifyJar(candidate, STAGE);
                    client.execute(() -> ready = candidate);
                } catch (Exception invalid) {
                    if (!offline) client.execute(() -> automatic(client));
                }
            });
        } else if (!offline) automatic(client);
    }

    static void automatic(Minecraft client) {
        var candidate = latest();
        if (LobbyPreferences.get().autoUpdate && candidate != null && dependencies(candidate).isEmpty()
                && !candidate.equals(ready)) download(client, candidate);
    }

    static void download(Minecraft client, Build build) {
        if (checking || downloading != null || build == null || !builds.contains(build) || !dependencies(build).isEmpty()) return;
        downloading = build;
        notice = "Загрузка " + build.version() + "…";
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            Path temp = PATH.resolve("download.tmp");
            try {
                try (var in = get(build.url()); var out = Files.newOutputStream(temp)) {
                    byte[] block = new byte[65536];
                    long total = 0;
                    for (int n; (n = in.read(block)) >= 0;) {
                        total += n;
                        if (total > build.size()) throw new IOException("Unexpected size");
                        out.write(block, 0, n);
                    }
                }
                SignedRelease.verifyJar(build, temp);
                Files.move(temp, STAGE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                client.execute(() -> {
                    ready = build;
                    downloading = null;
                    notice = "";
                });
            } catch (Exception e) {
                try { Files.deleteIfExists(temp); } catch (IOException ignored) {}
                client.execute(() -> {
                    downloading = null;
                    notice = "Не удалось проверить или скачать сборку";
                });
            }
        });
    }

    static void reconnect(Minecraft client) {
        if (reconnectChecked || !(client.f_91080_ instanceof net.minecraft.client.gui.screens.TitleScreen title)) return;
        reconnectChecked = true;
        var file = PATH.resolve("address.txt");
        try {
            var lines = Files.readAllLines(file);
            if (lines.size() != 2 || !DirectoryHttp.VERSION.equals(lines.get(0))) return;
            String address = lines.get(1);
            Files.deleteIfExists(file);
            if (ServerDirectory.validAddress(address)) ServerBrowser.connectTo(title, address, address, -1);
        } catch (IOException ignored) {}
    }

    static void require(Screen parent, String version, String address) {
        var client = Minecraft.m_91087_();
        check(client);
        client.m_91152_(new UpdateScreen(parent, version, address));
    }

    static Build find(String version) {
        return builds.stream().filter(b -> b.version().equals(version)).findFirst().orElse(null);
    }

    static boolean canRestart() { return !launcher().isEmpty(); }

    private static List<String> launcher() {
        String exe = System.getProperty("lockdown.launcher", "");
        String instance = System.getProperty("lockdown.instance", System.getenv("INST_ID"));
        var client = Minecraft.m_91087_();
        if (instance == null && client.f_91069_.toPath().toAbsolutePath().getParent() != null) {
            var game = client.f_91069_.toPath().toAbsolutePath();
            if (List.of("minecraft", ".minecraft").contains(game.getFileName().toString()))
                instance = game.getParent().getFileName().toString();
        }
        if (exe.isBlank() && instance != null) {
            var parent = ProcessHandle.current().parent().flatMap(process -> process.info().command()).orElse("");
            if (parent.toLowerCase(Locale.ROOT).endsWith("prismlauncher.exe")) exe = parent;
        }
        if (exe.isBlank() && instance != null) {
            String programs = System.getenv("LOCALAPPDATA");
            if (programs != null) {
                var prism = Path.of(programs, "Programs", "PrismLauncher", "prismlauncher.exe");
                if (Files.isRegularFile(prism)) exe = prism.toString();
            }
        }
        if (exe.isBlank() || instance == null || instance.isBlank() || !Files.isRegularFile(Path.of(exe))) return List.of();
        return List.of(exe, "--launch", instance);
    }

    static void install(Minecraft client, Build build, String address) {
        if (!build.equals(ready)) return;
        try {
            Path mod = ModList.get().getModFileById("lockdown").getFile().getFilePath();
            if (!Files.isRegularFile(mod) || !mod.getParent().getFileName().toString().equals("mods")) throw new IOException();
            Path helper = PATH.resolve("updater.jar");
            Files.copy(mod, helper, StandardCopyOption.REPLACE_EXISTING);
            String executable = System.getProperty("os.name").startsWith("Windows") ? "javaw.exe" : "java";
            var args = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", executable).toString(),
                    "-cp", helper.toString(), "lockdown.updater.InstallUpdate", mod.toString(), STAGE.toString(),
                    build.version(), Long.toString(ProcessHandle.current().pid())));
            args.addAll(launcher());
            var process = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(PATH.resolve("installer.log").toFile());
            if (address != null) DirectoryHttp.save(PATH.resolve("address.txt"), build.version() + "\\n" + address);
            process.start();
            client.m_91395_();
        } catch (IOException | RuntimeException e) {
            notice = "Обновлятор не запустился";
        }
    }

    private ModUpdates() {}
}

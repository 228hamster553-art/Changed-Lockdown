package lockdown;

import com.google.gson.Gson;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

final class DirectoryHttp {
    static final Gson JSON = new Gson();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    static final String VERSION = ModList.get().getModContainerById("lockdown").orElseThrow().getModInfo().getVersion().toString();

    static String installed(String mod) {
        return ModList.get().getModContainerById(mod).map(container -> container.getModInfo().getVersion().toString()).orElse("");
    }

    static URI endpoint(String base, String path) {
        URI uri = URI.create(base.strip());
        String host = uri.getHost();
        if (host == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()) &&
                (host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]"))))
            throw new IllegalArgumentException("Expected HTTPS directory");
        return URI.create(uri.toString().replaceAll("/+$", "") + path);
    }

    static final class ServiceError extends IOException {
        final int status;
        ServiceError(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    static CompletableFuture<String> request(URI url, String token, Object body, int maximum) {
        var request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(8))
                .header("Accept", "application/json").header("User-Agent", "Changed-Lockdown/" + VERSION);
        if (!token.isBlank()) request.header("Authorization", "Bearer " + token);
        if (body != null) request.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.toJson(body)));
        return HTTP.sendAsync(request.build(), HttpResponse.BodyHandlers.ofInputStream()).thenApplyAsync(response -> {
            try (var stream = response.body()) {
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    String message = "Ошибка сервиса · HTTP " + response.statusCode();
                    try {
                        var error = JSON.fromJson(new String(stream.readNBytes(2048), StandardCharsets.UTF_8),
                                com.google.gson.JsonObject.class);
                        if (error != null && error.has("error")) message = error.get("error").getAsString();
                    } catch (RuntimeException ignored) {}
                    throw new ServiceError(response.statusCode(), message);
                }
                // Bound the bytes and keep the request deadline effective during body reads.
                var bytes = stream.readNBytes(maximum + 1);
                if (bytes.length > maximum) throw new IOException("Response too large");
                return new String(bytes, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }).orTimeout(10, java.util.concurrent.TimeUnit.SECONDS);
    }

    static Throwable cause(Throwable error) {
        while ((error instanceof java.util.concurrent.CompletionException || error instanceof java.io.UncheckedIOException)
                && error.getCause() != null) error = error.getCause();
        return error;
    }

    static Path file(String name) { return FMLPaths.CONFIGDIR.get().resolve("lockdown-" + name); }

    static void save(Path path, String text) throws IOException {
        var temp = Files.createTempFile(path.getParent(), "lockdown-", ".tmp");
        try {
            Files.writeString(temp, text);
            try {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private DirectoryHttp() {}
}

package lockdown;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;

final class OnlineLogin implements OnlineDirectory.Login {
    private static final String DISCOVERY =
            "https://api.github.com/repos/228hamster553-art/Changed-Lockdown/contents/endpoint.json?ref=online-endpoint";
    private static final long DISCOVERY_RETRY = 15_000;
    private static final long DISCOVERY_INTERVAL = 300_000;
    private static final long AUTH_RETRY = 5_000;

    private record Published(String url) {}
    private record GitHubFile(String encoding, String content) {}
    private record Challenge(String challenge) {}
    private record Issued(String token, long expires) {}
    private record Saved(UUID player, String url, String token, long expires) {
        boolean valid(UUID id, String address, long now) {
            return id.equals(player) && address.equals(url) && OnlineDirectory.validToken(token) && expires > now + 30_000;
        }
    }

    private final Minecraft client;
    private CompletableFuture<String> discovery;
    private CompletableFuture<Saved> authenticating;
    private String authUrl = "";
    private long nextDiscovery, nextAuthentication;
    private Saved cached;
    private boolean readCache;

    OnlineLogin(Minecraft client) { this.client = client; }

    @Override public CompletableFuture<OnlineDirectory.Access> access(String explicit) {
        var address = explicit.isEmpty() ? discover() : CompletableFuture.completedFuture(explicit);
        return address.thenCompose(this::authenticate).thenApply(saved ->
                new OnlineDirectory.Access(saved.url(), saved.token(), true));
    }

    private synchronized CompletableFuture<String> discover() {
        long now = System.currentTimeMillis();
        if (discovery != null && (!discovery.isDone() || now < nextDiscovery)) return discovery;
        nextDiscovery = now + DISCOVERY_RETRY;
        discovery = DirectoryHttp.request(URI.create(DISCOVERY + "&slot=" + now / 5000), "", null, 4096)
                .thenApply(raw -> {
                    var file = DirectoryHttp.JSON.fromJson(raw, GitHubFile.class);
                    if (file == null || !"base64".equals(file.encoding()) || file.content() == null)
                        throw new IllegalStateException("Нет публичного адреса Lockdown. Проверьте запуск ретранслятора.");
                    var data = new String(Base64.getMimeDecoder().decode(file.content()), StandardCharsets.UTF_8);
                    var published = DirectoryHttp.JSON.fromJson(data, Published.class);
                    if (published == null || published.url() == null || !published.url().startsWith("https://"))
                        throw new IllegalStateException("Нет публичного адреса Lockdown. Проверьте, запущен ли ретранслятор.");
                    String url = DirectoryHttp.endpoint(published.url(), "").toString();
                    setDiscovered(url);
                    return url;
                });
        return discovery;
    }

    private synchronized void setDiscovered(String url) {
        nextDiscovery = System.currentTimeMillis() + DISCOVERY_INTERVAL;
        ServerDirectory.setDiscoveredUrl(url);
    }

    @Override public synchronized void unreachable(OnlineDirectory.Access access) {
        if (ServerDirectory.configuredUrl().isEmpty() && access.url().equals(ServerDirectory.url()))
            nextDiscovery = Math.min(nextDiscovery, System.currentTimeMillis() + DISCOVERY_RETRY);
    }

    private synchronized CompletableFuture<Saved> authenticate(String url) {
        var user = client.m_91094_();
        UUID player = user.m_240411_();
        if (player == null || user.m_92547_().length() < 16)
            return CompletableFuture.failedFuture(new IllegalStateException("Для поиска войдите в лаунчере в аккаунт Minecraft Java Edition."));
        long now = System.currentTimeMillis();
        if (!readCache) {
            readCache = true;
            try {
                cached = DirectoryHttp.JSON.fromJson(Files.readString(cacheFile(player)), Saved.class);
            } catch (IOException | RuntimeException ignored) {}
        }
        if (cached != null && cached.valid(player, url, now)) return CompletableFuture.completedFuture(cached);
        if (authenticating != null && url.equals(authUrl)
                && (!authenticating.isDone() || now < nextAuthentication)) return authenticating;
        var endpoint = DirectoryHttp.endpoint(url, "/v2/online");
        authUrl = url;
        nextAuthentication = now + AUTH_RETRY;
        authenticating = DirectoryHttp.request(endpoint, "", Map.of("op", "auth_challenge", "uuid", player.toString(),
                "name", user.m_92548_().getName()), 4096).thenApplyAsync(raw -> {
            var response = DirectoryHttp.JSON.fromJson(raw, Challenge.class);
            if (response == null || response.challenge() == null || !response.challenge().matches("[a-f0-9]{32}"))
                throw new IllegalStateException("Сервис не выдал подтверждение входа.");
            try {
                // Authlib talks to the Minecraft session server. The Lockdown API never receives the Minecraft token.
                client.m_91108_().joinServer(user.m_92548_(), user.m_92547_(), response.challenge());
            } catch (com.mojang.authlib.exceptions.AuthenticationException error) {
                throw new CompletionException(new IllegalStateException(
                        "Minecraft не подтвердил аккаунт. Проверьте вход в лаунчере."));
            }
            return response.challenge();
        }).orTimeout(12, TimeUnit.SECONDS).thenCompose(challenge ->
                DirectoryHttp.request(endpoint, "", Map.of("op", "auth_finish", "challenge", challenge), 4096))
                .thenApply(raw -> {
                    var reply = DirectoryHttp.JSON.fromJson(raw, Issued.class);
                    if (reply == null) throw new IllegalStateException("Сервис не выдал личную сессию Lockdown.");
                    var saved = new Saved(player, url, reply.token(), reply.expires());
                    if (!saved.valid(player, url, System.currentTimeMillis()))
                        throw new IllegalStateException("Сервис не выдал личную сессию Lockdown.");
                    save(saved);
                    return saved;
                });
        return authenticating;
    }

    private synchronized void save(Saved saved) {
        if (!saved.url().equals(authUrl)) return;
        cached = saved;
        try {
            DirectoryHttp.save(cacheFile(saved.player()), DirectoryHttp.JSON.toJson(saved));
        } catch (IOException ignored) {}
    }

    @Override public synchronized void invalidate(OnlineDirectory.Access access) {
        if (cached == null || !cached.url().equals(access.url()) || !cached.token().equals(access.token())) return;
        cached = null;
        authenticating = null;
    }

    private static java.nio.file.Path cacheFile(UUID player) { return DirectoryHttp.file("online-session-" + player + ".json"); }
}
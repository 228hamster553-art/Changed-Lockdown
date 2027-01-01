package lockdown;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import static lockdown.LobbyProtocol.Stats;

final class SharedShop {
    record Song(String id, String artist, String title, int price, String spotify, String youtube) {
        LobbyMusic.Track track() { return LobbyMusic.Track.valueOf(id.toUpperCase(java.util.Locale.ROOT)); }
    }
    record Match(String mode, boolean hunter, boolean won, int points, long date) {}
    record Profile(int rounds, int survivorWins, int hunterWins, int kills, int deaths, int tasks,
                   long points, int spent, List<String> owned, List<Song> music, List<Match> history) {}

    private static Profile profile;
    private static boolean busy;
    private static long next;
    private static String status = "";
    private static final List<Song> bundled = bundled();

    private static List<Song> bundled() {
        try (var stream = SharedShop.class.getResourceAsStream("/assets/lockdown/music.json")) {
            if (stream == null) return List.of();
            return List.of(DirectoryHttp.JSON.fromJson(new java.io.InputStreamReader(stream,
                    java.nio.charset.StandardCharsets.UTF_8), Song[].class));
        } catch (java.io.IOException | RuntimeException error) { return List.of(); }
    }

    static boolean owns(String item) { return profile != null && profile.owned.contains(item); }
    static List<Song> songs() { return profile == null ? bundled : profile.music; }
    static List<Match> history() { return profile == null ? List.of() : profile.history; }
    static boolean active() { return OnlineDirectory.configured() && PlayerProgress.mode != WorldStats.Mode.WORLD; }
    static boolean ready() { return profile != null && !busy && status.isEmpty(); }
    static long balance() { return profile == null ? 0 : profile.points - profile.spent; }
    static String status() { return status; }

    static Stats stats(Stats local) {
        if (profile == null) return local;
        int owned = local.owned();
        long skins = local.skins();
        var counts = new HashMap<>(local.extras().counts());
        for (var role : Lockdown.Role.values()) if (owns("class:" + role.id())) owned |= role.purchaseBit();
        for (var skin : HunterSkins.ALL) if (owns("skin:" + skin.id())) skins |= skin.bit();
        for (var id : profile.owned) if (id.startsWith("extra:")) counts.put("owned:" + id.substring(6), 1);
        var extras = new ProfileExtras(counts, local.extras().selections());
        return new Stats(Math.max(local.rounds(), profile.rounds), Math.max(local.survivorWins(), profile.survivorWins),
                Math.max(local.hunterWins(), profile.hunterWins), Math.max(local.kills(), profile.kills),
                Math.max(local.deaths(), profile.deaths), Math.max(local.tasks(), profile.tasks),
                profile.points, profile.spent, owned, skins, local.selected(), extras);
    }

    static void refresh() {
        if (!busy && System.nanoTime() >= next) request(Map.of("op", "shop"));
    }

    static void buy(String item) {
        if (ready()) request(Map.of("op", "buy", "item", item));
    }

    private static void request(Map<String, String> body) {
        if (!OnlineDirectory.configured()) {
            status = "Укажите адрес сервиса и токен в конфиге.";
            return;
        }
        busy = true;
        next = System.nanoTime() + 10_000_000_000L;
        var client = Minecraft.m_91087_();
        DirectoryHttp.request(DirectoryHttp.endpoint(ServerDirectory.url(), "/v2/online"), OnlineDirectory.token(), body, 256 * 1024)
                .thenApply(raw -> DirectoryHttp.JSON.fromJson(raw, Profile.class))
                .whenComplete((reply, failure) -> client.execute(() -> {
                    busy = false;
                    if (failure != null || reply == null || reply.owned == null || reply.music == null || reply.history == null) {
                        status = "Магазин недоступен. Проверьте подключение и баланс.";
                    } else {
                        boolean changed = !reply.equals(profile);
                        profile = reply;
                        status = "";
                        if (changed && PlayerProgress.mode == WorldStats.Mode.PLAYER && client.f_91074_ != null)
                            HealthSync.request(LobbyProtocol.Action.EXTRAS_SYNC, 1, "");
                    }
                    if (client.f_91080_ instanceof LobbyScreen screen) screen.rebuildExtras();
                }));
    }

    private SharedShop() {}
}

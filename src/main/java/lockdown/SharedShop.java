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
    record Offer(int price, boolean hidden) {}
    record Gift(String id, String title, int points, String item) {}
    record Event(String id, String title, int goal, int progress, int points, long until) {}
    record News(String title, String body, long from, long until) {}
    record Profile(int rounds, int survivorWins, int hunterWins, int kills, int deaths, int tasks,
                   long points, int spent, List<String> owned, List<Song> music, List<Match> history,
                   Long balance, Map<String, Offer> offers, Map<String, String> selected, Map<String, Integer> counters,
                   List<Gift> gifts, List<Event> events, List<News> news, String adminUuid) {}

    private static Profile profile;
    private static boolean busy;
    private static long next, revision;
    static long revision() { return revision; }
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
    static boolean active() { return PlayerProgress.mode == WorldStats.Mode.MOD
            || PlayerProgress.mode == WorldStats.Mode.UNSET && Minecraft.m_91087_().f_91074_ == null; }
    static boolean ready() { return profile != null && !busy && status.isEmpty(); }
    static long balance(Stats local) { return active() && profile != null ? balance() : local.balance(); }
    static long balance() { return profile == null ? 0 : profile.balance != null ? profile.balance : profile.points - profile.spent; }
    static String status() { return status; }
    static boolean admin() {
        return profile != null && status.isEmpty() && profile.adminUuid != null &&
                Minecraft.m_91087_().m_91094_().m_240411_().toString().equalsIgnoreCase(profile.adminUuid);
    }

    static List<Gift> gifts() { return profile == null || profile.gifts == null ? List.of() : profile.gifts; }
    static List<Event> events() { return profile == null || profile.events == null ? List.of() : profile.events; }
    static List<News> news() { return profile == null || profile.news == null ? List.of() : profile.news; }
    static String label() {
        return switch (PlayerProgress.mode) {
            case WORLD, PLAYER -> PlayerProgress.mode.label;
            default -> "Модовые сохранения";
        };
    }
    static int price(String id, int local) {
        var offer = active() && profile != null && profile.offers != null ? profile.offers.get(id) : null;
        return offer != null ? offer.price : local;
    }
    static boolean visible(String id, boolean owned) {
        var offer = active() && profile != null && profile.offers != null ? profile.offers.get(id) : null;
        return owned || offer == null || !offer.hidden;
    }

    static Stats stats(Stats local) { return stats(local, true); }

    static Stats stats(Stats local, boolean sharedBalance) {
        if (profile == null) return local;
        int owned = local.owned();
        long skins = local.skins(), selected = local.selected();
        var counts = new HashMap<>(local.extras().counts());
        for (var role : Lockdown.Role.values()) if (owns("class:" + role.id())) owned |= role.purchaseBit();
        for (var skin : HunterSkins.ALL) if (owns("skin:" + skin.id())) skins |= skin.bit();
        for (var id : profile.owned) if (id.startsWith("extra:")) counts.put("owned:" + id.substring(6), 1);
        var choices = new HashMap<>(local.extras().selections());
        if (profile.counters != null) profile.counters.forEach((key, count) -> counts.merge(key, count, Math::max));
        if (profile.selected != null) {
            for (var entry : profile.selected.entrySet()) {
                var key = entry.getKey();
                var item = entry.getValue();
                if (key.startsWith("skin:")) {
                    for (var role : Lockdown.Role.values()) if (key.equals("skin:" + role.id())) {
                        selected &= ~HunterSkins.mask(role);
                        for (var skin : HunterSkins.forRole(role)) if (item.equals("skin:" + skin.id())) selected |= skin.bit();
                    }
                } else if (item.isEmpty()) choices.remove(key);
                else if (item.startsWith("extra:")) choices.put(key, item.substring(6));
            }
        }
        var extras = new ProfileExtras(counts, choices);
        if (!sharedBalance) return new Stats(local.rounds(), local.survivorWins(), local.hunterWins(), local.kills(),
                local.deaths(), local.tasks(), local.points(), local.spent(), owned, skins, selected, extras);
        return new Stats(profile.rounds, profile.survivorWins, profile.hunterWins, profile.kills,
                profile.deaths, profile.tasks, profile.points, profile.spent, owned, skins, selected, extras);
    }

    private static boolean cacheLoaded;

    static void refresh() {
        if (!cacheLoaded) {
            cacheLoaded = true;
            try {
                var file = cache();
                if (java.nio.file.Files.isRegularFile(file) && java.nio.file.Files.size(file) < 256 * 1024) {
                    var saved = DirectoryHttp.JSON.fromJson(java.nio.file.Files.readString(file), Profile.class);
                    if (saved != null && saved.owned != null && saved.music != null && saved.history != null) {
                        profile = saved;
                        status = "Сохранённый профиль · подключение…";
                        revision++;
                    }
                }
            } catch (java.io.IOException | RuntimeException ignored) {}
        }
        if (!busy && System.nanoTime() >= next) request(Map.of("op", "shop"));
    }

    static void buy(String item) {
        if (!ready()) return;
        var offer = profile.offers == null ? null : profile.offers.get(item);
        if (offer == null) request(Map.of("op", "buy", "item", item));
        else request(Map.of("op", "buy", "item", item, "price", Integer.toString(offer.price)));
    }

    static void equip(String slot, String item) {
        if (ready()) request(Map.of("op", "equip", "slot", slot, "item", item));
    }

    static void claim(String id) { if (ready()) request(Map.of("op", "claim", "id", id)); }

    static void reload() { next = 0; refresh(); }

    private static java.nio.file.Path cache() {
        return DirectoryHttp.file("profile-" + Minecraft.m_91087_().m_91094_().m_240411_() + ".json");
    }

    private static void request(Map<String, String> body) {
        if (!OnlineDirectory.configured()) {
            status = "Сервис Lockdown ещё не готов.";
            return;
        }
        busy = true;
        next = System.nanoTime() + 60_000_000_000L;
        var client = Minecraft.m_91087_();
        OnlineDirectory.request(body, Profile.class)
                .whenComplete((reply, failure) -> client.execute(() -> {
                    busy = false;
                    if (failure != null || reply == null || reply.owned == null || reply.music == null || reply.history == null) {
                        next = System.nanoTime() + 15_000_000_000L;
                        var cause = DirectoryHttp.cause(failure);
                        status = cause instanceof DirectoryHttp.ServiceError || cause instanceof IllegalStateException
                                ? cause.getMessage() : "Сервис Lockdown недоступен.";
                    } else {
                        boolean changed = !reply.equals(profile);
                        boolean entitlements = profile == null || !reply.owned.equals(profile.owned)
                                || !java.util.Objects.equals(reply.selected, profile.selected)
                                || !java.util.Objects.equals(reply.counters, profile.counters);
                        profile = reply;
                        if (changed) {
                            try { DirectoryHttp.save(cache(), DirectoryHttp.JSON.toJson(reply)); }
                            catch (java.io.IOException ignored) {}
                        }
                        if (changed) revision++;
                        status = "";
                        if (changed && entitlements && PlayerProgress.mode == WorldStats.Mode.MOD && client.f_91074_ != null)
                            HealthSync.request(LobbyProtocol.Action.EXTRAS_SYNC, 1, "");
                    }
                    if (client.f_91080_ instanceof LobbyScreen screen) screen.rebuildExtras();
                }));
    }

    private SharedShop() {}
}

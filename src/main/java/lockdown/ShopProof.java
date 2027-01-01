package lockdown;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static lockdown.LobbyProtocol.Stats;

final class ShopProof {
    private record Ticket(String proof) {}
    private record Profile(int rounds, int survivorWins, int hunterWins, int kills, int deaths, int tasks,
                           long points, int spent, List<String> owned, Map<String, String> selected,
                           Map<String, Integer> counters) {
        Stats stats() {
            int classes = 0;
            long skins = 0, selectedSkins = 0;
            var counts = new HashMap<>(counters);
            var choices = new HashMap<String, String>();
            for (var role : Lockdown.Role.values()) if (owned.contains("class:" + role.id())) classes |= role.purchaseBit();
            for (var skin : HunterSkins.ALL) {
                String id = "skin:" + skin.id();
                if (!owned.contains(id)) continue;
                skins |= skin.bit();
                if (id.equals(selected.get("skin:" + skin.role().id()))) selectedSkins |= skin.bit();
            }
            for (var item : owned) if (item.startsWith("extra:")) counts.put("owned:" + item.substring(6), 1);
            selected.forEach((key, value) -> {
                if (value.startsWith("extra:") && owned.contains(value)) choices.put(key, value.substring(6));
            });
            return new Stats(rounds, survivorWins, hunterWins, kills, deaths, tasks, points, spent,
                    classes, skins, selectedSkins, new ProfileExtras(counts, choices));
        }
    }

    private static <T> CompletableFuture<T> request(Map<String, ?> body, Class<T> type) {
        if (!OnlineDirectory.configured()) return CompletableFuture.failedFuture(new IllegalStateException("Shop offline"));
        return DirectoryHttp.request(DirectoryHttp.endpoint(ServerDirectory.url(), "/v2/online"), OnlineDirectory.token(),
                body, 64 * 1024).thenApply(json -> DirectoryHttp.JSON.fromJson(json, type));
    }

    static CompletableFuture<String> issue(UUID session, UUID player) {
        return request(Map.of("op", "shop_ticket", "session", session.toString(), "player", player.toString()), Ticket.class).thenApply(Ticket::proof);
    }

    static CompletableFuture<Stats> redeem(String token, UUID session, UUID player, String name, UUID world) {
        return request(Map.of("op", "shop_redeem", "proof", token, "session", session.toString(),
                "player", player.toString(), "name", name, "world", world.toString()), Profile.class).thenApply(Profile::stats);
    }

    private ShopProof() {}
}

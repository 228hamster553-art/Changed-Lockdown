package lockdown;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

final class WorldStats extends SavedData {
    private final Map<UUID, LobbyProtocol.Stats> players = new HashMap<>();

    private WorldStats() {}

    private WorldStats(CompoundTag tag) {
        ListTag entries = tag.m_128437_("Players", 10);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.m_128728_(i);
            if (!entry.m_128403_("Player")) continue;
            players.put(entry.m_128342_("Player"), new LobbyProtocol.Stats(
                    entry.m_128451_("Rounds"), entry.m_128451_("SurvivorWins"), entry.m_128451_("HunterWins"),
                    entry.m_128451_("Kills"), entry.m_128451_("Tasks"), entry.m_128454_("Points")));
        }
    }

    static WorldStats get(MinecraftServer server) {
        return server.m_129783_().m_8895_().m_164861_(WorldStats::new, WorldStats::new, "lockdown_stats");
    }

    LobbyProtocol.Stats player(UUID id) {
        return players.getOrDefault(id, LobbyProtocol.Stats.EMPTY);
    }

    void addPoints(UUID id, int amount) {
        var before = player(id);
        players.put(id, new LobbyProtocol.Stats(before.rounds(), before.survivorWins(), before.hunterWins(),
                before.kills(), before.tasks(), before.points() + amount));
        m_77762_();
    }

    void recordRound(UUID id, boolean hunter, boolean won, int kills, int tasks) {
        var before = player(id);
        players.put(id, new LobbyProtocol.Stats(before.rounds() + 1,
                before.survivorWins() + (!hunter && won ? 1 : 0),
                before.hunterWins() + (hunter && won ? 1 : 0),
                before.kills() + kills,
                before.tasks() + tasks, before.points()));
        m_77762_();
    }

    @Override
    public CompoundTag m_7176_(CompoundTag tag) {
        ListTag entries = new ListTag();
        players.forEach((id, stats) -> {
            CompoundTag entry = new CompoundTag();
            entry.m_128362_("Player", id);
            entry.m_128405_("Rounds", stats.rounds());
            entry.m_128405_("SurvivorWins", stats.survivorWins());
            entry.m_128405_("HunterWins", stats.hunterWins());
            entry.m_128405_("Kills", stats.kills());
            entry.m_128405_("Tasks", stats.tasks());
            entry.m_128356_("Points", stats.points());
            entries.add(entry);
        });
        tag.m_128365_("Players", entries);
        return tag;
    }
}

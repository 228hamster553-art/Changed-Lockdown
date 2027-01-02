package lockdown;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

final class HostWorld {
    private static final String WORLD = "Lockdown-Online";
    private static RoundRules.Mode mode;
    private static String visibility = "invite";
    static String lastAccess() { return visibility; }
    private static boolean saving, checking;

    static void open(LobbyScreen parent, RoundRules.Mode selected, String access) {
        var client = Minecraft.m_91087_();
        mode = selected;
        visibility = access;
        saving = false;
        if (client.m_91392_().m_78255_(WORLD)) {
            client.m_231466_().m_233133_(parent, WORLD);
        } else {
            var settings = new LevelSettings(WORLD, GameType.ADVENTURE, false, Difficulty.NORMAL, false,
                    new GameRules(), WorldDataConfiguration.f_244649_);
            client.m_231466_().m_233157_(WORLD, settings, WorldOptions.m_247394_(), WorldPresets::m_246552_);
        }
    }

    static boolean prepare(Minecraft client) {
        if (mode == null || !PlayerProgress.owner || client.m_91092_() == null) return false;
        if (!WORLD.equals(client.m_91092_().m_129910_().m_5462_())) {
            clear();
            return false;
        }
        if (PlayerProgress.mode != WorldStats.Mode.MOD && !saving) {
            saving = true;
            HealthSync.request(LobbyProtocol.Action.SAVE_MODE, WorldStats.Mode.MOD.ordinal(), "");
        }
        return true;
    }

    static void tick(LobbyScreen screen) {
        if (mode == null || checking || screen.standalone() || PlayerProgress.mode != WorldStats.Mode.MOD) return;
        var state = screen.menuState();
        if (state.joined() || state.phase() != Lockdown.Phase.LOBBY) return;
        if (!SharedShop.ready()) {
            if (!SharedShop.status().isBlank()) screen.notify("Lockdown · " + SharedShop.status());
            return;
        }
        var server = Minecraft.m_91087_().m_91092_();
        var client = Minecraft.m_91087_();
        if (server == null || client.f_91074_ == null) return;
        var id = client.f_91074_.m_20148_();
        checking = true;
        server.execute(() -> {
            boolean ready = WorldStats.get(server).ready(id);
            client.execute(() -> {
                checking = false;
                if (!ready || mode == null || client.m_91092_() != server) return;
                String request = mode.name().toLowerCase(Locale.ROOT) + ":" + visibility + ":1";
                HealthSync.request(LobbyProtocol.Action.CREATE, mode.rules().minutes(), request);
                clear();
            });
        });
    }

    static void clear() {
        mode = null;
        saving = checking = false;
    }

    private HostWorld() {}
}

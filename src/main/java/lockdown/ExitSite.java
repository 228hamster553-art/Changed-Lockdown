package lockdown;

import java.util.Locale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

record ExitSite(ArenaSetup.Point point, double radius, Kind kind) {
    enum Kind {
        PLAIN("Выход", 3, null, Integer.MAX_VALUE),
        CARGO("Грузовой лифт", 2, AccessZone.WAREHOUSE, 2),
        EMERGENCY("Служебный лифт", 0, AccessZone.DEEP, 1),
        GATE("Главный выход 1", 3, null, Integer.MAX_VALUE),
        DECON("Главный выход 2", 3, AccessZone.SAMPLES, Integer.MAX_VALUE),
        RUPTURE("Разлом", 0, null, Integer.MAX_VALUE);

        final String label;
        final int power;
        final AccessZone card;
        final int capacity;

        Kind(String label, int power, AccessZone card, int capacity) {
            this.label = label;
            this.power = power;
            this.card = card;
            this.capacity = capacity;
        }

        static Kind read(String name) {
            for (Kind kind : values()) if (kind.name().equals(name)) return kind;
            return PLAIN;
        }
    }

    static void register(IEventBus bus) {
        DeferredRegister<Block> blocks = DeferredRegister.create(ForgeRegistries.BLOCKS, "lockdown");
        for (Kind kind : Kind.values()) {
            if (kind != Kind.PLAIN && kind != Kind.RUPTURE) {
                blocks.register("exit_" + kind.name().toLowerCase(Locale.ROOT), ExitTerminal::new);
            }
        }
        blocks.register(bus);
    }

    boolean contains(ServerPlayer player) {
        return point.near(player, radius);
    }
}

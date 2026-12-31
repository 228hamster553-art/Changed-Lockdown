package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

final class MelodyClient {
    private static MelodyState.Hud state = MelodyState.Hud.EMPTY;
    private static long clock, flashUntil;
    private static double anchor;
    private static int cue;
    private static final int LIGHT = 0xffeeeeee;
    private static final int DIM = 0xff949494;

    private MelodyClient() {}

    static MelodyState.Hud state() { return state; }

    static void receive(MelodyState.Hud update) {
        long now = System.nanoTime();
        if (update.active() && (!state.active() || state.seed() != update.seed())) {
            anchor = update.elapsed();
            cue = update.next();
            flashUntil = 0;
        } else if (update.active()) {
            double previous = elapsed(now);
            double drift = update.elapsed() - previous;
            anchor = Math.abs(drift) > 18 ? update.elapsed() : previous + drift * 0.22;
            if (update.revision() != state.revision() && update.feedback() != 0) flashUntil = now + 240_000_000L;
        }
        clock = now;
        state = update;
    }

    static void clear() {
        state = MelodyState.Hud.EMPTY;
        flashUntil = 0;
    }

    static boolean active() { return state.active(); }

    static void click(int button) {
        if (active()) HealthSync.request(LobbyProtocol.Action.MELODY_HIT, button, Integer.toString(state.seed()));
    }

    private static double elapsed(long now) {
        return anchor + (now - clock) * (60.0 / 1_000_000_000L);
    }

    static void draw(Minecraft client, GuiGraphics graphics, int width, int height) {
        if (!client.f_91074_.m_6084_()) return;
        if (state.hunters() > 0) {
            String chase = "Погоня · " + state.hunters() + "  /  " + state.distance() + " м";
            int x = (width - client.f_91062_.m_92895_(chase)) / 2;
            graphics.m_280509_(x - 5, 14, width - x + 5, 28, 0x99000000);
            graphics.m_280488_(client.f_91062_, chase, x, 17, LIGHT);
        }
        if (!active() || client.f_91080_ instanceof MelodyScreen) return;

        long now = System.nanoTime();
        double time = elapsed(now);
        int color = now >= flashUntil ? 0xffb5b5b5 : state.feedback() > 0 ? 0xff8be4c6 : 0xffef8d8d;
        int center = width / 2;
        int top = height / 2 + 10;
        int target = top + 18;
        graphics.m_280509_(center - 24, top, center + 24, target + 15, 0xb0101010);
        for (int button = 0; button < 2; button++) {
            int x = center - 22 + button * 23;
            graphics.m_280509_(x, top + 2, x + 21, target, 0x60484848);
            graphics.m_280509_(x, target, x + 21, target + 2, color);
            graphics.m_280509_(x, target + 2, x + 21, target + 13, 0xff202020);
            String label = button == 0 ? "ЛКМ" : "ПКМ";
            int textX = x + (21 - client.f_91062_.m_92895_(label)) / 2;
            graphics.m_280056_(client.f_91062_, label, textX, target + 4, color, false);
        }
        for (int i = state.next(); i < state.next() + 8; i++) {
            double left = MelodyState.noteAt(state.difficulty(), i) - time;
            if (left > 54) break;
            if (left < -state.difficulty().window * HealthSync.lobby.rules().pace()) continue;
            int x = center - 18 + 23 * MelodyState.button(state.seed(), i);
            int y = target - Math.max(0, (int) Math.round(left * 14 / 54));
            graphics.m_280509_(x, y - 2, x + 13, y, LIGHT);
        }

        int infoX = center + 29;
        String difficulty = state.difficulty().label + " · ";
        graphics.m_280488_(client.f_91062_, state.track().label, infoX, top + 6, LIGHT);
        graphics.m_280488_(client.f_91062_, difficulty, infoX, top + 18, DIM);
        graphics.m_280488_(client.f_91062_, "×" + state.combo(),
                infoX + client.f_91062_.m_92895_(difficulty), top + 18, color);

        if (MelodyState.noteAt(state.difficulty(), cue) <= time) {
            int button = MelodyState.button(state.seed(), cue);
            cue = Math.max(cue + 1, (int) (time - MelodyState.LEAD) / state.difficulty().spacing + 1);
            var click = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("minecraft", "block.note_block.hat"));
            if (click != null) client.m_91106_().m_120367_(SimpleSoundInstance.m_119755_(click, button == 0 ? 1f : 1.4f, 0.13f));
        }
    }
}

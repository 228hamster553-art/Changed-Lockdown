package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
final class LobbyTransition {
    private static String watching;
    private static long started;
    private static boolean entering;

    static long now() {
        return System.nanoTime() / 1_000_000;
    }

    static float ease(long elapsed, long duration) {
        float t = Math.max(0, Math.min(1, elapsed / (float) duration));
        return t * t * (3 - 2 * t);
    }

    static void enterGame() {
        entering = true;
        watching = null;
        started = now();
    }

    static void watch(String name) {
        entering = false;
        watching = name;
        started = now();
    }

    static void reset() {
        watching = null;
        entering = false;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void reveal(RenderGuiEvent.Post event) {
        if (!entering && watching == null) return;
        var client = Minecraft.m_91087_();
        if (client.f_91080_ != null || client.f_91074_ == null) {
            reset();
            return;
        }
        var graphics = event.getGuiGraphics();
        int width = client.m_91268_().m_85445_();
        int height = client.m_91268_().m_85446_();
        var pose = graphics.m_280168_();
        pose.m_85836_();
        pose.m_85837_(0, 0, 1000);
        try {
            reveal(graphics, client, width, height);
        } finally {
            pose.m_85849_();
        }
    }

    private static void reveal(GuiGraphics graphics, Minecraft client, int width, int height) {
        long elapsed = now() - started;
        if (entering) {
            float open = ease(elapsed, 420);
            if (open >= 1) reset();
            else RoundCinematic.corners(graphics, width, height, 1, 1 - open);
            return;
        }
        var camera = client.m_91288_();
        boolean selected = camera != null && camera.m_7755_().getString().equals(watching);
        if (!selected && elapsed < 1800) {
            bands(graphics, width, height, 0);
            graphics.m_280056_(client.f_91062_, watching, (width - client.f_91062_.m_92895_(watching)) / 2,
                    height / 2 - 4, 0xffffffff, false);
            return;
        }
        float open = ease(elapsed - 300, 360);
        if (open >= 1) {
            reset();
            return;
        }
        bands(graphics, width, height, open);
        if (open == 0) graphics.m_280056_(client.f_91062_, watching,
                (width - client.f_91062_.m_92895_(watching)) / 2, height / 2 - 4, 0xffffffff, false);
    }

    static void bands(GuiGraphics graphics, int width, int height, float open) {
        int bar = Math.round(height * (1 - open) / 2);
        graphics.m_280509_(0, 0, width, bar, 0xff000000);
        graphics.m_280509_(0, height - bar, width, height, 0xff000000);
    }
}

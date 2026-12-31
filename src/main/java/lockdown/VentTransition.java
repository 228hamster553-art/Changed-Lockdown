package lockdown;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
final class VentTransition {
    private static final long FADE_IN_NANOS = 240_000_000L;
    private static final long FADE_OUT_NANOS = 420_000_000L;
    private static final long DOT_NANOS = 250_000_000L;
    private static final String[] LABELS = {"Переход", "Переход.", "Переход..", "Переход..."};
    private static boolean travelling;
    private static long changedAt;
    private static double initialOpacity;

    static void setTravelling(boolean value) {
        if (travelling == value) return;
        long now = System.nanoTime();
        initialOpacity = opacity(now);
        changedAt = now;
        travelling = value;
    }

    static void reset() {
        travelling = false;
        changedAt = 0;
        initialOpacity = 0;
    }

    private static double opacity(long now) {
        long duration = travelling ? FADE_IN_NANOS : FADE_OUT_NANOS;
        double fraction = Math.min(1, (now - changedAt) / (double) duration);
        double eased = fraction * fraction * (3 - 2 * fraction);
        return travelling ? initialOpacity + (1 - initialOpacity) * eased : initialOpacity * (1 - eased);
    }

    @SubscribeEvent
    public static void hideHand(RenderHandEvent event) {
        if (Minecraft.m_91087_().f_91080_ instanceof VentScreen
                || travelling || initialOpacity > 0 && opacity(System.nanoTime()) > 0) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        if (!travelling && initialOpacity == 0) return;
        long now = System.nanoTime();
        int alpha = (int) Math.round(opacity(now) * 255);
        if (!travelling && alpha == 0) {
            reset();
            return;
        }
        var graphics = event.getGuiGraphics();
        int width = event.getWindow().m_85445_();
        int height = event.getWindow().m_85446_();
        graphics.m_280509_(0, 0, width, height, alpha << 24);
        if (travelling) {
            var font = Minecraft.m_91087_().f_91062_;
            String text = LABELS[(int) ((now - changedAt) / DOT_NANOS % LABELS.length)];
            graphics.m_280056_(font, text, (width - font.m_92895_(text)) / 2, (height - 9) / 2, 0xffffffff, false);
        }
    }
}

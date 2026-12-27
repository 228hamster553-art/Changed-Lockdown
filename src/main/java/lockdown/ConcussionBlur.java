package lockdown;

import java.io.IOException;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="lockdown",value=Dist.CLIENT)
final class ConcussionBlur {
    private static PostChain blur;
    private static RenderTarget target;
    private static int width, height;
    private static boolean unavailable;

    @SubscribeEvent
    public static void render(RenderGuiEvent.Pre event) {
        if (!HealthSync.clientCombat().blurred()) {
            if (blur != null) blur.close();
            blur = null;
            target = null;
            unavailable = false;
            return;
        }
        if (unavailable) return;
        Minecraft client = Minecraft.m_91087_();
        RenderTarget screen = client.m_91385_();
        try {
            if (blur == null || target != screen) {
                if (blur != null) blur.close();
                blur = new PostChain(client.m_91097_(),client.m_91098_(),screen,
                        new ResourceLocation("minecraft","shaders/post/blur.json"));
                target = screen;
                width = height = 0;
            }
            if (width != screen.f_83915_ || height != screen.f_83916_) {
                width = screen.f_83915_;
                height = screen.f_83916_;
                blur.m_110025_(width,height);
            }
            blur.m_110023_(event.getPartialTick());
        } catch (IOException | RuntimeException error) {
            System.getLogger("Lockdown").log(System.Logger.Level.WARNING,"Could not apply concussion blur",error);
            if (blur != null) blur.close();
            blur = null;
            unavailable = true;
        } finally {
            screen.m_83947_(true);
        }
    }

    private ConcussionBlur() {}
}

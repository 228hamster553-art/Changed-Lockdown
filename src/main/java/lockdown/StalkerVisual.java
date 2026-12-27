package lockdown;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.ltxprogrammer.changed.client.FormRenderHandler;
import net.ltxprogrammer.changed.entity.ChangedEntity;
import net.ltxprogrammer.changed.process.ProcessTransfur;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
public final class StalkerVisual {
    private static final FadeVertex HIDDEN_LAYER = new FadeVertex(null, 0);

    private StalkerVisual() {}

    public static float opacity(Entity entity) {
        if (entity instanceof ChangedEntity form && form.getUnderlyingPlayer() != null) {
            entity = form.getUnderlyingPlayer();
        }
        return HealthSync.opacity(entity.m_20148_());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void renderSilhouette(RenderPlayerEvent.Pre event) {
        var player = event.getEntity();
        float alpha = opacity(player);
        if (alpha >= 1.0F) return;
        var variant = ProcessTransfur.getPlayerTransfurVariant(player);
        if (variant == null) return;

        var form = variant.getChangedEntity();
        var dispatcher = Minecraft.m_91087_().m_91290_();
        var renderer = dispatcher.m_114382_(form);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> livingRenderer)) return;

        var texture = renderer.m_5478_(form);
        RenderType base = livingRenderer.m_7200_().m_103119_(texture);
        RenderType transparent = RenderType.m_110454_(texture, false);
        VertexConsumer body = new FadeVertex(event.getMultiBufferSource().m_6299_(transparent), alpha);
        event.setCanceled(true);
        variant.sync(player);
        variant.prepareForRender(event.getPartialTick());
        FormRenderHandler.renderLiving(form, event.getPoseStack(),
                layer -> layer == base || layer == transparent ? body : HIDDEN_LAYER,
                event.getPackedLight(), event.getPartialTick());
    }

    private record FadeVertex(VertexConsumer target, float opacity) implements VertexConsumer {
        @Override public VertexConsumer m_5483_(double x, double y, double z) {
            if (target != null) target.m_5483_(x, y, z);
            return this;
        }

        @Override public VertexConsumer m_6122_(int red, int green, int blue, int alpha) {
            if (target != null) target.m_6122_(red, green, blue, Math.round(alpha * opacity));
            return this;
        }

        @Override public VertexConsumer m_7421_(float u, float v) {
            if (target != null) target.m_7421_(u, v);
            return this;
        }

        @Override public VertexConsumer m_7122_(int u, int v) {
            if (target != null) target.m_7122_(u, v);
            return this;
        }

        @Override public VertexConsumer m_7120_(int u, int v) {
            if (target != null) target.m_7120_(u, v);
            return this;
        }

        @Override public VertexConsumer m_5601_(float x, float y, float z) {
            if (target != null) target.m_5601_(x, y, z);
            return this;
        }

        @Override public void m_5752_() {
            if (target != null) target.m_5752_();
        }

        @Override public void m_7404_(int red, int green, int blue, int alpha) {
            if (target != null) target.m_7404_(red, green, blue, Math.round(alpha * opacity));
        }

        @Override public void m_141991_() {
            if (target != null) target.m_141991_();
        }
    }
}


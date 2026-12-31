package lockdown;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
final class BloodTrailRenderer {
    private static final RenderType INK = RenderType.m_110454_(
            new ResourceLocation("lockdown", "textures/effect/blood_trail.png"), false);
    private static BloodTrail trail;
    private static long receivedAt;

    static void receive(BloodTrail frame) {
        var level = Minecraft.m_91087_().f_91073_;
        if (level == null) return;
        trail = frame;
        receivedAt = level.m_46467_();
    }

    static void clear() {
        trail = null;
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || trail == null) return;
        var client = Minecraft.m_91087_();
        var level = client.f_91073_;
        if (level == null || HealthSync.clientProfile().seconds() < 0) return;
        float age = level.m_46467_() - receivedAt + event.getPartialTick();
        if (age < 0 || age > 14) return;
        var source = client.m_91269_().m_110104_();
        var camera = event.getCamera().m_90583_();
        var matrix = event.getPoseStack().m_85850_().m_252922_();
        var vertices = source.m_6299_(INK);
        for (var mark : trail.marks()) {
            Vec3 pos = mark.position();
            Vec3 view = pos.m_82546_(camera);
            if (view.m_82556_() > 36 * 36) continue;
            float life = Math.min(1, (mark.ticks() - age) / 42);
            if (life <= 0) continue;
            int light = LevelRenderer.m_109541_(level, BlockPos.m_274446_(pos));
            if (mark.mode() != 0) light = Math.max(light, 0x00a000a0);
            drawMark(vertices, matrix, view, pos.hashCode(), mark.mode(), life, light);
        }
        source.m_109912_(INK);
    }

    private static void drawMark(VertexConsumer vertices, Matrix4f matrix, Vec3 pos, int seed, int mode, float life, int light) {
        float size = .11f + (seed >>> 4 & 7) * .012f;
        float u = (seed & 1) * .5f, v = (seed >>> 1 & 1) * .5f;
        float angle = (seed >>> 8 & 15) * (float) Math.PI / 8;
        float x = (float) Math.cos(angle) * size, z = (float) Math.sin(angle) * size;
        int red = mode == 1 ? 230 : mode == 2 ? 190 : 155;
        int green = mode == 1 ? 120 : mode == 2 ? 44 : 15;
        int blue = mode == 1 ? 105 : mode == 2 ? 49 : 26;
        int alpha = Math.round(life * (mode == 0 ? 218 : 235));
        vertex(vertices, matrix, pos, -x - z, x - z, u, v, red, green, blue, alpha, light);
        vertex(vertices, matrix, pos, x - z, x + z, u + .5f, v, red, green, blue, alpha, light);
        vertex(vertices, matrix, pos, x + z, z - x, u + .5f, v + .5f, red, green, blue, alpha, light);
        vertex(vertices, matrix, pos, z - x, -x - z, u, v + .5f, red, green, blue, alpha, light);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 pos, float dx, float dz, float u, float v,
                               int red, int green, int blue, int alpha, int light) {
        var p = matrix.transformPosition((float) pos.f_82479_ + dx, (float) pos.f_82480_,
                (float) pos.f_82481_ + dz, new org.joml.Vector3f());
        out.m_5954_(p.x, p.y, p.z, red / 255f, green / 255f, blue / 255f, alpha / 255f, u, v,
                OverlayTexture.f_118083_, light, 0, 1, 0);
    }

    private BloodTrailRenderer() {}
}

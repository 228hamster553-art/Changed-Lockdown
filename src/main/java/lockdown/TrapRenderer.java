package lockdown;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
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
import org.joml.Vector3f;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
final class TrapRenderer {
    private static final RenderType LATEX = RenderType.m_110454_(
            new ResourceLocation("lockdown", "textures/effect/trap.png"), false);
    private static TrapView frame;
    private static long received;

    static void receive(TrapView view) {
        frame = view;
        var level = Minecraft.m_91087_().f_91073_;
        if (level != null) received = level.m_46467_();
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || frame == null) return;
        var client = Minecraft.m_91087_();
        var level = client.f_91073_;
        if (level == null || HealthSync.clientProfile().seconds() < 0) return;
        float partial = event.getPartialTick();
        float age = level.m_46467_() - received + partial;
        if (age < 0 || age > 12) return;
        var camera = event.getCamera().m_90583_();
        var source = client.m_91269_().m_110104_();
        var out = source.m_6299_(LATEX);
        var matrix = event.getPoseStack().m_85850_().m_252922_();
        float time = (level.m_46467_() % 1200 + partial) * .1f;
        for (var pool : frame.puddles()) {
            if (pool.position().m_82546_(camera).m_82556_() > 40 * 40) continue;
            floor(out, matrix, level, camera, pool.position(), pool.radius(age), time);
        }
        for (var binding : frame.bindings()) {
            float left = binding.remaining() - age;
            if (left <= 0) continue;
            for (var player : level.m_6907_()) {
                if (!player.m_20148_().equals(binding.player())) continue;
                var pos = player.m_20299_(partial);
                int light = LevelRenderer.m_109541_(level, BlockPos.m_274446_(pos));
                float yaw = player.f_20884_ + partial * (player.f_20883_ - player.f_20884_);
                float height = Math.min(1, Math.min((40 * HealthSync.lobby.rules().pace() - left) / 8, left / 5));
                for (int side : new int[]{-1, 1}) {
                    double angle = Math.toRadians(yaw);
                    var foot = pos.m_82546_(camera).m_82520_(side * .125 * Math.cos(angle), 0, side * .125 * Math.sin(angle));
                    wrap(out, matrix, foot, height, time, side, light);
                }
            }
        }
        source.m_109912_(LATEX);
    }

    // Clip the decal to the supporting surfaces so it never spans a pit or a step.
    private static void floor(VertexConsumer out, Matrix4f matrix, ClientLevel level, Vec3 camera,
                              Vec3 center, float radius, float time) {
        double x = center.f_82479_, y = center.f_82480_, z = center.f_82481_;
        int by = (int) Math.floor(y - .001);
        for (int bx = (int) Math.floor(x - radius); bx < x + radius; bx++) {
            for (int bz = (int) Math.floor(z - radius); bz < z + radius; bz++) {
                var block = BlockPos.m_274561_(bx, by, bz);
                var shape = level.m_8055_(block).m_60812_(level, block);
                if (shape.m_83281_()) continue;
                int light = LevelRenderer.m_109541_(level, block.m_7494_());
                for (var box : shape.m_83299_()) {
                    if (Math.abs(by + box.f_82292_ - y) > .04) continue;
                    float a = (float) Math.max(-radius, bx + box.f_82288_ - x);
                    float b = (float) Math.min(radius, bx + box.f_82291_ - x);
                    float c = (float) Math.max(-radius, bz + box.f_82290_ - z);
                    float d = (float) Math.min(radius, bz + box.f_82293_ - z);
                    if (a >= b || c >= d) continue;
                    Vec3 origin = center.m_82546_(camera).m_82520_(0, .012, 0);
                    surface(out, matrix, origin, a, c, radius, time, light);
                    surface(out, matrix, origin, b, c, radius, time, light);
                    surface(out, matrix, origin, b, d, radius, time, light);
                    surface(out, matrix, origin, a, d, radius, time, light);
                }
            }
        }
    }

    private static void surface(VertexConsumer out, Matrix4f matrix, Vec3 center, float x, float z,
                                float radius, float time, int light) {
        float u = .5f + x / (2 * radius), v = .5f + z / (2 * radius);
        float ripple = (float) Math.sin(time + 7 * u + 5 * v);
        vertex(out, matrix, center, x, 0, z, u + .009f * ripple, v, light, .92f + .08f * ripple);
    }

    private static void wrap(VertexConsumer out, Matrix4f matrix, Vec3 foot, float height, float time,
                             int side, int light) {
        for (int i = 0; i < 16; i++) {
            for (int corner = 0; corner < 4; corner++) {
                int step = i + (corner == 1 || corner == 2 ? 1 : 0);
                double angle = step * Math.PI / 8;
                boolean upper = corner >= 2;
                float wave = (float) Math.sin(3 * angle - time + side);
                float y = upper ? height * (.56f + .09f * wave) : .014f;
                float width = .183f + wave * .012f;
                vertex(out, matrix, foot, (float) Math.cos(angle) * width, y, (float) Math.sin(angle) * width,
                        .25f + step / 32f, upper ? .28f : .7f, light, 1);
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 origin, float x, float y, float z,
                               float u, float v, int light, float brightness) {
        var p = matrix.transformPosition((float) origin.f_82479_ + x, (float) origin.f_82480_ + y,
                (float) origin.f_82481_ + z, new Vector3f());
        out.m_5954_(p.x, p.y, p.z, brightness, brightness, brightness, 1, u, v,
                OverlayTexture.f_118083_, light, 0, 1, 0);
    }
}

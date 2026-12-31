package lockdown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Random;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

public final class BatonVisuals {
    private BatonVisuals() {}

    public static void render(ItemStack stack, PoseStack pose, MultiBufferSource buffers) {
        int charge = RoundItems.batonCharge(stack);
        if (charge == 0) return;

        // Change the pattern at most once per 60 ms, independently of the frame rate.
        long frame = System.nanoTime() / 60_000_000L;
        int period = switch (charge) {
            case 4 -> 3;
            case 3 -> 5;
            case 2 -> 8;
            default -> 18;
        };
        if (frame % period >= (charge >= 3 ? 2 : 1)) return;

        var random = new Random(frame);
        var matrix = pose.m_85850_().m_252922_();
        var vertices = buffers.m_6299_(RenderType.m_110502_());
        for (int i = 0; i < Math.max(1, charge - 1); i++) {
            arc(vertices, matrix, random, charge);
        }
    }

    private static void arc(VertexConsumer vertices, Matrix4f matrix, Random random, int charge) {
        // Model coordinates in sixteenths of a block. The shaft starts above the grip at Y=10.
        float length = charge * charge * 0.6f;
        float start = 10 + random.nextFloat() * (10.5f - length);
        int segments = charge * 2;
        float angle = random.nextFloat() * 6.283185f;
        float x = 8 + 0.6f * (float) Math.cos(angle);
        float z = 8 + 0.6f * (float) Math.sin(angle);
        float y = start;
        for (int i = 1; i <= segments; i++) {
            angle += (random.nextFloat() - 0.5f) * 2;
            float radius = i == segments ? 0.5f : 0.6f + random.nextFloat() * 0.5f;
            float nextX = 8 + radius * (float) Math.cos(angle);
            float nextZ = 8 + radius * (float) Math.sin(angle);
            float nextY = start + length * i / segments;
            for (int layer = 0; layer < 2; layer++) {
                float width = layer == 0 ? 0.32f : 0.1f;
                int alpha = charge * (layer == 0 ? 17 : 60);
                int red = layer == 0 ? 40 : 200;
                int green = layer == 0 ? 150 : 245;
                for (int axis = 0; axis < 2; axis++) {
                    float dx = axis == 0 ? width : 0;
                    float dz = axis == 1 ? width : 0;
                    vertex(vertices, matrix, x - dx, y, z - dz, red, green, alpha);
                    vertex(vertices, matrix, x + dx, y, z + dz, red, green, alpha);
                    vertex(vertices, matrix, nextX + dx, nextY, nextZ + dz, red, green, alpha);
                    vertex(vertices, matrix, nextX - dx, nextY, nextZ - dz, red, green, alpha);
                }
            }
            x = nextX;
            y = nextY;
            z = nextZ;
        }
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, float x, float y, float z,
                               int red, int green, int alpha) {
        vertices.m_252986_(matrix, x / 16, y / 16, z / 16).m_6122_(red, green, 255, alpha).m_5752_();
    }
}

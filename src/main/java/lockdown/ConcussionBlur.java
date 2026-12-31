package lockdown;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class ConcussionBlur {
    private static TextureTarget scratch;
    private static int program, vertexArray, resolution, direction;
    private static boolean unavailable;
    private static float strength, lightStrength;
    private static long lastFrame;

    public static void render(float partialTick) {
        Minecraft client = Minecraft.m_91087_();
        boolean playing = client.f_91074_ != null && HealthSync.clientHealth().maximum() > 0;
        long now = System.nanoTime();
        float elapsed = lastFrame == 0 ? 0 : Math.min(.25f, (now - lastFrame) / 1_000_000_000f);
        lastFrame = now;
        strength = playing ? fade(strength, HealthSync.clientCombat().blurred(), elapsed) : 0;
        lightStrength = playing ? fade(lightStrength, HealthSync.clientHunt().lightBlur(), elapsed) : 0;
        if (unavailable || strength == 0 && lightStrength == 0) return;

        RenderTarget screen = client.m_91385_();
        int width = screen.f_83915_, height = screen.f_83916_;
        if (width <= 0 || height <= 0) return;
        try {
            if (program == 0) setup(client);
            if (scratch == null) scratch = new TextureTarget(width, height, false, Minecraft.f_91002_);
            else if (scratch.f_83915_ != width || scratch.f_83916_ != height)
                scratch.m_83941_(width, height, Minecraft.f_91002_);
            float amount = Math.max(smooth(strength), .60f * smooth(lightStrength));
            apply(screen, width, height, amount * Math.max(.7f, Math.min(2.4f, height / 720f)) * 3);
        } catch (IOException | RuntimeException error) {
            unavailable = true;
            System.getLogger("Lockdown").log(System.Logger.Level.WARNING, "Could not apply vision blur", error);
        } finally {
            screen.m_83947_(true);
        }
    }

    private static void apply(RenderTarget screen, int width, int height, float radius) {
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int oldTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            RenderSystem.disableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            if (scissor) GlStateManager._disableScissorTest();
            GlStateManager._glUseProgram(program);
            GlStateManager._glBindVertexArray(vertexArray);
            GL20.glUniform2f(resolution, width, height);
            draw(screen, scratch, radius, 0);
            draw(scratch, screen, 0, radius);
        } finally {
            RenderSystem.bindTexture(oldTexture);
            RenderSystem.activeTexture(activeTexture);
            GlStateManager._glUseProgram(oldProgram);
            GlStateManager._glBindVertexArray(oldVao);
            if (depth) RenderSystem.enableDepthTest();
            if (blend) RenderSystem.enableBlend();
            if (cull) RenderSystem.enableCull();
            if (scissor) GlStateManager._enableScissorTest();
        }
    }

    private static void draw(RenderTarget source, RenderTarget destination, float x, float y) {
        destination.m_83947_(true);
        RenderSystem.bindTexture(source.m_83975_());
        GL20.glUniform2f(direction, x, y);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
    }

    private static void setup(Minecraft client) throws IOException {
        int vertex = compile(client, GL20.GL_VERTEX_SHADER, "vsh");
        int fragment = 0;
        int linked = GL20.glCreateProgram();
        try {
            fragment = compile(client, GL20.GL_FRAGMENT_SHADER, "fsh");
            GL20.glAttachShader(linked, vertex);
            GL20.glAttachShader(linked, fragment);
            GL20.glLinkProgram(linked);
            if (GL20.glGetProgrami(linked, GL20.GL_LINK_STATUS) == 0)
                throw new IOException(GL20.glGetProgramInfoLog(linked));
            resolution = GL20.glGetUniformLocation(linked, "Resolution");
            direction = GL20.glGetUniformLocation(linked, "BlurDir");
            vertexArray = GL30.glGenVertexArrays();
            program = linked;
        } finally {
            GL20.glDeleteShader(vertex);
            if (fragment != 0) GL20.glDeleteShader(fragment);
            if (program != linked) GL20.glDeleteProgram(linked);
        }
    }

    private static int compile(Minecraft client, int stage, String extension) throws IOException {
        var path = new ResourceLocation("lockdown", "shaders/program/vision_blur." + extension);
        try (var source = client.m_91098_().m_215595_(path)) {
            int shader = GL20.glCreateShader(stage);
            GL20.glShaderSource(shader, new String(source.readAllBytes(), StandardCharsets.UTF_8));
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) != 0) return shader;
            String error = GL20.glGetShaderInfoLog(shader);
            GL20.glDeleteShader(shader);
            throw new IOException(error);
        }
    }

    private static float fade(float value, boolean requested, float elapsed) {
        return requested ? Math.min(1, value + elapsed / .2f) : Math.max(0, value - elapsed / .28f);
    }

    private static float smooth(float value) {
        return value * value * (3 - 2 * value);
    }

    private ConcussionBlur() {}
}

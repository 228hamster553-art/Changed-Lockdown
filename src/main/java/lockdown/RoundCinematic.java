package lockdown;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraftforge.client.event.RenderGuiEvent;
import org.lwjgl.opengl.GL30;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
public final class RoundCinematic extends Screen {
    private static final int BLACK = 0xff000000, WHITE = 0xffffffff;
    private static RoundCinematic active;
    private final RoundReport.Scene scene;
    private final long start = System.nanoTime();
    private final LobbyPreview portraits = new LobbyPreview();
    private final String animation;
    private boolean respawnRequested;
    private RenderTarget snapshot;
    private List<String> lines;
    private int letters;
    private float scale;

    private RoundCinematic(RoundReport.Scene scene) {
        super(Component.m_237113_(scene.heading()));
        this.scene = scene;
        animation = HealthSync.lobby.stats().extras().selected(scene.death() ? "DEATH" : "WIN");
    }

    static void show(RoundReport.Scene scene) {
        if (active != null && !active.scene.death() && scene.death()) return;
        reset();
        active = new RoundCinematic(scene);
        Minecraft client = Minecraft.m_91087_();
        client.f_91066_.m_92157_(net.minecraft.client.CameraType.FIRST_PERSON);
        client.m_91152_(active);
    }

    static void reset() {
        if (active != null) active.releaseSnapshot();
        active = null;
    }

    static boolean playing() {
        return active != null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void freezeWorld(RenderGuiEvent.Pre event) {
        if (active == null) return;
        if (active.elapsed() >= RoundReport.CLOSE_MS) {
            if (active.snapshot != null) {
                active.releaseSnapshot();
                Minecraft.m_91087_().m_91385_().m_83947_(true);
            }
            return;
        }
        RenderTarget screen = Minecraft.m_91087_().m_91385_();
        boolean capture = active.snapshot == null;
        if (capture) active.snapshot = new TextureTarget(screen.f_83915_, screen.f_83916_, false, false);
        RenderTarget from = capture ? screen : active.snapshot;
        RenderTarget to = capture ? active.snapshot : screen;
        try {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.f_83920_);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.f_83920_);
            GlStateManager._glBlitFrameBuffer(0, 0, from.f_83915_, from.f_83916_,
                    0, 0, to.f_83915_, to.f_83916_, GL30.GL_COLOR_BUFFER_BIT, GL30.GL_NEAREST);
        } finally {
            screen.m_83947_(true);
        }
    }

    private void releaseSnapshot() {
        if (snapshot != null) {
            snapshot.m_83930_();
            snapshot = null;
        }
    }

    private long elapsed() {
        return (System.nanoTime() - start) / 1_000_000;
    }

    static boolean tick(Minecraft client) {
        if (active == null) return false;
        if (client.f_91074_ == null) return true;
        if (!client.f_91074_.m_6084_() && !active.respawnRequested && active.elapsed() >= RoundReport.CLOSE_MS) {
            active.respawnRequested = true;
            client.f_91074_.m_7583_();
        }
        var state = HealthSync.lobby;
        boolean lobby = state.phase() == Lockdown.Phase.LOBBY;
        boolean watch = active.scene.death() && state.canWatch()
                && active.elapsed() >= RoundReport.CLOSE_MS + RoundReport.DEATH_MS;
        if (lobby || watch) {
            var finished = active;
            reset();
            client.m_91152_(new LobbyScreen(finished));
        } else if (client.f_91080_ != active) {
            client.m_91152_(active);
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void fadeHud(RenderGuiOverlayEvent.Pre event) {
        if (active == null) return;
        float alpha = 1 - ease(active.elapsed() / 450f);
        if (alpha <= 0) event.setCanceled(true);
        else event.getGuiGraphics().m_280246_(1, 1, 1, alpha);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void restoreHud(RenderGuiOverlayEvent.Post event) {
        if (active != null) event.getGuiGraphics().m_280246_(1, 1, 1, 1);
    }

    private static float ease(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    @Override public boolean m_7043_() { return false; }
    @Override public boolean m_6913_() { return false; }

    @Override protected void m_7856_() {
        lines = new ArrayList<>();
        int width = Math.max(180, Math.min(480, f_96543_ - 36));
        lines.add(scene.death() ? scene.heading() : "Итоги раунда");
        lines.add("");
        for (var row : scene.rows()) {
            lines.add(row.label());
            for (var part : f_96547_.m_92923_(row.value(), width)) {
                var text = new StringBuilder();
                part.m_13731_((index, style, codepoint) -> {
                    text.appendCodePoint(codepoint);
                    return true;
                });
                lines.add(text.toString());
            }
            lines.add("");
        }
        letters = lines.stream().mapToInt(line -> line.codePointCount(0, line.length())).sum();
        scale = Math.min(1, Math.min((f_96543_ - 16f) / width, (f_96544_ - 20f) / (lines.size() * 11)));
    }

    private void frames(GuiGraphics graphics, long time) {
        int width = f_96543_, height = f_96544_;
        float entry = ease(time / (float) RoundReport.ENTRY_MS);
        long recoilStart = RoundReport.ENTRY_MS + RoundReport.HOLD_MS;
        float recoil = ease((time - recoilStart) / (float) RoundReport.RECOIL_MS);
        float shut = ease((time - recoilStart - RoundReport.RECOIL_MS) / (float) RoundReport.SHUT_MS);
        float reach = entry * (1 - 0.08f * recoil);
        if (animation.equals("death_rebound")) reach += (float) Math.sin(entry * Math.PI) * .17f;
        if (animation.equals("win_diagonal")) shut = (float) Math.sqrt(shut);
        if (scene.death()) {
            int bar = Math.round(height * (0.2f * reach * (1 - shut) + 0.5f * shut));
            graphics.m_280509_(0, 0, width, bar, BLACK);
            graphics.m_280509_(0, height - bar, width, height, BLACK);
            return;
        }
        corners(graphics, width, height, reach, shut);
    }

    static void preview(GuiGraphics g, net.minecraft.client.gui.Font font, int x, int y, int width, int height,
                        boolean death, String animation, long time) {
        long elapsed = Math.min(time, 3200);
        g.m_280509_(x, y, x + width, y + height, 0xff29353c);
        var pose = g.m_280168_();
        pose.m_85836_();
        pose.m_85837_(x, y, 0);
        if (elapsed < RoundReport.CLOSE_MS) {
            float reach = ease(elapsed / (float) RoundReport.ENTRY_MS);
            if (animation.equals("death_rebound")) reach += (float) Math.sin(reach * Math.PI) * .17f;
            float shut = ease((elapsed - RoundReport.CLOSE_MS + RoundReport.SHUT_MS) / (float) RoundReport.SHUT_MS);
            if (death) {
                int bar = (int) (height * (.2f * reach * (1 - shut) + .5f * shut));
                g.m_280509_(0, 0, width, bar, BLACK);
                g.m_280509_(0, height - bar, width, height, BLACK);
            } else corners(g, width, height, reach, animation.equals("win_diagonal") ? (float) Math.sqrt(shut) : shut);
        } else {
            g.m_280509_(0, 0, width, height, BLACK);
            String[] lines = {death ? "Вы погибли" : "Победа", "Итоги раунда"};
            for (int i = 0; i < lines.length; i++) {
                long t = elapsed - RoundReport.CLOSE_MS - i * 620;
                if (t < 0) continue;
                String text = lines[i];
                if (!animation.endsWith("_lines")) text = text.substring(0, Math.min(text.length(), 1 + (int) (t / 45)));
                g.m_280137_(font, text, width / 2, height / 2 - 11 + i * 12, WHITE);
            }
        }
        pose.m_85849_();
    }

    static void corners(GuiGraphics graphics, int width, int height, float reach, float shut) {
        float dx = width * (0.22f * reach * (1 - shut) + shut);
        float dy = height * (0.34f * reach * (1 - shut) + shut);
        graphics.m_280262_();
        RenderSystem.setShader(GameRenderer::m_172811_);
        RenderSystem.disableCull();
        var vertices = Tesselator.m_85913_().m_85915_();
        var pose = graphics.m_280168_().m_85850_().m_252922_();
        vertices.m_166779_(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.f_85815_);
        for (int x : new int[]{0, width}) {
            for (int y : new int[]{0, height}) {
                vertices.m_252986_(pose, x, y, 0).m_6122_(0, 0, 0, 255).m_5752_();
                vertices.m_252986_(pose, x == 0 ? dx : width - dx, y, 0).m_6122_(0, 0, 0, 255).m_5752_();
                vertices.m_252986_(pose, x, y == 0 ? dy : height - dy, 0).m_6122_(0, 0, 0, 255).m_5752_();
            }
        }
        Tesselator.m_85913_().m_85914_();
        RenderSystem.enableCull();
    }

    void returnToMenu(GuiGraphics graphics, int targetX, int targetY, int width, int height, float progress) {
        if (scene.death()) {
            LobbyTransition.bands(graphics, width, height, progress);
            return;
        }
        var pose = graphics.m_280168_();
        pose.m_85836_();
        pose.m_85837_(width / 2f + (targetX - width / 2f) * progress,
                height / 2f + (targetY - height / 2f) * progress, 300);
        float size = scale * (1 - 0.94f * progress);
        pose.m_85841_(size, size, 1);
        graphics.m_280246_(1, 1, 1, 1 - progress);
        graphics.m_280509_(-250, -lines.size() * 6, 250, lines.size() * 6, BLACK);
        reveal(graphics, RoundReport.SUMMARY_MS);
        graphics.m_280262_();
        graphics.m_280246_(1, 1, 1, 1);
        pose.m_85849_();
    }

    private void reveal(GuiGraphics graphics, long time) {
        int duration = scene.death() ? RoundReport.DEATH_MS : RoundReport.SUMMARY_MS;
        int budget = Math.min(duration * 3 / 5, letters * 30);
        int visible = Math.min(letters, 1 + (int) (time * letters / Math.max(1, budget)));
        boolean wholeLines = animation.endsWith("_lines");
        int y = -lines.size() * 11 / 2;
        for (String line : lines) {
            if (visible <= 0) break;
            int length = line.codePointCount(0, line.length());
            int count = wholeLines && visible > 0 ? length : Math.min(visible, length);
            String part = line.substring(0, line.offsetByCodePoints(0, count));
            graphics.m_280056_(f_96547_, part, -f_96547_.m_92895_(line) / 2, y, WHITE, false);
            visible -= count;
            y += 11;
        }
    }

    @Override public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        long time = elapsed();
        int width = f_96543_, height = f_96544_;
        if (time < RoundReport.CLOSE_MS) {
            frames(graphics, time);
            return;
        }
        graphics.m_280509_(0, 0, width, height, BLACK);
        if (!scene.death() && time < RoundReport.CLOSE_MS + RoundReport.RESULT_MS) {
            var pose = graphics.m_280168_();
            pose.m_85836_();
            pose.m_85837_(width / 2.0, height / 2.0, 0);
            float size = Math.min(2, (width - 24f) / f_96547_.m_92895_(scene.heading()));
            pose.m_85841_(size, size, 1);
            int count = Math.min(scene.heading().length(), 1 + (int) ((time - RoundReport.CLOSE_MS) / 55));
            String heading = scene.heading().substring(0, count);
            graphics.m_280056_(f_96547_, heading, -f_96547_.m_92895_(scene.heading()) / 2, -4, WHITE, false);
            pose.m_85849_();
            return;
        }
        var pose = graphics.m_280168_();
        pose.m_85836_();
        pose.m_85837_(width / 2.0, height / 2.0, 0);
        pose.m_85841_(scale, scale, 1);
        long sinceSummary = time - RoundReport.CLOSE_MS - (scene.death() ? 0 : RoundReport.RESULT_MS);
        if (!scene.mvp().isEmpty()) pose.m_85837_(-width * .10, 0, 0);
        reveal(graphics, sinceSummary);
        pose.m_85849_();
        if (!scene.mvp().isEmpty() && sinceSummary >= 2000) {
            int cardWidth = Math.min(106, width / 4);
            int x = width - cardWidth - 8;
            int y = height / 2 + 34;
            var mvp = scene.mvp().get((int) ((sinceSummary - 2000) / 1800) % scene.mvp().size());
            portraits.dossier(graphics, mvp.role(), mvp.form(), x + cardWidth / 2, y - 5, Math.min(29, height / 10), 0, mvp.posed());
            mvp.card().draw(graphics, f_96547_, mvp.name(), x, y, cardWidth, 24);
        }
    }
}

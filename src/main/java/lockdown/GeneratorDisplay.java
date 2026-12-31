package lockdown;

import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.ltxprogrammer.changed.init.ChangedBlocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import lockdown.HealthSync.GeneratorHud;

@Mod.EventBusSubscriber(modid = "lockdown", value = Dist.CLIENT)
public final class GeneratorDisplay {
    private static final int WHITE = 0xfff1f1f1;
    private static final int PROGRESS = 0xffe5e5e5;
    private static final int FAILURE = 0xffa0a0a0;
    private static final int MUTED = 0xffbfbfbf;
    private static int check;
    private static float startedAt;
    private static int displayedStep;
    private static boolean answered;

    private GeneratorDisplay() {}

    static void reset() {
        check = 0;
        answered = false;
    }

    static void input(Minecraft client) {
        var hud = HealthSync.clientGenerator();
        if (hud.check() != check) reset();
        if (hud.repairing() && (client.f_91080_ != null || client.f_91066_.f_92090_.m_90857_())) {
            HealthSync.generatorInput(DeviceGame.CANCEL, 0, 0);
            reset();
        }
    }

    @SubscribeEvent
    public static void keyboard(InputEvent.Key event) {
        if (event.getAction() == 1) {
            keyEvent(key -> key.m_90832_(event.getKey(), event.getScanCode()));
        }
    }

    @SubscribeEvent
    public static void mouse(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == 1) keyEvent(key -> key.m_90830_(event.getButton()));
    }

    private static void keyEvent(Predicate<KeyMapping> matches) {
        var client = Minecraft.m_91087_();
        var hud = HealthSync.clientGenerator();
        if (check == 0 || check != hud.check() || !hud.repairing() || answered
                || client.f_91080_ != null || client.f_91074_ == null) return;
        var keys = client.f_91066_;
        if (matches.test(keys.f_92086_)) answer(DeviceGame.LEFT);
        else if (matches.test(keys.f_92088_)) answer(DeviceGame.RIGHT);
        else if (matches.test(keys.f_92089_)) answer(DeviceGame.CONFIRM);
    }

    private static void answer(int action) {
        answered = true;
        HealthSync.generatorInput(action, check, displayedStep);
    }

    @SubscribeEvent
    public static void onGenerator(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft client = Minecraft.m_91087_();
        GeneratorHud hud = HealthSync.clientGenerator();
        if (client.f_91074_ == null || client.f_91066_.f_92062_) return;
        var device = HealthSync.clientDevice();
        if (device.center() != null) {
            var center = device.center();
            var block = device.kind() == DeviceGame.Kind.VALVE ? StandardObjectives.PUMP : StandardObjectives.PANEL;
            if (!client.f_91074_.m_9236_().m_8055_(center).m_60713_(block.get())) return;
            Vec3 panel = Vec3.m_82512_(center).m_82520_(0, 0.88, 0);
            boolean blocked = !device.screen() && device.fault() > 0;
            worldPanel(event, client, panel, blocked ? "Сбой" : "Ремонт · 1",
                    device.step(), blocked ? DeviceDisplay.RED : PROGRESS);
            return;
        }
        if (hud.center() == null) return;
        var state = client.f_91074_.m_9236_().m_8055_(hud.center());
        if (!state.m_60713_(ChangedBlocks.GENERATOR.get())) return;
        var facing = state.m_61143_(HorizontalDirectionalBlock.f_54117_);
        Vec3 position = Vec3.m_82512_(hud.center()).m_82520_(facing.m_122429_() * 0.65, 0.91, facing.m_122431_() * 0.65);
        boolean running = hud.progress() >= GeneratorObjective.REPAIR_TICKS;
        int color = hud.flash() ? FAILURE : running || hud.workers() > 0 ? PROGRESS : MUTED;
        String label = running ? "Работает" : hud.flash() ? "Сбой"
                : hud.workers() > 0 ? "Ремонт · " + hud.workers() : "Отключён";
        if (hud.interference() > 0) label = "⚡ · " + hud.interference() + " с";
        worldPanel(event, client, position, label, percent(hud), color);
    }

    private static void worldPanel(RenderLevelStageEvent event, Minecraft client, Vec3 position,
                                   String label, int percentValue, int color) {
        Vec3 camera = event.getCamera().m_90583_();
        if (position.m_82557_(camera) > 64) return;
        var graphics = new GuiGraphics(client, client.m_91269_().m_110104_());
        var pose = graphics.m_280168_();
        pose.m_252931_(event.getPoseStack().m_85850_().m_252922_());
        pose.m_85837_(position.f_82479_ - camera.f_82479_, position.f_82480_ - camera.f_82480_,
                position.f_82481_ - camera.f_82481_);
        pose.m_252781_(event.getCamera().m_253121_());
        pose.m_85841_(-0.018F, -0.018F, 0.018F);
        graphics.m_280509_(-58, -10, 58, 11, 0xe0121212);
        graphics.m_280262_();
        pose.m_85837_(0, 0, -0.75);
        graphics.m_280509_(-53, -5, -49, -1, color);
        graphics.m_280488_(client.f_91062_, label, -44, -7, WHITE);
        String percent = percentValue + "%";
        graphics.m_280488_(client.f_91062_, percent, 53 - client.f_91062_.m_92895_(percent), -7, WHITE);
        progress(graphics, -53, 5, 106, percentValue, color);
        graphics.m_280262_();
    }

    static void render(Minecraft client, GuiGraphics graphics, int width, int height) {
        GeneratorHud hud = HealthSync.clientGenerator();
        if (hud.center() == null || client.f_91080_ != null) return;
        int x = width / 2;
        int y = height / 2;
        if (hud.interference() > 0 && hud.repairing())
            centered(client, graphics, "⚡ Помехи · " + hud.interference() + " с", x, y + 46, WHITE);
        if (!hud.repairing()) {
            if (hud.progress() < GeneratorObjective.REPAIR_TICKS && HealthSync.clientProfile().generators() >= 0
                    && client.f_91077_ instanceof net.minecraft.world.phys.BlockHitResult hit
                    && client.f_91074_.m_9236_().m_8055_(hit.m_82425_()).m_60713_(ChangedBlocks.GENERATOR.get())) {
                centered(client, graphics, BindingLabel.of(client.f_91066_.f_92095_) + " — ремонт", x, y + 20, WHITE);
            }
            return;
        }

        int color = hud.flash() ? FAILURE : PROGRESS;

        String status = switch (hud.feedback()) {
            case -1 -> "Сбой · −" + GeneratorObjective.FAILURE_PERCENT + "%";
            case 1 -> "Хорошо";
            case 2 -> "Точно · +3%";
            default -> "Ремонт";
        };
        repairBar(client, graphics, x, height, status, percent(hud), color);
        if (hud.check() == 0) return;
        float now = client.f_91074_.f_19797_ + client.m_91296_();
        if (check != hud.check()) {
            reset();
            check = hud.check();
            startedAt = now;
            displayedStep = 0;
        }
        if (!answered) displayedStep = GeneratorCheck.cursor((now - startedAt) / HealthSync.lobby.rules().pace());
        squareCheck(client, graphics, x, y, hud);
    }

    private static void squareCheck(Minecraft client, GuiGraphics graphics, int x, int y, GeneratorHud hud) {
        int direction = hud.reverse() ? -1 : 1;
        int radius = GeneratorCheck.RADIUS;
        graphics.m_280509_(x - radius - 5, y - radius - 5, x + radius + 6, y + radius + 6, 0xd0121212);
        for (int step = 0; step < GeneratorCheck.PERIMETER; step++) {
            int zone = GeneratorCheck.zone(step, hud.target(), hud.engineer());
            int color = zone == 2 ? WHITE : zone == 1 ? MUTED : 0xff5f5f5f;
            mark(graphics, x, y, radius, step * direction, zone > 0 ? 3 : 1, color);
        }
        mark(graphics, x, y, radius, displayedStep * direction, 5, WHITE);
        mark(graphics, x, y, radius, displayedStep * direction, 2, 0xff151515);
        String key = DeviceDisplay.key(client.f_91066_, hud.key());
        centered(client, graphics, key, x, y - 8, WHITE);
        int ticks = Math.max(0, GeneratorCheck.TICKS - displayedStep * GeneratorCheck.TICKS / GeneratorCheck.PERIMETER) * HealthSync.lobby.rules().pace();
        graphics.m_280137_(client.f_91062_, (ticks + 19) / 20 + " с", x, y + 5, MUTED);
    }

    static void repairBar(Minecraft client, GuiGraphics graphics, int x, int height, String status, int value, int color) {
        int barY = Math.min(height - 38, height / 2 + 52);
        graphics.m_280509_(x - 66, barY - 5, x + 66, barY + 16, 0xc0121212);
        graphics.m_280488_(client.f_91062_, status, x - 61, barY - 2, color);
        String percent = value + "%";
        graphics.m_280488_(client.f_91062_, percent, x + 61 - client.f_91062_.m_92895_(percent), barY - 2, WHITE);
        progress(graphics, x - 61, barY + 9, 122, value, color);
        centered(client, graphics, BindingLabel.of(client.f_91066_.f_92090_) + " — отмена", x, barY + 22, MUTED);
    }

    static void mark(GuiGraphics graphics, int x, int y, int radius, int step, int size, int color) {
        int side = radius * 2;
        int distance = Math.floorMod(step + radius, side * 4);
        int along = distance % side;
        int dx = switch (distance / side) {
            case 0 -> along - radius;
            case 1 -> radius;
            case 2 -> radius - along;
            default -> -radius;
        };
        int dy = switch (distance / side) {
            case 0 -> -radius;
            case 1 -> along - radius;
            case 2 -> radius;
            default -> radius - along;
        };
        graphics.m_280509_(x + dx - size, y + dy - size, x + dx + size + 1, y + dy + size + 1, color);
    }

    private static void centered(Minecraft client, GuiGraphics graphics, String text, int x, int y, int color) {
        int half = client.f_91062_.m_92895_(text) / 2;
        graphics.m_280509_(x - half - 3, y - 3, x + half + 4, y + 10, 0xd0121212);
        graphics.m_280488_(client.f_91062_, text, x - half, y, color);
    }

    private static void progress(GuiGraphics graphics, int x, int y, int width, int value, int color) {
        graphics.m_280509_(x, y, x + width, y + 3, 0xff494949);
        int filled = width * value / 100;
        if (filled > 0) graphics.m_280509_(x, y, x + filled, y + 3, color);
    }

    private static int percent(GeneratorHud hud) {
        return hud.progress() * 100 / GeneratorObjective.REPAIR_TICKS;
    }
}

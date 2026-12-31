package lockdown;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.lwjgl.glfw.GLFW;

final class VentScreen extends Screen {
    private static final int ROW = 38;
    private static final long SCROLL_NANOS = 150_000_000L;
    private static final String HINT = "Колесо — выбор · ПКМ — переход · Esc — выйти";

    private final List<Ventilation.Route> routes;
    private int selected;
    private double scrollStart;
    private long scrollAt;
    private double mouseX, mouseY;
    private boolean mouseSeeded;
    private int previousCursorMode;
    private float yaw, pitch;
    private ArmorStand camera;
    private boolean closing, confirming;

    private VentScreen(List<Ventilation.Route> routes) {
        super(Component.m_237113_("Вентиляция"));
        this.routes = routes;
    }

    static void open(Ventilation.Menu menu) {
        var client = Minecraft.m_91087_();
        if (menu.routes().isEmpty()) {
            if (client.f_91080_ instanceof VentScreen screen) {
                screen.closing = true;
                client.m_91152_(null);
            }
        } else if (client.f_91074_ != null) {
            client.m_91152_(new VentScreen(menu.routes()));
        }
    }

    @Override protected void m_7856_() {
        mouseSeeded = false;
        if (camera != null) return;
        var player = f_96541_.f_91074_;
        camera = new ArmorStand(player.m_9236_(), 0, 0, 0);
        yaw = player.m_146908_();
        pitch = player.m_146909_();
        select();
        f_96541_.m_91118_(camera);
        long window = f_96541_.m_91268_().m_85439_();
        previousCursorMode = GLFW.glfwGetInputMode(window, GLFW.GLFW_CURSOR);
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_DISABLED);
    }

    private void select() {
        int index = Math.floorMod(selected, routes.size());
        var pos = routes.get(index).target();
        camera.m_19890_(pos.m_123341_() + 0.5, pos.m_123342_() - 0.3, pos.m_123343_() + 0.5, yaw, pitch);
        camera.f_20885_ = camera.f_20886_ = yaw;
        HealthSync.request(LobbyProtocol.Action.VENT, index, "");
    }

    @Override public void m_94757_(double x, double y) {
        double dx = x - mouseX, dy = y - mouseY;
        mouseX = x;
        mouseY = y;
        boolean rotate = mouseSeeded && f_96541_.m_91302_() && camera != null && !confirming;
        mouseSeeded = f_96541_.m_91302_();
        if (!rotate) return;

        var window = f_96541_.m_91268_();
        var options = f_96541_.f_91066_;
        double sensitivity = options.m_231964_().m_231551_() * 0.6 + 0.2;
        double scale = sensitivity * sensitivity * sensitivity * 8 * 0.15;
        yaw = (float) ((yaw + dx * window.m_85443_() / f_96543_ * scale) % 360);
        if (options.m_231820_().m_231551_()) dy = -dy;
        pitch = (float) Math.max(-89.5, Math.min(89.5, pitch + dy * window.m_85444_() / f_96544_ * scale));
        camera.m_146922_(yaw);
        camera.f_19859_ = yaw;
        camera.f_20885_ = camera.f_20886_ = yaw;
        camera.m_146926_(pitch);
        camera.f_19860_ = pitch;
    }

    @Override public boolean m_6375_(double x, double y, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && !confirming) {
            confirming = true;
            HealthSync.request(LobbyProtocol.Action.VENT, Ventilation.TRAVEL, "");
        }
        return true;
    }

    @Override public boolean m_6050_(double x, double y, double amount) {
        if (routes.size() > 1 && amount != 0 && !confirming) {
            long now = System.nanoTime();
            double position = scrollPosition(now);
            selected += amount > 0 ? -1 : 1;
            scrollStart = Math.max(selected - 1.0, Math.min(selected + 1.0, position));
            scrollAt = now;
            select();
        }
        return true;
    }

    private double scrollPosition(long now) {
        double remaining = 1 - Math.min(1, (now - scrollAt) / (double) SCROLL_NANOS);
        return selected + (scrollStart - selected) * remaining * remaining * remaining;
    }

    @Override public boolean m_7043_() { return false; }

    @Override public void m_7861_() {
        if (camera != null) {
            long window = f_96541_.m_91268_().m_85439_();
            GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, previousCursorMode);
            if (f_96541_.m_91288_() == camera) f_96541_.m_91118_(f_96541_.f_91074_);
        }
        if (!closing && f_96541_.f_91074_ != null) HealthSync.request(LobbyProtocol.Action.VENT, Ventilation.CANCEL, "");
    }

    @Override public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (!f_96541_.m_91302_()) mouseSeeded = false;
        int x = f_96543_ / 2 + 24;
        int width = Math.min(154, f_96543_ - x - 6);
        int center = f_96544_ / 2;
        int half = Math.min(56, center - 14);
        if (width > 12 && half > 0) {
            graphics.m_280588_(x, center - half, x + width, center + half);
            double scroll = scrollPosition(System.nanoTime());
            int first = (int) Math.ceil(scroll - 1.6);
            int last = (int) Math.floor(scroll + 1.6);
            for (int i = first; i <= last; i++) {
                if (routes.size() == 1 && i != selected) continue;
                drawRoute(graphics, routes.get(Math.floorMod(i, routes.size())), x, width,
                        center + (int) Math.round((i - scroll) * ROW), i == selected, Math.abs(i - scroll));
            }
            graphics.m_280618_();
        }
        String hint = f_96547_.m_92834_(HINT, f_96543_ - 16);
        int hintWidth = f_96547_.m_92895_(hint);
        int left = (f_96543_ - hintWidth) / 2;
        int y = f_96544_ - 18;
        graphics.m_280509_(left - 4, y - 3, left + hintWidth + 4, y + 11, 0xa0000000);
        graphics.m_280488_(f_96547_, hint, left, y, 0xffeeeeee);
    }

    private void drawRoute(GuiGraphics graphics, Ventilation.Route route, int x, int width, int y, boolean active, double offset) {
        int top = y - (active ? 17 : 12);
        double fade = active ? 1 : Math.max(0, Math.min(1, (1.6 - offset) / 0.6));
        int background = (int) ((active ? 184 : 128) * fade) << 24;
        graphics.m_280509_(x, top, x + width, y + (active ? 17 : 12), background);
        int color = active ? 0xffffffff : Math.max(5, (int) (255 * fade)) << 24 | 0xa0a0a0;
        graphics.m_280488_(f_96547_, f_96547_.m_92834_(route.zone(), width - 12), x + 6, top + 3, color);
        graphics.m_280488_(f_96547_, f_96547_.m_92834_(route.name(), width - 12), x + 6, top + 13, color);
        if (active) {
            graphics.m_280488_(f_96547_, route.meters() + " м  ·  " + route.seconds() + " с",
                    x + 6, top + 23, color);
        }
    }
}

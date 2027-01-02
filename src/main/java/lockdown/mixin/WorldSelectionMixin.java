package lockdown.mixin;

import java.util.ArrayList;
import java.util.List;
import lockdown.MenuFrame;
import lockdown.LobbyScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SelectWorldScreen.class, remap = false)
abstract class WorldSelectionMixin extends Screen {
    @Shadow protected EditBox f_101330_;
    @Shadow private WorldSelectionList f_101336_;
    @Unique private boolean lockdown$manage;
    @Unique private final List<AbstractWidget> lockdown$main = new ArrayList<>();
    @Unique private final List<AbstractWidget> lockdown$extra = new ArrayList<>();

    protected WorldSelectionMixin(Component title) { super(title); }

    @Inject(method = "m_7856_", at = @At("TAIL"))
    private void lockdown$init(CallbackInfo ci) {
        lockdown$main.clear();
        lockdown$extra.clear();
        var box = MenuFrame.dock(this);
        MenuFrame.place(f_101330_, box.x() + 7, box.top() + 21, box.width() - 14, 17);
        f_101330_.m_94167_(MenuFrame.label("selectWorld.search").getString());
        f_101336_.m_93437_(box.width() - 10, box.height(), box.top() + 43, box.bottom() - 5);
        f_101336_.m_93507_(box.x() + 5);
        f_101336_.m_93410_(f_101336_.m_93517_());
        for (var child : m_6702_()) {
            if (!(child instanceof Button button)) continue;
            var text = button.m_6035_();
            if (text.equals(MenuFrame.label("selectWorld.select")) || text.equals(MenuFrame.label("selectWorld.create")))
                lockdown$main.add(button);
            else if (text.equals(MenuFrame.label("selectWorld.edit")) || text.equals(MenuFrame.label("selectWorld.delete"))
                    || text.equals(MenuFrame.label("selectWorld.recreate"))) lockdown$extra.add(button);
            else button.f_93624_ = false;
        }
        if (f_96541_.f_91080_ instanceof LobbyScreen lobby && lobby.embedded(this)) {
            for (String action : List.of("practice", "edit")) {
                var key = "lockdown.menu." + action;
                lockdown$main.add(m_142416_(MenuFrame.action(MenuFrame.label(key), false, () -> {
                    lobby.worldAction(action);
                    f_101336_.m_101684_().ifPresent(entry -> entry.m_170323_());
                })));
            }
        }
        lockdown$main.add(m_142416_(MenuFrame.action(MenuFrame.label("lockdown.menu.manage"), false,
                () -> lockdown$page(true))));
        lockdown$main.add(m_142416_(MenuFrame.action(MenuFrame.label("gui.back"), false, this::m_7379_)));
        lockdown$extra.add(m_142416_(MenuFrame.action(MenuFrame.label("gui.back"), false, () -> lockdown$page(false))));
        lockdown$page(lockdown$manage);
    }

    @Unique private void lockdown$page(boolean manage) {
        lockdown$manage = manage;
        var box = MenuFrame.dock(this);
        for (var group : List.of(lockdown$main, lockdown$extra)) {
            for (int i = 0; i < group.size(); i++) {
                var control = group.get(i);
                control.f_93624_ = (group == lockdown$extra) == manage;
                MenuFrame.nav(box, control, i, group.size());
            }
        }
        m_7522_(f_101330_);
    }

    @Inject(method = "m_7933_", at = @At("HEAD"), cancellable = true)
    private void lockdown$back(int key, int scan, int mods, CallbackInfoReturnable<Boolean> ci) {
        if (key == 256 && lockdown$manage) {
            lockdown$page(false);
            ci.setReturnValue(true);
        }
    }

    @Inject(method = "m_88315_", at = @At("HEAD"), cancellable = true)
    private void lockdown$draw(GuiGraphics g, int x, int y, float ticks, CallbackInfo ci) {
        var box = MenuFrame.dock(this);
        boolean selected = f_101336_.m_101684_().isPresent();
        if (!selected && lockdown$manage) lockdown$page(false);
        for (var button : lockdown$main) {
            var title = button.m_6035_();
            if (!title.equals(MenuFrame.label("selectWorld.create")) && !title.equals(MenuFrame.label("gui.back")))
                button.f_93624_ = selected && !lockdown$manage;
        }
        MenuFrame.frame(this, g, f_96547_, m_96636_());
        f_101336_.m_88315_(g, x, y, ticks);
        if (f_101336_.m_6702_().isEmpty()) {
            MenuFrame.text(g, f_96547_, MenuFrame.label(f_101330_.m_94155_().isBlank()
                    ? "lockdown.menu.no_worlds" : "lockdown.menu.no_results"), box.x() + 8, box.top() + 48,
                    box.width() - 16, 0xffc5cdd1);
        }
        f_101330_.m_88315_(g, x, y, ticks);
        super.m_88315_(g, x, y, ticks);
        ci.cancel();
    }
}

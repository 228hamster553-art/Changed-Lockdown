package lockdown.mixin;

import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {WorldSelectionList.class, ServerSelectionList.class}, remap = false)
abstract class BrowserListMixin {
    @Inject(method = "m_5759_", at = @At("RETURN"), cancellable = true)
    private void lockdown$width(CallbackInfoReturnable<Integer> ci) {
        var list = (AbstractSelectionList<?>)(Object)this;
        var bounds = list.m_264198_();
        ci.setReturnValue(Math.min(430, bounds.f_263770_() - 18));
    }

    @Inject(method = "m_5756_", at = @At("RETURN"), cancellable = true)
    private void lockdown$scrollbar(CallbackInfoReturnable<Integer> ci) {
        var list = (AbstractSelectionList<?>)(Object)this;
        ci.setReturnValue(list.m_264198_().m_274349_() - 7);
    }
}

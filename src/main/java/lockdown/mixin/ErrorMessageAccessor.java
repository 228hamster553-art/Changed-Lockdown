package lockdown.mixin;

import net.minecraft.client.gui.screens.ErrorScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ErrorScreen.class, remap = false)
interface ErrorMessageAccessor {
    @Accessor("f_96047_")
    Component lockdown$message();
}

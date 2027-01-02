package lockdown.mixin;

import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = DisconnectedScreen.class, remap = false)
public interface DisconnectAccessor {
    @Accessor("f_95990_")
    net.minecraft.client.gui.screens.Screen lockdown$parent();
    @Accessor("f_95988_")
    Component lockdown$reason();
}

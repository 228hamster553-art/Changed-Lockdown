package lockdown.mixin;

import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = Gui.class, remap = false)
public interface GuiTitleAccessor {
    @Accessor("f_93001_")
    Component lockdown$title();
}

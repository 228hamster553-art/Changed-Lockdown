package lockdown.mixin;

import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ChatScreen.class, remap = false)
public interface ChatScreenAccessor {
    @Accessor("f_95576_")
    String lockdown$initialInput();
}

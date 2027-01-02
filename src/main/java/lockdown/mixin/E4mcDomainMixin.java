package lockdown.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "link.e4mc.QuiclimeSession$ControlMessageCodec$DomainAssignmentCompleteMessageClientbound", remap = false)
public interface E4mcDomainMixin {
    @Accessor("domain")
    String lockdown$domain();
}

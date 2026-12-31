package lockdown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import lockdown.RoleTitle;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ForgeGui.class, remap = false)
abstract class RoleTitleScaleMixin {
    @Redirect(method = "renderTitle", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/vertex/PoseStack;m_85841_(FFF)V", ordinal = 0))
    private void lockdown$fitBriefing(PoseStack pose, float x, float y, float z) {
        var title = ((GuiTitleAccessor) this).lockdown$title();
        String task = title == null ? "" : RoleTitle.layoutText(title.getString());
        if (task.isEmpty()) {
            pose.m_85841_(x, y, z);
            return;
        }
        var client = Minecraft.m_91087_();
        int width = client.m_91268_().m_85445_();
        int textWidth = client.f_91062_.m_92895_(task);
        float scale = Math.min(x, Math.max(1, (width - 20) / (float) Math.max(1, textWidth)));
        pose.m_85841_(scale, scale, scale);
    }
}

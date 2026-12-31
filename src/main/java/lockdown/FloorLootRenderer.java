package lockdown;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "lockdown", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FloorLootRenderer extends EntityRenderer<ItemEntity> {
    private static final ResourceLocation ATLAS = new ResourceLocation("minecraft", "textures/atlas/blocks.png");
    private final ItemRenderer items;

    private FloorLootRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.m_174025_();
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(FloorLoot.TYPE.get(), FloorLootRenderer::new);
    }

    @SubscribeEvent
    public static void registerCardColors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) {
        for (var entry : RoundItems.ACCESS_CARDS.entrySet()) {
            int color = switch (entry.getKey()) {
                case WAREHOUSE -> 0xff9f42;
                case LABORATORY -> 0xffffff;
                case SAMPLES -> 0x98f870;
                case HOUSING -> 0xff5656;
                case FLOODED -> 0x58a5ff;
                case DEEP -> 0xbe78ff;
                case DARK -> 0x687382;
                case SERVICE -> 0xbfc6cf;
            };
            event.register((stack, index) -> color, entry.getValue().get());
        }
    }

    public static boolean isCard(ItemStack stack) {
        var item = stack.m_41720_();
        return item == RoundItems.ACCESS_CARD.get() || item == RoundItems.LIFT_CARD.get()
                || RoundItems.isLocationCard(stack);
    }

    public static boolean liesFlat(ItemStack stack) {
        return isCard(stack) || RoundItems.isBaton(stack);
    }

    @Override
    public void m_7392_(ItemEntity loot, float yaw, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light) {
        pose.m_85836_();
        pose.m_252781_(Axis.f_252529_.m_252977_(-90));
        var stack = loot.m_32055_();
        if (!isCard(stack)) {
            pose.m_85841_(1.35F, 1.35F, 1.35F);
        }
        items.m_269128_(stack, ItemDisplayContext.GROUND, light,
                OverlayTexture.f_118083_, pose, buffers, loot.m_9236_(), loot.m_19879_());
        pose.m_85849_();
    }

    @Override
    public ResourceLocation m_5478_(ItemEntity loot) {
        return ATLAS;
    }
}

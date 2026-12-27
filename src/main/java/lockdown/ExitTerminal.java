package lockdown;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraftforge.registries.ForgeRegistries;

final class ExitTerminal extends HorizontalDirectionalBlock {
    ExitTerminal() {
        super(BlockBehaviour.Properties.m_60926_(
                ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft", "iron_block"))).m_60955_());
    }

    @Override
    protected void m_7926_(StateDefinition.Builder<Block, BlockState> builder) {
        builder.m_61104_(f_54117_);
    }

}

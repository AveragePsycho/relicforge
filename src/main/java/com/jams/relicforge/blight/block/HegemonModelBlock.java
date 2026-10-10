package com.jams.relicforge.blight.block;

import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.entity.BlightHegemon;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * The Model (part 3 section 11, rf230): a Hegemon's trophy, one per kill. A walnut-and-brass plinth with that very
 * Hegemon drawn over it at desk size from its genome, turning slowly and pulsing in its colour; every one is unique.
 */
public class HegemonModelBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 4, 14);

    public HegemonModelBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HegemonModelBlockEntity(pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    @SuppressWarnings("deprecation")
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    /** The Model of this genome, as an item (placed, its block entity takes the genome). */
    public static ItemStack of(HegemonGenome g) {
        ItemStack s = new ItemStack(com.jams.relicforge.registry.ModItems.HEGEMON_MODEL.get());
        CompoundTag be = new CompoundTag();
        be.put("Genome", BlightHegemon.write(g));
        s.getOrCreateTag().put("BlockEntityTag", be);
        return s;
    }

    @Override
    public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> tip, TooltipFlag flag) {
        CompoundTag be = stack.getTagElement("BlockEntityTag");
        if (be == null || !be.contains("Genome")) {
            tip.add(Component.translatable("block.relicforge.hegemon_model.blank").withStyle(ChatFormatting.GRAY));
            return;
        }
        CompoundTag g = be.getCompound("Genome");
        tip.add(Component.literal(g.getString("Name")).withStyle(ChatFormatting.AQUA));
        String cls = g.getString("Class");
        tip.add(Component.translatable("block.relicforge.hegemon_model.line", g.getInt("Strain"),
                cls.isEmpty() ? "?" : cls.charAt(0) + cls.substring(1).toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GRAY));
    }
}

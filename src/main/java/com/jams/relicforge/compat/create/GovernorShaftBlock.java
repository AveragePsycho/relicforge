package com.jams.relicforge.compat.create;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The Governor Shaft (Create integration, layer 2): what a Create shaft becomes when it's set against a Mana Governor's
 * keystone (rune.Governors). It's the only part of the Governor that Create sees: a generator turning the way it FACES, out
 * of the keystone. A brass flange is bolted to the keystone end; the shaft itself turns (client: GovernorShaftRenderer).
 * The player never holds one: it drops, and picks, an ordinary Create shaft, and turns back into one once no Governor
 * drives it.
 */
public class GovernorShaftBlock extends DirectionalKineticBlock implements IBE<GovernorShaftBlockEntity> {
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        for (Direction d : Direction.values()) SHAPES.put(d, shape(d));
    }

    public GovernorShaftBlock(Properties properties) {
        super(properties);
    }

    /** The shaft along its axis and the flange at the keystone end (the end opposite {@code facing}). */
    private static VoxelShape shape(Direction facing) {
        double[] lo = new double[3], hi = new double[3], slo = new double[3], shi = new double[3];
        Direction back = facing.getOpposite();
        for (Direction.Axis a : Direction.Axis.values()) {
            int i = a.ordinal();
            if (a == facing.getAxis()) {
                boolean positive = back.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                lo[i] = positive ? 13 : 0;
                hi[i] = positive ? 16 : 3;
                slo[i] = 0;
                shi[i] = 16;
            } else {
                lo[i] = 2;
                hi[i] = 14;
                slo[i] = 6;
                shi[i] = 10;
            }
        }
        return Shapes.or(box(lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]), box(slo[0], slo[1], slo[2], shi[0], shi[1], shi[2]));
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(FACING).getAxis();
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of(new ItemStack(CreateKinetics.shaft().getBlock()));
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        return new ItemStack(CreateKinetics.shaft().getBlock());
    }

    /**
     * Create's jar is compiled with Minecraft's SRG names, so its IBE default for this doesn't count at compile time
     * (it does at run time); spelled out here.
     */
    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return getBlockEntityType().create(pos, state);
    }

    @Override
    public Class<GovernorShaftBlockEntity> getBlockEntityClass() {
        return GovernorShaftBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends GovernorShaftBlockEntity> getBlockEntityType() {
        return CreateKinetics.GOVERNOR_SHAFT_BE.get();
    }
}

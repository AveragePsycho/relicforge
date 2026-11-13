package com.jams.relicforge.block.forge;

import com.jams.relicforge.workshop.Drains;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * rf770 (liquids step 2): the kiln's way out. The Kiln Drain stands in the kiln's wall (it doesn't grade it); fuel and
 * metal used on it go into the kiln as at the Casting Forge. The Faucet hangs on the drain's outer face and opens the
 * pour; the Output Spout hangs under a Pour Channel and drops what runs along it into the table below. rf771: the Kiln
 * Tank, in the wall too, holds the kiln's fuel (lava only in a tank) and shows how much is left. rf772: a Kiln Duct in the
 * wall joins another hollow to the kiln; the Casting Basin, fed like a table, casts a block of the bottom layer; sneaking
 * at the faucet turns the layers.
 */
public class KilnPartBlock extends ForgePartBlock {
    public enum Role { DRAIN, FAUCET, SPOUT, TANK, DUCT, BASIN }

    private final Role role;

    public KilnPartBlock(Properties properties, double[][] boxes, Role role) {
        super(properties, boxes);
        this.role = role;
    }

    public Role role() {
        return role;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // A faucet put on a drain's face points away from it. rf779: one set down beside a drain any other way does too,
        // so it never ends up pouring back into the wall.
        Direction face = context.getClickedFace();
        if (role == Role.FAUCET) {
            BlockPos at = context.getClickedPos();
            if (face.getAxis().isHorizontal() && context.getLevel().getBlockState(at.relative(face.getOpposite())).is(com.jams.relicforge.registry.ModBlocks.KILN_DRAIN.get()))
                return defaultBlockState().setValue(FACING, face);
            for (Direction d : Direction.Plane.HORIZONTAL)
                if (context.getLevel().getBlockState(at.relative(d)).is(com.jams.relicforge.registry.ModBlocks.KILN_DRAIN.get()))
                    return defaultBlockState().setValue(FACING, d.getOpposite());
            if (face.getAxis().isHorizontal()) return defaultBlockState().setValue(FACING, face);
        }
        return super.getStateForPlacement(context);
    }

    /** Redstone: a Faucet under a signal pours by itself, and again each time its casting has left, while the signal holds. */
    @Override
    @SuppressWarnings("deprecation")
    public void neighborChanged(BlockState state, Level level, BlockPos pos, net.minecraft.world.level.block.Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (role == Role.FAUCET && !level.isClientSide() && level.hasNeighborSignal(pos) && !level.getBlockTicks().hasScheduledTick(pos, this))
            level.scheduleTick(pos, this, 2);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void tick(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
        if (role != Role.FAUCET || !level.hasNeighborSignal(pos)) return;
        com.jams.relicforge.workshop.Kilns.auto(level, pos, state);
        level.scheduleTick(pos, this, com.jams.relicforge.workshop.CastRelease.SET + 10);
    }

    @Override
    @SuppressWarnings("deprecation")
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (role == Role.SPOUT || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            if (role == Role.BASIN) {
                if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
                com.jams.relicforge.workshop.Kilns.castOut(sp, pos, true);
                return InteractionResult.CONSUME;
            }
            BlockPos drain = role == Role.DRAIN || role == Role.TANK || role == Role.DUCT ? pos : pos.relative(state.getValue(FACING).getOpposite());
            BlockPos hearth = Drains.hearthOf(level, drain);
            if (hearth == null) {
                com.jams.relicforge.workshop.CastingService.refuse(sp, "no_kiln");
                return InteractionResult.CONSUME;
            }
            ItemStack held = player.getItemInHand(hand);
            if ((role == Role.DRAIN || role == Role.TANK) && !held.isEmpty()
                    && com.jams.relicforge.workshop.Kilns.feed(sp, hearth, held, player.isShiftKeyDown())) return InteractionResult.CONSUME;
            if (role == Role.FAUCET && held.isEmpty() && player.isShiftKeyDown()) {
                com.jams.relicforge.workshop.Kilns.turn(sp, hearth);
                return InteractionResult.CONSUME;
            }
            if (role == Role.TANK || role == Role.DUCT) {
                if (level.getBlockEntity(hearth) instanceof com.jams.relicforge.block.RelicForgeBlockEntity be) {
                    com.jams.relicforge.workshop.Kilns.read((net.minecraft.server.level.ServerLevel) level, hearth, be);
                    com.jams.relicforge.workshop.Kilns.status(sp, be, null);
                }
                return InteractionResult.CONSUME;
            }
            com.jams.relicforge.workshop.CastingService.openFrom(sp, hearth);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }
}

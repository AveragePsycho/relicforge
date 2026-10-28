package com.jams.relicforge.sundry;

import com.jams.relicforge.block.RelicSpikeBlock;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.sundry.SetPiece;
import com.jams.relicforge.core.sundry.SundryGenome;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.TerrainSpikes;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * The set pieces with a runtime of their own (S12 A): the Pocket Bridge unrolling a causeway a block a tick, and the Pocket
 * Shelter's hut. What they raise is the relic's own masonry in its element's colour, dropping nothing when broken, so a
 * packet never turns into building blocks. It crumbles after a while like any conjured block (Jams 2026-10-28), unless the
 * relic carries the permanent_terrain modifier. Every block asks the world's
 * protections first (Casters.mayEdit), so a claim refuses it.
 */
public final class PocketWorks {
    private PocketWorks() {}

    /** A causeway's length: 16 blocks, 4 more a rank. */
    static int bridgeLength(SundryGenome g) {
        return 16 + 4 * g.rarity().ordinal();
    }

    /** How long a bridge stands: a minute, 15 s more a rank. */
    static int bridgeTicks(SundryGenome g) {
        return (60 + 15 * g.rarity().ordinal()) * 20;
    }

    /** How long a shelter stands: two minutes, 30 s more a rank. */
    static int shelterTicks(SundryGenome g) {
        return (120 + 30 * g.rarity().ordinal()) * 20;
    }

    /** Whether what it raises stays (the permanent_terrain modifier). */
    static boolean permanent(SundryGenome g) {
        return g.relic().activeModifiers().contains("permanent_terrain");
    }

    /** A landed packet with a runtime of its own: true if it took the landing (nothing else goes off). */
    static boolean burst(ServerPlayer p, SundryGenome g, Vec3 at, Vec3 look) {
        SetPiece sp = g.isSetPiece() ? Sundries.setPieces().get(g.setPiece()) : null;
        if (sp == null) return false;
        return switch (sp.runtime()) {
            case SetPiece.BRIDGE -> {
                bridge(p, g, at, look);
                yield true;
            }
            case SetPiece.SHELTER -> {
                shelter(p, g, at, look);
                yield true;
            }
            default -> false;
        };
    }

    private static BlockState masonry(SundryGenome g) {
        String element = g.relic().elements().isEmpty() ? "" : g.relic().elements().get(0);
        return ModBlocks.RELIC_RAMPART.get().defaultBlockState()
                .setValue(RelicSpikeBlock.ELEMENT, ElementStyle.index(element))
                .setValue(RelicSpikeBlock.PERMANENT, permanent(g));
    }

    /**
     * From where the packet landed, on along the way it was thrown, at the level it landed on, a block a tick: over air,
     * water or lava, through anything a block may replace, skipping solid blocks and refused places.
     */
    static void bridge(ServerPlayer p, SundryGenome g, Vec3 landed, Vec3 thrown) {
        ServerLevel level = p.serverLevel();
        Vec3 dir = SundryCaster.flat(thrown);
        Vec3 from = new Vec3(landed.x, 0, landed.z).subtract(dir.scale(0.5));
        int y = BlockPos.containing(landed).getY() - 1;
        boolean keep = permanent(g);
        int ticks = bridgeTicks(g);
        BlockState state = masonry(g);
        CastContext ctx = CastContext.of(p, g.relic(), 1.0);
        int length = bridgeLength(g);
        for (int i = 1; i <= length; i++) {
            Vec3 step = from.add(dir.scale(i - 1));
            BlockPos pos = new BlockPos((int) Math.floor(step.x), y, (int) Math.floor(step.z));
            final int k = i;
            RelicScheduler.later(i, () -> {
                if (!level.isLoaded(pos)) return;
                BlockState here = level.getBlockState(pos);
                if (here.is(state.getBlock())) return;
                if (!here.canBeReplaced() || !Casters.mayEdit(level, p, pos, state)) return;
                TerrainSpikes.conjure(ctx, pos, state, keep, ticks);
                if (k % 3 == 0) level.playSound(null, pos, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.6f, 0.8f + k * 0.01f);
            });
        }
    }

    /**
     * A hut for a first night: a 5 by 5 footprint, walls 3 high, a roof, a door facing the thrower and a lantern inside, all
     * gone again after {@link #shelterTicks} unless the relic has permanent_terrain.
     * Only what a block may replace is built on; the room inside is cleared of plants and snow, never of terrain.
     */
    static void shelter(ServerPlayer p, SundryGenome g, Vec3 landed, Vec3 look) {
        ServerLevel level = p.serverLevel();
        BlockPos base = BlockPos.containing(landed);
        Direction near = Direction.getNearest(-look.x, 0, -look.z); // the door looks back at the thrower
        final Direction facing = near.getAxis().isVertical() ? p.getDirection().getOpposite() : near;
        BlockState wall = masonry(g);
        CastContext ctx = CastContext.of(p, g.relic(), 1.0);
        int delay = 0;
        for (int dy = -1; dy <= 3; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                    boolean shell = dy == -1 || dy == 3 || edge;
                    BlockPos pos = base.offset(dx, dy, dz);
                    if (!shell) continue;
                    // The doorway: the middle of the wall the door faces, two high.
                    if (edge && dy >= 0 && dy <= 1 && isDoorway(dx, dz, facing)) continue;
                    final int when = delay++ / 6;
                    RelicScheduler.later(1 + when, () -> place(level, p, ctx, pos, wall, permanent(g), shelterTicks(g)));
                }
            }
        }
        BlockPos door = base.relative(facing, 2);
        BlockPos lamp = base.relative(facing.getOpposite(), 1).relative(facing.getClockWise(), 1);
        RelicScheduler.later(2 + delay / 6, () -> {
            if (level.getBlockState(door).canBeReplaced() && level.getBlockState(door.above()).canBeReplaced()
                    && Casters.mayEdit(level, p, door, Blocks.SPRUCE_DOOR.defaultBlockState())) {
                BlockState d = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, facing.getOpposite());
                fit(level, door, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), g);
                fit(level, door.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), g);
            }
            if (level.getBlockState(lamp).canBeReplaced() && Casters.mayEdit(level, p, lamp, Blocks.LANTERN.defaultBlockState())) {
                fit(level, lamp, Blocks.LANTERN.defaultBlockState(), g);
            }
            level.playSound(null, base, SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1f, 0.8f);
        });
    }

    /** Whether a sundry is stuck on something rather than used (the Exit Sign Sticker, stuck on a door). */
    static boolean stuck(net.minecraft.world.item.ItemStack stack) {
        SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
        if (g == null || !g.isSetPiece()) return false;
        SetPiece sp = Sundries.setPieces().get(g.setPiece());
        return sp != null && SetPiece.EXIT_SIGN.equals(sp.runtime());
    }

    /**
     * The Exit Sign Sticker stuck on a locked office door in the Backrooms: for a few seconds the door leads a floor up, under
     * the Staff Key's rules (StaffKey.use): from the Lobby out into the world, from any deeper floor back to the Lobby.
     * Anywhere else it doesn't stick (the thunk).
     */
    static net.minecraft.world.InteractionResult stick(net.minecraft.world.item.context.UseOnContext ctx) {
        if (ctx.getLevel().isClientSide) return net.minecraft.world.InteractionResult.SUCCESS;
        ServerPlayer p = (ServerPlayer) ctx.getPlayer();
        net.minecraft.world.item.ItemStack stack = ctx.getItemInHand();
        SundryGenome g = SundryNbt.fromStack(stack).orElse(null);
        ServerLevel level = p.serverLevel();
        BlockPos pos = ctx.getClickedPos();
        if (g == null || !SundryCaster.free(p) || !SundryWear.ready(p, stack)) return net.minecraft.world.InteractionResult.FAIL;
        if (!com.jams.relicforge.backrooms.Backrooms.inside(level)
                || !com.jams.relicforge.artifact.utility.StaffKey.turnsIn(level, level.getBlockState(pos))) {
            com.jams.relicforge.juice.Juice.refused(p, SundryCaster.NO_SEAT, com.jams.relicforge.core.juice.JuiceRules.Refusal.OTHER);
            return net.minecraft.world.InteractionResult.FAIL;
        }
        var here = com.jams.relicforge.backrooms.BackroomsLevels.of(level);
        var to = here == com.jams.relicforge.backrooms.BackroomsLevels.LOBBY ? null : com.jams.relicforge.backrooms.BackroomsLevels.LOBBY;
        var r = com.jams.relicforge.artifact.utility.StaffKey.use(p, level, pos, EXIT_SIGN_SECONDS, to);
        if (r != net.minecraft.world.InteractionResult.SUCCESS) return r;
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 0.8f, 1.4f);
        SundryWear.spend(p, stack, g);
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    /** How long a stuck Exit Sign keeps its door open. */
    static final int EXIT_SIGN_SECONDS = 10;

    private static boolean isDoorway(int dx, int dz, Direction facing) {
        return dx == facing.getStepX() * 2 && dz == facing.getStepZ() * 2;
    }

    /**
     * The shelter's door or lantern: a real block, kept for good with permanent_terrain, otherwise only lent (it goes when
     * the walls do, drops nothing and survives a restart, effect.LentBlocks).
     */
    private static void fit(ServerLevel level, BlockPos pos, BlockState state, SundryGenome g) {
        if (permanent(g)) level.setBlock(pos, state, Block.UPDATE_ALL);
        else com.jams.relicforge.effect.LentBlocks.get(level).lend(level, pos, state, level.getGameTime() + shelterTicks(g));
    }

    private static void place(ServerLevel level, ServerPlayer p, CastContext ctx, BlockPos pos, BlockState state, boolean keep, int ticks) {
        if (!level.isLoaded(pos)) return;
        BlockState here = level.getBlockState(pos);
        if (!here.canBeReplaced() || !Casters.mayEdit(level, p, pos, state)) return;
        TerrainSpikes.conjure(ctx, pos, state, keep, ticks);
    }
}

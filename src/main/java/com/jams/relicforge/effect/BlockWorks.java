package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.compose.BlockShapes;
import com.jams.relicforge.core.compose.Conditions;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The {@code set_block} primitive (rf204): blocks laid out in a shape where a power landed, rising into
 * place like conjured walls, and lent to the world ({@link LentBlocks}) until they crumble back. The
 * relic's own masonry ("element") and crystal ("crystal") are always allowed into open air; anything
 * that changes real ground (any other block, or over water and lava) needs a caster who may build there
 * (a player with build rights, through the break event so claims hold; a mob only with mobGriefing on).
 */
public final class BlockWorks {
    private BlockWorks() {}

    /** Where nothing can be lent: blocks with storage, blocks that fall, or air itself. */
    private static final Set<String> WARNED = new HashSet<>();

    public static void lay(CastContext ctx, EffectSpec e, Vec3 point, int ticks) {
        lay(ctx, e, point, ticks, ctx.look().x, ctx.look().z);
    }

    /**
     * As {@link #lay(CastContext, EffectSpec, Vec3, int)}, a wall or line laid along (fx, fz) rather than the caster's aim
     * (rf282). How many blocks it set rising.
     */
    public static int lay(CastContext ctx, EffectSpec e, Vec3 point, int ticks, double fx, double fz) {
        ServerLevel level = ctx.level();
        String element = ctx.genome().elements().isEmpty() ? "force" : ctx.genome().elements().get(0);
        String block = e.str("block", "element");
        boolean conjured = block.equals("element") || block.equals("crystal");
        BlockState state = conjured ? com.jams.relicforge.rite.DomainService.state(element, block.equals("crystal"))
                : withState(real(block), block, e.params().get("state"));
        if (state == null) return 0;
        List<String> replace = Conditions.words(e.params().get("replace"));
        if (replace.isEmpty()) replace = List.of("air");
        boolean intoAir = replace.equals(List.of("air"));
        if (!(conjured && intoAir) && !Casters.mayAlterTerrain(ctx)) return 0;

        String shape = e.str("shape", "spot");
        Vec3 origin = e.target().equals("self") ? ctx.feet() : point;
        List<int[]> offsets = BlockShapes.offsets(shape, e.num("radius", 2), e.integer("width", 5), e.integer("height", 3), fx, fz);
        BlockPos anchor = anchor(level, BlockPos.containing(origin), replace, shape);
        long due = level.getGameTime() + Math.max(20, ticks);
        int laid = 0;
        for (int[] o : offsets) {
            BlockPos pos = BlockShapes.follows(shape) ? surface(level, anchor.offset(o[0], 0, o[2]), replace) : anchor.offset(o[0], o[1], o[2]);
            if (pos == null || !fits(ctx, pos, state, replace)) continue;
            int delay = Math.min(10, (Math.abs(o[0]) + Math.abs(o[1]) + Math.abs(o[2])));
            rise(ctx, pos, state, replace, due, delay);
            laid++;
        }
        if (laid > 0) {
            RelicSounds.play(level, origin.x, origin.y, origin.z, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.9f, 0.8f);
            RelicSounds.play(level, origin.x, origin.y, origin.z, SoundEvents.ROOTED_DIRT_PLACE, SoundSource.PLAYERS, 0.5f, 0.6f);
        }
        return laid;
    }

    @Nullable
    private static BlockState real(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        Block b = rl == null || !ForgeRegistries.BLOCKS.containsKey(rl) ? null : ForgeRegistries.BLOCKS.getValue(rl);
        if (b == null || b.defaultBlockState().isAir() || b instanceof EntityBlock || b instanceof FallingBlock || spreads(b)) {
            if (WARNED.add(id)) RelicForge.LOGGER.warn("set_block can't lend {} (unknown, air, a block with storage, one that falls, or one that spreads)", id);
            return null;
        }
        BlockState s = b.defaultBlockState();
        if (s.hasProperty(LeavesBlock.PERSISTENT)) s = s.setValue(LeavesBlock.PERSISTENT, true); // no decay, no saplings
        return s;
    }

    /**
     * rf279: a lent block's properties from its "state" ({"damp": 2}): each one the block has is set, a name or value it
     * doesn't know is warned about once and left as it was.
     */
    @Nullable
    private static BlockState withState(@Nullable BlockState s, String id, @Nullable Object props) {
        if (s == null || !(props instanceof java.util.Map<?, ?> m)) return s;
        for (java.util.Map.Entry<?, ?> en : m.entrySet()) {
            String name = String.valueOf(en.getKey());
            Object raw = en.getValue();
            String value = raw instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue()) ? String.valueOf(n.longValue()) : String.valueOf(raw);
            net.minecraft.world.level.block.state.properties.Property<?> prop = s.getBlock().getStateDefinition().getProperty(name);
            BlockState next = prop == null ? null : with(s, prop, value);
            if (next == null) {
                if (WARNED.add(id + "[" + name + "=" + value + "]")) RelicForge.LOGGER.warn("set_block: {} has no state {}={}", id, name, value);
            } else {
                s = next;
            }
        }
        return s;
    }

    @Nullable
    private static <T extends Comparable<T>> BlockState with(BlockState s, net.minecraft.world.level.block.state.properties.Property<T> prop, String value) {
        return prop.getValue(value).map(v -> s.setValue(prop, v)).orElse(null);
    }

    /**
     * rf245: blocks that leave the world changed after they're taken back: liquids and fire spread, ice melts into
     * water, grass and vines creep, sponges drink water that never returns, TNT goes off. None can be lent.
     */
    private static boolean spreads(Block b) {
        return b instanceof net.minecraft.world.level.block.LiquidBlock || b instanceof net.minecraft.world.level.block.BaseFireBlock
                || b instanceof net.minecraft.world.level.block.IceBlock || b instanceof net.minecraft.world.level.block.SpreadingSnowyDirtBlock
                || b instanceof net.minecraft.world.level.block.VineBlock || b instanceof net.minecraft.world.level.block.SpongeBlock
                || b instanceof net.minecraft.world.level.block.TntBlock
                || !b.defaultBlockState().getFluidState().isEmpty();
    }

    /** The block a shape is built from: for blocks into air, the open spot on the ground at (or just above) the landing. */
    private static BlockPos anchor(ServerLevel level, BlockPos at, List<String> replace, String shape) {
        if (BlockShapes.follows(shape)) return at;
        if (replace.equals(List.of("air"))) {
            BlockPos ground = TerrainSpikes.groundAt(level, at);
            if (ground != null) return ground;
            if (!level.getBlockState(at).canBeReplaced() && level.getBlockState(at.above()).canBeReplaced()) return at.above();
        }
        return at;
    }

    /**
     * A floor's column: into air, the spot just under where the power landed (a platform over a gap, a
     * path over the ground); over anything else, the topmost block it may replace near that height.
     */
    @Nullable
    private static BlockPos surface(ServerLevel level, BlockPos column, List<String> replace) {
        if (replace.equals(List.of("air"))) return column.below();
        for (int dy = 2; dy >= -3; dy--) {
            BlockPos pos = column.offset(0, dy, 0);
            if (replaceable(level, pos, replace) && !replaceable(level, pos.above(), replace)) return pos;
        }
        return null;
    }

    private static boolean fits(CastContext ctx, BlockPos pos, BlockState state, List<String> replace) {
        ServerLevel level = ctx.level();
        if (!level.isLoaded(pos) || !level.isInWorldBounds(pos)) return false;
        if (!replaceable(level, pos, replace)) return false;
        if (!state.canSurvive(level, pos)) return false;
        // Never into a creature (a solid block would trap it).
        if (!state.getCollisionShape(level, pos).isEmpty()
                && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isAlive).isEmpty()) return false;
        BlockState here = level.getBlockState(pos);
        if (level.getBlockEntity(pos) != null) return false;
        ServerPlayer p = ctx.player();
        if (p == null) return true;
        if (!p.mayBuild() || !level.mayInteract(p, pos)) return false;
        // rf245: every placement asks the world's protections, as a block placed by hand would (claims, spawn protection).
        if (MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent(
                net.minecraftforge.common.util.BlockSnapshot.create(level.dimension(), level, pos), level.getBlockState(pos.below()), p))) return false;
        // Changing real ground (not just open air or loose plants) asks the world's protections first.
        boolean ground = !here.canBeReplaced() || !here.getFluidState().isEmpty();
        // A spot already lent was cleared when it was lent, and probing it would give it back early.
        if (!ground || LentBlocks.get(level).lent(pos)) return true;
        float hardness = here.getDestroySpeed(level, pos);
        if (!here.getFluidState().isEmpty() && here.getFluidState().isSource()) return true; // water and lava have no break event
        // rf282: the Backrooms are built unbreakable (strength -1), so a player's belt or wet floor could never go down
        // there. Every set_block is lent and gives the floor back when it's done, so in a Backrooms level the top of the
        // floor (open over it) may be borrowed; walls, ceilings and the ground under the floor stay refused.
        boolean borrowed = hardness < 0 && backroomsFloor(level, pos);
        return (borrowed || hardness >= 0 && hardness < 50) && !MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.level.BlockEvent.BreakEvent(level, pos, here, p));
    }

    /** rf282: an unbreakable block a lent set_block may borrow: the walkable top of a Backrooms floor (air or water over it). */
    private static boolean backroomsFloor(ServerLevel level, BlockPos pos) {
        if (!com.jams.relicforge.backrooms.BackroomsLevels.is(level)) return false;
        BlockState above = level.getBlockState(pos.above());
        return above.canBeReplaced() && level.getBlockState(pos).isCollisionShapeFullBlock(level, pos);
    }

    /** Whether {@code pos} holds what the set_block may replace. */
    static boolean replaceable(ServerLevel level, BlockPos pos, List<String> replace) {
        BlockState here = level.getBlockState(pos);
        FluidState fluid = here.getFluidState();
        for (String w : replace) {
            boolean hit = switch (w) {
                case "air" -> here.canBeReplaced() && fluid.isEmpty();
                case "water" -> fluid.isSource() && fluid.is(FluidTags.WATER) && here.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
                case "lava" -> fluid.isSource() && fluid.is(FluidTags.LAVA);
                case "fluid" -> fluid.isSource() && here.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
                // rf282: the top of solid ground with plain air over it (nothing with storage); not under a plant,
                // torch or carpet, which replacing the block under would pop off.
                case "ground" -> here.isCollisionShapeFullBlock(level, pos) && level.getBlockEntity(pos) == null
                        && level.getBlockState(pos.above()).isAir();
                default -> {
                    if (w.startsWith("#")) {
                        ResourceLocation tag = ResourceLocation.tryParse(w.substring(1));
                        yield tag != null && here.is(TagKey.create(Registries.BLOCK, tag));
                    }
                    ResourceLocation id = ForgeRegistries.BLOCKS.getKey(here.getBlock());
                    yield id != null && id.toString().equals(w);
                }
            };
            if (hit) return true;
        }
        return false;
    }

    /** Rises out of the ground (clients draw it) and goes in when it arrives, if the spot is still free. */
    private static void rise(CastContext ctx, BlockPos pos, BlockState state, List<String> replace, long due, int delay) {
        ServerLevel level = ctx.level();
        Visuals.send(level, VfxPacket.Kind.CONJURE_RISE, ctx.genome(), Vec3.atLowerCornerOf(pos), Vec3.ZERO, delay, Block.getId(state));
        RelicScheduler.later(ConjureMotion.placeDelay(delay), () -> {
            if (!level.isLoaded(pos) || level.getGameTime() >= due || !replaceable(level, pos, replace)) return;
            if (!state.getCollisionShape(level, pos).isEmpty()
                    && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isAlive).isEmpty()) return;
            LentBlocks.get(level).lend(level, pos, state, due);
        });
    }
}

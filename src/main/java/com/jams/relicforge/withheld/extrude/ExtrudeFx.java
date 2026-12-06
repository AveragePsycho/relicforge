package com.jams.relicforge.withheld.extrude;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.withheld.ExtrudeRules;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.withheld.Vaults;
import com.jams.relicforge.withheld.Withheld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Extrude suite in the world (Withheld Index S8): walls that punch (extrude, the drawer), wall_flat, cornered,
 * paper_cuts, close_quarters and unfiled. A punched-out block is the wall's own, set in the air next to it for a moment
 * and taken back, and only where nothing stands and the caster may build.
 */
public final class ExtrudeFx {
    private ExtrudeFx() {}

    private static final Direction[] FLAT = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    static boolean solid(ServerLevel level, BlockPos q) {
        BlockState s = level.getBlockState(q);
        return !s.isAir() && s.isCollisionShapeFullBlock(level, q) && !s.hasBlockEntity();
    }

    /** A block of wall {@code wall} punched out into {@code into} for {@link ExtrudeRules#OUT} ticks. */
    static boolean punchOut(@Nullable CastContext ctx, ServerLevel level, BlockPos wall, BlockPos into) {
        BlockState s = level.getBlockState(wall);
        if (!level.getBlockState(into).isAir() || !level.getEntitiesOfClass(LivingEntity.class, new AABB(into)).isEmpty()) return false;
        if (ctx != null && !Casters.mayEdit(ctx, into, s)) return false;
        if (Vaults.inside(level, into) != null && ctx != null) return false;
        level.setBlock(into, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), into.getX() + 0.5, into.getY() + 0.5, into.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0.05);
        RelicScheduler.later(ExtrudeRules.OUT, () -> {
            if (level.getBlockState(into) == s) level.setBlock(into, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        });
        return true;
    }

    /** extrude: solid blocks within reach of it, with air between them and it, punch out at it; more walls, more hurt. */
    public static void extrude(CastContext ctx, LivingEntity t) {
        if (!(t.level() instanceof ServerLevel level)) return;
        BlockPos c = t.blockPosition();
        int walls = 0;
        Vec3 push = Vec3.ZERO;
        for (Direction d : Direction.values()) {
            if (walls >= ExtrudeRules.PUNCHES || d == Direction.DOWN) continue;
            for (int r = 1; r <= ExtrudeRules.REACH; r++) {
                BlockPos wall = d == Direction.UP ? c.above(r + 1) : c.relative(d, r);
                if (!solid(level, wall)) continue;
                BlockPos into = wall.relative(d.getOpposite());
                // A wall right against it hits without room to come out; one farther punches out a block.
                boolean against = r == 1;
                if (against) {
                    BlockState s = level.getBlockState(wall);
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), t.getX(), t.getY() + 1, t.getZ(), 8, 0.3, 0.4, 0.3, 0.05);
                }
                if (against || punchOut(ctx, level, wall, into)) {
                    walls++;
                    push = push.add(Vec3.atLowerCornerOf(d.getOpposite().getNormal()));
                }
                break;
            }
        }
        if (walls == 0) return;
        RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1.2f, 0.7f);
        RelicScheduler.later(ExtrudeRules.OUT, () -> RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 1f, 0.8f));
        if (push.lengthSqr() > 0 && !EffectPrimitives.boss(t)) {
            Vec3 v = push.normalize().scale(0.5);
            t.push(v.x, Math.max(0, v.y) * 0.5, v.z);
            t.hurtMarked = true;
        }
        EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", ExtrudeRules.punch(walls)), t, t.position());
    }

    /** The nearest wall face within {@code reach} across (a solid block level with its feet), as the side it's on. */
    @Nullable
    static Direction nearestWall(ServerLevel level, BlockPos c, int reach) {
        for (int r = 1; r <= reach; r++)
            for (Direction d : FLAT) if (solid(level, c.relative(d, r)) || solid(level, c.relative(d, r).above())) return d;
        return null;
    }

    /** drawer: a drawer slides out of the nearest wall and shuts on it: pinned and crushed. */
    public static void drawer(CastContext ctx, LivingEntity t) {
        if (!(t.level() instanceof ServerLevel level)) return;
        BlockPos c = t.blockPosition();
        Direction d = nearestWall(level, c, 3);
        if (d == null) return;
        // The drawer front: a slab of the wall's own block from the other side, shut up against it.
        BlockPos back = c.relative(d.getOpposite());
        for (int h = 0; h <= 1; h++) punchOut(ctx, level, back.relative(d.getOpposite()).above(h), back.above(h));
        if (!EffectPrimitives.boss(t)) {
            BlockPos wallSide = c;
            for (int r = 1; r <= 3 && !solid(level, wallSide.relative(d)); r++) wallSide = wallSide.relative(d);
            Vec3 flush = Vec3.atBottomCenterOf(wallSide);
            if (level.getBlockState(wallSide).getCollisionShape(level, wallSide).isEmpty()) t.teleportTo(flush.x, t.getY(), flush.z);
            t.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), 30, 0, false, true), ctx.caster());
        }
        RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.PLAYERS, 1.5f, 0.4f);
        RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5f, 1.2f);
        EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", 0.4), t, t.position());
    }

    /** wall_flat: pressed flat against the nearest wall for {@code ticks}, helpless. */
    public static void wallFlat(CastContext ctx, LivingEntity t, int ticks) {
        if (!(t.level() instanceof ServerLevel level) || EffectPrimitives.boss(t)) return;
        BlockPos c = t.blockPosition();
        Direction d = nearestWall(level, c, 4);
        if (d == null) return;
        BlockPos at = c;
        for (int r = 1; r <= 4 && !solid(level, at.relative(d)); r++) at = at.relative(d);
        Vec3 flush = Vec3.atBottomCenterOf(at).add(Vec3.atLowerCornerOf(d.getNormal()).scale(0.5 - t.getBbWidth() / 2));
        t.teleportTo(flush.x, t.getY(), flush.z);
        t.setDeltaMovement(0, 0, 0);
        t.hurtMarked = true;
        t.addEffect(new MobEffectInstance(ModEffects.ROOTED.get(), ticks, 0, false, true), ctx.caster());
        t.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 1, false, true));
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.DRAWER_WOOD, new Vec3(t.getX(), t.getY() + 1, t.getZ()), 0.3f, 5); // was WHITE_ASH
        RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.PAINTING_PLACE, SoundSource.PLAYERS, 1.2f, 0.6f);
    }

    /** cornered: shoved into the nearest corner within {@code radius} (a spot with walls on two sides at right angles). */
    public static void corner(CastContext ctx, LivingEntity t, double radius) {
        if (!(t.level() instanceof ServerLevel level) || EffectPrimitives.boss(t)) return;
        BlockPos c = t.blockPosition();
        int r = (int) Math.round(radius);
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos q = c.offset(dx, dy, dz);
                    if (!standable(level, q)) continue;
                    boolean ns = solid(level, q.north()) || solid(level, q.south()), ew = solid(level, q.east()) || solid(level, q.west());
                    if (!ns || !ew) continue;
                    double dd = q.distSqr(c);
                    if (dd < bestD) { bestD = dd; best = q; }
                }
        if (best == null) return;
        Vec3 to = Vec3.atBottomCenterOf(best);
        Vec3 v = to.subtract(t.position());
        t.teleportTo(to.x, to.y, to.z);
        t.setDeltaMovement(0, 0, 0);
        t.hurtMarked = true;
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.DRAWER_WOOD, new Vec3(to.x, to.y + 0.5, to.z), 0.3f, 3); // was CLOUD
        RelicSounds.play(level, to.x, to.y, to.z, SoundEvents.SHULKER_BOX_CLOSE, SoundSource.PLAYERS, 1.2f, 0.6f + (float) Math.min(0.4, v.length() * 0.05));
    }

    static boolean standable(ServerLevel level, BlockPos p) {
        return level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty();
    }

    /** paper_cuts: a share more for every book, shelf, lectern or cabinet within 4 of it (eight at most). */
    public static void paperCuts(CastContext ctx, LivingEntity t, double share) {
        if (!(t.level() instanceof ServerLevel level)) return;
        int n = 0;
        BlockPos c = t.blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-4, -2, -4), c.offset(4, 3, 4))) {
            BlockState s = level.getBlockState(q);
            if (s.is(Blocks.BOOKSHELF) || s.is(Blocks.CHISELED_BOOKSHELF) || s.is(Blocks.LECTERN) || s.is(BlockTags.WOOL_CARPETS)
                    || s.is(com.jams.relicforge.registry.ModBlocks.RECORDS_CABINET.get()) || s.is(com.jams.relicforge.registry.ModBlocks.INDEX_CABINET.get()))
                if (++n >= 8) break;
        }
        double sh = ExtrudeRules.paper(share, n);
        if (sh <= 0) return;
        EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", sh), t, t.position());
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.DRAWER_WOOD, new Vec3(t.getX(), t.getY() + 1, t.getZ()), 0.6f, Math.max(1, Math.min(15, (6 + n * 2) / 3))); // was WHITE_ASH
    }

    /** close_quarters: a share more by how walled in the caster is (solid blocks within 3). */
    public static void closeQuarters(CastContext ctx, LivingEntity t, double share) {
        if (!(ctx.caster().level() instanceof ServerLevel level)) return;
        BlockPos c = ctx.caster().blockPosition();
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-3, -3, -3), c.offset(3, 3, 3))) if (solid(level, q)) n++;
        double sh = ExtrudeRules.closeQuarters(share, n);
        if (sh > 0.01) EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", sh), t, t.position());
    }

    /** unfiled: one power a day from a suite this world has filed (the same for everyone that day). */
    private static final java.util.Map<Suite, EffectSpec> BORROWED = new java.util.EnumMap<>(Suite.class);

    static {
        BORROWED.put(Suite.RIGGING, EffectSpec.of("hoist", "height", 3, "seconds", 1));
        BORROWED.put(Suite.CONFISCATION, EffectSpec.of("out_of_service", "seconds", 2));
        BORROWED.put(Suite.PIPEWORK, EffectSpec.of("backflow", "seconds", 3));
        BORROWED.put(Suite.CRADLE, EffectSpec.of("thrum", "seconds", 1, "radius", 1.5));
        BORROWED.put(Suite.BALLAST, EffectSpec.of("heavy", "seconds", 3));
        BORROWED.put(Suite.ABLATIVE, EffectSpec.of("strip", "seconds", 6));
        BORROWED.put(Suite.REFILING, EffectSpec.of("transpose", "radius", 12));
    }

    public static void unfiled(CastContext ctx, LivingEntity t) {
        if (!(t.level() instanceof ServerLevel level)) return;
        List<Suite> filed = new ArrayList<>();
        for (Suite s : Withheld.filedSet(level.getServer())) if (BORROWED.containsKey(s)) filed.add(s);
        if (filed.isEmpty()) return;
        filed.sort(java.util.Comparator.naturalOrder());
        long day = level.getServer().overworld().getDayTime() / 24000L;
        EffectSpec e = BORROWED.get(filed.get((int) Math.floorMod(day, (long) filed.size())));
        EffectPrimitives.apply(ctx, e, t, t.position());
    }

    /** For leakers: whether a block is wall a punch can come from. */
    public static boolean isSolid(ServerLevel level, BlockPos q) {
        return solid(level, q);
    }

    /** For leakers: a block of wall juts out (a world power, not a cast: only into air, and only for a moment). */
    public static boolean jut(ServerLevel level, BlockPos wall, BlockPos into) {
        return punchOut(null, level, wall, into);
    }
}

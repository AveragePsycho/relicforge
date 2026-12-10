package com.jams.relicforge.withheld.cradle;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.withheld.KnotPath;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.interstice.IntersticeRegistry;
import com.jams.relicforge.interstice.RoomKind;
import com.jams.relicforge.interstice.StrandBlock;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.withheld.VaultDoorBlock;
import com.jams.relicforge.withheld.Vaults;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * V4, the Unwoven Knot (Withheld Index): under an outer End island where the way Fact points (a lone island of its own
 * if there's none), a trefoil tied in a Strand as thick as the web's own hangs on its standing part, three quarters
 * tied; the last lobe has come loose and its end runs out over the void, sagging, to a loom frame and nothing
 * ({@link KnotPath}; 2026-12-10 rework, it was a nest of end-stone brick on a strand a block thick). The riveted door is
 * in the binding collar round the standing part, a purpur ledge before it; past it is the Cat's Cradle wing.
 *
 * <p>Tells: no traffic pulse ever runs on it, but for one in-game hour a day it thrums by itself (the hour is the
 * world's). The Weaver is a Facsimile that strings strands mid-fight and runs along them, plucks what's near, and ties
 * whoever it catches on a short leash.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class UnwovenKnot implements Vaults.Builder {
    /** The first build's chamber: half-size and height; it hung {@link #HANG} under the island's underside. */
    static final int ROOM = 4, TALL = 6, HANG = 3;
    /** The first build's strand run out from the ledge, and how far it sagged. */
    static final int RUN = 22, SAG = 5;
    /** The ledge before the door. */
    static final int LEDGE = 5;
    /** Which build this is: 0 the brick nest, 1 the Strand knot. */
    static final int SHAPE = 1;
    /** How far the standing part runs up into the island. */
    static final int ROOTED = 4;

    @Override
    public int shape() {
        return SHAPE;
    }

    /** The knot's middle, from its door. */
    static BlockPos middle(BlockPos door) {
        int[] d = KnotPath.door();
        return door.offset(-d[0], -d[1], -d[2]);
    }

    @Override
    public com.jams.relicforge.core.withheld.Reserves.Box box(BlockPos door) {
        BlockPos m = middle(door);
        int r = (int) (3 * KnotPath.SCALE) + 4;
        return new com.jams.relicforge.core.withheld.Reserves.Box(m.getX() - r, m.getY() - (int) KnotPath.RISE - 3, m.getZ() - r, m.getX() + r,
                m.getY() + KnotPath.HANG + ROOTED, m.getZ() + r);
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        int x = at.getX(), z = at.getZ() - KnotPath.COLLAR_Z;     // the standing part comes down where the way Fact points
        int bottom = underside(level, at.getX(), at.getZ());
        if (bottom < 0) bottom = island(level, at.getX(), at.getZ());
        int y = bottom - KnotPath.HANG;
        if (y - KnotPath.RISE - 6 <= level.getMinBuildHeight()) return null;
        BlockPos mid = new BlockPos(x, y, z);
        // The tied part and the loose end, a Strand three wide, bound every so often.
        java.util.List<double[]> line = new java.util.ArrayList<>(KnotPath.tied());
        line.addAll(KnotPath.loose());
        java.util.Set<BlockPos> done = new java.util.HashSet<>();
        for (int i = 0; i < line.size(); i++) {
            double[] p = line.get(i), q = line.get(Math.min(line.size() - 1, i + 1));
            boolean alongX = Math.abs(q[0] - p[0]) >= Math.abs(q[2] - p[2]) || i == line.size() - 1;
            Direction.Axis axis = alongX ? Direction.Axis.X : Direction.Axis.Z;
            boolean binding = (i / 40) % 7 == 3;
            for (int a = 0; a < KnotPath.WIDTH; a++)
                for (int b = 0; b < KnotPath.WIDTH; b++) {
                    int o = a - KnotPath.WIDTH / 2;
                    BlockPos c = mid.offset((int) Math.round(p[0]) + (alongX ? 0 : o), (int) Math.round(p[1]) + b - KnotPath.WIDTH / 2,
                            (int) Math.round(p[2]) + (alongX ? o : 0));
                    if (!done.add(c)) continue;
                    put(level, c, strand(axis, binding, i / 6));
                }
        }
        // The standing part, up from where the knot starts through the collar into the island.
        double[] first = KnotPath.tied().get(0);
        BlockPos top = mid.offset((int) Math.round(first[0]), 0, (int) Math.round(first[2]));
        BlockState up = IntersticeRegistry.STRAND_BUNDLE.get().defaultBlockState().setValue(RoomKind.PROPERTY, RoomKind.PARKADE)
                .setValue(StrandBlock.AXIS, Direction.Axis.X);
        for (int dy = 1; dy <= KnotPath.HANG + ROOTED; dy++)
            for (int a = -1; a <= 1; a++)
                for (int b = -1; b <= 1; b++) {
                    BlockPos c = top.offset(a, dy, b);
                    if (dy > KnotPath.HANG) set(level, c, up);
                    else put(level, c, up);
                }
        // The binding collar round the standing part over the knot, the door in its east face and a ledge before it.
        BlockPos collar = mid.offset(0, KnotPath.COLLAR_UP, KnotPath.COLLAR_Z);
        int cr = KnotPath.COLLAR;
        for (int dx = -cr; dx <= cr; dx++)
            for (int dz = -cr; dz <= cr; dz++)
                for (int dy = -cr; dy <= cr; dy++) {
                    BlockPos c = collar.offset(dx, dy, dz);
                    boolean shell = Math.max(Math.abs(dx), Math.abs(dz)) == cr || Math.abs(dy) == cr;
                    boolean core = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                    if (shell) set(level, c, strand(Direction.Axis.X, true, 0));
                    else if (!core) set(level, c, AIR);
                }
        int[] d = KnotPath.door();
        BlockPos door = mid.offset(d[0], d[1], d[2]);
        VaultDoorBlock.place(level, door, Direction.EAST, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        for (int k = 1; k <= LEDGE; k++)
            for (int b = -1; b <= 1; b++) {
                set(level, door.offset(k, -1, b), Blocks.PURPUR_BLOCK.defaultBlockState());
                for (int dy = 0; dy <= 2; dy++) put(level, door.offset(k, dy, b), AIR);
            }
        // The loom frame at the loose end: two purpur pillars and a beam across its way, and nowhere to go.
        java.util.List<double[]> loose = KnotPath.loose();
        double[] end = loose.get(loose.size() - 1), out = KnotPath.outward();
        BlockPos e = mid.offset((int) Math.round(end[0] + out[0] * 2), (int) Math.round(end[1]), (int) Math.round(end[2] + out[1] * 2));
        boolean acrossZ = Math.abs(out[0]) >= Math.abs(out[1]);
        Direction.Axis beam = acrossZ ? Direction.Axis.Z : Direction.Axis.X;
        BlockState pillar = Blocks.PURPUR_PILLAR.defaultBlockState();
        for (int w = -4; w <= 4; w++) {
            BlockPos lo = acrossZ ? e.offset(0, -3, w) : e.offset(w, -3, 0);
            set(level, lo, pillar.setValue(RotatedPillarBlock.AXIS, beam));
            set(level, lo.above(8), pillar.setValue(RotatedPillarBlock.AXIS, beam));
            if (Math.abs(w) == 4) for (int dy = 1; dy < 8; dy++) set(level, lo.above(dy), pillar);
        }
        return door;
    }

    private static BlockState strand(Direction.Axis axis, boolean binding, int twist) {
        if (binding) return IntersticeRegistry.STRAND_BINDING.get().defaultBlockState().setValue(RoomKind.PROPERTY, RoomKind.PARKADE)
                .setValue(StrandBlock.AXIS, axis);
        return IntersticeRegistry.STRAND_BUNDLE.get().defaultBlockState().setValue(RoomKind.PROPERTY, RoomKind.PARKADE)
                .setValue(StrandBlock.AXIS, axis).setValue(StrandBlock.Bundle.TWIST, Math.floorMod(twist, 4));
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** Sets a block only into air or the void (never through an island). */
    private static void put(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p)) return;
        BlockState was = level.getBlockState(p);
        if (was.isAir() || was.canBeReplaced() && was.getFluidState().isEmpty()) level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    /** Takes down the first build round its old door: the brick nest, its ledge, its thin strand and loom frame. */
    @Override
    public void takeDown(ServerLevel level, BlockPos door, int shape) {
        if (shape != 0) return;
        int x = door.getX() - ROOM - 1, z = door.getZ(), floor = door.getY(), top = floor + TALL, bottom = top + HANG;
        for (int y = floor - 4; y < bottom + 1; y++) {
            double f = (y - (floor - 4)) / (double) (bottom + 1 - (floor - 4));
            double r = 2 + (ROOM + 3) * Math.sin(Math.PI * Math.min(1, f * 1.15)) + (y >= bottom - 1 ? 3 : 0);
            int ri = (int) Math.ceil(r);
            for (int dx = -ri; dx <= ri; dx++)
                for (int dz = -ri; dz <= ri; dz++) {
                    if (dx * dx + dz * dz > r * r) continue;
                    BlockPos q = new BlockPos(x + dx, y, z + dz);
                    BlockState st = level.getBlockState(q);
                    if (st.is(Blocks.END_STONE_BRICKS) || st.is(Blocks.PURPUR_BLOCK) || st.is(Blocks.END_ROD) || st.is(ModBlocks.INDEX_CABINET.get())
                            || st.is(IntersticeRegistry.STRAND_BUNDLE.get()) || st.is(ModBlocks.VAULT_DOOR.get()))
                        level.setBlock(q, AIR, Block.UPDATE_CLIENTS);
                }
        }
        for (int dx = 0; dx <= LEDGE; dx++)
            for (int dz = -1; dz <= 1; dz++) clear(level, new BlockPos(x + ROOM + 1 + dx, floor - 1, z + dz), Blocks.PURPUR_BLOCK);
        int sx = x + ROOM + 1 + LEDGE + 1, ex = sx + RUN;
        for (int i = 0; i <= RUN; i++) {
            double t = i / (double) RUN;
            BlockPos q = new BlockPos(sx + i, floor - 1 - (int) Math.round(SAG * 4 * t * (1 - t)), z);
            clear(level, q, IntersticeRegistry.STRAND_BUNDLE.get());
            clear(level, q, IntersticeRegistry.STRAND_BINDING.get());
        }
        for (int dy = -2; dy <= 5; dy++)
            for (int dz = -3; dz <= 3; dz++) {
                BlockPos q = new BlockPos(ex + 1, floor - 1 + dy, z + dz);
                clear(level, q, Blocks.PURPUR_PILLAR);
                clear(level, q, IntersticeRegistry.STRAND_BUNDLE.get());
            }
    }

    private static void clear(ServerLevel level, BlockPos p, Block b) {
        if (level.getBlockState(p).is(b)) level.setBlock(p, AIR, Block.UPDATE_CLIENTS);
    }

    /** The underside of an island over x, z (within a few blocks round it), or -1 if there's only void. */
    static int underside(ServerLevel level, int x, int z) {
        for (int y = 120; y > level.getMinBuildHeight() + 20; y--) {
            BlockPos q = new BlockPos(x, y, z);
            if (level.getBlockState(q).isAir()) continue;
            int b = y;
            while (b > level.getMinBuildHeight() + 20 && !level.getBlockState(new BlockPos(x, b - 1, z)).isAir()) b--;
            return b;
        }
        return -1;
    }

    /** A lone island of end stone at x, z (none was there); returns its underside. */
    static int island(ServerLevel level, int x, int z) {
        int top = 62;
        for (int dy = 0; dy < 7; dy++) {
            double r = 9 - dy * 1.2;
            int ri = (int) Math.ceil(r);
            for (int dx = -ri; dx <= ri; dx++)
                for (int dz = -ri; dz <= ri; dz++)
                    if (dx * dx + dz * dz <= r * r) set(level, new BlockPos(x + dx, top - dy, z + dz), Blocks.END_STONE.defaultBlockState());
        }
        return top - 6;
    }

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p) || level.getBlockState(p).getDestroySpeed(level, p) < 0) return;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    // --- the guardian ------------------------------------------------------------------------------------

    /** The Weaver's tags, beside Vaults.GUARDIAN. */
    static final String WEAVER = "relicforge_weaver", WEAVER_HOME = "relicforge_weaver_home";

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        BlockPos at = door.offset(1, 0, 0);   // on the ledge (its wing's arena has it now)
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 90, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.setPersistenceRequired();
        var hp = f.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.addPermanentModifier(new AttributeModifier(UUID.fromString("7c1f2a3e-0b44-4d1e-9a51-3f0d6a7e1b04"), "Weaver",
                Math.max(0, 170 - hp.getBaseValue()), AttributeModifier.Operation.ADDITION));
        f.setHealth(f.getMaxHealth());
        f.getPersistentData().putBoolean(WEAVER, true);
        f.getPersistentData().putLong(WEAVER_HOME, at.asLong());
        level.addFreshEntity(f);
        CradleFx.strand(level, f.getBoundingBox().getCenter(), Vec3.atCenterOf(at.above(TALL - 1)), 0);
        return f;
    }

    /**
     * The Weaver's own moves, on top of its Facsimile fighting: it strings a strand to whoever's far and runs along it,
     * plucks everything near it (a stun), and ties whoever's close on a short leash to where they stand. It never falls
     * far: off its knot, it's pulled back home along a strand.
     */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || !(e instanceof Facsimile f) || !f.getPersistentData().getBoolean(WEAVER)) return;
        BlockPos home = BlockPos.of(f.getPersistentData().getLong(WEAVER_HOME));
        if (f.getY() < home.getY() - 8 || f.distanceToSqr(Vec3.atCenterOf(home)) > 40 * 40) {
            CradleFx.strand(level, f.getBoundingBox().getCenter(), Vec3.atCenterOf(home), 0);
            f.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
            f.fallDistance = 0;
        }
        int t = f.tickCount;
        if (t % 20 != 0) return;
        ServerPlayer target = null;
        double best = 24 * 24;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            double d = p.distanceToSqr(f);
            if (d < best) {
                best = d;
                target = p;
            }
        }
        if (target == null) return;
        int beat = (t / 20) % 6;
        if (beat == 1 && best > 25) {
            // It strings a strand to them and runs along it.
            Vec3 to = target.position();
            CradleFx.strand(level, f.getBoundingBox().getCenter(), target.getBoundingBox().getCenter(), 0.2);
            Vec3 d = to.subtract(f.position());
            f.setDeltaMovement(d.x * 0.18, Math.max(0.25, d.y * 0.18), d.z * 0.18);
            f.hurtMarked = true;
            RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.HOSTILE, 1f, 1.4f);
        } else if (beat == 3) {
            RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), IntersticeRegistry.THRUM.get(), SoundSource.HOSTILE, 1.4f, 0.8f);
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, f.getBoundingBox().inflate(5), p -> !p.isCreative() && !p.isSpectator())) {
                p.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), 16, 0, false, true), f);
                CradleFx.strand(level, f.getBoundingBox().getCenter(), p.getBoundingBox().getCenter(), 0);
            }
        } else if (beat == 5 && best < 49) {
            CradleFx.tie(target, target.position(), 3, 80, false);
            RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.HOSTILE, 1f, 0.7f);
        }
    }

    /** It lands its runs. */
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity().getPersistentData().getBoolean(WEAVER)) event.setCanceled(true);
    }

    // --- the tells ---------------------------------------------------------------------------------------

    /** The world's hour for the strand's thrum (0-23). */
    static int hour(ServerLevel level) {
        return (int) Math.floorMod(Seeds.combine(level.getSeed(), Seeds.ofString("knot_hour")), 24L);
    }

    /** For one in-game hour a day the strand thrums by itself: a ripple runs out along it and back, and it hums. */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        long day = level.getDayTime() % 24000L;
        if (day / 1000 != hour(level)) return;
        long beat = level.getGameTime() / 20;
        if (beat % 3 != 0) return;
        BlockPos m = middle(door);
        java.util.List<double[]> loose = KnotPath.loose();
        int n = loose.size() - 1;
        int i = (int) (beat / 3 % 2 == 0 ? beat % (n + 1) : n - beat % (n + 1));
        // the loose end in a few runs, plucked where the beat is
        Vec3 last = null;
        for (int k = 0; k <= n; k += Math.max(1, n / 6)) {
            double[] p = loose.get(k);
            Vec3 v = new Vec3(m.getX() + p[0] + 0.5, m.getY() + p[1] + 1.6 + (Math.abs(k - i) < 6 ? 0.5 : 0), m.getZ() + p[2] + 0.5);
            if (last != null) SceneFx.play(level, SceneVerb.TRAIL, SceneLook.THREAD, last, v, 0.2f, 1);
            last = v;
        }
        if (beat % 6 == 0) {
            double[] p = loose.get(n / 2);
            RelicSounds.play(level, m.getX() + p[0], m.getY() + p[1], m.getZ() + p[2], IntersticeRegistry.THRUM.get(), SoundSource.AMBIENT, 3f, 0.6f);
            SceneFx.play(level, SceneVerb.SWIRL, SceneLook.THREAD, new Vec3(m.getX() + 0.5, m.getY(), m.getZ() + 0.5), 8f, 2);
        }
    }
}

package com.jams.relicforge.withheld.cradle;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.interstice.IntersticeRegistry;
import com.jams.relicforge.interstice.RoomKind;
import com.jams.relicforge.interstice.StrandBlock;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.withheld.IndexCabinetBlock;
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
 * if there's none), a knot of end-stone brick hangs like a wasp's nest. A slack grey Strand joins it to nothing: it runs
 * out over the void and ends in a loom frame of purpur. Walk the strand in to the Riveted Door on the knot's ledge;
 * inside, a round chamber strung with strands, and the Index Cabinet.
 *
 * <p>Tells: no traffic pulse ever runs on it, but for one in-game hour a day it thrums by itself (the hour is the
 * world's). The Weaver is a Facsimile that strings strands mid-fight and runs along them, plucks what's near, and ties
 * whoever it catches on a short leash.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class UnwovenKnot implements Vaults.Builder {
    /** The chamber's half-size and height; the knot hangs {@link #HANG} under the island's underside. */
    static final int ROOM = 4, TALL = 6, HANG = 3;
    /** The strand's run out from the ledge, and how far it sags. */
    static final int RUN = 22, SAG = 5;
    /** The ledge before the door, cut out through the knot's wall. */
    static final int LEDGE = 5;

    @Override
    public com.jams.relicforge.core.withheld.Reserves.Box box(BlockPos door) {
        int x = door.getX() - ROOM - 1, floor = door.getY(), z = door.getZ();
        return new com.jams.relicforge.core.withheld.Reserves.Box(x - 12, floor - 6, z - 12, x + ROOM + LEDGE + RUN + 4, floor + TALL + HANG + 1, z + 12);
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        int x = at.getX(), z = at.getZ();
        int bottom = underside(level, x, z);
        if (bottom < 0) bottom = island(level, x, z);
        int top = bottom - HANG;                 // the chamber's roof
        int floor = top - TALL;                  // its floor
        if (floor - 6 <= level.getMinBuildHeight()) return null;
        SeededRandom rng = new SeededRandom(Seeds.combine(level.getSeed(), Seeds.ofString("unwoven_knot")));
        // The knot: an onion of end-stone brick from the underside down past the floor, hollow where the chamber is.
        for (int y = floor - 4; y < bottom + 1; y++) {
            double f = (y - (floor - 4)) / (double) (bottom + 1 - (floor - 4));
            double r = 2 + (ROOM + 3) * Math.sin(Math.PI * Math.min(1, f * 1.15)) + (y >= bottom - 1 ? 3 : 0);
            int ri = (int) Math.ceil(r);
            for (int dx = -ri; dx <= ri; dx++)
                for (int dz = -ri; dz <= ri; dz++) {
                    if (dx * dx + dz * dz > r * r) continue;
                    BlockPos q = new BlockPos(x + dx, y, z + dz);
                    boolean hollow = Math.abs(dx) <= ROOM && Math.abs(dz) <= ROOM && y >= floor && y < top;
                    if (hollow) set(level, q, Blocks.AIR.defaultBlockState());
                    else if (level.getBlockState(q).isAir()) set(level, q, brick(rng));
                }
        }
        // The ledge outside the door, on the east, and the door.
        int lx = x + ROOM + 1;
        for (int dx = 0; dx <= LEDGE; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                set(level, new BlockPos(lx + dx, floor - 1, z + dz), Blocks.PURPUR_BLOCK.defaultBlockState());
                for (int dy = 0; dy <= 2; dy++)
                    if (dx > 0) set(level, new BlockPos(lx + dx, floor + dy, z + dz), Blocks.AIR.defaultBlockState());
            }
        BlockPos door = new BlockPos(lx, floor, z);
        VaultDoorBlock.place(level, door, Direction.EAST, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        // The slack strand east from the ledge out over nothing, sagging, to the loom frame.
        BlockState strand = IntersticeRegistry.STRAND_BUNDLE.get().defaultBlockState().setValue(RoomKind.PROPERTY, RoomKind.PARKADE)
                .setValue(StrandBlock.AXIS, Direction.Axis.X);
        int sx = lx + LEDGE + 1, ex = sx + RUN;
        for (int i = 0; i <= RUN; i++) {
            double t = i / (double) RUN;
            int y = floor - 1 - (int) Math.round(SAG * 4 * t * (1 - t));
            set(level, new BlockPos(sx + i, y, z), (i % 5 == 4 ? IntersticeRegistry.STRAND_BINDING.get().defaultBlockState()
                    .setValue(RoomKind.PROPERTY, RoomKind.PARKADE).setValue(StrandBlock.AXIS, Direction.Axis.X) : strand.setValue(StrandBlock.Bundle.TWIST, i % 4)));
        }
        // The loom frame: two purpur pillars and a beam, a few strands warped across it, and nowhere to go.
        BlockState pillar = Blocks.PURPUR_PILLAR.defaultBlockState();
        for (int dy = -1; dy <= 5; dy++)
            for (int dz : new int[]{-3, 3}) set(level, new BlockPos(ex + 1, floor - 1 + dy, z + dz), pillar);
        for (int dz = -3; dz <= 3; dz++) {
            set(level, new BlockPos(ex + 1, floor + 5, z + dz), pillar.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
            set(level, new BlockPos(ex + 1, floor - 2, z + dz), pillar.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        }
        BlockState warp = strand.setValue(StrandBlock.AXIS, Direction.Axis.Z);
        for (int dy : new int[]{1, 3})
            for (int dz = -2; dz <= 2; dz++) set(level, new BlockPos(ex + 1, floor - 1 + dy, z + dz), warp);
        // Inside: strands crossing under the roof, a ring of purpur round the floor, the cabinet on the west wall.
        for (int d = -ROOM; d <= ROOM; d++) {
            set(level, new BlockPos(x + d, top - 1, z - 1), strand);
            set(level, new BlockPos(x + 1, top - 2, z + d), warp);
        }
        for (int dx = -ROOM; dx <= ROOM; dx++)
            for (int dz = -ROOM; dz <= ROOM; dz++)
                if (Math.abs(dx) == ROOM || Math.abs(dz) == ROOM) set(level, new BlockPos(x + dx, floor - 1, z + dz), Blocks.PURPUR_BLOCK.defaultBlockState());
        set(level, new BlockPos(x - ROOM, floor, z), ModBlocks.INDEX_CABINET.get().defaultBlockState().setValue(IndexCabinetBlock.FACING, Direction.EAST));
        set(level, new BlockPos(x + 2, top - 1, z + 2), Blocks.END_ROD.defaultBlockState());
        set(level, new BlockPos(x - 2, top - 1, z - 3), Blocks.END_ROD.defaultBlockState());
        return door;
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

    private static BlockState brick(SeededRandom rng) {
        return rng.nextInt(7) == 0 ? Blocks.END_STONE.defaultBlockState() : Blocks.END_STONE_BRICKS.defaultBlockState();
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
        BlockPos at = door.offset(-ROOM - 1, 0, 0);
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
        int sx = door.getX() + LEDGE + 1;
        int i = (int) (beat / 3 % 2 == 0 ? (beat % (RUN + 1)) : RUN - beat % (RUN + 1));
        // the strand in four runs, plucked where the beat is (was a STRAND packet every two blocks)
        Vec3 last = null;
        for (int k = 0; k <= RUN; k += Math.max(1, RUN / 4)) {
            double tt = k / (double) RUN;
            double y = door.getY() - 1 - SAG * 4 * tt * (1 - tt) + 0.6;
            Vec3 p = new Vec3(sx + k + 0.5, y + (Math.abs(k - i) < 3 ? 0.4 : 0), door.getZ() + 0.5);
            if (last != null) SceneFx.play(level, SceneVerb.TRAIL, SceneLook.THREAD, last, p, 0.2f, 1);
            last = p;
        }
        if (beat % 6 == 0) {
            RelicSounds.play(level, sx + RUN / 2.0, door.getY() - 2, door.getZ() + 0.5, IntersticeRegistry.THRUM.get(), SoundSource.AMBIENT, 2.5f, 0.7f);
            SceneFx.play(level, SceneVerb.SWIRL, SceneLook.THREAD, new Vec3(sx + RUN / 2.0, door.getY() - 3, door.getZ() + 0.5), 4.5f, 2); // was REVERSE_PORTAL
        }
    }
}

package com.jams.relicforge.withheld.rigging;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.withheld.Counterweight;
import com.jams.relicforge.core.withheld.RiggingRules;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.block.PremisesWallBlock;
import com.jams.relicforge.dome.WallFace;
import com.jams.relicforge.plenum.PlenumRegistry;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.withheld.VaultDoorBlock;
import com.jams.relicforge.withheld.Vaults;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * V1, the Dome Footing (Withheld Index): where the way Fact points, a counterweight the size of a block of flats has
 * come down out of the sky on its lines and run into the ground at a lean (2026-12-10 rework, {@link Counterweight};
 * it was a fallen rib of the dome, too small for what it stood for). The ground round its foot heaved up in a rim,
 * churned and cracked; two of its lines still go up out of sight, a third has snapped and lies out across the land. The
 * service hatch at its foot, in the pit on its high side, holds the riveted door, which leads into the Fly Loft's wing.
 *
 * <p>Tells: in rain, more ropes hang out of the clouds over it and creak; for an hour of a clear morning its shadow
 * falls the wrong way. The Flyman is a Facsimile that swings on lines from the ceiling, drops sandbags on whoever stands
 * still and hoists whoever comes close.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DomeFooting implements Vaults.Builder {
    /** The first build's room behind the door (the rib's): half-width, depth past the door, and height. */
    static final int HALF = 5, DEPTH = 11, TALL = 9;
    /** The first build: how far below the ground the room's floor lay; the rib's radius, and the dirt over the well. */
    static final int DOWN = 12, RIB = 16, DIRT = 3;
    /** Which build this is: 0 the rib, 1 the counterweight. */
    static final int SHAPE = 1;
    /** Blocks out from the foot's centre the churned ground and its felled trees reach. */
    static final int CLEAR = (int) Counterweight.CHURN;

    @Override
    public int shape() {
        return SHAPE;
    }

    /** The arbor and its hatch are recorded; the ground round them grows and weathers as ground does. */
    @Override
    public com.jams.relicforge.core.withheld.Reserves.Box box(BlockPos door) {
        int[] b = Counterweight.bounds();
        int x = door.getX(), z = door.getZ() + Counterweight.HATCH, foot = door.getY() - Counterweight.SUNK + 2;
        return new com.jams.relicforge.core.withheld.Reserves.Box(x + b[0], foot + b[1] - 1, z - Counterweight.HATCH - 1,
                x + b[3], foot + b[4], z + b[5]);
    }

    /** The middle of the counterweight's foot, at the door's height, from the door. */
    static BlockPos centre(BlockPos door) {
        return door.offset(0, 0, Counterweight.HATCH);
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        int x = at.getX(), z = at.getZ();
        int[] hs = new int[9];
        int n = 0;
        for (int a = -8; a <= 8; a += 8)
            for (int b = -8; b <= 8; b += 8) hs[n++] = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x + a, z + b);
        java.util.Arrays.sort(hs);
        int gy = hs[4];
        if (gy - Counterweight.SUNK - 4 <= level.getMinBuildHeight()) return null;
        var placed = com.jams.relicforge.realm.PlacedBlocks.get(level);
        // The trees it came down through are gone.
        for (int dx = -CLEAR; dx <= CLEAR; dx++)
            for (int dz = -CLEAR; dz <= CLEAR + 6; dz++) {
                if (Math.hypot(dx, (dz - 3) / 1.25) > CLEAR) continue;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz);
                for (int y = top - 1; y > top - 40; y--) {
                    BlockPos p = new BlockPos(x + dx, y, z + dz);
                    BlockState st = level.getBlockState(p);
                    if (placed.placed(p)) break;
                    if (st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES) || st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty()) {
                        if (!st.isAir()) set(level, p, AIR);
                    } else break;
                }
            }
        // The ground heaved up in a rim round its foot, a shallow pit inside it, churned and cracked.
        int reach = (int) Counterweight.REACH;
        for (int dx = -reach; dx <= reach; dx++)
            for (int dz = -reach; dz <= reach + 6; dz++) {
                double d = Counterweight.heave(dx, dz);
                if (Double.isNaN(d)) continue;
                heave(level, placed, x + dx, z + dz, (int) Math.round(d), Counterweight.churn(dx, dz));
            }
        // The arbor, run into the ground at its lean.
        BlockPos foot = new BlockPos(x, gy - Counterweight.SUNK, z);
        int[] b = Counterweight.bounds();
        BlockState plate = PlenumRegistry.PLATE.get().defaultBlockState(), band = PlenumRegistry.BAND.get().defaultBlockState();
        PremisesWallBlock wall = ModBlocks.PREMISES_WALL.get();
        for (int dx = b[0]; dx <= b[3]; dx++)
            for (int dy = b[1]; dy <= b[4]; dy++)
                for (int dz = b[2]; dz <= b[5]; dz++) {
                    double[] q = Counterweight.local(dx, dy + 0.5, dz);
                    Counterweight.Part part = Counterweight.part(q[0], q[1], q[2]);
                    if (part == null) continue;
                    set(level, foot.offset(dx, dy, dz), switch (part) {
                        case STILE, SPREADER -> plate;
                        case BAND -> band;
                        case WEIGHT -> wall.part(WallFace.Part.CONCRETE);
                        case LIP -> wall.part(WallFace.Part.LEDGE);
                        case EYE -> Blocks.IRON_BLOCK.defaultBlockState();
                    });
                }
        // Its lines: two up from the eye out of sight, and a third snapped and lying out across the land.
        double[] e = Counterweight.eye();
        int ex = x + (int) Math.round(e[0]), ey = foot.getY() + (int) Math.round(e[1]), ez = z + (int) Math.round(e[2]);
        BlockState up = Blocks.POLISHED_BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        for (int side : new int[] {-3, 1})
            for (int y = ey; y < level.getMaxBuildHeight() - 1; y++)
                for (int a = 0; a <= 1; a++) put(level, new BlockPos(ex + side + a, y, ez), up);
        int steps = 400;
        int[] ground = new int[steps];
        for (int i = 0; i < steps; i++) {
            int[] o = Counterweight.snap(i / (steps - 1.0));
            ground[i] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ex + o[0], ez + o[1]);
        }
        BlockState lying = Blocks.POLISHED_BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
        int prev = Integer.MIN_VALUE;
        for (int i = 0; i < steps; i++) {
            double t = i / (steps - 1.0);
            int[] o = Counterweight.snap(t);
            int py = t > Counterweight.SNAP_FALL ? ground[i]
                    : (int) Math.round(ey - (ey - ground[i]) * Math.pow(t / Counterweight.SNAP_FALL, 1.6));
            if (prev != Integer.MIN_VALUE && t <= Counterweight.SNAP_FALL && Math.abs(py - prev) > 1)
                for (int y = Math.min(py, prev); y < Math.max(py, prev); y++) put(level, new BlockPos(ex + o[0], y, ez + o[1]), up);
            prev = py;
            for (int a = 0; a <= 1; a++) put(level, new BlockPos(ex + o[0] + a, py, ez + o[1]), lying);
        }
        // The weights that fell out of its top, lying where they landed on the rim.
        for (int[] w : new int[][] {{14, -9, 0}, {17, -4, 1}, {-15, 12, 0}}) {
            int wy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + w[0], z + w[1]);
            for (int a = -2; a <= 2; a++)
                for (int c = 0; c <= 1; c++) {
                    BlockPos p = new BlockPos(x + w[0] + (w[2] == 0 ? a : c), wy, z + w[1] + (w[2] == 0 ? c : a));
                    set(level, p, wall.part(WallFace.Part.CONCRETE));
                    set(level, p.above(), wall.part(WallFace.Part.LEDGE));
                }
        }
        // The service hatch out of its foot on the -z side, in the pit, the door in its face; a cut in front of it.
        int dz0 = z - Counterweight.HATCH;
        int fy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, dz0 - 2);
        for (int dx = -3; dx <= 3; dx++)
            for (int dy = -1; dy <= 4; dy++)
                for (int dz = 0; dz <= Counterweight.HATCH - Counterweight.V + 2; dz++) {
                    BlockPos p = new BlockPos(x + dx, fy + dy, dz0 + dz);
                    double[] q = Counterweight.local(dx, p.getY() - foot.getY() + 0.5, p.getZ() - z);
                    if (dz > 2 && Counterweight.part(q[0], q[1], q[2]) != null) continue;
                    set(level, p, Math.abs(dx) == 3 || dy == -1 || dy == 4 ? band : plate);
                }
        for (int dz = -8; dz <= -1; dz++)
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = 0; dy <= 3; dy++) set(level, new BlockPos(x + dx, fy + dy, dz0 + dz), AIR);
                set(level, new BlockPos(x + dx, fy - 1, dz0 + dz), Math.floorMod(dx + dz, 3) == 0 ? Blocks.COARSE_DIRT.defaultBlockState()
                        : Blocks.GRAVEL.defaultBlockState());
            }
        BlockPos door = new BlockPos(x, fy, dz0);
        VaultDoorBlock.place(level, door, Direction.NORTH, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        return door;
    }

    /** One column of ground moved by {@code d} blocks (up or down), its top churned to {@code churn} (Counterweight.churn). */
    static void heave(ServerLevel level, com.jams.relicforge.realm.PlacedBlocks placed, int x, int z, int d, int churn) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos t = new BlockPos(x, top - 1, z);
        BlockState surface = level.getBlockState(t);
        if (!surface.getFluidState().isEmpty() || placed.placed(t) || surface.getDestroySpeed(level, t) < 0 || !surface.isSolid()) return;
        BlockState under = level.getBlockState(t.below());
        if (!under.isSolid() || under.hasBlockEntity()) under = Blocks.DIRT.defaultBlockState();
        int now = top + d;
        if (d > 0) {
            for (int y = top - 1; y < now - 1; y++) set(level, new BlockPos(x, y, z), under);
        } else if (d < 0) {
            for (int y = now; y < top; y++) set(level, new BlockPos(x, y, z), AIR);
        }
        BlockState face = surface;
        if (churn > 0 && (surface.is(BlockTags.DIRT) || surface.is(BlockTags.SAND) || surface.is(Blocks.GRAVEL)))
            face = switch (churn) {
                case 1 -> Blocks.COARSE_DIRT.defaultBlockState();
                case 2 -> Blocks.GRAVEL.defaultBlockState();
                case 3 -> Blocks.ROOTED_DIRT.defaultBlockState();
                default -> Blocks.STONE.defaultBlockState();
            };
        set(level, new BlockPos(x, now - 1, z), face);
        if (churn == 4) set(level, new BlockPos(x, now - 2, z), Blocks.COBBLESTONE.defaultBlockState());
    }

    // --- the first build, taken down ---------------------------------------------------------------------

    /**
     * Takes down the rib (the first build) round its old door: the rib and its mound off the land, its door sealed, and
     * its waymarks' chains and stubs. The buried room and well are left shut in the ground.
     */
    @Override
    public void takeDown(ServerLevel level, BlockPos door, int shape) {
        if (shape != 0) return;
        int x = door.getX(), floor = door.getY(), z = door.getZ() - 1, gy = floor + DOWN;
        set(level, door, Blocks.STONE_BRICKS.defaultBlockState());
        set(level, door.above(), Blocks.STONE_BRICKS.defaultBlockState());
        int zc = z + 4 + RIB, yc = gy - 5;
        for (int step = 0; step <= 80; step++) {
            double th = Math.toRadians(step * 0.9);
            int rz = (int) Math.round(zc - RIB * Math.cos(th)), ry = (int) Math.round(yc + RIB * Math.sin(th));
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos p = new BlockPos(x + dx, ry + dy, rz);
                    if (p.getY() <= floor + TALL && p.getZ() >= z + 1 && p.getZ() <= z + DEPTH + 2 && p.getY() >= floor - 1) continue;
                    BlockState st = level.getBlockState(p);
                    if (!st.is(Blocks.STONE_BRICKS) && !st.is(Blocks.MOSSY_STONE_BRICKS) && !st.is(Blocks.CRACKED_STONE_BRICKS) && !st.is(Blocks.MOSS_BLOCK))
                        continue;
                    set(level, p, p.getY() < gy - 1 ? Blocks.DIRT.defaultBlockState() : AIR);
                }
        }
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = 0; dz <= 8; dz++) {
                int h = 2 - (Math.abs(dx) + Math.abs(dz - 4)) / 3;
                for (int dy = h - 1; dy >= 0; dy--) {
                    BlockPos p = new BlockPos(x + dx, gy + dy, z + 2 + dz);
                    BlockState st = level.getBlockState(p);
                    if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT)) set(level, p, AIR);
                }
                BlockPos g = new BlockPos(x + dx, gy - 1, z + 2 + dz);
                if (level.getBlockState(g).is(Blocks.DIRT) && level.getBlockState(g.above()).isAir()) set(level, g, Blocks.GRASS_BLOCK.defaultBlockState());
            }
        com.jams.relicforge.withheld.Waymarks.takeDownLines(level, door);
    }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p) || level.getBlockState(p).getDestroySpeed(level, p) < 0 || level.getBlockState(p).hasBlockEntity()) return;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    /** Sets a block only into air or something that gives way (a line through grass, never through a wall). */
    private static void put(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p)) return;
        BlockState was = level.getBlockState(p);
        if (was.isAir() || was.canBeReplaced() && was.getFluidState().isEmpty() || was.is(BlockTags.LEAVES)) level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    // --- the guardian ------------------------------------------------------------------------------------

    /** The Flyman's tag, beside Vaults.GUARDIAN. */
    static final String FLYMAN = "relicforge_flyman";

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
        return flyman(level, door.offset(0, 0, -5), TALL);   // in the cut before the hatch (its wing's arena has it now)
    }

    /** The Flyman, let down on a line from {@code up} blocks over {@code at} (its Vault room, or its wing's arena). */
    @Nullable
    public static Entity flyman(ServerLevel level, BlockPos at, int up) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.setPersistenceRequired();
        var hp = f.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.addPermanentModifier(new AttributeModifier(UUID.fromString("7c1f2a3e-0b44-4d1e-9a51-3f0d6a7e1b01"), "Flyman",
                Math.max(0, 160 - hp.getBaseValue()), AttributeModifier.Operation.ADDITION));
        f.setHealth(f.getMaxHealth());
        f.getPersistentData().putBoolean(FLYMAN, true);
        level.addFreshEntity(f);
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.ROPE_DUST, new Vec3(at.getX() + 0.5, at.getY() + up - 1, at.getZ() + 0.5), 1.5f, 10); // was CLOUD
        RiggingFx.rope(level, new Vec3(at.getX() + 0.5, at.getY() + up, at.getZ() + 0.5), f.position().add(0, f.getBbHeight(), 0));
        return f;
    }

    /**
     * The Flyman's own moves, on top of its Facsimile fighting: it swings on a line toward whoever's far, hoists whoever's
     * close, and drops a sandbag (warned by the creak and the rope's shadow) on whoever it watches.
     */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity f = event.getEntity();
        if (!(f.level() instanceof ServerLevel level) || !(f instanceof Facsimile) || !f.getPersistentData().getBoolean(FLYMAN)) return;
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
        Vec3 top = RiggingFx.anchor(level, f.position());
        if (beat == 1 && best > 36) {
            // It swings across on a line from the ceiling.
            Vec3 to = target.position().subtract(f.position());
            f.setDeltaMovement(to.x * 0.12, 0.7, to.z * 0.12);
            f.hurtMarked = true;
            RiggingFx.rope(level, top, f.position().add(0, f.getBbHeight(), 0));
            RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.LEASH_KNOT_PLACE, SoundSource.HOSTILE, 1f, 0.5f);
        } else if (beat == 3) {
            sandbag(level, f, target);
        } else if (beat == 5 && best < 64 && !RiggingFx.hanging(target)) {
            RiggingFx.hang(level, target, 4, 30, f.getUUID(), false);
        }
    }

    /** A sandbag over where {@code target} stands: the rope's shadow on the floor, a creak, then it lands. */
    static void sandbag(ServerLevel level, LivingEntity f, ServerPlayer target) {
        Vec3 at = target.position();
        Vec3 top = RiggingFx.anchor(level, at);
        RiggingFx.rope(level, top, top.add(0, -1.5, 0));
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.ROPE_DUST, new Vec3(at.x, at.y + 0.05, at.z), 1.2f, 5); // was SMOKE
        RelicSounds.play(level, top.x, top.y, top.z, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.HOSTILE, 1f, 0.8f);
        int ticks = RiggingRules.fallTicks(top.y - at.y) + 10;
        com.jams.relicforge.effect.RelicScheduler.later(ticks, () -> {
            if (!f.isAlive()) return;
            RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.SAND_BREAK, SoundSource.HOSTILE, 1.6f, 0.5f);
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState()),
                    at.x, at.y + 0.2, at.z, 40, 1, 0.2, 1, 0.1);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(2, 1.5, 2), e -> e != f))
                e.hurt(level.damageSources().fallingBlock(f), (float) (6 * RiggingRules.sandbagPower(top.y - at.y)));
        });
    }

    /** It lands its swings. */
    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity().getPersistentData().getBoolean(FLYMAN)) event.setCanceled(true);
    }

    // --- the tells ---------------------------------------------------------------------------------------

    /** The hour of the morning (day time) its shadow falls the wrong way, and how long it lasts. */
    static final int SHADOW_FROM = 1000, SHADOW_FOR = 1500;

    /** Whether, at this day time, it casts its wrong-way shadow. */
    static boolean wrongShadow(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= SHADOW_FROM && t < SHADOW_FROM + SHADOW_FOR;
    }

    /**
     * In rain, dark ropes hang out of the clouds round it, swaying, and its lines creak. On a clear morning, for an hour,
     * its shadow falls east, toward the sun, as if something above were lit from the west.
     */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        BlockPos c = centre(door);
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX() + 18, c.getZ());
        if (!level.isRaining() && wrongShadow(level.getDayTime())) {
            // the wrong shadow: ink seeping out over the ground east of it
            for (int dx : new int[] {16, 22}) {
                int x = c.getX() + dx, z = c.getZ();
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                SceneFx.play(level, SceneVerb.SEEP, SceneLook.HOUSE_INK, new Vec3(x + 0.5, y + 0.05, z + 0.5), dx < 20 ? 2.5f : 1.8f, 5);
            }
            return;
        }
        BlockPos sky = new BlockPos(c.getX(), gy, c.getZ());
        if (!level.isRaining() || !level.getBiome(sky).value().hasPrecipitation()) return;
        long t = level.getGameTime();
        for (int i = 0; i < 3; i++) {
            double a = (t / 20 + i * 2.1) * 0.7;
            double x = c.getX() + 0.5 + Math.cos(a + i) * 20, z = c.getZ() + Math.sin(a * 0.8 + i) * 20;
            double sway = Math.sin(t * 0.05 + i) * 0.8;
            RiggingFx.rope(level, new Vec3(x, gy + 64, z), new Vec3(x + sway, gy + 16 + i * 3, z));
        }
        if (level.random.nextInt(4) == 0)
            RelicSounds.play(level, c.getX(), gy + 30, c.getZ(), com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.AMBIENT, 1.6f, 0.4f);
    }
}

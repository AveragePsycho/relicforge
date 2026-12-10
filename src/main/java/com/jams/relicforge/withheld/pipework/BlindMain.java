package com.jams.relicforge.withheld.pipework;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.plenum.Mains;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.plenum.MainGaugeBlock;
import com.jams.relicforge.plenum.MainsBuild;
import com.jams.relicforge.plenum.PlenumRegistry;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.withheld.VaultDoorBlock;
import com.jams.relicforge.withheld.Vaults;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * V3, the Blind Main (Withheld Index): where the way Fact points, a stretch of Main like any other, the Mains' own
 * section and fittings up on its pylons over the basalt and the lava, going from nowhere to nowhere: both ends shut with
 * blind flanges, every gauge on it pinned in the red (2026-12-10 rework; it was a stub a third the size, on ground
 * flattened for it). The east flange's manway holds the riveted door, a stair of plate up to it; past the door is the
 * Pipework wing.
 *
 * <p>Tells: someone inside knocks on the pipe in the seal's own knock groups (when its lead is a knock pattern), and
 * the gauges spit steam. The Pipefitter is a Stoker that works until someone's in its plant, then steps out of one
 * outlet and into another, vents steam round itself and tags whoever is nearest out of using anything.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlindMain implements Vaults.Builder {
    /** The stretch's half-length (along x), its section (a Main's half-width and chamfer), and its stair's longest run. */
    static final int HALF = 32, SECTION = 5, CHAMFER = 2, STAIR = 48;
    /** How high its middle stands over the highest ground under it, and the bounds the Mains keep to. */
    static final int CLEAR = SECTION + 3, MIN_Y = 40, MAX_Y = 110;
    /** The first build (a stub): its half-length, and how far under it its plant room lay. */
    static final int OLD_HALF = 7, DOWN = 14;
    /** The plant room: half-size and height (its guardian's moves still count outlets round it). */
    static final int ROOM = 5, TALL = 6;
    /** Lowest and highest ground the builder looks for. */
    static final int LOW = 36, HIGH = 100;
    /** Which build this is: 0 the stub, 1 the Main-sized stretch. */
    static final int SHAPE = 1;

    @Override
    public int shape() {
        return SHAPE;
    }

    @Override
    public com.jams.relicforge.core.withheld.Reserves.Box box(BlockPos door) {
        int x = door.getX() - HALF - 2, y = door.getY() + SECTION - 1, z = door.getZ();
        return new com.jams.relicforge.core.withheld.Reserves.Box(x - HALF - 3, y - SECTION - 3, z - SECTION - 3, x + HALF + 6, y + SECTION + 2,
                z + SECTION + 3);
    }

    /** The stretch's middle (on its axis), from its door. */
    static BlockPos middle(BlockPos door) {
        return door.offset(-HALF - 2, SECTION - 1, 0);
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        int x = at.getX(), z = at.getZ();
        int high = -1;
        for (int s = -HALF - 2; s <= HALF + 8; s += 2) high = Math.max(high, ground(level, x + s, z));
        int cy = Math.max(MIN_Y, Math.min(MAX_Y, (high < 0 ? 64 : high) + CLEAR));
        if (cy - SECTION - 4 <= level.getMinBuildHeight()) return null;
        long seed = level.getSeed();
        Mains.Line line = new Mains.Line(0, Integer.MIN_VALUE / 2, z, cy, SECTION, CHAMFER);
        BlockState pylon = Blocks.POLISHED_BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        // The stretch, part for part as the Mains draw theirs, every gauge pinned in the red.
        for (int s = -HALF; s <= HALF; s++)
            for (int u = -SECTION - 2; u <= SECTION + 2; u++)
                for (int v = -SECTION - 2; v <= SECTION + 1; v++) {
                    Mains.Part part = Mains.part(seed, line, s, u, v);
                    if (part == null) continue;
                    BlockPos p = new BlockPos(x + s, cy + v, z + u);
                    Mains.Facing f = part == Mains.Part.GAUGE ? (u > 0 ? Mains.Facing.SOUTH : Mains.Facing.NORTH) : part == Mains.Part.RAIL ? Mains.Facing.EAST : null;
                    BlockState st = MainsBuild.state(seed, p.getX(), p.getY(), p.getZ(), part, f);
                    if (part == Mains.Part.GAUGE) st = st.setValue(MainGaugeBlock.LEVEL, 4);
                    set(level, p, st);
                    if (part == Mains.Part.PYLON)
                        for (int y = p.getY() - 1; y > level.getMinBuildHeight() + 1; y--) {
                            BlockPos q = new BlockPos(p.getX(), y, p.getZ());
                            BlockState below = level.getBlockState(q);
                            if (!below.isAir() && below.getFluidState().isEmpty()) break;
                            set(level, q, pylon);
                        }
                }
        // The blind flanges: a collar two proud, shut right across, and the bolted blind plate on it.
        BlockState flange = Blocks.POLISHED_BLACKSTONE.defaultBlockState(), plate = PlenumRegistry.PLATE.get().defaultBlockState(),
                band = PlenumRegistry.BAND.get().defaultBlockState();
        for (int sign : new int[] {-1, 1})
            for (int u = -SECTION - 2; u <= SECTION + 2; u++)
                for (int v = -SECTION - 2; v <= SECTION + 2; v++) {
                    if (octagon(u, v, SECTION + 2)) set(level, new BlockPos(x + sign * (HALF + 1), cy + v, z + u), flange);
                    if (octagon(u, v, SECTION)) {
                        boolean bolt = !octagon(u, v, SECTION - 1) && Math.floorMod(u + v, 3) == 0;
                        set(level, new BlockPos(x + sign * (HALF + 2), cy + v, z + u), bolt ? band : plate);
                    }
                }
        // The manway in the east blind, the door in it, a landing before it and a stair of plate down to the ground.
        BlockPos door = new BlockPos(x + HALF + 2, cy - SECTION + 1, z);
        set(level, door.west(), AIR);
        set(level, door.west().above(), AIR);
        VaultDoorBlock.place(level, door, Direction.EAST, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        for (int dx = 1; dx <= 3; dx++)
            for (int u = -1; u <= 1; u++) {
                set(level, door.offset(dx, -1, u), plate);
                for (int dy = 0; dy <= 2; dy++) set(level, door.offset(dx, dy, u), AIR);
            }
        for (int k = 0; k < STAIR; k++) {
            BlockPos step = door.offset(4 + k, -2 - k, 0);
            int g = ground(level, step.getX(), step.getZ());
            if (g < 0 && step.getY() <= LOW || g >= step.getY() + 1) break;
            for (int u = -1; u <= 1; u++) {
                set(level, step.offset(0, 0, u), Math.floorMod(k, 8) == 0 ? band : plate);
                for (int dy = 1; dy <= 3; dy++) set(level, step.offset(0, dy, u), AIR);
            }
            if (k % 6 == 5)
                for (int y = step.getY() - 1; y > level.getMinBuildHeight() + 1; y--) {
                    BlockPos q = new BlockPos(step.getX(), y, step.getZ());
                    BlockState below = level.getBlockState(q);
                    if (!below.isAir() && below.getFluidState().isEmpty()) break;
                    set(level, q, pylon);
                }
        }
        return door;
    }

    /** Whether (u, v) is within a Main's octagon of half-width {@code half}. */
    static boolean octagon(int u, int v, int half) {
        return Math.abs(u) <= half && Math.abs(v) <= half && Math.abs(u) + Math.abs(v) <= 2 * half - CHAMFER;
    }

    /** Takes down the first build's stub round its old door: shell, flanges, gauge and door; its shaft shut over. */
    @Override
    public void takeDown(ServerLevel level, BlockPos door, int shape) {
        if (shape != 0) return;
        int x = door.getX() - OLD_HALF, gy = door.getY(), z = door.getZ();
        BlockState basalt = Blocks.BASALT.defaultBlockState();
        for (int dx = -OLD_HALF; dx <= OLD_HALF; dx++)
            for (int dz = -3; dz <= 3; dz++)
                for (int dy = -2; dy <= 4; dy++) {
                    BlockPos p = new BlockPos(x + dx, gy + dy, z + dz);
                    BlockState st = level.getBlockState(p);
                    if (!st.is(PlenumRegistry.PLATE.get()) && !st.is(PlenumRegistry.BAND.get()) && !st.is(PlenumRegistry.GAUGE.get())
                            && !st.is(ModBlocks.VAULT_DOOR.get())) continue;
                    set(level, p, dy < 0 ? basalt : AIR);
                }
    }

    /** The room's outlets, as (dx, dz) from its middle at its wall. */
    static final int[][] OUTLETS = {{-ROOM, 0}, {ROOM, 0}, {0, -ROOM}, {-ROOM, -ROOM + 1}, {ROOM, ROOM - 1}, {ROOM, -ROOM + 1}};

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** The Nether ground at x, z from {@link #HIGH} down: a solid top with two blocks of air over it; -1 for none. */
    public static int ground(ServerLevel level, int x, int z) {
        for (int y = HIGH; y >= LOW; y--) {
            BlockPos q = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(q.below());
            if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir() && s.isSolid() && s.getFluidState().isEmpty())
                return y;
        }
        return -1;
    }

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p) || level.getBlockState(p).getDestroySpeed(level, p) < 0 || level.getBlockState(p).hasBlockEntity()) return;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    /** Where its guardian works (on the floor inside the stretch, west of the door), from the door. */
    static BlockPos room(BlockPos door) {
        return door.offset(-HALF / 2 - 2, 0, 0);
    }

    // --- the guardian ------------------------------------------------------------------------------------

    /** The Pipefitter's tag, beside Vaults.GUARDIAN. */
    static final String PIPEFITTER = "relicforge_pipefitter";
    /** Its door, so it knows its outlets. */
    static final String PIPEFITTER_DOOR = "relicforge_pipefitter_door";

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        BlockPos at = room(door).offset(2, 0, 2);
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.makeStoker(Seeds.combine(level.getSeed(), Seeds.ofString("pipefitter")));
        f.setPersistenceRequired();
        var hp = f.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.addPermanentModifier(new AttributeModifier(UUID.fromString("7c1f2a3e-0b44-4d1e-9a51-3f0d6a7e1b03"), "Pipefitter",
                Math.max(0, 150 - hp.getBaseValue()), AttributeModifier.Operation.ADDITION));
        f.setHealth(f.getMaxHealth());
        f.getPersistentData().putBoolean(PIPEFITTER, true);
        f.getPersistentData().putLong(PIPEFITTER_DOOR, door.asLong());
        level.addFreshEntity(f);
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5), 0.9f, 10); // was CLOUD
        return f;
    }

    /**
     * The Pipefitter's own moves, on top of its Facsimile fighting: it works its plant until someone's in it; then it
     * steps into one outlet and out of the one nearest whoever's far, vents steam round itself (a hiss first), and tags
     * whoever's nearest out of using anything for a while (the cabinet included).
     */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || !(e instanceof Facsimile f) || !f.getPersistentData().getBoolean(PIPEFITTER)) return;
        int t = f.tickCount;
        if (t % 20 != 0) return;
        ServerPlayer target = null;
        double best = 20 * 20;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            double d = p.distanceToSqr(f);
            if (d < best) {
                best = d;
                target = p;
            }
        }
        if (target == null) return;
        f.provoke(100);
        BlockPos room = room(BlockPos.of(f.getPersistentData().getLong(PIPEFITTER_DOOR)));
        int beat = (t / 20) % 6;
        if (beat == 1 && best > 25) {
            Vec3 from = f.position();
            Vec3 to = outletNear(room, target.position());
            steam(level, from);
            f.teleportTo(to.x, to.y, to.z);
            steam(level, to);
            RelicSounds.play(level, to.x, to.y, to.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.2f, 0.6f);
        } else if (beat == 2) {
            RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 0.8f, 1.6f);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(f.getX(), f.getY() + 1, f.getZ()), 0.45f, 3); // was SMOKE
        } else if (beat == 3) {
            Vec3 c = f.position();
            for (int i = 0; i < 3; i++) steam(level, c.add(0, i * 0.6, 0));
            for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(3), v -> v != f && v instanceof ServerPlayer)) {
                v.hurt(level.damageSources().hotFloor(), 5);
                v.setSecondsOnFire(2);
            }
        } else if (beat == 5 && best < 64) {
            PipeworkFx.lockOut(target, 60);
            RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.HOSTILE, 1f, 0.6f);
        }
    }

    /** The room's outlet nearest {@code to}, a block out from its wall. */
    static Vec3 outletNear(BlockPos room, Vec3 to) {
        Vec3 best = null;
        double bd = Double.MAX_VALUE;
        for (int[] o : OUTLETS) {
            double ox = o[0] - Math.signum(o[0]) * (Math.abs(o[0]) == ROOM ? 1 : 0);
            double oz = o[1] - Math.signum(o[1]) * (Math.abs(o[1]) == ROOM ? 1 : 0);
            Vec3 q = new Vec3(room.getX() + 0.5 + ox, room.getY(), room.getZ() + 0.5 + oz);
            double d = q.distanceToSqr(to);
            if (d < bd) {
                bd = d;
                best = q;
            }
        }
        return best;
    }

    static void steam(ServerLevel level, Vec3 at) {
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(at.x, at.y + 0.8, at.z), 0.75f, 8); // was CLOUD
    }

    // --- the tells ---------------------------------------------------------------------------------------

    /**
     * Every so often someone inside knocks on the pipe: the seal's own knock groups if it has a knock pattern, else a
     * plain three. The gauges spit steam.
     */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        long beat = level.getGameTime() / 20;
        BlockPos m = middle(door);
        Vec3 mid = Vec3.atCenterOf(m);
        if (beat % 3 == 0)
            for (int s : new int[] {-12, 12})
                SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(m.getX() + s + 0.5, m.getY() + SECTION - CHAMFER + 0.5, m.getZ() + SECTION + 1.6), 0.2f, 1);
        if (beat % 12 != 0) return;
        int[] groups = Vaults.knocks(level.getServer(), suite);
        int delay = 0;
        for (int g : groups) {
            for (int i = 0; i < g; i++) {
                RelicScheduler.later(delay, () -> RelicSounds.play(level, mid.x, mid.y, mid.z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.AMBIENT,
                        2.2f, 0.5f));
                delay += 6;
            }
            delay += 16;
        }
    }
}

package com.jams.relicforge.withheld.rigging;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.withheld.RiggingRules;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.withheld.IndexCabinetBlock;
import com.jams.relicforge.withheld.VaultDoorBlock;
import com.jams.relicforge.withheld.Vaults;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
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
 * V1, the Dome Footing (Withheld Index): one rib of the sky dome come down into the ground, a curved beam of stone brick
 * half buried and grassed over where the way Fact points. Its riveted service door is at the bottom of a well under three
 * blocks of dirt, right beside the spot; behind it, a tall plain room under the rib: the Flyman's, and the Index Cabinet.
 *
 * <p>Tells: in rain, dark ropes hang out of the clouds over it and creak. The Flyman is a Facsimile that swings on lines
 * from the ceiling, drops sandbags on whoever stands still and hoists whoever comes close.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DomeFooting implements Vaults.Builder {
    /** The room behind the door: half-width, depth past the door, and height. */
    static final int HALF = 5, DEPTH = 11, TALL = 9;
    /** How far below the ground the room's floor lies. */
    static final int DOWN = 12;
    /** The rib's radius, and the dirt over the well. */
    static final int RIB = 16, DIRT = 3;

    /** Only its buried part is recorded: the ground over it grows and weathers as ground does. */
    @Override
    public com.jams.relicforge.core.withheld.Reserves.Box box(BlockPos door) {
        int x = door.getX(), floor = door.getY(), z = door.getZ() - 1;
        return new com.jams.relicforge.core.withheld.Reserves.Box(x - HALF - 1, floor - 1, z - 3, x + HALF + 1, floor + TALL, z + DEPTH + 2);
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        if (gy <= level.getMinBuildHeight() + DOWN + 4) return null;
        int x = at.getX(), z = at.getZ();
        int floor = gy - DOWN;
        SeededRandom rng = new SeededRandom(Seeds.combine(level.getSeed(), Seeds.ofString("dome_footing")));
        BlockState wall = Blocks.STONE_BRICKS.defaultBlockState();
        // The room: walls of stone brick (cracked and mossy here and there), hollow inside.
        for (int dx = -HALF - 1; dx <= HALF + 1; dx++)
            for (int dz = 0; dz <= DEPTH + 1; dz++)
                for (int dy = -1; dy <= TALL; dy++) {
                    BlockPos p = new BlockPos(x + dx, floor + dy, z + 1 + dz);
                    boolean shell = dx == -HALF - 1 || dx == HALF + 1 || dz == 0 || dz == DEPTH + 1 || dy == -1 || dy == TALL;
                    set(level, p, shell ? brick(rng) : Blocks.AIR.defaultBlockState());
                }
        // The well in front of the door: open stone down to the door, a ladder up its far side, dirt and grass over it.
        int wz = z - 1;
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int y = floor - 1; y < gy; y++) {
                    BlockPos p = new BlockPos(x + dx, y, wz + dz);
                    boolean edge = Math.abs(dx) == 2 || Math.abs(dz) == 2 || y == floor - 1;
                    if (y >= gy - DIRT) set(level, p, y == gy - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState());
                    else set(level, p, edge ? brick(rng) : Blocks.AIR.defaultBlockState());
                }
        for (int y = floor; y < gy - DIRT; y++)
            set(level, new BlockPos(x, y, wz - 1), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
        // The door, in the room's north wall, facing the well.
        BlockPos door = new BlockPos(x, floor, z + 1);
        VaultDoorBlock.place(level, door, Direction.NORTH, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        // The rib: a curved beam of stone brick rising south out of the ground over the room, grassed where it's low.
        int zc = z + 4 + RIB, yc = gy - 5;
        for (int step = 0; step <= 80; step++) {
            double th = Math.toRadians(step * 0.9);
            int rz = (int) Math.round(zc - RIB * Math.cos(th)), ry = (int) Math.round(yc + RIB * Math.sin(th));
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos p = new BlockPos(x + dx, ry + dy, rz);
                    if (p.getY() <= floor + TALL && p.getZ() >= z + 1 && p.getZ() <= z + DEPTH + 2 && p.getY() >= floor - 1) continue;
                    boolean low = p.getY() < gy + 2;
                    set(level, p, low && dy == 1 ? Blocks.MOSS_BLOCK.defaultBlockState() : brick(rng));
                }
        }
        // A mound of earth round the rib's foot, grassed over.
        for (int dx = -4; dx <= 4; dx++)
            for (int dz = 0; dz <= 8; dz++) {
                int h = 2 - (Math.abs(dx) + Math.abs(dz - 4)) / 3;
                for (int dy = 0; dy < h; dy++) {
                    BlockPos p = new BlockPos(x + dx, gy + dy, z + 2 + dz);
                    if (level.getBlockState(p).isAir()) set(level, p, dy == h - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState());
                }
            }
        // Inside: the cabinet against the far wall, ropes (chains) down from the ceiling, sandbags, two lanterns.
        BlockPos cab = new BlockPos(x, floor, z + DEPTH);
        set(level, cab, ModBlocks.INDEX_CABINET.get().defaultBlockState().setValue(IndexCabinetBlock.FACING, Direction.NORTH));
        for (int[] c : new int[][]{{-3, 4}, {3, 4}, {-3, 8}, {3, 8}, {0, 6}}) {
            int len = 2 + rng.nextInt(4);
            for (int dy = 1; dy <= len; dy++) set(level, new BlockPos(x + c[0], floor + TALL - dy, z + 1 + c[1]), Blocks.CHAIN.defaultBlockState());
        }
        for (int[] c : new int[][]{{-4, 2}, {4, 9}, {-4, 10}, {4, 3}})
            set(level, new BlockPos(x + c[0], floor, z + 1 + c[1]), Blocks.BROWN_WOOL.defaultBlockState());
        set(level, new BlockPos(x - 2, floor + TALL - 1, z + 3), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        set(level, new BlockPos(x + 2, floor + TALL - 1, z + DEPTH - 1), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        return door;
    }

    private static BlockState brick(SeededRandom rng) {
        int r = rng.nextInt(10);
        return r == 0 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : r == 1 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState()
                : Blocks.STONE_BRICKS.defaultBlockState();
    }

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p) || level.getBlockState(p).getDestroySpeed(level, p) < 0) return;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    // --- the guardian ------------------------------------------------------------------------------------

    /** The Flyman's tag, beside Vaults.GUARDIAN. */
    static final String FLYMAN = "relicforge_flyman";

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
        return flyman(level, door.offset(0, 0, DEPTH / 2 + 1), TALL);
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
        level.sendParticles(ParticleTypes.CLOUD, at.getX() + 0.5, at.getY() + up - 1, at.getZ() + 0.5, 30, 1, 0.2, 1, 0.02);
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
        level.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 0.05, at.z, 16, 0.8, 0, 0.8, 0);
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

    /** The hour of the morning (day time) the rib's shadow falls the wrong way, and how long it lasts. */
    static final int SHADOW_FROM = 1000, SHADOW_FOR = 1500;

    /** Whether, at this day time, the rib casts its wrong-way shadow. */
    static boolean wrongShadow(long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        return t >= SHADOW_FROM && t < SHADOW_FROM + SHADOW_FOR;
    }

    /**
     * In rain, dark ropes hang out of the clouds over it, swaying, and creak. On a clear morning, for an hour, the rib's
     * shadow falls east, toward the sun, as if something above were lit from the west.
     */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, door.getX(), door.getZ() + 6);
        BlockPos sky = new BlockPos(door.getX(), gy, door.getZ() + 6);
        if (!level.isRaining() && wrongShadow(level.getDayTime())) {
            net.minecraft.core.particles.DustParticleOptions shade = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.04f, 0.04f, 0.06f), 2.2f);
            for (int dx = 2; dx <= 14; dx++)
                for (int dz = 2; dz <= 10; dz++) {
                    if (Math.abs(dz - 6) > 1 + (14 - dx) / 6 || level.random.nextInt(3) != 0) continue;
                    int x = door.getX() + dx, z = door.getZ() + dz;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    level.sendParticles(shade, x + level.random.nextDouble(), y + 0.05, z + level.random.nextDouble(), 1, 0, 0, 0, 0);
                }
            return;
        }
        if (!level.isRaining() || !level.getBiome(sky).value().hasPrecipitation()) return;
        long t = level.getGameTime();
        for (int i = 0; i < 3; i++) {
            double a = (t / 20 + i * 2.1) * 0.7;
            double x = door.getX() + 0.5 + Math.cos(a + i) * 4, z = door.getZ() + 6 + Math.sin(a * 0.8 + i) * 4;
            double sway = Math.sin(t * 0.05 + i) * 0.8;
            RiggingFx.rope(level, new Vec3(x, gy + 48, z), new Vec3(x + sway, gy + 12 + i * 3, z));
        }
        if (level.random.nextInt(4) == 0)
            RelicSounds.play(level, door.getX(), gy + 10, door.getZ() + 6, com.jams.relicforge.secret.BuildingSounds.CREAK, SoundSource.AMBIENT, 1.4f, 0.4f);
    }
}

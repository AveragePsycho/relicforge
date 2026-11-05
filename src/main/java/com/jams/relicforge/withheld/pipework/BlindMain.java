package com.jams.relicforge.withheld.pipework;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.secret.FactKind;
import com.jams.relicforge.core.secret.SealRules;
import com.jams.relicforge.core.secret.SecretWeb;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.plenum.MainGaugeBlock;
import com.jams.relicforge.plenum.PlenumRegistry;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.secret.WorldSecrets;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * V3, the Blind Main (Withheld Index): a stub of Plenum Main that comes up out of a basalt field where the way Fact points
 * and goes nowhere, capped at both ends, its gauge pinned in the red. The east cap's bolted flange holds the Riveted
 * Door; inside, a shaft goes down past the Main's floor to the plant room under it: outlets on every wall, the Index
 * Cabinet, and the Pipefitter.
 *
 * <p>Tells: someone inside knocks on the pipe in the seal's own knock groups (when its lead is a knock pattern), and
 * the gauge spits steam. The Pipefitter is a Stoker that works until someone's in its plant, then steps out of one outlet
 * and into another, vents steam round itself and tags whoever is nearest out of using anything.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlindMain implements Vaults.Builder {
    /** The Main stub's half-length (along x), and how far under its floor the plant room's floor lies. */
    static final int HALF = 7, DOWN = 14;
    /** The plant room: half-size and height; its middle is {@link #SHAFT} blocks west of the stub's middle. */
    static final int ROOM = 5, TALL = 6, SHAFT = 5;
    /** Lowest and highest ground the builder looks for. */
    static final int LOW = 36, HIGH = 100;

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        int x = at.getX(), z = at.getZ();
        int gy = ground(level, x, z);
        boolean plinth = gy < 0;
        if (plinth) gy = 64;
        if (gy - DOWN - 2 <= level.getMinBuildHeight() + 6) return null;
        SeededRandom rng = new SeededRandom(Seeds.combine(level.getSeed(), Seeds.ofString("blind_main")));
        // The basalt field round it (and, over a lava sea, a plinth for it to stand on).
        for (int dx = -12; dx <= 12; dx++)
            for (int dz = -9; dz <= 9; dz++) {
                if (dx * dx / 144.0 + dz * dz / 81.0 > 1) continue;
                if (plinth) for (int y = gy - DOWN - 3; y < gy; y++) set(level, new BlockPos(x + dx, y, z + dz), field(rng));
                BlockPos top = new BlockPos(x + dx, gy - 1, z + dz);
                if (!level.getBlockState(top).isAir()) set(level, top, field(rng));
                for (int dy = 0; dy < 5; dy++) {
                    BlockPos q = new BlockPos(x + dx, gy + dy, z + dz);
                    if (!level.getBlockState(q).getFluidState().isEmpty() || dy < 4 && Math.abs(dz) <= 3 && Math.abs(dx) <= HALF + 2) set(level, q, AIR);
                }
            }
        BlockState plate = PlenumRegistry.PLATE.get().defaultBlockState(), band = PlenumRegistry.BAND.get().defaultBlockState();
        // The stub: a Main's shell, five across, running east-west, banded every four, hollow inside.
        for (int dx = -HALF; dx <= HALF; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int dy = -1; dy <= 3; dy++) {
                    BlockPos q = new BlockPos(x + dx, gy + dy, z + dz);
                    boolean shell = Math.abs(dz) == 2 || dy == -1 || dy == 3 || Math.abs(dx) == HALF;
                    set(level, q, shell ? (dx % 4 == 0 && Math.abs(dx) != HALF ? band : plate) : AIR);
                }
        // The blind caps' flanges: a collar a block proud of the shell at either end.
        for (int end : new int[]{-HALF, HALF})
            for (int dz = -3; dz <= 3; dz++)
                for (int dy = -2; dy <= 4; dy++)
                    if (Math.abs(dz) == 3 || dy == -2 || dy == 4) set(level, new BlockPos(x + end, gy + dy, z + dz), band);
        // The gauge on its flank, pinned in the red.
        set(level, new BlockPos(x + 2, gy + 1, z + 3), PlenumRegistry.GAUGE.get().defaultBlockState().setValue(MainGaugeBlock.FACING, Direction.SOUTH)
                .setValue(MainGaugeBlock.LEVEL, 4));
        // The Riveted Door in the east cap, with room before it.
        BlockPos door = new BlockPos(x + HALF, gy, z);
        for (int dx = 1; dx <= 3; dx++)
            for (int dy = 0; dy <= 1; dy++) set(level, door.offset(dx, dy, 0), AIR);
        VaultDoorBlock.place(level, door, Direction.EAST, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        // The shaft down from the stub's floor, a ladder on its north side.
        int floor = gy - DOWN;
        int cx = x - SHAFT;
        for (int y = floor; y < gy; y++) {
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    if (y > floor + TALL - 1 && (dx != 0 || dz != 0)) set(level, new BlockPos(cx + dx, y, z + dz), plate);
            if (y >= floor + TALL) set(level, new BlockPos(cx, y, z), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
        }
        // The plant room.
        for (int dx = -ROOM - 1; dx <= ROOM + 1; dx++)
            for (int dz = -ROOM - 1; dz <= ROOM + 1; dz++)
                for (int dy = -1; dy <= TALL; dy++) {
                    BlockPos q = new BlockPos(cx + dx, floor + dy, z + dz);
                    boolean shell = Math.abs(dx) == ROOM + 1 || Math.abs(dz) == ROOM + 1 || dy == -1 || dy == TALL;
                    if (dx == 0 && dz == 0 && dy == TALL) {
                        set(level, q, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
                        continue;
                    }
                    set(level, q, shell ? (dy == -1 && dz == 0 ? PlenumRegistry.SEAM.get().defaultBlockState() : plate) : AIR);
                }
        // A pillar under the shaft for the ladder to run down.
        for (int y = floor; y < floor + TALL; y++) {
            set(level, new BlockPos(cx, y, z - 1), plate);
            set(level, new BlockPos(cx, y, z), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
        }
        // Outlets: a banded stub out of the middle of every wall and the corners, a gauge over each.
        for (int[] o : OUTLETS) {
            BlockPos q = new BlockPos(cx + o[0], floor + 1, z + o[1]);
            set(level, q, band);
            Direction face = o[0] == -ROOM ? Direction.EAST : o[0] == ROOM ? Direction.WEST : o[1] == -ROOM ? Direction.SOUTH : Direction.NORTH;
            set(level, q.above(), PlenumRegistry.GAUGE.get().defaultBlockState().setValue(MainGaugeBlock.FACING, face)
                    .setValue(MainGaugeBlock.LEVEL, rng.nextInt(5)));
        }
        // The cabinet against the south wall.
        set(level, new BlockPos(cx, floor, z + ROOM), ModBlocks.INDEX_CABINET.get().defaultBlockState().setValue(IndexCabinetBlock.FACING, Direction.NORTH));
        return door;
    }

    /** The room's outlets, as (dx, dz) from its middle at its wall. */
    static final int[][] OUTLETS = {{-ROOM, 0}, {ROOM, 0}, {0, -ROOM}, {-ROOM, -ROOM + 1}, {ROOM, ROOM - 1}, {ROOM, -ROOM + 1}};

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** The Nether ground at x, z from {@link #HIGH} down: a solid top with two blocks of air over it; -1 for none. */
    static int ground(ServerLevel level, int x, int z) {
        for (int y = HIGH; y >= LOW; y--) {
            BlockPos q = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(q.below());
            if (level.getBlockState(q).isAir() && level.getBlockState(q.above()).isAir() && s.isSolid() && s.getFluidState().isEmpty())
                return y;
        }
        return -1;
    }

    private static BlockState field(SeededRandom rng) {
        int r = rng.nextInt(6);
        return r < 3 ? Blocks.BASALT.defaultBlockState() : r < 5 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
    }

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p) || level.getBlockState(p).getDestroySpeed(level, p) < 0) return;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    /** The plant room's middle (its floor), from the door. */
    static BlockPos room(BlockPos door) {
        return door.offset(-HALF - SHAFT, -DOWN, 0);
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
        level.sendParticles(ParticleTypes.CLOUD, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 30, 0.6, 0.6, 0.6, 0.05);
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
            level.sendParticles(ParticleTypes.SMOKE, f.getX(), f.getY() + 1, f.getZ(), 10, 0.3, 0.5, 0.3, 0.01);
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
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.8, at.z, 24, 0.5, 0.6, 0.5, 0.08);
    }

    // --- the tells ---------------------------------------------------------------------------------------

    /**
     * Every so often someone inside knocks on the pipe: the seal's own knock groups if it has a knock pattern, else a
     * plain three. The gauge spits steam.
     */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        long beat = level.getGameTime() / 20;
        Vec3 mid = Vec3.atCenterOf(door.offset(-HALF, 1, 0));
        if (beat % 3 == 0) level.sendParticles(ParticleTypes.CLOUD, door.getX() - HALF + 2.5, door.getY() + 1.5, door.getZ() + 3.6, 4, 0.1, 0.1, 0.1, 0.03);
        if (beat % 12 != 0) return;
        int[] groups = knocks(level, suite);
        int delay = 0;
        for (int g : groups) {
            for (int i = 0; i < g; i++) {
                RelicScheduler.later(delay, () -> RelicSounds.play(level, mid.x, mid.y, mid.z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.AMBIENT,
                        1.6f, 0.55f));
                delay += 6;
            }
            delay += 16;
        }
    }

    /** The knock groups of the Blind Main's seal (its knock pattern Fact), or a plain three. */
    static int[] knocks(ServerLevel level, Suite suite) {
        SecretWeb.Seal seal = Vaults.seal(level.getServer(), suite);
        if (seal != null) {
            SecretWeb web = WorldSecrets.web(level.getServer());
            for (int id : seal.facts()) {
                SecretWeb.Fact f = web.facts.get(id);
                if (f.kind() == FactKind.KNOCK_PATTERN) return SealRules.knocks(f);
            }
        }
        return new int[]{3};
    }
}

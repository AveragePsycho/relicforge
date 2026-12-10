package com.jams.relicforge.withheld.ballast;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.AbyssLevel;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.withheld.Suite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.Facsimile;
import com.jams.relicforge.plenum.PlenumRegistry;
import com.jams.relicforge.registry.ModBlocks;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * V5, the Bathysphere (Withheld Index): where the way Fact points in the Abyss, a broken slab of drowned floor hangs in
 * the water, a crack down its middle; under it, out of any lamp's light, a riveted steel sphere is chained to a sunken
 * anchor. Its Riveted Door is on its east side at the equator; inside, a dry dome (air: the one pocket for a long way)
 * with the Index Cabinet. Built in the middle of the Abyss's period, clear of the wrap's mirrored bands, and pinned so
 * nothing shuffles it.
 *
 * <p>Tells: its ballast tanks blow bubbles upward in the seal's own counted groups. The Diver is a heavy-suited
 * Facsimile that sinks like a stone onto whoever's under it, then floats up through the air, and makes those it touches
 * Light.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Bathysphere implements Vaults.Builder {
    /** The sphere's radius; its middle's height; the slab over it; the anchor under it. */
    static final int R = 8, MID = AbyssLevel.LOW + AbyssLevel.OVERLAP + AbyssLevel.PERIOD / 3, SLAB = 14, ANCHOR = 20;

    @Override
    public com.jams.relicforge.core.withheld.Reserves.Box box(BlockPos door) {
        int x = door.getX() - R, y = door.getY() + 1, z = door.getZ();
        return new com.jams.relicforge.core.withheld.Reserves.Box(x - 14, y - ANCHOR - 3, z - 14, x + 14, y + SLAB + 2, z + 14);
    }

    @Nullable
    @Override
    public BlockPos build(ServerLevel level, BlockPos at, Suite suite) {
        int x = at.getX(), z = at.getZ(), y = MID;
        SeededRandom rng = new SeededRandom(Seeds.combine(level.getSeed(), Seeds.ofString("bathysphere")));
        BlockState water = Blocks.WATER.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        BlockState steel = Blocks.IRON_BLOCK.defaultBlockState(), band = PlenumRegistry.BAND.get().defaultBlockState();
        // Water round the sphere only (2026-12-10: it cleared a 29-block cube, cutting square through whatever the level
        // drew there); the rest of what's near is left as it stands, and the slab and anchor sit in among it.
        for (int dx = -R - 3; dx <= R + 3; dx++)
            for (int dz = -R - 3; dz <= R + 3; dz++)
                for (int dy = -R - 3; dy <= R + 3; dy++)
                    if (dx * dx + dy * dy + dz * dz <= (R + 2.5) * (R + 2.5)) set(level, new BlockPos(x + dx, y + dy, z + dz), water);
        // The slab of drowned floor over it, cracked through.
        for (int dx = -12; dx <= 12; dx++)
            for (int dz = -12; dz <= 12; dz++) {
                if (dx * dx + dz * dz > 150 + rng.nextInt(30)) continue;
                int crack = (int) Math.round(Math.sin(dx * 0.4) * 1.5);
                if (Math.abs(dz - crack) <= 0 && Math.abs(dx) < 11) continue;
                set(level, new BlockPos(x + dx, y + SLAB, z + dz), rng.nextInt(5) == 0 ? Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState() : Blocks.DEEPSLATE_TILES.defaultBlockState());
                if (rng.nextInt(3) > 0) set(level, new BlockPos(x + dx, y + SLAB + 1, z + dz), ModBlocks.BACKROOMS_CARPET.get().defaultBlockState());
            }
        // The sphere: a steel shell, banded at the equator, portholes round it, dry inside over a flat deck.
        for (int dx = -R; dx <= R; dx++)
            for (int dz = -R; dz <= R; dz++)
                for (int dy = -R; dy <= R; dy++) {
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d > R + 0.5) continue;
                    BlockPos q = new BlockPos(x + dx, y + dy, z + dz);
                    if (d > R - 0.5) {
                        boolean port = dy == 1 && (dx == 0 || dz == 0) && Math.abs(dx) + Math.abs(dz) >= R - 1;
                        set(level, q, port ? Blocks.GLASS.defaultBlockState() : dy == 0 ? band : steel);
                    } else set(level, q, dy < -1 ? steel : air);
                }
        // Chains down from its keel to the anchor: a heap of blackstone with an anvil's flukes.
        for (int dy = R + 1; dy < ANCHOR; dy++) {
            set(level, new BlockPos(x - 1, y - dy, z), Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y));
            set(level, new BlockPos(x + 1, y - dy, z), Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y));
        }
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int dy = 0; dy < 3; dy++)
                    if (Math.abs(dx) + Math.abs(dz) + dy <= 4)
                        set(level, new BlockPos(x + dx, y - ANCHOR - dy, z + dz), dy == 0 ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                                : Blocks.BLACKSTONE.defaultBlockState());
        set(level, new BlockPos(x - 3, y - ANCHOR + 1, z), Blocks.ANVIL.defaultBlockState());
        set(level, new BlockPos(x + 3, y - ANCHOR + 1, z), Blocks.ANVIL.defaultBlockState());
        // The ballast tanks either side of its top.
        for (int dz : new int[]{-3, 3})
            for (int dx = -2; dx <= 2; dx++) set(level, new BlockPos(x + dx, y + R, z + dz), band);
        // The door at the equator, east, over the deck.
        BlockPos door = new BlockPos(x + R, y - 1, z);
        set(level, door.east(), water);
        set(level, door.east().above(), water);
        VaultDoorBlock.place(level, door, Direction.EAST, ModBlocks.VAULT_DOOR.get().defaultBlockState());
        // Inside: the cabinet on the west, one dim lantern.
        set(level, new BlockPos(x - R + 2, y - 1, z), ModBlocks.INDEX_CABINET.get().defaultBlockState().setValue(IndexCabinetBlock.FACING, Direction.EAST));
        set(level, new BlockPos(x, y + R - 2, z), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        Vaults.pin(level, door, new BlockPos(x - R + 2, y - 1, z), new BlockPos(x, y + SLAB, z), new BlockPos(x, y - ANCHOR, z));
        return door;
    }

    private static void set(ServerLevel level, BlockPos p, BlockState s) {
        if (!level.isInWorldBounds(p) || level.getBlockState(p).getDestroySpeed(level, p) < 0) return;
        level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    // --- the guardian ------------------------------------------------------------------------------------

    static final String DIVER = "relicforge_diver", DIVER_HOME = "relicforge_diver_home";

    @Nullable
    @Override
    public Entity guardian(ServerLevel level, BlockPos door, Suite suite) {
        Facsimile f = ModEntities.FACSIMILE.get().create(level);
        if (f == null) return null;
        BlockPos at = door.offset(-R, 0, 1);
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 90, 0);
        f.finalizeSpawn(level, level.getCurrentDifficultyAt(at), MobSpawnType.EVENT, null, null);
        f.setPersistenceRequired();
        var hp = f.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.addPermanentModifier(new AttributeModifier(UUID.fromString("7c1f2a3e-0b44-4d1e-9a51-3f0d6a7e1b05"), "Diver",
                Math.max(0, 180 - hp.getBaseValue()), AttributeModifier.Operation.ADDITION));
        var kb = f.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.setBaseValue(1);
        f.setHealth(f.getMaxHealth());
        f.getPersistentData().putBoolean(DIVER, true);
        f.getPersistentData().putLong(DIVER_HOME, at.asLong());
        level.addFreshEntity(f);
        return f;
    }

    /**
     * The Diver's own moves, on top of its Facsimile fighting: it floats up (through air as through water), hangs, and
     * drops like a stone onto whoever's under it, stomping where it lands; whoever it touches goes Light and floats off.
     */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level) || !(e instanceof Facsimile f) || !f.getPersistentData().getBoolean(DIVER)) return;
        BlockPos home = BlockPos.of(f.getPersistentData().getLong(DIVER_HOME));
        if (f.distanceToSqr(Vec3.atCenterOf(home)) > 48 * 48) f.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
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
        int beat = (t / 20) % 6;
        if (beat == 1) {
            // Up through the air, bubbling.
            f.setDeltaMovement(f.getDeltaMovement().x, 0.7, f.getDeltaMovement().z);
            f.hurtMarked = true;
            SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(f.getX(), f.getY(), f.getZ()), 0.45f, 7); // was BUBBLE_COLUMN_UP
            RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.HOSTILE, 1.2f, 0.7f);
        } else if (beat == 2) {
            // It hangs over them a moment, then drops like a stone.
            Vec3 over = target.position().add(0, 0, 0);
            f.setDeltaMovement((over.x - f.getX()) * 0.25, 0, (over.z - f.getZ()) * 0.25);
            f.hurtMarked = true;
            ServerPlayer under = target;
            RelicScheduler.later(10, () -> {
                if (!f.isAlive()) return;
                f.setDeltaMovement(0, -1.4, 0);
                f.hurtMarked = true;
                RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.ANVIL_FALL, SoundSource.HOSTILE, 1f, 0.5f);
                RelicScheduler.later(8, () -> {
                    if (!f.isAlive()) return;
                    SceneFx.play(level, SceneVerb.PUFF, SceneLook.BRINE, new Vec3(f.getX(), f.getY() + 0.2, f.getZ()), 1.8f, 8); // was CLOUD
                    RelicSounds.play(level, f.getX(), f.getY(), f.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.2f, 0.5f);
                    for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, f.getBoundingBox().inflate(3, 1, 3), p -> !p.isCreative() && !p.isSpectator()))
                        p.hurt(level.damageSources().mobAttack(f), p == under ? 8 : 5);
                });
            });
        } else if (beat == 4 && best < 9) {
            BallastFx.buoy(target, 5);
        }
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity().getPersistentData().getBoolean(DIVER)) event.setCanceled(true);
    }

    // --- the tells ---------------------------------------------------------------------------------------

    /** Every 12 s its tanks blow bubbles up in the seal's counted groups, a column for each burst. */
    @Override
    public void tell(ServerLevel level, BlockPos door, Suite suite) {
        if (level.getGameTime() / 20 % 12 != 0) return;
        int[] groups = Vaults.knocks(level.getServer(), suite);
        double x = door.getX() - R + 0.5, y = door.getY() + 1 + R, z = door.getZ() + 0.5;
        int delay = 0;
        for (int g : groups) {
            for (int i = 0; i < g; i++) {
                double side = i % 2 == 0 ? -3 : 3;
                RelicScheduler.later(delay, () -> {
                    SceneFx.play(level, SceneVerb.RISE, SceneLook.BRINE, new Vec3(x, y, z + side), 0.45f, 10); // was BUBBLE_COLUMN_UP
                    RelicSounds.play(level, x, y, z + side, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.AMBIENT, 1.6f, 0.6f);
                });
                delay += 8;
            }
            delay += 20;
        }
    }
}

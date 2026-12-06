package com.jams.relicforge.plenum;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.block.BlightBlocks;
import com.jams.relicforge.core.plenum.Pressure;
import com.jams.relicforge.core.plenum.ValveHalls;
import com.jams.relicforge.interstice.NetherEndDeeds;
import com.jams.relicforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingDestroyBlockEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The Wither as the Incinerator (Nether/End step 8, design 4b.3). Summoned in a Valve Hall's Incinerator (core.plenum
 * .ValveHalls) it's stronger by the Main's pressure overhead and pays more; its arena holds (it can't tear the casing
 * or the flue works out); and the flues are a weapon. Two of the four flue wheels are fed by the Main (their gauges
 * read it, the dead ones read nothing): turning a fed one blasts steam across the room that scalds the Wither, drives
 * it down onto the grate and holds it there a moment, and lets arrows through its half-health shield for a while.
 * Turning a dead one scalds whoever turned it. Anywhere, it burns the Blight: its skulls burn away the Blight's fabric
 * where they land (never a Heart), and a Wither near the Blight with nobody to fight sends skulls at it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Incinerators {
    private Incinerators() {}

    /** In the Wither's persistent data: the hall it was summoned in, and the Main's pressure band then. */
    static final String TAG = "relicforge_incinerator";
    private static final UUID STOKED = UUID.fromString("6d2f3b1a-8c4e-4a7d-9b25-31f0a5e0c3a1");
    /** Max health per pressure band (0 to 4) over the vanilla Wither, in an Incinerator. */
    public static final double PER_BAND = 0.15;
    /** A flue blast's share of the Wither's max health, plus this per band; how long it's held on the grate (ticks). */
    public static final double BLAST = 0.04, BLAST_PER_BAND = 0.015;
    public static final int HELD = 60, STRIPPED = 200;
    /** Ticks before the same flue blows again; a dead flue's scald. */
    static final int FLUE_REST = 400;
    static final float SCALD = 5f;
    /** How far its skulls burn the Blight round where they land, and how far it looks for the Blight to burn. */
    static final double BURN = 2.5;
    static final int SEEK = 20, SEEK_TRIES = 48, SEEK_EVERY = 40;

    /** The hall whose Incinerator {@code pos} is in, or null. */
    @Nullable
    public static ValveHalls.Hall at(ServerLevel level, Vec3 pos) {
        if (level.dimension() != Level.NETHER) return null;
        ValveHalls.Hall h = ValveHalls.at(level.getSeed(), (int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z));
        return h != null && h.inIncinerator(pos.x, pos.y, pos.z) ? h : null;
    }

    /** The pressure band a Wither was summoned under in an Incinerator, or -1 for one summoned anywhere else. */
    public static int band(LivingEntity e) {
        CompoundTag t = e.getPersistentData().getCompound(TAG);
        return t.contains("Band") ? t.getInt("Band") : -1;
    }

    private static int bandNow(ServerLevel level, ValveHalls.Hall h) {
        return Pressure.band(MainsData.of(level).pressure(level.getSeed(), h.id(), level.getGameTime()));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl) || !(event.getEntity() instanceof WitherBoss w) || w.getPersistentData().contains(TAG)) return;
        ValveHalls.Hall h = at(sl, w.position());
        if (h == null) return;
        int band = bandNow(sl, h);
        CompoundTag t = new CompoundTag();
        t.putLong("Hall", h.id());
        t.putInt("Band", band);
        w.getPersistentData().put(TAG, t);
        AttributeInstance max = w.getAttribute(Attributes.MAX_HEALTH);
        if (max != null && band > 0) {
            max.removeModifier(STOKED);
            max.addPermanentModifier(new AttributeModifier(STOKED, "Stoked by the Main", band * PER_BAND, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        sl.playSound(null, w.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 2f, 0.5f);
    }

    // --- the arena holds ----------------------------------------------------------------------------------------

    /** Its thrashing can't tear an Incinerator apart (casing, grate, wheels and gauges stay). */
    @SubscribeEvent
    public static void onDestroy(LivingDestroyBlockEvent event) {
        if (event.getEntity() instanceof WitherBoss w && w.level() instanceof ServerLevel sl && at(sl, w.position()) != null) event.setCanceled(true);
    }

    /** Nor can its skulls; out in the world they burn the Blight's fabric where they land. */
    @SubscribeEvent
    public static void onExplode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel sl) || !(event.getExplosion().getDirectSourceEntity() instanceof WitherSkull)) return;
        if (sl.dimension() == Level.NETHER) {
            event.getAffectedBlocks().removeIf(p -> {
                ValveHalls.Hall h = ValveHalls.at(sl.getSeed(), p.getX(), p.getY(), p.getZ());
                return h != null && p.getY() < h.bottom() + 1;
            });
        }
        burn(sl, event.getExplosion().getPosition());
    }

    /** Burns the Blight's fabric round {@code at} away to nothing (never a Heart). */
    static void burn(ServerLevel sl, Vec3 at) {
        BlockPos mid = BlockPos.containing(at);
        int r = (int) Math.ceil(BURN), burnt = 0;
        for (BlockPos p : BlockPos.betweenClosed(mid.offset(-r, -r, -r), mid.offset(r, r, r))) {
            if (p.distToCenterSqr(at) > BURN * BURN) continue;
            BlockState s = sl.getBlockState(p);
            if (!BlightBlocks.fabric(s) && !s.is(ModBlocks.BLIGHT_VEIN.get())) continue;
            sl.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            burnt++;
        }
        if (burnt > 0) {
            SceneFx.play(sl, SceneVerb.PUFF, SceneLook.PIPE_HEAT, at, (float) Math.max(0.2, BURN * 0.5 * 1.5), Math.max(1, Math.min(15, (10 + burnt * 2) / 3))); // was LARGE_SMOKE
            SceneFx.play(sl, SceneVerb.SPARKS, SceneLook.PIPE_HEAT, at, (float) Math.max(0.2, BURN * 0.5 * 1.5), Math.max(1, Math.min(15, (burnt * 2) / 3))); // was SOUL_FIRE_FLAME
            sl.playSound(null, mid, com.jams.relicforge.secret.BuildingSounds.STEAM, SoundSource.HOSTILE, 1.2f, 0.6f);
        }
    }

    // --- the flues ----------------------------------------------------------------------------------------------

    private static final Map<String, Long> RESTING = new HashMap<>();
    /** Withers held down on the grate, until when; and those whose shield lets arrows through, until when. */
    private static final Map<UUID, Long> HELD_UNTIL = new HashMap<>(), STRIPPED_UNTIL = new HashMap<>();

    /** A flue wheel turned (plenum.Halls). */
    static void flue(ServerLevel level, ValveHalls.Hall h, int i, BlockPos wheel, Player player) {
        long now = level.getGameTime();
        String key = h.id() + ":" + i;
        if (now < RESTING.getOrDefault(key, Long.MIN_VALUE)) {
            level.playSound(null, wheel, com.jams.relicforge.secret.BuildingSounds.CLANK, SoundSource.BLOCKS, 0.6f, 0.7f);
            return;
        }
        RESTING.put(key, now + FLUE_REST);
        BlockState ws = level.getBlockState(wheel);
        Direction in = ws.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)
                ? ws.getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING) : Direction.UP;
        boolean hot = (h.hotFlues(level.getSeed()) & 1 << i) != 0;
        int[] g = h.flueGauge(i);
        BlockPos gauge = new BlockPos(g[0], g[1], g[2]);
        if (!hot) {
            // A dead flue: what's sat in it comes back out at whoever turned it.
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(wheel.getX() + 0.5, wheel.getY() + 0.5, wheel.getZ() + 0.5), 0.6f, 10); // was CLOUD
            level.playSound(null, wheel, com.jams.relicforge.secret.BuildingSounds.STEAM, SoundSource.BLOCKS, 1.4f, 0.5f);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(wheel).inflate(2))) {
                if (e instanceof WitherBoss) continue;
                e.hurt(level.damageSources().hotFloor(), SCALD);
                e.push(in.getStepX() * 0.8, 0.2, in.getStepZ() * 0.8);
                e.hurtMarked = true;
            }
            return;
        }
        int band = bandNow(level, h);
        BlockState gs = level.getBlockState(gauge);
        if (gs.getBlock() instanceof MainGaugeBlock) level.setBlock(gauge, gs.setValue(MainGaugeBlock.LEVEL, Math.max(2, band)), Block.UPDATE_CLIENTS);
        // The blast: from the wall across the room.
        level.playSound(null, wheel, com.jams.relicforge.secret.BuildingSounds.STEAM, SoundSource.BLOCKS, 2.5f, 0.4f);
        level.playSound(null, wheel, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.5f, 0.5f);
        for (int d = 1; d <= ValveHalls.HALF * 2 - 1; d++) {
            double x = wheel.getX() + 0.5 + in.getStepX() * d, z = wheel.getZ() + 0.5 + in.getStepZ() * d;
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(x, wheel.getY() + 0.5, z), 0.45f, 3); // was CLOUD
        }
        int[] m = h.incineratorMiddle();
        AABB room = new AABB(m[0] - ValveHalls.HALF, h.base(), m[2] - ValveHalls.HALF, m[0] + ValveHalls.HALF + 1, h.bottom(), m[2] + ValveHalls.HALF + 1);
        for (WitherBoss w : level.getEntitiesOfClass(WitherBoss.class, room, LivingEntity::isAlive)) {
            if (w.getInvulnerableTicks() > 0) continue;
            w.hurt(level.damageSources().magic(), (float) (w.getMaxHealth() * (BLAST + BLAST_PER_BAND * band)));
            w.setDeltaMovement(in.getStepX() * 0.6, -1.2, in.getStepZ() * 0.6);
            HELD_UNTIL.put(w.getUUID(), now + HELD);
            STRIPPED_UNTIL.put(w.getUUID(), now + STRIPPED);
            SceneFx.play(level, SceneVerb.SPARKS, SceneLook.PIPE_HEAT, new Vec3(w.getX(), w.getY() + 1, w.getZ()), 1.2f, 10); // was FLAME
            if (player instanceof ServerPlayer sp) NetherEndDeeds.award(sp, "plenum/flue");
        }
        for (Player p : level.getEntitiesOfClass(Player.class, room)) {
            // In the blast's lane (a block either side of it): scalded too.
            double dx = p.getX() - (wheel.getX() + 0.5), dz = p.getZ() - (wheel.getZ() + 0.5);
            double off = in.getStepX() != 0 ? Math.abs(dz) : Math.abs(dx);
            if (off <= 1.5 && p != player) p.hurt(level.damageSources().hotFloor(), SCALD);
        }
    }

    /** A Wither blasted onto the grate stays down there a moment. */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof WitherBoss w) || !(w.level() instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        Long held = HELD_UNTIL.get(w.getUUID());
        if (held != null) {
            if (now >= held || !w.isAlive()) HELD_UNTIL.remove(w.getUUID());
            else {
                Vec3 v = w.getDeltaMovement();
                w.setDeltaMovement(v.x * 0.5, Math.min(v.y, -0.3), v.z * 0.5);
                if (now % 10 == 0) SceneFx.play(sl, SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(w.getX(), w.getY() + 1.5, w.getZ()), 0.9f, 2); // was LARGE_SMOKE
            }
        }
        // Near the Blight with nobody to fight, it sends its skulls at the Blight instead.
        if (w.tickCount % SEEK_EVERY != 0 || !w.isAlive() || w.getInvulnerableTicks() > 0 || w.getTarget() != null) return;
        BlockPos found = null;
        for (int k = 0; k < SEEK_TRIES && found == null; k++) {
            BlockPos p = w.blockPosition().offset(w.getRandom().nextInt(SEEK * 2 + 1) - SEEK, w.getRandom().nextInt(SEEK + 1) - SEEK / 2,
                    w.getRandom().nextInt(SEEK * 2 + 1) - SEEK);
            if (!sl.isLoaded(p)) continue;
            BlockState s = sl.getBlockState(p);
            if (BlightBlocks.fabric(s) || s.is(ModBlocks.BLIGHT_VEIN.get())) found = p;
        }
        if (found == null) return;
        Vec3 from = w.position().add(0, 3, 0), to = Vec3.atCenterOf(found);
        Vec3 d = to.subtract(from);
        WitherSkull skull = new WitherSkull(sl, w, d.x, d.y, d.z);
        skull.setOwner(w);
        skull.setPosRaw(from.x, from.y, from.z);
        sl.addFreshEntity(skull);
        sl.levelEvent(null, 1024, w.blockPosition(), 0);
    }

    /** While its shield is stripped, an arrow that reaches it lands anyway. */
    @SubscribeEvent
    public static void onImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof AbstractArrow arrow) || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof WitherBoss w) || !(w.level() instanceof ServerLevel sl) || !w.isPowered()) return;
        Long until = STRIPPED_UNTIL.get(w.getUUID());
        if (until == null || sl.getGameTime() >= until) return;
        float amount = (float) Math.max(2, arrow.getBaseDamage() * arrow.getDeltaMovement().length());
        w.hurt(sl.damageSources().indirectMagic(arrow, arrow.getOwner()), amount);
        arrow.discard();
        event.setImpactResult(ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
    }
}

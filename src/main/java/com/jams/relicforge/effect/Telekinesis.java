package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.control.TelekinesisRules;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.TelekinesisPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The telekinesis delivery (rf97c; numbers in core.control.TelekinesisRules). Its channel's first
 * pulse grips what the caster aims at: a creature, or a loose block torn out of the ground (it flies as
 * a falling block). While the cast is held it floats in front of them wherever they look; letting go
 * throws it along the aim, and it slams into what it hits. Clients draw the grip (client.vfx.Grip):
 * the air bending round it, grit falling off it, the ground torn where it was lifted from.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Telekinesis {
    private Telekinesis() {}

    private static final class Hold {
        final CastContext ctx;
        final Entity held;
        final double distance;
        long lastPulse;
        int age;

        Hold(CastContext ctx, Entity held, double distance, long now) {
            this.ctx = ctx;
            this.held = held;
            this.distance = distance;
            this.lastPulse = now;
        }
    }

    /** Something thrown, until it slows or hits. */
    private static final class Thrown {
        final CastContext ctx;
        final Entity entity;
        final double speed;
        int age;

        Thrown(CastContext ctx, Entity entity, double speed) {
            this.ctx = ctx;
            this.entity = entity;
            this.speed = speed;
        }
    }

    private static final Map<UUID, Hold> HOLDS = new HashMap<>();
    private static final List<Thrown> THROWN = new ArrayList<>();

    /** A pulse of the channel (Targeting.Shape.TELEKINESIS): the first grips; later ones keep the grip. */
    public static Targeting.Hit pulse(CastContext ctx) {
        LivingEntity caster = ctx.caster();
        ServerLevel level = ctx.level();
        if (ctx.fromAfar()) return Targeting.Hit.none();
        long now = level.getGameTime();
        Hold hold = HOLDS.get(caster.getUUID());
        if (hold != null && hold.held.isAlive() && !hold.held.isRemoved()) {
            hold.lastPulse = now;
            return hold.held instanceof LivingEntity l ? new Targeting.Hit(List.of(l), null, 1.0, false) : Targeting.Hit.none();
        }
        Vec3 eye = ctx.eye(), look = ctx.look();
        double range = ctx.profile().range();
        Vec3 end = Targeting.blockEnd(ctx, eye, look, range);
        List<LivingEntity> along = Targeting.alongRay(ctx, eye, end);
        for (LivingEntity t : along) {
            if (EffectPrimitives.boss(t) || t.isPassenger() || held(t)) continue;
            if (t instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (!com.jams.relicforge.support.Allies.pvp(caster, t)) continue; // rf295: PvP off means no gripping players
            grip(ctx, t, eye.distanceTo(t.getBoundingBox().getCenter()), now);
            return new Targeting.Hit(List.of(t), null, 1.0, false);
        }
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
        if (hit.getType() == HitResult.Type.BLOCK && caster instanceof Player && tearable(ctx, hit.getBlockPos())) {
            BlockPos pos = hit.getBlockPos();
            BlockState state = level.getBlockState(pos);
            level.playSound(null, pos, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1f, 0.7f);
            FallingBlockEntity block = FallingBlockEntity.fall(level, pos, state);
            block.setNoGravity(true);
            block.dropItem = true;
            block.setDeltaMovement(0, 0.25, 0);
            grip(ctx, block, eye.distanceTo(Vec3.atCenterOf(pos)), now);
        }
        return Targeting.Hit.none();
    }

    /**
     * A block the grip can tear out: not too hard, nothing stored in it, and the world allows it (rf295: the
     * claims and spawn protection a pickaxe would ask, not the mobGriefing rule, which is about mobs).
     */
    private static boolean tearable(CastContext ctx, BlockPos pos) {
        ServerLevel level = ctx.level();
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || level.getBlockEntity(pos) != null || !state.getFluidState().isEmpty()) return false;
        float hardness = state.getDestroySpeed(level, pos);
        return hardness >= 0 && hardness < TelekinesisRules.MAX_HARDNESS && com.jams.relicforge.cast.Casters.mayEdit(ctx, pos, null);
    }

    private static boolean held(Entity e) {
        for (Hold h : HOLDS.values()) if (h.held == e) return true;
        return false;
    }

    private static void grip(CastContext ctx, Entity e, double caught, long now) {
        LivingEntity caster = ctx.caster();
        Hold h = new Hold(ctx, e, TelekinesisRules.holdDistance(caught), now);
        HOLDS.put(caster.getUUID(), h);
        if (e instanceof Mob mob) mob.getNavigation().stop();
        Vec3 at = e.position();
        ctx.level().playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6f, 0.5f);
        ctx.level().playSound(null, at.x, at.y, at.z, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1f, 0.6f);
        send(e, caster, TelekinesisPacket.GRIP);
    }

    /** The caster let go of the channel (or ran dry): what they hold is thrown. */
    public static void release(LivingEntity caster) {
        Hold h = HOLDS.remove(caster.getUUID());
        if (h == null) return;
        // A grip put out by a nullification zone has nothing left to throw with (rf97e).
        if (NullZones.nullified(caster) || NullZones.nullified(h.held)) drop(h);
        else fling(h);
    }

    private static void fling(Hold h) {
        Entity e = h.held;
        if (e.isRemoved() || !e.isAlive()) return;
        LivingEntity caster = h.ctx.caster();
        double speed = TelekinesisRules.throwSpeed(h.ctx.genome().rarity().ordinal());
        Vec3 look = caster.getLookAngle();
        e.setDeltaMovement(look.scale(speed).add(0, 0.1, 0));
        e.hurtMarked = true;
        if (e instanceof FallingBlockEntity block) block.setNoGravity(false);
        THROWN.add(new Thrown(h.ctx, e, speed));
        Vec3 at = e.position();
        e.level().playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1f, 0.5f);
        send(e, caster, TelekinesisPacket.THROW);
    }

    /** The grip ends without a throw: the held thing simply drops. */
    private static void drop(Hold h) {
        if (h.held instanceof FallingBlockEntity block) block.setNoGravity(false);
        send(h.held, h.ctx.caster(), TelekinesisPacket.DROP);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (HOLDS.isEmpty() && THROWN.isEmpty())) return;
        Iterator<Hold> it = HOLDS.values().iterator();
        while (it.hasNext()) {
            Hold h = it.next();
            LivingEntity caster = h.ctx.caster();
            Entity e = h.held;
            h.age++;
            boolean casterGone = caster.isRemoved() || !caster.isAlive() || caster.level() != e.level();
            if (e.isRemoved() || !e.isAlive() || casterGone) {
                it.remove();
                if (!e.isRemoved()) drop(h);
                continue;
            }
            long now = e.level().getGameTime();
            if (now - h.lastPulse > TelekinesisRules.LOST_TICKS) {
                // A bearer stopped channelling: it throws too.
                it.remove();
                fling(h);
                continue;
            }
            if (NullZones.nullified(e)) {
                // Carried into a nullification zone, it falls out of the grip at the edge.
                it.remove();
                drop(h);
                continue;
            }
            if (e instanceof Player && h.age > TelekinesisRules.PLAYER_MAX_TICKS) {
                it.remove();
                drop(h);
                continue;
            }
            Vec3 want = caster.getEyePosition().add(caster.getLookAngle().scale(h.distance));
            Vec3 centre = e.getBoundingBox().getCenter();
            Vec3 gap = want.subtract(centre);
            double d = gap.length();
            Vec3 v = d < 1e-4 ? Vec3.ZERO : gap.scale(TelekinesisRules.steer(d) / d);
            // A little lift against gravity, so it hangs where it's held instead of sagging.
            e.setDeltaMovement(v.add(0, e.isNoGravity() ? 0 : 0.08, 0));
            e.hurtMarked = true;
            e.fallDistance = 0;
            if (e instanceof Mob mob) {
                mob.getNavigation().stop();
                mob.setTarget(null);
            }
            if (e instanceof FallingBlockEntity block) block.time = 1; // never times out or lands while held
            if (h.age % 10 == 0) send(e, caster, TelekinesisPacket.GRIP);
        }
        Iterator<Thrown> tit = THROWN.iterator();
        while (tit.hasNext()) {
            Thrown t = tit.next();
            Entity e = t.entity;
            t.age++;
            if (e.isRemoved() || !e.isAlive() || t.age > TelekinesisRules.THROWN_TICKS) {
                tit.remove();
                continue;
            }
            double speed = e.getDeltaMovement().length();
            ServerLevel level = (ServerLevel) e.level();
            // What it hits on the way: a creature in its path takes the blow.
            AABB box = e.getBoundingBox().expandTowards(e.getDeltaMovement()).inflate(0.2);
            LivingEntity struck = null;
            for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, box, o -> o != e && o != t.ctx.caster() && o.isAlive()
                    && Targeting.isValidTarget(t.ctx, o))) {
                struck = o;
                break;
            }
            boolean wall = e.horizontalCollision || (e.verticalCollision && e.getDeltaMovement().y < 0 && t.age > 2) || e.onGround() && t.age > 2;
            if (struck == null && !wall) {
                if (speed < TelekinesisRules.SLAM_SPEED && t.age > 4) tit.remove();
                continue;
            }
            tit.remove();
            // rf295: a thrown block settles where it lands, so a protected spot gets the item instead.
            if (e instanceof FallingBlockEntity block && !com.jams.relicforge.cast.Casters.mayEdit(t.ctx, block.blockPosition(), block.getBlockState())) {
                block.spawnAtLocation(block.getBlockState().getBlock());
                block.discard();
            }
            double share = TelekinesisRules.slam(Math.max(speed, t.age < 3 ? t.speed : 0), t.speed);
            if (share <= 0) continue;
            double dmg = t.ctx.profile().damage() * share * t.ctx.intensity();
            if (struck != null) AfflictionService.damage(t.ctx, struck, dmg);
            if (e instanceof LivingEntity l && l != t.ctx.caster()) AfflictionService.damage(t.ctx, l, dmg * (struck == null ? 1 : 0.5));
            Vec3 at = e.position();
            Visuals.impact(t.ctx, at, e.getDeltaMovement(), 1.5);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.4f, 1.6f);
        }
    }

    private static void send(Entity e, LivingEntity caster, int mode) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e),
                new TelekinesisPacket(e.getId(), caster.getId(), mode, e instanceof FallingBlockEntity));
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        HOLDS.clear();
        THROWN.clear();
    }
}

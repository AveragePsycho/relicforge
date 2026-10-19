package com.jams.relicforge.effect;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.control.NullRules;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Nullification zones (rf97e), server side: where they stand, no relic works. The cast paths ask
 * {@link #nullified} before anything fires (EffectRunner, CastingService, BearerService, relic
 * projectiles, a telekinetic grip). The stones themselves are drawn by client.vfx.NullStones from
 * {@link VfxPacket.Kind#NULL_ZONE}, re-sent every so often for anyone who walks up late. Some creatures blank the
 * ground round them too while they live ({@link Holder}: ring two's Censors), a sphere that goes where they go; that
 * part is answered on both sides, so a player's own movement boons hear of it (client.vfx.NullStones asks {@link #held}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class NullZones {
    private NullZones() {}

    private static final class Zone {
        final ResourceKey<Level> dimension;
        final Vec3 center;
        final double radius;
        final int life;
        final RelicGenome genome;
        int age;

        Zone(ResourceKey<Level> dimension, Vec3 center, double radius, int life, RelicGenome genome) {
            this.dimension = dimension;
            this.center = center;
            this.radius = radius;
            this.life = life;
            this.genome = genome;
        }
    }

    private static final List<Zone> ZONES = new ArrayList<>();

    /** A creature that blanks a sphere round itself while it lives: no relic works within {@link #nullRadius} of {@link #nullCenter}. */
    public interface Holder {
        double nullRadius();

        Vec3 nullCenter();
    }

    /** The widest a {@link Holder}'s sphere may be (how far round a point to look for one). */
    public static final double HELD_REACH = 16;

    /** Is {@code at} within a live {@link Holder}'s sphere? (Either side.) */
    public static boolean held(Level level, Vec3 at) {
        AABB box = new AABB(at, at).inflate(HELD_REACH);
        for (Entity e : level.getEntities((Entity) null, box, e -> e instanceof Holder && e.isAlive())) {
            Holder h = (Holder) e;
            double r = Math.min(HELD_REACH, h.nullRadius());
            if (r > 0 && h.nullCenter().distanceToSqr(at) <= r * r) return true;
        }
        return false;
    }

    /** Raises a zone at {@code point}. The same relic casting again near its own zone renews it rather than stacking rings. */
    public static void open(CastContext ctx, Vec3 point, double radius, int ticks) {
        ServerLevel level = ctx.level();
        for (Zone z : ZONES) {
            if (z.dimension == level.dimension() && z.genome.seed() == ctx.genome().seed() && z.center.distanceTo(point) < 1.5) {
                z.age = Math.min(z.age, NullRules.RISE_TICKS); // keep standing; the crumble restarts from the new end
                send(level, z);
                return;
            }
        }
        Zone z = new Zone(level.dimension(), point, Math.max(1.5, radius), ticks, ctx.genome());
        ZONES.add(z);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.DEEPSLATE_BREAK, SoundSource.PLAYERS, 1.2f, 0.5f);
        level.playSound(null, point.x, point.y, point.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.8f, 0.6f);
        send(level, z);
    }

    /** Does a relic fail here? */
    public static boolean nullified(Level level, Vec3 at) {
        if (level.isClientSide()) return false;
        if (held(level, at)) return true;
        if (ZONES.isEmpty()) return false;
        for (Zone z : ZONES) {
            if (z.dimension == level.dimension()
                    && NullRules.inside(at.x - z.center.x, at.y - z.center.y, at.z - z.center.z, z.radius)) return true;
        }
        return false;
    }

    public static boolean nullified(Entity e) {
        return nullified(e.level(), e.position());
    }

    /** rf289: under Silenced (the Night Manager's Do Not Disturb): its relics don't answer. */
    public static boolean silenced(Entity e) {
        return e instanceof net.minecraft.world.entity.LivingEntity l && l.hasEffect(com.jams.relicforge.registry.ModEffects.SILENCED.get());
    }

    /** A cast that came to nothing: a dry click and a puff of dust at the hand. */
    public static void fizzle(ServerLevel level, Vec3 at) {
        Visuals.tinted(level, 0xB0A890, com.jams.relicforge.core.visual.PowerCue.FIZZLE, at, at, 0, 0);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4f, 1.6f);
    }

    private static void send(ServerLevel level, Zone z) {
        // b carries (age, life): the client rises and crumbles the ring on the same clock.
        Visuals.send(level, VfxPacket.Kind.NULL_ZONE, z.genome, z.center, new Vec3(z.age, z.life, 0), (float) z.radius, 0);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ZONES.isEmpty()) return;
        Iterator<Zone> it = ZONES.iterator();
        while (it.hasNext()) {
            Zone z = it.next();
            ServerLevel level = event.getServer().getLevel(z.dimension);
            if (level == null || ++z.age >= z.life) {
                if (level != null) level.playSound(null, z.center.x, z.center.y, z.center.z, SoundEvents.DEEPSLATE_BRICKS_BREAK,
                        SoundSource.PLAYERS, 1.0f, 0.6f);
                it.remove();
                continue;
            }
            if (z.age % NullRules.RESEND_TICKS == 0) send(level, z);
            if (z.age == z.life - NullRules.CRUMBLE_TICKS) {
                level.playSound(null, z.center.x, z.center.y, z.center.z, SoundEvents.DEEPSLATE_TILES_BREAK, SoundSource.PLAYERS, 1.1f, 0.5f);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ZONES.clear();
    }
}

package com.jams.relicforge.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.network.BlightStrikePacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The big, telegraphed attacks of Sovereigns and Wardens (part 2, step 2), kept apart from who throws them:
 * <ul>
 *   <li>{@link #strike}: the ground marked (a hex of light), then spines burst up there.</li>
 *   <li>{@link #wave}: a ring running out across the ground; jump it.</li>
 *   <li>{@link #listen}: the Hollow aspect's "Listening": the lights go out and every sound you make (moving
 *       without crouching) draws a strike to where you stood.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BlightSetPieces {
    private BlightSetPieces() {}

    private record Strike(ServerLevel level, Mob source, Vec3 at, double radius, float damage, long lands, int colour) {}

    private static final class Wave {
        final ServerLevel level;
        final Mob source;
        final Vec3 at;
        final double speed, reach;
        final float damage;
        final long start;
        final Set<UUID> hit = new HashSet<>();

        Wave(ServerLevel level, Mob source, Vec3 at, double speed, double reach, float damage, long start) {
            this.level = level;
            this.source = source;
            this.at = at;
            this.speed = speed;
            this.reach = reach;
            this.damage = damage;
            this.start = start;
        }
    }

    private static final class Listening {
        final ServerLevel level;
        final Vec3 at;
        final double radius;
        final long ends;
        final float damage;
        final int colour;
        final Map<UUID, Vec3> heard = new HashMap<>();
        final Map<UUID, Long> next = new HashMap<>();

        Listening(ServerLevel level, Vec3 at, double radius, long ends, float damage, int colour) {
            this.level = level;
            this.at = at;
            this.radius = radius;
            this.ends = ends;
            this.damage = damage;
            this.colour = colour;
        }
    }

    private static final List<Strike> STRIKES = new ArrayList<>();
    private static final List<Wave> WAVES = new ArrayList<>();
    private static final Map<Mob, Listening> LISTENING = new WeakHashMap<>();

    /** Marks the ground at {@code at} and strikes it {@code delay} ticks later. */
    public static void strike(ServerLevel level, Mob source, Vec3 at, double radius, float damage, int delay, int colour) {
        STRIKES.add(new Strike(level, source, at, radius, damage, level.getGameTime() + delay, colour));
        send(source, new BlightStrikePacket(BlightStrikePacket.MARK, source.getId(), -1, at.x, at.y, at.z, colour, delay, (float) radius));
    }

    /** Sends a ring out across the ground from {@code at}, {@code speed} blocks a tick, as far as {@code reach}. */
    public static void wave(ServerLevel level, Mob source, Vec3 at, double speed, double reach, float damage, int colour) {
        WAVES.add(new Wave(level, source, at, speed, reach, damage, level.getGameTime()));
        send(source, new BlightStrikePacket(BlightStrikePacket.WAVE, source.getId(), -1, at.x, at.y, at.z, colour,
                (int) Math.ceil(reach / speed), (float) speed));
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.5f, 0.5f);
    }

    /** {@code source} goes still and listens for {@code ticks}: within {@code radius} the lights go out, and sound draws strikes. */
    public static void listen(ServerLevel level, Mob source, Vec3 at, double radius, int ticks, float damage, int colour) {
        LISTENING.put(source, new Listening(level, at, radius, level.getGameTime() + ticks, damage, colour));
        level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_LISTENING_ANGRY, SoundSource.HOSTILE, 2.5f, 0.6f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2f, 0.5f);
        for (ServerPlayer p : players(level, at, radius)) p.displayClientMessage(net.minecraft.network.chat.Component.translatable("blight.relicforge.listening"), true);
    }

    public static boolean listening(Mob source) {
        Listening l = LISTENING.get(source);
        return l != null && l.level.getGameTime() < l.ends;
    }

    /** It heard something it didn't like (its heart was struck): the Listening ends. */
    public static void stopListening(Mob source) {
        Listening l = LISTENING.remove(source);
        if (l == null) return;
        for (ServerPlayer p : players(l.level, l.at, l.radius)) p.removeEffect(MobEffects.DARKNESS);
    }

    private static List<ServerPlayer> players(ServerLevel level, Vec3 at, double radius) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && !p.isCreative() && p.position().distanceToSqr(at) <= radius * radius) out.add(p);
        }
        return out;
    }

    private static void send(Mob source, BlightStrikePacket p) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> source), p);
    }

    /** Who a blow from {@code source} can land on: not the Blight, not players out of the game. */
    static boolean victim(Mob source, LivingEntity v) {
        if (v == source || !v.isAlive() || HiveMind.kin(v)) return false;
        return !(v instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!STRIKES.isEmpty()) strikes();
        if (!WAVES.isEmpty()) waves();
        if (!LISTENING.isEmpty()) listens();
    }

    private static void strikes() {
        Iterator<Strike> it = STRIKES.iterator();
        List<Strike> due = new ArrayList<>();
        while (it.hasNext()) {
            Strike s = it.next();
            if (!s.source.isAlive()) {
                it.remove();
                continue;
            }
            if (s.level.getGameTime() < s.lands) continue;
            it.remove();
            due.add(s);
        }
        for (Strike s : due) {
            double r = s.radius;
            for (LivingEntity v : s.level.getEntitiesOfClass(LivingEntity.class, new AABB(s.at, s.at).inflate(r, 3, r), v -> victim(s.source, v))) {
                Vec3 d = v.position().subtract(s.at);
                if (d.x * d.x + d.z * d.z > r * r || d.y < -1.5 || d.y > 2.5) continue;
                if (v.hurt(s.source.damageSources().mobAttack(s.source), s.damage)) {
                    v.setDeltaMovement(v.getDeltaMovement().add(0, 0.7, 0));
                    v.hurtMarked = true;
                }
            }
            send(s.source, new BlightStrikePacket(BlightStrikePacket.SPIKE, s.source.getId(), -1, s.at.x, s.at.y, s.at.z, s.colour, 16, (float) r));
            s.level.playSound(null, s.at.x, s.at.y, s.at.z, SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 1.5f, 0.6f);
            s.level.playSound(null, s.at.x, s.at.y, s.at.z, SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.HOSTILE, 1.5f, 0.5f);
        }
    }

    private static void waves() {
        Iterator<Wave> it = WAVES.iterator();
        while (it.hasNext()) {
            Wave w = it.next();
            double r = (w.level.getGameTime() - w.start) * w.speed;
            if (!w.source.isAlive() || r > w.reach + 1) {
                it.remove();
                continue;
            }
            for (LivingEntity v : w.level.getEntitiesOfClass(LivingEntity.class, new AABB(w.at, w.at).inflate(r + 1, 3, r + 1), v -> victim(w.source, v))) {
                if (w.hit.contains(v.getUUID())) continue;
                Vec3 d = v.position().subtract(w.at);
                double h = Math.sqrt(d.x * d.x + d.z * d.z);
                if (Math.abs(h - r) > 0.9 || Math.abs(d.y) > 1.6) continue;
                // Jumped clear of it: off the ground and a little above it.
                if (!v.onGround() && d.y > 0.45) continue;
                w.hit.add(v.getUUID());
                if (v.hurt(w.source.damageSources().mobAttack(w.source), w.damage)) {
                    Vec3 away = new Vec3(d.x, 0, d.z).normalize();
                    v.setDeltaMovement(v.getDeltaMovement().add(away.x * 0.8, 0.45, away.z * 0.8));
                    v.hurtMarked = true;
                }
            }
        }
    }

    private static void listens() {
        Iterator<Map.Entry<Mob, Listening>> it = LISTENING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Mob, Listening> e = it.next();
            Mob source = e.getKey();
            Listening l = e.getValue();
            long now = l.level.getGameTime();
            if (!source.isAlive() || now >= l.ends) {
                it.remove();
                continue;
            }
            if (now % 20 == 0) l.level.playSound(null, l.at.x, l.at.y, l.at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 2f, 0.5f);
            if (now % 4 != 0) continue;
            for (ServerPlayer p : players(l.level, l.at, l.radius)) {
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false));
                Vec3 was = l.heard.put(p.getUUID(), p.position());
                if (was == null) continue;
                double moved = Math.hypot(p.getX() - was.x, p.getZ() - was.z);
                boolean loud = p.isSprinting() || (!p.isCrouching() && moved > Sovereign.QUIET) || Math.abs(p.getY() - was.y) > 0.9;
                if (!loud || now < l.next.getOrDefault(p.getUUID(), 0L)) continue;
                l.next.put(p.getUUID(), now + Sovereign.STRIKE_EACH);
                l.level.playSound(null, source.getX(), source.getY(), source.getZ(), SoundEvents.SCULK_CLICKING, SoundSource.HOSTILE, 2f, 0.5f);
                strike(l.level, source, p.position(), Sovereign.STRIKE_RADIUS, l.damage, Sovereign.STRIKE_CHARGE, l.colour);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        STRIKES.clear();
        WAVES.clear();
        LISTENING.clear();
    }
}

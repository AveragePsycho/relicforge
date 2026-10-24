package com.jams.relicforge.rune;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.BearerEvents;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.visual.RiftShape;
import com.jams.relicforge.entity.Doppelganger;
import com.jams.relicforge.juice.Juice;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.RiftPacket;
import com.jams.relicforge.rank.Doppelgangers;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Transcendence Trial (design 6A; Jams: "a rift in the air being torn open, showing a starry void", not a sky smash):
 * at the top of the Ladder a platform is laid, a rift tears open in the air above it, and the seed relic's Reflection
 * steps out: a double of its bearer in white-gold light, in their armour, casting the seed relic itself. The bearer must
 * stand on the platform; anyone may help. It reads the fight like every boss (fight.BossFights). Beaten, the Engine pays
 * out (rune.Transcendences); the bearer gone too long, off the platform too long, or the time run out, the Trial is lost.
 * No line of text: the rift, the double and the banners are the whole of it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Reflections {
    private Reflections() {}

    /** The platform's radius, how long the rift tears before the Reflection steps out, and the longest Trial (ticks). */
    static final int PLATFORM_R = 7, TEAR = 70, LIMIT = 20 * 60 * 12;
    /** Ticks the bearer may be off the platform, or off the server, before the Trial is lost. */
    static final int AWAY = 20 * 30, GONE = 20 * 60;
    /** Its health: the bearer's times this, half as much again for each other fighter on the platform. */
    static final double HEALTH = 12, PER_FIGHTER = 0.5, ATTACK = 8;
    /** Ticks between its blinks (a shimmer where it will be, then there). */
    static final int BLINK = 160, BLINK_TELL = 16;

    private static final class Trial {
        final ResourceKey<Level> dim;
        final BlockPos engine;
        final Direction face;
        final BlockPos top;
        final UUID bearer;
        final ItemStack seed;
        final long began;
        UUID spirit;
        long away, gone, nextBlink;
        Vec3 blinkTo;

        Trial(ResourceKey<Level> dim, BlockPos engine, Direction face, BlockPos top, UUID bearer, ItemStack seed, long began) {
            this.dim = dim;
            this.engine = engine;
            this.face = face;
            this.top = top;
            this.bearer = bearer;
            this.seed = seed;
            this.began = began;
        }

        Vec3 floor() {
            return new Vec3(top.getX() + 0.5, top.getY() + 2, top.getZ() + 0.5);
        }

        /** The rift hangs over the platform's north side, facing its middle. */
        Vec3 rift() {
            return new Vec3(top.getX() + 0.5, top.getY() + 2.2 + RiftShape.HALF_HEIGHT, top.getZ() + 0.5 - 3.5);
        }
    }

    /** By the Engine keystone's works id. */
    private static final Map<Long, Trial> TRIALS = new ConcurrentHashMap<>();

    /** Whether {@code id} is a Reflection in a Trial now (Doppelganger.tick: a foe nobody's fighting fades). */
    public static boolean known(UUID id) {
        for (Trial t : TRIALS.values()) if (id.equals(t.spirit)) return true;
        return false;
    }

    /** Whether the Engine {@code id}'s Trial is open. */
    static boolean open(ServerLevel level, long id) {
        return TRIALS.containsKey(id);
    }

    /** The Climb reached the top: lay the platform, and the rift begins to tear. */
    static void begin(ServerLevel level, long id, BlockPos engine, Direction face, BlockPos top, ItemStack seed, UUID bearer) {
        if (bearer == null) return;
        close(level, id);
        Trial t = new Trial(level.dimension(), engine.immutable(), face, top.immutable(), bearer, seed, level.getGameTime());
        TRIALS.put(id, t);
        platform(level, top.above());
        level.playSound(null, top, SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 4f, 0.5f);
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().distSqr(top) > 192 * 192) continue;
            Juice.banner(p, seed.getHoverName().copy(), Component.translatable("works.relicforge.transcend.trial"), Transcendences.RGB, "warn");
        }
    }

    /** The Trial is over without an end (its seed taken down): the rift closes, the Reflection goes back in. */
    static void close(ServerLevel level, long id) {
        Trial t = TRIALS.remove(id);
        if (t != null && t.spirit != null && level.getEntity(t.spirit) instanceof Doppelganger d) Doppelgangers.fade(d);
    }

    /** A disc of pale stone over the Ladder's top, laid only where there's air. */
    private static void platform(ServerLevel level, BlockPos at) {
        int r = PLATFORM_R;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d > r + 0.3) continue;
                BlockPos p = at.offset(dx, 0, dz);
                if (!level.isEmptyBlock(p)) continue;
                level.setBlockAndUpdate(p, d > r - 0.8 ? Blocks.QUARTZ_BRICKS.defaultBlockState() : Blocks.CALCITE.defaultBlockState());
            }
        }
    }

    // --- the fight ----------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TRIALS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (Iterator<Map.Entry<Long, Trial>> it = TRIALS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, Trial> e = it.next();
            Trial t = e.getValue();
            ServerLevel level = server.getLevel(t.dim);
            if (level == null) {
                it.remove();
                continue;
            }
            long now = level.getGameTime(), age = now - t.began;
            Vec3 rift = t.rift();
            if (age % 20 == 0) {
                ModNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(() -> t.dim),
                        new RiftPacket(e.getKey(), rift.x, rift.y, rift.z, 0f, (int) age, 60));
            }
            String end = step(level, e.getKey(), t, now, age);
            if (end == null) continue;
            it.remove();
            boolean won = end.equals("won");
            if (!won && t.spirit != null && level.getEntity(t.spirit) instanceof Doppelganger d) Doppelgangers.fade(d);
            Transcendences.ended(level, t.engine, t.face, won);
            for (ServerPlayer p : level.players()) {
                if (p.blockPosition().distSqr(t.top) > 192 * 192) continue;
                if (won) Juice.banner(p, t.seed.getHoverName().copy(), Component.translatable("works.relicforge.transcend.reflection_broken"), Transcendences.RGB, null);
                else Juice.sound(p, "refuse", 1f, 0.5f);
            }
            level.playSound(null, t.top, won ? SoundEvents.BEACON_POWER_SELECT : SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 4f, 0.5f);
        }
    }

    /** One tick of a Trial: null while it goes on, else "won" or "lost". */
    private static String step(ServerLevel level, long id, Trial t, long now, long age) {
        if (age > LIMIT) return "lost";
        ServerPlayer bearer = level.getServer().getPlayerList().getPlayer(t.bearer);
        t.gone = bearer == null ? t.gone + 1 : 0;
        if (t.gone > GONE) return "lost";
        Vec3 floor = t.floor();
        boolean onIt = bearer != null && bearer.level() == level && bearer.isAlive() && on(bearer, floor);
        t.away = onIt || age < TEAR ? 0 : t.away + 1;
        if (t.away > AWAY) return "lost";

        if (t.spirit == null) {
            if (age % 4 == 0) {
                Vec3 r = t.rift();
                level.sendParticles(ParticleTypes.END_ROD, r.x, r.y, r.z, 6, 0.3, RiftShape.HALF_HEIGHT * 0.6, 0.1, 0.02);
            }
            if (age < TEAR || bearer == null) return null;
            Doppelganger d = spawn(level, t, bearer);
            if (d == null) return "lost";
            t.spirit = d.getUUID();
            t.nextBlink = now + BLINK;
            return null;
        }
        if (!(level.getEntity(t.spirit) instanceof Doppelganger d)) {
            // Not loaded, or gone some way other than being beaten (it never leaves the platform): wait for it.
            return null;
        }
        if (!d.isAlive()) return "won";
        if (d.getY() < t.top.getY() - 4 || d.position().distanceToSqr(floor) > (PLATFORM_R + 6) * (PLATFORM_R + 6)) {
            d.teleportTo(floor.x, floor.y, floor.z);
        }
        if (age % 10 == 0) {
            ServerPlayer target = onIt ? bearer : nearestOn(level, floor);
            if (target != null) d.setTarget(target);
        }
        if (age % 6 == 0) level.sendParticles(ParticleTypes.END_ROD, d.getX(), d.getY() + 1, d.getZ(), 2, 0.3, 0.6, 0.3, 0.01);
        blink(level, t, d, now);
        return null;
    }

    private static boolean on(ServerPlayer p, Vec3 floor) {
        return Math.hypot(p.getX() - floor.x, p.getZ() - floor.z) <= PLATFORM_R + 1.5 && p.getY() > floor.y - 3 && p.getY() < floor.y + 12;
    }

    private static ServerPlayer nearestOn(ServerLevel level, Vec3 floor) {
        ServerPlayer best = null;
        double bd = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator() || !on(p, floor)) continue;
            double d = p.position().distanceToSqr(floor);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    /** The Reflection steps out of the rift: the bearer's double in white-gold light, their armour, the seed in its hands. */
    private static Doppelganger spawn(ServerLevel level, Trial t, ServerPlayer bearer) {
        Doppelganger d = ModEntities.DOPPELGANGER.get().create(level);
        if (d == null) return null;
        Vec3 r = t.rift();
        d.moveTo(r.x, t.floor().y, r.z + 0.6, 0, 0);
        d.bind(bearer, LIMIT + 400, 1.0);
        d.makeSpirit(Transcendences.RGB, true);
        for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND}) {
            d.setItemSlot(s, bearer.getItemBySlot(s).copy());
        }
        int fighters = 0;
        for (ServerPlayer p : level.players()) if (on(p, t.floor())) fighters++;
        double health = bearer.getMaxHealth() * HEALTH * (1 + PER_FIGHTER * Math.max(0, fighters - 1));
        AttributeInstance hp = d.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(health);
        d.setHealth((float) health);
        AttributeInstance atk = d.getAttribute(Attributes.ATTACK_DAMAGE);
        if (atk != null) atk.setBaseValue(ATTACK);
        AttributeInstance kb = d.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.setBaseValue(0.6);
        d.setCustomName(t.seed.getHoverName().copy());
        level.addFreshEntity(d);
        RelicBearer.get(d).ifPresent(b -> {
            b.markRolled();
            b.add(t.seed.copy());
            BearerEvents.armed(d, b);
        });
        level.sendParticles(ParticleTypes.END_ROD, d.getX(), d.getY() + 1, d.getZ(), 80, 0.4, 1, 0.4, 0.15);
        level.playSound(null, d.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.HOSTILE, 3f, 0.6f);
        level.playSound(null, d.blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 1.5f, 1.4f);
        return d;
    }

    /** Now and then it shimmers where it's going (behind whoever it fights), and a moment later it's there. */
    private static void blink(ServerLevel level, Trial t, Doppelganger d, long now) {
        if (t.blinkTo != null) {
            if (now < t.nextBlink) {
                level.sendParticles(ParticleTypes.END_ROD, t.blinkTo.x, t.blinkTo.y + 1, t.blinkTo.z, 3, 0.2, 0.5, 0.2, 0.0);
                return;
            }
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, d.getX(), d.getY() + 1, d.getZ(), 30, 0.3, 0.6, 0.3, 0.05);
            d.teleportTo(t.blinkTo.x, t.blinkTo.y, t.blinkTo.z);
            level.playSound(null, d.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.4f, 1.3f);
            t.blinkTo = null;
            t.nextBlink = now + BLINK;
            return;
        }
        if (now < t.nextBlink || d.getTarget() == null) return;
        var target = d.getTarget();
        Vec3 back = target.getLookAngle().multiply(1, 0, 1);
        back = back.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : back.normalize();
        Vec3 to = target.position().subtract(back.scale(2.2));
        Vec3 floor = t.floor();
        if (Math.hypot(to.x - floor.x, to.z - floor.z) > PLATFORM_R) to = new Vec3(floor.x, floor.y, floor.z);
        t.blinkTo = new Vec3(to.x, Math.max(to.y, floor.y), to.z);
        t.nextBlink = now + BLINK_TELL;
        level.playSound(null, BlockPos.containing(t.blinkTo), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 2f, 0.6f);
    }
}

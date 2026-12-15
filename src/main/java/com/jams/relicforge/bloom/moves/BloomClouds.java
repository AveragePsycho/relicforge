package com.jams.relicforge.bloom.moves;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bloom.BloomKin;
import com.jams.relicforge.bloom.BloomSpores;
import com.jams.relicforge.core.bloom.BloomMoveRules;
import com.jams.relicforge.network.BloomCloudPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * The clouds the Bloom's moves leave (Cap Breath, Sac Toss, Smokestack's plume and haze, Pod Volley, Hiss, Last Breath,
 * Retch's puddle), and the relic versions' clouds. Each hangs a while; once a second it does what it does to whoever is
 * inside (a Bloom cloud breathes Bloom into them through {@link BloomSpores#second}; a relic's lands its payloads), and
 * every client draws it (client.bloom.BloomCloudsClient), with a thick fog for whoever stands inside.
 *
 * <p>Calm pace (design rules): one cloud per {@link BloomMoveRules#CLOUD_SPACING} blocks at once. A new cloud that close to
 * a live one of its kind feeds that one (it lasts longer, spreads a little) instead of stacking.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BloomClouds {
    private BloomClouds() {}

    /** What a cloud is: the breath of spores, a slick on the floor, a stack's tall plume, a haze lying down a street. */
    public enum Kind { SPORE, PUDDLE, PLUME, HAZE }

    static final int MAX_PER_LEVEL = 96;
    static final double SYNC_RANGE = 128;

    public static final class Cloud {
        final int id;
        public final Kind kind;
        Vec3 centre;
        double radius, height;
        int ticks;
        final float strength;
        final boolean ashen;
        /** A player's relic cloud: whose, and what it lands each second on a creature inside (its payloads). */
        @Nullable
        final UUID owner;
        @Nullable
        final Consumer<LivingEntity> payload;
        int age;

        Cloud(int id, Kind kind, Vec3 centre, double radius, double height, int ticks, float strength, boolean ashen,
              @Nullable UUID owner, @Nullable Consumer<LivingEntity> payload) {
            this.id = id;
            this.kind = kind;
            this.centre = centre;
            this.radius = radius;
            this.height = height;
            this.ticks = ticks;
            this.strength = strength;
            this.ashen = ashen;
            this.owner = owner;
            this.payload = payload;
        }

        public boolean inside(Vec3 p) {
            double dx = p.x - centre.x, dz = p.z - centre.z;
            return dx * dx + dz * dz <= radius * radius && p.y >= centre.y - 0.5 && p.y <= centre.y + height;
        }
    }

    private static final Map<ServerLevel, List<Cloud>> CLOUDS = new WeakHashMap<>();
    private static int nextId = 1;

    /** A Bloom cloud (it breathes Bloom into whoever is inside). */
    public static Cloud bloom(ServerLevel level, Kind kind, Vec3 at, double radius, double height, int seconds, float strength, boolean ashen) {
        return add(level, kind, at, radius, height, seconds * 20, strength, ashen, null, null);
    }

    /** A relic's cloud: {@code payload} lands on each creature inside (never its owner) once a second. */
    public static Cloud relic(ServerLevel level, Kind kind, Vec3 at, double radius, double height, int seconds, boolean ashen,
                              LivingEntity owner, Consumer<LivingEntity> payload) {
        return add(level, kind, at, radius, height, seconds * 20, 1f, ashen, owner.getUUID(), payload);
    }

    private static Cloud add(ServerLevel level, Kind kind, Vec3 at, double radius, double height, int ticks, float strength,
                             boolean ashen, @Nullable UUID owner, @Nullable Consumer<LivingEntity> payload) {
        List<Cloud> l = CLOUDS.computeIfAbsent(level, k -> new ArrayList<>());
        if (kind != Kind.PLUME) {
            for (Cloud c : l) {
                if (c.kind != kind || !java.util.Objects.equals(c.owner, owner)) continue;
                if (c.centre.distanceToSqr(at) > BloomMoveRules.CLOUD_SPACING * BloomMoveRules.CLOUD_SPACING) continue;
                // Feeds the one already there.
                c.ticks = Math.max(c.ticks, ticks);
                c.radius = Math.min(Math.max(c.radius, radius) + 0.5, Math.max(c.radius, radius) * 1.25);
                c.height = Math.max(c.height, height);
                sync(level, c);
                return c;
            }
        }
        if (l.size() >= MAX_PER_LEVEL) gone(level, l.remove(0));
        Cloud c = new Cloud(nextId++, kind, at, radius, height, ticks, strength, ashen, owner, payload);
        l.add(c);
        sync(level, c);
        return c;
    }

    /** Whether {@code p} is inside any cloud that thins sight (spore or haze). */
    public static boolean blinding(ServerLevel level, Vec3 p) {
        List<Cloud> l = CLOUDS.get(level);
        if (l == null) return false;
        for (Cloud c : l) if ((c.kind == Kind.SPORE || c.kind == Kind.HAZE) && c.inside(p)) return true;
        return false;
    }

    /** Clears every cloud whose centre is within {@code r} of {@code at} (fire burns spores off). */
    public static void burn(ServerLevel level, Vec3 at, double r) {
        List<Cloud> l = CLOUDS.get(level);
        if (l == null) return;
        for (Iterator<Cloud> it = l.iterator(); it.hasNext(); ) {
            Cloud c = it.next();
            if (c.centre.distanceToSqr(at) <= (r + c.radius) * (r + c.radius)) {
                it.remove();
                gone(level, c);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        List<Cloud> l = CLOUDS.get(level);
        if (l == null || l.isEmpty()) return;
        for (Iterator<Cloud> it = l.iterator(); it.hasNext(); ) {
            Cloud c = it.next();
            c.age++;
            if (c.age % 20 == 0) {
                if (c.kind != Kind.PLUME && fireIn(level, c)) {
                    it.remove();
                    gone(level, c);
                    level.playSound(null, c.centre.x, c.centre.y, c.centre.z, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH,
                            net.minecraft.sounds.SoundSource.BLOCKS, 0.8f, 1.4f);
                    continue;
                }
                second(level, c);
            }
            if (--c.ticks <= 0) {
                it.remove();
                gone(level, c);
            }
        }
    }

    /** Fire in a cloud (a lit block, something burning inside) burns its spores off. */
    private static boolean fireIn(ServerLevel level, Cloud c) {
        int r = (int) Math.ceil(c.radius);
        net.minecraft.core.BlockPos.MutableBlockPos m = new net.minecraft.core.BlockPos.MutableBlockPos();
        int y0 = (int) Math.floor(c.centre.y) - 1, y1 = (int) Math.floor(c.centre.y + Math.min(c.height, 3));
        for (int y = y0; y <= y1; y++)
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dz * dz > r * r) continue;
                    m.set(c.centre.x + dx, y, c.centre.z + dz);
                    if (level.getBlockState(m).is(net.minecraft.tags.BlockTags.FIRE)) return true;
                }
        AABB box = new AABB(c.centre.x - c.radius, c.centre.y - 0.5, c.centre.z - c.radius, c.centre.x + c.radius, c.centre.y + c.height,
                c.centre.z + c.radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isOnFire)) if (c.inside(e.position())) return true;
        return false;
    }

    /** One second of a cloud. */
    private static void second(ServerLevel level, Cloud c) {
        // Thins over its last three seconds.
        float s = c.strength * Math.min(1f, c.ticks / 60f);
        AABB box = new AABB(c.centre.x - c.radius, c.centre.y - 0.5, c.centre.z - c.radius, c.centre.x + c.radius, c.centre.y + c.height,
                c.centre.z + c.radius);
        if (c.owner == null) {
            switch (c.kind) {
                case SPORE, HAZE -> BloomSpores.second(level, c.centre.add(0, Math.min(1.2, c.height / 2), 0), c.radius,
                        c.kind == Kind.HAZE ? s * 0.3f : s);
                case PUDDLE -> {
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
                        if (BloomKin.spares(e) || !c.inside(e.position())) continue;
                        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, false, false, true));
                    }
                    BloomSpores.second(level, c.centre.add(0, 0.5, 0), c.radius + 0.5, s * 0.5f);
                }
                case PLUME -> {}
            }
            return;
        }
        // A relic cloud: its payloads on creatures inside, and they lose sight of its owner.
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (e.getUUID().equals(c.owner) || !c.inside(e.position())) continue;
            if (c.payload != null) c.payload.accept(e);
            if (e instanceof Mob m && m.getTarget() != null && m.getTarget().getUUID().equals(c.owner)) m.setTarget(null);
        }
    }

    private static void sync(ServerLevel level, Cloud c) {
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(c.centre.x, c.centre.y, c.centre.z,
                SYNC_RANGE, level.dimension())), packet(c));
    }

    private static BloomCloudPacket packet(Cloud c) {
        return new BloomCloudPacket(true, c.id, (byte) c.kind.ordinal(), c.centre.x, c.centre.y, c.centre.z, (float) c.radius,
                (float) c.height, c.ticks, c.ashen);
    }

    private static void gone(ServerLevel level, Cloud c) {
        ModNetwork.CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension), BloomCloudPacket.gone(c.id));
    }

    /** A player arriving sees the clouds already hanging. */
    private static void catchUp(ServerPlayer p) {
        if (!(p.level() instanceof ServerLevel level)) return;
        List<Cloud> l = CLOUDS.get(level);
        if (l == null) return;
        for (Cloud c : l) {
            if (c.centre.distanceToSqr(p.position()) <= SYNC_RANGE * SYNC_RANGE)
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), packet(c));
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) catchUp(p);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) catchUp(p);
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel l) CLOUDS.remove(l);
    }
}

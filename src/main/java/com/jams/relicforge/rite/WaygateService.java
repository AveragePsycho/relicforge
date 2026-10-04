package com.jams.relicforge.rite;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.WaygateRite;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The waygate rite in play (core.rite.WaygateRite, rf63): each player has at most one pair of gates.
 * The first cast opens a gate where they aim, which waits a while for its twin; the second opens the
 * twin if it's close enough, and from then until the pair closes, whoever the rite lets through and
 * steps into one comes out of the other. Walking out of a gate is needed before it takes you again,
 * so nobody bounces. Gates live in memory only: they close when their owner leaves.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WaygateService {
    private WaygateService() {}

    /** How long a lone first gate waits for its twin, in ticks. */
    static final long FIRST_GATE_TICKS = 600;
    /** Half the width of a gate's mouth, and its height. */
    static final double HALF_WIDTH = 0.6, HEIGHT = 2.0;

    static final class Pair {
        final UUID owner;
        final RelicGenome genome;
        final Rite rite;
        final ResourceKey<Level> dimension;
        final Vec3 a;
        @Nullable Vec3 b;
        long closesAt;
        Set<UUID> inside = new HashSet<>();

        Pair(UUID owner, RelicGenome genome, Rite rite, ResourceKey<Level> dimension, Vec3 a, long closesAt) {
            this.owner = owner;
            this.genome = genome;
            this.rite = rite;
            this.dimension = dimension;
            this.a = a;
            this.closesAt = closesAt;
        }

        boolean linked() {
            return b != null;
        }
    }

    private static final Map<UUID, Pair> PAIRS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) open(ctx, p, rite);
            return Targeting.Hit.none();
        }
    };

    static void open(CastContext ctx, ServerPlayer player, Rite rite) {
        ServerLevel level = ctx.level();
        long now = level.getGameTime();
        Vec3 aim = Targeting.blockEnd(ctx, ctx.eye(), ctx.look(), Math.max(4, Math.min(ctx.profile().range(), 32)));
        Vec3 spot = standing(level, aim.subtract(ctx.look().scale(0.5)));
        Pair pair = PAIRS.get(player.getUUID());
        boolean waiting = pair != null && !pair.linked() && pair.dimension.equals(level.dimension()) && now < pair.closesAt;
        if (!waiting) {
            PAIRS.put(player.getUUID(), new Pair(player.getUUID(), ctx.genome(), rite, level.dimension(), spot, now + FIRST_GATE_TICKS));
            tell(player, Component.translatable("message.relicforge.rite.waygate.first"));
        } else {
            int range = rite.integer("range", 24);
            if (pair.a.distanceTo(spot) > range) {
                tell(player, Component.translatable("message.relicforge.rite.waygate.too_far", range));
                return;
            }
            pair.b = spot;
            int seconds = rite.integer("seconds", 20);
            pair.closesAt = now + seconds * 20L;
            tell(player, Component.translatable("message.relicforge.rite.waygate.linked", seconds));
            Visuals.tether(ctx, pair.a.add(0, 1, 0), spot.add(0, 1, 0));
        }
        Visuals.send(level, VfxPacket.Kind.RISE, ctx.genome(), spot, spot, 1, (float) HEIGHT);
        level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.8f, 1.4f);
    }

    /** Where a gate stands near {@code at}: on the floor below it (a few blocks at most), in free space. */
    static Vec3 standing(ServerLevel level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        for (int i = 0; i < 6; i++, pos = pos.below()) {
            boolean free = level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                    && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty();
            boolean floor = !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
            if (free && floor) return Vec3.atBottomCenterOf(pos);
        }
        return at;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PAIRS.isEmpty()) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        Iterator<Map.Entry<UUID, Pair>> it = PAIRS.entrySet().iterator();
        while (it.hasNext()) {
            Pair pair = it.next().getValue();
            ServerLevel level = server.getLevel(pair.dimension);
            ServerPlayer owner = server.getPlayerList().getPlayer(pair.owner);
            if (level == null || owner == null || level.getGameTime() >= pair.closesAt) {
                it.remove();
                if (level != null) {
                    close(level, pair, pair.a);
                    if (pair.b != null) close(level, pair, pair.b);
                }
                if (owner != null && pair.linked()) tell(owner, Component.translatable("message.relicforge.rite.waygate.closed"));
                continue;
            }
            long t = level.getGameTime();
            if (t % 4 == 0) draw(level, pair, pair.a, t);
            if (pair.b != null && t % 4 == 2) draw(level, pair, pair.b, t);
            if (pair.linked()) pass(level, owner, pair);
        }
    }

    private static void draw(ServerLevel level, Pair pair, Vec3 gate, long t) {
        Visuals.send(level, VfxPacket.Kind.RING, pair.genome, gate.add(0, 0.05, 0), gate, (float) HALF_WIDTH + 0.15f, 1);
        if (pair.linked() || t % 12 == 0) Visuals.send(level, VfxPacket.Kind.RISE, pair.genome, gate, gate, (float) HALF_WIDTH, (float) HEIGHT);
    }

    private static void close(ServerLevel level, Pair pair, Vec3 gate) {
        Visuals.send(level, VfxPacket.Kind.BURST, pair.genome, gate.add(0, 1, 0), gate.add(0, 1, 0), 0.5f, 10);
        level.playSound(null, gate.x, gate.y, gate.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6f, 1.5f);
    }

    /** Sends whoever just stepped into one gate out of the other. */
    private static void pass(ServerLevel level, ServerPlayer owner, Pair pair) {
        String passage = WaygateRite.passage(pair.rite);
        Set<UUID> now = new HashSet<>();
        for (int side = 0; side < 2; side++) {
            Vec3 from = side == 0 ? pair.a : pair.b;
            Vec3 to = side == 0 ? pair.b : pair.a;
            AABB mouth = new AABB(from.x - HALF_WIDTH, from.y, from.z - HALF_WIDTH, from.x + HALF_WIDTH, from.y + HEIGHT, from.z + HALF_WIDTH);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mouth, e -> mayPass(owner, e, passage))) {
                now.add(e.getUUID());
                if (pair.inside.contains(e.getUUID())) continue;
                send(level, pair, e, from, to);
            }
        }
        pair.inside = now;
    }

    static boolean mayPass(ServerPlayer owner, LivingEntity e, String passage) {
        if (!e.isAlive() || e.isSpectator() || e.isPassenger() || EffectPrimitives.boss(e)) return false;
        if (e == owner) return true;
        return switch (passage) {
            case WaygateRite.ANYONE -> true;
            case WaygateRite.ALLIES -> owner.isAlliedTo(e) || (e instanceof TamableAnimal pet && pet.isOwnedBy(owner))
                    || (e instanceof com.jams.relicforge.entity.Facsimile f && owner.getUUID().equals(f.thrallOwner()))
                    || DominionService.serves(e, owner);
            default -> false;
        };
    }

    private static void send(ServerLevel level, Pair pair, LivingEntity e, Vec3 from, Vec3 to) {
        Vec3 was = e.position();
        Vec3 offset = was.subtract(from);
        double x = to.x + offset.x, y = to.y, z = to.z + offset.z;
        if (e instanceof ServerPlayer p) p.teleportTo(level, x, y, z, p.getYRot(), p.getXRot());
        else e.teleportTo(x, y, z);
        e.fallDistance = 0;
        Visuals.send(level, VfxPacket.Kind.BLINK, pair.genome, was, e.position(), 0.8f, 1);
        level.playSound(null, was.x, was.y, was.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.6f);
        level.playSound(null, x, y, z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.2f);
    }

    private static void tell(ServerPlayer p, Component text) {
        p.displayClientMessage(text.copy().withStyle(ChatFormatting.DARK_AQUA), true);
    }
}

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
 *
 * <p>Since rf67 a gate is drawn as a real portal ({@code WorldFx.portal}): an upright oval facing the
 * way its caster looked, a thin slit while it waits for its twin, opening wide once they're linked.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class WaygateService {
    private WaygateService() {}

    /** How long a lone first gate waits for its twin, in ticks. */
    static final long FIRST_GATE_TICKS = 600;
    /** Half the width of a gate's mouth, and its height. */
    static final double HALF_WIDTH = 0.6, HEIGHT = 2.0;
    /** How the portal is drawn: half width and half height of the oval, open and while waiting. */
    static final float DRAWN_HALF_WIDTH = 0.72f, DRAWN_HALF_HEIGHT = 1.15f, WAITING_HALF_WIDTH = 0.16f;
    /** Ticks between repeats of the portal packet (the client holds each for 20). */
    static final int REDRAW = 8;

    static final class Pair {
        final UUID owner;
        final RelicGenome genome;
        final Rite rite;
        final ResourceKey<Level> dimension;
        final Vec3 a, aFacing;
        @Nullable Vec3 b, bFacing;
        long closesAt;
        Set<UUID> inside = new HashSet<>();

        Pair(UUID owner, RelicGenome genome, Rite rite, ResourceKey<Level> dimension, Vec3 a, Vec3 aFacing, long closesAt) {
            this.owner = owner;
            this.genome = genome;
            this.rite = rite;
            this.dimension = dimension;
            this.a = a;
            this.aFacing = aFacing;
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
        Vec3 facing = new Vec3(ctx.look().x, 0, ctx.look().z);
        facing = facing.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : facing.normalize();
        Pair pair = PAIRS.get(player.getUUID());
        boolean waiting = pair != null && !pair.linked() && pair.dimension.equals(level.dimension()) && now < pair.closesAt;
        if (!waiting) {
            ServerLevel old = pair == null ? null : level.getServer().getLevel(pair.dimension);
            if (old != null) {
                // A new first gate replaces the old pair: shut what was open.
                close(old, pair, pair.a, pair.aFacing);
                if (pair.b != null) close(old, pair, pair.b, pair.bFacing);
            }
            pair = new Pair(player.getUUID(), ctx.genome(), rite, level.dimension(), spot, facing, now + FIRST_GATE_TICKS);
            PAIRS.put(player.getUUID(), pair);
            tell(player, Component.translatable("message.relicforge.rite.waygate.first"));
        } else {
            int range = rite.integer("range", 24);
            if (pair.a.distanceTo(spot) > range) {
                tell(player, Component.translatable("message.relicforge.rite.waygate.too_far", range));
                return;
            }
            pair.b = spot;
            pair.bFacing = facing;
            int seconds = rite.integer("seconds", 20);
            pair.closesAt = now + seconds * 20L;
            tell(player, Component.translatable("message.relicforge.rite.waygate.linked", seconds));
            Visuals.tether(ctx, pair.a.add(0, 1, 0), spot.add(0, 1, 0));
        }
        draw(level, pair, pair.a, pair.aFacing);
        if (pair.b != null) draw(level, pair, pair.b, pair.bFacing);
        com.jams.relicforge.effect.RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.7f, 1.4f);
        com.jams.relicforge.effect.RelicSounds.play(level, spot.x, spot.y, spot.z, SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.15f, 1.8f);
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
                    close(level, pair, pair.a, pair.aFacing);
                    if (pair.b != null) close(level, pair, pair.b, pair.bFacing);
                }
                if (owner != null && pair.linked()) tell(owner, Component.translatable("message.relicforge.rite.waygate.closed"));
                continue;
            }
            long t = level.getGameTime();
            if (t % REDRAW == 0) draw(level, pair, pair.a, pair.aFacing);
            if (pair.b != null && t % REDRAW == REDRAW / 2) draw(level, pair, pair.b, pair.bFacing);
            if (t % 80 == 0) hum(level, pair.a);
            if (pair.b != null && t % 80 == 40) hum(level, pair.b);
            if (pair.linked()) pass(level, owner, pair);
        }
    }

    /** The portal's middle: its oval stands on the gate's floor. */
    private static Vec3 middle(Vec3 gate) {
        return gate.add(0, DRAWN_HALF_HEIGHT + 0.05, 0);
    }

    private static void draw(ServerLevel level, Pair pair, Vec3 gate, Vec3 facing) {
        Vec3 c = middle(gate);
        float hw = pair.linked() ? DRAWN_HALF_WIDTH : WAITING_HALF_WIDTH;
        Visuals.send(level, VfxPacket.Kind.PORTAL, pair.genome, c, c.add(facing), hw, DRAWN_HALF_HEIGHT);
    }

    /** A low hum now and then, so an open gate can be heard round a corner. */
    private static void hum(ServerLevel level, Vec3 gate) {
        com.jams.relicforge.effect.RelicSounds.play(level, gate.x, gate.y + 1, gate.z, SoundEvents.PORTAL_AMBIENT, SoundSource.AMBIENT, 0.12f, 1.6f);
    }

    private static void close(ServerLevel level, Pair pair, Vec3 gate, Vec3 facing) {
        Vec3 c = middle(gate);
        Visuals.send(level, VfxPacket.Kind.PORTAL_CLOSE, pair.genome, c, c.add(facing), DRAWN_HALF_WIDTH, DRAWN_HALF_HEIGHT);
        com.jams.relicforge.effect.RelicSounds.play(level, gate.x, gate.y, gate.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6f, 1.5f);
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
        com.jams.relicforge.effect.RelicSounds.play(level, was.x, was.y, was.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.6f);
        com.jams.relicforge.effect.RelicSounds.play(level, x, y, z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.2f);
    }

    private static void tell(ServerPlayer p, Component text) {
        p.displayClientMessage(text.copy().withStyle(ChatFormatting.DARK_AQUA), true);
    }
}

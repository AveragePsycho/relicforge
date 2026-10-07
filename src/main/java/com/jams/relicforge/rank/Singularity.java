package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Singularity (rf125, core.rank.SingularityCalamity): a black point hangs where you aim, a little off the
 * ground. Everything within its pull spirals in (creatures, other players, items, arrows); every few ticks it
 * tears a real block loose from the ground under it, which the client throws into orbit ({@code
 * client.vfx.SingularityFx} bends {@code Rubble} round it). What reaches the heart is held there and gnawed.
 * When its time is up it collapses: a blast of the relic's payloads that throws everything back out. The torn
 * ground grows back unless the relic keeps its terrain (Earthworks). In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Singularity {
    private Singularity() {}

    /** Ticks between torn blocks, and between bites at what's at the heart. */
    static final int TEAR_EVERY = 3, BITE_EVERY = 10;
    /** The heart: inside this, things are held and gnawed. */
    static final double HEART = 1.6;
    /** Ticks the torn ground waits before it grows back. */
    static final int REGROW = 45 * 20;

    static final class Hole {
        final CastContext ctx;
        final ServerPlayer caster;
        final Rite c;
        final ServerLevel level;
        final Vec3 centre;
        final long start, end;
        final double pull;
        final int tear;
        final List<Earthworks.Taken> torn = new ArrayList<>();

        Hole(CastContext ctx, ServerPlayer caster, Rite c, Vec3 centre, int ticks) {
            this.ctx = ctx;
            this.caster = caster;
            this.c = c;
            this.level = ctx.level();
            this.centre = centre;
            this.start = level.getGameTime();
            this.end = start + ticks;
            this.pull = c.num("pull", 14);
            this.tear = c.integer("tear", 24);
        }

        /** 0 when it opens to 1 as it collapses. */
        double grown(long now) {
            return Math.min(1, (now - start) / (double) Math.max(1, end - start));
        }
    }

    private static final List<Hole> ACTIVE = new ArrayList<>();

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        Vec3 at = SetPieces.aim(ctx, c.num("range", 24), 2.5);
        // Off the ground, so it has room to drink from below.
        BlockPos floor = BlockPos.containing(at);
        for (int i = 0; i < 4 && ctx.level().getBlockState(floor.below()).isAir(); i++) floor = floor.below();
        Vec3 centre = new Vec3(at.x, Math.max(at.y, floor.getY() + 3.0), at.z);
        int ticks = (int) Math.round(c.num("seconds", 4) * 20);
        ACTIVE.add(new Hole(ctx.withIntensity(1.0), p, c, centre, ticks));
        Visuals.send(ctx.level(), VfxPacket.Kind.SINGULARITY, ctx.genome(), centre, new Vec3(p.getId(), 0, 0), (float) c.num("pull", 14), ticks);
        RelicSounds.play(ctx.level(), centre.x, centre.y, centre.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 2.0f, 0.5f);
        RelicSounds.play(ctx.level(), centre.x, centre.y, centre.z, SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 1.2f, 0.4f, 60);
        return true;
    };

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Hole h : List.copyOf(ACTIVE)) {
            long now = h.level.getGameTime();
            if (now >= h.end || h.caster.isRemoved()) {
                collapse(h);
                continue;
            }
            if ((h.end - now) % 4 == 0) {
                Visuals.send(h.level, VfxPacket.Kind.SINGULARITY, h.ctx.genome(), h.centre, new Vec3(h.caster.getId(), 0, 0),
                        (float) h.pull, (int) (h.end - now));
            }
            drink(h, now);
            if ((now - h.start) % TEAR_EVERY == 0 && h.torn.size() < h.tear) tearOne(h);
        }
    }

    /** Pulls everything in on a spiral; what reaches the heart is held and bitten. */
    private static void drink(Hole h, long now) {
        double strength = 0.4 + 0.6 * h.grown(now);
        AABB box = new AABB(h.centre, h.centre).inflate(h.pull);
        for (Entity e : h.level.getEntities((Entity) null, box, e -> e != h.caster && !e.isSpectator())) {
            if (!(e instanceof LivingEntity) && !StillTime.hangs(e)) continue;
            if (e instanceof Player pl && pl.isCreative()) continue;
            Vec3 to = h.centre.subtract(e.getBoundingBox().getCenter());
            double d = to.length();
            if (d > h.pull || d < 1e-3) continue;
            Vec3 in = to.scale(1 / d);
            Vec3 around = new Vec3(-in.z, 0, in.x);
            Vec3 v = e.getDeltaMovement();
            if (d < HEART) {
                e.setDeltaMovement(v.scale(0.3).add(in.scale(0.05)));
                if (e instanceof LivingEntity le && (now - h.start) % BITE_EVERY == 0 && Targeting.isValidTarget(h.ctx, le)) {
                    PayloadApplier.applyTo(h.ctx.withIntensity(0.25), le);
                }
            } else {
                double k = strength * (0.05 + 0.13 * (1 - d / h.pull));
                v = v.add(in.scale(k)).add(around.scale(k * 0.6)).add(0, e instanceof LivingEntity ? 0.06 : 0.035, 0);
                if (v.length() > 1.1) v = v.normalize().scale(1.1);
                e.setDeltaMovement(v);
            }
            e.fallDistance = 0;
            e.hurtMarked = true;
        }
    }

    /** Tears one block loose from the ground under it: gone from the world, thrown into orbit on the client. */
    private static void tearOne(Hole h) {
        if (Earthworks.keeps(h.ctx) && h.torn.size() > h.tear / 2) return;
        double r = h.pull * 0.55;
        for (int attempt = 0; attempt < 8; attempt++) {
            double a = h.level.random.nextDouble() * Math.PI * 2, rr = Math.sqrt(h.level.random.nextDouble()) * r;
            BlockPos col = BlockPos.containing(h.centre.x + Math.cos(a) * rr, h.centre.y, h.centre.z + Math.sin(a) * rr);
            BlockPos top = null;
            for (int dy = 0; dy < 10; dy++) {
                BlockPos p = col.below(dy);
                if (!h.level.getBlockState(p).isAir() && h.level.getBlockState(p.above()).isAir()) {
                    top = p;
                    break;
                }
            }
            if (top == null || !Earthworks.takeable(h.ctx, top)) continue;
            int id = Block.getId(h.level.getBlockState(top));
            Visuals.send(h.level, VfxPacket.Kind.SINGULARITY_TEAR, h.ctx.genome(), Vec3.atCenterOf(top), h.centre, 0, id);
            h.torn.addAll(Earthworks.take(h.ctx, List.of(top)));
            return;
        }
    }

    private static void collapse(Hole h) {
        ACTIVE.remove(h);
        double blast = h.c.num("blast", 3), reach = h.pull * 0.6;
        Visuals.send(h.level, VfxPacket.Kind.SINGULARITY_COLLAPSE, h.ctx.genome(), h.centre, new Vec3(h.caster.getId(), 0, 0),
                (float) h.pull, 0);
        RelicSounds.play(h.level, h.centre.x, h.centre.y, h.centre.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 4f, 0.4f);
        RelicSounds.play(h.level, h.centre.x, h.centre.y, h.centre.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2f, 0.6f);
        for (LivingEntity e : Targeting.inArea(h.ctx, h.centre, reach)) {
            double d = e.getBoundingBox().getCenter().distanceTo(h.centre);
            double falloff = 1 - 0.7 * Math.min(1, d / reach);
            PayloadApplier.applyTo(h.ctx.withIntensity(blast * falloff), e);
        }
        AABB box = new AABB(h.centre, h.centre).inflate(h.pull);
        for (Entity e : h.level.getEntities((Entity) null, box, e -> e != h.caster && !e.isSpectator())) {
            Vec3 out = e.getBoundingBox().getCenter().subtract(h.centre);
            double d = out.length();
            out = d < 1e-3 ? new Vec3(0, 1, 0) : out.scale(1 / d);
            double k = 1.8 * (1 - Math.min(1, d / h.pull)) + 0.3;
            e.setDeltaMovement(e.getDeltaMovement().add(out.scale(k)).add(0, 0.4 * k, 0));
            e.hurtMarked = true;
        }
        if (!Earthworks.keeps(h.ctx)) Earthworks.regrow(h.ctx, h.torn, REGROW);
        CalamityService.ended(h.caster, h.ctx.genome());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}

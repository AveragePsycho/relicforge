package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.rite.RiteHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Tidal wall in play (rf125, core.rite.TidalWallRite): a wall of the relic's material rises just behind the
 * caster for {@link #RISE} ticks, then rolls forward along their aim. Everything its face meets is struck once
 * with the relic's payloads and carried along with it, lifted a little; at the end of its run it breaks.
 * The look is the client's ({@code client.vfx.TideFx}). In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TidalWall {
    private TidalWall() {}

    /** Ticks it takes to rise before it rolls. */
    static final int RISE = 6;

    static final class Wave {
        final CastContext ctx;
        final ServerLevel level;
        final Vec3 dir, side;
        final double width, height, distance, speed, share;
        Vec3 front;
        double run;
        int age;
        final Set<UUID> struck = new HashSet<>();

        Wave(CastContext ctx, Vec3 start, Vec3 dir, Rite r) {
            this.ctx = ctx;
            this.level = ctx.level();
            this.front = start;
            this.dir = dir;
            this.side = new Vec3(-dir.z, 0, dir.x);
            this.width = r.num("width", 7);
            this.height = r.num("height", 3);
            this.distance = r.num("distance", 18);
            this.speed = r.num("speed", 0.6);
            this.share = r.num("share", 1);
        }
    }

    private static final List<Wave> ACTIVE = new ArrayList<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.echo() || ctx.depth() > 0) return Targeting.Hit.none();
            Vec3 look = ctx.caster().getLookAngle();
            Vec3 dir = new Vec3(look.x, 0, look.z);
            dir = dir.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, ctx.caster().getYRot()) : dir.normalize();
            Vec3 start = ctx.caster().position().subtract(dir.scale(1.5));
            ACTIVE.add(new Wave(ctx.withIntensity(1.0), start, dir, rite));
            RelicSounds.play(ctx.level(), start.x, start.y, start.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.5f, 0.5f);
            RelicSounds.play(ctx.level(), start.x, start.y, start.z, SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, 0.8f, 0.5f, 40);
            return Targeting.Hit.none();
        }
    };

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Wave w : List.copyOf(ACTIVE)) {
            w.age++;
            boolean rising = w.age <= RISE;
            if (!rising) {
                w.front = w.front.add(w.dir.scale(w.speed));
                w.run += w.speed;
            }
            // Follow the ground a little: the crest rides up and down slopes.
            w.front = new Vec3(w.front.x, ground(w, w.front), w.front.z);
            float phase = rising ? w.age / (float) RISE : 1f;
            if (w.run >= w.distance || w.ctx.caster().isRemoved()) {
                ACTIVE.remove(w);
                Visuals.send(w.level, VfxPacket.Kind.TIDE, w.ctx.genome(), w.front, w.dir.scale(w.speed), (float) w.width, -1);
                RelicSounds.play(w.level, w.front.x, w.front.y, w.front.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.6f, 0.6f);
                continue;
            }
            Visuals.send(w.level, VfxPacket.Kind.TIDE, w.ctx.genome(), w.front, w.dir.scale(rising ? 0 : w.speed), (float) w.width, phase);
            if (!rising) carry(w);
        }
    }

    private static void carry(Wave w) {
        AABB box = new AABB(w.front, w.front).inflate(w.width / 2 + 1, 0, w.width / 2 + 1).expandTowards(0, w.height + 1, 0);
        for (Entity e : w.level.getEntities((Entity) null, box, e -> e != w.ctx.caster() && !e.isSpectator())) {
            if (!(e instanceof LivingEntity) && !StillTime.hangs(e)) continue;
            if (e instanceof Player p && p.isCreative()) continue;
            Vec3 rel = e.position().subtract(w.front);
            double along = rel.dot(w.dir), across = Math.abs(rel.dot(w.side));
            if (across > w.width / 2 || along < -1.5 || along > 0.8 || rel.y < -1 || rel.y > w.height + 0.5) continue;
            if (e instanceof LivingEntity le && w.struck.add(le.getUUID()) && Targeting.isValidTarget(w.ctx, le)) {
                PayloadApplier.applyTo(w.ctx.withIntensity(w.share), le);
            }
            Vec3 v = e.getDeltaMovement();
            double push = w.speed * 1.15 - v.dot(w.dir);
            e.setDeltaMovement(v.add(w.dir.scale(Math.max(0, push))).add(0, v.y < 0.15 ? 0.12 : 0, 0));
            e.fallDistance = 0;
            e.hurtMarked = true;
        }
    }

    /** The height of the ground under the crest (within two blocks of where it was). */
    private static double ground(Wave w, Vec3 at) {
        net.minecraft.core.BlockPos p = net.minecraft.core.BlockPos.containing(at.x, at.y + 2, at.z);
        for (int i = 0; i < 5; i++, p = p.below()) {
            if (!w.level.getBlockState(p.below()).getCollisionShape(w.level, p.below()).isEmpty()
                    && w.level.getBlockState(p).getCollisionShape(w.level, p).isEmpty()) return p.getY();
        }
        return at.y;
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}

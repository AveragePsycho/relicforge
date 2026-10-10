package com.jams.relicforge.rank;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rank.SecondSkyCalamity;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Second Sky (rf126, core.rank.SecondSkyCalamity): the sky over a wide circle round where it was unleashed
 * turns the element's for half a minute ({@code client.vfx.SecondSkyFx} paints it and rains its weather).
 * Everything under the open sky in it, but the caster, is worn by the relic's payloads every couple of
 * seconds (a lightning sky strikes one of them now and then, for show), and while it holds the caster's
 * relics hit harder ({@link #boost}). In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SecondSky {
    private SecondSky() {}

    static final class Sky {
        final CastContext ctx;
        final ServerPlayer caster;
        final ServerLevel level;
        final Vec3 centre;
        final long end;
        final double radius, bite, boost;

        Sky(CastContext ctx, ServerPlayer caster, Rite c, int ticks) {
            this.ctx = ctx;
            this.caster = caster;
            this.level = ctx.level();
            this.centre = caster.position();
            this.end = level.getGameTime() + ticks;
            this.radius = c.num("radius", 64);
            this.bite = c.num("bite", 0.15);
            this.boost = c.num("boost", 1.2);
        }
    }

    private static final List<Sky> ACTIVE = new ArrayList<>();

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        int ticks = (int) Math.round(c.num("seconds", 28) * 20);
        Sky s = new Sky(ctx.withIntensity(1.0), p, c, ticks);
        ACTIVE.add(s);
        send(s, ticks);
        RelicSounds.play(s.level, p.getX(), p.getY(), p.getZ(), SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 1.2f, 0.6f);
        RelicSounds.play(s.level, p.getX(), p.getY(), p.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 2.0f, 0.5f);
        return true;
    };

    private static void send(Sky s, int ticksLeft) {
        Visuals.send(s.level, VfxPacket.Kind.SECOND_SKY, s.ctx.genome(), s.centre, new Vec3(s.caster.getId(), 0, 0), (float) s.radius,
                ticksLeft);
    }

    /** How much harder {@code caster}'s relics hit right now: the boost of a Second Sky they hold, else 1. */
    public static double boost(LivingEntity caster) {
        if (ACTIVE.isEmpty()) return 1;
        for (Sky s : ACTIVE) if (s.caster == caster) return s.boost;
        return 1;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Sky s : List.copyOf(ACTIVE)) {
            long now = s.level.getGameTime();
            if (now >= s.end || s.caster.isRemoved() || s.caster.level() != s.level) {
                ACTIVE.remove(s);
                send(s, 0);
                CalamityService.ended(s.caster, s.ctx.genome());
                continue;
            }
            if ((s.end - now) % 20 == 0) send(s, (int) (s.end - now));
            if ((s.end - now) % (SecondSkyCalamity.BITE_EVERY * 20) == 0) wear(s);
        }
    }

    /** Everything under the open sky in it is worn. */
    private static void wear(Sky s) {
        AABB box = new AABB(s.centre, s.centre).inflate(s.radius, s.level.getMaxBuildHeight(), s.radius);
        List<LivingEntity> under = new ArrayList<>();
        for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, box, e -> e != s.caster && e.isAlive())) {
            double dx = e.getX() - s.centre.x, dz = e.getZ() - s.centre.z;
            if (dx * dx + dz * dz > s.radius * s.radius || !s.level.canSeeSky(e.blockPosition().above())) continue;
            if (!Targeting.isValidTarget(s.ctx, e)) continue;
            PayloadApplier.applyTo(s.ctx.withIntensity(s.bite), e);
            under.add(e);
        }
        if (!under.isEmpty() && ElementBook.any(s.ctx.genome().elements(), "lightning")) {
            LivingEntity e = under.get(s.level.random.nextInt(under.size()));
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(s.level);
            if (bolt != null) {
                bolt.moveTo(e.getX(), e.getY(), e.getZ());
                bolt.setVisualOnly(true);
                s.level.addFreshEntity(bolt);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}

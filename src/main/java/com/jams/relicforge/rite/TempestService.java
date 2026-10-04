package com.jams.relicforge.rite;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Casters;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.rite.TempestRite;
import com.jams.relicforge.effect.AfflictionService;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The tempest rite in play (core.rite.TempestRite, rf63): a storm over the bearer that strikes the
 * nearest enemy every so often, each strike a share of a relic hit in the relic's own damage type,
 * with harmless lightning for the look and sound. One storm per bearer and relic: calling it again
 * while it rages draws it out (to {@link TempestRite#MAX_EXTEND} times its length). In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class TempestService {
    private TempestService() {}

    /** Blocks above the bearer's head the cloud hangs. */
    static final double CLOUD_HEIGHT = 3.5;

    static final class Storm {
        final CastContext ctx;
        final Rite rite;
        long endsAt;
        long nextStrike;

        Storm(CastContext ctx, Rite rite, long endsAt, long nextStrike) {
            this.ctx = ctx;
            this.rite = rite;
            this.endsAt = endsAt;
            this.nextStrike = nextStrike;
        }
    }

    /** By bearer UUID and relic seed. */
    private static final Map<String, Storm> STORMS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (!ctx.echo() && ctx.depth() == 0) call(ctx, rite);
            return Targeting.Hit.none();
        }

        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            call(ctx, rite);
        }
    };

    static void call(CastContext ctx, Rite rite) {
        LivingEntity bearer = ctx.caster();
        long now = ctx.level().getGameTime();
        long length = Math.round(rite.num("seconds", 6) * 20);
        String key = bearer.getUUID() + "/" + ctx.genome().seed();
        Storm storm = STORMS.get(key);
        if (storm != null && storm.ctx.level() == ctx.level()) {
            // Drawn out, never past MAX_EXTEND storms' worth from now.
            storm.endsAt = Math.min(storm.endsAt + length, now + Math.round(length * TempestRite.MAX_EXTEND));
        } else {
            STORMS.put(key, new Storm(ctx.withIntensity(1.0), rite, now + length, now + 10));
            if (bearer instanceof ServerPlayer p) {
                p.displayClientMessage(Component.translatable("message.relicforge.rite.tempest", ctx.genome().signature().name())
                        .withStyle(ChatFormatting.DARK_AQUA), true);
            }
        }
        Vec3 cloud = cloud(bearer);
        Visuals.send(ctx.level(), VfxPacket.Kind.BURST, ctx.genome(), cloud, cloud, 1.5f, 20);
        ctx.level().playSound(null, bearer.getX(), bearer.getY(), bearer.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER,
                0.6f, 1.4f);
    }

    private static Vec3 cloud(LivingEntity bearer) {
        return bearer.position().add(0, bearer.getBbHeight() + CLOUD_HEIGHT, 0);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || STORMS.isEmpty()) return;
        Iterator<Map.Entry<String, Storm>> it = STORMS.entrySet().iterator();
        while (it.hasNext()) {
            Storm s = it.next().getValue();
            LivingEntity bearer = s.ctx.caster();
            long now = s.ctx.level().getGameTime();
            if (Casters.gone(bearer) || bearer.level() != s.ctx.level() || now >= s.endsAt) {
                it.remove();
                continue;
            }
            Vec3 cloud = cloud(bearer);
            if (now % 5 == 0) {
                Visuals.send(s.ctx.level(), VfxPacket.Kind.ORBIT, s.ctx.genome(), cloud, cloud, 1.6f, bearer.tickCount * 0.25f);
                Visuals.send(s.ctx.level(), VfxPacket.Kind.RAIN, s.ctx.genome(), bearer.position(), bearer.position(), 1.2f, 1);
            }
            if (now >= s.nextStrike) {
                s.nextStrike = now + Math.max(5, Math.round(s.rite.num("interval", 1.5) * 20));
                LivingEntity target = target(s, bearer);
                if (target != null) strike(s, target, cloud);
            }
        }
    }

    /** What the storm strikes: whatever is after the bearer first, else the nearest valid target. */
    @Nullable
    private static LivingEntity target(Storm s, LivingEntity bearer) {
        double radius = s.rite.num("radius", 10);
        return Targeting.around(s.ctx, bearer.position(), radius).stream()
                .filter(e -> e != bearer && !bearer.isAlliedTo(e) && !DominionService.serves(e, bearer)
                        && !(e instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isOwnedBy(bearer))
                        && (bearer instanceof Mob || e instanceof net.minecraft.world.entity.monster.Enemy
                            || (e instanceof Mob m && m.getTarget() == bearer)))
                .min(Comparator.comparingDouble((LivingEntity e) -> e instanceof Mob m && m.getTarget() == bearer ? 0 : 1)
                        .thenComparingDouble(e -> e.distanceToSqr(bearer)))
                .orElse(null);
    }

    private static void strike(Storm s, LivingEntity target, Vec3 cloud) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(s.ctx.level());
        if (bolt != null) {
            bolt.moveTo(target.getX(), target.getY(), target.getZ());
            bolt.setVisualOnly(true);
            s.ctx.level().addFreshEntity(bolt);
        }
        Visuals.send(s.ctx.level(), VfxPacket.Kind.BEAM, s.ctx.genome(), cloud, target.getBoundingBox().getCenter(), 0, 3);
        AfflictionService.damage(s.ctx, target, s.ctx.profile().damage() * s.rite.num("share", 0.6));
    }
}

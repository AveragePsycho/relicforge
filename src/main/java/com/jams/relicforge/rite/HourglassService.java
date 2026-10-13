package com.jams.relicforge.rite;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.HourglassRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.SignatureService;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The hourglass rite in play (core.rite.HourglassRite, rf63). Whoever has an hourglass relic equipped
 * leaves a trail: twice a second, where they stood, which way they faced and how hurt they were, kept
 * for the last {@link HourglassRite#MAX_SECONDS} seconds (in memory only). Casting a {@code recall}
 * relic, or a fatal blow on a relic whose rite fires on one, puts them back on that trail.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class HourglassService {
    private HourglassService() {}

    /** One moment of the trail. */
    record Moment(ResourceKey<Level> dimension, Vec3 pos, float yRot, float xRot, float health, long time) {}

    /** Ticks between moments. */
    static final int EVERY = 10;
    private static final long KEEP = (HourglassRite.MAX_SECONDS + 1) * 20L;
    private static final Map<UUID, ArrayDeque<Moment>> TRAILS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer && !ctx.echo() && ctx.depth() == 0) rewind(ctx, rite, false);
            return Targeting.Hit.none();
        }

        @Override
        public boolean fatal(CastContext ctx, Rite rite) {
            return rewind(ctx, rite, true);
        }
    };

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || e.tickCount % EVERY != 0 || !e.isAlive()) return;
        if (!(e instanceof Player) && !(e instanceof Mob m && RelicBearer.get(m).map(RelicBearer::bears).orElse(false))) return;
        if (!carries(e)) {
            TRAILS.remove(e.getUUID());
            return;
        }
        long now = e.level().getGameTime();
        ArrayDeque<Moment> trail = TRAILS.computeIfAbsent(e.getUUID(), k -> new ArrayDeque<>());
        trail.addLast(new Moment(e.level().dimension(), e.position(), e.getYRot(), e.getXRot(), e.getHealth(), now));
        while (!trail.isEmpty() && now - trail.peekFirst().time() > KEEP) trail.removeFirst();
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        // A player changing dimension keeps theirs (only moments in the dimension they're in count).
        if (!(event.getEntity() instanceof Player)) TRAILS.remove(event.getEntity().getUUID());
    }

    /** rf295: the dead and the departed keep no trail (a fatal rewind runs before death, so it has already used it). */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void onDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!event.isCanceled() && !event.getEntity().level().isClientSide()) TRAILS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        TRAILS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event) {
        TRAILS.clear();
    }

    private static boolean carries(LivingEntity e) {
        for (RelicGenome g : SignatureService.equipped(e)) if (g.signature().rite().kind().equals(HourglassRite.ID)) return true;
        return false;
    }

    /** The moment {@code seconds} back on the trail in the creature's dimension, or the oldest one there; null for none. */
    @Nullable
    static Moment back(LivingEntity e, int seconds) {
        ArrayDeque<Moment> trail = TRAILS.get(e.getUUID());
        if (trail == null) return null;
        long target = e.level().getGameTime() - seconds * 20L;
        ResourceKey<Level> here = e.level().dimension();
        Moment best = null;
        for (Moment m : trail) {
            if (!m.dimension().equals(here)) continue;
            if (m.time() <= target || best == null) best = m;
            if (m.time() > target) break;
        }
        return best;
    }

    /**
     * Turns the caster's clock back.
     *
     * @param fatal a blow was about to kill them: they're left with at least the rite's health share
     * @return whether it did (a cast with no trail yet does nothing)
     */
    static boolean rewind(CastContext ctx, Rite rite, boolean fatal) {
        LivingEntity who = ctx.caster();
        Moment then = back(who, rite.integer("seconds", 3));
        if (then == null && !fatal) return false;
        Vec3 from = who.position();
        if (then != null) {
            drawTrail(ctx, then.time());
            who.stopRiding();
            if (who instanceof ServerPlayer p) {
                p.teleportTo(p.serverLevel(), then.pos().x, then.pos().y, then.pos().z, then.yRot(), then.xRot());
            } else {
                who.teleportTo(then.pos().x, then.pos().y, then.pos().z);
                who.setYRot(then.yRot());
                who.setXRot(then.xRot());
            }
        }
        float max = who.getMaxHealth();
        float health = then == null ? 0 : Math.min(max, then.health());
        if (fatal) {
            health = Math.max(health, (float) (max * rite.num("health", 0.3)));
            who.clearFire();
            for (MobEffectInstance fx : new ArrayList<>(who.getActiveEffects())) {
                if (!fx.getEffect().isBeneficial()) who.removeEffect(fx.getEffect());
            }
            who.invulnerableTime = 40;
        }
        if (health > who.getHealth()) who.setHealth(Math.max(1, health));
        who.fallDistance = 0;
        who.setDeltaMovement(Vec3.ZERO);
        who.hurtMarked = true;
        TRAILS.remove(who.getUUID()); // the moments after it never happened

        Vec3 to = who.position();
        Visuals.blink(ctx, from, to, 1.0);
        Visuals.send(ctx.level(), VfxPacket.Kind.SWIRL, ctx.genome(), to, to, 1.2f, 1);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.5f);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), to.x, to.y, to.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.9f, 1.6f);
        if (fatal) com.jams.relicforge.effect.RelicSounds.play(ctx.level(), to.x, to.y, to.z, SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.6f, 1.4f);
        if (who instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable(fatal ? "message.relicforge.rite.hourglass.saved" : "message.relicforge.rite.hourglass",
                    ctx.genome().signature().name()).withStyle(ChatFormatting.GOLD), true);
        }
        return true;
    }

    /** Wisps along the path walked since {@code since}, so you see the steps taken back. */
    private static void drawTrail(CastContext ctx, long since) {
        ArrayDeque<Moment> trail = TRAILS.get(ctx.caster().getUUID());
        if (trail == null) return;
        List<Vec3> path = new ArrayList<>();
        for (Iterator<Moment> it = trail.iterator(); it.hasNext(); ) {
            Moment m = it.next();
            if (m.time() >= since && m.dimension().equals(ctx.level().dimension())) path.add(m.pos().add(0, 1, 0));
        }
        path.add(ctx.caster().position().add(0, 1, 0));
        for (int i = 1; i < path.size(); i++) {
            if (path.get(i - 1).distanceToSqr(path.get(i)) > 0.04) Visuals.line(ctx, path.get(i - 1), path.get(i), 2);
        }
    }
}

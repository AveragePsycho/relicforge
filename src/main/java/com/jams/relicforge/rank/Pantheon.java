package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.rite.DominionService;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pantheon (rf125, core.rank.PantheonCalamity): the caster's thralls, dominated servants and tamed pets within
 * {@code call} blocks step through light to their side, mended and grown; the weaker creatures nearby have their
 * wills broken and join them; for the calamity's length every blow any of them lands carries the relic's
 * payloads. Fails (and refunds) when no one answers. In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Pantheon {
    private Pantheon() {}

    record Lent(CastContext ctx, double share, long until) {}

    /** Creatures lent the relic's payloads, by UUID. */
    private static final Map<UUID, Lent> LENT = new ConcurrentHashMap<>();

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        ServerLevel level = p.serverLevel();
        int ticks = c.integer("seconds", 15) * 20;
        long until = level.getGameTime() + ticks;
        double call = c.num("call", 64), sway = c.num("sway", 12), share = c.num("share", 0.4);
        Set<LivingEntity> host = new LinkedHashSet<>(ThrallService.thralls(p));
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(call), Mob::isAlive)) {
            if (DominionService.serves(m, p) || m instanceof TamableAnimal t && t.isOwnedBy(p)) host.add(m);
        }
        host.removeIf(e -> e.level() != level || e.distanceTo(p) > call);
        List<Mob> swayed = new ArrayList<>();
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(sway), m -> m.isAlive() && m instanceof Enemy)) {
            if (host.contains(m) || EffectPrimitives.boss(m) || m.getMaxHealth() > c.num("max_health", 40)) continue;
            swayed.add(m);
        }
        if (host.isEmpty() && swayed.isEmpty()) {
            CalamityService.bar(p, Component.translatable("message.relicforge.calamity.pantheon.alone"), ChatFormatting.GRAY);
            return false;
        }
        CastContext lent = ctx.withIntensity(1.0);
        int i = 0, n = Math.max(1, host.size());
        for (LivingEntity e : host) {
            // The far ones step through light to a ring round the caster.
            if (e.distanceTo(p) > 6) {
                double a = Math.PI * 2 * i / n;
                Vec3 to = p.position().add(Math.cos(a) * 3, 0, Math.sin(a) * 3);
                Visuals.send(level, VfxPacket.Kind.PANTHEON, ctx.genome(), e.position(), to, e.getBbHeight(), 0);
                e.teleportTo(to.x, to.y, to.z);
            } else {
                Visuals.send(level, VfxPacket.Kind.PANTHEON, ctx.genome(), e.position(), e.position(), e.getBbHeight(), 0);
            }
            e.setHealth(e.getMaxHealth());
            e.addEffect(new MobEffectInstance(ModEffects.GROWN.get(), ticks, 0, false, false));
            LENT.put(e.getUUID(), new Lent(lent, share, until));
            i++;
        }
        for (Mob m : swayed) {
            DominionService.bind(p, ctx.genome(), m, ticks);
            LENT.put(m.getUUID(), new Lent(lent, share, until));
            Visuals.send(level, VfxPacket.Kind.PANTHEON, ctx.genome(), m.position(), p.position(), m.getBbHeight(), 1);
        }
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 1.2f, 1.1f, 80);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 1.0f, 0.7f);
        RelicScheduler.later(ticks, () -> CalamityService.ended(p, ctx.genome()));
        return true;
    };

    /** A blow from one of the host carries the relic's payloads too. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (LENT.isEmpty() || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker.level().isClientSide()) return;
        Lent l = LENT.get(attacker.getUUID());
        if (l == null) return;
        LivingEntity victim = event.getEntity();
        if (attacker.level().getGameTime() >= l.until() || !attacker.isAlive()) {
            LENT.remove(attacker.getUUID());
            return;
        }
        if (victim == l.ctx().caster() || !Targeting.isValidTarget(l.ctx(), victim)) return;
        // Next tick, outside this hurt, so the relic's hit isn't folded into the creature's.
        RelicScheduler.later(1, () -> {
            if (victim.isAlive()) PayloadApplier.applyTo(l.ctx().withIntensity(l.share()), victim);
        });
    }
}

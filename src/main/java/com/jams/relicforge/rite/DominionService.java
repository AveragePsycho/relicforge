package com.jams.relicforge.rite;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.DominionRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The dominion rite in play (core.rite.DominionRite, rf63): a creature whose will was taken fights
 * for the relic's owner until its time runs out. It won't target its master, its master's allies or
 * fellow servants; every half second it picks a fight with whatever threatens its master (or the
 * nearest monster), and with nothing to fight it follows. Bonds live in memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class DominionService {
    private DominionService() {}

    /** How far from its master a servant looks for a fight. */
    static final double SEEK = 16;

    record Bond(Mob servant, LivingEntity master, RelicGenome genome, long until) {}

    private static final Map<UUID, Bond> BONDS = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            take(ctx, rite, subject);
        }

        /** A will breaks as the body does: the chance climbs as the creature weakens, sure below a quarter health. */
        @Override
        public double hitChance(Rite rite, LivingEntity target) {
            return DominionRite.hitChance(rite.num("chance", 0.1), target.getHealth() / Math.max(1, target.getMaxHealth()));
        }
    };

    static void take(CastContext ctx, Rite rite, LivingEntity subject) {
        LivingEntity master = ctx.caster();
        if (!(subject instanceof Mob mob) || !mob.isAlive() || EffectPrimitives.boss(mob) || mob == master) return;
        if (mob.getMaxHealth() > rite.num("max_health", 40)) return;
        if (mob instanceof TamableAnimal pet && pet.isTame()) return; // someone's pet already
        long now = ctx.level().getGameTime();
        BONDS.put(mob.getUUID(), new Bond(mob, master, ctx.genome(), now + Math.round(rite.num("seconds", 10) * 20)));
        if (mob.getTarget() == master || (mob.getTarget() != null && serves(mob.getTarget(), master))) mob.setTarget(null);
        if (mob.getLastHurtByMob() == master) mob.setLastHurtByMob(null);
        // Unlike a puppet's borrowed moment, a broken will is a new allegiance: it rises mended to serve.
        mob.setHealth(mob.getMaxHealth());
        mob.removeEffect(net.minecraft.world.effect.MobEffects.WEAKNESS);
        Visuals.tether(ctx, master.getEyePosition(), mob.getBoundingBox().getCenter());
        Visuals.send(ctx.level(), VfxPacket.Kind.SWIRL, ctx.genome(), mob.position(), mob.position(), 1.0f, 1);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), mob.getX(), mob.getY(), mob.getZ(), SoundEvents.EVOKER_PREPARE_WOLOLO, SoundSource.PLAYERS, 0.7f, 1.3f);
        if (master instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.relicforge.rite.dominion", mob.getDisplayName())
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
    }

    /**
     * Breaks {@code mob}'s will outright for {@code ticks} (rf125, the Pantheon calamity): it serves {@code master}
     * as a dominated creature does, without being mended.
     */
    public static void bind(LivingEntity master, RelicGenome genome, Mob mob, int ticks) {
        if (!mob.isAlive() || EffectPrimitives.boss(mob) || mob == master) return;
        if (mob instanceof TamableAnimal pet && pet.isTame()) return;
        BONDS.put(mob.getUUID(), new Bond(mob, master, genome, mob.level().getGameTime() + ticks));
        if (mob.getTarget() == master || (mob.getTarget() != null && serves(mob.getTarget(), master))) mob.setTarget(null);
        if (mob.getLastHurtByMob() == master) mob.setLastHurtByMob(null);
    }

    /** Whether {@code e} is {@code master}'s servant right now. */
    public static boolean serves(LivingEntity e, LivingEntity master) {
        Bond b = BONDS.get(e.getUUID());
        return b != null && b.master() == master && e.level().getGameTime() < b.until();
    }

    /** {@code e}'s master, or null if it serves no one. */
    @Nullable
    public static LivingEntity master(LivingEntity e) {
        Bond b = BONDS.get(e.getUUID());
        return b == null || e.level().getGameTime() >= b.until() ? null : b.master();
    }

    /** Ends {@code e}'s service, if it has one (it died, or its time ran out). */
    public static void release(LivingEntity e) {
        Bond b = BONDS.remove(e.getUUID());
        if (b == null) return;
        if (b.servant().isAlive()) {
            b.servant().setTarget(null);
            if (b.servant().level() instanceof ServerLevel level) {
                Visuals.send(level, VfxPacket.Kind.BURST, b.genome(), b.servant().getEyePosition(), b.servant().getEyePosition(), 0.4f, 8);
            }
            if (b.master() instanceof ServerPlayer p) {
                p.displayClientMessage(Component.translatable("message.relicforge.rite.dominion.released", b.servant().getDisplayName())
                        .withStyle(ChatFormatting.GRAY), true);
            }
        }
    }

    /** A servant never turns on its master, the master's allies or its fellow servants. */
    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        LivingEntity master = master(event.getEntity());
        if (master != null && event.getNewTarget() != null && spared(master, event.getNewTarget())) event.setCanceled(true);
    }

    /** Nor does a stray blow of its land on them. */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker.level().isClientSide()) return;
        LivingEntity master = master(attacker);
        if (master != null && spared(master, event.getEntity())) event.setCanceled(true);
    }

    static boolean spared(LivingEntity master, LivingEntity e) {
        return e == master || master.isAlliedTo(e) || serves(e, master) || (e instanceof TamableAnimal pet && pet.isOwnedBy(master));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || BONDS.isEmpty()) return;
        Iterator<Map.Entry<UUID, Bond>> it = BONDS.entrySet().iterator();
        while (it.hasNext()) {
            Bond b = it.next().getValue();
            Mob mob = b.servant();
            LivingEntity master = b.master();
            if (mob.isRemoved() || !mob.isAlive()) {
                it.remove();
                continue;
            }
            long now = mob.level().getGameTime();
            boolean masterGone = master.isRemoved() || !master.isAlive() || master.level() != mob.level();
            if (masterGone || now >= b.until()) {
                release(mob);
                continue;
            }
            if (mob.tickCount % 10 != 0) continue;
            LivingEntity current = mob.getTarget();
            if (current == null || !current.isAlive() || spared(master, current)) {
                LivingEntity foe = foe(mob, master);
                mob.setTarget(foe);
                if (foe == null && mob.distanceToSqr(master) > 36) mob.getNavigation().moveTo(master, 1.1);
            }
            if (mob.tickCount % 20 == 0 && mob.level() instanceof ServerLevel level) {
                Visuals.send(level, VfxPacket.Kind.SWIRL, b.genome(), mob.position(), mob.position().add(0, mob.getBbHeight(), 0), mob.getBbWidth() / 2, 0.4f);
            }
        }
    }

    /** What a servant should fight: whatever is after its master first, then the nearest monster near the master. */
    @Nullable
    private static LivingEntity foe(Mob mob, LivingEntity master) {
        AABB near = master.getBoundingBox().inflate(SEEK);
        return mob.level().getEntitiesOfClass(LivingEntity.class, near, e -> e != mob && e.isAlive() && !e.isSpectator()
                        && !spared(master, e) && !(e instanceof Player && master instanceof Player)
                        && (e instanceof Enemy || (e instanceof Mob m && m.getTarget() == master) || (master instanceof Mob && e instanceof Player)))
                .stream()
                .min(Comparator.comparingDouble((LivingEntity e) -> e instanceof Mob m && m.getTarget() == master ? 0 : 1)
                        .thenComparingDouble(e -> e.distanceToSqr(mob)))
                .orElse(null);
    }
}

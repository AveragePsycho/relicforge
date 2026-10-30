package com.jams.relicforge.leaf.ascend;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.blight.Ledger;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.core.blight.ledger.Contract;
import com.jams.relicforge.core.blight.ledger.Pay;
import com.jams.relicforge.core.leaf.Path;
import com.jams.relicforge.core.leaf.PathRules;
import com.jams.relicforge.core.research.Grade;
import com.jams.relicforge.party.Crews;
import com.jams.relicforge.research.Research;
import com.jams.relicforge.research.ResearchSatchelItem;
import com.jams.relicforge.stats.StatService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Contractor (New Leaf, a new Path with its Illumination; depth pass step 5f). The rule: Ledger contracts pay double;
 * with none taken, relics land a quarter weaker. Branches: Fixer (No Witnesses, Tidy Up; Clean Job: a contract finished
 * without a blow taken since it was signed pays a research satchel too), Broker (Commission, Retainer; Subcontract:
 * crewmates near share what a finished contract pays), Enforcer (Collections, Intimidation; Hostile Takeover: a finished
 * contract leaves you dealing more and taking less for ten minutes). Trials: five contracts finished, one with two risks
 * taken, one finished clean, a Sovereign dethroned.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class AscendContract {
    private AscendContract() {}

    static final int INK = 0x8A9A6A;
    /** No Witnesses: relic hits on a creature not set on you. */
    static final double NO_WITNESSES = 1.20;
    /** Retainer: what you're dealt with a contract taken. */
    static final double RETAINER = 0.90;
    /** Tidy Up: what a finished contract takes off every cooldown. */
    static final double TIDY_UP = 0.5;
    /** Commission: a crewmate's contract's experience paid to you. Subcontract: a share of yours to crewmates near. */
    static final double COMMISSION = 0.25, SUBCONTRACT = 0.5, SHARE_RANGE = 32;
    /** Collections: Renown an elite kill pays. */
    static final int COLLECTIONS = 2;
    /** Intimidation: what a creature you struck deals, and for how long. */
    static final double INTIMIDATION = 0.85;
    static final int INTIMIDATION_TICKS = 100;
    /** Hostile Takeover: how long, what you deal and what you're dealt. */
    static final int TAKEOVER_TICKS = 20 * 60 * 10;
    static final double TAKEOVER_DEALT = 1.20, TAKEOVER_TAKEN = 0.90;
    /** How long after a relic hit a kill is still the walker's (ticks). */
    static final int CREDIT = 10;

    private static final class Live {
        long hurtAt = Long.MIN_VALUE / 2, takeover = Long.MIN_VALUE / 2;
    }

    private static final AscendKit.States<Live> LIVE = new AscendKit.States<>(Live::new);
    /** Intimidated creatures, by id: until when. */
    private static final Map<Integer, Long> COWED = new HashMap<>();

    private static boolean has(ServerPlayer p, String id) {
        return AscendKit.has(p, Path.CONTRACTOR, id);
    }

    static boolean idle(ServerPlayer p) {
        return Ledger.contracts(p).isEmpty();
    }

    static double relicHit(ServerPlayer p, CastContext ctx, LivingEntity target) {
        if (target == p) return 1;
        double f = idle(p) ? PathRules.CONTRACT_IDLE : 1;
        if (has(p, "no_witnesses") && target instanceof Mob m && m.getTarget() != p) f *= NO_WITNESSES;
        return f;
    }

    /** What a finished contract pays a walker: double. */
    static Pay pay(ServerPlayer p, Pay pay) {
        if (!AscendKit.walks(p, Path.CONTRACTOR)) return pay;
        double k = PathRules.CONTRACT_PAY;
        return new Pay((int) Math.round(pay.renown() * k), Math.round(pay.xp() * k), (int) Math.round(pay.relics() * k), pay.relicStrain(),
                (int) Math.round(pay.ichor() * k));
    }

    /** A contract finished by {@code p}, paid {@code pay}. */
    static void done(ServerPlayer p, Contract c, Pay pay) {
        // Commission: the Brokers near take a cut of a crewmate's.
        for (ServerPlayer o : Crews.near(p, p.position(), SHARE_RANGE))
            if (o != p && has(o, "commission")) StatService.award(o, Math.round(pay.xp() * COMMISSION));
        if (!AscendKit.walks(p, Path.CONTRACTOR)) return;
        Live l = LIVE.of(p);
        long now = p.level().getGameTime();
        AscendService.advance(p, "con_done", 1);
        if (c.modifiers().stream().filter(m -> m.risk).count() >= 2) AscendService.advance(p, "con_risky", 1);
        boolean clean = l.hurtAt < c.taken();
        if (clean) AscendService.advance(p, "con_clean", 1);
        if (clean && has(p, "clean_job")) {
            ItemHandlerHelper.giveItemToPlayer(p, ResearchSatchelItem.create(Grade.DISCOVERY, Set.of(), "", Research.seed(p) ^ now, p));
            p.level().playSound(null, p.blockPosition(), SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS, 1f, 0.8f);
        }
        if (has(p, "tidy_up")) {
            p.heal(p.getMaxHealth());
            AscendKit.cooldowns(p, TIDY_UP);
        }
        if (has(p, "subcontract"))
            for (ServerPlayer o : Crews.near(p, p.position(), SHARE_RANGE)) {
                if (o == p) continue;
                StatService.award(o, Math.round(pay.xp() * SUBCONTRACT));
                Ledger.earnRenown(o, (int) Math.round(pay.renown() * SUBCONTRACT));
                AscendKit.motes(o, INK, 8, 0.9f);
            }
        if (has(p, "hostile_takeover")) {
            l.takeover = now + TAKEOVER_TICKS;
            p.level().playSound(null, p.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.6f, 1.2f);
            AscendKit.motes(p, INK, 20, 1.2f);
        }
    }

    /** A Hold's Sovereign fell with these on its floors. */
    static void dethroned(List<ServerPlayer> below) {
        for (ServerPlayer p : below) if (AscendKit.walks(p, Path.CONTRACTOR)) AscendService.advance(p, "con_dethrone", 1);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        long now = victim.level().getGameTime();
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != victim && AscendKit.walks(p, Path.CONTRACTOR)) {
            if (now < LIVE.of(p).takeover) event.setAmount(event.getAmount() * (float) TAKEOVER_DEALT);
            if (has(p, "intimidation") && victim instanceof Mob) {
                COWED.put(victim.getId(), now + INTIMIDATION_TICKS);
                if (COWED.size() > 256) COWED.values().removeIf(t -> t < now);
            }
        }
        if (victim instanceof ServerPlayer p && AscendKit.walks(p, Path.CONTRACTOR)) {
            Live l = LIVE.of(p);
            l.hurtAt = now;
            float f = 1;
            if (now < l.takeover) f *= (float) TAKEOVER_TAKEN;
            if (has(p, "retainer") && !idle(p)) f *= (float) RETAINER;
            event.setAmount(event.getAmount() * f);
        }
        // Intimidation: a creature an Enforcer struck hits anyone softer for a while.
        Long cowed = COWED.isEmpty() || event.getSource().getEntity() == null ? null : COWED.get(event.getSource().getEntity().getId());
        if (cowed != null && cowed > now) event.setAmount(event.getAmount() * (float) INTIMIDATION);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        if (event.isCanceled() || event.getEntity() instanceof ServerPlayer) return;
        LivingEntity dead = event.getEntity();
        COWED.remove(dead.getId());
        if (!AscendKit.elite(dead)) return;
        ServerPlayer k = event.getSource().getEntity() instanceof ServerPlayer sp ? sp : AscendKit.who(dead, AscendKit.credit(dead, CREDIT));
        if (k != null && has(k, "collections")) Ledger.earnRenown(k, COLLECTIONS);
    }
}

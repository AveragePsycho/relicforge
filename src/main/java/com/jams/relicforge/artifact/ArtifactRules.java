package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.Primitives;
import com.jams.relicforge.core.compose.RelicTags;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.item.ConjuredItem;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Runs the rules artifacts carry for their wearer: gear affixes and set rules (a blade that roots
 * on hit, a cuirass that throws attackers back), and relic affixes with a reactive trigger (when
 * struck, your relic answers). The reactive triggers (struck, block, dodge, low_health, landing,
 * sprint_start, interval, boon_used) go live here; hit and crit are the wearer's weapon blows
 * (melee and arrows), kill is any kill.
 *
 * <p>A gear rule fires as the piece it came from: a relic of the piece's rank and element, so a
 * "damage" share is a share of what such a relic would deal. Each rule has its own cooldown (its
 * "cooldown" condition in seconds, or a default per trigger), and fires a tick later, never inside
 * the damage that set it off.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class ArtifactRules {
    private ArtifactRules() {}

    private static final Map<UUID, Map<String, Long>> READY = new HashMap<>();
    /** A vanilla (jump) critical about to land: attacker to target entity id. */
    private static final Map<UUID, Integer> PENDING_CRIT = new HashMap<>();

    /** Seconds between firings of one rule when it doesn't say. */
    static double defaultCooldown(MotifRule r) {
        if (r.has("cooldown")) return r.cond("cooldown", 0);
        return switch (r.when()) {
            case "interval" -> r.cond("seconds", 5);
            case "low_health" -> 30;
            case "sprint_start" -> 3;
            case "landing", "dodge", "boon_used" -> 1;
            case "struck", "block" -> 0.5;
            default -> 0;
        };
    }

    /** Every second: interval rules. */
    static void tick(ServerPlayer player, SpatialCore core) {
        if (player.tickCount % 20 == 0 && player.isAlive()) fire(player, "interval", null, null);
    }

    /**
     * Something happened to or by the wearer: every gear rule (and reactive relic affix) for it.
     *
     * @param target who it's aimed at (the attacker for struck and block, the victim for hit, crit and kill)
     * @param at     where it happened, if there's no target
     */
    public static void fire(ServerPlayer player, String when, @Nullable LivingEntity target, @Nullable Vec3 at) {
        com.jams.relicforge.sundry.Fuses.heard(player, when, target, at); // sundries: armed fuses hear the same moments
        long now = player.level().getGameTime();
        grafts(player, when, target, at, now);
        ArtifactLoadout l = ArtifactService.loadout(player);
        if (l.gearRules().isEmpty() && l.book().rules().isEmpty()) return;
        for (ArtifactLoadout.GearRule g : l.gearRules()) {
            if (!g.rule().when().equals(when)) continue;
            RelicGenome relic = g.relic();
            run(player, g.rule(), g.cooldownKey(), relic, CastProfile.of(relic, RelicContent.pool()), target, at, now, g.silent());
        }
        // Relic affixes on a trigger relics don't have themselves fire through a relic they name.
        if (Primitives.LIVE_WHEN.contains(when)) return;
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (core == null) return;
        List<MotifRule> rules = l.book().rules();
        for (int i = 0; i < rules.size(); i++) {
            MotifRule r = rules.get(i);
            if (!r.when().equals(when)) continue;
            int slot = relicFor(core, r);
            if (slot < 0) continue;
            run(player, r, "relic/" + i, core.genome(slot), core.profile(slot), target, at, now);
        }
    }

    /**
     * What happened when some of a player's gear rules were set off by hand (rf270, Invoke Sigil).
     *
     * @param fired    rules that went off
     * @param waiting  rules still cooling down
     * @param readyIn  ticks until the soonest waiting one is ready (0 when none waits)
     */
    public record Firing(int fired, int waiting, long readyIn) {}

    /** The gear rules for {@code when} that {@code pick} takes, each on its own cooldown. */
    public static Firing fireOnly(ServerPlayer player, String when, java.util.function.Predicate<ArtifactLoadout.GearRule> pick,
                                  @Nullable LivingEntity target, @Nullable Vec3 at) {
        return fireOnly(player, when, pick, g -> {}, target, at);
    }

    /** As above, telling {@code onFired} each picked rule that really went off (not cooling, condition passed). */
    public static Firing fireOnly(ServerPlayer player, String when, java.util.function.Predicate<ArtifactLoadout.GearRule> pick,
                                  java.util.function.Consumer<ArtifactLoadout.GearRule> onFired,
                                  @Nullable LivingEntity target, @Nullable Vec3 at) {
        ArtifactLoadout l = ArtifactService.loadout(player);
        long now = player.level().getGameTime();
        Map<String, Long> ready = READY.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
        int fired = 0, waiting = 0;
        long soonest = Long.MAX_VALUE;
        for (ArtifactLoadout.GearRule g : l.gearRules()) {
            if (!g.rule().when().equals(when) || !pick.test(g)) continue;
            long at0 = ready.getOrDefault(g.cooldownKey(), Long.MIN_VALUE);
            if (at0 > now) {
                waiting++;
                soonest = Math.min(soonest, at0 - now);
                continue;
            }
            RelicGenome relic = g.relic();
            if (run(player, g.rule(), g.cooldownKey(), relic, CastProfile.of(relic, RelicContent.pool()), target, at, now, g.silent())) {
                fired++;
                onFired.accept(g);
            }
        }
        return new Firing(fired, waiting, waiting == 0 ? 0 : soonest);
    }

    /** A touched relic's reactive Graft (the Annex, step 7c: Hive Sight, Rewrite), from wherever it sits in the core. */
    private static void grafts(ServerPlayer player, String when, @Nullable LivingEntity target, @Nullable Vec3 at, long now) {
        if (Primitives.LIVE_WHEN.contains(when)) return; // those ride the relic's own casts (EffectProfile)
        SpatialCore core = SpatialCore.get(player).orElse(null);
        if (core == null) return;
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome g = core.genome(i);
            if (g == null || !g.rank().hasGraft()) continue;
            List<MotifRule> rules = com.jams.relicforge.core.rank.Grafts.reactive(g.rank().graft(), g.level());
            for (int k = 0; k < rules.size(); k++) {
                if (!rules.get(k).when().equals(when)) continue;
                run(player, rules.get(k), "graft/" + g.rank().graft() + "/" + k, g, core.profile(i), target, at, now);
            }
        }
    }

    /** The selected relic if the rule's scope takes it, else the first that it does; -1 for none. */
    private static int relicFor(SpatialCore core, MotifRule r) {
        int sel = core.selected();
        if (matches(core, sel, r)) return sel;
        for (int i = 0; i < SpatialCore.SEATS; i++) if (matches(core, i, r)) return i;
        return -1;
    }

    private static boolean matches(SpatialCore core, int slot, MotifRule r) {
        RelicGenome g = core.genome(slot);
        return g != null && core.profile(slot) != null && r.scope().matches(RelicTags.of(g, RelicContent.pool()));
    }

    private static final Set<String> MOTIF_ONLY = Set.of("hit_power", "power", "crescendo", "cycle_element", "afterimage", "rewind",
            "cost_to_health", "refund");

    /** A rule from somewhere else that runs like a gear rule (a data boon's interval rules, rf213): its own cooldown under {@code key}. */
    public static void runRule(ServerPlayer player, MotifRule r, String key, RelicGenome relic, CastProfile profile) {
        run(player, r, key, relic, profile, null, null, player.level().getGameTime());
    }

    /** As above, aimed at {@code target} (rf279: a relic motif's "struck" rule, at whoever struck). */
    public static void runRule(ServerPlayer player, MotifRule r, String key, RelicGenome relic, CastProfile profile,
                               @Nullable LivingEntity target) {
        run(player, r, key, relic, profile, target, null, player.level().getGameTime());
    }

    private static boolean run(ServerPlayer player, MotifRule r, String key, RelicGenome relic, @Nullable CastProfile profile,
                               @Nullable LivingEntity target, @Nullable Vec3 at, long now) {
        return run(player, r, key, relic, profile, target, at, now, false);
    }

    /** {@code silent}: a piece's property set silent (rf494, PropertyMode): it goes off with no sound. */
    private static boolean run(ServerPlayer player, MotifRule r, String key, RelicGenome relic, @Nullable CastProfile profile,
                               @Nullable LivingEntity target, @Nullable Vec3 at, long now, boolean silent) {
        if (profile == null) return false;
        Map<String, Long> ready = READY.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
        if (ready.getOrDefault(key, Long.MIN_VALUE) > now) return false;
        MotifRule.Situation s = com.jams.relicforge.cast.RuleFacts.situation(player, 0, 0, 0,
                target != null && target != player ? target : null, relic.seed());
        if (!r.passes(s)) return false;
        // rf321: a Fixtures level's own perk going off (its rule key names the material; the 4/8 set bonuses don't count).
        if (key.startsWith("set/fixtures") && com.jams.relicforge.core.artifact.DefaultArtifactPool.FIXTURES.stream().anyMatch(m -> key.contains("/" + m + "/")))
            com.jams.relicforge.advancement.CodeAdvancements.award(player, "personnel/fixtures");
        double cd = defaultCooldown(r);
        if (cd > 0) ready.put(key, now + Math.round(cd * 20));

        CastContext ctx = CastContext.of(player, relic, profile, 1.0, false, 0);
        if (target != null && target != player) ctx = ctx.aimed(target.getBoundingBox().getCenter().subtract(player.getEyePosition()));
        final CastContext firing = ctx;
        RelicScheduler.later(1, () -> Muffle.run(silent || Muffle.silentSeed(relic.seed()), () -> {
            if (!player.isAlive() || player.isRemoved() || player.level() != firing.level()) return;
            LivingEntity t = target != null && target.isAlive() && target.level() == player.level() ? target : null;
            Vec3 point = t != null ? t.position() : target != null ? target.position() : at != null ? at : player.position();
            boolean any = false, quiet = false;
            for (EffectSpec a : r.actions()) {
                if (MOTIF_ONLY.contains(a.type())) continue;
                EffectPrimitives.apply(firing, a, t, point);
                // rf261: a quiet renewal ("held", a set's kept-up resist) shows nothing
                quiet |= Boolean.TRUE.equals(a.params().get(com.jams.relicforge.core.role.DataBoons.HELD_FLAG));
                any = true;
            }
            // rf261: a rule with a look of its own (core.visual.ProcTheme: named by "cue", or read from its conditions and
            // actions) flashes in it, on what it reached or on the wearer; anything else gets the plain burst and chime.
            com.jams.relicforge.core.visual.ProcTheme theme = com.jams.relicforge.core.visual.ProcTheme.of(r);
            // rf442: what's left (a sigil's poison, its extra damage, a relic cast through it) gets a gear look, not the chime.
            if (theme == com.jams.relicforge.core.visual.ProcTheme.NONE) theme = com.jams.relicforge.core.visual.ProcTheme.ofGear(r.actions());
            if (any && !quiet && theme != com.jams.relicforge.core.visual.ProcTheme.NONE) {
                Visuals.proc(firing, t != null ? t : player, player.getEyePosition(), theme);
            } else if (any && !quiet) {
                Vec3 where = t != null ? t.getBoundingBox().getCenter() : player.position().add(0, 1, 0);
                Visuals.burst(firing, where, 6);
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                        SoundSource.PLAYERS, 0.5f, 1.3f);
            }
        }));
        return true;
    }

    // --- events -----------------------------------------------------------------------------

    /** Vanilla's jump criticals count as crits for "crit" rules. */
    @SubscribeEvent
    public static void critical(CriticalHitEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getTarget() == null) return;
        boolean crit = event.getResult() == Event.Result.ALLOW || (event.getResult() == Event.Result.DEFAULT && event.isVanillaCritical());
        if (crit) PENDING_CRIT.put(p.getUUID(), event.getTarget().getId());
        else PENDING_CRIT.remove(p.getUUID());
    }

    /**
     * A weapon blow by the wearer landed (melee, or an arrow they loosed): hit rules, and crit rules
     * for a critical (a stat crit, a jump crit, or a fully drawn arrow). Called by StatEvents, which
     * rolls the stat crit; arrows are seen here.
     */
    public static void blow(ServerPlayer attacker, LivingEntity victim, boolean crit) {
        Integer pending = PENDING_CRIT.remove(attacker.getUUID());
        if (pending != null && pending == victim.getId()) crit = true;
        fire(attacker, "hit", victim, null);
        if (crit) fire(attacker, "crit", victim, null);
    }

    /** Whether a blow is a weapon's own (not a relic's, a conjured weapon's, thorns or the like). */
    public static boolean meleeBlow(DamageSource source, ServerPlayer attacker) {
        return source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == attacker
                && !(attacker.getMainHandItem().getItem() instanceof ConjuredItem);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void arrowHit(LivingHurtEvent event) {
        if (event.getAmount() <= 0 || event.getEntity().level().isClientSide()) return;
        DamageSource source = event.getSource();
        if (source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof ServerPlayer p
                && event.getEntity() != p) {
            blow(p, event.getEntity(), arrow.isCritArrow());
        }
    }

    @SubscribeEvent
    public static void kill(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        if (event.getSource().getEntity() instanceof ServerPlayer p && p != event.getEntity()) fire(p, "kill", event.getEntity(), null);
    }

    @SubscribeEvent
    public static void blocked(ShieldBlockEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getDamageSource().getEntity() instanceof LivingEntity attacker) {
            fire(p, "block", attacker, null);
        }
    }

    static void forget(UUID id) {
        READY.remove(id);
        PENDING_CRIT.remove(id);
    }

    public static void clear() {
        READY.clear();
        PENDING_CRIT.clear();
    }
}

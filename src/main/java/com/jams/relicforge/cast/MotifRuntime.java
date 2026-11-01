package com.jams.relicforge.cast;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.PressRules;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.RelicScheduler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import com.jams.relicforge.core.visual.ProcTheme;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs the rules of composed motifs (core.compose.MotifRule): on each cast, each hit and each
 * kill, checks the conditions and applies the actions. Per-relic bookkeeping (casts made, the
 * crescendo's build-up) and how long each caster has stood still live here, in memory.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class MotifRuntime {
    private MotifRuntime() {}

    private static final class Tally {
        int casts;
        long lastCast = Long.MIN_VALUE / 2;
        int crescendo;
        /** What the latest cast cost in its resource, refundable once (nothing for a blood-pact cast). */
        double refundable;
    }

    private record Key(UUID caster, long seed) {}

    private static final Map<Key, Tally> TALLIES = new HashMap<>();
    private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
    private static final Map<UUID, Long> STILL_SINCE = new HashMap<>();

    /** Casters with at least one tally, so unloading a mob doesn't scan every tally. */
    private static final java.util.Set<UUID> TALLIED = new java.util.HashSet<>();

    private static Tally tally(LivingEntity p, RelicGenome g) {
        TALLIED.add(p.getUUID());
        return TALLIES.computeIfAbsent(new Key(p.getUUID(), g.seed()), k -> new Tally());
    }

    /** The situation a rule is checked in, about {@code target} (null for none: rules that ask about one fail). */
    private static MotifRule.Situation situation(CastContext ctx, int casts, @javax.annotation.Nullable LivingEntity target) {
        LivingEntity p = ctx.caster();
        long now = p.level().getGameTime();
        int still = (int) Math.min(Integer.MAX_VALUE, now - STILL_SINCE.getOrDefault(p.getUUID(), now));
        return RuleFacts.situation(p, casts, still, 0, target, ctx.genome().seed());
    }

    /** What a cast is aimed at, looked up only when one of the rules asks about it. */
    @javax.annotation.Nullable
    private static LivingEntity aimedIfAsked(CastContext ctx, List<MotifRule> rules, java.util.function.Predicate<MotifRule> applies) {
        for (MotifRule r : rules) if (applies.test(r) && r.asksTarget()) return RuleFacts.aimed(ctx);
        return null;
    }

    // --- casting --------------------------------------------------------------------------------

    /**
     * A cast (not a pulse, echo or chain hop) is about to fire: count it, then apply every "cast"
     * rule that holds. Returns the firing as it should go out (harder, attuned...).
     */
    public static CastContext onCast(CastContext ctx) {
        CastContext out = atHome(rules(ctx));
        if (!ctx.echo() && ctx.depth() == 0 && ctx.caster() instanceof net.minecraft.server.level.ServerPlayer sp) {
            com.jams.relicforge.core.leaf.Path path = com.jams.relicforge.leaf.NewLeaf.path(sp);
            // New Leaf, Afterimage: every cast leaves one where you stood, facing the way you faced.
            // Its Ascendancy bends how soon and how hard, and Second Afterimage leaves another a second behind.
            if (path == com.jams.relicforge.core.leaf.Path.AFTERIMAGE && !ctx.sustained()) {
                int delay = com.jams.relicforge.leaf.ascend.AscendAfter.delay(sp);
                afterimage(out, delay, com.jams.relicforge.leaf.ascend.AscendAfter.power(sp));
                if (com.jams.relicforge.leaf.ascend.AscendAfter.twice(sp))
                    afterimage(out, delay + 20, com.jams.relicforge.leaf.ascend.AscendAfter.SECOND_POWER);
            }
            com.jams.relicforge.leaf.NewLeaf.lean(sp, com.jams.relicforge.core.leaf.Echo.Family.RELIC, com.jams.relicforge.core.leaf.Leaves.LEAN_CAST);
            com.jams.relicforge.leaf.ascend.AscendHooks.cast(sp, out); // the Ascendancies hear every cast
            // New Leaf, Hunted: the stalker watches what you lean on.
            if (path == com.jams.relicforge.core.leaf.Path.HUNTED) com.jams.relicforge.leaf.LeafHunter.watched(sp, ctx.genome().seed());
        }
        return out;
    }

    /**
     * rf281 (Jams, 92B): a player's relic of a Backrooms floor's provenance (its stock, or its Department Head's), cast on
     * that floor, has 15% more power and gives 15% of its cost back.
     */
    static CastContext atHome(CastContext ctx) {
        if (ctx.player() == null || !home(ctx.genome(), ctx.level())) return ctx;
        if (!ctx.sustained() && costToHealth(ctx.effects()) <= 0 && ctx.profile().cost() > 0) {
            EffectPrimitives.restore(ctx.caster(), ctx.profile().resource(),
                    ctx.profile().cost() * com.jams.relicforge.core.backrooms.FloorStock.HOME_REFUND);
        }
        return ctx.withIntensity(ctx.intensity() * com.jams.relicforge.core.backrooms.FloorStock.HOME_POWER);
    }

    /** Whether {@code g} carries the provenance of the Backrooms level {@code level} is (rf281). */
    public static boolean home(RelicGenome g, net.minecraft.world.level.Level level) {
        com.jams.relicforge.backrooms.BackroomsLevels.Def d = com.jams.relicforge.backrooms.BackroomsLevels.of(level);
        if (d == null) return false;
        String here = "relicforge:" + d.id();
        for (String o : com.jams.relicforge.core.axis.Provenance.originsOf(g, com.jams.relicforge.RelicContent.pool())) {
            if (com.jams.relicforge.core.axis.Provenance.levelOf(o).equals(here)) return true;
        }
        return false;
    }

    private static CastContext rules(CastContext ctx) {
        List<MotifRule> rules = ctx.effects().rules();
        if (rules.isEmpty()) return ctx;
        LivingEntity p = ctx.caster();
        long now = ctx.level().getGameTime();
        Tally t = tally(p, ctx.genome());
        t.casts++;
        MotifRule.Situation s = situation(ctx, t.casts, aimedIfAsked(ctx, rules, r -> r.when().equals("cast") || r.when().equals(PressRules.FINISHER)))
                .idle(Math.max(0, now - t.lastCast));
        t.refundable = costToHealth(ctx.effects()) > 0 ? 0 : ctx.profile().cost();

        double power = 1, strongest = 1;
        ProcTheme theme = ProcTheme.NONE;
        CastContext out = ctx;
        // rf260: a kit's last step or a hold let go is a finisher, and the "finisher" rules go off with it.
        boolean finisher = PressRules.finisher(ctx.press(), EffectPrimitives.payloadEffects(ctx.genome()));
        boolean finished = false, hushed = false;
        for (MotifRule r : rules) {
            boolean finishing = finisher && r.when().equals(PressRules.FINISHER);
            if (!r.when().equals("cast") && !finishing || !r.passes(s)) continue;
            finished |= finishing;
            for (EffectSpec a : r.actions()) {
                switch (a.type()) {
                    case "power" -> {
                        power *= a.num("multiplier", 1);
                        // rf256: the swell shows in the look of the rule that gave the most (the moon for a nocturne...).
                        if (a.num("multiplier", 1) > strongest) {
                            strongest = a.num("multiplier", 1);
                            theme = ProcTheme.ofConditions(r.conditions());
                        }
                    }
                    case "crescendo" -> {
                        double per = a.num("per", 0.15), max = a.num("max", 0.6);
                        int cap = (int) Math.round(max / Math.max(0.01, per));
                        t.crescendo = now - t.lastCast <= a.num("window", 80) ? Math.min(cap, t.crescendo + 1) : 0;
                        power *= 1 + per * t.crescendo;
                        if (t.crescendo > 0 && ctx.player() != null) {
                            ctx.player().displayClientMessage(Component.translatable("message.relicforge.crescendo",
                                    Math.round(per * t.crescendo * 100)).withStyle(ChatFormatting.GOLD), true);
                        }
                    }
                    case "cycle_element" -> out = out.withGenome(attuned(out.genome(), t.casts));
                    // Strange side step 3: Misfiled borrows another relic's element, a House Rule pays for being kept.
                    case "misfile" -> out = out.withGenome(misfiled(out.genome(), p, t.casts));
                    case "house_rule" -> power *= com.jams.relicforge.strange.HouseRules.power(ctx, a);
                    case "wraparound", "unread" -> {} // read by the shot (entity.RelicProjectile) and the cast count (CastingService)
                    case "afterimage" -> afterimage(ctx, (int) a.num("delay", 30), a.num("power", 0.6));
                    case "rewind" -> rewind(ctx, (int) a.num("delay", 60));
                    case "refund" -> {
                        refund(ctx, t, a.num("share", 0.5));
                        // rf555: a stand-still refund spends the stillness, so only the next cast is free, not every cast after.
                        if (r.has("still_for")) STILL_SINCE.put(p.getUUID(), now);
                    }
                    case "sacrifice_thrall" -> {
                        // Only with a thrall standing: the oldest crumbles into the cast.
                        if (com.jams.relicforge.summon.ThrallService.sacrifice(p)) power *= a.num("power", 1.5);
                    }
                    case "cost_to_health", "hit_power" -> {} // paid in CastingService / applied per hit
                    // rf291: the Library's Quiet Study: a silent cast (backrooms.LibraryNoise).
                    case "quiet" -> {
                        com.jams.relicforge.backrooms.LibraryNoise.hush(p, (int) a.num("ticks", 40));
                        hushed = true;
                    }
                    default -> EffectPrimitives.apply(ctx, a, null, ctx.feet());
                }
            }
        }
        t.lastCast = now;
        if (finished) finisherCue(ctx);
        if (power > 1.001 && !hushed) {
            Visuals.charge(ctx, ctx.hand(), (float) Math.min(1, power - 1));
            if (theme != ProcTheme.NONE) Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.EMPOWER, p.position(), p.position(), 0, theme.ordinal());
            else com.jams.relicforge.effect.RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, 0.7f);
        }
        return power == 1 ? out : out.withIntensity(out.intensity() * power);
    }

    /** A finisher lands: a ring breaks out from the caster's feet with a ringing crack. */
    private static void finisherCue(CastContext ctx) {
        LivingEntity p = ctx.caster();
        Visuals.ring(ctx, ctx.feet().add(0, 0.1, 0), 1.8);
        Visuals.burst(ctx, ctx.hand(), 14);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35f, 1.7f);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9f, 0.6f);
    }

    /** Channel and toggle pulses take the rules that need no bookkeeping (focus, last stand...). */
    public static CastContext onPulse(CastContext ctx) {
        List<MotifRule> rules = ctx.effects().rules();
        if (rules.isEmpty()) return ctx;
        MotifRule.Situation s = situation(ctx, 0, aimedIfAsked(ctx, rules, MotifRule::appliesToPulses));
        double power = 1;
        for (MotifRule r : rules) {
            if (!r.appliesToPulses() || !r.passes(s)) continue;
            for (EffectSpec a : r.actions()) power *= a.num("multiplier", 1);
        }
        return power == 1 ? ctx : ctx.withIntensity(ctx.intensity() * power);
    }

    /**
     * Strange side (RM11 Misfiled): the cast leads with the element of another relic the caster has on (each cast the
     * next of them in turn), the relic's own elements after it. Alone, or with nothing else elemental on, it is itself.
     */
    static RelicGenome misfiled(RelicGenome g, LivingEntity caster, int casts) {
        List<String> borrowed = new ArrayList<>();
        for (RelicGenome o : com.jams.relicforge.effect.SignatureService.equipped(caster)) {
            if (o.seed() != g.seed() && !o.elements().isEmpty() && !borrowed.contains(o.elements().get(0))) borrowed.add(o.elements().get(0));
        }
        if (borrowed.isEmpty()) return g;
        String lead = borrowed.get(Math.floorMod(casts - 1, borrowed.size()));
        List<String> e = new ArrayList<>();
        e.add(lead);
        for (String own : g.elements()) if (!own.equals(lead)) e.add(own);
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), g.payloads(), g.motifs(),
                g.modifiers(), e, g.dormant(), g.lineage(), g.name(), com.jams.relicforge.core.role.Roles.DEFAULT, "", "",
                g.signature()).withRank(g.rank());
    }

    /** Elements in turn: the nth cast leads with element n (wrapping). */
    static RelicGenome attuned(RelicGenome g, int casts) {
        List<String> e = g.elements();
        if (e.size() < 2) return g;
        int shift = Math.floorMod(casts - 1, e.size());
        List<String> rotated = new ArrayList<>(e.subList(shift, e.size()));
        rotated.addAll(e.subList(0, shift));
        return new RelicGenome(g.seed(), g.rarity(), g.level(), g.potency(), g.delivery(), g.form(), g.payloads(), g.motifs(),
                g.modifiers(), rotated, g.dormant(), g.lineage(), g.name(), com.jams.relicforge.core.role.Roles.DEFAULT, "", "",
                g.signature()).withRank(g.rank()); // the signature (and rank: a Bargain, a Graft) stays the relic's own whichever element leads
    }

    /**
     * The share of max health a blood-pact cast costs instead of its resource (0 for none). Cost
     * rules are unconditional: a cost can't depend on a roll that happens after paying.
     */
    public static double costToHealth(EffectProfile fx) {
        double share = 0;
        for (MotifRule r : fx.rules()) {
            if (!r.when().equals("cast") || !r.conditions().isEmpty()) continue;
            for (EffectSpec a : r.actions()) if (a.type().equals("cost_to_health")) share += a.num("share", 0.05);
        }
        return share;
    }

    /** Refunds a share of what the latest cast actually cost, once per cast (never on pulses). */
    private static void refund(CastContext ctx, Tally t, double share) {
        if (ctx.sustained() || t.refundable <= 0) return;
        EffectPrimitives.restore(ctx.caster(), ctx.profile().resource(), t.refundable * share);
        t.refundable = 0;
        // rf256: what comes back is mana (or stamina) gathering into the chest, not a heal.
        LivingEntity c = ctx.caster();
        Visuals.cue(ctx, com.jams.relicforge.core.visual.PowerCue.REFUND, c.getBoundingBox().getCenter(), c.position(),
                ctx.profile().resource() == com.jams.relicforge.core.cast.ResourceKind.STAMINA ? 1 : 0, 0);
    }

    /** Pays a health cost if the caster can survive it. */
    public static boolean payHealth(LivingEntity p, double share) {
        float cost = (float) (p.getMaxHealth() * share);
        boolean free = p instanceof ServerPlayer sp && sp.isCreative();
        if (p.getHealth() <= cost + 1f && !free) return false;
        if (!free) {
            p.setHealth(p.getHealth() - cost);
            com.jams.relicforge.juice.Pain.spent(p, share); // a heartbeat, not the hurt tilt
        }
        com.jams.relicforge.effect.RelicSounds.play(p.level(), p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, SoundSource.PLAYERS, 0.6f, 0.6f);
        return true;
    }

    // --- hits and kills -------------------------------------------------------------------------

    /** Which "hit" rules passed for the hit being resolved, so a critical and its riders roll together. */
    private static final java.util.IdentityHashMap<MotifRule, Boolean> HIT_ROLLS = new java.util.IdentityHashMap<>();
    /** rf295: weak, so the last creature struck (and its level) isn't kept alive by a hit long over. */
    private static java.lang.ref.WeakReference<LivingEntity> rolledFor = new java.lang.ref.WeakReference<>(null);

    private static boolean hitPasses(CastContext ctx, MotifRule r, LivingEntity target) {
        if (rolledFor.get() != target) {
            HIT_ROLLS.clear();
            rolledFor = new java.lang.ref.WeakReference<>(target);
        }
        return HIT_ROLLS.computeIfAbsent(r, k -> com.jams.relicforge.rite.FortuneService.rule(ctx.caster(), k, situation(ctx, 0, target)));
    }

    /** Multiplier for this hit from "hit" rules with hit_power (precision's criticals). */
    public static double hitMultiplier(CastContext ctx, LivingEntity target) {
        double mult = 1, strongest = 1;
        ProcTheme theme = ProcTheme.NONE;
        rolledFor.clear(); // a fresh hit: roll anew
        for (MotifRule r : ctx.effects().rules()) {
            if (!r.when().equals("hit") || r.actions().stream().noneMatch(a -> a.type().equals("hit_power"))) continue;
            if (!hitPasses(ctx, r, target)) continue;
            double m = 1;
            for (EffectSpec a : r.actions()) if (a.type().equals("hit_power")) m *= a.num("multiplier", 1);
            mult *= m;
            if (m > strongest) {
                strongest = m;
                theme = ProcTheme.of(r);
            }
        }
        if (mult > 1) {
            if (theme == ProcTheme.NONE) {
                Visuals.burst(ctx, target.getBoundingBox().getCenter(), 10);
                com.jams.relicforge.effect.RelicSounds.play(ctx.level(), target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1f, 1.2f);
            } else {
                // rf256: a rule's hit flashes in its own look (holy on the undead, a cut out of shadow from behind...).
                Visuals.proc(ctx, target, ctx.caster().getEyePosition(), theme);
            }
            onCrit(ctx, target);
        }
        return mult;
    }

    /** "crit" rules (rf33): whatever rides on a critical hit, a motif's or a stat crit's (rf34). */
    public static void onCrit(CastContext ctx, LivingEntity target) {
        for (MotifRule r : ctx.effects().rules()) {
            if (!r.when().equals("crit") || !r.passes(situation(ctx, 0, target))) continue;
            boolean applied = false;
            for (EffectSpec a : r.actions()) {
                if (MOTIF_ONLY.contains(a.type())) continue;
                EffectPrimitives.apply(ctx, a, target, target.position());
                applied = true;
            }
            if (applied) procFlash(ctx, r, target);
        }
    }

    /** rf256: a rule that did something to a creature flashes on it in its look, when it has one (core.visual.ProcTheme). */
    private static void procFlash(CastContext ctx, MotifRule r, LivingEntity target) {
        ProcTheme theme = ProcTheme.of(r);
        if (theme != ProcTheme.NONE) Visuals.proc(ctx, target, ctx.caster().getEyePosition(), theme);
    }

    /** Actions that only mean something to the motif runtime itself (never applied to a target). */
    private static final java.util.Set<String> MOTIF_ONLY = java.util.Set.of("hit_power", "power", "crescendo", "cycle_element",
            "afterimage", "rewind", "cost_to_health", "refund", "sacrifice_thrall", "quiet", "wraparound", "misfile", "house_rule", "unread");

    private static final java.util.Map<java.util.UUID, java.util.Map<MotifRule, Long>> READY = new java.util.HashMap<>();

    /** A hit or kill rule with a "cooldown" (seconds) waits that long per caster before it goes off again (step 7c). */
    private static boolean ready(CastContext ctx, MotifRule r) {
        if (!r.has("cooldown")) return true;
        long now = ctx.level().getGameTime();
        var mine = READY.computeIfAbsent(ctx.caster().getUUID(), k -> new java.util.HashMap<>());
        if (mine.getOrDefault(r, Long.MIN_VALUE) > now) return false;
        mine.put(r, now + Math.round(r.cond("cooldown", 0) * 20));
        return true;
    }

    /** After a hit lands: the other "hit" actions, and the "kill" rules if it died. */
    public static void afterHit(CastContext ctx, LivingEntity target, boolean killed) {
        List<MotifRule> rules = ctx.effects().rules();
        if (rules.isEmpty()) return;
        Tally t = tally(ctx.caster(), ctx.genome());
        for (MotifRule r : rules) {
            boolean passes;
            if (r.when().equals("hit")) passes = hitPasses(ctx, r, target);
            else if (killed && r.when().equals("kill")) passes = r.passes(situation(ctx, 0, target));
            else continue;
            if (!passes || !ready(ctx, r)) continue;
            boolean applied = false;
            for (EffectSpec a : r.actions()) {
                switch (a.type()) {
                    // A kill that buds a copy (the Annex's Recursion, step 7c); never from a copy, or kills would chain.
                    case "afterimage" -> {
                        if (r.when().equals("kill") && !ctx.echo()) afterimage(ctx, (int) a.num("delay", 30), a.num("power", 0.6));
                    }
                    case "hit_power", "power", "crescendo", "cycle_element", "rewind", "cost_to_health", "sacrifice_thrall", "quiet",
                         "wraparound", "misfile", "house_rule", "unread" -> {}
                    case "refund" -> refund(ctx, t, a.num("share", 0.5));
                    default -> {
                        EffectPrimitives.apply(ctx, a, target, target.position());
                        applied = true;
                    }
                }
            }
            // A rule that also raised the hit already flashed in hitMultiplier.
            if (applied && r.actions().stream().noneMatch(a -> a.type().equals("hit_power"))) procFlash(ctx, r, target);
        }
    }

    // --- echoes and copies ----------------------------------------------------------------------

    /** An afterimage stays where you stood and casts the power again from there, weaker. */
    private static void afterimage(CastContext ctx, int delay, double power) {
        ServerLevel level = ctx.level();
        Vec3 feet = ctx.feet(), look = ctx.look();
        Vec3 shade = feet.add(0, 1.2, 0);
        Visuals.summon(level, ctx.genome(), shade, true);
        com.jams.relicforge.leaf.ascend.AscendAfter.left(ctx, feet, delay);
        CastContext later = ctx.from(feet, look).asEcho().withIntensity(ctx.intensity() * power);
        RelicScheduler.repeat(5, Math.max(1, (delay + 4) / 5), 5, i -> {
            if (ctx.caster().isRemoved() || ctx.caster().level() != level) return;
            Visuals.summon(level, ctx.genome(), shade, false);
            if ((i + 1) * 5 >= delay) {
                Visuals.summon(level, ctx.genome(), shade, true);
                com.jams.relicforge.effect.RelicSounds.play(level, feet.x, feet.y, feet.z, SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.7f, 1.3f);
                com.jams.relicforge.leaf.ascend.AscendAfter.firing(ctx, feet, () -> EffectRunner.fire(later));
            }
        });
    }

    /** A while after casting, the caster snaps back to where they cast it. */
    private static void rewind(CastContext ctx, int delay) {
        LivingEntity p = ctx.caster();
        ServerLevel level = ctx.level();
        Vec3 from = p.position();
        float yRot = p.getYRot(), xRot = p.getXRot();
        Visuals.summon(level, ctx.genome(), from.add(0, 0.2, 0), true);
        RelicScheduler.repeat(10, Math.max(1, (delay + 9) / 10), 10, i -> {
            if (p.isRemoved() || !p.isAlive() || p.level() != level) return;
            Visuals.summon(level, ctx.genome(), from.add(0, 0.2, 0), false);
            if ((i + 1) * 10 >= delay) {
                Visuals.blink(ctx, p.position(), from, 1.0);
                Movement.place(p, level, from, yRot, xRot);
                p.fallDistance = 0;
                com.jams.relicforge.effect.RelicSounds.play(level, from.x, from.y, from.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
        });
    }

    // --- bookkeeping ----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        track(p);
    }

    /** Notes whether a caster moved this tick (for focus and other stand-still rules). Bearers call it too. */
    public static void track(LivingEntity e) {
        Vec3 pos = e.position();
        Vec3 last = LAST_POS.put(e.getUUID(), pos);
        if (last == null || last.distanceToSqr(pos) > 0.0004) STILL_SINCE.put(e.getUUID(), e.level().getGameTime());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    /** A mob caster unloading or dying takes its bookkeeping with it. */
    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity e && !(e instanceof ServerPlayer)) {
            if (LAST_POS.containsKey(e.getUUID()) || TALLIED.contains(e.getUUID())) forget(e.getUUID());
        }
    }

    private static void forget(UUID id) {
        LAST_POS.remove(id);
        STILL_SINCE.remove(id);
        if (TALLIED.remove(id)) TALLIES.keySet().removeIf(k -> k.caster().equals(id));
    }

    public static void clear() {
        TALLIES.clear();
        TALLIED.clear();
        LAST_POS.clear();
        STILL_SINCE.clear();
    }
}

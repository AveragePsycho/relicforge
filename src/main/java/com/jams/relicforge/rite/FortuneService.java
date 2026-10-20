package com.jams.relicforge.rite;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.cast.PressBindings;
import com.jams.relicforge.cast.RuleFacts;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.cast.CastBindings;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.fortune.Charm;
import com.jams.relicforge.core.fortune.Fortune;
import com.jams.relicforge.core.fortune.FortunePanel;
import com.jams.relicforge.core.fortune.FortuneSpec;
import com.jams.relicforge.core.generation.RelicComposer;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.FortuneRite;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.ui.panel.Page;
import com.jams.relicforge.core.ui.panel.PanelAction;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.summon.ThrallService;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Fortune rite in play (core.rite.FortuneRite, rf453). The relic's state (core.fortune.Fortune) lives on
 * its stack; this service bends the mod's chance moments through it while the relic is equipped:
 * <ul>
 *   <li>crits ({@link #crit}, from stats.StatEffects): the rabbit's foot;</li>
 *   <li>blows aimed at the bearer ({@link #attacked}): the horseshoe;</li>
 *   <li>a kill's drops ({@link #drops}): the four-leaf clover;</li>
 *   <li>the relic's own chance rolls ({@link #proc}, from RiteRuntime and MotifRuntime) and a double-or-nothing
 *       toss ({@link #coin}): the lucky coin;</li>
 *   <li>relic and shard drops ({@link #treasure}, from loot.RelicDropModifier): the cat's eye;</li>
 *   <li>a killing blow ({@link #dying}): the wishbone.</li>
 * </ul>
 * Luck refills over time and with kills, which also turn up charms. Debt brings misfortune back on the
 * same moments. Jinxes ({@link #jinx}: the jinx payload, or passing the curse) live in memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class FortuneService {
    private FortuneService() {}

    /** On the relic stack: its fortune as JSON (core.fortune.Fortune). */
    public static final String TAG = "RelicFortune";
    public static final int LUCK_RGB = FortunePanel.LUCK_RGB, CURSE_RGB = FortunePanel.DEBT_RGB;
    /** A double-or-nothing toss: heads deals this much, tails this much. */
    public static final double HEADS = 2.0, TAILS = 0.1;
    public static final String DOUBLE_OR_NOTHING = "double_or_nothing";
    /** How far a passed curse reaches. */
    static final double PASS_RANGE = 24;

    /**
     * A creature's bad luck: until when (game time), how bad, and who laid it. A passed curse carries the debt it took
     * ({@code debt}, from relic {@code relic}): if the creature outlives the jinx, the debt comes back to whoever passed it.
     */
    record Jinx(long until, double strength, @Nullable UUID by, double debt, long relic) {}

    private static final Map<UUID, Jinx> JINXED = new ConcurrentHashMap<>();
    /** Players in a Lucky Streak: until when (game time). */
    private static final Map<UUID, Long> STREAKS = new ConcurrentHashMap<>();
    /** In a player's persistent data: when their wishbone is ready again (game time), so a relog doesn't rest it. */
    static final String WISHBONE_TAG = "RelicforgeWishboneReady";
    /** When each player last heard about their luck on the action bar, so a flurry of bends doesn't flood it. */
    private static final Map<UUID, Long> TOLD = new ConcurrentHashMap<>();

    public static final RiteHandler HANDLER = new RiteHandler() {
        @Override
        public Targeting.Hit cast(CastContext ctx, Rite rite) {
            if (ctx.caster() instanceof ServerPlayer p && !ctx.echo() && ctx.depth() == 0) castBy(ctx, p, rite);
            return Targeting.Hit.none();
        }

        /** Passing the curse with no foe in your sights: refused before it's paid for. */
        @Override
        public Component refusal(ServerPlayer player, RelicGenome genome, Rite rite, @Nullable String action) {
            if (!FortuneRite.PASS.equals(action)) return null;
            return passTarget(CastContext.of(player, genome, 1.0), player) == null
                    ? Component.translatable("message.relicforge.rite.fortune.pass_none") : null;
        }

        @Override
        public List<CastBindings.Action> actions(ServerPlayer player, RelicGenome genome, Rite rite) {
            ItemStack stack = stackFor(player, genome.seed());
            return FortuneRite.actions(!stack.isEmpty() && read(stack, FortuneSpec.of(rite)).debt() > 0);
        }

        /** The relic's own kill: luck on top of what any kill brings. */
        @Override
        public void trigger(CastContext ctx, Rite rite, String trigger, LivingEntity subject) {
            if (!trigger.equals(Rite.KILL) || !(ctx.caster() instanceof ServerPlayer p)) return;
            FortuneSpec spec = FortuneSpec.of(rite);
            if (spec.relicKill() <= 0) return;
            ItemStack stack = stackFor(p, ctx.genome().seed());
            if (!stack.isEmpty()) write(stack, read(stack, spec).gain(spec.relicKill(), spec));
        }

        @Override
        public Page panel(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, Map<String, String> view) {
            FortuneSpec spec = FortuneSpec.of(rite);
            Fortune f = read(stack, spec);
            return FortunePanel.page(f, spec, streakLeft(player), player.experienceLevel, shiftTexts(genome));
        }

        @Override
        public void apply(ServerPlayer player, ItemStack stack, RelicGenome genome, Rite rite, PanelAction action, Map<String, String> view) {
            FortuneSpec spec = FortuneSpec.of(rite);
            Fortune f = read(stack, spec);
            FortunePanel.Result r = FortunePanel.apply(f, spec, action);
            Fortune after = r.after();
            if (r.change() != null && r.change().what().equals(FortunePanel.PAY)) {
                int levels = FortunePanel.payable(f, player.experienceLevel);
                if (levels <= 0) return;
                player.giveExperienceLevels(-levels);
                after = f.payWithLevels(levels);
                tell(player, Component.translatable("message.relicforge.rite.fortune.paid", levels, (int) Math.ceil(after.debt())), true);
                com.jams.relicforge.effect.RelicSounds.play(player.level(), player.getX(), player.getY(), player.getZ(),
                        SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.6f, 0.6f);
            } else if (r.change() != null && r.change().what().equals(FortunePanel.REROLL)) {
                reroll(player, stack, genome, spec, f, r.change().index());
                return;
            }
            if (!after.equals(f)) write(stack, after);
        }
    };

    // --- the relic's state -----------------------------------------------------------------------------------

    /** The relic's fortune, fitted to its spec (a new one's starter charms given). */
    public static Fortune read(ItemStack stack, FortuneSpec spec) {
        CompoundTag tag = stack.getTag();
        Fortune f = tag == null || !tag.contains(TAG) ? Fortune.EMPTY : Fortune.fromJson(tag.getString(TAG));
        return f.fitted(spec);
    }

    public static void write(ItemStack stack, Fortune f) {
        stack.getOrCreateTag().putString(TAG, f.toJson());
    }

    /** A player's Fortune relic: the first equipped one whose rite is fortune, with its stack. */
    record Held(RelicGenome genome, Rite rite, FortuneSpec spec, ItemStack stack) {
        Fortune fortune() {
            return read(stack, spec);
        }

        void save(Fortune f) {
            write(stack, f);
        }
    }

    /**
     * The stack of {@code p}'s relic {@code seed} to keep its fortune on, or empty: an emblem member's stack is a
     * time-locked copy (SpatialCore.seatStack), so a Fortune relic bound in an emblem keeps no luck and bends nothing.
     */
    static ItemStack stackFor(Player p, long seed) {
        return ThrallService.keptStack(p, seed);
    }

    @Nullable
    static Held held(Player p) {
        for (RelicGenome g : com.jams.relicforge.effect.SignatureService.equipped(p)) {
            Rite rite = g.signature().rite();
            if (!rite.kind().equals(FortuneRite.ID)) continue;
            ItemStack stack = stackFor(p, g.seed());
            if (stack.isEmpty()) continue;
            return new Held(g, rite, FortuneSpec.of(rite), stack);
        }
        return null;
    }

    static boolean streaking(Player p) {
        Long until = STREAKS.get(p.getUUID());
        return until != null && p.level().getGameTime() < until;
    }

    static int streakLeft(Player p) {
        Long until = STREAKS.get(p.getUUID());
        return until == null ? 0 : (int) Math.max(0, Math.ceil((until - p.level().getGameTime()) / 20.0));
    }

    /**
     * Tries {@code bend} for {@code p}'s Fortune relic: the set charm's odds, paid in luck or debt. Shows the
     * bend at {@code at} and saves what it spent.
     */
    static boolean bend(Player p, Charm.Bend bend, @Nullable Vec3 at) {
        return bend(p, bend, at, () -> true);
    }

    /**
     * As {@link #bend}, but the bend is only paid for if {@code works} (run once the odds came up and it's affordable)
     * says the turned moment gave something: a reroll that drew a drop, a kill with loot that can double.
     */
    static boolean bend(Player p, Charm.Bend bend, @Nullable Vec3 at, java.util.function.BooleanSupplier works) {
        if (!(p instanceof ServerPlayer sp)) return false;
        Held h = held(p);
        if (h == null) return false;
        Fortune f = h.fortune();
        Fortune.Bent b = f.bend(bend, h.spec(), p.getRandom().nextDouble(), streaking(p));
        if (!b.bent() || !works.getAsBoolean()) return false;
        h.save(b.after());
        lucky(sp, at == null ? p.getBoundingBox().getCenter() : at, bend, b.after(), h.spec(), b.borrowed());
        return true;
    }

    /** Whether debt turns this moment against {@code p} (and shows it). */
    static boolean unlucky(Player p, @Nullable Vec3 at) {
        if (!(p instanceof ServerPlayer sp)) return false;
        Held h = held(p);
        if (h == null) return false;
        Fortune f = h.fortune();
        if (p.getRandom().nextDouble() >= f.misfortune(h.spec())) return false;
        Vec3 spot = at == null ? p.getBoundingBox().getCenter() : at;
        Visuals.tinted(sp.serverLevel(), CURSE_RGB, PowerCue.FIZZLE, spot, spot, 0.6f, 0);
        com.jams.relicforge.effect.RelicSounds.play(sp.level(), spot.x, spot.y, spot.z, SoundEvents.WITCH_AMBIENT, SoundSource.PLAYERS, 0.35f, 1.6f);
        notice(sp, Component.translatable("message.relicforge.rite.fortune.misfortune", (int) Math.ceil(f.debt())).withStyle(ChatFormatting.DARK_PURPLE));
        return true;
    }

    private static void lucky(ServerPlayer p, Vec3 at, Charm.Bend bend, Fortune after, FortuneSpec spec, boolean borrowed) {
        ServerLevel level = p.serverLevel();
        Visuals.tinted(level, borrowed ? CURSE_RGB : LUCK_RGB, bend == Charm.Bend.MISS ? PowerCue.DEFLECT : PowerCue.PROC, at, at, 0.7f, 0);
        com.jams.relicforge.effect.RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.5f);
        Component line = borrowed
                ? Component.translatable("message.relicforge.rite.fortune.borrowed", bendName(bend), (int) Math.ceil(after.debt()), spec.debtCap())
                        .withStyle(ChatFormatting.LIGHT_PURPLE)
                : Component.translatable("message.relicforge.rite.fortune.lucky", bendName(bend), (int) Math.floor(after.luck()), spec.maxLuck())
                        .withStyle(ChatFormatting.GOLD);
        notice(p, line);
    }

    static Component bendName(Charm.Bend bend) {
        return Component.translatable("panel.relicforge.fortune.bend." + bend.name().toLowerCase(java.util.Locale.ROOT));
    }

    /** An action-bar line, at most twice a second. */
    private static void notice(ServerPlayer p, Component line) {
        long now = p.level().getGameTime();
        Long last = TOLD.get(p.getUUID());
        if (last != null && now - last < 10) return;
        TOLD.put(p.getUUID(), now);
        p.displayClientMessage(line, true);
    }

    private static void tell(ServerPlayer p, Component line, boolean bar) {
        p.displayClientMessage(line, bar);
    }

    // --- casting ---------------------------------------------------------------------------------------------

    static void castBy(CastContext ctx, ServerPlayer player, Rite rite) {
        FortuneSpec spec = FortuneSpec.of(rite);
        ItemStack stack = stackFor(player, ctx.genome().seed());
        if (stack.isEmpty()) return;
        Fortune f = read(stack, spec);
        String action = PressBindings.taken(player, ctx.genome());
        if (FortuneRite.PASS.equals(action)) {
            passCurse(ctx, player, stack, spec, f);
            return;
        }
        int seconds = Math.max(1, spec.streak());
        STREAKS.put(player.getUUID(), ctx.level().getGameTime() + seconds * 20L);
        write(stack, f);
        Vec3 at = player.getBoundingBox().getCenter();
        Visuals.tinted(ctx.level(), LUCK_RGB, PowerCue.EMPOWER, at, at, 1.2f, 0);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.9f, 1.2f);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), at.x, at.y, at.z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7f, 1.8f);
        tell(player, Component.translatable("message.relicforge.rite.fortune.streak", seconds, (int) Math.floor(f.luck()))
                .withStyle(ChatFormatting.GOLD), true);
    }

    /** Sneak-cast in debt: the creature you look at takes your bad luck as a jinx, and the debt is gone. */
    static void passCurse(CastContext ctx, ServerPlayer player, ItemStack stack, FortuneSpec spec, Fortune f) {
        if (f.debt() <= 0) return;
        LivingEntity aimed = passTarget(ctx, player);
        if (aimed == null) {
            com.jams.relicforge.juice.Juice.refused(player, Component.translatable("message.relicforge.rite.fortune.pass_none").withStyle(ChatFormatting.GRAY));
            return;
        }
        FortuneRite.Curse curse = FortuneRite.curse(f.debt(), spec.debtCap());
        jinx(player, aimed, curse.seconds() * 20, curse.strength());
        JINXED.computeIfPresent(aimed.getUUID(), (k, j) -> new Jinx(j.until(), j.strength(), j.by(), j.debt() + f.debt(), ctx.genome().seed()));
        write(stack, f.withDebt(0));
        Visuals.tether(ctx, player.getEyePosition(), aimed.getBoundingBox().getCenter());
        tell(player, Component.translatable("message.relicforge.rite.fortune.passed", aimed.getDisplayName(), curse.seconds())
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** The creature aimed at that would take a passed curse, or null. */
    @Nullable
    static LivingEntity passTarget(CastContext ctx, ServerPlayer player) {
        LivingEntity aimed = RuleFacts.aimed(ctx);
        // Only a foe takes a curse: a monster, something after you, or a player you may fight. A chicken won't do.
        boolean foe = aimed instanceof Enemy || (aimed instanceof Mob m && m.getTarget() == player)
                || (aimed instanceof Player other && com.jams.relicforge.support.Allies.foe(player, other));
        if (aimed == null || aimed == player || !foe || EffectPrimitives.boss(aimed) || aimed.distanceTo(player) > PASS_RANGE) return null;
        return aimed;
    }

    // --- jinxes ----------------------------------------------------------------------------------------------

    /** Turns {@code target}'s luck bad for {@code ticks} (the jinx payload; a passed curse). A stronger or longer jinx wins. */
    public static void jinx(@Nullable LivingEntity by, LivingEntity target, int ticks, double strength) {
        if (!target.isAlive() || ticks <= 0 || EffectPrimitives.boss(target)) return;
        long until = target.level().getGameTime() + ticks;
        double s = Math.max(0, Math.min(0.6, strength));
        JINXED.merge(target.getUUID(), new Jinx(until, s, by == null ? null : by.getUUID(), 0, 0),
                (a, b) -> new Jinx(Math.max(a.until(), b.until()), Math.max(a.strength(), b.strength()), a.debt() > 0 ? a.by() : b.by(),
                        a.debt(), a.relic()));
        if (target.level() instanceof ServerLevel level) {
            Vec3 c = target.getBoundingBox().getCenter();
            Visuals.tinted(level, CURSE_RGB, PowerCue.GRAVE_MARK, c, c, target.getBbWidth(), 0);
            com.jams.relicforge.effect.RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.6f, 0.5f);
        }
    }

    /** How jinxed {@code e} is (0: not). */
    public static double jinxed(LivingEntity e) {
        Jinx j = JINXED.get(e.getUUID());
        return j == null || e.level().getGameTime() >= j.until() ? 0 : j.strength();
    }

    // --- the chance moments ----------------------------------------------------------------------------------

    /**
     * A player's stat crit roll ({@code rolled}) after luck: a jinxed target is crit likelier, the rabbit's foot
     * turns a miss into a crit, and debt may spoil one.
     */
    public static boolean crit(Player p, @Nullable LivingEntity target, boolean rolled) {
        if (p.level().isClientSide()) return rolled;
        Vec3 at = target == null ? null : target.getBoundingBox().getCenter();
        if (!rolled && target != null && jinxed(target) > 0 && p.getRandom().nextDouble() < jinxed(target)) return true;
        if (rolled) return !unlucky(p, at);
        return bend(p, Charm.Bend.CRIT, at);
    }

    /**
     * One of a relic's own chance rolls ({@code rolled}: a hit rite's, a chance rule's) after luck: the lucky coin
     * may turn a failed one, debt may spoil a good one. {@code bendable}: whether only the chance failed it.
     */
    public static boolean proc(LivingEntity caster, boolean rolled, boolean bendable) {
        if (!(caster instanceof ServerPlayer p)) return rolled;
        if (rolled) return !unlucky(p, null);
        return bendable && bend(p, Charm.Bend.PROC, null);
    }

    /** A chance rule's roll for a hit (MotifRuntime), bent like any proc. */
    public static boolean rule(LivingEntity caster, MotifRule rule, MotifRule.Situation s) {
        boolean passes = rule.passes(s);
        if (!rule.has("chance") || held0(caster)) return passes;
        return proc(caster, passes, !passes && rule.passes(s.withRoll(0)));
    }

    /** True when a caster has no Fortune relic to consult (the common case, kept cheap). */
    private static boolean held0(LivingEntity caster) {
        return !(caster instanceof ServerPlayer p) || held(p) == null;
    }

    /**
     * A double-or-nothing relic's toss for this hit (PayloadApplier): heads doubles it, tails barely scratches.
     * Loaded dice weigh it; the lucky coin can turn tails; 1 for every other relic.
     */
    public static double coin(CastContext ctx, LivingEntity target) {
        if (!ctx.genome().activeMotifs().contains(DOUBLE_OR_NOTHING) || ctx.depth() > 0) return 1;
        double odds = ctx.genome().activeModifiers().contains(FortuneRite.LOADED_DICE) ? 0.6 : 0.5;
        boolean heads = ctx.level().getRandom().nextDouble() < odds;
        if (ctx.caster() instanceof ServerPlayer p) {
            heads = proc(p, heads, !heads);
        }
        Vec3 c = target.getBoundingBox().getCenter();
        if (heads) {
            Visuals.tinted(ctx.level(), LUCK_RGB, PowerCue.CRIT, c, c, target.getBbWidth(), 0);
            com.jams.relicforge.effect.RelicSounds.play(ctx.level(), c.x, c.y, c.z, SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.8f, 2.0f);
            return HEADS;
        }
        Visuals.tinted(ctx.level(), 0x8A8070, PowerCue.FIZZLE, c, c, target.getBbWidth() * 0.6f, 0);
        com.jams.relicforge.effect.RelicSounds.play(ctx.level(), c.x, c.y, c.z, SoundEvents.CHAIN_FALL, SoundSource.PLAYERS, 0.6f, 0.8f);
        return TAILS;
    }

    /**
     * A slain creature dropped no relic or shard (loot.RelicDropModifier): the cat's eye may roll for one again
     * ({@code reroll}), and is only paid for when that roll draws something.
     */
    public static <T> java.util.Optional<T> treasure(@Nullable Player killer, LivingEntity dead, java.util.function.Supplier<java.util.Optional<T>> reroll) {
        if (killer == null || killer.level().isClientSide()) return java.util.Optional.empty();
        java.util.Optional<T>[] got = new java.util.Optional[] {java.util.Optional.empty()};
        bend(killer, Charm.Bend.TREASURE, dead.getBoundingBox().getCenter(), () -> (got[0] = reroll.get()).isPresent());
        return got[0];
    }

    /** Blows aimed at a Fortune bearer may miss (the horseshoe); a jinxed creature's blows miss anyone sometimes. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void attacked(LivingAttackEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide() || event.isCanceled() || (JINXED.isEmpty() && !(victim instanceof Player))) return;
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == victim) return;
        // A blow that would do nothing anyway (grace ticks, immunity, a raised shield, no damage) spends no luck.
        if (victim.invulnerableTime > 10 || victim.isInvulnerableTo(event.getSource()) || victim.isDeadOrDying() || event.getAmount() <= 0) return;
        if (victim instanceof Player pv && (pv.getAbilities().invulnerable || (pv.isBlocking()
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_SHIELD)))) return;
        double j = jinxed(attacker);
        if (j > 0 && victim.getRandom().nextDouble() < j) {
            event.setCanceled(true);
            whiff(victim, CURSE_RGB);
            return;
        }
        if (victim instanceof Player p && bend(p, Charm.Bend.MISS, victim.getBoundingBox().getCenter())) {
            event.setCanceled(true);
            whiff(victim, LUCK_RGB);
        }
    }

    private static void whiff(LivingEntity victim, int rgb) {
        if (!(victim.level() instanceof ServerLevel level)) return;
        Vec3 c = victim.getBoundingBox().getCenter();
        Visuals.tinted(level, rgb, PowerCue.DEFLECT, c, c, victim.getBbWidth(), 0);
        com.jams.relicforge.effect.RelicSounds.play(level, c.x, c.y, c.z, SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    /** In debt, a blow that lands on you may land hard (half again). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void hurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == p) return;
        if (unlucky(p, p.getBoundingBox().getCenter())) event.setAmount(event.getAmount() * 1.5f);
    }

    /** The wishbone takes a killing blow, when it's set, rested and paid for. */
    @SubscribeEvent
    public static void dying(LivingDeathEvent event) {
        // NORMAL: after the free saves (undying, a fatal rite) have had their turn. /kill, the void and a duel are final.
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p)) return;
        if (event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) || com.jams.relicforge.effect.DuelService.duelling(p)) return;
        Held h = held(p);
        if (h == null) return;
        Fortune f = h.fortune();
        Charm bone = f.setFor(Charm.Bend.FATE);
        if (bone == null) return;
        long now = p.level().getGameTime();
        if (now < p.getPersistentData().getLong(WISHBONE_TAG)) return;
        int grade = f.grade(bone);
        Fortune.Bent b = f.pay(h.spec().cost(bone, grade), h.spec());
        if (!b.bent()) return;
        event.setCanceled(true);
        h.save(b.after());
        p.getPersistentData().putLong(WISHBONE_TAG, now + Charm.wishboneRest(grade) * 20L);
        p.setHealth(Math.max(1, (float) (p.getMaxHealth() * Charm.WISHBONE_HEALTH)));
        p.invulnerableTime = com.jams.relicforge.core.compose.MendRules.UNDYING_GRACE;
        p.clearFire();
        Vec3 c = p.getBoundingBox().getCenter();
        Visuals.tinted(p.serverLevel(), LUCK_RGB, PowerCue.UNDYING_SAVE, c, c, 1.2f, 0);
        com.jams.relicforge.effect.RelicSounds.play(p.level(), c.x, c.y, c.z, SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.5f, 1.4f);
        com.jams.relicforge.juice.Juice.banner(p, Component.translatable("message.relicforge.rite.fortune.wishbone"),
                Component.translatable("message.relicforge.rite.fortune.wishbone_line", Charm.wishboneRest(grade)), LUCK_RGB, "banner");
    }

    /** A kill brings luck and maybe a charm; a jinxed creature's death is remembered for its drops. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void died(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide() || event.isCanceled()) return;
        // A curse's creature died in time: its debt is settled and never comes back.
        JINXED.computeIfPresent(dead.getUUID(), (k, j) -> new Jinx(j.until(), j.strength(), j.by(), 0, j.relic()));
        if (event.getSource().getEntity() instanceof ServerPlayer killer && killer != dead && !(dead instanceof Player) && farmed(dead) < 1) {
            Held h = held(killer);
            if (h != null) {
                Fortune f = h.fortune().gain(h.spec().killLuck(), h.spec());
                Fortune.Quarry q = quarry(dead);
                SeededRandom rng = new SeededRandom(killer.getRandom().nextLong());
                // A chunk that has given a lot lately (a farm) turns up charms as rarely as it gives relics.
                if (rng.chance(Fortune.findChance(h.spec(), q) * com.jams.relicforge.loot.ChunkRelicBudget.killShare(dead))) {
                    Charm c = Fortune.pick(h.spec(), q, rng.fork("charm"));
                    int before = f.grade(c);
                    f = f.withFound(c, h.spec());
                    found(killer, c, before, f.grade(c), f.copies(c));
                }
                h.save(f);
            }
        }
        if (dead instanceof Player) STREAKS.remove(dead.getUUID());
    }

    /** 1 for a kill that brings no luck: a brood spawn, a boss's shed, a thrall, a power's summon (as StatEvents.death). */
    static int farmed(LivingEntity e) {
        if (e instanceof com.jams.relicforge.entity.Facsimile f && (f.isMinion() || f.isThrall())) return 1;
        return com.jams.relicforge.effect.Summons.summoned(e) ? 1 : 0;
    }

    static Fortune.Quarry quarry(LivingEntity e) {
        return new Fortune.Quarry(e instanceof Enemy, e instanceof Animal, e instanceof FlyingAnimal || e instanceof net.minecraft.world.entity.FlyingMob,
                EffectPrimitives.boss(e), e instanceof com.jams.relicforge.entity.Facsimile);
    }

    private static void found(ServerPlayer p, Charm c, int before, int after, int copies) {
        Component name = Component.translatable("charm.relicforge.grade." + Charm.GRADES.get(Math.max(0, after)))
                .append(" ").append(Component.translatable("charm.relicforge." + c.id()));
        Component line = before < 0 ? Component.translatable("message.relicforge.rite.fortune.found_new")
                : after > before ? Component.translatable("message.relicforge.rite.fortune.found_grade")
                : Component.translatable("message.relicforge.rite.fortune.found_copy", copies);
        com.jams.relicforge.juice.Juice.banner(p, name, line, LUCK_RGB, "drop_rare");
        SpatialCore.get(p).ifPresent(SpatialCore::markAllDirty);
    }

    /** A creature a Fortune bearer killed may drop twice (the clover); one that died jinxed always does. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void drops(LivingDropsEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide() || dead instanceof Player || EffectPrimitives.boss(dead) || event.getDrops().isEmpty()) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer) || farmed(dead) > 0) return;
        // Only what a creature drops as loot doubles, never what it carried: a chested mount's pack, a piglin's or an
        // allay's hoard, a mob that picks things up.
        if (dead instanceof net.minecraft.world.entity.animal.horse.AbstractChestedHorse || dead instanceof net.minecraft.world.entity.npc.InventoryCarrier
                || (dead instanceof Mob m && m.canPickUpLoot())) return;
        List<ItemEntity> extra = new ArrayList<>();
        for (ItemEntity drop : event.getDrops()) {
            ItemStack s = drop.getItem();
            // Plain loot only: gear, relics, shards and keepsakes carry tags and never double.
            if (s.isEmpty() || s.hasTag()) continue;
            ItemEntity copy = new ItemEntity(dead.level(), drop.getX(), drop.getY(), drop.getZ(), s.copy());
            copy.setDefaultPickUpDelay();
            extra.add(copy);
        }
        if (extra.isEmpty()) return;
        boolean twice = jinxed(dead) > 0 || bend(killer, Charm.Bend.DROPS, dead.getBoundingBox().getCenter());
        if (twice) event.getDrops().addAll(extra);
    }

    /** Luck refills each second; streaks and jinxes run out. */
    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        Held h = held(p);
        if (h == null) {
            STREAKS.remove(p.getUUID());
            return;
        }
        Fortune f = h.fortune();
        Fortune next = f.gain(1.0 / h.spec().regenSeconds(), h.spec());
        if (!next.equals(f)) h.save(next);
        if (next.luck() >= h.spec().maxLuck()) com.jams.relicforge.advancement.CodeAdvancements.award(p, "cornerstones/fortune");
        if (streaking(p) && p.level() instanceof ServerLevel level) {
            Vec3 c = p.position().add(0, p.getBbHeight() * 0.6, 0);
            Visuals.tinted(level, LUCK_RGB, PowerCue.BOON, c, c, 0.6f, 0);
        }
    }

    @SubscribeEvent
    public static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || JINXED.isEmpty()) return;
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getTickCount() % 10 != 0) return;
        long now = server.overworld().getGameTime();
        Iterator<Map.Entry<UUID, Jinx>> it = JINXED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Jinx> e = it.next();
            Jinx j = e.getValue();
            if (now < j.until()) continue;
            it.remove();
            if (j.debt() > 0 && j.by() != null) curseReturns(server, e.getKey(), j);
        }
        // Every jinxed creature shows it: a dull purple wisp over its head.
        for (ServerLevel level : server.getAllLevels()) {
            for (UUID id : JINXED.keySet()) {
                if (!(level.getEntity(id) instanceof LivingEntity e) || !e.isAlive()) continue;
                Vec3 top = e.position().add(0, e.getBbHeight() + 0.3, 0);
                Visuals.tinted(level, CURSE_RGB, PowerCue.FIZZLE, top, top, 0.3f, 0);
            }
        }
    }

    /** A passed curse's creature outlived the jinx (or wandered off): the debt comes back to whoever passed it. */
    private static void curseReturns(net.minecraft.server.MinecraftServer server, UUID creature, Jinx j) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(creature) instanceof LivingEntity e && !e.isAlive()) return; // it died after all
        }
        ServerPlayer p = server.getPlayerList().getPlayer(j.by());
        if (p == null) return;
        ItemStack stack = stackFor(p, j.relic());
        if (stack.isEmpty()) return;
        RelicGenome g = RelicNbt.fromStack(stack).orElse(null);
        if (g == null || !g.signature().rite().kind().equals(FortuneRite.ID)) return;
        FortuneSpec spec = FortuneSpec.of(g.signature().rite());
        Fortune f = read(stack, spec);
        write(stack, f.withDebt(Math.min(spec.debtCap(), f.debt() + j.debt())));
        tell(p, Component.translatable("message.relicforge.rite.fortune.curse_back", (int) Math.ceil(j.debt())).withStyle(ChatFormatting.DARK_PURPLE), true);
        Vec3 c = p.getBoundingBox().getCenter();
        Visuals.tinted(p.serverLevel(), CURSE_RGB, PowerCue.FIZZLE, c, c, 1f, 0);
    }

    // --- Mythic: rerolling a shift ---------------------------------------------------------------------------

    /** The relic's dormant shifts, described for the reroll buttons. */
    static List<Map<String, Object>> shiftTexts(RelicGenome g) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Mutation m : g.dormant()) {
            Map<String, Object> what = m.kind() == Mutation.Kind.ADD_ENTRY
                    ? Txt.of("panel.relicforge.fortune.shift_entry", Txt.of("relicforge." + m.axis().name().toLowerCase(java.util.Locale.ROOT) + "." + m.entryId()))
                    : Txt.of("panel.relicforge.fortune.shift_" + m.kind().id());
            out.add(Txt.of("panel.relicforge.fortune.shift", m.unlockLevel(), what));
        }
        return out;
    }

    /**
     * Rerolls shift {@code index} of the relic on {@code stack} (a Mythic's once, with a full meter): a new shift
     * at the same level, as generation could have rolled it, never the one it had or one the relic already has.
     */
    static void reroll(ServerPlayer player, ItemStack stack, RelicGenome g, FortuneSpec spec, Fortune f, int index) {
        if (index < 0 || index >= g.dormant().size() || f.rerolled() >= spec.rerolls() || f.luck() < spec.maxLuck()) return;
        Mutation old = g.dormant().get(index);
        RelicComposer composer = new RelicComposer(RelicContent.pool());
        Set<String> tags = new java.util.LinkedHashSet<>();
        tags.addAll(composer.tagsOf(AxisType.DELIVERY, List.of(g.delivery())));
        if (g.hasForm()) tags.addAll(composer.tagsOf(AxisType.FORM, List.of(g.form())));
        tags.addAll(composer.tagsOf(AxisType.PAYLOAD, g.payloads()));
        tags.addAll(composer.tagsOf(AxisType.MOTIF, g.motifs()));
        tags.addAll(composer.tagsOf(AxisType.MODIFIER, g.modifiers()));
        List<String> motifs = new ArrayList<>(g.motifs()), modifiers = new ArrayList<>(g.modifiers());
        for (Mutation m : g.dormant()) {
            if (m == old || m.kind() != Mutation.Kind.ADD_ENTRY) continue;
            (m.axis() == AxisType.MOTIF ? motifs : modifiers).add(m.entryId());
        }
        SeededRandom rng = new SeededRandom(player.getRandom().nextLong());
        Mutation fresh = null;
        for (int tries = 0; tries < 8 && fresh == null; tries++) {
            for (Mutation m : composer.rollMutations(g.rarity(), tags, motifs, modifiers, rng.fork("reroll" + tries))) {
                if (m.unlockLevel() != old.unlockLevel() || m.equals(old)) continue;
                if (m.kind() == Mutation.Kind.ADD_ENTRY && (motifs.contains(m.entryId()) || modifiers.contains(m.entryId()))) continue;
                fresh = m;
            }
        }
        if (fresh == null) {
            com.jams.relicforge.juice.Juice.refused(player, Component.translatable("message.relicforge.rite.fortune.reroll_none").withStyle(ChatFormatting.GRAY));
            return;
        }
        List<Mutation> dormant = new ArrayList<>(g.dormant());
        dormant.set(index, fresh);
        RelicGenome rerolled = g.withDormant(dormant);
        stack.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(rerolled));
        write(stack, f.withReroll());
        com.jams.relicforge.advancement.CodeAdvancements.award(player, "cornerstones/fortune_mythic");
        refreshCore(player, g.seed());
        Vec3 c = player.getBoundingBox().getCenter();
        Visuals.tinted(player.serverLevel(), LUCK_RGB, PowerCue.CATACLYSM, c, c, 1.5f, 0);
        com.jams.relicforge.effect.RelicSounds.play(player.level(), c.x, c.y, c.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 0.8f);
        com.jams.relicforge.juice.Juice.banner(player, Component.translatable("message.relicforge.rite.fortune.rerolled"),
                com.jams.relicforge.item.RelicItem.mutationText(fresh), LUCK_RGB, "banner");
    }

    /** After a relic's genome changed on its stack: the core re-reads the slot it sits in. */
    private static void refreshCore(ServerPlayer player, long seed) {
        SpatialCore.get(player).ifPresent(core -> {
            for (int seat = 0; seat < SpatialCore.SEATS; seat++) {
                RelicGenome g = core.genome(seat);
                if (g == null || g.seed() != seed || core.timeLocked(seat)) continue;
                int slot = com.jams.relicforge.core.emblem.Seats.slot(seat);
                core.setSlot(slot, core.getSlot(slot));
                core.markAllDirty();
                return;
            }
        });
    }

    @SubscribeEvent
    public static void loggedOut(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    /** Forgets a player's streak and wishbone rest (they left). */
    static void forget(UUID who) {
        STREAKS.remove(who);
        TOLD.remove(who);
    }

    /** Nothing here outlives the server (a single-player world closed and another opened). */
    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        JINXED.clear();
        STREAKS.clear();
        TOLD.clear();
    }
}

package com.jams.relicforge.alchemy;

import com.jams.relicforge.cast.ElementStyle;
import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.alchemy.Toxicity;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.effect.Afflictions;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.registry.AlchemyEffects;
import com.jams.relicforge.registry.ModDamageTypes;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.variant.VariantHealth;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Brews in play (rf108), server side. A brew does all it does to whoever it touches: a draught to the drinker, a
 * splash to everything in the burst, an oil to whatever the coated weapon strikes.
 * <ul>
 *   <li>Facets ride the relic signature code: a blessing on {@link Afflictions#blessings}, an affliction on
 *       {@link Afflictions#marks}, keyed by the brew, so they show on the stack display and work exactly like a
 *       relic's ({@link Brewing#signature}).</li>
 *   <li>Reserves restore at once, then a Replenish effect gives half as much again over 8 s.</li>
 *   <li>Elixirs are effects that raise one attribute; oddities are vanilla's (or Shrunk and Grown); cleanse
 *       strips harmful effects and afflictions.</li>
 *   <li>A draught adds its toxicity. Past the cap the drinker is sick and restoratives stop working.</li>
 * </ul>
 */
public final class AlchemyService {
    private AlchemyService() {}

    // --- toxicity -----------------------------------------------------------------------------

    public static double toxicity(LivingEntity e) {
        MobEffectInstance inst = e.getEffect(AlchemyEffects.TOXICITY.get());
        return inst == null ? 0 : Toxicity.fromTicks(inst.getDuration());
    }

    public static boolean poisoned(LivingEntity e) {
        return Toxicity.poisoned(toxicity(e));
    }

    static void setToxicity(LivingEntity e, double toxicity) {
        MobEffect tox = AlchemyEffects.TOXICITY.get();
        e.removeEffect(tox);
        int ticks = Toxicity.toTicks(toxicity);
        if (ticks > 0) e.addEffect(new MobEffectInstance(tox, ticks, Toxicity.poisoned(toxicity) ? 1 : 0, false, false, true));
    }

    /** Thread D (city goods): charcoal tablets take {@code share} of the toxicity off (a third a tablet). */
    public static void purge(LivingEntity e, double share) {
        double t = toxicity(e);
        if (t > 0) setToxicity(e, t * (1 - Math.max(0, Math.min(1, share))));
    }

    /** Adds toxicity; crossing the cap sickens the drinker by how far over they went. */
    static void addToxicity(LivingEntity e, double amount) {
        double before = toxicity(e);
        double after = before + amount;
        setToxicity(e, after);
        if (after >= Toxicity.CAP && e instanceof ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "workshop/toxic");
        if (Toxicity.poisoned(after)) {
            double over = after - Toxicity.CAP;
            e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 200, 0));
            e.addEffect(new MobEffectInstance(MobEffects.POISON, (int) Math.round(40 + over * 10), 0));
            if (e instanceof ServerPlayer p) {
                p.displayClientMessage(Component.translatable("message.relicforge.alchemy.poisoned").withStyle(ChatFormatting.DARK_GREEN), true);
            }
        }
    }

    // --- delivery --------------------------------------------------------------------------------

    /** A draught drunk. */
    public static void drink(LivingEntity drinker, Brew brew, double freshness) {
        drink(drinker, brew, freshness, 1);
    }

    /** A draught drunk at {@code strength}, {@code toxic} times as toxic (an amplified seal's, rf114). */
    public static void drink(LivingEntity drinker, Brew brew, double strength, double toxic) {
        if (!(drinker.level() instanceof ServerLevel level)) return;
        boolean wasPoisoned = poisoned(drinker);
        // The Margin's Saturated: what the brew gives is remembered and kept up; brews are twice as toxic.
        var before = drinker instanceof ServerPlayer sp ? com.jams.relicforge.leaf.margin.MarginKeys.effectsBefore(sp) : null;
        apply(drinker, brew, Form.DRAUGHT, strength, drinker, wasPoisoned);
        if (before != null) toxic *= com.jams.relicforge.leaf.margin.MarginKeys.drank((ServerPlayer) drinker, before);
        // New Leaf: the Alembic Blood Echo takes the edge off; an Alchemist's dose fills their pools.
        // The Alchemist's Ascendancy: Tolerance takes the edge off too.
        if (drinker instanceof ServerPlayer sp) toxic *= com.jams.relicforge.leaf.ascend.AscendAlch.toxicBy(sp);
        addToxicity(drinker, brew.toxicity() * toxic * com.jams.relicforge.leaf.LeafEchoes.toxicity(drinker));
        com.jams.relicforge.leaf.LeafPaths.dosed(drinker);
        if (drinker instanceof ServerPlayer sp) com.jams.relicforge.leaf.ascend.AscendHooks.drank(sp, brew); // the Ascendancies' doses and trials
        if (drinker instanceof ServerPlayer leaning) com.jams.relicforge.leaf.NewLeaf.lean(leaning, com.jams.relicforge.core.leaf.Echo.Family.CRAFT, com.jams.relicforge.core.leaf.Leaves.LEAN_DOSE);
        burst(level, drinker.position().add(0, drinker.getBbHeight() * 0.6, 0), brew, 10, 0.3);
        RelicSounds.play(level, drinker.getX(), drinker.getY(), drinker.getZ(), SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.7f, 1.1f);
    }

    /** A splash flask burst at {@code at}. */
    public static void splash(ServerLevel level, Vec3 at, Brew brew, @Nullable LivingEntity thrower, double freshness) {
        splash(level, at, brew, thrower, freshness, true);
    }

    /** As above; {@code first}: the flask's own burst (the Alchemist's Plague Flask bursts again after it). */
    public static void splash(ServerLevel level, Vec3 at, Brew brew, @Nullable LivingEntity thrower, double freshness, boolean first) {
        double r = Brewing.SPLASH_RADIUS * (thrower instanceof ServerPlayer sp ? com.jams.relicforge.leaf.ascend.AscendAlch.splashBy(sp) : 1);
        if (first && thrower instanceof ServerPlayer sp) com.jams.relicforge.leaf.ascend.AscendAlch.splashed(sp, level, at, brew, freshness);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(r))) {
            if (!e.isAlive() || !e.isAffectedByPotions()) continue;
            double d = e.getBoundingBox().getCenter().distanceTo(at);
            if (d > r + e.getBbWidth() / 2) continue;
            double falloff = 1 - 0.4 * Math.min(1, d / r); // the middle of the burst gets the most
            apply(e, brew, Form.SPLASH, freshness * Brewing.SPLASH_STRENGTH * falloff, thrower == null ? e : thrower, poisoned(e));
        }
        level.levelEvent(2002, BlockPos.containing(at), BrewColours.of(brew)); // vanilla's splash: glass and coloured mist
        burst(level, at, brew, 24, r * 0.4);
    }

    /** One dose of an array's brew (rf114): it touches {@code target} like the middle of a splash. */
    public static void dose(LivingEntity target, Brew brew, double strength, LivingEntity source) {
        if (!(target.level() instanceof ServerLevel level) || !target.isAffectedByPotions()) return;
        apply(target, brew, Form.SPLASH, strength, source, poisoned(target));
        burst(level, target.position().add(0, target.getBbHeight() * 0.6, 0), brew, 12, 0.3);
    }

    /** A coat of oil laid on a weapon from a flask. */
    public static void coat(Player player, ItemStack weapon, Brew brew) {
        BrewNbt.coat(weapon, brew, Brewing.OIL_BLOWS[brew.rarity().ordinal()]);
        if (player.level() instanceof ServerLevel level) {
            RelicSounds.play(level, player.getX(), player.getY(), player.getZ(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 0.9f, 1.3f);
            burst(level, player.position().add(0, 1.1, 0).add(player.getLookAngle().scale(0.6)), brew, 8, 0.15);
        }
        player.displayClientMessage(Component.translatable("message.relicforge.alchemy.coated", weapon.getHoverName(), brew.name(),
                Brewing.OIL_BLOWS[brew.rarity().ordinal()]).withStyle(ChatFormatting.GOLD), true);
    }

    /** A blow from an oiled weapon: one stack of each facet, on the victim (afflictions) or the wielder (blessings). */
    public static void oilBlow(LivingEntity attacker, ItemStack weapon, LivingEntity victim) {
        Brew brew = BrewNbt.oil(weapon).orElse(null);
        if (brew == null || !(attacker.level() instanceof ServerLevel level)) return;
        BrewNbt.spendBlow(weapon);
        long now = level.getGameTime();
        Signature curse = Brewing.signature(brew, Signature.Side.AFFLICTION, 1, Brewing.OIL_STACK_TICKS);
        if (curse != null && victim.isAlive()) {
            Afflictions.get(victim).ifPresent(a -> {
                Afflictions.SignatureStacks s = stacks(a.marks, brew, curse, attacker);
                if (s.state.gain(curse, 1, now) >= 0 && curse.has("sting")) sting(victim, s, curse.value("sting", s.state.stacks()), attacker);
            });
        }
        Signature bless = Brewing.signature(brew, Signature.Side.BLESSING, 1, Brewing.OIL_STACK_TICKS);
        if (bless != null) Afflictions.get(attacker).ifPresent(a -> stacks(a.blessings, brew, bless, attacker).state.gain(bless, 1, now));
        if (BrewNbt.oilBlows(weapon) <= 0 && attacker instanceof ServerPlayer p) {
            p.displayClientMessage(Component.translatable("message.relicforge.alchemy.oil_spent", brew.name()).withStyle(ChatFormatting.GRAY), true);
        }
    }

    // --- what a brew does ----------------------------------------------------------------------------

    /**
     * Everything a brew does to one creature.
     * @param strength scales every value (freshness, a splash's strength and falloff)
     * @param source   whose brew it is (the thrower, or the drinker): owns its afflictions
     * @param sick     the creature was already past the toxicity cap: restoratives do nothing
     */
    static void apply(LivingEntity target, Brew brew, Form form, double strength, LivingEntity source, boolean sick) {
        boolean splash = form == Form.SPLASH;
        int facetTicks = 0;
        for (BrewEffect e : brew.effects()) if (Aspects.facet(e.aspect())) facetTicks = Math.max(facetTicks, Brewing.facetTicks(brew, e, form));
        if (facetTicks > 0) {
            int ticks = facetTicks;
            Afflictions.get(target).ifPresent(a -> {
                Signature bless = Brewing.signature(brew, Signature.Side.BLESSING, strength, ticks);
                if (bless != null) stacks(a.blessings, brew, bless, target).state.add(bless, bless.maxStacks());
                Signature curse = Brewing.signature(brew, Signature.Side.AFFLICTION, strength, ticks);
                // A curse from a thrown flask touches another player only where the thrower may fight them.
                if (curse != null && (source == target || com.jams.relicforge.support.Allies.pvp(source, target))) {
                    Afflictions.SignatureStacks s = stacks(a.marks, brew, curse, source);
                    s.state.add(curse, curse.maxStacks());
                    if (curse.has("sting")) sting(target, s, curse.value("sting", s.state.stacks()), source);
                }
            });
        }
        for (BrewEffect e : brew.effects()) {
            switch (e.kind()) {
                case RESERVE -> {
                    if (sick) {
                        if (target instanceof ServerPlayer p) {
                            p.displayClientMessage(Component.translatable("message.relicforge.alchemy.too_toxic").withStyle(ChatFormatting.DARK_GREEN), true);
                        }
                        continue;
                    }
                    restore(target, e.aspect(), e.value() * strength);
                    int perSecond = (int) Math.round(e.value() * strength * Brewing.TAIL_SHARE / (Brewing.TAIL_TICKS / 20.0) * 200);
                    if (perSecond >= 1) {
                        target.addEffect(new MobEffectInstance(AlchemyEffects.replenish(e.aspect()).get(), Brewing.TAIL_TICKS + 1,
                                Math.min(255, perSecond - 1), false, true, true));
                    }
                }
                case ELIXIR -> {
                    var effect = AlchemyEffects.ELIXIRS.get(e.aspect());
                    if (effect == null) continue;
                    int points = (int) Math.max(1, Math.round(e.value() * strength));
                    int ticks = splash ? (int) Math.round(e.ticks() * Brewing.SPLASH_TIME) : e.ticks();
                    target.addEffect(new MobEffectInstance(effect.get(), ticks, points - 1, false, true, true));
                }
                case CLEANSE -> cleanse(target, (int) Math.max(1, Math.round(e.value() * Math.min(1, strength + 0.25))));
                case ODDITY -> {
                    int ticks = (int) Math.round(e.ticks() * (splash ? Brewing.SPLASH_TIME : 1) * Math.min(1, strength));
                    MobEffect effect = switch (e.aspect()) {
                        case "water_breathing" -> MobEffects.WATER_BREATHING;
                        case "night_vision" -> MobEffects.NIGHT_VISION;
                        case "fire_resist" -> MobEffects.FIRE_RESISTANCE;
                        case "shrink" -> ModEffects.SHRUNK.get();
                        case "grow" -> ModEffects.GROWN.get();
                        case Aspects.BLIGHTWARD -> AlchemyEffects.BLIGHTWARD.get();
                        case Aspects.TAINT -> AlchemyEffects.HIVE_TAINT.get();
                        case Aspects.BETWEEN -> AlchemyEffects.BETWEEN.get();
                        default -> null;
                    };
                    if (e.aspect().equals(Aspects.BLIGHTWARD) && splash) {
                        com.jams.relicforge.blight.BlightBrewEffects.splashed(target, brew.rarity().ordinal(), strength, source);
                    }
                    if (effect == null) continue;
                    boolean sized = e.aspect().equals("shrink") || e.aspect().equals("grow");
                    if (sized) {
                        // Shrink and grow undo each other.
                        target.removeEffect(e.aspect().equals("shrink") ? ModEffects.GROWN.get() : ModEffects.SHRUNK.get());
                    }
                    int amp = sized ? Math.min(2, brew.rarity().ordinal())
                            : e.aspect().equals(Aspects.BLIGHTWARD) || e.aspect().equals(Aspects.BETWEEN) ? brew.rarity().ordinal() : 0;
                    target.addEffect(new MobEffectInstance(effect, Math.max(40, ticks), amp, false, true, true));
                }
                default -> {}
            }
        }
    }

    private static void restore(LivingEntity target, String reserve, double share) {
        if (share <= 0) return;
        if (reserve.equals(Aspects.HEALTH)) {
            target.heal((float) (share * target.getMaxHealth()));
            return;
        }
        if (!(target instanceof Player p)) return;
        ResourceKind kind = reserve.equals(Aspects.MANA) ? ResourceKind.MANA : ResourceKind.STAMINA;
        SpatialCore.get(p).ifPresent(core -> {
            double max = SpatialCore.max(p, kind);
            core.pool(kind).set(core.pool(kind).current() + share * max, max);
        });
    }

    /** Strips up to {@code count} harmful effects (toxicity aside) and as many afflictions, the strongest first. */
    static void cleanse(LivingEntity target, int count) {
        List<MobEffectInstance> harmful = new ArrayList<>();
        for (MobEffectInstance inst : target.getActiveEffects()) {
            if (inst.getEffect().getCategory() == MobEffectCategory.HARMFUL && inst.getEffect() != AlchemyEffects.TOXICITY.get()) harmful.add(inst);
        }
        harmful.sort(Comparator.comparingInt((MobEffectInstance i) -> -i.getAmplifier()).thenComparingInt(i -> -i.getDuration()));
        for (int i = 0; i < Math.min(count, harmful.size()); i++) target.removeEffect(harmful.get(i).getEffect());
        Afflictions.get(target).ifPresent(a -> {
            List<Map.Entry<Long, Afflictions.SignatureStacks>> marks = new ArrayList<>(a.marks.entrySet());
            marks.sort(Comparator.comparingInt((Map.Entry<Long, Afflictions.SignatureStacks> e) -> -e.getValue().state.stacks()));
            for (int i = 0; i < Math.min(count, marks.size()); i++) a.marks.remove(marks.get(i).getKey());
            a.dots.clear();
        });
    }

    private static void sting(LivingEntity target, Afflictions.SignatureStacks s, double share, LivingEntity owner) {
        double damage = share * s.refDamage;
        if (damage <= 0 || !(target.level() instanceof ServerLevel level)) return;
        // After the hit that laid it, so the two don't share one invulnerability window.
        com.jams.relicforge.effect.RelicScheduler.later(1, () -> {
            if (!target.isAlive()) return;
            target.invulnerableTime = 0;
            VariantHealth.hurt(target, ModDamageTypes.source(level, s.style.damage(), owner), damage);
        });
    }

    /** The brew's stacks in one of a creature's maps, made or refreshed. */
    private static Afflictions.SignatureStacks stacks(Map<Long, Afflictions.SignatureStacks> map, Brew brew, Signature sig, LivingEntity owner) {
        long key = Seeds.combine(brew.seed(), Seeds.ofString("brew/" + sig.side().id()));
        Afflictions.SignatureStacks s = map.computeIfAbsent(key, k -> new Afflictions.SignatureStacks());
        s.sig = sig;
        s.genome = genome(brew, sig, key);
        s.owner = owner.getUUID();
        s.refDamage = Brewing.REF_DAMAGE[brew.rarity().ordinal()];
        s.style = ElementStyle.of(brew.element());
        return s;
    }

    /** A stand-in relic for a brew's stacks: its elements (colours) and signature, nothing to cast. */
    static RelicGenome genome(Brew brew, Signature sig, long key) {
        return new RelicGenome(key, brew.rarity(), 1, 1.0, "", "", List.of(), List.of(), List.of(), brew.elements(), List.of(), List.of(),
                brew.name(), List.of(com.jams.relicforge.core.role.Roles.PASSIVE), "", "", sig);
    }

    /** Droplets in the brew's colour. */
    static void burst(ServerLevel level, Vec3 at, Brew brew, int count, double spread) {
        int c = BrewColours.of(brew);
        double r = ((c >> 16) & 0xFF) / 255.0, g = ((c >> 8) & 0xFF) / 255.0, b = (c & 0xFF) / 255.0;
        for (int i = 0; i < count; i++) {
            double x = at.x + (level.random.nextDouble() - 0.5) * 2 * spread, y = at.y + (level.random.nextDouble() - 0.5) * spread,
                    z = at.z + (level.random.nextDouble() - 0.5) * 2 * spread;
            level.sendParticles(ParticleTypes.ENTITY_EFFECT, x, y, z, 0, r, g, b, 1);
        }
        level.sendParticles(ParticleTypes.SPLASH, at.x, at.y, at.z, count / 2, spread, spread * 0.5, spread, 0.1);
    }
}

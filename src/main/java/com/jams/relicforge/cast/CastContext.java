package com.jams.relicforge.cast;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.effect.EffectProfile;
import com.jams.relicforge.core.relic.RelicGenome;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import javax.annotation.Nullable;

/**
 * One firing of a relic, by a player or a relic-bearing mob: a full instant cast, one pulse of a channel or toggle, a projectile
 * impact, an echo, or a chain-reaction hop.
 *
 * @param intensity multiplier on the profile's per-hit damage for this firing
 *                  (1 for an instant cast; the pulse length in seconds for sustained effects;
 *                  lower for echoes, split casts and chain reactions; up to 2 for overcharge)
 * @param sustained true for channel and toggle pulses
 * @param depth     chain-reaction hops so far, to stop runaway recursion
 * @param echo      true for an echo recast, which never echoes again
 */
public record CastContext(LivingEntity caster, ServerLevel level, RelicGenome genome, CastProfile profile,
                          EffectProfile effects, double intensity, boolean sustained, int depth, boolean echo,
                          int pulseTicks, List<ElementStyle> styles, @Nullable Vec3 originFeet, @Nullable Vec3 originLook,
                          com.jams.relicforge.core.cast.PressRules.Press press) {

    public static final int MAX_CHAIN_DEPTH = 3;

    public static CastContext of(LivingEntity caster, RelicGenome genome, CastProfile profile, double intensity,
                                 boolean sustained, int pulseTicks) {
        List<ElementStyle> styles = genome.elements().stream().map(ElementStyle::of).toList();
        // The Margin's One Colour (all void) and Single Tongue (the reader's most-cast element).
        String spoken = caster instanceof net.minecraft.server.level.ServerPlayer sp ? com.jams.relicforge.leaf.margin.MarginKeys.spoken(sp) : null;
        // The Alchemist's Philosopher's Draught: a dose's element, for a while.
        if (caster instanceof net.minecraft.server.level.ServerPlayer sp && com.jams.relicforge.leaf.ascend.AscendAlch.spoken(sp) != null)
            spoken = com.jams.relicforge.leaf.ascend.AscendAlch.spoken(sp);
        if (spoken != null) styles = List.of(ElementStyle.of(spoken));
        // rf124: a hungering relic that hasn't been fed sulks at half power.
        if (caster instanceof net.minecraft.world.entity.player.Player p && com.jams.relicforge.rank.BargainService.sulking(p, genome)) {
            intensity *= com.jams.relicforge.core.rank.Bargains.SULK_POWER;
        }
        // rf126: under a Second Sky its caster's relics hit harder.
        intensity *= com.jams.relicforge.rank.SecondSky.boost(caster);
        int level = level(caster) + (caster instanceof net.minecraft.server.level.ServerPlayer sp ? com.jams.relicforge.leaf.margin.MarginKeys.levels(sp, genome)
                + com.jams.relicforge.leaf.ascend.AscendHooks.levels(sp, genome) : 0);
        return new CastContext(caster, (ServerLevel) caster.level(), genome, profile, EffectProfile.of(genome, RelicContent.pool(), book(caster), Math.max(1, level)),
                intensity, sustained, 0, false, pulseTicks, styles, null, null, com.jams.relicforge.core.cast.PressRules.Press.PLAIN);
    }

    public static CastContext of(LivingEntity caster, RelicGenome genome, double intensity) {
        return of(caster, genome, CastProfile.of(genome, RelicContent.pool(), book(caster)), intensity, false, 0);
    }

    /**
     * A caster's level, for numbers that grow with it (rf239, core.compose.Scaling): a player's own; for a creature (rf261)
     * one from the world's difficulty, how far from spawn it is, whether it's an elite and the players it was scaled to
     * (rf382) (core.bearer.BearerRules#casterLevel).
     */
    public static int level(LivingEntity caster) {
        if (caster instanceof net.minecraft.world.entity.player.Player p) {
            // New Leaf, Few Relics: each relic casts as if its bearer stood higher.
            return com.jams.relicforge.spatial.SpatialCore.get(p).map(c -> c.stats().level()
                    + com.jams.relicforge.core.leaf.PathRules.levelBonus(c.stats().leaf().path())).orElse(1);
        }
        net.minecraft.core.BlockPos spawn = caster.level().getSharedSpawnPos();
        double distance = Math.sqrt(Math.pow(caster.getX() - spawn.getX(), 2) + Math.pow(caster.getZ() - spawn.getZ(), 2));
        boolean elite = com.jams.relicforge.bearer.RelicBearer.get(caster).map(com.jams.relicforge.bearer.RelicBearer::elite).orElse(false);
        return com.jams.relicforge.core.bearer.BearerRules.casterLevel(caster.level().getDifficulty().getId(), distance, elite,
                com.jams.relicforge.bearer.MobLevels.level(caster));
    }

    /** Where this cast's relic and caster stand, for numbers that grow (rf239). */
    public com.jams.relicforge.core.compose.Scaling.Scale scale() {
        return new com.jams.relicforge.core.compose.Scaling.Scale(com.jams.relicforge.core.rank.Transcendence.tier(genome), level(caster));
    }

    /**
     * What scales a caster's relics from outside them: a player's stats and worn artifacts (their
     * relic affixes and set modifiers, scoped by relic tags). Creatures have none.
     */
    public static com.jams.relicforge.core.compose.RuleBook book(LivingEntity caster) {
        if (caster instanceof net.minecraft.world.entity.player.Player p) {
            return com.jams.relicforge.spatial.SpatialCore.get(p).map(com.jams.relicforge.spatial.SpatialCore::book)
                    .orElse(com.jams.relicforge.core.compose.RuleBook.EMPTY);
        }
        return com.jams.relicforge.core.compose.RuleBook.EMPTY;
    }

    public CastContext withIntensity(double newIntensity) {
        return new CastContext(caster, level, genome, profile, effects, newIntensity, sustained, depth, echo, pulseTicks, styles, originFeet, originLook, press);
    }

    /** A sustained-style firing (zone tick, pulse) at the given intensity and pulse length. */
    public CastContext pulse(double newIntensity, int newPulseTicks) {
        return new CastContext(caster, level, genome, profile, effects, newIntensity, true, depth, echo, newPulseTicks, styles, originFeet, originLook, press);
    }

    public CastContext deeper(double intensityScale) {
        return new CastContext(caster, level, genome, profile, effects, intensity * intensityScale, false, depth + 1,
                echo, 0, styles, originFeet, originLook, press);
    }

    public CastContext asEcho() {
        return new CastContext(caster, level, genome, profile, effects, intensity * EffectProfile.ECHO_POWER, false,
                depth, true, 0, styles, originFeet, originLook, press);
    }

    /**
     * The same firing with a different genome (attunement swaps which element leads). The effect
     * profile stays the relic's own, so its affliction and payoff don't change from cast to cast;
     * only the look and damage type follow the leading element.
     */
    public CastContext withGenome(RelicGenome newGenome) {
        List<ElementStyle> newStyles = newGenome.elements().stream().map(ElementStyle::of).toList();
        return new CastContext(caster, level, newGenome, profile, effects, intensity,
                sustained, depth, echo, pulseTicks, newStyles, originFeet, originLook, press);
    }

    /** Fires from a fixed spot instead of the caster (afterimages): feet position and aim. */
    public CastContext from(Vec3 feet, Vec3 look) {
        return new CastContext(caster, level, genome, profile, effects, intensity, sustained, depth, echo, pulseTicks, styles, feet, look, press);
    }

    /**
     * The same firing aimed along {@code look} instead of the caster's view (mobs aim at their
     * target this way; a mob's body rotation lags its head and makes a poor aim).
     */
    public CastContext aimed(Vec3 look) {
        return new CastContext(caster, level, genome, profile, effects, intensity, sustained, depth, echo, pulseTicks, styles, originFeet, look.normalize(), press);
    }

    /** rf236: the same firing as {@code newPress} (a hold, a sneak-cast, a step of a kit), for the effects gated on it. */
    public CastContext pressed(com.jams.relicforge.core.cast.PressRules.Press newPress) {
        return new CastContext(caster, level, genome, profile, effects, intensity, sustained, depth, echo, pulseTicks, styles, originFeet, originLook, newPress);
    }

    /** The caster as a player, or null for a mob. */
    @Nullable
    public ServerPlayer player() {
        return caster instanceof ServerPlayer p ? p : null;
    }

    public boolean fromAfar() {
        return originFeet != null;
    }

    /** Where the firing starts: the caster, or the afterimage it was left at. */
    public Vec3 feet() {
        return originFeet != null ? originFeet : caster.position();
    }

    public Vec3 eye() {
        return originFeet != null ? originFeet.add(0, caster.getEyeHeight(), 0) : caster.getEyePosition();
    }

    public Vec3 look() {
        return originLook != null ? originLook : caster.getLookAngle();
    }

    public Vec3 hand() {
        return eye().add(0, -0.35, 0).add(look().scale(0.4));
    }

    public ElementStyle primary() {
        return styles.isEmpty() ? ElementStyle.NEUTRAL : styles.get(0);
    }

    public ElementStyle style(int i) {
        return styles.isEmpty() ? ElementStyle.NEUTRAL : styles.get(Math.floorMod(i, styles.size()));
    }

    public boolean hasPayload(String id) {
        return genome.payloads().contains(id);
    }
}

package com.jams.relicforge.entity;

import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStats;
import com.jams.relicforge.core.infected.BloomStrain;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

import java.util.Locale;

/**
 * One of the Bloomed (outbreak thread A): a body the Bloom took in a city, built as a Facsimile from the strain, stage and
 * biome stamped in its seed (core.infected). It carries no relics (its powers are the fungus's, thread E) and its numbers
 * come from its kind, not its parts. The horde promotes its agents into these, and they go back to being agents with the
 * same seed, so a body looks the same each time it comes near.
 */
public class BloomedFacsimile extends Facsimile {
    public BloomedFacsimile(EntityType<? extends Facsimile> type, Level level) {
        super(type, level);
    }

    /** Makes it the body {@code seed} (already stamped with a kind) carries, before it's in the world. */
    public void bloom(long seed) {
        setBody(BloomBodies.genome(seed));
        BodyStats s = stats();
        if (s != null) applyStats(s);
        setHealth(getMaxHealth());
        RelicBearer.get(this).ifPresent(RelicBearer::markRolled);
    }

    /** What it is: from its body's seed. */
    public BloomKind kind() {
        BodyGenome g = genome();
        return BloomKind.of(g == null ? 0 : g.seed());
    }

    public long bodySeed() {
        BodyGenome g = genome();
        return g == null ? 0 : g.seed();
    }

    /** In a city it grows what the spot grows; anywhere else (a spawn egg, a command) any kind at all. */
    @Override
    protected BodyGenome rollBody(BodyPool pool, long seed) {
        long stamped = level() instanceof ServerLevel sl && CityBiomes.city(sl, blockPosition())
                ? BloomSites.stamp(sl, blockPosition(), seed) : anyKind(seed).stamp(seed);
        return BloomBodies.genome(stamped);
    }

    /** Any kind at all, from a seed (outside a city: an egg, a command, the horde test yard). */
    public static BloomKind anyKind(long seed) {
        BloomStrain[] all = BloomStrain.values();
        return new BloomKind(all[(int) Math.floorMod(seed, (long) all.length)], 1 + (int) Math.floorMod(seed >>> 8, 3L),
                (int) ((seed >>> 16) & 1));
    }

    @Override
    protected void applyStats(BodyStats ignored) {
        BloomStats s = BloomStats.of(kind());
        base(Attributes.MAX_HEALTH, s.health());
        base(Attributes.MOVEMENT_SPEED, s.speed());
        base(Attributes.ATTACK_DAMAGE, s.attack());
        base(Attributes.ARMOR, s.armor());
        base(Attributes.KNOCKBACK_RESISTANCE, s.knockbackResistance());
        base(Attributes.FOLLOW_RANGE, s.follow());
    }

    /** No relics: what it can do grows on it. */
    @Override
    protected void arm(ServerLevel level, RandomSource random) {
        RelicBearer.get(this).ifPresent(b -> {
            b.clear();
            b.markRolled();
        });
    }

    /** "Rooted Ward", "Fruiting Blind". */
    @Override
    protected Component getTypeName() {
        BloomKind k = kind();
        return Component.translatable("entity.relicforge.bloomed.named",
                Component.translatable("entity.relicforge.bloomed.stage." + k.stage()),
                Component.translatable("entity.relicforge.bloomed." + k.strain().name().toLowerCase(Locale.ROOT)));
    }
}

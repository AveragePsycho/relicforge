package com.jams.relicforge.bloom.relic;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.axis.Provenance;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStrain;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.BloomedFacsimile;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.loot.ChunkRelicBudget;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The Bloom's relic drops (E3 A): a Rooted Bloomed killed by a player drops one of its strain's entries
 * {@link #ROOTED_CHANCE} of the time, a Fruiting one {@link #FRUITING_CHANCE}, read against the chunk's relic budget like
 * any kill (so a farm runs dry). Only the bodies that stand as creatures drop: the horde's crowd is never rolled, nor a
 * Host Rising's. A Rooted body's relic is Uncommon (sometimes Rare), a Fruiting one's Rare; the Fabled moves come only by
 * forging up. The relic remembers the city's colours (its tooltip border).
 */
public final class BloomDrops {
    private BloomDrops() {}

    public static final double ROOTED_CHANCE = 0.02, FRUITING_CHANCE = 0.06;
    /** How often a Rooted body's relic is Rare rather than Uncommon. */
    public static final double ROOTED_RARE = 0.3;
    /** The stack tag holding the city colours a Bloom relic came out of: 0 overgrown, 1 ashen. */
    public static final String BIOME = "RelicforgeBloomBiome";

    /** The origin a strain's entries carry. */
    public static String originOf(BloomStrain s) {
        return Provenance.bloomOf(s.name().toLowerCase(Locale.ROOT));
    }

    /** On a Bloomed's death: maybe a relic. */
    public static void died(BloomedFacsimile b, DamageSource source) {
        if (!(b.level() instanceof ServerLevel level) || b.isThrall()) return;
        if (!(source.getEntity() instanceof Player)) return;
        BloomKind kind = b.kind();
        if (kind.stage() < 2) return;
        double chance = (kind.stage() >= 3 ? FRUITING_CHANCE : ROOTED_CHANCE) * ChunkRelicBudget.killShare(b);
        SeededRandom rng = new SeededRandom(b.getRandom().nextLong());
        if (rng.nextDouble() >= chance) return;
        Rarity rarity = kind.stage() >= 3 || rng.nextDouble() < ROOTED_RARE ? Rarity.RARE : Rarity.UNCOMMON;
        ItemStack st = relic(kind, rarity, rng.nextLong());
        if (st == null) return;
        ChunkRelicBudget.spendKill(b, 1);
        b.spawnAtLocation(st);
    }

    /** A relic built round one of {@code kind}'s strain's entries (or the shared kit's) at {@code rarity}. */
    @Nullable
    public static ItemStack relic(BloomKind kind, Rarity rarity, long seed) {
        Set<String> origins = Set.of(originOf(kind.strain()), Provenance.BLOOM);
        List<AxisEntry> can = new ArrayList<>();
        for (AxisType axis : AxisType.values()) {
            for (AxisEntry e : RelicContent.pool().entries(axis)) {
                if (e.hasOrigin() && origins.contains(e.origin()) && rarity.atLeast(e.minRarity())) can.add(e);
            }
        }
        if (can.isEmpty()) return null;
        SeededRandom rng = new SeededRandom(seed);
        // The strain's own come up twice as often as the shared kit's.
        AxisEntry pick = rng.pickWeighted(can, e -> Math.max(1, e.weight()) * (Provenance.BLOOM.equals(e.origin()) ? 1 : 2));
        RelicGenome g = RelicContent.generator().generateWith(rarity, rng.nextLong(), Set.of(), pick);
        ItemStack st = RelicNbt.toStack(g);
        st.getOrCreateTag().putByte(BIOME, (byte) kind.biome());
        return st;
    }
}

package com.jams.relicforge.core.research;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.List;

/**
 * Research (rf398): what a Research Satchel of a grade holds, before it is themed on its deed (the Minecraft side picks
 * the relics' and artifacts' element and the place's materials from the deed's tags).
 * <ul>
 *   <li>Mythic never comes from research (the chest rule, rf364).</li>
 *   <li>Artifacts stay at Rare or below, but for a 10% Fabled at Legend (R5A; rf325: never a sure route to Fabled+
 *       artifacts).</li>
 *   <li>Fabled relics only from Breakthrough (15%) and Legend (sure).</li>
 * </ul>
 *
 * @param shards       relic shards, and their rank
 * @param materials    stacks of the place's common materials
 * @param rareMaterials single rare materials of the place
 */
public record ResearchBag(Grade grade, int shards, Rarity shardRarity, int materials, int rareMaterials, List<Rarity> relics,
                          List<Rarity> artifacts) {
    public ResearchBag {
        relics = List.copyOf(relics);
        artifacts = List.copyOf(artifacts);
    }

    public static ResearchBag roll(Grade g, SeededRandom r) {
        List<Rarity> relics = new ArrayList<>(), artifacts = new ArrayList<>();
        return switch (g) {
            case NOTE -> {
                if (r.chance(0.25)) relics.add(Rarity.COMMON);
                yield new ResearchBag(g, r.nextInt(2, 4), Rarity.COMMON, 1, 0, relics, artifacts);
            }
            case FINDING -> {
                relics.add(r.chance(0.3) ? Rarity.RARE : Rarity.UNCOMMON);
                if (r.chance(0.3)) artifacts.add(upTo(r, Rarity.UNCOMMON));
                yield new ResearchBag(g, r.nextInt(4, 8), Rarity.UNCOMMON, 2, 0, relics, artifacts);
            }
            case DISCOVERY -> {
                relics.add(Rarity.RARE);
                artifacts.add(upTo(r, Rarity.RARE));
                yield new ResearchBag(g, r.nextInt(8, 12), Rarity.RARE, 2, 1, relics, artifacts);
            }
            case BREAKTHROUGH -> {
                relics.add(r.chance(0.15) ? Rarity.FABLED : Rarity.RARE);
                int n = r.chance(0.5) ? 2 : 1;
                for (int i = 0; i < n; i++) artifacts.add(upTo(r, Rarity.RARE));
                yield new ResearchBag(g, r.nextInt(12, 16), Rarity.RARE, 3, 2, relics, artifacts);
            }
            case LEGEND -> {
                relics.add(Rarity.FABLED);
                artifacts.add(r.chance(0.10) ? Rarity.FABLED : upTo(r, Rarity.RARE));
                artifacts.add(upTo(r, Rarity.RARE));
                yield new ResearchBag(g, r.nextInt(16, 24), Rarity.RARE, 3, 3, relics, artifacts);
            }
        };
    }

    /** A rank up to {@code top}, leaning to the top: Rare tops go Common 3, Uncommon 4, Rare 3. */
    static Rarity upTo(SeededRandom r, Rarity top) {
        List<Rarity> options = new ArrayList<>();
        for (Rarity x : Rarity.values()) if (!x.atLeast(top) || x == top) options.add(x);
        options.removeIf(x -> x.ordinal() > top.ordinal());
        return r.pickWeighted(options, x -> x == top ? 3 : x.ordinal() == top.ordinal() - 1 ? 4 : 3);
    }
}

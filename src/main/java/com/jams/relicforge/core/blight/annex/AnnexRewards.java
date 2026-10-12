package com.jams.relicforge.core.blight.annex;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.relic.Rarity;

/**
 * What the Annex pays (part 5, project file blight/blight-annex-design.md section 8; step 7): it has to be the best place
 * in the game to earn. Each cleared site pays a prize by its kind, growing with the Breach tier and multiplied by its
 * key's risk pay ({@link KeyRisk#pay}). Ranks lean Fabled, Mythic common at higher tiers. Pure.
 */
public final class AnnexRewards {
    private AnnexRewards() {}

    /**
     * A site's prize. {@code reclaimed} relics come off the Index's shelves (a Vault's), {@code shards} are Kernel Shards
     * (five make a Hegemon Kernel), {@code ingots} Lattice Ingots (the Annex's own artifact material), {@code sigils}
     * sigil stones.
     */
    public record Prize(int relics, int artifacts, int ichor, int shards, int ingots, int reclaimed, int sigils, long xp, int renown) {
        public boolean empty() {
            return relics + artifacts + ichor + shards + ingots + reclaimed + sigils == 0 && xp == 0 && renown == 0;
        }
    }

    /** The tier past which prizes stop growing. */
    public static final int GROWTH_CAP = 31;
    /** The most Kernel Shards a region's Constructs drop (the Second Mind's two aside). */
    public static final int CONSTRUCT_SHARD_CAP = 6;

    /** Kernel Shards that make a Hegemon Kernel. */
    public static final int SHARDS_PER_KERNEL = 5;

    /** Chance an ordinary Construct drops a Kernel Shard (and its Model); a Second Mind drops {@link #MIND_SHARDS} and its Model. */
    public static final double CONSTRUCT_SHARD = 0.3;
    public static final int MIND_SHARDS = 2;
    public static final double CONSTRUCT_MODEL = 0.05;
    /** A Second Mind's prize: a relic and an artifact ranked as if the tier were this much higher. */
    public static final int MIND_TIERS = 3;

    /** What clearing a site of {@code kind} pays at {@code tier}, before pay ({@code main}: the region's main site). */
    public static Prize base(AnnexPlan.SiteKind kind, int tier, boolean main) {
        int t = Math.max(1, tier);
        // Growth from tier stops at GROWTH_CAP (risk pay still multiplies it): past that, tiers are for the record.
        int g = Math.min(t, GROWTH_CAP) - 1;
        int relics, artifacts, ichor, shards = 0, ingots = 0, reclaimed = 0;
        switch (kind) {
            case PRINTER_HALL -> { relics = 1; artifacts = 1; ichor = 6; }
            case TANK_BREACH -> { relics = 1; artifacts = 1; ichor = 16; shards = 2 + g / 4; ingots = 1; }
            case CROWN -> { relics = 1; artifacts = 2; ichor = 6; }
            case VAULT -> { relics = 0; artifacts = 1; ichor = 6; reclaimed = 2 + g / 5; }
            case SIPHON_HEAD -> { relics = 2; artifacts = 1; ichor = 8; }
            // A Crucible's Hegemon pays its own prize (the Kernel, its Model); the site adds shards and ichor.
            default -> { relics = 0; artifacts = 0; ichor = 10; shards = 2; ingots = 2; }
        }
        relics += g / 3;
        ichor = (int) Math.round(ichor * (1 + 0.2 * g));
        int sigils = main ? 1 : 0;
        if (main) {
            relics++;
            ingots += 1 + g / 4;
        }
        long xp = 2000 + 100L * (AnnexPlan.strain(t) + kind.strain);
        int renown = 3 + g + (main ? 3 : 0);
        return new Prize(relics, artifacts, ichor, shards, ingots, reclaimed, sigils, xp, renown);
    }

    /**
     * The prize after the key's risk {@code pay}: every count multiplied (what's left of a whole one is a chance at one
     * more), XP and Renown multiplied outright.
     */
    public static Prize paid(Prize p, double pay, SeededRandom rng) {
        double m = Math.max(1, pay);
        return new Prize(scale(p.relics(), m, rng), scale(p.artifacts(), m, rng), scale(p.ichor(), m, rng), scale(p.shards(), m, rng), scale(p.ingots(), m, rng),
                scale(p.reclaimed(), m, rng), scale(p.sigils(), m, rng), Math.round(p.xp() * m), (int) Math.round(p.renown() * m));
    }

    static int scale(int n, double m, SeededRandom rng) {
        double x = n * m;
        int whole = (int) Math.floor(x);
        return whole + (rng.nextDouble() < x - whole ? 1 : 0);
    }

    /** A relic or artifact's rank at {@code tier}: Rare at most at the bottom, then Fabled, Mythic climbing to over half. */
    public static Rarity rarity(int tier, SeededRandom rng) {
        double[] w = weights(tier);
        double total = 0;
        for (double x : w) total += x;
        double roll = rng.nextDouble() * total;
        for (int i = 0; i < w.length; i++) {
            roll -= w[i];
            if (roll < 0) return Rarity.values()[i];
        }
        return Rarity.FABLED;
    }

    /** The weights {@link #rarity} rolls from, in {@link Rarity} order: never Common or Uncommon. */
    public static double[] weights(int tier) {
        int t = Math.max(1, tier) - 1;
        return new double[]{0, 0, Math.max(10, 50 - 4 * t), 40, Math.min(60, 8 + 5 * t)};
    }

    /** A Reclaimed relic's rank: always Fabled or better, Mythic from 20% at tier 1 up to 70%. */
    public static Rarity reclaimedRarity(int tier, SeededRandom rng) {
        return rng.nextDouble() < reclaimedMythic(tier) ? Rarity.MYTHIC : Rarity.FABLED;
    }

    public static double reclaimedMythic(int tier) {
        return Math.min(0.7, 0.2 + 0.05 * (Math.max(1, tier) - 1));
    }

    /** The relics' level: the top level the Blight pays anywhere. */
    public static final int LEVEL = 8;
}

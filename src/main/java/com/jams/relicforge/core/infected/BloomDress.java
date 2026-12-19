package com.jams.relicforge.core.infected;

import com.jams.relicforge.core.city.CitySite;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Who a Bloomed was (outbreak thread A, wardrobe approved by Jams 2026-12-16): the clothes, skin, hair and what they
 * carried, all from the body's seed, so the horde's far body (BloomLod) and the entity it becomes (BloomBodies) dress
 * alike. The place it was taken in leads (BloomSiteHint: scrubs from a hospital, fatigues from a base); with no place
 * stamped, its strain's own buildings stand in. Only the seed's own random bits (0-47) are hashed: the kind and the site
 * hint above them choose the catalogue, never the roll.
 *
 * @param outfit index into the catalogue (BloomWardrobeData.OUTFITS)
 * @param site   the city site it dressed for, CitySite ordinal (never NONE)
 * @param dyes   colour by dye slot: top, top2, low, low2, shoe, hair, hat, acc (materials inf_dye_[slot])
 * @param skin   the skin tint (FacsimileModel multiplies the skin material by it)
 * @param hair   its hair style (BloomWardrobeData.HAIRS)
 * @param wear   the wear parts it has on, in socket order (head ones first)
 */
public record BloomDress(int outfit, int site, int[] dyes, int skin, String hair, List<String> wear) {
    public static final int TOP = 0, TOP2 = 1, LOW = 2, LOW2 = 3, SHOE = 4, HAIR = 5, HAT = 6, ACC = 7;
    /** The fungal pallor every tone is pulled toward, by biome (the colour the old one-tint skin showed). */
    private static final int[] PALLOR = {0x8E9078, 0x9E9890};
    /** The skin material is painted at about 0.78 grey: the tint is the colour wanted over that. */
    private static final double SKIN_GAIN = 1.28;
    private static final int LANYARD = 0x2A3E6A;
    /** Wear that sits on the head (the rest hangs on the torso). */
    private static final java.util.Set<String> HEAD_WEAR = java.util.Set.of("long", "bun", "curly", "cap", "beanie", "hard_hat", "glasses", "mask");

    public String outfitId() {
        return BloomWardrobeData.OUTFITS[outfit].id();
    }

    /** inf_torso_[outfit] */
    public String torso() {
        return "inf_torso_" + outfitId();
    }

    /** The arm cut (sleeves): inf_arm_[cut]... */
    public String armCut() {
        return BloomWardrobeData.OUTFITS[outfit].arm();
    }

    /** The leg cut: inf_leg_[cut]... */
    public String legCut() {
        return BloomWardrobeData.OUTFITS[outfit].leg();
    }

    public int sleeve() {
        return BloomWardrobeData.OUTFITS[outfit].sleeve();
    }

    public String legs() {
        return BloomWardrobeData.OUTFITS[outfit].legs();
    }

    public boolean bib() {
        return BloomWardrobeData.OUTFITS[outfit].bib();
    }

    public static boolean headWear(String name) {
        return HEAD_WEAR.contains(name);
    }

    /** The dye slot a material takes its colour from, or -1 for a material that isn't dyed. */
    public static int slot(String mat) {
        if (!mat.startsWith("inf_dye_")) return -1;
        return switch (mat.substring(8)) {
            case "top", "top_camo", "top_stripes", "top_gown" -> TOP;   // (patterned cloth takes its slot's colour)
            case "top2" -> TOP2;
            case "low", "low_camo" -> LOW;
            case "low2" -> LOW2;
            case "shoe" -> SHOE;
            case "hair" -> HAIR;
            case "hat" -> HAT;
            case "acc" -> ACC;
            default -> -1;
        };
    }

    private static final int CACHE = 256;
    private static final long[] KEYS = new long[CACHE];
    private static final BloomDress[] VALUES = new BloomDress[CACHE];

    /** The dress a seed (stamped with its kind, maybe its site) wears. Cheap enough per frame; the last few are kept. */
    public static BloomDress of(long seed) {
        int i = (int) (Long.hashCode(seed * 0x9E3779B97F4A7C15L) & (CACHE - 1));
        synchronized (KEYS) {
            BloomDress d = VALUES[i];
            if (d != null && KEYS[i] == seed) return d;
        }
        BloomDress d = roll(seed);
        synchronized (KEYS) {
            KEYS[i] = seed;
            VALUES[i] = d;
        }
        return d;
    }

    static BloomDress roll(long seed) {
        BloomKind kind = BloomKind.of(seed);
        BloomRecipes.Recipe recipe = BloomRecipes.ALL.get(kind.key());
        java.util.Set<String> barred = recipe == null ? java.util.Set.of() : recipe.noWear();
        SplittableRandom r = new SplittableRandom(mix(seed & 0xFFFFFFFFFFFFL));

        // Where it dressed for: the building it was taken in, else one of its strain's own.
        CitySite hint = BloomSiteHint.of(seed);
        int site = hint == CitySite.NONE ? 0 : hint.ordinal() - 1;
        int[] strainSites = BloomWardrobeData.STRAIN_SITES.get(kind.strain().key);
        int pickSite = weighted(r, strainSites == null ? new double[]{1} : toDouble(strainSites));
        if (hint == CitySite.NONE) site = strainSites == null ? 0 : pickSite;
        BloomWardrobeData.Outfit[] all = BloomWardrobeData.OUTFITS;
        double[] ow = new double[all.length];
        for (int k = 0; k < all.length; k++) ow[k] = site < all[k].weights().length ? all[k].weights()[site] : 0;
        int outfit = weighted(r, ow);
        BloomWardrobeData.Outfit o = all[outfit];

        int top = pick(r, o.top());
        int low = o.low() == null ? top : pick(r, o.low());
        int accPal = o.acc() == null ? -1 : pick(r, o.acc());
        int tone = BloomWardrobeData.TONES[r.nextInt(BloomWardrobeData.TONES.length)];
        int hairIx = weighted(r, BloomWardrobeData.HAIR_WEIGHTS);
        String hair = BloomWardrobeData.HAIRS[hairIx];
        String siteName = SITE_NAMES[site];
        if (siteName.equals("military") && (hair.equals("long") || hair.equals("bun") || hair.equals("curly"))) hair = "buzz";
        int hairRgb = BloomWardrobeData.HAIR_RGB[weighted(r, BloomWardrobeData.HAIR_RGB_WEIGHTS)];
        String acc = BloomWardrobeData.ACCESSORIES[weighted(r, BloomWardrobeData.ACC_WEIGHTS)];
        if (acc.equals("own")) acc = BloomWardrobeData.OWN[site].isEmpty() ? "none" : BloomWardrobeData.OWN[site];
        int shoe = pick(r, BloomWardrobeData.SHOES);
        int hat = pick(r, BloomWardrobeData.HAT_RGB);
        int hardHat = pick(r, BloomWardrobeData.HARD_HATS);
        int bag = pick(r, BloomWardrobeData.BAGS);

        int skinRgb = mix(tone, PALLOR[kind.biome()], BloomWardrobeData.PALLOR);
        int hairCol = switch (hair) {
            case "bald" -> skinRgb;
            case "buzz" -> mix(hairRgb, skinRgb, 0.35);
            default -> hairRgb;
        };
        int accCol = accPal >= 0 ? accPal : acc.equals("bag") ? bag : LANYARD;

        // What it has on, head first; anything its growths would clip is left off.
        List<String> wear = new ArrayList<>();
        boolean hardHatOn = acc.equals("hard_hat") && !barred.contains("hard_hat");
        if (hardHatOn) wear.add("hard_hat");
        else if (headWear(hair) && !barred.contains(hair)) wear.add(hair);
        for (String w : new String[]{"glasses", "mask"}) if (acc.equals(w) && !barred.contains(w)) wear.add(w);
        for (String w : new String[]{"bag", "badge", "tags"}) if (acc.equals(w) && !barred.contains(w)) wear.add(w);

        int[] dyes = {top, top, low, low, shoe, hairCol, hardHatOn ? hardHat : hat, accCol};
        return new BloomDress(outfit, site + 1, dyes, gain(skinRgb), hair, List.copyOf(wear));
    }

    /** CitySite names after NONE, in order (the catalogue's weight columns). */
    private static final String[] SITE_NAMES = {"home", "shop", "office", "penthouse", "garage", "industrial", "hospital",
            "military", "metro", "sewer"};

    /** The colour it shows (what the tint gives once the skin material's grey multiplies it). */
    public int skinShown() {
        return scale(skin, 1 / SKIN_GAIN);
    }

    private static int gain(int rgb) {
        return scale(rgb, SKIN_GAIN);
    }

    private static int scale(int rgb, double f) {
        int rr = Math.min(255, (int) Math.round(((rgb >> 16) & 255) * f));
        int gg = Math.min(255, (int) Math.round(((rgb >> 8) & 255) * f));
        int bb = Math.min(255, (int) Math.round((rgb & 255) * f));
        return rr << 16 | gg << 8 | bb;
    }

    static int mix(int a, int b, double t) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) {
            int x = (a >> s) & 255, y = (b >> s) & 255;
            out |= Math.max(0, Math.min(255, (int) Math.round(x + (y - x) * t))) << s;
        }
        return out;
    }

    private static int pick(SplittableRandom r, int[] pal) {
        return pal[r.nextInt(pal.length)];
    }

    private static double[] toDouble(int[] w) {
        double[] d = new double[w.length];
        for (int i = 0; i < w.length; i++) d[i] = w[i];
        return d;
    }

    private static int weighted(SplittableRandom r, double[] w) {
        double tot = 0;
        for (double v : w) tot += v;
        if (tot <= 0) return 0;
        double x = r.nextDouble() * tot;
        for (int i = 0; i < w.length; i++) {
            x -= w[i];
            if (x < 0 && w[i] > 0) return i;
        }
        for (int i = w.length - 1; i >= 0; i--) if (w[i] > 0) return i;
        return 0;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }
}

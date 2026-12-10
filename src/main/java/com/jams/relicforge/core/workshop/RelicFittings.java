package com.jams.relicforge.core.workshop;

import com.jams.relicforge.core.cast.CastProfile;

import java.util.List;

/**
 * Relic forging rework (R11 A): what a relic's fittings do to how it casts. A bezel (turned at the Lathe) shortens its
 * cooldown, a lens (a gem cut at the Jeweller's Bench) lengthens its reach (range and radius), a coil (wire drawn at the
 * Wire Bench) lowers its cost; each by up to {@link #BEZEL}, {@link #LENS} and {@link #COIL} for a flawless fitting,
 * in proportion to its quality. They never touch rank or damage. A set piece's cooldown floor still holds.
 */
public final class RelicFittings {
    private RelicFittings() {}

    public static final double BEZEL = 0.06, LENS = 0.08, COIL = 0.08;

    /** The share a fitting of {@code slot} at {@code quality} gives (0 for a slot a relic doesn't take). */
    public static double share(FittingSlot slot, double quality) {
        double q = Math.max(0, Math.min(1, quality));
        return switch (slot) {
            case BEZEL -> BEZEL * q;
            case LENS -> LENS * q;
            case COIL -> COIL * q;
            default -> 0;
        };
    }

    /** The share of {@code slot} among {@code fittings} (the best, should there be two). */
    public static double share(List<Fitting> fittings, FittingSlot slot) {
        double best = 0;
        if (fittings != null) for (Fitting f : fittings) if (f.slot() == slot) best = Math.max(best, share(slot, f.quality()));
        return best;
    }

    /** {@code p} as these fittings tune it. */
    public static CastProfile apply(CastProfile p, List<Fitting> fittings) {
        if (p == null || fittings == null || fittings.isEmpty()) return p;
        double bezel = share(fittings, FittingSlot.BEZEL), lens = share(fittings, FittingSlot.LENS), coil = share(fittings, FittingSlot.COIL);
        if (bezel == 0 && lens == 0 && coil == 0) return p;
        int cd = (int) Math.round(p.cooldownTicks() * (1 - bezel));
        if (p.cooldownTicks() >= CastProfile.SET_PIECE_COOLDOWN) cd = Math.max(CastProfile.SET_PIECE_COOLDOWN, cd);
        return new CastProfile(p.mode(), p.resource(), p.cost() * (1 - coil), p.costPerSecond() * (1 - coil), cd, p.damage(),
                p.range() * (1 + lens), p.radius() * (1 + lens), p.extraTargets(), p.enemiesOnly(), p.lifestealFraction(), p.angle(), p.hop());
    }

    /**
     * The fitting a relic's slot takes from what the smith carries: its own kind, or the gear kind made at the same
     * bench (a cut gem serves as a lens, a spool of inlay wire wound as a coil). Null if {@code f} can't go there.
     */
    public static Fitting as(FittingSlot slot, Fitting f) {
        if (f == null) return null;
        if (f.slot() == slot) return f;
        if (slot == FittingSlot.LENS && f.slot() == FittingSlot.GEM || slot == FittingSlot.COIL && f.slot() == FittingSlot.INLAY) {
            return new Fitting(slot, f.material(), f.element(), f.quality(), "", f.maker());
        }
        return null;
    }
}

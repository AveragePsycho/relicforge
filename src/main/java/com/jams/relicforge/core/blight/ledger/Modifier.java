package com.jams.relicforge.core.blight.ledger;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * A risk taken on with a contract for better pay (question 14A): the endless dial the player sets. Each risk is offered
 * only on the contracts where it bites ({@link #fits}): no healing and the Hive's hunt need a place to fight in, one life
 * needs a job that can kill you, and a rush needs a job whose pace is yours, so a forge errand offers the rush alone.
 */
public enum Modifier {
    /** Nothing heals you near the target. */
    NO_HEALING(1.4),
    /** One death and the contract is torn up. */
    ONE_LIFE(1.6),
    /** The Hive always knows where you are near the target: its creatures come for you first. */
    HUNTED(1.3),
    /** Taken from the Bargainer (rf232): his contracts pay half again. Not a risk you pick; it comes with where you took it. */
    BARGAIN(1.5, false),
    /** Finish it within a day of taking it or it's torn up. (Last, so the bits of contracts already saved keep their meaning.) */
    RUSHED(1.3);

    /** The risks a player may pick on the board, in the order the book lists them. */
    public static final List<Modifier> RISKS = List.of(NO_HEALING, ONE_LIFE, HUNTED, RUSHED);

    /** How long a rushed contract has: one day. */
    public static final long RUSH = 24000L;

    public final double pay;
    public final boolean risk;

    Modifier(double pay) {
        this(pay, true);
    }

    Modifier(double pay, boolean risk) {
        this.pay = pay;
        this.risk = risk;
    }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Whether this risk means anything on {@code o}. The Blight's own contracts take every risk but the rush on a Hold the
     * Line (the night sets its pace) or a Witness (the Crucible does). Errands: no healing where there's a place to fight
     * (a trap, a structure, the Backrooms), one life where the job itself can kill you, the hunt only in the Backrooms
     * (their Facsimiles come for you), and the rush on every errand.
     */
    public boolean fits(Board.Offer o) {
        if (!risk) return true;
        QuestKind k = o.kind();
        return switch (this) {
            case NO_HEALING -> !k.errand || k == QuestKind.DISARM || k == QuestKind.DELVE || Errands.backrooms(o);
            case ONE_LIFE -> !k.errand || Errands.dangerous(k);
            case HUNTED -> !k.errand || Errands.backrooms(o);
            case RUSHED -> k != QuestKind.HOLD_LINE && k != QuestKind.WITNESS;
            default -> true;
        };
    }

    /** The risks a player may pick on {@code o}. */
    public static List<Modifier> risks(Board.Offer o) {
        return RISKS.stream().filter(m -> m.fits(o)).toList();
    }

    public static double pay(Set<Modifier> mods) {
        double m = 1;
        for (Modifier x : mods) m *= x.pay;
        return m;
    }

    public static int bits(Collection<Modifier> mods) {
        int b = 0;
        for (Modifier x : mods) b |= 1 << x.ordinal();
        return b;
    }

    public static Set<Modifier> of(int bits) {
        Set<Modifier> s = java.util.EnumSet.noneOf(Modifier.class);
        for (Modifier x : values()) if ((bits & (1 << x.ordinal())) != 0) s.add(x);
        return s;
    }
}

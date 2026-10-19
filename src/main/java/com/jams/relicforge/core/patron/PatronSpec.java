package com.jams.relicforge.core.patron;

import com.jams.relicforge.core.rite.Rite;

/**
 * A patron rite's numbers, read from its {@link Rite} (core.rite.PatronRite composes them).
 *
 * @param patron       who it is
 * @param name         its own name ("Ulmarrow"), shown with its title
 * @param boonCost     favour a boon spends
 * @param boonSeconds  how long a boon's effects last
 * @param boonBoost    levels added to the boon's effects (Mythic)
 * @param gain         favour multiplier on everything it is given
 * @param decay        favour it forgets a day (24000 ticks) without being tended
 * @param gifts        how many of its gifts it can grant (0 below Fabled)
 * @param requests     whether it asks for deeds (Fabled and up)
 * @param callCost     favour calling it onto the field spends (0: it can't be called; Mythic only)
 * @param callSeconds  how long it stays when called
 * @param chance       a kill-triggered patron's chance to answer a kill with its boon
 * @param saveCost     favour a fatal-triggered patron spends to save you
 */
public record PatronSpec(PatronKind patron, String name, double boonCost, int boonSeconds, int boonBoost, double gain, double decay,
                         int gifts, boolean requests, double callCost, int callSeconds, double chance, double saveCost) {
    /** The most favour a patron holds. */
    public static final double MAX = 100;
    /** Favour an invocation smite (the invocation motif) spends. */
    public static final double SMITE_COST = 2;

    public static PatronSpec of(Rite rite) {
        return new PatronSpec(PatronKind.of(rite.str("patron", "")), rite.str("name", "Nameless"),
                rite.num("boon_cost", 25), rite.integer("boon_seconds", 12), rite.integer("boon_boost", 0), rite.num("gain", 1),
                rite.num("decay", 12), rite.integer("gifts", 0), rite.flag("requests"), rite.num("call_cost", 0),
                rite.integer("call_seconds", 0), rite.num("chance", 0.25), rite.num("save_cost", 40));
    }

    /** "Ulmarrow, the Drowned God". */
    public String fullName() {
        return name + ", " + patron.title();
    }

    public boolean callable() {
        return callCost > 0 && callSeconds > 0;
    }
}

package com.jams.relicforge.core.blight.ledger;

import java.util.Set;

/** What a contract pays: Renown, Assimilation XP, relics (and their level), ichor; scaled by strain, goal and risk. */
public record Pay(int renown, long xp, int relics, int relicStrain, int ichor) {
    public static Pay of(QuestKind kind, int strain, int goal, Set<Modifier> mods) {
        double s = Math.max(0, strain);
        double risk = Modifier.pay(mods);
        // Contracts asking for many (Knots, veins) pay a little more for each beyond the first.
        double size = 1 + 0.25 * Math.max(0, goal - 1) * (kind == QuestKind.CUT || kind == QuestKind.SEVER ? 1 : 0);
        int renown = (int) Math.round(kind.renown * (1 + s / 60) * size * risk);
        long xp = Math.round(kind.xp * 150 * (1 + s / 25) * size * risk); // XP balancing pass (X7): x1.5
        int relics = kind.relics + (risk >= 2 && kind.relics > 0 ? 1 : 0);
        int ichor = (int) Math.round(kind.ichor * ICHOR_SHARE * (1 + s / 100) * risk);
        return new Pay(renown, xp, relics, strain + (kind == QuestKind.UNMAKE ? 60 : 20), ichor);
    }

    /** The share of a kind's base ichor a contract pays (toned down 2026-10-28: was all of it). */
    public static final double ICHOR_SHARE = 0.6;

    /** How many creatures a Purge asks for. */
    public static int purgeGoal(int strain) {
        return Math.min(20, 6 + Math.max(0, strain) / 12);
    }
}

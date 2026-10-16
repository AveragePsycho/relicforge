package com.jams.relicforge.core.emblem;

/**
 * Slots and seats (Emblems, 2026-10-16). A Spatial Core has ten <b>slots</b>, each holding a relic or an emblem; every
 * equipped relic has a <b>seat</b>. A plain relic in slot {@code s} sits in seat {@code s * MEMBERS}; an emblem's members
 * sit in seats {@code s * MEMBERS} to {@code s * MEMBERS + MEMBERS - 1}, in the order they were bound. The layout is
 * fixed, so a seat's index never shifts when another slot changes, and every per-relic state (cooldowns, toggles, mutes,
 * the selection) is kept per seat. Pure.
 */
public final class Seats {
    private Seats() {}

    public static final int SLOTS = 10;
    /** The most relics one emblem holds. */
    public static final int MEMBERS = 6;
    public static final int SEATS = SLOTS * MEMBERS;

    public static int seat(int slot, int member) {
        return slot * MEMBERS + member;
    }

    /** The seat a plain relic in {@code slot} takes (an emblem's first member). */
    public static int first(int slot) {
        return slot * MEMBERS;
    }

    public static int slot(int seat) {
        return seat / MEMBERS;
    }

    public static int member(int seat) {
        return seat % MEMBERS;
    }

    public static boolean valid(int seat) {
        return seat >= 0 && seat < SEATS;
    }

    public static long bit(int seat) {
        return 1L << seat;
    }

    /** Every seat of {@code slot} as a mask. */
    public static long slotMask(int slot) {
        return ((1L << MEMBERS) - 1) << (slot * MEMBERS);
    }

    /** A mask kept per slot (before emblems, bit i for slot i), moved onto each slot's first seat. */
    public static long fromSlotMask(int slotMask) {
        long out = 0;
        for (int s = 0; s < SLOTS; s++) if ((slotMask & (1 << s)) != 0) out |= bit(first(s));
        return out;
    }
}

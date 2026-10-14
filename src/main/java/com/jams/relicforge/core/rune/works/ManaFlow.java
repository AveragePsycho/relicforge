package com.jams.relicforge.core.rune.works;

import java.util.List;

/**
 * Mana moving over one conduit network each cycle (Runeworks). Kilns make it, Cisterns keep it, everything else
 * on the network (modules, and ordinary arrays carved on a tapped block) spends it. Makers fill spenders first, then
 * Cisterns; Cisterns fill spenders with what makers couldn't, then top up a maker's reserve ({@link Member#keep}). What crosses loses the network's share
 * ({@link WorksRules#efficiency}).
 */
public final class ManaFlow {
    private ManaFlow() {}

    public enum Kind { MAKER, STORE, SPENDER }

    /** One keystone or array on a network: what it holds now, and the most it can. */
    public static final class Member {
        public final Kind kind;
        public final double cap;
        public double charge;
        /** A maker's reserve: it gives only what's above this, and Cisterns fill it up to this. */
        public double keep;

        public Member(Kind kind, double charge, double cap) {
            this.kind = kind;
            this.charge = charge;
            this.cap = cap;
        }

        double room() {
            return Math.max(0, (kind == Kind.MAKER ? Math.min(cap, keep) : cap) - charge);
        }

        double spare() {
            return kind == Kind.MAKER ? Math.max(0, charge - keep) : charge;
        }
    }

    /** Moves Mana between {@code members} in place; returns how much arrived anywhere. */
    public static double balance(List<Member> members, double efficiency) {
        double moved = 0;
        moved += move(members, Kind.MAKER, Kind.SPENDER, efficiency);
        moved += move(members, Kind.STORE, Kind.SPENDER, efficiency);
        moved += move(members, Kind.MAKER, Kind.STORE, efficiency);
        moved += move(members, Kind.STORE, Kind.MAKER, efficiency);
        return moved;
    }

    /** From every {@code from} to every {@code to}, spread over the takers by the room each has. */
    private static double move(List<Member> members, Kind from, Kind to, double eff) {
        double have = 0, room = 0;
        for (Member m : members) {
            if (m.kind == from) have += m.spare();
            if (m.kind == to) room += m.room();
        }
        if (have <= 1e-9 || room <= 1e-9 || eff <= 0) return 0;
        double arrive = Math.min(room, have * eff);
        double spend = arrive / eff;
        for (Member m : members) {
            if (m.kind == from) m.charge -= m.spare() / have * spend;
            else if (m.kind == to) m.charge += m.room() / room * arrive;
        }
        for (Member m : members) m.charge = Math.max(0, Math.min(Math.max(m.cap, m.charge), m.charge));
        return arrive;
    }
}

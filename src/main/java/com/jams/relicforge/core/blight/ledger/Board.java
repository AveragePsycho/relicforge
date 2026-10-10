package com.jams.relicforge.core.blight.ledger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * What the Ledger offers, read off the world as it stands (part 2 section 5): no quest is written by hand, each points
 * at a real Hive, Hold, Spire or Crucible. Arcs follow the world's own state: a Hold's rumour (Survey) and its Purge,
 * then its Knots (Cut), then its Sovereign (Dethrone) once they are cut; an ascended Hold or a Spire ends in
 * {@link QuestKind#UNMAKE}, a Spire's arc running Survey, Sever, Witness, Unmake.
 */
public final class Board {
    private Board() {}

    public enum TargetType { HIVE, HOLD, SPIRE, CRUCIBLE, CAPTIVE, GRAVE, VILLAGE, ERRAND, TRAP, STRUCTURE }

    /** A Hive in the open (not yet dug in). */
    public record HiveFact(long id, String dim, int x, int y, int z, int strain, boolean sealed) {
        public HiveFact(long id, String dim, int x, int y, int z, int strain) {
            this(id, dim, x, y, z, strain, false);
        }
    }

    /** Someone's villager, horse or pet cocooned by a Hive (rf231). */
    public record CaptiveFact(long id, String dim, int x, int y, int z, int strain) {}

    /** What a player dropped when they died in a Hold (rf231). */
    public record GraveFact(long id, String dim, int x, int y, int z, int strain) {}

    /** A village a Hive has found and will take at its next chance (rf231). */
    public record VillageFact(long id, String dim, int x, int y, int z, int strain) {}

    /** A Hold: its floors above the Throne, how many Knots are cut, the rooms of its first floor (what a Survey walks). */
    public record HoldFact(long hive, String dim, int x, int y, int z, int strain, int floors, int cut, int rooms,
                           boolean surveyed, boolean throneOpen, boolean dethroned, int crucible) {}

    /** A Spire (a Convergence): its veins, how many are cut, whether its Crucible has opened, whether it is unmade. */
    public record SpireFact(int id, String dim, int x, int y, int z, int strain, int veins, int cut, boolean open,
                            boolean unmade, boolean surveyed) {}

    /** A Crucible: built (its hall has grown), its Hegemon risen, beaten; witnessed by anyone yet. */
    public record CrucibleFact(int id, String dim, int x, int y, int z, int strain, boolean built, boolean risen, boolean beaten,
                               boolean witnessed, boolean spire) {}

    public record Facts(List<HiveFact> hives, List<HoldFact> holds, List<SpireFact> spires, List<CrucibleFact> crucibles,
                        List<CaptiveFact> captives, List<GraveFact> graves, List<VillageFact> villages) {
        public Facts(List<HiveFact> hives, List<HoldFact> holds, List<SpireFact> spires, List<CrucibleFact> crucibles) {
            this(hives, holds, spires, crucibles, List.of(), List.of(), List.of());
        }
    }

    /**
     * One contract on the board. {@code key} names it uniquely (kind and target); step/of place it in its arc. An
     * errand's {@code spec} says what it asks ({@link Errands.Spec}); one with no place has an empty {@code dim}.
     */
    public record Offer(String key, QuestKind kind, TargetType type, long target, String dim, int x, int y, int z, int strain,
                        int goal, int step, int of, String spec) {
        public Offer {
            spec = spec == null ? "" : spec;
        }

        public Offer(String key, QuestKind kind, TargetType type, long target, String dim, int x, int y, int z, int strain, int goal, int step, int of) {
            this(key, kind, type, target, dim, x, y, z, strain, goal, step, of, "");
        }

        /** Placeless errands can be done anywhere: they sort after everything in this dimension, before other dimensions. */
        public boolean anywhere() {
            return dim.isEmpty();
        }

        public static final double ANYWHERE = 1e7;

        public double distance(String fromDim, double fx, double fz) {
            if (anywhere()) return ANYWHERE;
            if (!dim.equals(fromDim)) return Double.MAX_VALUE;
            return Math.hypot(x - fx, z - fz);
        }
    }

    public static String key(QuestKind kind, TargetType type, long target) {
        return kind.key() + ":" + type.name().toLowerCase(java.util.Locale.ROOT) + ":" + target;
    }

    /** Hives weaker than this aren't worth a contract; ones this strong are sealed, and from this strong they field a quarry. */
    public static final int PURGE_FROM = 10, SEAL_FROM = 15, HUNT_FROM = 25;

    /** What the Bargainer deals in (rf232): the big contracts, the ends of arcs. */
    public static final java.util.Set<QuestKind> BIG = java.util.EnumSet.of(QuestKind.CUT, QuestKind.DETHRONE, QuestKind.WITNESS,
            QuestKind.UNMAKE, QuestKind.HUNT, QuestKind.HOLD_LINE);

    public static List<Offer> big(List<Offer> all) {
        List<Offer> out = new ArrayList<>();
        for (Offer o : all) if (BIG.contains(o.kind())) out.add(o);
        return out;
    }

    /** Waves a village must hold through. */
    public static final int WAVES = 3;

    public static List<Offer> offers(Facts f) {
        List<Offer> out = new ArrayList<>();
        for (HiveFact h : f.hives()) {
            if (h.strain() < PURGE_FROM) continue;
            out.add(offer(QuestKind.PURGE, TargetType.HIVE, h.id(), h.dim(), h.x(), h.y(), h.z(), h.strain(), Pay.purgeGoal(h.strain()), 1, 3));
            if (h.strain() >= HUNT_FROM) out.add(offer(QuestKind.HUNT, TargetType.HIVE, h.id(), h.dim(), h.x(), h.y(), h.z(), h.strain(), 1, 2, 3));
            if (h.strain() >= SEAL_FROM && !h.sealed()) out.add(offer(QuestKind.SEAL, TargetType.HIVE, h.id(), h.dim(), h.x(), h.y(), h.z(), h.strain(), 1, 3, 3));
        }
        for (CaptiveFact c : f.captives()) out.add(offer(QuestKind.RESCUE, TargetType.CAPTIVE, c.id(), c.dim(), c.x(), c.y(), c.z(), c.strain(), 1, 1, 1));
        for (GraveFact g : f.graves()) out.add(offer(QuestKind.RECOVER, TargetType.GRAVE, g.id(), g.dim(), g.x(), g.y(), g.z(), g.strain(), 1, 1, 1));
        for (VillageFact v : f.villages())
            out.add(offer(QuestKind.HOLD_LINE, TargetType.VILLAGE, v.id(), v.dim(), v.x(), v.y(), v.z(), v.strain(), WAVES, 1, 1));
        for (HoldFact h : f.holds()) {
            if (h.dethroned() && h.crucible() < 0) continue;
            boolean ascended = h.crucible() >= 0;
            int of = ascended ? 5 : 4;
            if (!ascended) {
                if (!h.surveyed() && h.rooms() > 0) out.add(offer(QuestKind.SURVEY, TargetType.HOLD, h.hive(), h, h.rooms(), 1, of));
                out.add(offer(QuestKind.PURGE, TargetType.HOLD, h.hive(), h, Pay.purgeGoal(h.strain()), 2, of));
                if (h.cut() < h.floors()) out.add(offer(QuestKind.CUT, TargetType.HOLD, h.hive(), h, h.floors() - h.cut(), 3, of));
                if (h.throneOpen() && !h.dethroned()) out.add(offer(QuestKind.DETHRONE, TargetType.HOLD, h.hive(), h, 1, 4, of));
            }
        }
        for (SpireFact s : f.spires()) {
            if (s.unmade()) continue;
            if (!s.surveyed()) out.add(offer(QuestKind.SURVEY, TargetType.SPIRE, s.id(), s.dim(), s.x(), s.y(), s.z(), s.strain(), 1, 1, 4));
            if (!s.open() && s.cut() < s.veins()) out.add(offer(QuestKind.SEVER, TargetType.SPIRE, s.id(), s.dim(), s.x(), s.y(), s.z(), s.strain(), s.veins() - s.cut(), 2, 4));
        }
        for (CrucibleFact c : f.crucibles()) {
            if (c.beaten() || !c.built()) continue;
            int of = c.spire() ? 4 : 5;
            if (!c.witnessed() && !c.risen()) out.add(offer(QuestKind.WITNESS, TargetType.CRUCIBLE, c.id(), c.dim(), c.x(), c.y(), c.z(), c.strain(), 1, of - 1, of));
            out.add(offer(QuestKind.UNMAKE, TargetType.CRUCIBLE, c.id(), c.dim(), c.x(), c.y(), c.z(), c.strain(), 1, of, of));
        }
        return out;
    }

    private static Offer offer(QuestKind k, TargetType t, long id, HoldFact h, int goal, int step, int of) {
        return offer(k, t, id, h.dim(), h.x(), h.y(), h.z(), h.strain(), goal, step, of);
    }

    private static Offer offer(QuestKind k, TargetType t, long id, String dim, int x, int y, int z, int strain, int goal, int step, int of) {
        return new Offer(key(k, t, id), k, t, id, dim, x, y, z, strain, Math.max(1, goal), step, of);
    }

    /** The board as seen from a place: nearest first (other dimensions last), at most {@code most}. */
    public static List<Offer> near(List<Offer> all, String dim, double x, double z, int most) {
        List<Offer> out = new ArrayList<>(all);
        out.sort(Comparator.comparingDouble((Offer o) -> o.distance(dim, x, z)).thenComparing(Offer::key));
        return out.size() > most ? new ArrayList<>(out.subList(0, most)) : out;
    }
}

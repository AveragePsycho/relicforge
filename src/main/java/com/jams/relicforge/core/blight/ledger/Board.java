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

    public enum TargetType { HIVE, HOLD, SPIRE, CRUCIBLE }

    /** A Hive in the open (not yet dug in). */
    public record HiveFact(long id, String dim, int x, int y, int z, int strain) {}

    /** A Hold: its floors above the Throne, how many Knots are cut, the rooms of its first floor (what a Survey walks). */
    public record HoldFact(long hive, String dim, int x, int y, int z, int strain, int floors, int cut, int rooms,
                           boolean surveyed, boolean throneOpen, boolean dethroned, int crucible) {}

    /** A Spire (a Convergence): its veins, how many are cut, whether its Crucible has opened, whether it is unmade. */
    public record SpireFact(int id, String dim, int x, int y, int z, int strain, int veins, int cut, boolean open,
                            boolean unmade, boolean surveyed) {}

    /** A Crucible: built (its hall has grown), its Hegemon risen, beaten; witnessed by anyone yet. */
    public record CrucibleFact(int id, String dim, int x, int y, int z, int strain, boolean built, boolean risen, boolean beaten,
                               boolean witnessed, boolean spire) {}

    public record Facts(List<HiveFact> hives, List<HoldFact> holds, List<SpireFact> spires, List<CrucibleFact> crucibles) {}

    /** One contract on the board. {@code key} names it uniquely (kind and target); step/of place it in its arc. */
    public record Offer(String key, QuestKind kind, TargetType type, long target, String dim, int x, int y, int z, int strain,
                        int goal, int step, int of) {
        public double distance(String fromDim, double fx, double fz) {
            if (!dim.equals(fromDim)) return Double.MAX_VALUE;
            return Math.hypot(x - fx, z - fz);
        }
    }

    public static String key(QuestKind kind, TargetType type, long target) {
        return kind.key() + ":" + type.name().toLowerCase(java.util.Locale.ROOT) + ":" + target;
    }

    /** Hives weaker than this aren't worth a contract. */
    public static final int PURGE_FROM = 10;

    public static List<Offer> offers(Facts f) {
        List<Offer> out = new ArrayList<>();
        for (HiveFact h : f.hives()) {
            if (h.strain() < PURGE_FROM) continue;
            out.add(offer(QuestKind.PURGE, TargetType.HIVE, h.id(), h.dim(), h.x(), h.y(), h.z(), h.strain(), Pay.purgeGoal(h.strain()), 1, 2));
        }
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

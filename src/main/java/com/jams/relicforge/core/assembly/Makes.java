package com.jams.relicforge.core.assembly;

import com.jams.relicforge.core.workshop.FittingShape;
import com.jams.relicforge.core.workshop.FittingSlot;

import java.util.ArrayList;
import java.util.List;

/**
 * Assemblies step 2: what a fitting station is asked to make, picked on its screen before the game (Q17 A). A make is
 * one of:
 * <ul>
 *   <li>{@code fit:<slot>:<shape>}: a forged piece's fitting in one of its slot's shapes;</li>
 *   <li>{@code part:<kind>:<variant>:<mount>}: an Assembly component.</li>
 * </ul>
 * A component turned on the lathe or sewn on the frame plays the game of the fitting nearest its own size
 * ({@link #game}): a stock turns like a haft, a feed like a grip.
 *
 * <p>Station ids are the {@code Station} enum's lower-case names (lathe, stitching_frame, wire_bench, jewellers_bench).
 */
public record Makes(String kind, String what, String shape, Mount mount) {
    public static final String FIT = "fit", PART = "part";

    public static Makes fitting(FittingSlot slot, String shape) {
        return new Makes(FIT, slot.id(), shape == null || shape.isEmpty() ? FittingShape.fallback(slot) : shape, null);
    }

    public static Makes part(PartKind k, String variant, Mount mount) {
        return new Makes(PART, k.id(), variant, mount);
    }

    public boolean isPart() {
        return PART.equals(kind);
    }

    public FittingSlot slot() {
        return isPart() ? null : FittingSlot.byId(what);
    }

    public PartKind partKind() {
        return isPart() ? PartKind.byId(what) : null;
    }

    public String encode() {
        return isPart() ? PART + ":" + what + ":" + shape + ":" + (mount == null ? Mount.STANDARD : mount).id()
                : FIT + ":" + what + ":" + shape;
    }

    /** A make, or a bare slot id as older clients send it (its default shape). Null when it isn't one. */
    public static Makes decode(String s) {
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split(":", -1);
        if (p.length == 1) {
            FittingSlot slot = FittingSlot.byId(p[0]);
            return slot == null ? null : fitting(slot, "");
        }
        if (FIT.equals(p[0]) && p.length == 3) {
            FittingSlot slot = FittingSlot.byId(p[1]);
            if (slot == null) return null;
            FittingShape.Shape sh = FittingShape.get(slot, p[2]);
            return fitting(slot, sh == null ? "" : sh.id());
        }
        if (PART.equals(p[0]) && p.length == 4) {
            PartKind k = PartKind.byId(p[1]);
            Mount m = Mount.byId(p[3]);
            if (k == null || m == null) return null;
            PartKind.Variant v = k.variant(p[2]);
            if (v == null || !mounts(k, v.id()).contains(m)) return null;
            return part(k, v.id(), m);
        }
        return null;
    }

    /** The components a station makes, beside its fittings. */
    public static List<PartKind> parts(String station) {
        return switch (station) {
            case "lathe" -> List.of(PartKind.STOCK, PartKind.GRIP, PartKind.FEED, PartKind.UNDER, PartKind.NOZZLE);
            case "stitching_frame" -> List.of(PartKind.HOSE);
            case "wire_bench" -> List.of(PartKind.PUMP, PartKind.DRIVE);
            case "jewellers_bench" -> List.of(PartKind.SIGHT);
            default -> List.of();
        };
    }

    /** Whether {@code station} makes this. */
    public boolean madeAt(String station, List<FittingSlot> fittings) {
        if (isPart()) return partKind() != null && parts(station).contains(partKind());
        return slot() != null && fittings.contains(slot());
    }

    /** The fitting whose game a make plays (its own slot, or for a component the fitting nearest its size). */
    public FittingSlot game() {
        if (!isPart()) return slot();
        return switch (partKind()) {
            case STOCK, NOZZLE -> FittingSlot.HAFT;
            case UNDER -> FittingSlot.GUARD;
            case FEED -> FittingSlot.POMMEL;
            case HOSE -> FittingSlot.WRAP;
            default -> FittingSlot.GRIP;
        };
    }

    /** The mounts a component variant can be made in. */
    public static List<Mount> mounts(PartKind k, String variant) {
        PartKind.Variant v = k.variant(variant);
        List<Mount> out = new ArrayList<>();
        if (v == null) return out;
        // only the Lockwork comes in sizes: every other family's own parts are made standard
        if (!v.families().contains(Family.LOCKWORK)) return v.in(Mount.STANDARD) ? List.of(Mount.STANDARD) : out;
        for (Mount m : Mount.values()) if (v.in(m)) out.add(m);
        return out;
    }

    /** Every make a station offers, for its picker: fittings in each shape, components in each variant and mount. */
    public static List<Makes> all(String station, List<FittingSlot> fittings) {
        List<Makes> out = new ArrayList<>();
        for (FittingSlot s : fittings) {
            if (FittingShape.of(s).isEmpty()) out.add(fitting(s, ""));
            else for (FittingShape.Shape sh : FittingShape.of(s)) out.add(fitting(s, sh.id()));
        }
        for (PartKind k : parts(station))
            for (PartKind.Variant v : k.variants())
                for (Mount m : mounts(k, v.id())) out.add(part(k, v.id(), m));
        return out;
    }
}

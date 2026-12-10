package com.jams.relicforge.core.assembly;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Assemblies: the four frame families (Q2 A) and each one's part tree. A tree is rooted at the frame; a slot's
 * parent is the part it hangs off, so a barrel's muzzle and under-mount open only once a barrel is on. No tree is
 * deeper than four, so the bench can always show all of it.
 *
 * <p>{@link #path} is the line a shot (or a stream, a drive's blow, a seat's pull) runs along, frame side first: runes
 * act on their own part and everything further out along it (Q5 A, conduction), never back towards the frame.
 */
public enum Family {
    /** Firearms (Q22 A: one family in three sizes, the gun type comes from its parts). */
    LOCKWORK,
    /** Sprayers: a tank of smeltery fluid or alchemy brew pushed out through a nozzle. */
    BELLOWS,
    /** Mechanised melee: a forged weapon laid on the frame whole, with a drive and a reservoir. */
    DRIVE,
    /** Rune tools: a forged tool laid on the frame, with an Enchant Seat and a reservoir. */
    TOOL;

    public record Slot(String id, PartKind kind, String parent, int depth) {}

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Family byId(String id) {
        for (Family f : values()) if (f.id().equals(id)) return f;
        return null;
    }

    /** Every slot of this family's tree, parents before their children. */
    public List<Slot> slots() {
        List<Slot> s = new ArrayList<>();
        switch (this) {
            case LOCKWORK -> {
                s.add(new Slot("chamber", PartKind.CHAMBER, "", 1));
                s.add(new Slot("lock", PartKind.LOCK, "", 1));
                s.add(new Slot("feed", PartKind.FEED, "", 1));
                s.add(new Slot("grip", PartKind.GRIP, "", 1));
                s.add(new Slot("stock", PartKind.STOCK, "", 1));
                s.add(new Slot("sight", PartKind.SIGHT, "", 1));
                s.add(new Slot("barrel", PartKind.BARREL, "chamber", 2));
                s.add(new Slot("muzzle", PartKind.MUZZLE, "barrel", 3));
                s.add(new Slot("under", PartKind.UNDER, "barrel", 3));
            }
            case BELLOWS -> {
                s.add(new Slot("tank", PartKind.TANK, "", 1));
                s.add(new Slot("pump", PartKind.PUMP, "", 1));
                s.add(new Slot("hose", PartKind.HOSE, "", 1));
                s.add(new Slot("lock", PartKind.LOCK, "", 1));
                s.add(new Slot("grip", PartKind.GRIP, "", 1));
                s.add(new Slot("sight", PartKind.SIGHT, "", 1));
                s.add(new Slot("nozzle", PartKind.NOZZLE, "tank", 2));
            }
            case DRIVE -> {
                s.add(new Slot("drive", PartKind.DRIVE, "", 1));
                s.add(new Slot("reservoir", PartKind.RESERVOIR, "", 1));
                s.add(new Slot("grip", PartKind.GRIP, "", 1));
                s.add(new Slot("head", PartKind.HEAD, "drive", 2));
            }
            case TOOL -> {
                s.add(new Slot("head", PartKind.HEAD, "", 1));
                s.add(new Slot("reservoir", PartKind.RESERVOIR, "", 1));
                s.add(new Slot("seat", PartKind.SEAT, "head", 2));
            }
        }
        return s;
    }

    public Slot slot(String id) {
        for (Slot s : slots()) if (s.id().equals(id)) return s;
        return null;
    }

    /** The slots a shot (stream, blow, pull) runs through, frame side first. */
    public List<String> path() {
        return switch (this) {
            case LOCKWORK -> List.of("chamber", "barrel", "muzzle");
            case BELLOWS -> List.of("tank", "nozzle");
            case DRIVE -> List.of("drive", "head");
            case TOOL -> List.of("seat");
        };
    }

    /** Whether this family's frames come in sizes (only the Lockwork). */
    public boolean sized() {
        return this == LOCKWORK;
    }

    /** Whether holding it takes over the mouse like a shooter (Q13, decided): aim right, fire left, R reload. */
    public boolean shooter() {
        return this == LOCKWORK || this == BELLOWS;
    }
}

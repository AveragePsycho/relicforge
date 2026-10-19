package com.jams.relicforge.core.transmute;

import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.rite.Rite;

import java.util.ArrayList;
import java.util.List;

/**
 * A Transmutation rite's numbers (core.rite.TransmutationRite), read from its parameters.
 *
 * @param slots      circles the book holds
 * @param maxSize    the largest size a circle may be drawn at
 * @param seconds    how long a shape stands before the ground grows back
 * @param power      the rite's strength, times every shape's hit
 * @param reach      how far a far circle crawls out to where you aim (blocks)
 * @param harvest    how far round the circle it draws ground from (blocks)
 * @param start      the shapes a new book knows
 * @param insight    the insight a new book starts with
 * @param exchange   the exchange motif: short ground is made up from an enemy's blood
 * @param circleless the circleless modifier: no clap, so it works off the ground and at once
 * @param forbidden  Mythic: the forbidden circles can be learned
 * @param rarity     the relic's rarity, which decides the shapes it can learn
 */
public record TransmuteSpec(int slots, int maxSize, double seconds, double power, double reach, int harvest, List<Shape> start,
                            int insight, boolean exchange, boolean circleless, boolean forbidden, Rarity rarity) {
    /** Ticks from the clap to the ground answering. */
    public static final int CLAP_TICKS = 8;
    /** Uses of one ground before it's mastered (its shapes then hit {@link #MASTERY_BONUS} harder). */
    public static final int MASTERY = 12;
    public static final double MASTERY_BONUS = 1.25;
    /** Insight for the first transmutation of a new ground, for mastering one, and for a kill by a shape. */
    public static final int STUDY_INSIGHT = 2, MASTER_INSIGHT = 3, KILL_INSIGHT = 1;
    public static final int MAX_INSIGHT = 99;
    /** Shapes standing at once per bearer; a new one past this takes the oldest down early. */
    public static final int MAX_LIVE = 4;

    public static TransmuteSpec of(Rite rite) {
        List<Shape> start = new ArrayList<>();
        for (String s : rite.str("start", "spear").split(",")) Shape.byId(s.trim()).ifPresent(start::add);
        if (start.isEmpty()) start.add(Shape.SPEAR);
        return new TransmuteSpec(Math.max(1, rite.integer("slots", 2)), Math.max(1, Math.min(3, rite.integer("size", 2))),
                Math.max(2, rite.num("seconds", 10)), rite.num("power", 1.0), rite.num("reach", 10), Math.max(2, rite.integer("harvest", 4)),
                List.copyOf(start), Math.max(0, rite.integer("insight", 0)), rite.flag("exchange"), rite.flag("circleless"),
                rite.flag("forbidden"), Rarity.values()[Math.max(0, Math.min(Rarity.values().length - 1, rite.integer("tier", 2)))]);
    }

    /** Whether this relic may learn {@code shape} at all: its rarity reached, and forbidden ones only at Mythic. */
    public boolean allows(Shape shape) {
        return rarity.atLeast(shape.min) && (!shape.forbidden() || forbidden);
    }

    /** A new relic's book: what it starts knowing, its first circles drawn, its starting insight. */
    public CircleBook fresh() {
        List<Circle> circles = new ArrayList<>();
        for (int i = 0; i < slots; i++) circles.add(i < start.size() ? new Circle(start.get(i).id(), 1, false) : Circle.EMPTY);
        List<String> known = new ArrayList<>();
        for (Shape s : start) known.add(s.id());
        return new CircleBook(known, circles, 0, insight, java.util.Map.of(), List.of());
    }
}

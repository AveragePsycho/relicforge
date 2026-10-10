package com.jams.relicforge.core.form;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The intangible forms a caster can take (rf87): shade, gaseous, lightning and thought. A form is
 * picked by the relic's first element. While in it, every attack passes through the caster except
 * damage of the form's bane, and damage that ignores invulnerability (the void, /kill). Attacking or
 * casting anything else drops it. Each form also moves differently and draws the body as something
 * physical (client side, {@code client.form}). All numbers live here.
 */
public enum VeilForm {
    /** Tattered black cloth that trails behind; fast and low. Fire burns it. */
    SHADE(Set.of("void", "necrotic", "blood"), Set.of("fire"), 0.35, 1.0, 0.6, 1.8, 1.62, 16),
    /** A rolling cloud of puffs that fits through a one-block gap and falls gently. Wind (force) scatters it. */
    GASEOUS(Set.of("corrosive", "water", "ice", "earth", "fire"), Set.of("force"), -0.2, 0.15, 0.6, 0.6, 0.45, 24),
    /** A cage of branching arcs in the body's shape; sprinting zips you along your aim. Water grounds it. */
    LIGHTNING(Set.of("lightning"), Set.of("water"), 0.25, 1.0, 0.6, 1.8, 1.62, 32),
    /** Stone rune tablets turning round a faint outline; it hovers and is hard to notice. Psychic power reads it. */
    THOUGHT(Set.of("psychic", "spatial", "force"), Set.of("psychic"), 0.0, 0.0, 0.6, 1.8, 1.62, 8);

    /** Elements that pick this form. */
    public final Set<String> elements;
    /** Elements that still hurt it. */
    public final Set<String> bane;
    /** Movement speed change while in the form, as a share (0.35 = 35% faster). */
    public final double speedBonus;
    /** Gravity while in the form, as a share of normal. */
    public final double gravity;
    /** The body's box while in the form: width, height and eye height. */
    public final double width, height, eyeHeight;
    /** Mobs further than this many blocks can't see you (for the thought form, about the length of a room). */
    public final double noticeRange;

    VeilForm(Set<String> elements, Set<String> bane, double speedBonus, double gravity,
             double width, double height, double eyeHeight, double noticeRange) {
        this.elements = elements;
        this.bane = bane;
        this.speedBonus = speedBonus;
        this.gravity = gravity;
        this.width = width;
        this.height = height;
        this.eyeHeight = eyeHeight;
        this.noticeRange = noticeRange;
    }

    /** Forms in network order. */
    public static final List<VeilForm> ALL = List.of(values());

    /** The form a relic of these elements takes: its first element's, or shade when it has none that fits. */
    public static VeilForm of(List<String> elements) {
        for (String e : elements) {
            for (VeilForm f : ALL) if (f.elements.contains(ElementBook.base(e))) return f;
        }
        return SHADE;
    }

    public static VeilForm of(String element) {
        return of(List.of(element));
    }

    /** Whether damage of {@code element} ("" for plain physical damage) gets through this form. */
    public boolean hurtBy(String element) {
        return element != null && bane.contains(ElementBook.base(element));
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    // --- shared rules ------------------------------------------------------------------------

    /** Ticks a mob keeps chasing a caster who has taken a form before it loses the trail. */
    public static final int FORGET_TICKS = 60;
    /** A miss shows at most this often per caster, so a swarm doesn't flood the client. */
    public static final int MISS_FX_GAP = 4;
    /** Creatures within this many blocks of the body's box take the relic as you pass through them. */
    public static final double TOUCH_INFLATE = 0.35;
    /** The gaseous form's cloud reaches further than its body. */
    public static final double GAS_TOUCH_INFLATE = 1.1;

    /** Lightning: sprinting zips you this far along your aim, every {@link #ZIP_EVERY} ticks. */
    public static final double ZIP_DISTANCE = 4.5;
    public static final int ZIP_EVERY = 16;
    /** Thought: the form floats this far over the ground beneath it. */
    public static final double HOVER_HEIGHT = 0.55;
    /** Thought: it stops holding you up over drops deeper than this, and you sink slowly instead. */
    public static final double HOVER_REACH = 4.0;

    /**
     * A form is a parry, never a state (Jams, 2026-10-07): a veil cast or a phase payload slips you into it
     * for this many ticks. Jams later asked for about three seconds on average: 2.5 s at Common up to 3.5 s at
     * Mythic, long enough to slip through a flurry rather than a single blow.
     */
    public static int parryTicks(Rarity rarity) {
        return switch (rarity) {
            case COMMON -> 50;
            case UNCOMMON -> 55;
            case RARE -> 60;
            case FABLED -> 65;
            case MYTHIC -> 70;
        };
    }

    /**
     * Ticks after a parry ends before another can begin, whatever relic casts it (no chaining parries into
     * immunity): 7 s, so even a Mythic form is up at most a third of the time.
     */
    public static final int PARRY_COOLDOWN = 140;
}

package com.jams.relicforge.core.withheld;

import com.jams.relicforge.core.secret.SealKind;
import com.jams.relicforge.core.secret.Word;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The Withheld Index (Jams 2026-11-05, all A, 10 B): powers the House filed away. Each suite sits in a Vault hidden in one
 * dimension, behind a seal of its own on the world's secret web; until a world opens the Vault and files it, the suite's
 * entries carry its {@link #origin} and roll nowhere (core.axis.Provenance). Before that they only show up as struck
 * lines: rare drops in the Vault's dimension with a blacked-out line that does nothing yet.
 *
 * <p>Jams 2026-11-05: the secrets must lead to each Vault. Every Vault's seal checks a way Fact first
 * ({@link com.jams.relicforge.core.secret.FactKind#WAY}): a bearing and a distance in tens of blocks from the dimension's
 * anchor, with a frame of words that names the dimension ({@link #frame}). The Vault stands exactly there. Pure.
 */
public enum Suite {
    /** V1, the overworld: a rib of the sky dome come down into a hillside. Sky ropes under the counterweight rule. */
    RIGGING("rigging", "minecraft:overworld", SealKind.VAULT_DOME, List.of(), 1),
    /** V2, one Backrooms level: a wing closed for renovation. Takes traits off mobs and hands them out again. */
    CONFISCATION("confiscation", "", SealKind.VAULT_RENOVATION, List.of(), 1),
    /** V3, the Plenum: a capped Main that joins nothing. Casts sent through laid pipe. */
    PIPEWORK("pipework", "minecraft:the_nether", SealKind.VAULT_BLIND_MAIN, List.of(Word.DOWN), 1),
    /** V4, the Interstice: an orphan Strand on a lone island. Strands that share hits. */
    CRADLE("cradle", "minecraft:the_end", SealKind.VAULT_KNOT, List.of(Word.SKY), 2),
    /** V5, the Abyss: a bathysphere below the floor. Weight as a resource. */
    BALLAST("ballast", "relicforge:abyss", SealKind.VAULT_BATHYSPHERE, List.of(Word.POOL, Word.DOWN), 1),
    /** V6, the Annex: a decommissioned plating line. Armour that becomes ammunition. */
    ABLATIVE("ablative", "relicforge:annex", SealKind.VAULT_LINE, List.of(Word.WALL), 1, 2),
    /** V7, the Research Floor: the cell the Floor Plan doesn't show. Swapped rooms. */
    REFILING("refiling", "relicforge:research_floor", SealKind.VAULT_CELL_ZERO, List.of(Word.NOT, Word.FLOOR), 1),
    /** V8, the Off-Plan floors: a drawer the size of a room. Walls that punch. */
    EXTRUDE("extrude", "", SealKind.VAULT_DRAWER, List.of(Word.NOT, Word.DOOR), 1);

    /** The origin prefix every withheld entry carries ("relicforge:withheld/rigging"). */
    public static final String ORIGIN_PREFIX = "relicforge:withheld/";

    public final String id;
    /**
     * The dimension the Vault stands in and its filed entries drop in ("" for a Vault whose dimension is rolled or built
     * elsewhere: the Renovation's Backrooms level, the Off-Plan floors).
     */
    public final String home;
    /** Its Vault's seal on the secret web. */
    public final SealKind seal;
    /** The words before a way line's bearing that say which dimension it counts in (none: the overworld). */
    public final List<Word> frame;
    /** The way line's first distance digit is at least this (tens of tens: 1 is 100 blocks), so the Vault clears the anchor. */
    public final int nearest;
    /**
     * The way line's first distance digit is at most this (4: up to 490 blocks). The Annex's Line counts from a Breach
     * region's landing, so it stays well inside the region's Ward (2: up to 290).
     */
    public final int farthest;

    Suite(String id, String home, SealKind seal, List<Word> frame, int nearest) {
        this(id, home, seal, frame, nearest, 4);
    }

    Suite(String id, String home, SealKind seal, List<Word> frame, int nearest, int farthest) {
        this.id = id;
        this.home = home;
        this.seal = seal;
        this.frame = List.copyOf(frame);
        this.nearest = nearest;
        this.farthest = farthest;
    }

    /** The origin its entries carry. */
    public String origin() {
        return ORIGIN_PREFIX + id;
    }

    /** The name a player reads once it's filed, for the guide and the binder: "Rigging". */
    public String title() {
        return id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1);
    }

    /**
     * The suites whose Vaults are built and placed in worlds. A suite joins only when its Vault, guardian and entries
     * land, so no world rolls a seal for a door that doesn't exist yet; each joins on the end of the web with a random
     * stream of its own (core.secret.SecretWeb#withVaults), so the others keep their Facts.
     */
    public static final Set<Suite> BUILT = EnumSet.of(RIGGING, CONFISCATION, PIPEWORK, CRADLE, BALLAST, ABLATIVE, REFILING, EXTRUDE);

    /** The suite whose entries carry {@code origin}, or null. */
    @Nullable
    public static Suite ofOrigin(@Nullable String origin) {
        if (origin == null || !origin.startsWith(ORIGIN_PREFIX)) return null;
        return byId(origin.substring(ORIGIN_PREFIX.length()));
    }

    /** The suite with {@code id}, or null. */
    @Nullable
    public static Suite byId(String id) {
        for (Suite s : values()) if (s.id.equals(id)) return s;
        return null;
    }

    /** The suite whose Vault a seal opens, or null. */
    @Nullable
    public static Suite ofSeal(SealKind k) {
        for (Suite s : values()) if (s.seal == k) return s;
        return null;
    }
}

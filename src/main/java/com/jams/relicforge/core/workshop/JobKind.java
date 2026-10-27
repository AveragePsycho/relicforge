package com.jams.relicforge.core.workshop;

import java.util.Locale;

/** What the Hearth was loaded with, which decides what the work becomes. */
public enum JobKind {
    /** Two to five relics, fused into one. */
    FUSION,
    /** Ten shards of one rank, formed into a relic. */
    SHARDS,
    /** Metal, gems or remains (and optionally relic shards to raise the rank): an artifact. */
    ARTIFACT,
    /** An Exo Schematic and metal: an Exosuit module (core.exo), the anvil's pattern picking which. */
    MODULE,
    /** Sundries (design v2.1): 3 shards (a batch of 3), one relic pressed (3 of its ability), or a Mainspring and either (one that keeps its uses). */
    SUNDRY;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static JobKind byId(String id) {
        for (JobKind k : values()) if (k.id().equals(id)) return k;
        return ARTIFACT;
    }

    public boolean relic() {
        return this == FUSION || this == SHARDS;
    }

    /** The lang key of one of the anvil's patterns for this kind of work: a delivery family, an artifact kind, a module. */
    public String patternKey(String id) {
        return switch (this) {
            case ARTIFACT -> "artifact.relicforge.kind." + id;
            case MODULE -> "exo.relicforge.module." + id;
            default -> "workshop.relicforge.family." + id;
        };
    }
}

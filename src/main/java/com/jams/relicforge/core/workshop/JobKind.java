package com.jams.relicforge.core.workshop;

import java.util.Locale;

/** What the Hearth was loaded with, which decides what the work becomes. */
public enum JobKind {
    /** Two to five relics, fused into one. */
    FUSION,
    /** Ten shards of one rank, formed into a relic. */
    SHARDS,
    /** Metal, gems or remains (and optionally relic shards to raise the rank): an artifact. */
    ARTIFACT;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static JobKind byId(String id) {
        for (JobKind k : values()) if (k.id().equals(id)) return k;
        return ARTIFACT;
    }

    public boolean relic() {
        return this != ARTIFACT;
    }
}

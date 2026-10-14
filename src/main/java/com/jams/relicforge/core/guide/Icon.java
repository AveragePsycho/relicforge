package com.jams.relicforge.core.guide;

/**
 * An item drawn in the guide. {@code item} is a registry id ("minecraft:iron_ingot", or a bare
 * path for the mod's own); {@code detail} picks a look the game fills in: a shard's or relic's
 * rank ("rare"), a workshop block's tier ("tempered"), an artifact's "kind:material:rank" (and optionally ":base"), a
 * workpiece's heat ("0.8"), an item's damage ("damage:0.7"), grit's or dust's source ("minecraft:iron_ingot"). {@code note} is a lang key added to
 * its hover text, or empty.
 */
public record Icon(String item, int count, String detail, String note) {
    public Icon {
        if (item.indexOf(':') < 0) item = "relicforge:" + item;
        detail = detail == null ? "" : detail;
        note = note == null ? "" : note;
    }

    public static Icon of(String item) {
        return new Icon(item, 1, "", "");
    }

    public static Icon of(String item, int count) {
        return new Icon(item, count, "", "");
    }

    public static Icon shard(String rank, int count) {
        return new Icon("relic_shard", count, rank, "");
    }

    public static Icon relic(String rank) {
        return new Icon("relic", 1, rank, "");
    }

    /** A flask of one of the ready-made brews (core.alchemy.SampleBrews, by index), sealed or not (rf114). */
    public static Icon brew(int sample, boolean sealed) {
        return new Icon("flask", 1, "sample:" + sample + (sealed ? ":sealed" : ""), "");
    }

    public static Icon block(String id, String tier) {
        return new Icon(id, 1, tier, "");
    }

    public static Icon artifact(String kind, String material, String rank) {
        return new Icon("artifact_" + kind, 1, kind + ":" + material + ":" + rank, "");
    }

    /** An artifact built on one base ("heavy_warplate"), for showing what tells bases apart. */
    public static Icon artifact(String kind, String material, String rank, String base) {
        return new Icon("artifact_" + kind, 1, kind + ":" + material + ":" + rank + ":" + base, "");
    }

    public static Icon workpiece(double heat) {
        return new Icon("workpiece", 1, String.valueOf(heat), "");
    }

    public Icon count(int n) {
        return new Icon(item, n, detail, note);
    }

    public Icon note(String key) {
        return new Icon(item, count, detail, key);
    }

    public Icon detail(String d) {
        return new Icon(item, count, d, note);
    }

    /** The path of the id ("iron_ingot"). */
    public String path() {
        return item.substring(item.indexOf(':') + 1);
    }
}

package com.jams.relicforge.core.exo;

import com.jams.relicforge.core.artifact.Quality;
import com.jams.relicforge.core.relic.Rarity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One forged module: what it is, the rank of the metal it was forged from, and how well it was made. It's the module
 * item's NBT and a rack entry in the suit's frame alike, so taking one out gives back exactly what went in.
 */
public record ModuleStack(ExoModule kind, Rarity rarity, Quality quality) {
    public ModuleStack {
        if (kind == null) throw new IllegalArgumentException("no module kind");
        rarity = rarity == null ? Rarity.COMMON : rarity;
        quality = quality == null ? Quality.PLAIN : quality;
    }

    /**
     * How strong it is: 0.8 for Common metal up to 1.4 for Mythic, times the forging's quality (0.85 to 1.15). Every
     * number a module adds is its grade-1 number times this.
     */
    public double grade() {
        return Math.round((0.8 + 0.15 * rarity.ordinal()) * quality.scale() * 1000) / 1000.0;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", kind.id());
        m.put("rarity", rarity.id());
        m.put("quality", quality.id());
        return m;
    }

    /** Null when the map names no module this version knows. */
    public static ModuleStack fromMap(Map<?, ?> m) {
        ExoModule k = ExoModule.byId(String.valueOf(m.get("kind")));
        if (k == null) return null;
        Rarity r = Rarity.COMMON;
        for (Rarity x : Rarity.values()) if (x.id().equals(String.valueOf(m.get("rarity")))) r = x;
        return new ModuleStack(k, r, Quality.byId(String.valueOf(m.get("quality"))));
    }
}

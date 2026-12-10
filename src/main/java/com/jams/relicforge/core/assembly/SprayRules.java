package com.jams.relicforge.core.assembly;

import java.util.Locale;

/**
 * Assemblies step 5: how a Bellows piece sprays (design doc, "Sprayers"). Its tank holds one fuel in millibuckets (kept in
 * {@link GunState#rounds}, the fuel's key in {@link GunState#metal}); held, the pump draws its flow from the tank each
 * tick and the nozzle throws it in a cone, narrowed to a jet while aiming. A creature in the cone is struck a few times
 * a second, by what the fuel does.
 */
public final class SprayRules {
    private SprayRules() {}

    /** Ticks between one creature's hits from a stream it stays in. */
    public static final int HIT_EVERY = 4;
    /** Millibuckets a bucket, a potion bottle and an alchemy flask pour in. */
    public static final int BUCKET = 1000, BOTTLE = 250;

    /** What a tank can hold, and what it does when sprayed. */
    public enum Fuel {
        /** The plain flamethrower: it burns. */
        LAVA,
        /** Puts out fire and shoves; hurts what water hurts. */
        WATER,
        /** Slag that sets on what it hits: a slow, then its armour shredded. */
        MOLTEN,
        /** An alchemy brew, sprayed as a mist of its effect (friend or foe). */
        BREW,
        /** A vanilla potion, the same way. */
        POTION;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The fuel a tank's key names ("molten:minecraft:iron_ingot" is molten), or null for an empty tank. */
        public static Fuel of(String key) {
            if (key == null || key.isEmpty()) return null;
            String head = key.contains(":") ? key.substring(0, key.indexOf(':')) : key;
            for (Fuel f : values()) if (f.id().equals(head)) return f;
            return null;
        }

        /** Whether a spray of it heals or helps (a brew or potion): it may land on allies too. */
        public boolean mist() {
            return this == BREW || this == POTION;
        }
    }

    /** Millibuckets the pump draws on tick {@code t} at {@code flow} a second (whole millibuckets, evenly spread). */
    public static int draw(double flow, long t) {
        double f = Math.max(0, flow) / 20.0;
        return (int) (Math.floor(f * (t + 1)) - Math.floor(f * t));
    }

    /** The cone's full width in degrees: the nozzle's, or its jet while aiming. */
    public static double cone(Profile p, boolean aiming) {
        return aiming ? p.get("aim_cone", p.get("cone") * 0.4) : p.get("cone", 30);
    }

    /** The stream's reach: the jet throws further. */
    public static double reach(Profile p, boolean aiming) {
        return p.get("range", 6) * (aiming ? 1.3 : 1.0);
    }

    /**
     * Whether a point {@code (dx, dy, dz)} from the nozzle is in a cone of {@code degrees} along the unit look
     * {@code (lx, ly, lz)}, within {@code reach}.
     */
    public static boolean inCone(double lx, double ly, double lz, double dx, double dy, double dz, double degrees, double reach) {
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d > reach) return false;
        if (d < 0.75) return true; // up against the nozzle
        double cos = (lx * dx + ly * dy + lz * dz) / d;
        return cos >= Math.cos(Math.toRadians(degrees / 2));
    }

    /** Whether a fuel can go into a tank holding {@code key} with {@code amount} in it: one fuel at a time. */
    public static boolean fits(String key, int amount, String fuel) {
        return amount <= 0 || key == null || key.isEmpty() || key.equals(fuel);
    }

    /** What a hit of fuel {@code f} does to a creature for {@code damage}: lava and slag burn, water barely hurts. */
    public static double damage(Fuel f, double damage, boolean hurtByWater) {
        if (f == null) return 0;
        return switch (f) {
            case LAVA -> damage;
            case MOLTEN -> damage * 1.5;
            case WATER -> hurtByWater ? damage * 2 : 0;
            case BREW, POTION -> 0;
        };
    }
}

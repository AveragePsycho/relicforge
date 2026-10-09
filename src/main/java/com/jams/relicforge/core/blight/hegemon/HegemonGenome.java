package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.Aspect;

import java.util.ArrayList;
import java.util.List;

/**
 * A Hegemon's body, expanded (part 3, section 3): the seed alone isn't kept, the parts are, so a later change to the
 * grammar never rebuilds a Hegemon that already exists. {@link #VERSION} goes up when the part layout changes.
 *
 * @param symmetry how many copies its arms come in (radial), or round its spine (a Coil)
 * @param fallback whether every roll failed the checks and it was built from its class's plain template
 */
public record HegemonGenome(int version, long seed, int strain, Aspect aspect, Locomotion locomotion, int symmetry, String name,
                            List<HegemonPart> parts, boolean fallback) {
    public static final int VERSION = 1;

    /** How it moves, rolled first (Jams's answer 20B), the grammar filling the shape to suit. */
    public enum Locomotion {
        /** On three or more IK legs, its body hovering over them. */
        STRIDER,
        /** Hovering, no legs: cores, plates and hanging tendrils. */
        DRIFTER,
        /** A chain of spine segments wound up in a helix from its head on the floor. */
        COIL,
        /** A wheel of plates round a hub on a horizontal axle. */
        ROLLER,
        /** A core with shells of buds and plates orbiting it. */
        ORRERY,
        /** Rooted: a loom tower on a wide base, filaments reaching across the floor. */
        ANCHOR
    }

    public HegemonGenome {
        parts = List.copyOf(parts);
    }

    public HegemonPart root() {
        return parts.get(0);
    }

    public int cores() {
        return (int) parts.stream().filter(p -> p.kind() == HegemonPart.Kind.CORE && !p.has(HegemonPart.BUDDED)).count();
    }

    public int hitboxes() {
        return parts.stream().mapToInt(HegemonPart::hitboxes).sum();
    }

    /** The parts as floats, 12 to a part (kind, parent, at, dir, size, copy, depth, flags), for saving and syncing. */
    public float[] packParts() {
        float[] out = new float[parts.size() * 12];
        int i = 0;
        for (HegemonPart p : parts) {
            out[i++] = p.kind().ordinal();
            out[i++] = p.parent();
            out[i++] = (float) p.at().x();
            out[i++] = (float) p.at().y();
            out[i++] = (float) p.at().z();
            out[i++] = (float) p.dir().x();
            out[i++] = (float) p.dir().y();
            out[i++] = (float) p.dir().z();
            out[i++] = (float) p.size();
            out[i++] = p.copy();
            out[i++] = p.depth();
            out[i++] = p.flags();
        }
        return out;
    }

    public static List<HegemonPart> unpackParts(float[] f) {
        List<HegemonPart> out = new ArrayList<>();
        HegemonPart.Kind[] kinds = HegemonPart.Kind.values();
        for (int i = 0; i + 11 < f.length; i += 12) {
            out.add(new HegemonPart(kinds[(int) f[i]], (int) f[i + 1], new V3(f[i + 2], f[i + 3], f[i + 4]), new V3(f[i + 5], f[i + 6], f[i + 7]),
                    f[i + 8], (int) f[i + 9], (int) f[i + 10], (int) f[i + 11]));
        }
        return out;
    }
}

package com.jams.relicforge.core.blight.hegemon;

import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonPart.Kind;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import java.util.ArrayList;
import java.util.List;

/**
 * Grows a Hegemon (part 3, section 3): no host, nothing borrowed, only the Blight's own grammar. The way it moves is
 * rolled first (Jams's answer 20B) and picks the axiom; the grammar then fills the shape, one arm grown and copied
 * round its symmetry so the body stays radial (never bilateral). Every body is checked ({@link #problems}): part and
 * hitbox budgets, a core someone can reach, no face, legs that reach, a closed rim, a shape that reads as one thing.
 * A failed body is regrown from the next sub-seed, up to 8 times, then built plain from its class's template.
 */
public final class HegemonGen {
    private HegemonGen() {}

    public static final int TRIES = 8;

    public static HegemonGenome generate(long seed, int strain) {
        return generate(seed, strain, Aspect.values()[0]);
    }

    public static HegemonGenome generate(long seed, int strain, Aspect aspect) {
        return generate(seed, strain, aspect, null);
    }

    /** As {@link #generate(long, int, Aspect)}, but of class {@code only} (null: rolled), for the debug command. */
    public static HegemonGenome generate(long seed, int strain, Aspect aspect, Locomotion only) {
        return generate(seed, strain, aspect, only, Limits.NONE);
    }

    /**
     * What a Rewrite allows a regrown body (section 6): at most {@code parts} parts and {@code cores} cores (what
     * survived, plus a little), grown {@code deeper} levels past its strain's depth.
     */
    public record Limits(int parts, int cores, int deeper) {
        public static final Limits NONE = new Limits(Hegemon.MAX_PARTS, Integer.MAX_VALUE, 0);

        /** The fewest parts any body can be built in. */
        public static final int FLOOR = 18;

        boolean allows(HegemonGenome g) {
            return g.parts().size() <= Math.max(FLOOR, parts) && g.cores() <= Math.max(1, cores);
        }
    }

    /**
     * A Rewrite's regrowth (section 6): of a few bodies grown from {@code seed} within {@code limits}, the fullest
     * (the most parts it's allowed), so a Hegemon that lost little comes back about as big, and one taken apart well
     * comes back smaller, never bigger.
     */
    public static HegemonGenome regrow(long seed, int strain, Aspect aspect, Locomotion loco, Limits limits) {
        HegemonGenome best = null;
        for (int i = 0; i < 6; i++) {
            HegemonGenome g = generate(Seeds.combine(seed, 0x2E6L + i), strain, aspect, loco, limits);
            boolean fits = limits.allows(g), bestFits = best != null && limits.allows(best);
            if (best == null || (fits && !bestFits) || (fits == bestFits && (fits ? g.parts().size() > best.parts().size()
                    : g.parts().size() < best.parts().size()))) best = g;
        }
        return best;
    }

    /** As {@link #generate(long, int, Aspect, Locomotion)}, within {@code limits}. */
    public static HegemonGenome generate(long seed, int strain, Aspect aspect, Locomotion only, Limits limits) {
        int s = Hegemon.s(strain);
        SeededRandom plan = new SeededRandom(Seeds.combine(seed, Seeds.ofString("relicforge:hegemon:plan")));
        Locomotion loco = plan.pickWeighted(List.of(Locomotion.values()), l -> switch (l) {
            case STRIDER -> 25;
            case DRIFTER, ANCHOR -> 18;
            case COIL, ORRERY -> 15;
            case ROLLER -> 9;
        });
        if (only != null) loco = only;
        int k = switch (loco) {
            case STRIDER -> 3 + plan.nextInt(4);   // 3-6 legs
            case DRIFTER, ORRERY -> 3 + plan.nextInt(4) + (plan.chance(0.15) ? 2 : 0);
            case ANCHOR -> 3 + plan.nextInt(4);
            case ROLLER -> 3 + plan.nextInt(3);    // 6-10 rim plates
            case COIL -> 3;
        };
        for (int attempt = 0; attempt < TRIES; attempt++) {
            // Half the tries failed (or, regrowing within limits, the first): a copy fewer each try.
            if (attempt >= (limits == Limits.NONE ? TRIES / 2 : 1) && k > 3 && loco != Locomotion.COIL) k--;
            Build b = new Build(s, loco, k, new SeededRandom(Seeds.combine(seed, 0x5EEDL + attempt)), false, limits);
            b.body();
            HegemonGenome g = new HegemonGenome(HegemonGenome.VERSION, seed, s, aspect, loco, k, name(b, seed), b.parts, false);
            if (problems(g).isEmpty() && limits.allows(g)) return g;
        }
        // The plain template, with fewer copies until it fits (its limits too, if any copy count can).
        HegemonGenome g = null, sound = null;
        for (int c = k; c >= 3; c--) {
            Build b = new Build(s, loco, c, new SeededRandom(Seeds.combine(seed, 0x7E3DL)), true, limits);
            b.body();
            g = new HegemonGenome(HegemonGenome.VERSION, seed, s, aspect, loco, c, name(b, seed), b.parts, true);
            if (!problems(g).isEmpty()) continue;
            if (limits.allows(g)) return g;
            if (sound == null) sound = g;
        }
        return sound != null ? sound : g;
    }

    // --- the checks ---------------------------------------------------------------------------------------------

    /** What's wrong with a body (empty: nothing). */
    public static List<String> problems(HegemonGenome g) {
        List<String> out = new ArrayList<>();
        int s = g.strain();
        if (g.parts().size() > Hegemon.MAX_PARTS) out.add("parts " + g.parts().size());
        if (g.hitboxes() > Hegemon.hitboxes(s)) out.add("hitboxes " + g.hitboxes() + " > " + Hegemon.hitboxes(s));
        int cores = g.cores();
        if (cores < 1 || cores > Hegemon.cores(s)) out.add("cores " + cores);
        double[] b = bounds(g);
        double width = Math.max(b[3] - b[0], b[5] - b[2]), height = b[4] - Math.max(0, b[1]);
        if (width > Hegemon.span(s) + 4) out.add("too wide " + width);
        if (b[1] < -0.75) out.add("under the floor " + b[1]);
        double ratio = height / Math.max(1, width);
        if (ratio < 1 / 3.0 || ratio > 3) out.add("doesn't read as one thing " + ratio);
        if (lowestCore(HegemonPose.at(g, HegemonPose.Act.EXPOSE, 1, 0)) > Hegemon.REACH) out.add("no core comes in reach");
        if (faceLike(g)) out.add("reads as a face");
        for (int i = 0; i < g.parts().size(); i++) {
            HegemonPart p = g.parts().get(i);
            if (!p.has(HegemonPart.FOOT)) continue;
            HegemonPart thigh = g.parts().get(p.parent());
            double reach = thigh.size() + p.size(), need = p.end().sub(thigh.at()).length();
            if (reach < need * 1.2) out.add("leg " + i + " can't reach");
        }
        if (g.locomotion() == Locomotion.ROLLER && !rimClosed(g)) out.add("the rim is open");
        return out;
    }

    /** min x, y, z, max x, y, z of its parts at rest, radii included. */
    public static double[] bounds(HegemonGenome g) {
        double[] b = {1e9, 1e9, 1e9, -1e9, -1e9, -1e9};
        for (HegemonPart p : g.parts()) {
            double r = p.radius();
            for (V3 v : new V3[]{p.at(), p.end()}) {
                b[0] = Math.min(b[0], v.x() - r);
                // A long part's ends are where it touches (a foot on the floor), its thickness aside.
                boolean along = p.kind() == Kind.SPAR || p.kind() == Kind.FILAMENT || p.kind() == Kind.LOOM;
                b[1] = Math.min(b[1], v.y() - (along ? 0 : p.kind() == Kind.PLATE ? 0.3 : r));
                b[2] = Math.min(b[2], v.z() - r);
                b[3] = Math.max(b[3], v.x() + r);
                b[4] = Math.max(b[4], v.y() + r);
                b[5] = Math.max(b[5], v.z() + r);
            }
        }
        return b;
    }

    /** The underside of its lowest core, posed. */
    public static double lowestCore(List<HegemonPose.Posed> posed) {
        double low = 1e9;
        for (HegemonPose.Posed p : posed) {
            if (p.part().kind() == Kind.CORE && !p.part().has(HegemonPart.BUDDED)) low = Math.min(low, p.at().y() - p.part().size());
        }
        return low;
    }

    /** Pareidolia: exactly two cores side by side at one height, a hand's span apart, read as eyes. */
    public static boolean faceLike(HegemonGenome g) {
        List<HegemonPart> cores = g.parts().stream().filter(p -> p.kind() == Kind.CORE && !p.has(HegemonPart.BUDDED)).toList();
        for (HegemonPart a : cores) {
            int level = 0;
            HegemonPart pair = null;
            for (HegemonPart c : cores) {
                if (Math.abs(c.at().y() - a.at().y()) < 1.0) {
                    level++;
                    if (c != a) pair = c;
                }
            }
            if (level == 2) {
                double d = Math.hypot(pair.at().x() - a.at().x(), pair.at().z() - a.at().z());
                if (d >= 1.5 && d <= 6) return true;
            }
        }
        return false;
    }

    static boolean rimClosed(HegemonGenome g) {
        HegemonPart hub = g.root();
        double around = 0, radius = 0;
        int n = 0;
        for (HegemonPart p : g.parts()) {
            if (!p.has(HegemonPart.RIM)) continue;
            around += 2 * p.size();
            radius = Math.max(radius, p.at().sub(hub.at()).length());
            n++;
        }
        return n >= 6 && around >= 0.95 * 2 * Math.PI * radius;
    }

    // --- naming -------------------------------------------------------------------------------------------------

    private static final String[] NUMBERS = {"Zero", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten",
            "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen", "Eighteen", "Nineteen", "Twenty"};
    private static final String[] FOLD = {"", "Onefold", "Twofold", "Threefold", "Fourfold", "Fivefold", "Sixfold", "Sevenfold",
            "Eightfold", "Ninefold", "Tenfold"};

    /** A name from its grammar, never from a creature: "The Sixfold Strider", "Nine-Spar Orrery", "The Caged Lantern". */
    static String name(Build b, long seed) {
        String noun = switch (b.loco) {
            case STRIDER -> "Strider";
            case DRIFTER -> "Lantern";
            case COIL -> "Helix";
            case ROLLER -> "Wheel";
            case ORRERY -> "Orrery";
            case ANCHOR -> "Spire";
        };
        int spars = 0, plates = 0, strands = 0;
        boolean cage = false, crown = false;
        for (HegemonPart p : b.parts) {
            if (p.has(HegemonPart.BUDDED)) continue;
            switch (p.kind()) {
                case SPAR -> spars++;
                case PLATE -> plates++;
                case FILAMENT -> strands++;
                case CAGE -> cage = true;
                case CROWN -> crown = true;
                default -> {}
            }
        }
        SeededRandom rng = new SeededRandom(Seeds.combine(seed, Seeds.ofString("relicforge:hegemon:name")));
        List<String> options = new ArrayList<>();
        if (b.k < FOLD.length && b.loco != Locomotion.COIL) options.add("The " + FOLD[b.k] + " " + noun);
        if (spars >= 3 && spars < NUMBERS.length) options.add(NUMBERS[spars] + "-Spar " + noun);
        if (cage) options.add("The Caged " + noun);
        if (crown) options.add("The Crowned " + noun);
        if (spars >= 4 && spars < NUMBERS.length) options.add("Hegemon of " + NUMBERS[spars] + " Lances");
        if (plates >= 4 && plates < NUMBERS.length) options.add("Hegemon of " + NUMBERS[plates] + " Veils");
        if (strands >= 4 && strands < NUMBERS.length) options.add("Hegemon of " + NUMBERS[strands] + " Strands");
        if (options.isEmpty()) options.add("The " + noun);
        return rng.pick(options);
    }

    // --- the grammar --------------------------------------------------------------------------------------------

    static final class Build {
        final int strain, k, depth, coresMax, hitboxMax, partsMax;
        final double span;
        final Locomotion loco;
        final SeededRandom rng;
        final boolean plain;
        final List<HegemonPart> parts = new ArrayList<>();

        Build(int strain, Locomotion loco, int k, SeededRandom rng, boolean plain, Limits limits) {
            this.strain = strain;
            this.loco = loco;
            this.k = k;
            this.rng = rng;
            this.plain = plain;
            this.span = Hegemon.span(strain);
            this.depth = plain ? 1 : Math.min(6, Hegemon.depth(strain) + limits.deeper());
            this.coresMax = Math.max(1, Math.min(Hegemon.cores(strain), limits.cores()));
            this.partsMax = Math.max(Limits.FLOOR, Math.min(Hegemon.MAX_PARTS, limits.parts()));
            this.hitboxMax = Hegemon.hitboxes(strain);
        }

        static float q(double v) {
            return (float) v;
        }

        int add(Kind kind, int parent, V3 at, V3 dir, double size, int copy, int depth, int flags) {
            V3 d = dir.unit();
            parts.add(new HegemonPart(kind, parent, new V3(q(at.x()), q(at.y()), q(at.z())), new V3(q(d.x()), q(d.y()), q(d.z())),
                    q(size), copy, depth, flags));
            return parts.size() - 1;
        }

        int cores() {
            return (int) parts.stream().filter(p -> p.kind() == Kind.CORE && !p.has(HegemonPart.BUDDED)).count();
        }

        int hitboxes(int from) {
            int n = 0;
            for (int i = from; i < parts.size(); i++) n += parts.get(i).hitboxes();
            return n;
        }

        double coreRadius() {
            return 1.4 + span / 22;
        }

        void body() {
            switch (loco) {
                case STRIDER -> strider();
                case DRIFTER -> drifter();
                case COIL -> coil();
                case ROLLER -> roller();
                case ORRERY -> orrery();
                case ANCHOR -> anchor();
            }
        }

        /**
         * Grows one arm (copy 0) with {@code grow}, then copies it round the axis {@code k} times. Too big for the
         * budgets (with the body so far and {@code reserve} hitboxes still to come), it's regrown shallower.
         */
        void arms(V3 pivot, V3 axis, int reserve, java.util.function.IntConsumer grow) {
            int start = parts.size();
            int base = hitboxes(0);
            int coresBefore = cores();
            for (int d = depth; d >= 0; d--) {
                while (parts.size() > start) parts.remove(parts.size() - 1);
                grow.accept(d);
                int arm = hitboxes(start), armParts = parts.size() - start, armCores = cores() - coresBefore;
                if (base + arm * k + reserve <= hitboxMax && start + armParts * k <= partsMax - 6
                        && coresBefore + armCores * k <= coresMax) break;
            }
            int end = parts.size();
            for (int c = 1; c < k; c++) {
                double angle = 2 * Math.PI * c / k;
                int[] map = new int[end - start];
                for (int i = start; i < end; i++) {
                    HegemonPart p = parts.get(i);
                    int parent = p.parent() >= start && p.parent() < end ? map[p.parent() - start] : p.parent();
                    map[i - start] = add(p.kind(), parent, p.at().sub(pivot).rotate(axis, angle).add(pivot), p.dir().rotate(axis, angle),
                            p.size(), c, p.depth(), p.flags());
                }
            }
        }

        /** A grammar limb: a spar from {@code start} along {@code dir}, a node, and what grows from the node. */
        void limb(int parent, V3 start, V3 dir, double len, int d, int flags) {
            len = Math.max(1.5, len);
            int spar = add(Kind.SPAR, parent, start, dir, len, 0, depth - d, flags);
            V3 end = start.add(dir.unit().mul(len));
            int node = add(Kind.NODE, spar, end, dir, 0.6, 0, depth - d, flags);
            if (d <= 0 || plain || rng.chance(0.12)) {
                terminal(node, end, dir, d, flags);
                return;
            }
            double r = rng.nextDouble();
            V3 side = dir.unit().perpendicular();
            if (r < 0.24) {
                double bend = (rng.nextDouble() - 0.5) * 0.9;
                limb(node, end, dir.rotate(side, bend), len * 0.78, d - 1, flags);
            } else if (r < 0.44) {
                // A fork: the same limb twice, splayed (self-similar).
                limb(node, end, dir.rotate(side, 0.6), len * 0.64, d - 1, flags);
                limb(node, end, dir.rotate(side, -0.6), len * 0.64, d - 1, flags);
            } else if (r < 0.6) {
                plateFan(node, end, dir, 3 + rng.nextInt(3), d, flags);
            } else if (r < 0.72) {
                for (int i = 0; i < 2; i++) {
                    V3 fd = dir.rotate(side, i == 0 ? 0.5 : -0.5).add(new V3(0, -0.5, 0)).unit();
                    add(Kind.FILAMENT, node, end, fd, span * (0.1 + rng.nextDouble() * 0.08), 0, depth - d + 1, flags);
                }
            } else if (r < 0.82) {
                add(Kind.CROWN, node, end, dir, 1 + span / 30, 0, depth - d + 1, flags);
            } else if (r < 0.9 && cores() + k <= coresMax) { // (no room for another core in every copy: a bud instead)
                int core = add(Kind.CORE, node, end.add(dir.unit().mul(0.9)), dir, 0.8 + span / 60, 0, depth - d + 1, flags);
                if (rng.chance(0.4)) add(Kind.CAGE, core, end.add(dir.unit().mul(0.9)), dir, (0.8 + span / 60) * 1.8, 0, depth - d + 1, flags);
            } else {
                bud(node, end, dir, d, flags);
            }
        }

        void terminal(int node, V3 at, V3 dir, int d, int flags) {
            double r = plain ? 0.2 : rng.nextDouble();
            if (r < 0.4) add(Kind.PLATE, node, at.add(dir.unit().mul(0.8)), dir, 1.2 + span / 30 + rng.nextDouble(), 0, depth - d + 1, flags);
            else if (r < 0.7) add(Kind.FILAMENT, node, at, dir.add(new V3(0, -0.35, 0)), span * 0.12, 0, depth - d + 1, flags);
        }

        void plateFan(int node, V3 at, V3 dir, int n, int d, int flags) {
            V3 u = dir.unit(), side = u.perpendicular();
            double r = 1.1 + span / 36 + rng.nextDouble() * 0.6;
            for (int i = 0; i < n; i++) {
                V3 off = side.rotate(u, 2 * Math.PI * i / n);
                add(Kind.PLATE, node, at.add(off.mul(r * 1.05)).add(u.mul(0.5)), u.add(off.mul(0.8)), r, 0, depth - d + 1, flags);
            }
        }

        /** A bud: a small copy (0.35) of a limb already grown, orbiting the node it hangs from. */
        void bud(int node, V3 at, V3 dir, int d, int flags) {
            List<Integer> spars = new ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                HegemonPart p = parts.get(i);
                if (p.kind() == Kind.SPAR && !p.has(HegemonPart.CHAIN)) spars.add(i);
            }
            V3 orbit = dir.unit().perpendicular().mul(2 + span / 20);
            int bud = add(Kind.BUD, node, at.add(orbit), dir, 0.7 + span / 70, 0, depth - d + 1, flags);
            if (spars.isEmpty()) return;
            int from = spars.get(rng.nextInt(spars.size()));
            V3 origin = parts.get(from).at(), centre = at.add(orbit);
            // The subtree under that spar, in order (a parent is always before its children).
            List<Integer> tree = new ArrayList<>(List.of(from));
            boolean[] in = new boolean[parts.size()];
            in[from] = true;
            int limit = parts.size();
            for (int i = from + 1; i < limit; i++) {
                int pp = parts.get(i).parent();
                if (pp >= 0 && in[pp]) {
                    in[i] = true;
                    tree.add(i);
                }
            }
            if (tree.size() > 14) tree = tree.subList(0, 14);
            int[] map = new int[limit];
            for (int i : tree) {
                HegemonPart p = parts.get(i);
                int parent = i == from ? bud : map[p.parent()];
                map[i] = add(p.kind(), parent, p.at().sub(origin).mul(0.35).add(centre), p.dir(), p.size() * 0.35, 0, p.depth() + 1,
                        (p.flags() | flags | HegemonPart.BUDDED) & ~(HegemonPart.LEG | HegemonPart.FOOT));
            }
        }

        // --- the axioms, one to a way of moving --------------------------------------------------------------

        /** A core on k IK legs, a limb rising between each pair. */
        void strider() {
            double h = span * 0.42, rc = coreRadius();
            int root = add(Kind.CORE, -1, new V3(0, h, 0), V3.UP, rc, 0, 0, 0);
            if (!plain && rng.chance(0.3)) add(Kind.CAGE, root, new V3(0, h, 0), V3.UP, rc * 1.8, 0, 1, 0);
            int top = root;
            if (coresMax >= 2 && rng.chance(0.6)) {
                int s = add(Kind.SPAR, root, new V3(0, h + rc, 0), V3.UP, span * 0.12, 0, 1, 0);
                top = add(Kind.CORE, s, new V3(0, h + rc + span * 0.12 + 0.9, 0), V3.UP, 0.9 + span / 60, 0, 1, 0);
            }
            if (rng.chance(0.6)) add(Kind.CROWN, top, parts.get(top).at().add(new V3(0, parts.get(top).size(), 0)), V3.UP, 1 + span / 25, 0, 1, 0);
            arms(V3.ZERO, V3.UP, 0, d -> {
                V3 hipDir = new V3(1, 0.1, 0).unit();
                V3 hipStart = new V3(0, h, 0).add(hipDir.mul(rc));
                int hip = add(Kind.SPAR, root, hipStart, hipDir, span * 0.12, 0, 1, 0);
                V3 hipEnd = hipStart.add(hipDir.mul(span * 0.12));
                int node = add(Kind.NODE, hip, hipEnd, hipDir, 0.6, 0, 1, 0);
                // Two bones of one length, 20% more than the hip-to-foot reach, the knee bent up and out between.
                V3 foot = new V3(span * 0.47, 0, 0), to = foot.sub(hipEnd), mid = hipEnd.add(to.mul(0.5));
                double bone = to.length() * 0.61, rise = Math.sqrt(bone * bone - to.length() * to.length() / 4);
                V3 knee = mid.add(new V3(-to.y(), to.x(), 0).unit().mul(rise));
                int thigh = add(Kind.FILAMENT, node, hipEnd, knee.sub(hipEnd), knee.sub(hipEnd).length(), 0, 1, HegemonPart.LEG);
                add(Kind.FILAMENT, thigh, knee, foot.sub(knee), foot.sub(knee).length(), 0, 1, HegemonPart.FOOT);
                if (d > 0) {
                    V3 up = new V3(1, 0.9, 0).unit().rotate(V3.UP, Math.PI / k);
                    limb(root, new V3(0, h, 0).add(up.mul(rc)), up, span * 0.16, d - 1, 0);
                }
            });
        }

        /** A hovering core, limbs reaching out round it, tendrils hanging under. */
        void drifter() {
            double h = 7 + span * 0.3, rc = coreRadius();
            int root = add(Kind.CORE, -1, new V3(0, h, 0), V3.UP, rc, 0, 0, 0);
            if (!plain && rng.chance(0.4)) add(Kind.CAGE, root, new V3(0, h, 0), V3.UP, rc * 1.8, 0, 1, 0);
            if (rng.chance(0.5)) add(Kind.CROWN, root, new V3(0, h + rc, 0), V3.UP, 1 + span / 25, 0, 1, 0);
            if (coresMax >= 2 && rng.chance(0.6)) {
                int s = add(Kind.SPAR, root, new V3(0, h - rc, 0), V3.UP.mul(-1), span * 0.1, 0, 1, 0);
                add(Kind.CORE, s, new V3(0, h - rc - span * 0.1 - 0.9, 0), V3.UP.mul(-1), 0.9 + span / 60, 0, 1, 0);
            }
            double rise = -0.25 + rng.nextDouble() * 0.6;
            boolean tendril = rng.chance(0.7);
            arms(V3.ZERO, V3.UP, 0, d -> {
                V3 dir = new V3(1, rise, 0).unit();
                limb(root, new V3(0, h, 0).add(dir.mul(rc)), dir, span * 0.2, d, 0);
                if (tendril) {
                    V3 td = new V3(0.35, -1, 0).unit().rotate(V3.UP, Math.PI / k);
                    add(Kind.FILAMENT, root, new V3(0, h, 0).add(td.mul(rc)), td, h * 0.5, 0, 1, 0);
                }
            });
        }

        /** A head on the floor, a spine wound up from it in a helix, fins and spines along it. */
        void coil() {
            // Its spine: longer with strain, shorter when a Rewrite regrows it from less (never under six).
            int n = Math.max(6, Math.min(Math.min(10, 6 + strain / 60), (partsMax - 4) / 3));
            boolean lean = partsMax < 30;
            double rh = span * 0.2, rise = span * 0.55 / n, step = 2 * Math.PI / n;
            V3[] p = new V3[n + 1];
            double base = coreRadius() + 0.4;
            for (int i = 0; i <= n; i++) p[i] = new V3(rh * Math.cos(step * i), base + i * rise, rh * Math.sin(step * i));
            int head = add(Kind.CORE, -1, p[0], p[1].sub(p[0]), coreRadius(), 0, 0, 0);
            int prev = head;
            int cores = 1;
            for (int i = 1; i <= n; i++) {
                V3 dir = p[i].sub(p[i - 1]);
                int s = add(Kind.SPAR, prev, p[i - 1], dir, dir.length(), 0, 1, HegemonPart.CHAIN);
                int node = add(Kind.NODE, s, p[i], dir, 0.7, 0, 1, HegemonPart.CHAIN);
                V3 u = dir.unit(), side = u.perpendicular();
                if (i % 5 == 2 && !plain) {
                    for (int j = 0; j < 3; j++) {
                        V3 off = side.rotate(u, 2 * Math.PI * j / 3);
                        add(Kind.PLATE, node, p[i].add(off.mul(1.6)), off, 1 + span / 40, j, 2, 0);
                    }
                } else if (i % 2 == 1 && (!lean || i % 4 == 1)) {
                    add(Kind.CROWN, node, p[i], u, 1 + span / 40, 0, 2, 0);
                }
                if (i % 4 == 0 && cores < coresMax && hitboxes(0) + 4 < hitboxMax) {
                    add(Kind.CORE, node, p[i].add(side.mul(1.2)), u, 0.8 + span / 60, 0, 2, 0);
                    cores++;
                }
                prev = node;
            }
            V3 tail = p[n].sub(p[n - 1]).unit().add(new V3(0, 0.6, 0)).unit();
            add(Kind.FILAMENT, prev, p[n], tail, span * 0.18, 0, 2, 0);
        }

        /** A hub on a horizontal axle, a closed rim of plates hovering round it, crowns at the axle's ends. */
        void roller() {
            double r = span * 0.3, rc = coreRadius();
            V3 hub = new V3(0, r + 1.2, 0);
            int root = add(Kind.CORE, -1, hub, V3.Z, rc, 0, 0, 0);
            for (int side = -1; side <= 1; side += 2) {
                V3 dir = V3.Z.mul(side);
                int s = add(Kind.SPAR, root, hub.add(dir.mul(rc)), dir, span * 0.1, 0, 1, 0);
                V3 end = hub.add(dir.mul(rc + span * 0.1));
                int node = add(Kind.NODE, s, end, dir, 0.6, 0, 1, 0);
                add(Kind.CROWN, node, end, dir, 1 + span / 30, 0, 2, 0);
            }
            int n = 2 * k;
            double pr = Math.max(1.5, 1.08 * Math.PI * r / n);
            arms(hub, V3.Z, 0, d -> {
                V3 out = V3.X;
                add(Kind.PLATE, root, hub.add(out.mul(r)), out, pr, 0, 1, HegemonPart.RIM);
                if (d >= 2 && !plain && rng.chance(0.5)) add(Kind.CROWN, root, hub.add(out.mul(r * 0.55)), out, 0.8 + span / 50, 0, 2, 0);
            });
            // arms() copies k times; the rim wants 2k: a second ring of copies half a step round.
            {
                List<HegemonPart> rim = new ArrayList<>();
                for (HegemonPart p : parts) if (p.has(HegemonPart.RIM)) rim.add(p);
                for (HegemonPart p : rim) {
                    add(p.kind(), root, p.at().sub(hub).rotate(V3.Z, Math.PI / k).add(hub), p.dir().rotate(V3.Z, Math.PI / k), p.size(),
                            p.copy() + k, p.depth(), p.flags());
                }
            }
        }

        /** A caged core, shells of plates, buds and small cores orbiting it at their own speeds. */
        void orrery() {
            double h = 6 + span * 0.32, rc = coreRadius() * 1.1;
            int root = add(Kind.CORE, -1, new V3(0, h, 0), V3.UP, rc, 0, 0, 0);
            if (rng.chance(0.7)) add(Kind.CAGE, root, new V3(0, h, 0), V3.UP, rc * 1.8, 0, 1, 0);
            if (rng.chance(0.5)) add(Kind.CROWN, root, new V3(0, h + rc, 0), V3.UP, 1 + span / 25, 0, 1, 0);
            int shells = plain ? 1 : 2 + (strain >= 200 ? 1 : 0);
            for (int j = 0; j < shells; j++) {
                final int shell = j;
                // Each shell orbits on its own tilted plane (the rings of an orrery), so it reads tall as well as wide.
                V3 axis = V3.UP.rotate(V3.X, (j - 1) * 0.5 + 0.25).rotate(V3.UP, j * 1.1);
                V3 centre = new V3(0, h, 0), out = axis.perpendicular();
                double r = span * (0.2 + 0.13 * j);
                arms(centre, axis, 0, d -> {
                    V3 at = centre.add(out.mul(r));
                    if (shell == 0) {
                        add(Kind.PLATE, root, at, axis, 1.4 + span / 30, 0, 1, HegemonPart.ORBIT);
                    } else if (shell == 2 && cores() + k <= coresMax) {
                        add(Kind.CORE, root, at, axis, 0.8 + span / 60, 0, 1, HegemonPart.ORBIT);
                    } else {
                        int bud = add(Kind.BUD, root, at, axis, 0.8 + span / 60, 0, 1, HegemonPart.ORBIT);
                        if (d > 0) add(Kind.CROWN, bud, at, axis, 0.9 + span / 50, 0, 2, HegemonPart.BUDDED);
                    }
                });
            }
        }

        /** Rooted: a core at the foot of a loom tower, base plates flat round it, filaments reaching across the floor. */
        void anchor() {
            double rc = coreRadius(), len = span * 0.55;
            int root = add(Kind.CORE, -1, new V3(0, rc + 0.6, 0), V3.UP, rc, 0, 0, 0);
            int loom = add(Kind.LOOM, root, new V3(0, rc * 2 + 0.6, 0), V3.UP, len, 0, 1, 0);
            V3 top = new V3(0, rc * 2 + 0.6 + len, 0);
            int crownOn = loom;
            if (coresMax >= 2) crownOn = add(Kind.CORE, loom, top.add(new V3(0, 1, 0)), V3.UP, 0.9 + span / 60, 0, 1, 0);
            add(Kind.CROWN, crownOn, top.add(new V3(0, 2, 0)), V3.UP, 1 + span / 25, 0, 1, 0);
            arms(V3.ZERO, V3.UP, 0, d -> {
                add(Kind.PLATE, root, new V3(span * 0.15, 0.4, 0), V3.UP, 1.8 + span / 30, 0, 1, 0);
                V3 reach = new V3(1, -0.03, 0).unit().rotate(V3.UP, Math.PI / k);
                add(Kind.FILAMENT, root, new V3(0, 1.2, 0).add(reach.mul(rc)), reach, span * 0.36, 0, 1, 0);
                if (d > 0) {
                    V3 out = new V3(1, 0.45, 0).unit();
                    limb(loom, new V3(0, rc * 2 + 0.6 + len * 0.6, 0).add(out.mul(0.8)), out, span * 0.13, d - 1, 0);
                }
            });
        }
    }
}

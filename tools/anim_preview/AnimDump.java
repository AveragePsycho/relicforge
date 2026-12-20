import com.jams.relicforge.core.bake.*;
import com.jams.relicforge.core.crowd.ClipPick;
import com.jams.relicforge.core.data.PoolLoader;
import com.jams.relicforge.core.facsimile.*;
import com.jams.relicforge.core.infected.*;

import java.nio.file.*;
import java.util.*;
import java.util.stream.*;

/**
 * Animation thread A2 preview: one clip played over a loop for a few Bloomed, posed by core.bake.Pose from the real
 * bake, as JSON frames for tools/anim_preview/anim.py. Per body and frame: posed quads (BakeDump's format) and how far
 * the ground has moved under it (pixels), measured from the clip's own lowest point so the ground scrolls as the
 * planted foot (or hand) sweeps it.
 *   java AnimDump out.json clip frames strain:stage:biome[:seed] ...
 *   clip may be "a+b@w" (clip a blended with b by w), or "a/shot" (a looped with one-shot shot laid over at weight 1).
 */
public class AnimDump {
    static boolean leg(byte r) {
        return r >= BakedBody.LEG_UPPER_L && r <= BakedBody.LEG_LOWER_R;
    }

    static double low(BakedBody b, float[] w, byte role) {
        double lo = 1e9;
        for (int p = 0; p < b.parts; p++) {
            if (b.role[p] != role) continue;
            BakedMesh m = b.full[p];
            int o = p * 12;
            for (int q = 0; q < m.quads; q++) for (int c4 = 0; c4 < 4; c4++) {
                int c = q * BakedMesh.STRIDE + 3 + c4 * 5;
                lo = Math.min(lo, w[o + 4] * m.q[c] + w[o + 5] * m.q[c + 1] + w[o + 6] * m.q[c + 2] + w[o + 7]);
            }
        }
        return lo;
    }

    public static void main(String[] a) throws Exception {
        Path data = Paths.get("src/main/resources/data/relicforge/relicforge");
        List<PoolLoader.RawFile> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(data.resolve("facsimile"))) {
            for (Path p : s.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                files.add(new PoolLoader.RawFile("relicforge", data.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
        }
        BodyPool pool = BodyPool.load(files).pool();
        String spec = a[1];
        int frames = Integer.parseInt(a[2]);
        if (spec.equals("pile")) {
            pile(pool, a, frames);
            return;
        }
        if (spec.equals("scene")) {
            scene(pool, a, frames);
            return;
        }
        String shotName = null;
        if (spec.contains("/")) { shotName = spec.substring(spec.indexOf('/') + 1); spec = spec.substring(0, spec.indexOf('/')); }
        float w = 0;
        String bName = null;
        if (spec.contains("+")) {
            bName = spec.substring(spec.indexOf('+') + 1, spec.indexOf('@'));
            w = Float.parseFloat(spec.substring(spec.indexOf('@') + 1));
            spec = spec.substring(0, spec.indexOf('+'));
        }
        List<String> names = Arrays.asList(ClipSet.NAMES);
        int clip = names.indexOf(spec), clipB = bName == null ? clip : names.indexOf(bName);
        int shot = shotName == null ? -1 : names.indexOf(shotName);
        StringBuilder out = new StringBuilder("[");
        for (int k = 3; k < a.length; k++) {
            String[] sp = a[k].split(":");
            boolean noLegs = a[k].endsWith(":legless");
            if (noLegs) sp = Arrays.copyOf(sp, sp.length - 1);
            long seed = new BloomKind(BloomStrain.valueOf(sp[0].toUpperCase()), Integer.parseInt(sp[1]), Integer.parseInt(sp[2]))
                    .stamp(sp.length > 3 ? Long.parseLong(sp[3]) : 7);
            BodyGenome g = BloomBodies.genome(seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            BakedBody b = BodyBaker.bake(body, g, skin, true);
            float[][] world = new float[frames][b.parts * 12];
            boolean loops = b.clips.loops(clip);
            for (int f = 0; f < frames; f++) {
                float ph = loops ? f / (float) frames : f / (float) (frames - 1);
                float sp2 = shot >= 0 ? f / (float) (frames - 1) : 0;
                float sw = shot >= 0 ? (float) Math.min(1, Math.min(sp2 * 8, (1 - sp2) * 5)) : 0;
                Pose.compute(b, b.clips, clip, ph, clipB, ph, w, shot, sp2, sw, 0, 0, world[f]);
            }
            // Ground travel: the lowest vertex each frame; while the same part stays lowest, the ground moves with it.
            boolean byHands = clip == ClipSet.CLAMBER || clip == ClipSet.CLAW_CRAWL;
            double[] lowZ = new double[frames], lowY = new double[frames];
            int[] lowP = new int[frames];
            for (int f = 0; f < frames; f++) {
                lowY[f] = 1e9;
                for (int p = 0; p < b.parts; p++) {
                    BakedMesh m = b.full[p];
                    if (noLegs && leg(b.role[p])) continue;
                    if (byHands && b.role[p] != BakedBody.ARM_LOWER_L && b.role[p] != BakedBody.ARM_LOWER_R) continue;
                    int o = p * 12;
                    for (int q = 0; q < m.quads; q++) {
                        int at = q * BakedMesh.STRIDE;
                        for (int c4 = 0; c4 < 4; c4++) {
                            int c = at + 3 + c4 * 5;
                            float x = m.q[c], y = m.q[c + 1], z = m.q[c + 2];
                            float wy = world[f][o + 4] * x + world[f][o + 5] * y + world[f][o + 6] * z + world[f][o + 7];
                            float wz = world[f][o + 8] * x + world[f][o + 9] * y + world[f][o + 10] * z + world[f][o + 11];
                            if (wy < lowY[f] - 0.05) { lowY[f] = wy; lowZ[f] = wz; lowP[f] = p; }
                        }
                    }
                }
            }
            double[] shift = new double[frames];
            double step = 0, total = 0;
            for (int f = 1; f <= frames; f++) {
                int f0 = f - 1, f1 = f % frames;
                if (lowP[f0] == lowP[f1]) step = Math.max(0, lowZ[f1] - lowZ[f0]);
                if (f < frames) shift[f] = shift[f - 1] + step;
                total += step;
            }
            double minY = Arrays.stream(lowY).min().orElse(0);
            if (System.getenv("HANDS") != null && k == 3) {
                StringBuilder hs = new StringBuilder("  hands y (L,R) / lowest:");
                double headLow = 1e9, legLow = 1e9;
                for (int f = 0; f < frames; f++) {
                    hs.append(String.format(" z%.1f", lowZ[f])).append(String.format(" [%.1f,%.1f/%.1f]", low(b, world[f], BakedBody.ARM_LOWER_L), low(b, world[f], BakedBody.ARM_LOWER_R), lowY[f]));
                    headLow = Math.min(headLow, low(b, world[f], BakedBody.HEAD));
                    legLow = Math.min(legLow, Math.min(low(b, world[f], BakedBody.LEG_LOWER_L), low(b, world[f], BakedBody.LEG_LOWER_R)));
                }
                System.err.println(hs.append(String.format(" HEAD %.1f LEGS %.1f", headLow, legLow)));
            }
            System.err.printf("%s %s: loop %.2f blocks (%.1f px), lowest %.1f px%n", a[k], a[1], total / 16, total, minY);
            if (!loops || shot >= 0) Arrays.fill(shift, 0);
            for (int f = 0; f < frames; f++) {
                if (k > 3 || f > 0) out.append(',');
                out.append("{\"body\":").append(k - 3).append(",\"frame\":").append(f).append(",\"shift\":").append(shift[f])
                        .append(",\"loop\":").append(total).append(",\"low\":").append(minY).append(",\"b\":");
                BakedMesh[] level = b.full;
                if (noLegs) {
                    level = b.full.clone();
                    for (int p = 0; p < b.parts; p++) if (leg(b.role[p])) level[p] = BakedMesh.EMPTY;
                }
                BakeDump.baked(out, a[k].split(":")[0] + (noLegs ? " (legless)" : ""), b, level, world[f]);
                out.append('}');
            }
        }
        Files.writeString(Paths.get(a[0]), out.append("]").toString());
    }

    /**
     * The built game logic (core.crowd.ClipPick) driving each body through one scene: wandering, noticing prey (the
     * alert snap), hunting, then running it down (the scramble), with a stumble wherever the seed puts one. The ground
     * scrolls by the distance really covered, so a foot that slides shows it. A frame every 2 ticks (10 fps).
     */
    static void scene(BodyPool pool, String[] a, int frames) throws Exception {
        StringBuilder out = new StringBuilder("[");
        for (int k = 3; k < a.length; k++) {
            String[] sp = a[k].split(":");
            long seed = new BloomKind(BloomStrain.valueOf(sp[0].toUpperCase()), Integer.parseInt(sp[1]), Integer.parseInt(sp[2]))
                    .stamp(sp.length > 3 ? Long.parseLong(sp[3]) : 7);
            BodyGenome g = BloomBodies.genome(seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            BakedBody b = BodyBaker.bake(body, g, skin, true);
            com.jams.relicforge.core.crowd.CrowdBodies cb = new com.jams.relicforge.core.crowd.CrowdBodies();
            cb.add(1, 5);
            cb.seed[0] = seed;
            cb.body[0] = b;
            cb.state[0] = com.jams.relicforge.core.horde.Horde.WANDER;
            com.jams.relicforge.core.crowd.ClipPick pick = new com.jams.relicforge.core.crowd.ClipPick();
            float[] world = new float[b.parts * 12];
            double walked = 0;
            float t = 0;
            boolean chase = System.getenv("CHASE") != null;
            int subs = chase ? 2 : 8;
            for (int f = 0; f < frames; f++) {
                for (int sub = 0; sub < subs; sub++) {
                    t += 0.25f;
                    float speed;
                    if (chase) { cb.state[0] = com.jams.relicforge.core.horde.Horde.CHASE; speed = t < 50 ? 0.12f : 0.17f; }
                    else if (t < 30) speed = 0.035f;
                    else if (t < 42) { speed = 0.01f; cb.state[0] = com.jams.relicforge.core.horde.Horde.ALERT; }
                    else {
                        cb.state[0] = com.jams.relicforge.core.horde.Horde.CHASE;
                        speed = t < 110 ? Math.min(0.1f, 0.01f + (t - 42) * 0.006f) : Math.min(0.16f, 0.1f + (t - 110) * 0.004f);
                    }
                    walked += speed * 0.25;
                    cb.pspeed[0] = speed;
                    cb.pmoving[0] = Math.min(1, speed * 12);
                    cb.pstride[0] = (float) walked;
                    pick.pick(cb, 0, t, b.scale);
                }
                pose(b, pick, world);
                String what = ClipSet.NAMES[pick.blend > 0.5f ? pick.b : pick.a].toLowerCase()
                        + (pick.c >= 0 && pick.wc > 0.1f && (pick.c == ClipSet.STUMBLE || pick.c == ClipSet.ALERT_SNAP) ? " + " + ClipSet.NAMES[pick.c].toLowerCase() : "");
                if (k > 3 || f > 0) out.append(',');
                out.append("{\"body\":").append(k - 3).append(",\"frame\":").append(f).append(",\"shift\":").append(walked * 16)
                        .append(",\"loop\":0,\"low\":0,\"b\":");
                BakeDump.baked(out, sp[0] + "  " + what, b, b.full, world);
                out.append('}');
            }
        }
        Files.writeString(Paths.get(a[0]), out.append("]").toString());
    }

    /** As CrowdFrame poses a body (with the legs' own phase and the sway, where this build has them). */
    static void pose(BakedBody b, com.jams.relicforge.core.crowd.ClipPick pick, float[] world) {
        Pose.compute(b, b.clips, pick.a, pick.pa, pick.b, pick.pb, pick.blend, pick.c, pick.pc, pick.wc, 0, 0, pick.sway, pick.legA(), pick.legB(), world);
    }

    /**
     * Round 7 B1 preview: ~40 Bloomed heap against a 3-block wall and go over it, clips from the real ClipPick with
     * the pile roles faked here (the sim would send them). First arrivals brace in slots (layers of a ramp against the
     * wall, three lanes... four across), later ones climb the heap, crest the wall top and drop down the far side.
     * One frame a tick; one JSON list per frame of every body's posed quads in world pixels (blocks x 16).
     *   java AnimDump out.json pile frames bodies
     */
    static void pile(BodyPool pool, String[] a, int frames) throws Exception {
        int n = Integer.parseInt(a[3]);
        java.util.Random rng = new java.util.Random(11);
        BloomStrain[] strains = {BloomStrain.DWELLER, BloomStrain.DWELLER, BloomStrain.WARD, BloomStrain.STACK, BloomStrain.BLIND, BloomStrain.BULWARK};
        BakedBody[] bodies = new BakedBody[n];
        com.jams.relicforge.core.crowd.CrowdBodies cb = new com.jams.relicforge.core.crowd.CrowdBodies();
        for (int i = 0; i < n; i++) {
            BloomStrain st = strains[rng.nextInt(strains.length)];
            int stage = 1 + rng.nextInt(3);
            long seed = new BloomKind(st, stage, rng.nextInt(2)).stamp(1000 + i * 37L);
            BodyGenome g = BloomBodies.genome(seed);
            BodyAssembly.Assembled body = BodyAssembly.assemble(pool, g);
            String skin = pool.get(BodyPart.Slot.SKIN, g.skin()).map(p -> p.skin().material()).orElse("skin_waxy");
            bodies[i] = BodyBaker.bake(body, g, skin, true);
            cb.add(i + 1, 5);
            cb.seed[i] = seed;
            cb.body[i] = bodies[i];
            cb.state[i] = com.jams.relicforge.core.horde.Horde.CHASE;
        }
        final float ROW = 0.62f, LAYER = 0.62f, WALL_TOP = 3f, FOOT = 2.3f, SPEED = 0.15f;
        float[] lanes = {-1.35f, -0.45f, 0.45f, 1.35f};
        int[][] slotOrder = {{0, 0}, {0, 1}, {1, 0}, {0, 2}, {1, 1}, {2, 0}};   // {layer, row}
        int braces = lanes.length * slotOrder.length;
        float[] x = new float[n], y = new float[n], z = new float[n], tx = new float[n], yaw = new float[n], start = new float[n];
        int[] slotLane = new int[n], slotLayer = new int[n], slotRow = new int[n], phase = new int[n];
        float[] phaseAt = new float[n], crestY = new float[n], glideFrom = new float[n];
        double[] walked = new double[n];
        int[][] filled = new int[lanes.length][3];   // layers filled per lane and row
        for (int i = 0; i < n; i++) {
            start[i] = i * 4 + rng.nextFloat() * 3;
            z[i] = 9 + rng.nextFloat() * 4;
            x[i] = -2.5f + rng.nextFloat() * 5;
            y[i] = 0;
            yaw[i] = (rng.nextFloat() - 0.5f) * 0.3f;
            if (i < braces) {
                int k = i / lanes.length;
                int[] lanePerm = {2, 0, 3, 1};
                slotLane[i] = lanePerm[(i + k) % lanes.length];
                slotLayer[i] = slotOrder[k][0];
                slotRow[i] = slotOrder[k][1];
                tx[i] = lanes[slotLane[i]];
            } else {
                slotLane[i] = rng.nextInt(lanes.length);
                tx[i] = lanes[slotLane[i]] + (rng.nextFloat() - 0.5f) * 0.4f;
                slotLayer[i] = -1;
            }
        }
        com.jams.relicforge.core.crowd.ClipPick pick = new com.jams.relicforge.core.crowd.ClipPick();
        float[] w = new float[64 * 12], ww = new float[64 * 12];
        StringBuilder out = new StringBuilder("{\"bodies\":[");
        for (int i = 0; i < n; i++) {
            if (i > 0) out.append(',');
            local(out, bodies[i]);
        }
        out.append("],\"frames\":[");
        float t = 100;
        StringBuilder meta = new StringBuilder("],\"meta\":[");
        for (int f = 0; f < frames; f++) {
            if (f > 0) { out.append(','); meta.append(','); }
            out.append('[');
            meta.append('[');
            boolean firstBody = true;
            for (int sub = 0; sub < 4; sub++) {
                t += 0.25f;
                float tick = t - 100;
                for (int i = 0; i < n; i++) {
                    if (tick < start[i]) continue;
                    float speed = 0, rise = 0;
                    int lane = slotLane[i];
                    // Height of the heap's top under a body at z in its lane.
                    int row = Math.max(0, Math.min(2, (int) Math.floor((z[i] - 0.1f) / ROW)));
                    float top = z[i] > FOOT ? 0 : filled[lane][row] * LAYER;
                    switch (phase[i]) {
                        case 0 -> {   // running in
                            float stopZ = slotLayer[i] == 0 ? PileRoom.BRACE_REACH + slotRow[i] * ROW : FOOT;
                            // Into the pile a little before the spot, gliding the last of the way while the clip fades in.
                            speed = Math.max(0.03f, Math.min(SPEED, (z[i] - stopZ) * 0.25f + 0.03f));
                            z[i] = Math.max(stopZ, z[i] - speed * 0.25f);
                            x[i] += (tx[i] - x[i]) * 0.02f;
                            if (z[i] <= stopZ + 1.2f) {
                                glideFrom[i] = z[i];
                                if (slotLayer[i] == 0) { phase[i] = 2; filled[lane][slotRow[i]]++; }
                                else phase[i] = 1;
                                phaseAt[i] = tick;
                            }
                        }
                        case 1 -> {   // climbing the heap
                            // Climbing keeps the climb's room; a brace spot nearer the wall is glided into as the brace fades in.
                            float goalZ = Math.max(PileRoom.CLIMB_REACH, slotLayer[i] > 0 ? PileRoom.BRACE_REACH + slotRow[i] * ROW : 0);
                            speed = 0.07f;
                            z[i] = Math.max(goalZ, z[i] - speed * 0.25f);
                            x[i] += (tx[i] - x[i]) * 0.05f;
                            float ny = y[i] + Math.max(-0.12f, Math.min(0.12f, top - y[i])) * 0.25f;
                            rise = ny - y[i];
                            y[i] = ny;
                            if (z[i] <= goalZ + 0.02f && Math.abs(y[i] - top) < 0.05f) {
                                if (slotLayer[i] > 0) { phase[i] = 2; filled[lane][slotRow[i]]++; glideFrom[i] = z[i]; }
                                else { phase[i] = 3; crestY[i] = y[i]; }
                                phaseAt[i] = tick;
                            }
                        }
                        case 2 -> {   // bracing: settles into its spot
                            float stopZ = PileRoom.BRACE_REACH + slotRow[i] * ROW;
                            // Behind the clip's fade (6 ticks), so the old pose's reach never meets the wall.
                            z[i] = glideFrom[i] + (stopZ - glideFrom[i]) * smooth((tick - phaseAt[i]) / 9f);
                        }
                        case 3 -> {   // cresting, by PileRoom's rules: haul up the face, swing over, drape
                            float u = Math.min(1, (tick - phaseAt[i]) / ClipPick.CREST_TICKS);
                            float lifted = WALL_TOP + PileRoom.CREST_LIFT;
                            float in = smooth(u / 0.2f);
                            z[i] = PileRoom.CLIMB_REACH + (PileRoom.HAUL_REACH - PileRoom.CLIMB_REACH) * in;
                            y[i] = crestY[i] + (lifted - crestY[i]) * smooth(u / PileRoom.HAUL_END);
                            if (u >= PileRoom.HAUL_END) z[i] = PileRoom.HAUL_REACH * (1 - smooth((u - PileRoom.HAUL_END) / (PileRoom.SWING_END - PileRoom.HAUL_END)));
                            speed = 0.03f;
                            if (u >= 1) { phase[i] = 4; phaseAt[i] = tick; }
                        }
                        case 4 -> {   // over the far edge and down
                            float u = Math.min(1, (tick - phaseAt[i]) / ClipPick.DROP_TICKS);
                            float lifted = WALL_TOP + PileRoom.CREST_LIFT, past = -(1 + PileRoom.DROP_BACK);
                            if (u < PileRoom.DROP_SLIDE) {
                                z[i] = past * smooth(u / PileRoom.DROP_SLIDE);
                                y[i] = lifted;
                            } else {
                                float v = (u - PileRoom.DROP_SLIDE) / (1 - PileRoom.DROP_SLIDE), fall = Math.min(1, v / 0.6f);
                                z[i] = past - 0.5f * v;
                                y[i] = lifted * (1 - fall * fall);
                            }
                            if (u >= 1) { phase[i] = 5; phaseAt[i] = tick; y[i] = 0; }
                        }
                        default -> {   // away after the prey
                            speed = SPEED;
                            z[i] -= speed * 0.25f;
                        }
                    }
                    cb.pile[i] = (byte) switch (phase[i]) {
                        case 1 -> 1;
                        case 2 -> 0;
                        case 3 -> 2;
                        case 4 -> 3;
                        default -> -1;
                    };
                    walked[i] += speed * 0.25 + Math.abs(rise);
                    cb.pspeed[i] = speed;
                    cb.pmoving[i] = Math.min(1, speed * 12);
                    cb.pstride[i] = (float) walked[i];
                    cb.px[i] = x[i];
                    cb.py[i] = y[i];
                    cb.pz[i] = z[i];
                    pick.pick(cb, i, t, bodies[i].scale);
                }
            }
            for (int i = 0; i < n; i++) {
                if (t - 100 < start[i] || z[i] < -7) continue;
                BakedBody b = bodies[i];
                ClipPick drawn = pick(cb, i, t, pick);
                pose(b, drawn, w);
                drawn.shiftPile(b, w);   // as CrowdFrame: the body's own move out of the wall (PileRoom)
                // Into the world: scaled, turned by its yaw about Y, then moved to its place (pixels).
                float cy = (float) Math.cos(yaw[i]), sy = (float) Math.sin(yaw[i]);
                for (int p = 0; p < b.parts; p++) {
                    int o = p * 12;
                    for (int c = 0; c < 4; c++) {
                        float r0 = w[o + c] * b.scale, r1 = w[o + 4 + c] * b.scale, r2 = w[o + 8 + c] * b.scale;
                        ww[o + c] = cy * r0 + sy * r2;
                        ww[o + 4 + c] = r1;
                        ww[o + 8 + c] = -sy * r0 + cy * r2;
                    }
                    ww[o + 3] += x[i] * 16;
                    ww[o + 7] += y[i] * 16;
                    ww[o + 11] += z[i] * 16;
                }
                if (!firstBody) { out.append(','); meta.append(','); }
                firstBody = false;
                meta.append('[').append(i).append(',').append(phase[i]).append(',').append(x[i]).append(',').append(y[i]).append(',').append(z[i]).append(']');
                out.append('[').append(i);
                for (int k = 0; k < b.parts * 12; k++) out.append(',').append(Math.round(ww[k] * 1000) / 1000f);
                out.append(']');
            }
            out.append(']');
            meta.append(']');
        }
        Files.writeString(Paths.get(a[0]), out.append(meta).append("]}").toString());
    }

    private static float smooth(float e) {
        e = Math.max(0, Math.min(1, e));
        return e * e * (3 - 2 * e);
    }

    /** Pick again for drawing (the state was advanced in the sub-steps; this frame's pick is the last one's). */
    private static ClipPick pick(com.jams.relicforge.core.crowd.CrowdBodies cb, int i, float t,
                                                                 com.jams.relicforge.core.crowd.ClipPick scratch) {
        com.jams.relicforge.core.crowd.ClipPick p = new com.jams.relicforge.core.crowd.ClipPick();
        p.pick(cb, i, t, cb.body[i].scale);
        return p;
    }

    /** A body's full mesh in part space: per quad its part, corners, uv rect, colour and normal. */
    static void local(StringBuilder out, BakedBody b) {
        out.append('[');
        boolean first = true;
        for (int p = 0; p < b.parts; p++) {
            BakedMesh m = b.full[p];
            for (int q = 0; q < m.quads; q++) {
                if (!first) out.append(',');
                first = false;
                int at = q * BakedMesh.STRIDE;
                out.append('[').append(p);
                for (int k = 0; k < 4; k++) for (int r = 0; r < 3; r++) out.append(',').append(m.q[at + 3 + k * 5 + r]);
                out.append(',').append(m.q[at + 3 + 3]).append(',').append(m.q[at + 3 + 4]).append(',').append(m.q[at + 13 + 3])
                        .append(',').append(m.q[at + 13 + 4]).append(',').append(m.rgb(q));
                for (int r = 0; r < 3; r++) out.append(',').append(m.q[at + r]);
                out.append(']');
            }
        }
        out.append(']');
    }
}

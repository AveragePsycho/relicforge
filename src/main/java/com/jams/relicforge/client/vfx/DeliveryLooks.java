package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.perpendiculars;
import static com.jams.relicforge.client.vfx.Fx.randomDir;
import static com.jams.relicforge.client.vfx.Fx.upward;

/**
 * A delivery's own look from its settings (rf257, core.cast.DeliverySpec.LOOKS, sent as VfxPacket.Kind.LOOK): what
 * makes a delivery written as data read as its own power rather than the shape it borrows. Each is built from the
 * same three layers as RelicVfx (element substance, glowing shape, sound and punch) and scales with rarity.
 * <ul>
 *   <li>breath: a roaring gout from the mouth that widens and curls, leaving embers of the element on the ground</li>
 *   <li>nova: a white flash at the caster and a bright shell racing out to the exact reach</li>
 *   <li>rail: one hard straight line with a spiral wound round it and a crack of displaced air at the muzzle</li>
 *   <li>searing: a white-hot core inside the element's beam, heat shimmer along it, molten drips where it touches</li>
 *   <li>rift: a tear in the air all along a blink, with afterimage flecks drawn back into it</li>
 *   <li>thorns: a ring of spikes of the element bursting up at the reach</li>
 *   <li>meteor: the warning ring where it will land, then a small crater's worth of blast (the stone itself is
 *       StarfallFx's)</li>
 *   <li>rope (rf282): a lane rope strung from one to the next, sagging, red and white floats with a blue one now and
 *       then, a splash where it catches</li>
 *   <li>door (rf289): a doorway of warm light at each end of a blink, a door shut behind and one opened ahead, a bell</li>
 *   <li>maw (Abyss step 6): a ghost of the Leviathan's jaws round the end of a dash, rings of teeth snapping shut,
 *       bubbles back along the way, and a green glint of an EXIT sign ahead</li>
 *   <li>P7b, the Backrooms floor stock, each in its floor's own colours whatever the element: hall (a corridor of humming
 *       strip lights, brighter and wider the further it reaches), sodium (an orange streetlight from a lamp over the head),
 *       steam (a white scalding gout and the cloud it leaves), wave (a swell of pool water racing out), tannoy (a chime,
 *       then the announcement's rings of sound), peephole (a door viewer's thread and fish-eye lens), pages (torn pages
 *       fluttering down over the spot), seam (the wallpaper peeling yellow where a blink passes through a wall)</li>
 * </ul>
 */
final class DeliveryLooks {
    private DeliveryLooks() {}

    static void play(Fx f, Vec3 a, Vec3 b, float r, int code) {
        int index = code / 16, variant = code % 16;
        if (index < 0 || index >= DeliverySpec.LOOKS.size()) return;
        switch (DeliverySpec.LOOKS.get(index)) {
            case "breath" -> breath(f, a, b, r);
            case "nova" -> nova(f, a, r);
            case "rail" -> rail(f, a, b, Math.round(r));
            case "searing" -> searing(f, a, b, variant == 1);
            case "rift" -> rift(f, a, b);
            case "ram" -> ram(f, a, b);
            case "thorns" -> thorns(f, a, r);
            case "meteor" -> {
                if (variant == 0) meteorWarning(f, a, r, (int) b.x);
                else meteorLanding(f, a, r);
            }
            case "rope" -> rope(f, a, b);
            case "door" -> door(f, a, b);
            case "maw" -> maw(f, a, b);
            // P7b: the Backrooms floor stock's own.
            case "hall" -> hall(f, a, b, Math.round(r));
            case "sodium" -> sodium(f, a, b, variant == 1);
            case "steam" -> steam(f, a, b, r);
            case "wave" -> wave(f, a, r);
            case "tannoy" -> {
                if (variant == 0) chime(f, a);
                else tannoy(f, a, r);
            }
            case "peephole" -> peephole(f, a, b);
            case "pages" -> pages(f, a, r);
            case "seam" -> seam(f, a, b);
            // Withheld Index S1, Rigging.
            case "flyline" -> flyline(f, a, b);
            case "sandbag" -> {
                if (variant == 0) sandbagFall(f, a, b);
                else sandbagLand(f, a, r);
            }
            default -> { }
        }
    }

    // --- Withheld Index S1, Rigging --------------------------------------------------------------------------

    /** Dark hemp and the bag's sacking. */
    private static final int HEMP = 0x3D3020, HEMP_LIGHT = 0x6B5A3A, SACKING = 0xB79F6E;

    /** Flyline: a dark line drops from the roof or the loft ({@code top}) onto the aim, a hook glinting at its end. */
    private static void flyline(Fx f, Vec3 top, Vec3 at) {
        WorldFx.beam(top, at, 0.06f, HEMP_LIGHT, HEMP, 16, false);
        WorldFx.flash(at, 0.5f, 0xC8C8C8, 5);
        for (int i = 0; i < f.count(6); i++) {
            Vec3 p = at.add(jitter(0.6), RANDOM.nextDouble() * 0.4, jitter(0.6));
            f.level.addParticle(dust(HEMP, 0.7f), p.x, p.y, p.z, 0, 0.08, 0);
        }
        f.sound(() -> net.minecraft.sounds.SoundEvents.LEASH_KNOT_PLACE, at, 0.9f, 0.7f);
    }

    /** Sandbag, let go: its line from {@code top} and the bag's sacking falling toward the aim. */
    private static void sandbagFall(Fx f, Vec3 at, Vec3 top) {
        WorldFx.beam(top, at, 0.04f, HEMP_LIGHT, HEMP, 10, false);
        for (int i = 0; i < 10; i++) {
            Vec3 p = top.add(jitter(0.3), -0.3 - i * 0.2, jitter(0.3));
            f.level.addParticle(dust(SACKING, 1.4f), p.x, p.y, p.z, 0, -0.9, 0);
        }
    }

    /** Sandbag, landed: sand bursts out round the spot. */
    private static void sandbagLand(Fx f, Vec3 at, float r) {
        var sand = new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
                net.minecraft.world.level.block.Blocks.SAND.defaultBlockState());
        for (int i = 0; i < f.count(30 + 10 * r); i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, d = RANDOM.nextDouble() * r;
            f.level.addParticle(sand, at.x + Math.cos(a) * d, at.y + 0.1, at.z + Math.sin(a) * d, Math.cos(a) * 0.15, 0.2, Math.sin(a) * 0.15);
        }
        RelicVfx.strikeMark(f, at, 0.8f + 0.2f * r);
        f.impactSound(at, 0.7f);
    }

    // --- P7b: the Backrooms floor stock -------------------------------------------------------------------------

    /** The Lobby's strip-light yellow, its tubes' white, and the damp brown of its carpet. */
    private static final int LOBBY_TUBE = 0xFFF8DC, LOBBY_YELLOW = 0xE6CF6A, LOBBY_DAMP = 0x8A7A3C;

    private static net.minecraft.core.particles.DustParticleOptions dust(int rgb, float size) {
        return new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(((rgb >> 16) & 0xFF) / 255f,
                ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f), size);
    }

    /**
     * The Endless Hall: one line of strip light down the corridor, thin at the hand and thickening the further it goes
     * (it hits harder further off), with a tube's bright fitting every few blocks along it and ceiling dust shaken down.
     */
    private static void hall(Fx f, Vec3 from, Vec3 to, int struck) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-3) return;
        Vec3 dir = delta.scale(1 / length);
        int segments = (int) Math.max(3, Math.min(16, length / 2.5));
        for (int i = 0; i < segments; i++) {
            double t0 = i / (double) segments, t1 = (i + 0.8) / segments;
            float w = 0.12f + 0.3f * (float) t1 + 0.03f * f.rarity;
            Vec3 a = from.add(delta.scale(t0)), b = from.add(delta.scale(t1));
            // A tube and the gap after it; the tubes nearer the end burn brighter.
            WorldFx.beam(a, b, w, LOBBY_TUBE, ColorMath.mix(LOBBY_YELLOW, f.primary(), 0.25f), 10 + (int) (t1 * 8), false);
            if (i % 2 == 0) WorldFx.flash(b, 0.3f + 0.5f * (float) t1, LOBBY_TUBE, 6);
        }
        WorldFx.beam(from, to, 0.05f, LOBBY_YELLOW, LOBBY_DAMP, 14, false);
        for (int i = 0; i < f.count(length * 0.5); i++) {
            Vec3 p = from.add(delta.scale(RANDOM.nextDouble())).add(jitter(0.4), 0.3 + RANDOM.nextDouble() * 0.6, jitter(0.4));
            f.level.addParticle(dust(LOBBY_YELLOW, 0.8f), p.x, p.y, p.z, 0, -0.02, 0);
        }
        WorldFx.flash(to, 0.8f + 0.15f * struck, LOBBY_TUBE, 8);
        RelicVfx.strikeMark(f, to, 1.0f + 0.15f * f.rarity);
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("hall"), from, 0.8f, 1f);
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("hall_hum"), from.lerp(to, 0.5), 0.7f, 1f);
        f.impactSound(to, 0.5f);
        ScreenFx.impact(from, LOBBY_TUBE, 0.12f, 6);
    }

    /**
     * The Sodium Lamp, as a one-off beam: a streetlight's orange glare from a lamp over the caster's head down onto where
     * it lands, a pool of its light there (the held beam is client.vfx.HeldBeams' SODIUM style).
     */
    private static void sodium(Fx f, Vec3 hand, Vec3 to, boolean onTarget) {
        Vec3 lamp = hand.add(0, 1.9, 0);
        WorldFx.beam(lamp, to, 0.5f + 0.05f * f.rarity, HeldBeams.SODIUM_CORE, HeldBeams.SODIUM_PRIMARY, 6, false);
        WorldFx.beam(lamp, to, 1.1f, HeldBeams.SODIUM_PRIMARY, HeldBeams.SODIUM_SECONDARY, 5, false);
        WorldFx.flash(lamp, 0.8f, HeldBeams.SODIUM_PRIMARY, 6);
        WorldFx.groundGlow(f.onGround(to), 1.4f, HeldBeams.SODIUM_PRIMARY, 10);
        for (int i = 0; i < f.count(onTarget ? 4 : 2); i++) {
            Vec3 p = lamp.lerp(to, RANDOM.nextDouble()).add(jitter(0.3), jitter(0.3), jitter(0.3));
            f.level.addParticle(dust(HeldBeams.SODIUM_PRIMARY, 0.7f), p.x, p.y, p.z, 0, 0, 0);
        }
        if (!onTarget) f.sound(() -> com.jams.relicforge.registry.ModSounds.look("sodium"), lamp, 0.6f, 1f);
    }

    /** The Steam Line: a white gout of steam from a burst pipe that billows as it goes, and a hiss; it hangs a moment. */
    private static void steam(Fx f, Vec3 mouth, Vec3 aimTimesAngle, float range) {
        double degrees = aimTimesAngle.length();
        if (degrees < 1e-3) return;
        Vec3 dir = aimTimesAngle.scale(1 / degrees);
        float half = (float) Math.toRadians(Math.max(10, degrees) / 2);
        Vec3 origin = mouth.add(0, -0.25, 0).add(dir.scale(0.4));
        WorldFx.fan(origin, dir, range, half, 0xE6EEF0, 10);
        WorldFx.fan(origin, dir, range * 0.6f, half * 0.5f, 0xFFFFFF, 6);
        Vec3[] basis = perpendiculars(dir);
        double tan = Math.tan(Math.min(1.3, half));
        int n = f.count(26 + range * 2);
        for (int i = 0; i < n; i++) {
            double t = RANDOM.nextDouble();
            double speed = range / 12.0 * (0.5 + 0.7 * t);
            double spread = tan * (0.2 + 0.8 * t);
            Vec3 side = basis[0].scale(jitter(spread)).add(basis[1].scale(jitter(spread * 0.7)));
            Vec3 motion = dir.add(side).normalize().scale(speed).add(0, 0.03 + 0.03 * t, 0);
            f.smoke(i % 3 == 0 ? 0xFFFFFF : 0xD8E2E6, 1.4f + 1.2f * (float) t, 0.55f, 18 + RANDOM.nextInt(10)).setMotion(motion)
                    .spawn(f.level, origin.x, origin.y, origin.z);
        }
        // A few hot droplets of the element in it, so it still reads as the relic's.
        for (int i = 0; i < f.count(5); i++) {
            f.body(f.look(i), 0.5f, 10).setMotion(dir.add(randomDir().scale(tan * 0.5)).normalize().scale(range / 9.0))
                    .spawn(f.level, origin.x, origin.y, origin.z);
        }
        for (int i = 0; i < f.count(8); i++) {
            f.level.addParticle(net.minecraft.core.particles.ParticleTypes.CLOUD, origin.x, origin.y, origin.z,
                    dir.x * 0.25 + jitter(0.05), 0.05, dir.z * 0.25 + jitter(0.05));
        }
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("steam"), origin, 1.0f, 1f);
        f.sound(() -> SoundEvents.LAVA_EXTINGUISH, origin, 0.5f, 1.4f);
        ScreenFx.impact(origin, 0xE6EEF0, 0.1f, 6);
    }

    /** Pool water, foam and the tile's chlorine blue. */
    private static final int POOL_WATER = 0x4FB2D8, POOL_FOAM = 0xF0FAFF, POOL_DEEP = 0x1E6E96;

    /** The Wave Machine: a swell of pool water racing out to the reach in half a second, foam on its crest. */
    private static void wave(Fx f, Vec3 c, float radius) {
        Vec3 ground = f.onGround(c);
        int ticks = com.jams.relicforge.core.cast.DeliveryRules.WAVE_TICKS;
        WorldFx.addShape(new Swell(ground, radius, ticks + 4));
        WorldFx.shockwave(ground, radius, POOL_WATER, ticks + 2);
        WorldFx.edge(ground, radius, POOL_DEEP, ticks + 8);
        double speed = radius / ticks;
        int n = f.count(radius * 8);
        for (int i = 0; i < n; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
            Vec3 p = ground.add(out.scale(0.6)).add(0, 0.2 + RANDOM.nextDouble() * 0.5, 0);
            Vec3 m = out.scale(speed * (0.9 + RANDOM.nextDouble() * 0.15));
            f.level.addParticle(dust(i % 3 == 0 ? POOL_FOAM : POOL_WATER, 1.3f), p.x, p.y, p.z, m.x, 0.02, m.z);
            if (i % 2 == 0) f.level.addParticle(net.minecraft.core.particles.ParticleTypes.SPLASH, p.x, p.y, p.z, m.x, 0.25, m.z);
            if (i % 5 == 0) f.body(f.look(i), 0.6f, ticks).setMotion(m).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("wave"), ground, 1.0f, 1f);
        f.sound(() -> SoundEvents.AMBIENT_UNDERWATER_EXIT, ground, 0.6f, 1.2f);
        ScreenFx.impact(ground, POOL_WATER, 0.2f, radius + 6);
    }

    /** The swell itself: a low wall of water rising and running out to the reach, then falling back. */
    private static final class Swell extends WorldFx.Shape {
        final Vec3 c;
        final float radius;

        Swell(Vec3 c, float radius, int life) {
            super(life);
            this.c = c;
            this.radius = radius;
        }

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            float r = Math.max(0.3f, radius * Math.min(1, age / com.jams.relicforge.core.cast.DeliveryRules.WAVE_TICKS));
            float h = 0.9f * (float) Math.sin(Math.PI * Math.min(1, t * 1.1));
            float alpha = 0.55f * (1 - t * 0.6f);
            com.mojang.blaze3d.vertex.VertexConsumer vc = d.buffer(RelicRenderTypes.BEAM);
            int seg = Math.max(16, (int) (radius * 6));
            for (int layer = 0; layer < 3; layer++) {
                double y = c.y + 0.1 + h * (layer / 2.0);
                java.util.List<Vec3> loop = new java.util.ArrayList<>(seg + 1);
                for (int i = 0; i <= seg; i++) {
                    double a = i * Math.PI * 2 / seg;
                    double wob = 0.08 * Math.sin(a * 5 + d.time * 0.6);
                    loop.add(new Vec3(c.x + Math.cos(a) * (r + wob - layer * 0.15), y, c.z + Math.sin(a) * (r + wob - layer * 0.15)));
                }
                d.ribbon(vc, loop, 0.35f - layer * 0.08f, layer == 2 ? POOL_FOAM : POOL_WATER, alpha * (layer == 2 ? 1f : 0.7f), 0, 0.3f);
            }
        }
    }

    /** The Mall's tannoy: the ceiling-speaker cream of its rings and the brass of its horn. */
    private static final int TANNOY = 0xF4E7B0, TANNOY_BRASS = 0xC9A24A;

    /** The PA System's chime: two notes ("bing-bong") over the caster and a little horn of light, before it speaks. */
    private static void chime(Fx f, Vec3 c) {
        Vec3 head = c.add(0, 2.4, 0);
        WorldFx.flash(head, 0.7f, TANNOY, 8);
        WorldFx.edge(f.onGround(c), 1.2f, TANNOY_BRASS, com.jams.relicforge.core.cast.DeliveryRules.TANNOY_TICKS);
        for (int i = 0; i < 4; i++) {
            f.level.addParticle(net.minecraft.core.particles.ParticleTypes.NOTE, head.x + jitter(0.6), head.y + RANDOM.nextDouble() * 0.4,
                    head.z + jitter(0.6), RANDOM.nextDouble(), 0, 0);
        }
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("chime"), head, 1.0f, 1f);
        WorldFx.addShape(new Later(5, () -> f.sound(() -> com.jams.relicforge.registry.ModSounds.look("chime_low"), head, 1.0f, 1f)));
    }

    /** The announcement: rings of sound out to the reach, one after another, and a crackle of words nobody can make out. */
    private static void tannoy(Fx f, Vec3 c, float radius) {
        Vec3 ground = f.onGround(c);
        for (int ring = 0; ring < 3; ring++) {
            WorldFx.shockwave(ground.add(0, 0.6 + ring * 0.5, 0), radius * (1 - ring * 0.12f), ring == 1 ? TANNOY_BRASS : TANNOY, 10 + ring * 4);
        }
        WorldFx.edge(ground, radius, TANNOY, 20);
        for (int i = 0; i < f.count(radius * 2); i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2, d = RANDOM.nextDouble() * radius;
            f.level.addParticle(net.minecraft.core.particles.ParticleTypes.NOTE, ground.x + Math.cos(a) * d, ground.y + 1.2 + RANDOM.nextDouble(),
                    ground.z + Math.sin(a) * d, RANDOM.nextDouble(), 0, 0);
        }
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("tannoy"), ground.add(0, 2, 0), 1.2f, 1f);
        f.impactSound(ground, 0.4f);
        ScreenFx.impact(ground, TANNOY, 0.15f, radius + 4);
    }

    /** Runs {@code then} once, {@code ticks} after it was made: a sound or a puff timed after a look's first moment. */
    private static final class Later extends WorldFx.Shape {
        final int at;
        final Runnable then;
        boolean done;

        Later(int ticks, Runnable then) {
            super(ticks + 2);
            this.at = ticks;
            this.then = then;
        }

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            if (done || age < at) return;
            done = true;
            then.run();
        }
    }

    /** The Peephole, as a one-off beam: a thin lens-white thread, the viewer's fish-eye ring where it looks. */
    private static void peephole(Fx f, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-3) return;
        Vec3 dir = delta.scale(1 / length);
        WorldFx.beam(from, to, 0.08f, 0xF4FAFF, ColorMath.mix(f.primary(), 0xDDEBFF, 0.6f), 8, false);
        Vec3[] basis = perpendiculars(dir);
        for (int ring = 0; ring < 2; ring++) {
            double rad = ring == 0 ? 0.7 : 0.42;
            Vec3 c = to.subtract(dir.scale(ring == 0 ? 0.25 : 0.1));
            Vec3 prev = null;
            for (int j = 0; j <= 14; j++) {
                double a = j * Math.PI * 2 / 14;
                Vec3 p = c.add(basis[0].scale(Math.cos(a) * rad)).add(basis[1].scale(Math.sin(a) * rad));
                if (prev != null) WorldFx.beam(prev, p, ring == 0 ? 0.06f : 0.04f, ring == 0 ? 0xC8B48A : 0xEAF3FF, 0x8A7450, 12, false);
                prev = p;
            }
        }
        WorldFx.flash(to, 0.5f, 0xEAF3FF, 6);
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("peephole"), from, 0.7f, 1f);
    }

    /** Torn Pages: a flurry of torn pages fluttering down over the spot for a second and a half, and their rustle. */
    private static void pages(Fx f, Vec3 at, float radius) {
        Vec3 ground = f.onGround(at);
        WorldFx.edge(ground, radius, 0xE8DFC8, 34);
        WorldFx.addShape(new Flurry(ground, radius, Math.max(10, f.count(radius * 7)), 34, f.primary(), f.seed));
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("pages"), ground.add(0, 3, 0), 1.0f, 1f);
        int[] cuts = com.jams.relicforge.core.cast.DeliveryRules.PAGES_TICKS;
        for (int when : cuts) {
            WorldFx.addShape(new Later(when, () -> {
                f.sound(() -> com.jams.relicforge.registry.ModSounds.look("pages"), ground.add(0, 1, 0), 0.8f, 1.3f);
                f.sound(() -> SoundEvents.PLAYER_ATTACK_SWEEP, ground, 0.4f, 1.8f);
            }));
        }
    }

    /** The pages themselves: paper quads falling from overhead, swaying and turning, an ink line across each. */
    private static final class Flurry extends WorldFx.Shape {
        final Vec3 c;
        final float radius;
        final double[][] page;
        final int ink;

        Flurry(Vec3 c, float radius, int count, int life, int ink, long seed) {
            super(life);
            this.c = c;
            this.radius = radius;
            this.ink = ink;
            java.util.Random r = new java.util.Random(seed ^ count);
            page = new double[count][];
            for (int i = 0; i < count; i++) {
                double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * radius;
                // x, z, start height, fall speed, sway phase, sway size, spin
                page[i] = new double[]{c.x + Math.cos(a) * d, c.z + Math.sin(a) * d, 3.2 + r.nextDouble() * 1.6, 0.11 + r.nextDouble() * 0.06,
                        r.nextDouble() * Math.PI * 2, 0.25 + r.nextDouble() * 0.35, 0.2 + r.nextDouble() * 0.3};
            }
        }

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            com.mojang.blaze3d.vertex.VertexConsumer vc = d.buffer(RelicRenderTypes.BEAM);
            float alpha = t < 0.85f ? 0.95f : 0.95f * (1 - (t - 0.85f) / 0.15f);
            for (double[] p : page) {
                double y = Math.max(c.y + 0.05, c.y + p[2] - p[3] * age);
                double sway = Math.sin(p[4] + age * 0.25) * p[5];
                Vec3 at = new Vec3(p[0] + sway, y, p[1] + Math.cos(p[4] + age * 0.21) * p[5] * 0.7);
                double turn = p[4] + age * p[6];
                Vec3 across = new Vec3(Math.cos(turn), 0.35 * Math.sin(turn * 1.7), Math.sin(turn)).normalize().scale(0.16);
                d.ribbon(vc, java.util.List.of(at.subtract(across), at.add(across)), 0.22f, 0.22f, 0xF2EAD6, alpha, alpha, 0, 1f);
                d.ribbon(vc, java.util.List.of(at.subtract(across.scale(0.7)), at.add(across.scale(0.7))), 0.025f, 0.025f, ink, alpha, alpha, 0, 1f);
            }
        }
    }

    /**
     * Noclip: the wallpaper peeling open where the blink goes in and where it comes out, a yellow seam with dark edges and
     * flakes of it falling, and the fluorescent buzz.
     */
    private static void seam(Fx f, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        Vec3 dir = new Vec3(delta.x, 0, delta.z);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        for (int end = 0; end < 2; end++) {
            Vec3 at = end == 0 ? from.add(dir.scale(0.9)) : to.subtract(dir.scale(0.7));
            Vec3 prev = at;
            // A ragged vertical tear, two blocks tall.
            for (int k = 1; k <= 8; k++) {
                Vec3 p = at.add(side.scale(jitter(0.12))).add(0, k * 0.27, 0);
                WorldFx.beam(prev, p, 0.22f, LOBBY_YELLOW, 0x3A3018, end == 0 ? 16 : 26, false);
                prev = p;
            }
            for (int i = 0; i < 12; i++) {
                Vec3 p = at.add(side.scale(jitter(0.3))).add(0, RANDOM.nextDouble() * 2.1, 0);
                f.level.addParticle(dust(i % 3 == 0 ? LOBBY_DAMP : LOBBY_YELLOW, 1.1f), p.x, p.y, p.z, 0, -0.03, 0);
            }
            WorldFx.flash(at.add(0, 1.1, 0), 0.6f, LOBBY_TUBE, 6);
        }
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("seam"), from, 0.8f, 1f);
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("seam_tear"), to, 0.8f, 1f);
    }

    /** Abyss step 6: Swallow. Its jaws round where you stop: two rings of teeth pointing in, closing; bubbles behind. */
    private static void maw(Fx f, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        if (delta.lengthSqr() < 1e-4) return;
        Vec3 dir = delta.normalize();
        Vec3[] pp = perpendiculars(dir);
        Vec3 mouth = to.add(0, 0.9, 0).add(dir.scale(0.8));
        for (int ring = 0; ring < 2; ring++) {
            Vec3 c = mouth.add(dir.scale(ring * 0.9));
            double r = 1.9 - ring * 0.5;
            int teeth = 12, life = 10 + ring * 6;
            for (int k = 0; k < teeth; k++) {
                double a = k * Math.PI * 2 / teeth, b = (k + 1) * Math.PI * 2 / teeth;
                Vec3 rim = c.add(pp[0].scale(Math.cos(a) * r)).add(pp[1].scale(Math.sin(a) * r));
                Vec3 next = c.add(pp[0].scale(Math.cos(b) * r)).add(pp[1].scale(Math.sin(b) * r));
                // The jaw's rim, and a tooth from it pointing in and forward.
                WorldFx.beam(rim, next, 0.05f, 0xC9D6CF, 0x3E5A55, life, false);
                Vec3 tip = rim.add(c.subtract(rim).scale(0.45)).add(dir.scale(0.35));
                WorldFx.beam(rim, tip, 0.07f, 0xF2F0E2, 0xA8A48E, life, false);
            }
        }
        // The lure's glint, ahead and above.
        Vec3 lure = mouth.add(dir.scale(2.2)).add(0, 1.4, 0);
        f.level.addParticle(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.25f, 0.95f, 0.45f), 2.0f),
                lure.x, lure.y, lure.z, 0, 0, 0);
        int n = f.count(20);
        for (int i = 0; i < n; i++) {
            Vec3 p = from.add(delta.scale(RANDOM.nextDouble())).add(jitter(0.6), 0.5 + RANDOM.nextDouble() * 1.2, jitter(0.6));
            f.level.addParticle(net.minecraft.core.particles.ParticleTypes.BUBBLE, p.x, p.y, p.z, 0, 0.05, 0);
        }
        f.sound(() -> SoundEvents.EVOKER_FANGS_ATTACK, to, 0.8f, 0.5f);
        f.sound(() -> SoundEvents.ELDER_GUARDIAN_AMBIENT, from, 0.4f, 1.4f);
    }

    /**
     * rf289: Room Service. A doorway of warm light where you left, its frame and lintel, swinging shut; another where you
     * come in, swinging open, and the desk bell rung.
     */
    private static void door(Fx f, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        Vec3 dir = new Vec3(delta.x, 0, delta.z);
        dir = dir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : dir.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x).scale(0.55);
        for (int end = 0; end < 2; end++) {
            Vec3 at = end == 0 ? from.add(dir.scale(0.3)) : to.subtract(dir.scale(0.3));
            Vec3 l0 = at.subtract(side), r0 = at.add(side), l1 = l0.add(0, 2.1, 0), r1 = r0.add(0, 2.1, 0);
            int life = end == 0 ? 14 : 22;
            WorldFx.beam(l0, l1, 0.09f, 0xFFE7B0, 0xC08A3A, life, false);
            WorldFx.beam(r0, r1, 0.09f, 0xFFE7B0, 0xC08A3A, life, false);
            WorldFx.beam(l1, r1, 0.09f, 0xFFE7B0, 0xC08A3A, life, false);
            for (int i = 0; i < 14; i++) {
                double u = RANDOM.nextDouble() * 2 - 1, v = RANDOM.nextDouble() * 2.0;
                Vec3 p = at.add(side.scale(u)).add(0, v, 0);
                f.level.addParticle(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(1.0f, 0.82f, 0.48f), 1.1f),
                        p.x, p.y, p.z, 0, 0, 0);
            }
        }
        f.sound(() -> SoundEvents.WOODEN_DOOR_CLOSE, from, 0.7f, 0.9f);
        f.sound(() -> SoundEvents.WOODEN_DOOR_OPEN, to, 0.7f, 0.9f);
        f.sound(() -> SoundEvents.NOTE_BLOCK_BELL.value(), to, 0.6f, 1.5f);
    }

    /** A lane rope strung between two it caught: a sagging white cord, its floats along it, a splash where it bites. */
    private static void rope(Fx f, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-3) return;
        int segments = (int) Math.max(4, Math.min(18, length * 1.2));
        double sag = Math.min(1.2, length * 0.12);
        Vec3 prev = from;
        for (int i = 1; i <= segments; i++) {
            double t = i / (double) segments;
            Vec3 p = from.add(delta.scale(t)).add(0, -Math.sin(t * Math.PI) * sag, 0);
            WorldFx.beam(prev, p, 0.06f, 0xF4F4F4, 0xD0D6DA, 16, false);
            if (i < segments) {
                float[] c = i % 5 == 3 ? new float[] {0.18f, 0.36f, 0.85f} : i % 2 == 0 ? new float[] {0.85f, 0.15f, 0.12f}
                        : new float[] {0.96f, 0.96f, 0.96f};
                f.level.addParticle(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(c[0], c[1], c[2]), 1.4f),
                        p.x, p.y, p.z, 0, 0, 0);
            }
            prev = p;
        }
        for (int i = 0; i < 8; i++) {
            f.level.addParticle(net.minecraft.core.particles.ParticleTypes.SPLASH, to.x + jitter(0.4), to.y, to.z + jitter(0.4), 0, 0.1, 0);
        }
        f.sound(() -> SoundEvents.FISHING_BOBBER_SPLASH, to, 0.6f, 1.1f);
        f.sound(() -> SoundEvents.FISHING_BOBBER_RETRIEVE, from, 0.5f, 0.8f);
    }

    /** A gout of the element out of the mouth: a narrow throat that widens and curls, embers left lying where it passed. */
    private static void breath(Fx f, Vec3 mouth, Vec3 aimTimesAngle, float range) {
        double degrees = aimTimesAngle.length();
        if (degrees < 1e-3) return;
        Vec3 dir = aimTimesAngle.scale(1 / degrees);
        float half = (float) Math.toRadians(Math.max(10, degrees) / 2);
        Vec3 origin = mouth.add(0, -0.15, 0).add(dir.scale(0.4));
        WorldFx.fan(origin, dir, range, half, f.primary(), 10);
        WorldFx.fan(origin, dir, range * 0.7f, half * 0.6f, f.highlight(), 7);
        Vec3[] basis = perpendiculars(dir);
        double tan = Math.tan(Math.min(1.3, half));
        int n = f.count(22 + range * 1.5);
        for (int i = 0; i < n; i++) {
            // The gout leaves the mouth narrow and opens out: later puffs travel further and wider, and curl.
            double t = RANDOM.nextDouble();
            double speed = range / 11.0 * (0.55 + 0.6 * t);
            double spread = tan * (0.2 + 0.8 * t);
            Vec3 side = basis[0].scale(jitter(spread)).add(basis[1].scale(jitter(spread * 0.7)));
            Vec3 motion = dir.add(side).normalize().scale(speed).add(0, 0.015 * t, 0);
            f.body(f.look(i), 1.0f + 0.6f * (float) t, 12 + RANDOM.nextInt(6)).setMotion(motion).spawn(f.level, origin.x, origin.y, origin.z);
        }
        for (int i = 0; i < f.count(6); i++) {
            f.streak(0.6f, 0.6f, 6).setMotion(dir.add(randomDir().scale(tan * 0.5)).normalize().scale(range / 7.0))
                    .spawn(f.level, origin.x, origin.y, origin.z);
        }
        // Embers on the ground along its length, under the gout.
        for (int i = 0; i < f.count(5 + range * 0.5); i++) {
            double d = 1.5 + RANDOM.nextDouble() * (range - 1.5);
            Vec3 p = f.onGround(origin.add(dir.scale(d)).add(basis[0].scale(jitter(d * tan))));
            f.body(f.anyLook(), 0.45f, 30 + RANDOM.nextInt(20)).setMotion(0, 0.01 + f.anyLook().bodyRise(), 0).spawn(f.level, p.x, p.y + 0.1, p.z);
            if (i % 2 == 0) f.decal(f.anyLook(), p, 0.6f + RANDOM.nextFloat() * 0.4f, 50);
        }
        f.sound(() -> SoundEvents.ENDER_DRAGON_SHOOT, origin, 0.7f, 1.3f - 0.05f * f.rarity);
        f.sound(() -> SoundEvents.BLAZE_SHOOT, origin, 0.6f, 0.6f);
        f.castSound(origin, 0.6f);
        ScreenFx.impact(origin, f.primary(), 0.12f + 0.06f * f.grandeur(), 8);
    }

    /** Light bursting out of the caster: a white flash, then a bright shell racing out to the exact reach. */
    private static void nova(Fx f, Vec3 c, float radius) {
        Vec3 ground = f.onGround(c);
        Vec3 core = ground.add(0, 1, 0);
        WorldFx.flash(core, 1.6f + 0.3f * f.grandeur(), ColorMath.mix(f.highlight(), 0xFFFFFF, 0.6f), 6);
        WorldFx.dome(ground, radius, f.highlight(), 10, 0.35f + 0.05f * f.grandeur(), true);
        WorldFx.shockwave(ground, radius, f.primary(), 12);
        WorldFx.shockwave(ground.add(0, 1.0, 0), radius * 0.92f, f.highlight(), 10);
        WorldFx.edge(ground, radius, f.highlight(), 18);
        int n = f.count(radius * 7);
        for (int i = 0; i < n; i++) {
            Vec3 out = randomDir();
            if (out.y < -0.2) out = new Vec3(out.x, -out.y * 0.3, out.z);
            out = out.normalize();
            f.body(f.look(i), 0.9f, 10 + RANDOM.nextInt(4)).setMotion(out.scale(radius / 10.0)).spawn(f.level, core.x, core.y, core.z);
            if (i % 3 == 0) f.streak(0.5f, 0.5f, 6).setMotion(out.scale(radius / 6.0)).spawn(f.level, core.x, core.y, core.z);
        }
        f.sound(() -> SoundEvents.BEACON_DEACTIVATE, core, 0.9f, 1.8f);
        f.sound(() -> SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, core, 0.9f, 0.8f);
        f.impactSound(core, 0.8f);
        ScreenFx.impact(core, f.highlight(), 0.3f + 0.15f * f.grandeur(), radius + 10);
        RelicVfx.bentAir(f, core, radius, 0.5f, false);
    }

    /** A railshot: one dead-straight line, a spiral wound round it, the air cracking at the muzzle and its end. */
    private static void rail(Fx f, Vec3 from, Vec3 to, int struck) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-3) return;
        Vec3 dir = delta.scale(1 / length);
        float width = 0.2f + 0.04f * f.rarity;
        WorldFx.beam(from, to, width, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f), f.primary(), 12, false);
        WorldFx.beam(from, to, width * 2.4f, f.primary(), f.secondary(), 6, false);
        // The spiral: element motes wound round the line, drifting out as it fades.
        Vec3[] basis = perpendiculars(dir);
        int turns = (int) Math.max(4, length / 1.6);
        int per = Math.max(3, f.count(2.5));
        double phase = RANDOM.nextDouble() * Math.PI * 2;
        for (int i = 0; i < turns * per; i++) {
            double t = i / (double) (turns * per);
            double ang = phase + t * turns * Math.PI * 2;
            Vec3 ring = basis[0].scale(Math.cos(ang)).add(basis[1].scale(Math.sin(ang)));
            Vec3 p = from.add(delta.scale(t)).add(ring.scale(0.35));
            f.body(f.look(i), 0.45f, 14 + RANDOM.nextInt(6)).setMotion(ring.scale(0.03)).spawn(f.level, p.x, p.y, p.z);
        }
        // The crack at the muzzle: a ring of air thrown out round the line.
        for (int i = 0; i < f.count(10); i++) {
            double ang = i * Math.PI * 2 / 10;
            Vec3 out = basis[0].scale(Math.cos(ang)).add(basis[1].scale(Math.sin(ang)));
            f.streak(0.35f, 0.45f, 5).setMotion(out.scale(0.25).add(dir.scale(0.05))).spawn(f.level, from.x, from.y, from.z);
        }
        WorldFx.flash(from, 0.9f, f.highlight(), 4);
        WorldFx.flash(to, 0.8f + 0.1f * struck, f.primary(), 6);
        RelicVfx.strikeMark(f, to, 1.0f + 0.15f * f.rarity);
        RelicVfx.bentAir(f, from.add(dir.scale(1.5)), 1.2f, 0.4f, false);
        f.sound(() -> SoundEvents.WARDEN_SONIC_BOOM, from, 0.35f, 1.9f);
        f.sound(() -> SoundEvents.TRIDENT_THROW, from, 0.9f, 1.6f);
        f.impactSound(to, 0.5f);
        ScreenFx.impact(from, f.highlight(), 0.15f, 6);
    }

    /** A searing lance, sent with each pulse: a white-hot core in the element's beam, shimmer along it, drips at its end. */
    private static void searing(Fx f, Vec3 from, Vec3 to, boolean onTarget) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-3) return;
        Vec3 dir = delta.scale(1 / length);
        float width = 0.26f + 0.05f * f.rarity;
        WorldFx.beam(from, to, width * 1.8f, f.primary(), f.secondary(), 6, false);
        WorldFx.beam(from, to, width * 0.55f, 0xFFFFFF, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.7f), 6, false);
        int steps = Math.max(3, f.count(length * 0.5));
        int haze = ColorMath.mix(f.secondary(), 0xFFF2D8, 0.5f);
        for (int i = 0; i < steps; i++) {
            Vec3 p = from.add(delta.scale(RANDOM.nextDouble()));
            f.smoke(haze, 1.2f, 0.12f, 10).setMotion(jitter(0.01), 0.03, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
            if (i % 2 == 0) f.body(f.look(i), 0.5f, 6).setMotion(dir.scale(0.2)).spawn(f.level, p.x, p.y, p.z);
        }
        // Where it touches: molten drips and a growing glow.
        for (int i = 0; i < f.count(onTarget ? 3 : 2); i++) {
            f.debris(f.anyLook(), 0.55f, 16).setMotion(jitter(0.06), -0.05 - RANDOM.nextDouble() * 0.05, jitter(0.06)).spawn(f.level, to.x, to.y, to.z);
        }
        WorldFx.flash(to, 0.7f + 0.1f * f.rarity, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f), 4);
        if (!onTarget && RANDOM.nextFloat() < 0.5f) f.decal(f.look(), to, 0.5f, 40);
        f.soundFollow(() -> SoundEvents.FIRE_AMBIENT, to, 0.6f, 1.6f, 8);
        if (RANDOM.nextFloat() < 0.35f) f.sound(() -> SoundEvents.LAVA_POP, to, 0.4f, 1.4f);
    }

    /** A long blink's tear: a ragged seam of the element hanging in the air from start to end, with flecks pulled back in. */
    private static void rift(Fx f, Vec3 from, Vec3 to) {
        Vec3 a = from.add(0, 1, 0), b = to.add(0, 1, 0);
        Vec3 delta = b.subtract(a);
        double length = delta.length();
        if (length < 1e-3) return;
        int dark = ColorMath.mix(f.secondary(), 0x0A0614, 0.6f);
        WorldFx.beam(a, b, 0.3f + 0.04f * f.rarity, dark, f.primary(), 22, true);
        WorldFx.beam(a, b, 0.1f, f.highlight(), f.highlight(), 16, true);
        int n = f.count(length * 1.2);
        for (int i = 0; i < n; i++) {
            Vec3 p = a.add(delta.scale(RANDOM.nextDouble()));
            Vec3 start = p.add(randomDir().scale(0.9));
            f.body(f.look(i), 0.6f, 14).setMotion(p.subtract(start).scale(1 / 14.0)).spawn(f.level, start.x, start.y, start.z);
            if (i % 4 == 0) f.accent(f.anyLook()).setMotion(0, 0.01, 0).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.PORTAL_TRAVEL, a.lerp(b, 0.5), 0.15f, 2.0f);
        f.sound(() -> SoundEvents.ELYTRA_FLYING, a.lerp(b, 0.5), 0.4f, 1.8f);
    }

    /**
     * rf282: a ram raid. A car's shell drawn in light round the dash, faint where it set off and whole where it stops,
     * two headlights thrown ahead, tyre smoke where it skids.
     */
    private static void ram(Fx f, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        Vec3 dir = new Vec3(delta.x, 0, delta.z);
        if (dir.lengthSqr() < 1e-4) return;
        dir = dir.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        for (int k = 1; k <= 3; k++) carShell(f, from.lerp(to, k / 3.0), dir, side, k == 3 ? 22 : 8 + 3 * k, k == 3);
        // Headlights from the nose.
        Vec3 nose = to.add(dir.scale(1.8)).add(0, 0.55, 0);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 lamp = nose.add(side.scale(0.6 * s));
            WorldFx.beam(lamp, lamp.add(dir.scale(6)).add(side.scale(0.8 * s)), 0.18f, 0xFFF4C8, 0xFFB040, 12, false);
        }
        // Tyre smoke where it skids to a stop, and its wheels' marks back along the run.
        for (int i = 0; i < f.count(14); i++) {
            Vec3 w = to.add(side.scale(RANDOM.nextBoolean() ? 0.8 : -0.8)).add(dir.scale(jitter(1.2)));
            Vec3 p = f.onGround(w);
            f.smoke(0x8A8A8A, 1.2f, 0.5f, 26 + RANDOM.nextInt(12)).setMotion(dir.x * -0.03 + jitter(0.02), 0.02, dir.z * -0.03 + jitter(0.02))
                    .spawn(f.level, p.x, p.y + 0.15, p.z);
        }
        f.sound(() -> SoundEvents.GRINDSTONE_USE, to, 0.6f, 0.6f);
        f.sound(() -> SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), from, 0.5f, 1.2f);
    }

    /** The car's shell as lines: its body, three by five-ish round the dasher, and the cabin over its middle. */
    private static void carShell(Fx f, Vec3 at, Vec3 dir, Vec3 side, int life, boolean whole) {
        float w = whole ? 0.07f : 0.04f;
        int core = whole ? f.highlight() : f.primary(), outer = f.primary();
        box(at, dir, side, -1.2, 1.8, 0.9, 0.1, 0.9, w, core, outer, life);
        box(at, dir, side, -0.7, 0.8, 0.8, 0.9, 1.6, w, core, outer, life);
    }

    /** A box's twelve edges, {@code back} to {@code front} along dir, {@code half} either side, {@code lo} to {@code hi} up. */
    private static void box(Vec3 at, Vec3 dir, Vec3 side, double back, double front, double half, double lo, double hi,
                            float w, int core, int outer, int life) {
        Vec3[] c = new Vec3[8];
        for (int i = 0; i < 8; i++) {
            double along = (i & 1) == 0 ? back : front, across = (i & 2) == 0 ? -half : half, up = (i & 4) == 0 ? lo : hi;
            c[i] = at.add(dir.scale(along)).add(side.scale(across)).add(0, up, 0);
        }
        for (int i = 0; i < 8; i++)
            for (int bit = 1; bit <= 4; bit <<= 1)
                if ((i & bit) == 0) WorldFx.beam(c[i], c[i | bit], w, core, outer, life, false);
    }

    /** A ring of spikes of the element bursting up at the reach, each throwing grit, with a crack as they come. */
    private static void thorns(Fx f, Vec3 c, float radius) {
        Vec3 ground = f.onGround(c);
        WorldFx.edge(ground, radius, f.primary(), 22);
        WorldFx.shockwave(ground, radius, f.highlight(), 10);
        int spikes = Math.max(8, Math.round(radius * 3.2f));
        double turn = RANDOM.nextDouble() * Math.PI * 2;
        for (int i = 0; i < spikes; i++) {
            double ang = turn + i * Math.PI * 2 / spikes;
            double rr = radius * (0.85 + 0.15 * RANDOM.nextDouble());
            double x = ground.x + Math.cos(ang) * rr, z = ground.z + Math.sin(ang) * rr;
            Vec3 base = new Vec3(x, f.groundY(x, ground.y, z), z);
            float h = 1.1f + RANDOM.nextFloat() * 0.8f + 0.15f * f.grandeur();
            WorldFx.pillar(base, h, 0.22f + 0.04f * f.rarity, i % 2 == 0 ? f.primary() : f.secondary(), 14);
            Vec3 tilt = new Vec3(Math.cos(ang), 0, Math.sin(ang)).scale(0.08);
            f.debris(f.look(i), 0.8f, 18).setMotion(tilt.add(0, 0.25 + RANDOM.nextDouble() * 0.15, 0)).spawn(f.level, base.x, base.y + 0.2, base.z);
            if (i % 2 == 0) f.streak(0.4f, 0.4f, 6).setMotion(upward(0.15).scale(0.35)).spawn(f.level, base.x, base.y + h * 0.5, base.z);
        }
        f.sound(() -> SoundEvents.POINTED_DRIPSTONE_LAND, ground, 1.0f, 0.8f);
        f.sound(() -> SoundEvents.TRIDENT_HIT, ground, 0.7f, 0.7f);
        f.impactSound(ground, 0.6f);
        ScreenFx.impact(ground, f.primary(), 0.2f, radius + 6);
    }

    /** Where a meteor will land: a burning edge the size of its blast and a glow, held until it comes down. */
    private static void meteorWarning(Fx f, Vec3 at, float radius, int ticks) {
        Vec3 ground = f.onGround(at);
        int life = Math.max(4, ticks + 2);
        WorldFx.edge(ground, radius, f.highlight(), life);
        WorldFx.groundGlow(ground, radius * 0.6f, f.primary(), life);
        for (int i = 0; i < f.count(radius * 2); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            f.accent(f.look(i)).setMotion(0, 0.05, 0).spawn(f.level, ground.x + Math.cos(ang) * radius, ground.y + 0.1, ground.z + Math.sin(ang) * radius);
        }
        f.sound(() -> SoundEvents.BEACON_POWER_SELECT, ground, 0.8f, 1.6f);
    }

    /** The meteor lands: the shell breaks, the ground heaves and throws grit, a dust column stands up, the view shakes. */
    private static void meteorLanding(Fx f, Vec3 at, float radius) {
        Vec3 ground = f.onGround(at);
        WorldFx.flash(ground.add(0, 0.6, 0), radius * 0.9f, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.4f), 8);
        WorldFx.shockwave(ground, radius, f.primary(), 14);
        WorldFx.shockwave(ground, radius * 0.6f, f.highlight(), 10);
        WorldFx.pillar(ground, 3f + f.grandeur() * 2, 1.0f + f.grandeur() * 0.5f, f.highlight(), 10);
        RelicVfx.groundBreak(f, ground, radius, 1.2f + 0.3f * f.grandeur(), Vec3.ZERO, 1.0f);
        int dust = ColorMath.mix(f.secondary(), 0x5A5048, 0.6f);
        for (int i = 0; i < f.count(14 + radius * 4); i++) {
            f.smoke(dust, 3.5f + RANDOM.nextFloat() * 2.5f, 0.5f, 40 + RANDOM.nextInt(30))
                    .setMotion(jitter(0.06), 0.08 + RANDOM.nextDouble() * 0.16, jitter(0.06))
                    .spawn(f.level, ground.x + jitter(radius * 0.6), ground.y + 0.4, ground.z + jitter(radius * 0.6));
        }
        for (int i = 0; i < f.count(20); i++) {
            f.debris(f.look(i), 1.1f, 26 + RANDOM.nextInt(16)).setMotion(jitter(0.5), 0.35 + RANDOM.nextDouble() * 0.45, jitter(0.5))
                    .spawn(f.level, ground.x, ground.y + 0.5, ground.z);
        }
        f.decal(f.look(), ground, Math.min(3.5f, radius * 0.9f), 120);
        f.impactSound(ground, 1.2f);
        f.sound(() -> SoundEvents.GENERIC_EXPLODE, ground, 1.2f, 0.8f);
        ScreenFx.impact(ground, f.highlight(), 0.6f + 0.2f * f.grandeur(), radius + 20);
        AirDistortion.wave(ground.add(0, 0.3, 0), radius * 1.6f, 0.8f, true);
    }
}

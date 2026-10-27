package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.FloorProps;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.perpendiculars;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * P7b: the Backrooms floor payloads' props (core.visual.FloorProps, PowerCue.PROP): each a small thing of its floor in the
 * world where the payload lands, in the floor's own colours with a touch of the relic's, and a sound of its own. {@code a}
 * is where it lands (the creature's middle), {@code b} the caster's hand, {@code r} the creature's width.
 */
final class FloorPropVfx {
    private FloorPropVfx() {}

    static void play(Fx f, Vec3 a, Vec3 b, float r, int index) {
        if (index < 0 || index >= FloorProps.NAMES.size()) return;
        float w = Math.max(0.4f, r);
        switch (FloorProps.NAMES.get(index)) {
            case "outlet_spark" -> outletSpark(f, a, w);
            case "ceiling_tile" -> ceilingTile(f, a, w);
            case "almond_water" -> almondWater(f, a);
            case "sodium_halo" -> sodiumHalo(f, a, w);
            case "fender_bender" -> fenderBender(f, a, b);
            case "oil_splash" -> oilSplash(f, a, w);
            case "tenderiser" -> tenderiser(f, a, w);
            case "shrink_wrap" -> shrinkWrap(f, a, w);
            case "meat_hook" -> meatHook(f, a, b);
            case "cannonball" -> cannonball(f, a, w);
            case "aquamarine" -> aquamarine(f, a, w);
            case "cold_plunge" -> coldPlunge(f, a, w);
            case "muzak" -> muzak(f, a, w);
            case "free_sample" -> freeSample(f, a);
            case "posed" -> posed(f, a, w);
            case "room_217" -> room217(f, a, b);
            case "minibar" -> minibar(f, a);
            case "sleepwalker" -> sleepwalker(f, a, w);
            case "chalk_outline" -> chalkOutline(f, a, w);
            case "fire_drill" -> fireDrill(f, a);
            case "spitball" -> spitball(f, a, b);
            case "paper_cut" -> paperCut(f, a, w);
            case "fine_print" -> finePrint(f, a, w);
            case "bookmark" -> bookmark(f, a);
            case "slag" -> slag(f, a, w);
            case "staples" -> staples(f, a, w);
            default -> { }
        }
    }

    private static DustParticleOptions dust(int rgb, float size) {
        return new DustParticleOptions(new Vector3f(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f), size);
    }

    private static void puff(Fx f, Vec3 at, int rgb, float size, int n, double spread, double up) {
        for (int i = 0; i < n; i++) {
            Vec3 p = at.add(jitter(spread), jitter(spread), jitter(spread));
            f.level.addParticle(dust(rgb, size), p.x, p.y, p.z, 0, up, 0);
        }
    }

    /** A ring of points round {@code c} in the plane across {@code normal}. */
    private static List<Vec3> loop(Vec3 c, Vec3 normal, double radius, int n) {
        Vec3[] basis = perpendiculars(normal);
        List<Vec3> pts = new ArrayList<>(n + 1);
        for (int i = 0; i <= n; i++) {
            double ang = i * Math.PI * 2 / n;
            pts.add(c.add(basis[0].scale(Math.cos(ang) * radius)).add(basis[1].scale(Math.sin(ang) * radius)));
        }
        return pts;
    }

    private static void beams(List<Vec3> pts, float width, int core, int outer, int life) {
        for (int i = 0; i + 1 < pts.size(); i++) WorldFx.beam(pts.get(i), pts.get(i + 1), width, core, outer, life, false);
    }

    // --- the Lobby ----------------------------------------------------------------------------------------------

    /** Live Outlet: a crackling arc out of the floor beside it into the creature, sparks spat off where it bites. */
    private static void outletSpark(Fx f, Vec3 a, float w) {
        Vec3 socket = f.onGround(a.add(jitter(1.2) + w, 0, jitter(1.2)));
        WorldFx.beam(socket.add(0, 0.2, 0), a, 0.09f, 0xF4FBFF, 0x6FA8FF, 6, true);
        WorldFx.flash(socket.add(0, 0.2, 0), 0.4f, 0x9FC8FF, 4);
        WorldFx.flash(a, 0.7f, 0xE8F4FF, 4);
        for (int i = 0; i < 10; i++) {
            Vec3 m = randomDir().scale(0.2);
            f.level.addParticle(ParticleTypes.ELECTRIC_SPARK, a.x, a.y, a.z, m.x, m.y + 0.1, m.z);
        }
        f.sound(() -> SoundEvents.REDSTONE_TORCH_BURNOUT, a, 0.6f, 1.6f);
        f.sound(() -> SoundEvents.BEEHIVE_WORK, socket, 0.6f, 1.8f);
    }

    /** Falling Tile: a ceiling tile drops out of the ceiling onto it and breaks (the hit lands as it does). */
    private static void ceilingTile(Fx f, Vec3 a, float w) {
        WorldFx.addShape(new Tile(a.add(0, 3.2, 0), a.add(0, 0.9, 0), 8, 0xE9E1BE, 0xB8AE86));
        f.sound(() -> SoundEvents.SCAFFOLDING_BREAK, a.add(0, 3, 0), 0.7f, 0.9f);
        WorldFx.addShape(new Timed(8, () -> {
            puff(f, a.add(0, 0.9, 0), 0xE9E1BE, 1.2f, 14, 0.5, 0.02);
            for (int i = 0; i < 6; i++) {
                f.level.addParticle(ParticleTypes.POOF, a.x + jitter(0.5), a.y + 0.6, a.z + jitter(0.5), jitter(0.05), 0.04, jitter(0.05));
            }
            f.sound(() -> SoundEvents.CALCITE_BREAK, a, 1f, 0.8f);
        }));
    }

    /** Almond Water: a cold sip: pale droplets round the drinker and a glug. */
    private static void almondWater(Fx f, Vec3 a) {
        puff(f, a.add(0, 0.5, 0), 0xF4EEDC, 0.8f, 10, 0.4, 0.03);
        for (int i = 0; i < 5; i++) f.level.addParticle(ParticleTypes.FALLING_WATER, a.x + jitter(0.3), a.y + 0.8, a.z + jitter(0.3), 0, 0, 0);
        f.sound(() -> SoundEvents.GENERIC_DRINK, a, 0.6f, 1.2f);
    }

    // --- the Parkade --------------------------------------------------------------------------------------------

    /** Sodium Light: a pool of streetlight orange on the ground under it, and the lamp's buzz. */
    private static void sodiumHalo(Fx f, Vec3 a, float w) {
        Vec3 ground = f.onGround(a);
        WorldFx.groundGlow(ground, 1.2f + w, HeldBeams.SODIUM_PRIMARY, 40);
        WorldFx.edge(ground, 1.0f + w, HeldBeams.SODIUM_HIGHLIGHT, 30);
        puff(f, a, HeldBeams.SODIUM_PRIMARY, 0.8f, 8, 0.6, 0.01);
        f.sound(() -> com.jams.relicforge.registry.ModSounds.look("sodium"), a, 0.5f, 1.1f);
    }

    /** Fender Bender: a flash of headlights from where it came, a horn, and glass from a broken lamp. */
    private static void fenderBender(Fx f, Vec3 a, Vec3 from) {
        Vec3 dir = new Vec3(a.x - from.x, 0, a.z - from.z);
        dir = dir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : dir.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        for (int s = -1; s <= 1; s += 2) {
            Vec3 lamp = a.subtract(dir.scale(1.6)).add(side.scale(0.5 * s)).add(0, -0.3, 0);
            WorldFx.beam(lamp, lamp.add(dir.scale(2.2)), 0.25f, 0xFFF4C8, 0xFFB040, 6, false);
            WorldFx.flash(lamp, 0.4f, 0xFFF4C8, 5);
        }
        for (int i = 0; i < 8; i++) {
            Vec3 m = randomDir().scale(0.15);
            f.level.addParticle(dust(0xDDEEFF, 0.6f), a.x, a.y, a.z, m.x, m.y + 0.1, m.z);
        }
        f.sound(() -> SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), a, 0.8f, 1.4f);
        f.sound(() -> SoundEvents.GLASS_BREAK, a, 0.4f, 1.4f);
    }

    /** Oil Slick: black oil splashed out over the ground where it lands, a sheen catching the light. */
    private static void oilSplash(Fx f, Vec3 a, float w) {
        Vec3 ground = f.onGround(a);
        for (int i = 0; i < 18; i++) {
            Vec3 m = new Vec3(jitter(0.25), 0.18 + RANDOM.nextDouble() * 0.1, jitter(0.25));
            f.level.addParticle(dust(i % 4 == 0 ? 0x6A4FA0 : 0x141414, 1.1f), ground.x, ground.y + 0.2, ground.z, m.x, m.y, m.z);
        }
        WorldFx.groundGlow(ground, 1.6f, 0x3A2F55, 30);
        f.sound(() -> SoundEvents.HONEY_BLOCK_SLIDE, ground, 0.8f, 0.6f);
    }

    // --- the Boiler Rooms ---------------------------------------------------------------------------------------

    /** Tenderised: the thump of a mallet: red-brown chunks knocked off it and a meaty thud. */
    private static void tenderiser(Fx f, Vec3 a, float w) {
        WorldFx.flash(a, 0.6f, 0xC24A3A, 4);
        for (int i = 0; i < 10; i++) {
            Vec3 m = randomDir().scale(0.18).add(0, 0.08, 0);
            f.level.addParticle(dust(i % 2 == 0 ? 0x8E2A22 : 0xC8665A, 1.0f), a.x, a.y, a.z, m.x, m.y, m.z);
        }
        f.sound(() -> SoundEvents.SLIME_BLOCK_FALL, a, 0.9f, 0.6f);
        f.sound(() -> SoundEvents.ANVIL_PLACE, a, 0.25f, 1.6f);
    }

    /** Shrink-Wrapped: clear plastic wound tight round it, glinting, with a crinkle. */
    private static void shrinkWrap(Fx f, Vec3 a, float w) {
        double h = 1.8, rad = w * 0.75;
        Vec3 foot = a.add(0, -0.9, 0);
        List<Vec3> spiral = new ArrayList<>();
        for (int i = 0; i <= 28; i++) {
            double t = i / 28.0, ang = t * Math.PI * 7;
            spiral.add(foot.add(Math.cos(ang) * rad, t * h, Math.sin(ang) * rad));
        }
        beams(spiral, 0.12f, 0xF4FAFF, 0xB8D4E0, 30);
        f.sound(() -> SoundEvents.ARMOR_EQUIP_LEATHER, a, 0.9f, 1.6f);
        f.sound(() -> SoundEvents.BOOK_PAGE_TURN, a, 0.6f, 0.6f);
    }

    /** On the Hook: a hook and chain thrown from the hand into it, and the rattle as it bites. */
    private static void meatHook(Fx f, Vec3 a, Vec3 from) {
        Vec3 delta = a.subtract(from);
        int links = (int) Math.max(3, Math.min(20, delta.length() * 2));
        for (int i = 0; i < links; i++) {
            Vec3 p0 = from.add(delta.scale(i / (double) links)), p1 = from.add(delta.scale((i + 0.7) / links));
            WorldFx.beam(p0, p1, 0.07f, 0xB8B8B8, 0x5A5A5A, 10, false);
        }
        Vec3 dir = delta.normalize();
        Vec3[] basis = perpendiculars(dir);
        WorldFx.beam(a, a.add(basis[0].scale(0.35)).subtract(dir.scale(0.3)), 0.1f, 0xDADADA, 0x6A6A6A, 12, false);
        f.sound(() -> SoundEvents.CHAIN_PLACE, a, 1f, 0.8f);
        f.sound(() -> SoundEvents.TRIDENT_HIT, a, 0.4f, 1.4f);
    }

    // --- the Pool Rooms -----------------------------------------------------------------------------------------

    /** Cannonball: a column of pool water thrown up where it lands, and the splash of someone jumping in. */
    private static void cannonball(Fx f, Vec3 a, float w) {
        Vec3 ground = f.onGround(a);
        WorldFx.pillar(ground, 2.4f, 0.8f, 0x8FD4F0, 10);
        WorldFx.shockwave(ground, 2.5f, 0x4FB2D8, 10);
        for (int i = 0; i < 24; i++) {
            Vec3 m = new Vec3(jitter(0.3), 0.3 + RANDOM.nextDouble() * 0.3, jitter(0.3));
            f.level.addParticle(ParticleTypes.SPLASH, ground.x, ground.y + 0.3, ground.z, m.x, m.y, m.z);
        }
        f.sound(() -> SoundEvents.PLAYER_SPLASH_HIGH_SPEED, ground, 1f, 0.8f);
    }

    /** Aquamarine: bubbles rising round it in the pool's blue, and a glint. */
    private static void aquamarine(Fx f, Vec3 a, float w) {
        for (int i = 0; i < 14; i++) {
            f.level.addParticle(ParticleTypes.BUBBLE_POP, a.x + jitter(w), a.y + jitter(0.8), a.z + jitter(w), 0, 0.05, 0);
            if (i % 2 == 0) f.level.addParticle(dust(0x7FE6E0, 0.9f), a.x + jitter(w), a.y + jitter(0.8), a.z + jitter(w), 0, 0.02, 0);
        }
        WorldFx.flash(a, 0.5f, 0x7FE6E0, 6);
        f.sound(() -> SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, a, 0.7f, 1.2f);
    }

    /** Cold Plunge: an icy splash, frost on the ground round it, and a shiver. */
    private static void coldPlunge(Fx f, Vec3 a, float w) {
        Vec3 ground = f.onGround(a);
        WorldFx.edge(ground, 1.0f + w, 0xCFF4FF, 30);
        for (int i = 0; i < 14; i++) {
            Vec3 m = new Vec3(jitter(0.2), 0.2 + RANDOM.nextDouble() * 0.15, jitter(0.2));
            f.level.addParticle(i % 2 == 0 ? ParticleTypes.SPLASH : ParticleTypes.SNOWFLAKE, a.x, a.y, a.z, m.x, m.y, m.z);
        }
        f.sound(() -> SoundEvents.PLAYER_SPLASH, a, 0.7f, 1.3f);
        f.sound(() -> SoundEvents.POWDER_SNOW_STEP, a, 0.9f, 0.8f);
    }

    // --- the Mall -----------------------------------------------------------------------------------------------

    /** Muzak: lift music: notes turning slowly round it and a soft, too-pleasant chord. */
    private static void muzak(Fx f, Vec3 a, float w) {
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4;
            f.level.addParticle(ParticleTypes.NOTE, a.x + Math.cos(ang) * (w + 0.6), a.y + 0.6 + jitter(0.3), a.z + Math.sin(ang) * (w + 0.6),
                    (i % 6) / 24.0, 0, 0);
        }
        f.sound(() -> SoundEvents.NOTE_BLOCK_FLUTE.value(), a, 0.6f, 1.2f);
        f.sound(() -> SoundEvents.NOTE_BLOCK_CHIME.value(), a, 0.4f, 0.9f);
    }

    /** Free Sample: a little paper cup's worth: crumbs and a crunch for the one it fed. */
    private static void freeSample(Fx f, Vec3 a) {
        puff(f, a.add(0, 0.5, 0), 0xE8C88A, 0.7f, 10, 0.35, 0.0);
        for (int i = 0; i < 4; i++) f.level.addParticle(ParticleTypes.HAPPY_VILLAGER, a.x + jitter(0.4), a.y + 0.8, a.z + jitter(0.4), 0, 0, 0);
        f.sound(() -> SoundEvents.GENERIC_EAT, a, 0.6f, 1.3f);
    }

    /** Posed: set like a mannequin: a shell of white plaster dust round it, a creak as it stiffens. */
    private static void posed(Fx f, Vec3 a, float w) {
        for (int ring = 0; ring < 3; ring++) beams(loop(a.add(0, -0.6 + ring * 0.6, 0), new Vec3(0, 1, 0), w * 0.7, 10), 0.05f, 0xF2EEE6, 0xB8B0A0, 24);
        puff(f, a, 0xF2EEE6, 1.0f, 12, w * 0.6, -0.01);
        f.sound(() -> SoundEvents.ARMOR_STAND_PLACE, a, 0.9f, 0.8f);
    }

    // --- the Hotel ----------------------------------------------------------------------------------------------

    /** Room 217: a door's frame in the dark beside it, slammed shut. */
    private static void room217(Fx f, Vec3 a, Vec3 from) {
        Vec3 dir = new Vec3(a.x - from.x, 0, a.z - from.z);
        dir = dir.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : dir.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x).scale(0.55);
        Vec3 at = f.onGround(a.add(dir.scale(0.9)));
        Vec3 l0 = at.subtract(side), r0 = at.add(side), l1 = l0.add(0, 2.1, 0), r1 = r0.add(0, 2.1, 0);
        for (Vec3[] e : new Vec3[][]{{l0, l1}, {r0, r1}, {l1, r1}}) WorldFx.beam(e[0], e[1], 0.08f, 0x6A4A3A, 0x1A1010, 20, false);
        puff(f, at.add(0, 1, 0), 0x1A1418, 1.4f, 10, 0.5, 0.0);
        f.sound(() -> SoundEvents.WOODEN_DOOR_CLOSE, at, 1.1f, 0.6f);
    }

    /** Minibar: the clink of a little bottle and its fizz, for the one who opened it. */
    private static void minibar(Fx f, Vec3 a) {
        for (int i = 0; i < 6; i++) f.level.addParticle(ParticleTypes.BUBBLE_POP, a.x + jitter(0.3), a.y + 0.6 + jitter(0.2), a.z + jitter(0.3), 0, 0.04, 0);
        puff(f, a.add(0, 0.4, 0), 0xC8A050, 0.7f, 6, 0.3, 0.02);
        f.sound(() -> SoundEvents.BOTTLE_EMPTY, a, 0.7f, 1.4f);
        f.sound(() -> SoundEvents.GENERIC_DRINK, a, 0.4f, 1.5f);
    }

    /** Sleepwalker: the Z's of a sleeper drifting up off it. */
    private static void sleepwalker(Fx f, Vec3 a, float w) {
        Vec3 head = a.add(0, 0.9, 0);
        for (int z = 0; z < 3; z++) {
            Vec3 c = head.add(0.25 * z, 0.35 * z, 0);
            double s = 0.12 + 0.05 * z;
            List<Vec3> zig = List.of(c.add(-s, s, 0), c.add(s, s, 0), c.add(-s, -s, 0), c.add(s, -s, 0));
            beams(zig, 0.05f, 0xDCE4FF, 0x6A78B8, 26 + z * 6);
        }
        f.sound(() -> SoundEvents.FOX_SLEEP, a, 0.8f, 0.8f);
    }

    // --- the School ---------------------------------------------------------------------------------------------

    /** Chalk Outline: a chalk outline drawn on the floor round where it stands, left a while. */
    private static void chalkOutline(Fx f, Vec3 a, float w) {
        Vec3 g = f.onGround(a).add(0, 0.04, 0);
        double s = Math.max(0.5, w);
        // A body's outline: head, arms out, legs apart.
        List<Vec3> body = List.of(g.add(0, 0, -1.1 * s), g.add(0.3 * s, 0, -0.8 * s), g.add(0.9 * s, 0, -0.5 * s), g.add(0.35 * s, 0, -0.2 * s),
                g.add(0.5 * s, 0, 0.9 * s), g.add(0, 0, 0.3 * s), g.add(-0.5 * s, 0, 0.9 * s), g.add(-0.35 * s, 0, -0.2 * s),
                g.add(-0.9 * s, 0, -0.5 * s), g.add(-0.3 * s, 0, -0.8 * s), g.add(0, 0, -1.1 * s));
        beams(body, 0.06f, 0xF4F4F0, 0xC8C8C0, 120);
        puff(f, g.add(0, 0.2, 0), 0xF4F4F0, 0.6f, 6, 0.4, 0.01);
        f.sound(() -> SoundEvents.SAND_STEP, g, 0.7f, 1.6f);
    }

    /** Fire Drill: the red bell's flash and its ring. */
    private static void fireDrill(Fx f, Vec3 a) {
        WorldFx.flash(a.add(0, 1.2, 0), 1.0f, 0xE03A2A, 8);
        WorldFx.edge(f.onGround(a), 2.0f, 0xE03A2A, 14);
        f.sound(() -> SoundEvents.BELL_BLOCK, a, 1.0f, 1.6f);
    }

    /** Spitball: a wet white wad flicked from the hand, splatting where it lands. */
    private static void spitball(Fx f, Vec3 a, Vec3 from) {
        WorldFx.beam(from, a, 0.04f, 0xF4F4F4, 0xC8D0D0, 4, false);
        for (int i = 0; i < 8; i++) {
            Vec3 m = randomDir().scale(0.12);
            f.level.addParticle(dust(0xF0F2EE, 0.8f), a.x, a.y + 0.4, a.z, m.x, m.y, m.z);
        }
        f.sound(() -> SoundEvents.SLIME_SQUISH_SMALL, a, 0.9f, 1.4f);
    }

    // --- the Library --------------------------------------------------------------------------------------------

    /** Paper Cut: thin shreds of paper slashed off across it, and the slice. */
    private static void paperCut(Fx f, Vec3 a, float w) {
        Vec3 cut = randomDir().multiply(1, 0.4, 1).normalize();
        WorldFx.beam(a.subtract(cut.scale(w + 0.3)), a.add(cut.scale(w + 0.3)), 0.04f, 0xFFFFFF, 0xE8DFC8, 5, false);
        for (int i = 0; i < 8; i++) {
            Vec3 m = cut.scale(jitter(0.2)).add(0, 0.05, 0);
            f.level.addParticle(dust(0xF2EAD6, 0.7f), a.x, a.y, a.z, m.x, m.y, m.z);
        }
        f.sound(() -> SoundEvents.BOOK_PAGE_TURN, a, 0.8f, 1.8f);
        f.sound(() -> SoundEvents.PLAYER_ATTACK_SWEEP, a, 0.3f, 2.0f);
    }

    /** Fine Print: lines of tiny print wound round it, too small to read. */
    private static void finePrint(Fx f, Vec3 a, float w) {
        for (int line = 0; line < 3; line++) {
            double y = -0.4 + line * 0.35, rad = w * 0.8 + 0.1;
            int dashes = 9;
            double turn = RANDOM.nextDouble() * Math.PI * 2;
            for (int k = 0; k < dashes; k++) {
                double a0 = turn + k * Math.PI * 2 / dashes, a1 = a0 + Math.PI / dashes * 0.8;
                Vec3 p0 = a.add(Math.cos(a0) * rad, y, Math.sin(a0) * rad), p1 = a.add(Math.cos(a1) * rad, y, Math.sin(a1) * rad);
                WorldFx.beam(p0, p1, 0.03f, 0x2A2420, ColorMath.mix(0x2A2420, f.primary(), 0.3f), 30, false);
            }
        }
        f.sound(() -> SoundEvents.VILLAGER_WORK_CARTOGRAPHER, a, 0.6f, 1.4f);
    }

    /** Bookmark: a red ribbon standing where you'll come back to, its tassel stirring. */
    private static void bookmark(Fx f, Vec3 a) {
        Vec3 g = f.onGround(a);
        WorldFx.beam(g, g.add(0, 1.6, 0), 0.12f, 0xD0303A, 0x7A1018, 120, false);
        WorldFx.flash(g.add(0, 1.6, 0), 0.3f, 0xFFD27A, 20);
        f.sound(() -> SoundEvents.BOOK_PUT, g, 0.8f, 1.0f);
    }

    // --- shapes -------------------------------------------------------------------------------------------------

    /** A ceiling tile falling flat, from {@code from} to {@code to} over {@code ticks}, then gone in its dust. */
    private static final class Tile extends WorldFx.Shape {
        final Vec3 from, to;
        final int ticks, face, edge;

        Tile(Vec3 from, Vec3 to, int ticks, int face, int edge) {
            super(ticks + 1);
            this.from = from;
            this.to = to;
            this.ticks = ticks;
            this.face = face;
            this.edge = edge;
        }

        @Override
        void render(WorldFx.Draw d, float age, float t) {
            float k = Math.min(1, age / ticks);
            Vec3 c = from.lerp(to, k * k);
            VertexConsumer vc = d.buffer(RelicRenderTypes.WHITE);
            double tilt = 0.25 * Math.sin(age * 0.7);
            double s = 0.5;
            Vec3 x = new Vec3(s, tilt * s, 0), z = new Vec3(0, -tilt * s * 0.5, s);
            List<Vec3> square = List.of(c.add(x).add(z), c.subtract(x).add(z), c.subtract(x).subtract(z), c.add(x).subtract(z), c.add(x).add(z));
            d.ribbon(vc, square, 0.08f, edge, 0.9f, 0, 0);
            d.ribbon(vc, List.of(c.subtract(x), c.add(x)), 0.9f, face, 0.75f, 0, 0);
        }
    }

    /** Runs {@code then} once, {@code ticks} after it was made. */
    private static final class Timed extends WorldFx.Shape {
        final int at;
        final Runnable then;
        boolean done;

        Timed(int ticks, Runnable then) {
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

    // --- Nether/End step 7 --------------------------------------------------------------------------------------

    /** Slag: molten spatter thrown off the hit that runs to the ground and goes dull, with a hiss. */
    private static void slag(Fx f, Vec3 a, float w) {
        Vec3 ground = f.onGround(a);
        WorldFx.groundGlow(ground, 0.8f + w, 0xFF7A1C, 60);
        WorldFx.edge(ground, 0.6f + w, 0x5A2A14, 50);
        puff(f, a, 0xFFA040, 1.1f, 10, 0.4, -0.04);
        for (int i = 0; i < 8; i++) {
            Vec3 m = randomDir().scale(0.18);
            f.level.addParticle(ParticleTypes.LAVA, a.x, a.y, a.z, m.x, Math.abs(m.y) + 0.1, m.z);
        }
        f.level.addParticle(ParticleTypes.LARGE_SMOKE, ground.x, ground.y + 0.2, ground.z, 0, 0.05, 0);
        f.sound(() -> SoundEvents.LAVA_EXTINGUISH, ground, 0.6f, 1.3f);
    }

    /** Staples: four blocky grey staples driven down round its feet, each with a clack, pinning it to the ground. */
    private static void staples(Fx f, Vec3 a, float w) {
        Vec3 ground = f.onGround(a);
        double r = 0.35 + w * 0.6;
        for (int i = 0; i < 4; i++) {
            double ang = i * Math.PI / 2 + Math.PI / 4;
            Vec3 c = ground.add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            Vec3 side = new Vec3(-Math.sin(ang), 0, Math.cos(ang)).scale(0.22);
            Vec3 l = c.add(side), rr = c.subtract(side);
            WorldFx.beam(l, l.add(0, 0.45, 0), 0.08f, 0xC9CED6, 0x6E7480, 50, false);
            WorldFx.beam(rr, rr.add(0, 0.45, 0), 0.08f, 0xC9CED6, 0x6E7480, 50, false);
            WorldFx.beam(l.add(0, 0.45, 0), rr.add(0, 0.45, 0), 0.08f, 0xE4E8EE, 0x6E7480, 50, false);
            puff(f, c, 0x9AA0AA, 0.6f, 3, 0.15, 0.02);
        }
        f.sound(() -> SoundEvents.CHAIN_PLACE, ground, 0.8f, 1.5f);
        f.sound(() -> SoundEvents.ANVIL_LAND, ground, 0.25f, 1.9f);
    }
}

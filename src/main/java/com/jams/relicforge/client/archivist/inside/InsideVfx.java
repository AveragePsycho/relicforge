package com.jams.relicforge.client.archivist.inside;

import com.jams.relicforge.archivist.inside.InsideBlocks;
import com.jams.relicforge.archivist.inside.InsideCues;
import com.jams.relicforge.archivist.inside.InsideFxPacket;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.RegistryObject;
import team.lodestar.lodestone.registry.common.particle.LodestoneParticleRegistry;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.SimpleParticleOptions;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.color.ColorParticleData;
import team.lodestar.lodestone.systems.particle.data.spin.SpinParticleData;
import team.lodestar.lodestone.systems.particle.render_types.LodestoneWorldParticleRenderType;
import team.lodestar.lodestone.systems.particle.world.behaviors.components.DirectionalBehaviorComponent;
import team.lodestar.lodestone.systems.particle.world.behaviors.components.SparkBehaviorComponent;
import team.lodestar.lodestone.systems.particle.world.options.LodestoneTerrainParticleOptions;
import team.lodestar.lodestone.systems.particle.world.type.LodestoneWorldParticleType;

/**
 * The inside of the Archivist, drawn with Lodestone: one named recipe per {@link InsideCues} cue. The Font is white-gold
 * light, the Blight dark violet and sculk, gold cells wax-gold, ring three's cells ink. Counts are kept small (these fire
 * often) and thinned by the vfx density and the vanilla Particles setting ({@link ClientConfig#particles}). Every particle
 * is force-spawned so the far sights (a lit pad, the Page-turn, the Gaze) show past vanilla's 32 blocks; the server
 * already chose who sees what.
 */
public final class InsideVfx {
    private InsideVfx() {}

    static final RandomSource R = RandomSource.create();

    // ---- palette ----------------------------------------------------------------------------------------------------
    static final int FONT = 0xFFF8E6, FONT_GOLD = 0xFFD98A, FONT_DEEP = 0xF0A93C, WAX = 0xF6C35A, WAX_DEEP = 0xB06A1E,
            BLIGHT = 0x9B5CFF, BLIGHT_DEEP = 0x2A0F4A, SCULK = 0x2FC9D8, BLUE = 0x2E9CFF, INK = 0x120C1C, ASH = 0xD2CBBE,
            EMBER = 0xFF7A2A, EMBER_DEEP = 0xA8261A, BLOOD = 0xC0283A, SKY = 0xBFE0FF, PAGE = 0xF1E6C8, STEEL = 0x6F8CFF;

    // ---- the entry point --------------------------------------------------------------------------------------------

    public static void play(InsideFxPacket m) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 a = new Vec3(m.x(), m.y(), m.z());
        float[] p = m.pts();
        Vec3 b = p.length >= 3 ? a.add(p[0], p[1], p[2]) : a;
        float x = m.a(), y = m.b();
        int c = m.c();
        switch (m.cue()) {
            case InsideCues.POUR_BEAM -> pourBeam(level, a, b);
            case InsideCues.POUR_BURST -> pourBurst(level, a, x, c);
            case InsideCues.SPLASH -> splash(level, a, x);
            case InsideCues.WELL -> well(level, a, x);
            case InsideCues.PAD_STAND -> padStand(level, a, x);
            case InsideCues.PAD_LIGHT -> padLight(level, a);
            case InsideCues.INDEX_TRAIL -> indexTrail(level, a, b, c);
            case InsideCues.PAGE_WALL -> pageWall(level, a, x, y);
            case InsideCues.LIFT_GATHER -> liftGather(level, a, x, y);
            case InsideCues.LIFT_RIDER -> liftRider(level, a);
            case InsideCues.GAZE -> gaze(level, a, x);
            case InsideCues.SWALLOWED -> swallowed(level, a);
            case InsideCues.FEVER_RISING -> feverRising(level, a);
            case InsideCues.FEVER_SURGE -> feverSurge(level, a, c == 1);
            case InsideCues.FEVER_SHIELD -> feverShield(level, a, x, y);
            case InsideCues.BOARD_CALL -> boardCall(level, a);
            case InsideCues.BOARD_RING -> boardRing(level, a, x, y);
            case InsideCues.LANCE -> lance(level, a, b);
            case InsideCues.RECALL -> recall(level, a);
            case InsideCues.FINALE -> finale(level, a);
            case InsideCues.CELL_SPAWN -> cellSpawn(level, a, x, y, c);
            case InsideCues.CELL_GILD -> cellGild(level, a, x, y);
            case InsideCues.CELL_CRUMBLE -> cellCrumble(level, a, x, y, c == 1);
            case InsideCues.CELL_WEAK -> cellWeak(level, a, x, y);
            case InsideCues.CELL_DRINK -> cellDrink(level, a, x);
            case InsideCues.INK_SPLASH -> inkSplash(level, a, x, y);
            case InsideCues.INK_TRAIL -> inkTrail(level, a);
            case InsideCues.INK_ERASE -> inkErase(level, a);
            case InsideCues.INK_DEATH -> inkDeath(level, a, x, c == 1);
            case InsideCues.ENGULF -> engulf(level, a);
            case InsideCues.CENSOR_EDGE -> censorEdge(level, a, x);
            case InsideCues.CENSOR_DEATH -> censorDeath(level, a, x);
            case InsideCues.NET_BURST -> netBurst(level, a, x, c == 1);
            case InsideCues.NET_HOLD -> netHold(level, a, x, y, c == 1);
            case InsideCues.MENDER -> mender(level, a, c == 1);
            case InsideCues.HEART_SHED -> heartShed(level, a, c == 1);
            case InsideCues.HEART_ROUSE -> heartRouse(level, a);
            case InsideCues.HEART_DUST -> heartDust(level, a, x, state(c));
            case InsideCues.HEART_STUN -> heartStun(level, a);
            case InsideCues.HEART_LAND -> heartLand(level, a, x);
            case InsideCues.HEART_WALL -> heartWall(level, a);
            case InsideCues.HEART_SLAM -> heartSlam(level, a, x, state(c));
            case InsideCues.HEART_SQUEEZE -> heartSqueeze(level, a);
            case InsideCues.HEART_BURST_UP -> heartBurstUp(level, a);
            case InsideCues.HEART_BURST_RING -> heartBurstRing(level, a, x, (int) y);
            case InsideCues.TENDRIL_SWEEP_TELL -> tendrilSweepTell(level, a, p);
            case InsideCues.TENDRIL_TELL -> tendrilTell(level, a, x, y);
            case InsideCues.TENDRIL_SLAM -> tendrilSlam(level, a, state(c));
            case InsideCues.TENDRIL_DEATH -> tendrilDeath(level, a);
            // ring three's seeded ground
            case InsideCues.THREE_INK -> threeInk(level, a, b, c == 1);
            case InsideCues.THREE_BLOT -> threeBlot(level, a, b, c == 1);
            case InsideCues.THREE_FOLD -> threeFold(level, a, b, c);
            case InsideCues.THREE_GATE -> threeGate(level, a, b);
            // ring two, the Stacks' ground
            case InsideCues.BOOK_LIFT -> bookLift(level, a, x, y, c == 1);
            case InsideCues.STACK_CREAK -> stackCreak(level, a, x, y);
            case InsideCues.STACK_FALL -> stackFall(level, a, b, c);
            case InsideCues.RESHELVE -> reshelve(level, a, b);
            case InsideCues.READING_WAKE -> readingWake(level, a, x);
            case InsideCues.MARK_HINT -> markHint(level, a, c, x > 0.5f);
            case InsideCues.SHELF_PULL -> shelfPull(level, a, b);
            case InsideCues.INDEX_PATH -> indexPath(level, a, p, c);
            // ring one's obstacles (the flesh ring)
            case InsideCues.GATE_BEAT -> gateBeat(level, a, x, c == 1);
            case InsideCues.CRUST_BURN -> crustBurn(level, a, x, c == 1);
            case InsideCues.CYST_BURST -> cystBurst(level, a, x);
            case InsideCues.CANAL_FLOW -> canalFlow(level, a, c == 1 ? -1 : 1);
            // the guardians (G6A): their shared wake and fall here, each one's own cues in its own file
            case InsideCues.GUARD_WAKE -> guardWake(level, a, x, c);
            case InsideCues.GUARD_FALL -> guardFall(level, a, x, c);
            case InsideCues.GUARD_HELD -> guardHeld(level, a);
            default -> {
                if (m.cue() >= InsideCues.PHAGOCYTE_CUES && m.cue() < InsideCues.CURATOR_CUES) PhagocyteVfx.play(level, m.cue(), a, b, p, x, y, c);
                else if (m.cue() >= InsideCues.CURATOR_CUES && m.cue() < InsideCues.SCRIVENER_CUES) CuratorVfx.play(level, m.cue(), a, b, p, x, y, c);
                else if (m.cue() >= InsideCues.SCRIVENER_CUES && m.cue() < InsideCues.SCRIVENER_CUES + 20) ScrivenerVfx.play(level, m.cue(), a, b, p, x, y, c);
                else if (m.cue() >= InsideCues.HEART_CUES && m.cue() < InsideCues.HEART_CUES + 30) HeartVfx.play(level, m.cue(), a, b, p, x, y, c);
            }
        }
    }

    // ---- the Font ---------------------------------------------------------------------------------------------------

    /** A bright white-gold stream of soft motes flowing hand to target, a wisp trail hanging behind, flaring where it lands. */
    static void pourBeam(Level level, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 dir = d.scale(1 / len);
        int k = n(Math.min(24, 4 + (int) (len * 1.5)));
        for (int i = 0; i < k; i++) {
            double t = (i + R.nextDouble()) / k;
            Vec3 at = from.add(d.scale(t)).add(jitter(0.04), jitter(0.04), jitter(0.04));
            mote(FONT, FONT_GOLD, 0.16f + R.nextFloat() * 0.1f, 6).setMotion(dir.scale(0.12)).spawn(level, at.x, at.y, at.z);
            if ((i & 1) == 0) {
                // the trail: slower, fainter, lingering where the stream passed
                mote(FONT_GOLD, FONT_DEEP, 0.09f, 16).setTransparencyData(fade(0.5f))
                        .setMotion(jitter(0.01), 0.01, jitter(0.01)).spawn(level, at.x, at.y, at.z);
            }
        }
        if (R.nextInt(2) == 0) flare(FONT, FONT_GOLD, 0.5f + R.nextFloat() * 0.2f, 5).spawn(level, to.x, to.y, to.z);
        for (int i = 0; i < n(2); i++) {
            Vec3 v = randomDir().subtract(dir).normalize().scale(0.12 + R.nextDouble() * 0.1);
            spark(FONT, FONT_GOLD, 0.5f, 0.08f, 6).setMotion(v).spawn(level, to.x, to.y, to.z);
        }
    }

    /** A poured feature gives: a flare, a ring on the floor, sparks and rising motes in the event's own colours. */
    static void pourBurst(Level level, Vec3 at, float radius, int kind) {
        int hi, lo;
        switch (kind) {
            case InsideCues.BATTERY -> { hi = FONT_GOLD; lo = FONT_DEEP; }
            case InsideCues.SPAWNER -> { hi = WAX; lo = WAX_DEEP; }
            case InsideCues.EYE -> { hi = FONT; lo = SKY; }
            case InsideCues.INDEX -> { hi = FONT; lo = STEEL; }
            case InsideCues.SEAL -> { hi = WAX; lo = EMBER_DEEP; }
            default -> { hi = FONT; lo = FONT_GOLD; }
        }
        double r = Math.max(1.5, Math.min(radius, 10));
        boolean eye = kind == InsideCues.EYE;
        flare(hi, lo, eye ? 3.5f : 1.6f, eye ? 22 : 14).spawn(level, at.x, at.y + 0.5, at.z);
        mote(hi, lo, eye ? 2.4f : 1.2f, 18).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y + 0.5, at.z);
        ring(hi, (float) r * 1.2f, 18).spawn(level, at.x, at.y + 0.05, at.z);
        if (kind == InsideCues.SPAWNER) {
            // the blight purged first: dark smoke driven off, then the wax-gold
            for (int i = 0; i < n(8); i++) {
                Vec3 o = randomDir().scale(1.2);
                smoke(BLIGHT_DEEP, 0.9f, 0.55f, 26).setMotion(o.x * 0.06, 0.05 + R.nextDouble() * 0.04, o.z * 0.06)
                        .spawn(level, at.x + o.x, at.y + 1.5 + o.y * 0.6, at.z + o.z);
            }
        }
        for (int i = 0; i < n(eye ? 26 : 16); i++) {
            Vec3 v = upward(0.6).scale(0.25 + R.nextDouble() * 0.3);
            spark(hi, lo, 0.9f, 0.12f, 12 + R.nextInt(6)).setMotion(v).spawn(level, at.x, at.y + 0.6, at.z);
        }
        int motes = n(eye ? 36 : 20);
        for (int i = 0; i < motes; i++) {
            double ang = R.nextDouble() * Math.PI * 2, rr = r * (0.3 + 0.7 * R.nextDouble());
            mote(hi, lo, 0.3f + R.nextFloat() * 0.2f, 30).setMotion(0, 0.05 + R.nextDouble() * 0.08, 0)
                    .spawn(level, at.x + Math.cos(ang) * rr, at.y + 0.3 + R.nextDouble(), at.z + Math.sin(ang) * rr);
        }
        for (int i = 0; i < n(8); i++) {
            glint(FONT, hi, 0.25f, 18).spawn(level, at.x + jitter(r * 0.6), at.y + 0.5 + R.nextDouble() * 2.5, at.z + jitter(r * 0.6));
        }
    }

    /** Font washing over someone: motes rain from above their head and run off them in a soft ring. */
    static void splash(Level level, Vec3 at, float h) {
        for (int i = 0; i < n(16); i++) {
            Vec3 o = new Vec3(jitter(0.5), h + 0.4 + R.nextDouble() * 0.4, jitter(0.5));
            mote(FONT, FONT_GOLD, 0.22f, 18).setGravityStrength(0.5f).setMotion(o.x * 0.08, 0.05, o.z * 0.08)
                    .spawn(level, at.x + o.x, at.y + o.y, at.z + o.z);
        }
        ring(FONT_GOLD, 1.4f, 12).spawn(level, at.x, at.y + 0.05, at.z);
        for (int i = 0; i < n(6); i++) {
            double ang = R.nextDouble() * Math.PI * 2;
            spark(FONT, FONT_GOLD, 0.5f, 0.08f, 8).setMotion(Math.cos(ang) * 0.25, 0.08, Math.sin(ang) * 0.25)
                    .spawn(level, at.x, at.y + 0.2, at.z);
        }
    }

    /** Drinking from a well: motes drawn up and in from the water round the drinker's feet. */
    static void well(Level level, Vec3 at, float h) {
        for (int i = 0; i < n(6); i++) {
            double ang = R.nextDouble() * Math.PI * 2, r = 0.7 + R.nextDouble() * 0.4;
            double ox = Math.cos(ang) * r, oz = Math.sin(ang) * r;
            mote(FONT_GOLD, FONT, 0.2f, 18).setMotion(-ox * 0.035, 0.05 + R.nextDouble() * 0.03, -oz * 0.035)
                    .spawn(level, at.x + ox, at.y + 0.2, at.z + oz);
        }
    }

    /** Standing on a lit pad: a spiral of light climbing round the stander, a soft ring at their feet. */
    static void padStand(Level level, Vec3 at, float h) {
        double a0 = R.nextDouble() * Math.PI * 2;
        int k = n(10);
        for (int i = 0; i < k; i++) {
            double ang = a0 + i * Math.PI * 2 / Math.max(1, k);
            mote(FONT, FONT_GOLD, 0.24f, 22).setMotion(-Math.sin(ang) * 0.04, 0.1 + R.nextDouble() * 0.04, Math.cos(ang) * 0.04)
                    .spawn(level, at.x + Math.cos(ang) * 0.7, at.y + 0.1 + R.nextDouble() * 0.4, at.z + Math.sin(ang) * 0.7);
        }
        ring(FONT_GOLD, 1.0f, 12).spawn(level, at.x, at.y + 0.05, at.z);
    }

    /** A lit pad from afar: a slow column of motes, and a faint broad shimmer behind them. */
    static void padLight(Level level, Vec3 at) {
        for (int i = 0; i < n(9); i++) {
            mote(FONT, FONT_GOLD, 0.3f + R.nextFloat() * 0.15f, 30).setMotion(0, 0.05, 0)
                    .spawn(level, at.x + jitter(0.6), at.y - 1 + R.nextDouble() * 12, at.z + jitter(0.6));
        }
        for (int i = 0; i < 2; i++) {
            mote(FONT_GOLD, FONT_DEEP, 1.4f, 24).setTransparencyData(fade(0.18f)).setMotion(0, 0.03, 0)
                    .spawn(level, at.x, at.y + R.nextDouble() * 10, at.z);
        }
    }

    /** A lit index's trail along the floor to its eye: every fifth mote of a two-block chain, drifting on toward it. */
    static void indexTrail(Level level, Vec3 from, Vec3 to, int phase) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 dir = d.scale(1 / len);
        for (int k = 0; k * 2 <= len; k++) {
            if ((k + phase) % 5 != 0) continue;
            Vec3 at = from.add(dir.scale(k * 2));
            mote(FONT, STEEL, 0.28f, 16).setMotion(dir.scale(0.08)).spawn(level, at.x, at.y, at.z);
            if (R.nextInt(2) == 0) glint(FONT, FONT_GOLD, 0.14f, 12).spawn(level, at.x + jitter(0.15), at.y + 0.1, at.z + jitter(0.15));
        }
    }

    // ---- the rings' dangers -----------------------------------------------------------------------------------------

    /** The Page-turn's edge sweeping the ring: a wall of parchment light, letters peeling off it, streaks raking down. */
    static void pageWall(Level level, Vec3 at, float hh, float hw) {
        for (int i = 0; i < n(16); i++) {
            mote(FONT, PAGE, 0.35f + R.nextFloat() * 0.3f, 10).setMotion(jitter(0.05), -0.04, 0)
                    .spawn(level, at.x + jitter(0.3), at.y + jitter(hh), at.z + jitter(hw));
        }
        for (int i = 0; i < n(4); i++) {
            WorldParticleBuilder g = glyph(PAGE, FONT_DEEP, 0.3f, 18);
            g.setMotion(jitter(0.12), 0.02, jitter(0.04)).spawn(level, at.x + jitter(0.4), at.y + jitter(hh), at.z + jitter(hw));
        }
        for (int i = 0; i < n(3); i++) {
            spark(FONT, PAGE, 1.6f, 0.1f, 8).setMotion(0, -0.6, 0).spawn(level, at.x + jitter(0.2), at.y + hh * R.nextDouble(), at.z + jitter(hw));
        }
    }

    /** A lift gathering: a turning ring of motes round the eye, a soft ring beneath, and a column shimmering up. */
    static void liftGather(Level level, Vec3 at, float r, float phase) {
        for (int k = 0; k < 8; k++) {
            if (ClientConfig.particles(1, R) == 0) continue;
            double ang = phase + k * Math.PI / 4;
            mote(FONT, FONT_GOLD, 0.32f, 14).setMotion(-Math.sin(ang) * 0.05, 0.04, Math.cos(ang) * 0.05)
                    .spawn(level, at.x + Math.cos(ang) * r, at.y, at.z + Math.sin(ang) * r);
        }
        ring(FONT_GOLD, r * 1.05f, 8).setTransparencyData(fade(0.35f)).spawn(level, at.x, at.y - 0.25, at.z);
        for (int i = 0; i < n(6); i++) {
            mote(FONT, SKY, 0.28f, 22).setMotion(0, 0.16 + R.nextDouble() * 0.06, 0)
                    .spawn(level, at.x + jitter(1), at.y + 1 + R.nextDouble() * 18, at.z + jitter(1));
        }
        mote(FONT_GOLD, FONT_DEEP, 1.6f, 14).setTransparencyData(fade(0.15f)).setMotion(0, 0.2, 0)
                .spawn(level, at.x, at.y + 2 + R.nextDouble() * 14, at.z);
    }

    /** A lift rider trails soft light from their feet. */
    static void liftRider(Level level, Vec3 at) {
        for (int i = 0; i < n(2); i++) {
            mote(FONT, FONT_GOLD, 0.22f, 16).setMotion(jitter(0.01), -0.03, jitter(0.01))
                    .spawn(level, at.x + jitter(0.4), at.y + R.nextDouble() * 0.4, at.z + jitter(0.4));
        }
    }

    /** The Gaze: searing light falling in a column, embers licking up off the floor, its edge burning in a ring. */
    static void gaze(Level level, Vec3 at, float r) {
        for (int i = 0; i < n(10); i++) {
            double ang = R.nextDouble() * Math.PI * 2, rr = r * 0.6 * Math.sqrt(R.nextDouble());
            mote(FONT, EMBER, 0.4f + R.nextFloat() * 0.2f, 16).setMotion(0, -0.3, 0)
                    .spawn(level, at.x + Math.cos(ang) * rr, at.y + 2 + R.nextDouble() * 20, at.z + Math.sin(ang) * rr);
        }
        for (int i = 0; i < n(5); i++) {
            double ang = R.nextDouble() * Math.PI * 2, rr = r * 0.6 * Math.sqrt(R.nextDouble());
            sprite(ModParticles.FLAME, EMBER, EMBER_DEEP, 0.35f, 12).setMotion(0, 0.06 + R.nextDouble() * 0.04, 0)
                    .spawn(level, at.x + Math.cos(ang) * rr, at.y, at.z + Math.sin(ang) * rr);
        }
        ring(EMBER, r, 6).setTransparencyData(fade(0.6f)).spawn(level, at.x, at.y + 0.02, at.z);
        if (R.nextInt(2) == 0) spark(FONT, EMBER, 0.8f, 0.1f, 8).setMotion(upward(1).scale(0.3)).spawn(level, at.x + jitter(r * 0.4), at.y, at.z + jitter(r * 0.4));
    }

    /** Swallowed by a rift and spat back: a gulp of violet smoke, sculk motes swirling up, a dark ring. */
    static void swallowed(Level level, Vec3 at) {
        for (int i = 0; i < n(12); i++) {
            Vec3 o = randomDir().scale(0.6);
            smoke(BLIGHT_DEEP, 1.0f, 0.6f, 30).setMotion(o.x * 0.08, 0.03, o.z * 0.08).spawn(level, at.x + o.x, at.y + 0.5 + o.y, at.z + o.z);
        }
        for (int i = 0; i < n(10); i++) {
            double ang = R.nextDouble() * Math.PI * 2;
            mote(SCULK, BLIGHT, 0.25f, 24).setMotion(-Math.sin(ang) * 0.06, 0.08, Math.cos(ang) * 0.06)
                    .spawn(level, at.x + Math.cos(ang) * 0.6, at.y + 0.3, at.z + Math.sin(ang) * 0.6);
        }
        ring(BLIGHT, 1.6f, 16).spawn(level, at.x, at.y + 0.05, at.z);
    }

    /** The fever rising: flecks of ash drifting in the heat, and a faint ember shimmer. */
    static void feverRising(Level level, Vec3 at) {
        for (int i = 0; i < n(5); i++) {
            mote(ASH, EMBER, 0.1f, 30).setMotion(jitter(0.02), 0.02 + R.nextDouble() * 0.02, jitter(0.02))
                    .spawn(level, at.x + jitter(3), at.y + 1 + jitter(1.5), at.z + jitter(3));
        }
        mote(EMBER, EMBER_DEEP, 1.2f, 20).setTransparencyData(fade(0.12f)).setMotion(0, 0.03, 0)
                .spawn(level, at.x + jitter(1.5), at.y + 0.3, at.z + jitter(1.5));
    }

    /** The fever's surge: flame licking up round the player, or (shielded) the battery's light crackling it away. */
    static void feverSurge(Level level, Vec3 at, boolean shielded) {
        if (shielded) {
            for (int i = 0; i < n(3); i++) {
                spark(SKY, FONT_GOLD, 0.6f, 0.08f, 6).setMotion(randomDir().scale(0.2))
                        .spawn(level, at.x + jitter(2), at.y + 0.4 + R.nextDouble() * 0.6, at.z + jitter(2));
            }
            return;
        }
        for (int i = 0; i < n(5); i++) {
            sprite(ModParticles.FLAME, EMBER, EMBER_DEEP, 0.28f, 14).setMotion(jitter(0.01), 0.07 + R.nextDouble() * 0.05, jitter(0.01))
                    .spawn(level, at.x + jitter(2), at.y + 0.2, at.z + jitter(2));
        }
        spark(FONT_GOLD, EMBER, 0.6f, 0.08f, 8).setMotion(upward(1.5).scale(0.25)).spawn(level, at.x + jitter(2), at.y + 0.3, at.z + jitter(2));
    }

    /** A lit battery's shield against the fever: a ring of motes on the ground at its reach. */
    static void feverShield(Level level, Vec3 at, float r, float phase) {
        int k = 32;
        for (int i = 0; i < k; i++) {
            if (ClientConfig.particles(1, R) == 0 || (i & 1) == 1 && R.nextInt(3) == 0) continue;
            double ang = Math.PI * 2 * (i + phase * 0.5) / k;
            double x = at.x + Math.cos(ang) * r, z = at.z + Math.sin(ang) * r;
            double y = groundY(level, x, at.y + 3, z, at.y) + 1.2;
            mote(FONT_GOLD, FONT, 0.26f, 16).setMotion(0, 0.012, 0).spawn(level, x, y, z);
        }
    }

    // ---- boarding ---------------------------------------------------------------------------------------------------

    /** The call to the Archivist: a flare, a spiral of light climbing, sparks thrown high. */
    static void boardCall(Level level, Vec3 at) {
        flare(FONT, FONT_GOLD, 1.8f, 16).spawn(level, at.x, at.y + 1, at.z);
        ring(FONT_GOLD, 2.2f, 20).spawn(level, at.x, at.y + 0.05, at.z);
        int k = n(20);
        for (int i = 0; i < k; i++) {
            double ang = i * 2.39996;
            mote(FONT, FONT_GOLD, 0.3f, 30).setMotion(-Math.sin(ang) * 0.06, 0.15 + R.nextDouble() * 0.1, Math.cos(ang) * 0.06)
                    .spawn(level, at.x + Math.cos(ang) * 0.6, at.y + 0.2, at.z + Math.sin(ang) * 0.6);
        }
        for (int i = 0; i < n(10); i++) spark(FONT, FONT_GOLD, 1.2f, 0.12f, 14).setMotion(upward(2).scale(0.5)).spawn(level, at.x, at.y + 0.3, at.z);
    }

    /** The ring round a core the Archivist reaches for: motes stepping up off its rim, turning. */
    static void boardRing(Level level, Vec3 at, float r, float phase) {
        int k = Math.min(64, Math.max(24, (int) (r * 5)));
        for (int i = 0; i < k; i++) {
            if (ClientConfig.particles(1, R) == 0) continue;
            double ang = phase + i * Math.PI * 2 / k;
            mote(FONT, FONT_GOLD, 0.3f, 12).setMotion(0, 0.08, 0).spawn(level, at.x + Math.cos(ang) * r, at.y, at.z + Math.sin(ang) * r);
        }
    }

    // ---- the Heart --------------------------------------------------------------------------------------------------

    /** A Font lance: a dense core of light, sparks streaking along it, a blinding flare where it strikes. */
    static void lance(Level level, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double len = d.length();
        if (len < 1e-3) return;
        Vec3 dir = d.scale(1 / len);
        int k = n(Math.min(40, Math.max(10, (int) (len * 1.5))));
        for (int i = 0; i <= k; i++) {
            Vec3 at = from.add(d.scale(i / (double) Math.max(1, k))).add(jitter(0.06), jitter(0.06), jitter(0.06));
            mote(FONT, FONT_GOLD, 0.45f, 10).setMotion(dir.scale(0.05)).spawn(level, at.x, at.y, at.z);
        }
        for (int i = 0; i < n(8); i++) {
            Vec3 at = from.add(d.scale(R.nextDouble()));
            spark(FONT, FONT_GOLD, 2.2f, 0.16f, 8).setMotion(dir.scale(0.9)).spawn(level, at.x, at.y, at.z);
        }
        flare(FONT, FONT_GOLD, 1.4f, 10).spawn(level, from.x, from.y, from.z);
        flare(FONT, FONT_GOLD, 3.2f, 10).spawn(level, to.x, to.y, to.z);
        for (int i = 0; i < n(12); i++) spark(FONT, FONT_DEEP, 1.0f, 0.12f, 10).setMotion(randomDir().scale(0.45)).spawn(level, to.x, to.y, to.z);
        for (int i = 0; i < n(8); i++) mote(FONT_GOLD, FONT_DEEP, 0.4f, 18).setMotion(randomDir().scale(0.12)).spawn(level, to.x, to.y, to.z);
    }

    /** The Recall: light drawn in from all round the hall into the Heart's middle, flaring as it arrives. */
    static void recall(Level level, Vec3 c) {
        Vec3 mid = c.add(0, 4, 0);
        for (int i = 0; i < n(80); i++) {
            Vec3 o = randomDir().scale(8 + R.nextDouble() * 5);
            int life = 18 + R.nextInt(8);
            mote(FONT, FONT_GOLD, 0.35f + R.nextFloat() * 0.2f, life).setMotion(o.scale(-1.0 / life))
                    .spawn(level, mid.x + o.x, mid.y + o.y, mid.z + o.z);
        }
        for (int i = 0; i < n(20); i++) glint(FONT, FONT_GOLD, 0.3f, 24).spawn(level, mid.x + jitter(6), mid.y + jitter(6), mid.z + jitter(6));
        flare(FONT, FONT_GOLD, 4.5f, 26).spawn(level, mid.x, mid.y, mid.z);
        flare(FONT, SKY, 2.5f, 16).spawn(level, c.x, c.y + 2, c.z);
    }

    /** The Heart breaks: a blinding white-gold flare, sparks flung across the hall, the blight venting as dark smoke. */
    static void finale(Level level, Vec3 c) {
        flare(FONT, FONT_GOLD, 7f, 30).spawn(level, c.x, c.y, c.z);
        mote(FONT, FONT_DEEP, 5f, 30).setTransparencyData(fade(0.5f)).spawn(level, c.x, c.y, c.z);
        ring(FONT_GOLD, 14f, 30).spawn(level, c.x, c.y - 1.5, c.z);
        for (int i = 0; i < n(50); i++) spark(FONT, FONT_GOLD, 3f, 0.22f, 20 + R.nextInt(10)).setMotion(randomDir().scale(0.8 + R.nextDouble() * 0.6)).spawn(level, c.x, c.y, c.z);
        for (int i = 0; i < n(36); i++) mote(FONT, FONT_GOLD, 0.5f, 40).setMotion(randomDir().scale(0.3)).spawn(level, c.x, c.y, c.z);
        for (int i = 0; i < n(18); i++) {
            Vec3 o = randomDir();
            smoke(BLIGHT_DEEP, 2.2f, 0.6f, 50).setMotion(o.scale(0.18)).spawn(level, c.x + o.x * 2, c.y + o.y * 2, c.z + o.z * 2);
        }
    }

    /** The Heart's plating comes away: wax-gold chunks flung out, sparks, a flare of gold. */
    static void heartShed(Level level, Vec3 at, boolean big) {
        BlockState gold = Blocks.GOLD_BLOCK.defaultBlockState(), raw = Blocks.RAW_GOLD_BLOCK.defaultBlockState();
        for (int i = 0; i < n(big ? 26 : 20); i++) {
            Vec3 v = upward(0.4).scale(0.25 + R.nextDouble() * 0.25);
            terrain(gold, 0.18f + R.nextFloat() * 0.12f, 30 + R.nextInt(15)).setMotion(v).spawn(level, at.x + jitter(1.2), at.y + jitter(1.2), at.z + jitter(1.2));
        }
        if (big) {
            for (int i = 0; i < n(12); i++) {
                Vec3 v = upward(0.3).scale(0.2 + R.nextDouble() * 0.2);
                terrain(raw, 0.22f, 30 + R.nextInt(15)).setMotion(v).spawn(level, at.x + jitter(1.2), at.y + jitter(1.5), at.z + jitter(1.2));
            }
        }
        flare(WAX, WAX_DEEP, big ? 2.6f : 1.8f, 14).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(14); i++) spark(WAX, WAX_DEEP, 1.0f, 0.12f, 12).setMotion(randomDir().scale(0.4)).spawn(level, at.x, at.y, at.z);
    }

    /** The Heart rises for its last stand: sculk light erupting, dark smoke rolling out, a violet ring on the floor. */
    static void heartRouse(Level level, Vec3 at) {
        for (int i = 0; i < n(30); i++) {
            mote(SCULK, BLIGHT, 0.4f, 30).setMotion(jitter(0.08), 0.15 + R.nextDouble() * 0.2, jitter(0.08))
                    .spawn(level, at.x + jitter(1.5), at.y + jitter(2), at.z + jitter(1.5));
        }
        for (int i = 0; i < n(12); i++) {
            Vec3 o = randomDir();
            smoke(BLIGHT_DEEP, 1.8f, 0.6f, 40).setMotion(o.x * 0.12, 0.04, o.z * 0.12).spawn(level, at.x + o.x, at.y - 2, at.z + o.z);
        }
        for (int i = 0; i < n(12); i++) spark(BLIGHT, SCULK, 1.6f, 0.14f, 14).setMotion(upward(1).scale(0.6)).spawn(level, at.x, at.y, at.z);
        ring(BLIGHT, 8f, 26).spawn(level, at.x, at.y - 2.9, at.z);
        flare(SCULK, BLIGHT, 3f, 18).spawn(level, at.x, at.y, at.z);
    }

    /** The Heart's feet churn the floor: chips of it kicked up, a little dust. */
    static void heartDust(Level level, Vec3 at, float spread, BlockState under) {
        for (int i = 0; i < n(8); i++) {
            terrain(under, 0.12f + R.nextFloat() * 0.08f, 18 + R.nextInt(10)).setMotion(jitter(0.12), 0.15 + R.nextDouble() * 0.15, jitter(0.12))
                    .spawn(level, at.x + jitter(spread), at.y, at.z + jitter(spread));
        }
        for (int i = 0; i < n(2); i++) smoke(ASH, 1.0f, 0.3f, 24).setMotion(jitter(0.03), 0.02, jitter(0.03)).spawn(level, at.x + jitter(spread), at.y + 0.2, at.z + jitter(spread));
    }

    /** The Heart reels: sculk stars circling over its head. */
    static void heartStun(Level level, Vec3 at) {
        double a0 = R.nextDouble() * Math.PI * 2;
        for (int i = 0; i < 4; i++) {
            double ang = a0 + i * Math.PI / 2;
            sprite(LodestoneParticleRegistry.STAR_PARTICLE, SCULK, FONT, 0.3f, 18).setSpinData(SpinParticleData.create(0.3f).randomSpinOffset(R).build())
                    .setMotion(-Math.sin(ang) * 0.08, 0.01, Math.cos(ang) * 0.08)
                    .spawn(level, at.x + Math.cos(ang) * 0.9, at.y, at.z + Math.sin(ang) * 0.9);
        }
    }

    /** The Heart lands: a flare, a shock ring racing out to its reach, gold chunks kicked out from under it. */
    static void heartLand(Level level, Vec3 at, float r) {
        flare(WAX, WAX_DEEP, 3f, 14).spawn(level, at.x, at.y + 1, at.z);
        ring(FONT_GOLD, r, 14).spawn(level, at.x, at.y + 0.1, at.z);
        ring(WAX, r * 0.6f, 18).spawn(level, at.x, at.y + 0.12, at.z);
        shockChunks(level, at, r * 0.5, Blocks.GOLD_BLOCK.defaultBlockState(), 24);
        for (int i = 0; i < n(16); i++) {
            double ang = R.nextDouble() * Math.PI * 2;
            spark(WAX, WAX_DEEP, 1.4f, 0.14f, 12).setMotion(Math.cos(ang) * 0.6, 0.05, Math.sin(ang) * 0.6).spawn(level, at.x, at.y + 0.3, at.z);
        }
        for (int i = 0; i < n(8); i++) smoke(ASH, 1.8f, 0.35f, 30).setMotion(randomDir().scale(0.08)).spawn(level, at.x + jitter(1.5), at.y + 0.5, at.z + jitter(1.5));
    }

    /** The Heart into a wall: its plating shatters where it struck. */
    static void heartWall(Level level, Vec3 at) {
        BlockState gold = Blocks.GOLD_BLOCK.defaultBlockState();
        for (int i = 0; i < n(24); i++) {
            terrain(gold, 0.2f, 30).setMotion(randomDir().scale(0.3)).spawn(level, at.x + jitter(0.6), at.y + jitter(1.5), at.z + jitter(0.6));
        }
        flare(FONT_GOLD, WAX_DEEP, 2.4f, 12).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(14); i++) spark(WAX, EMBER, 1.0f, 0.12f, 10).setMotion(randomDir().scale(0.5)).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(6); i++) smoke(ASH, 1.4f, 0.35f, 26).setMotion(randomDir().scale(0.06)).spawn(level, at.x, at.y, at.z);
    }

    /** The Heart's slam: a crack in the floor, two shock rings, the floor thrown up across its reach. */
    static void heartSlam(Level level, Vec3 at, float r, BlockState under) {
        flare(BLIGHT, BLIGHT_DEEP, 2.4f, 10).spawn(level, at.x, at.y + 0.5, at.z);
        crack(2.6f, 60).spawn(level, at.x, at.y + 0.03, at.z);
        ring(BLIGHT, r, 12).spawn(level, at.x, at.y + 0.1, at.z);
        ring(FONT_GOLD, r * 0.55f, 16).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y + 0.12, at.z);
        for (int i = 0; i < n(24); i++) {
            double ang = R.nextDouble() * Math.PI * 2, rr = 1 + R.nextDouble() * (r - 1);
            terrain(under, 0.15f + R.nextFloat() * 0.1f, 24 + R.nextInt(10)).setMotion(Math.cos(ang) * 0.08, 0.25 + R.nextDouble() * 0.2, Math.sin(ang) * 0.08)
                    .spawn(level, at.x + Math.cos(ang) * rr, at.y + 0.2, at.z + Math.sin(ang) * rr);
        }
        for (int i = 0; i < n(10); i++) {
            double ang = R.nextDouble() * Math.PI * 2;
            spark(BLIGHT, SCULK, 1.2f, 0.12f, 10).setMotion(Math.cos(ang) * 0.5, 0.1, Math.sin(ang) * 0.5).spawn(level, at.x, at.y + 0.3, at.z);
        }
        for (int i = 0; i < n(6); i++) smoke(ASH, 1.6f, 0.35f, 28).setMotion(randomDir().scale(0.07)).spawn(level, at.x + jitter(1), at.y + 0.4, at.z + jitter(1));
    }

    /** Squeezed in the Heart's grip: short red sparks and a gasp of violet. */
    static void heartSqueeze(Level level, Vec3 at) {
        for (int i = 0; i < n(6); i++) spark(BLOOD, BLIGHT_DEEP, 0.6f, 0.1f, 8).setMotion(randomDir().scale(0.25)).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(3); i++) mote(BLIGHT, BLOOD, 0.35f, 14).setMotion(randomDir().scale(0.04)).spawn(level, at.x + jitter(0.3), at.y + jitter(0.3), at.z + jitter(0.3));
    }

    /** The last stand's burst winding up: sculk light drawn in to the Heart, a spark now and then. */
    static void heartBurstUp(Level level, Vec3 at) {
        for (int i = 0; i < n(6); i++) {
            Vec3 o = randomDir().scale(2 + R.nextDouble());
            mote(SCULK, BLIGHT, 0.35f, 12).setMotion(o.scale(-1 / 12.0)).spawn(level, at.x + o.x, at.y + o.y, at.z + o.z);
        }
        if (R.nextInt(2) == 0) spark(SCULK, BLIGHT, 1f, 0.1f, 8).setMotion(randomDir().scale(0.3)).spawn(level, at.x, at.y, at.z);
    }

    /** The last stand's burst ring racing out: soul flames along its front, violet motes riding above them. */
    static void heartBurstRing(Level level, Vec3 at, float r, int phase) {
        int k = Math.min(48, (int) (r * Math.PI * 2 / 4) + 6);
        for (int i = 0; i < k; i++) {
            if (ClientConfig.particles(1, R) == 0) continue;
            double ang = (i + 0.5 * (phase & 2)) * Math.PI * 2 / k;
            double x = at.x + Math.cos(ang) * r, z = at.z + Math.sin(ang) * r;
            sprite(ModParticles.FLAME, SCULK, BLIGHT, 0.45f, 10).setMotion(Math.cos(ang) * 0.1, 0.05, Math.sin(ang) * 0.1).spawn(level, x, at.y + 1.3, z);
            if ((i & 1) == 0) mote(BLIGHT, BLIGHT_DEEP, 0.4f, 12).setMotion(Math.cos(ang) * 0.1, 0.03, Math.sin(ang) * 0.1).spawn(level, x, at.y + 2.6, z);
        }
    }

    /** A tendril's sweep to come: its path lit violet along the floor. */
    static void tendrilSweepTell(Level level, Vec3 a, float[] pts) {
        for (int i = 0; i + 2 < pts.length; i += 3) {
            double x = a.x + pts[i], y = a.y + pts[i + 1] + 0.2, z = a.z + pts[i + 2];
            for (int j = 0; j < n(2); j++) mote(BLUE, BLIGHT, 0.3f, 10).setMotion(0, 0.02, 0).spawn(level, x + jitter(0.3), y, z + jitter(0.3));
            ring(BLIGHT, 0.6f, 6).setTransparencyData(fade(0.5f)).spawn(level, x, y - 0.15, z);
        }
    }

    /** The spot a tendril will slam: a turning ring of violet motes, the floor's ring pulsing under it. */
    static void tendrilTell(Level level, Vec3 at, float r, float age) {
        for (int i = 0; i < 14; i++) {
            if (ClientConfig.particles(1, R) == 0) continue;
            double ang = i * Math.PI * 2 / 14 + age * 0.05;
            mote(BLUE, BLIGHT, 0.22f, 5).spawn(level, at.x + Math.cos(ang) * r, at.y + 0.15, at.z + Math.sin(ang) * r);
        }
        if (((int) age & 3) == 0) ring(BLIGHT, r, 8).setTransparencyData(fade(0.45f)).spawn(level, at.x, at.y + 0.05, at.z);
    }

    /** A tendril's slam lands: violet flare, the floor thrown up, a shock ring. */
    static void tendrilSlam(Level level, Vec3 at, BlockState under) {
        flare(BLIGHT, BLIGHT_DEEP, 2f, 10).spawn(level, at.x, at.y + 0.4, at.z);
        ring(BLIGHT, 2.8f, 12).spawn(level, at.x, at.y + 0.08, at.z);
        crack(1.6f, 50).spawn(level, at.x, at.y + 0.03, at.z);
        shockChunks(level, at, 1.2, under, 16);
        for (int i = 0; i < n(8); i++) spark(BLIGHT, SCULK, 1f, 0.12f, 10).setMotion(upward(0.3).scale(0.45)).spawn(level, at.x, at.y + 0.3, at.z);
        for (int i = 0; i < n(4); i++) smoke(ASH, 1.4f, 0.3f, 24).setMotion(randomDir().scale(0.06)).spawn(level, at.x + jitter(0.8), at.y + 0.3, at.z + jitter(0.8));
    }

    /** A tendril dies: sculk motes released upward, a little dark smoke. */
    static void tendrilDeath(Level level, Vec3 at) {
        for (int i = 0; i < n(18); i++) {
            mote(SCULK, BLIGHT, 0.32f, 28).setMotion(jitter(0.05), 0.08 + R.nextDouble() * 0.08, jitter(0.05))
                    .spawn(level, at.x + jitter(1), at.y + 1 + jitter(1), at.z + jitter(1));
        }
        for (int i = 0; i < n(6); i++) smoke(BLIGHT_DEEP, 1.2f, 0.5f, 30).setMotion(randomDir().scale(0.05)).spawn(level, at.x + jitter(0.8), at.y + 1, at.z + jitter(0.8));
    }

    /** Client side, while caged: a slow sculk mote leaves the Heart on some beats. */
    public static void heartBeat(Level level, double x, double y, double z) {
        for (int i = 0; i < n(2); i++) mote(SCULK, BLIGHT, 0.4f, 34).setMotion(jitter(0.01), 0.025, jitter(0.01)).spawn(level, x + jitter(0.6), y, z + jitter(0.6));
    }

    /** Client side, while a tendril's bloom is open: sculk motes breathing up out of it. */
    public static void tendrilBloom(Level level, double x, double y, double z) {
        for (int i = 0; i < n(2); i++) mote(SCULK, BLIGHT, 0.28f, 24).setMotion(jitter(0.01), 0.045, jitter(0.01)).spawn(level, x + jitter(0.3), y, z + jitter(0.3));
    }

    // ---- cells ------------------------------------------------------------------------------------------------------

    /** A cell comes into being: its stuff gathering inward to it, a ring at its feet. */
    static void cellSpawn(Level level, Vec3 at, float w, float h, int look) {
        int hi, lo;
        switch (look) {
            case InsideCues.GOLD -> { hi = WAX; lo = FONT_GOLD; }
            case InsideCues.INK -> { hi = BLIGHT; lo = BLIGHT_DEEP; }
            case InsideCues.SCULK -> { hi = SCULK; lo = BLIGHT; }
            default -> { hi = BLUE; lo = BLIGHT; }
        }
        for (int i = 0; i < n(10); i++) {
            Vec3 o = new Vec3(jitter(w * 0.9 + 0.3), jitter(h * 0.6 + 0.2), jitter(w * 0.9 + 0.3));
            mote(hi, lo, 0.28f, 12).setMotion(o.scale(-1 / 12.0)).spawn(level, at.x + o.x, at.y + o.y, at.z + o.z);
        }
        if (look == InsideCues.INK || look == InsideCues.SCULK) {
            int dark = look == InsideCues.INK ? INK : BLIGHT_DEEP;
            for (int i = 0; i < n(6); i++) smoke(dark, 0.8f, 0.7f, 22).setMotion(randomDir().scale(0.03)).spawn(level, at.x + jitter(w * 0.4), at.y + jitter(h * 0.4), at.z + jitter(w * 0.4));
        } else {
            for (int i = 0; i < n(4); i++) glint(FONT, hi, 0.18f, 14).spawn(level, at.x + jitter(w * 0.5), at.y + jitter(h * 0.4), at.z + jitter(w * 0.5));
        }
        ring(hi, Math.max(0.8f, w), 12).setTransparencyData(fade(0.55f)).spawn(level, at.x, at.y - h * 0.5 + 0.05, at.z);
    }

    /** A cell turns gold: a flare of wax-gold, sparks thrown up, motes rising off it. */
    static void cellGild(Level level, Vec3 at, float w, float h) {
        flare(WAX, FONT_GOLD, 0.8f + w * 0.4f, 12).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(8); i++) spark(WAX, WAX_DEEP, 0.7f, 0.1f, 10).setMotion(upward(0.8).scale(0.3)).spawn(level, at.x, at.y, at.z);
        for (int i = 0; i < n(10); i++) {
            mote(FONT_GOLD, WAX, 0.22f, 24).setMotion(0, 0.05, 0).spawn(level, at.x + jitter(w * 0.6), at.y + jitter(h * 0.5), at.z + jitter(w * 0.6));
        }
    }

    /** A cell crumbles: flakes of wax (or gouts of ink) falling away, and a cloud of ash. */
    static void cellCrumble(Level level, Vec3 at, float w, float h, boolean ink) {
        if (ink) {
            for (int i = 0; i < n(12); i++) smoke(INK, 0.9f, 0.8f, 28).setMotion(randomDir().scale(0.05)).spawn(level, at.x + jitter(w * 0.5), at.y + jitter(h * 0.5), at.z + jitter(w * 0.5));
        } else {
            for (int i = 0; i < n(12); i++) {
                mote(WAX, WAX_DEEP, 0.16f, 26).setGravityStrength(0.4f).setMotion(randomDir().scale(0.12))
                        .spawn(level, at.x + jitter(w * 0.5), at.y + jitter(h * 0.5), at.z + jitter(w * 0.5));
            }
        }
        for (int i = 0; i < n(8); i++) smoke(ASH, 1.1f, 0.45f, 36).setMotion(jitter(0.03), 0.02, jitter(0.03)).spawn(level, at.x + jitter(w * 0.5), at.y + jitter(h * 0.5), at.z + jitter(w * 0.5));
    }

    /** A weakened cell sheds flakes of the seal's wax. */
    static void cellWeak(Level level, Vec3 at, float w, float h) {
        for (int i = 0; i < n(3); i++) {
            mote(WAX, ASH, 0.12f, 22).setGravityStrength(0.25f).setMotion(jitter(0.05), 0.02, jitter(0.05))
                    .spawn(level, at.x + jitter(w * 0.4), at.y + jitter(h * 0.3), at.z + jitter(w * 0.4));
        }
    }

    /** A cell drinks from a well: Font motes drawn up into it. */
    static void cellDrink(Level level, Vec3 at, float w) {
        for (int i = 0; i < n(3); i++) {
            Vec3 o = new Vec3(jitter(0.6), -0.8 - R.nextDouble() * 0.4, jitter(0.6));
            mote(FONT_GOLD, BLUE, 0.2f, 14).setMotion(o.scale(-1 / 14.0)).spawn(level, at.x + o.x, at.y + o.y, at.z + o.z);
        }
    }

    /** Ink thrown over someone: dark droplets flung out and falling, a gout of ink smoke, a violet sheen. */
    static void inkSplash(Level level, Vec3 at, float size, float h) {
        for (int i = 0; i < n(Math.round(6 + 10 * size)); i++) {
            Vec3 v = upward(0.2).scale(0.12 + R.nextDouble() * 0.15);
            sprite(ModParticles.DROPLET, INK, BLIGHT_DEEP, 0.12f, 22).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setTransparencyData(GenericParticleData.create(0.95f, 0f).setEasing(Easing.QUAD_IN).build())
                    .setGravityStrength(0.8f).setMotion(v).spawn(level, at.x + jitter(0.3), at.y + jitter(h * 0.3), at.z + jitter(0.3));
        }
        for (int i = 0; i < n(Math.round(3 + 5 * size)); i++) smoke(INK, 0.7f, 0.8f, 20).setMotion(randomDir().scale(0.04)).spawn(level, at.x + jitter(0.3), at.y + jitter(0.4), at.z + jitter(0.3));
        for (int i = 0; i < n(3); i++) mote(BLIGHT, BLIGHT_DEEP, 0.25f, 12).setMotion(randomDir().scale(0.05)).spawn(level, at.x, at.y, at.z);
    }

    /** A drip of ink behind a diving Quill. */
    static void inkTrail(Level level, Vec3 at) {
        for (int i = 0; i < n(2); i++) smoke(INK, 0.35f, 0.75f, 14).setMotion(jitter(0.01), -0.02, jitter(0.01)).spawn(level, at.x + jitter(0.1), at.y, at.z + jitter(0.1));
    }

    /** A placed block struck out: ink blots where it stood, its letters peeling off and fading. */
    static void inkErase(Level level, Vec3 at) {
        for (int i = 0; i < n(6); i++) smoke(INK, 0.6f, 0.8f, 22).setMotion(randomDir().scale(0.03)).spawn(level, at.x + jitter(0.35), at.y + jitter(0.35), at.z + jitter(0.35));
        for (int i = 0; i < n(3); i++) {
            glyph(INK, BLIGHT_DEEP, 0.22f, 20).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT).setMotion(jitter(0.02), 0.04, jitter(0.02))
                    .spawn(level, at.x + jitter(0.3), at.y + jitter(0.3), at.z + jitter(0.3));
        }
    }

    /** An ink cell dies: its ink bursts and spreads ({@code hw} across), with a Quill's flakes of white ash. */
    static void inkDeath(Level level, Vec3 at, float hw, boolean flakes) {
        double sz = Math.max(0.4, hw);
        for (int i = 0; i < n(14 + (int) (sz * 4)); i++) {
            smoke(INK, 1.0f, 0.8f, 30).setMotion(randomDir().scale(0.05)).spawn(level, at.x + jitter(0.4), at.y + jitter(0.6), at.z + jitter(sz));
        }
        for (int i = 0; i < n(6); i++) mote(BLIGHT, BLIGHT_DEEP, 0.3f, 16).setMotion(randomDir().scale(0.08)).spawn(level, at.x, at.y, at.z);
        if (flakes) {
            for (int i = 0; i < n(12); i++) {
                mote(ASH, PAGE, 0.1f, 30).setGravityStrength(0.15f).setMotion(jitter(0.05), 0.04, jitter(0.05))
                        .spawn(level, at.x + jitter(0.6), at.y + jitter(0.3), at.z + jitter(0.6));
            }
        }
    }

    /** An Engulfer digests whoever it holds: violet goo dripping, a sheen of sculk light. */
    static void engulf(Level level, Vec3 at) {
        for (int i = 0; i < n(6); i++) {
            sprite(ModParticles.DROPLET, 0x7A4FB0, BLIGHT_DEEP, 0.14f, 20).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setTransparencyData(GenericParticleData.create(0.9f, 0f).setEasing(Easing.QUAD_IN).build())
                    .setGravityStrength(0.7f).setMotion(randomDir().scale(0.08)).spawn(level, at.x + jitter(0.4), at.y + jitter(0.5), at.z + jitter(0.4));
        }
        for (int i = 0; i < n(2); i++) mote(SCULK, BLIGHT, 0.3f, 14).setMotion(randomDir().scale(0.03)).spawn(level, at.x, at.y, at.z);
    }

    /** A Censor's blank: twinkles on the shell of its reach. */
    static void censorEdge(Level level, Vec3 c, float r) {
        for (int i = 0; i < n(6); i++) {
            Vec3 o = randomDir().scale(r);
            glint(SKY, STEEL, 0.2f, 12).spawn(level, c.x + o.x, c.y + o.y, c.z + o.z);
        }
    }

    /** A Censor dies and its blank lifts: the shell bursts outward in pale motes. */
    static void censorDeath(Level level, Vec3 c, float r) {
        flare(SKY, STEEL, 1.6f, 14).spawn(level, c.x, c.y, c.z);
        for (int i = 0; i < n(40); i++) {
            Vec3 o = randomDir();
            mote(SKY, STEEL, 0.25f, 22).setMotion(o.scale(0.08)).spawn(level, c.x + o.x * r * 0.6, c.y + o.y * r * 0.5, c.z + o.z * r * 0.6);
        }
        for (int i = 0; i < n(8); i++) glint(FONT, SKY, 0.22f, 18).spawn(level, c.x + jitter(r * 0.6), c.y + jitter(r * 0.5), c.z + jitter(r * 0.6));
    }

    /** A Swarmer's net flung over the floor: seven strands shooting out, motes left lying along them. */
    static void netBurst(Level level, Vec3 at, float r, boolean gold) {
        int hi = gold ? WAX : BLUE, lo = gold ? FONT_GOLD : BLIGHT;
        for (int i = 0; i < 7; i++) {
            double ang = Math.PI * 2 * i / 7;
            double cx = Math.cos(ang), cz = Math.sin(ang);
            spark(hi, lo, r * 0.5f, 0.1f, 8).setMotion(cx * r / 8, 0, cz * r / 8).spawn(level, at.x, at.y + 0.1, at.z);
            for (int k = 1; k <= 4; k++) {
                if (ClientConfig.particles(1, R) == 0) continue;
                double rr = r * k / 4;
                mote(hi, lo, 0.18f, 30).spawn(level, at.x + cx * rr, at.y + 0.1, at.z + cz * rr);
            }
        }
        ring(hi, r, 14).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y + 0.04, at.z);
    }

    /** A net holding: its strands glint here and there. */
    static void netHold(Level level, Vec3 at, float r, float time, boolean gold) {
        int hi = gold ? WAX : BLUE, lo = gold ? FONT_GOLD : BLIGHT;
        for (int i = 0; i < 7; i++) {
            if (ClientConfig.particles(1, R) == 0) continue;
            double ang = Math.PI * 2 * i / 7 + time * 0.01, rr = r * (0.3 + 0.7 * ((i * 37 + (long) time) % 10) / 10.0);
            glint(hi, lo, 0.16f, 10).spawn(level, at.x + Math.cos(ang) * rr, at.y + 0.1, at.z + Math.sin(ang) * rr);
        }
    }

    /** A Mender at work: sealing a door (motes gathering in to it) or draining a battery (light drawn up into it). */
    static void mender(Level level, Vec3 at, boolean sealing) {
        if (sealing) {
            for (int i = 0; i < n(8); i++) {
                Vec3 o = new Vec3(jitter(1.2), jitter(0.8), jitter(1.2));
                mote(BLUE, BLIGHT, 0.26f, 16).setMotion(o.scale(-1 / 16.0)).spawn(level, at.x + o.x, at.y + o.y, at.z + o.z);
            }
            ring(BLUE, 1.2f, 12).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y - 0.5, at.z);
            return;
        }
        for (int i = 0; i < n(3); i++) {
            Vec3 o = new Vec3(jitter(0.5), -1.2 - R.nextDouble() * 0.5, jitter(0.5));
            mote(FONT_GOLD, BLUE, 0.22f, 14).setMotion(o.scale(-1 / 14.0)).spawn(level, at.x + o.x, at.y + o.y, at.z + o.z);
        }
    }

    // ---- ring three's seeded ground (G3A) -------------------------------------------------------------------------------

    /** A point somewhere in the box a..b (corners), at a's height. */
    static Vec3 inBox(Vec3 a, Vec3 b) {
        return new Vec3(Mth.lerp(R.nextDouble(), a.x, b.x), a.y, Mth.lerp(R.nextDouble(), a.z, b.z));
    }

    /** How many to spread over a box: its area by {@code per} each 16 blocks, at least one, at most {@code max}. */
    static int over(Vec3 a, Vec3 b, double per, int max) {
        double area = Math.abs(b.x - a.x) * Math.abs(b.z - a.z);
        return n(Math.max(1, Math.min(max, (int) Math.round(area / 16 * per))));
    }

    /**
     * Ink in a gutter (a..b): before the tide, black bubbles welling up out of its bed and bursting; risen, slow violet
     * gloss rippling over its surface and ink lapping at the edges.
     */
    static void threeInk(Level level, Vec3 a, Vec3 b, boolean deep) {
        if (!deep) {
            for (int i = 0; i < over(a, b, 1.2, 14); i++) {
                Vec3 at = inBox(a, b);
                smoke(INK, 0.5f + R.nextFloat() * 0.3f, 0.85f, 18).setMotion(0, 0.05 + R.nextDouble() * 0.04, 0).spawn(level, at.x, at.y, at.z);
                if (R.nextInt(3) == 0) sprite(ModParticles.DROPLET, INK, BLIGHT_DEEP, 0.1f, 14).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                        .setGravityStrength(0.7f).setMotion(jitter(0.05), 0.18, jitter(0.05)).spawn(level, at.x, at.y + 0.2, at.z);
            }
            return;
        }
        for (int i = 0; i < over(a, b, 0.6, 10); i++) {
            Vec3 at = inBox(a, b);
            ring(BLIGHT_DEEP, 0.8f + R.nextFloat() * 0.8f, 24).setTransparencyData(fade(0.45f)).spawn(level, at.x, at.y + 0.01, at.z);
            if (R.nextInt(2) == 0) mote(BLIGHT, BLIGHT_DEEP, 0.18f, 20).setMotion(0, 0.01, 0).spawn(level, at.x, at.y + 0.1, at.z);
        }
    }

    /**
     * A blot (a..b): its written words fading before it's erased (letters lifting off the page, ink smoke thinning), or
     * written back (letters settling down onto it out of the air).
     */
    static void threeBlot(Level level, Vec3 a, Vec3 b, boolean back) {
        for (int i = 0; i < over(a, b, 1.5, 12); i++) {
            Vec3 at = inBox(a, b);
            if (back) {
                glyph(INK, PAGE, 0.24f, 18).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT).setMotion(0, -0.05, 0)
                        .spawn(level, at.x, at.y + 0.9, at.z);
            } else {
                glyph(INK, BLIGHT_DEEP, 0.24f, 22).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT).setMotion(jitter(0.01), 0.05, jitter(0.01))
                        .spawn(level, at.x, at.y, at.z);
                if (R.nextInt(2) == 0) smoke(INK, 0.4f, 0.6f, 16).setMotion(0, 0.02, 0).spawn(level, at.x, at.y, at.z);
            }
        }
    }

    /**
     * A folding leaf's crease (a..b, a line across the page): creaking before it lifts (dust shaken off along the
     * hinge, a crack of strain), or folding (a gust of paper dust and loose letters thrown off the leaf).
     */
    static void threeFold(Level level, Vec3 a, Vec3 b, int phase) {
        int k = n(Math.max(2, Math.min(14, (int) (Math.abs(b.z - a.z) / 3))));
        for (int i = 0; i < k; i++) {
            Vec3 at = inBox(a, b);
            if (phase == 0) {
                smoke(PAGE, 0.35f, 0.5f, 18).setMotion(jitter(0.02), 0.03, jitter(0.02)).spawn(level, at.x, at.y, at.z);
                if (R.nextInt(4) == 0) crack(0.6f, 30).spawn(level, at.x, at.y - 0.03, at.z);
            } else {
                smoke(PAGE, 0.7f, 0.55f, 24).setMotion(jitter(0.12), 0.08 + R.nextDouble() * 0.06, jitter(0.04)).spawn(level, at.x, at.y + 0.4, at.z);
                if (R.nextInt(2) == 0) glyph(INK, PAGE, 0.2f, 22).setMotion(jitter(0.1), 0.1, jitter(0.1)).spawn(level, at.x, at.y + 0.6, at.z);
            }
        }
    }

    /** A seal gate poured open (a..b, its passage): the wax slumps and melts away in drips, the seal flares gold. */
    static void threeGate(Level level, Vec3 a, Vec3 b) {
        for (int i = 0; i < n(26); i++) {
            Vec3 at = new Vec3(Mth.lerp(R.nextDouble(), a.x, b.x), Mth.lerp(R.nextDouble(), a.y, b.y), Mth.lerp(R.nextDouble(), a.z, b.z));
            sprite(ModParticles.DROPLET, EMBER_DEEP, WAX_DEEP, 0.14f, 20).setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                    .setGravityStrength(1f).setMotion(jitter(0.03), -0.02, jitter(0.03)).spawn(level, at.x, at.y, at.z);
            if (R.nextInt(3) == 0) smoke(EMBER_DEEP, 0.6f, 0.5f, 24).setMotion(0, 0.04, 0).spawn(level, at.x, at.y, at.z);
        }
        Vec3 top = new Vec3((a.x + b.x) / 2, b.y + 0.5, (a.z + b.z) / 2);
        flare(WAX, FONT_GOLD, 1.4f, 10).spawn(level, top.x, top.y, top.z);
        for (int i = 0; i < n(8); i++) spark(FONT_GOLD, WAX, 0.6f, 0.08f, 10).setMotion(randomDir().scale(0.2)).spawn(level, top.x, top.y, top.z);
    }

    // ---- ring two, the Stacks' ground --------------------------------------------------------------------------------

    /** A book lift: a ring of Font closing in on its platform as the stander waits, a column of light up (or down) the shaft. */
    static void bookLift(Level level, Vec3 at, float height, float progress, boolean up) {
        float r = 1.6f * (1 - Math.min(1, progress) * 0.6f);
        for (int k = 0; k < 8; k++) {
            if (ClientConfig.particles(1, R) == 0) continue;
            double ang = progress * 6 + k * Math.PI / 4;
            mote(FONT, FONT_GOLD, 0.26f, 12).setMotion(0, 0.02, 0).spawn(level, at.x + Math.cos(ang) * r, at.y, at.z + Math.sin(ang) * r);
        }
        ring(FONT_GOLD, 1.8f, 10).setTransparencyData(fade(0.4f)).spawn(level, at.x, at.y, at.z);
        if (height <= 0) {
            for (int i = 0; i < n(10); i++) glint(FONT, FONT_GOLD, 0.2f, 14).setMotion(jitter(0.08), 0.06, jitter(0.08)).spawn(level, at.x + jitter(1), at.y + 0.2, at.z + jitter(1));
            return;
        }
        double dir = up ? 1 : -1;
        for (int i = 0; i < n(8); i++) {
            double h = R.nextDouble() * height;
            mote(FONT, SKY, 0.3f, 18).setMotion(0, 0.25 * dir, 0).spawn(level, at.x + jitter(0.9), up ? at.y + h : at.y + 0.2 + R.nextDouble() * 3, at.z + jitter(0.9));
        }
        for (int i = 0; i < n(3); i++) {
            double h = R.nextDouble() * height;
            spark(FONT, FONT_GOLD, 1.4f, 0.08f, 10).setMotion(0, 0.9 * dir, 0).spawn(level, at.x + jitter(1), up ? at.y + h : at.y + 1 + R.nextDouble() * 3, at.z + jitter(1));
        }
    }

    /**
     * Falling stacks about to come down: dust and loose pages shaken off the shelf's face, sifting down, and a few chips
     * of books slipping out toward the way ({@code out} along z; 0 a gap's lintel, shaken straight down).
     */
    static void stackCreak(Level level, Vec3 at, float halfLen, float out) {
        double spread = out == 0 ? 0.8 : 0.15;
        for (int i = 0; i < n(12); i++) {
            smoke(ASH, 0.5f + R.nextFloat() * 0.4f, 0.45f, 22).setMotion(jitter(0.02), -0.05, out * 0.02 + jitter(0.02))
                    .spawn(level, at.x + jitter(halfLen), at.y + jitter(2.5), at.z + jitter(spread));
        }
        for (int i = 0; i < n(4); i++) {
            glyph(PAGE, ASH, 0.25f, 26).setMotion(jitter(0.04), -0.08, out * 0.04 + jitter(0.04)).spawn(level, at.x + jitter(halfLen), at.y + jitter(1.5), at.z + jitter(spread));
        }
        BlockState books = InsideBlocks.BOOKS.get().defaultBlockState();
        for (int i = 0; i < n(6); i++) {
            terrain(books, 0.12f + R.nextFloat() * 0.06f, 16 + R.nextInt(8)).setMotion(out * (0.04 + R.nextDouble() * 0.04), 0.02, jitter(0.02))
                    .spawn(level, at.x + jitter(halfLen), at.y + jitter(2), at.z);
        }
    }

    /**
     * Falling stacks down: the stack tipping out of its shelf ({@code tip} 1 from the low-z side toward +z, 2 from the
     * high-z side toward -z, 0 a gap's lintel), then a burst of dust over where they fell, books' chips flying, pages
     * fluttering out.
     */
    static void stackFall(Level level, Vec3 a, Vec3 b, int tip) {
        BlockState books = Blocks.BOOKSHELF.defaultBlockState();
        double w = Math.max(1, b.x - a.x), d = Math.max(1, b.z - a.z);
        if (tip != 0) stackTip(level, a, w, d, tip);
        int many = (int) Math.min(40, w * d / 2);
        for (int i = 0; i < n(many); i++) {
            double x = a.x + R.nextDouble() * w, z = a.z + R.nextDouble() * d;
            smoke(ASH, 1.2f + R.nextFloat(), 0.55f, 34).setMotion(jitter(0.06), 0.04 + R.nextDouble() * 0.04, jitter(0.06)).spawn(level, x, a.y + R.nextDouble(), z);
        }
        for (int i = 0; i < n(many / 2 + 4); i++) {
            double x = a.x + R.nextDouble() * w, z = a.z + R.nextDouble() * d;
            terrain(books, 0.18f + R.nextFloat() * 0.1f, 24 + R.nextInt(10)).setMotion(jitter(0.2), 0.25 + R.nextDouble() * 0.2, jitter(0.2)).spawn(level, x, a.y + 0.5, z);
        }
        for (int i = 0; i < n(8); i++) {
            glyph(PAGE, ASH, 0.35f, 40).setMotion(jitter(0.1), 0.12 + R.nextDouble() * 0.1, jitter(0.1)).spawn(level, a.x + R.nextDouble() * w, a.y + 1, a.z + R.nextDouble() * d);
        }
    }

    /**
     * The stack tipping out of its shelf (blocks can't swing): its face swept down across the way as quarter arcs of
     * book chips, board splinters and dust from its top at the shelf to where its top lands, the landing kicking up a
     * line of dust along the far edge.
     */
    static void stackTip(Level level, Vec3 a, double w, double d, int tip) {
        BlockState books = InsideBlocks.BOOKS.get().defaultBlockState(), board = InsideBlocks.SHELF.get().defaultBlockState();
        double dir = tip == 1 ? 1 : -1, wall = tip == 1 ? a.z : a.z + d, reach = Math.min(d, 8);
        for (int i = 0; i < n(40); i++) {
            double ang = R.nextDouble() * Math.PI / 2, r = reach * (0.35 + 0.65 * R.nextDouble());
            double x = a.x + R.nextDouble() * w, y = a.y + Math.cos(ang) * r, z = wall + dir * Math.sin(ang) * r;
            // along the arc: out across the way and down, faster toward its foot
            double v = 0.18 + 0.12 * ang;
            terrain(R.nextInt(4) == 0 ? board : books, 0.16f + R.nextFloat() * 0.1f, 18 + R.nextInt(10))
                    .setMotion(dir * Math.cos(ang) * v, -Math.sin(ang) * v, 0).spawn(level, x, y, z);
            if (R.nextInt(2) == 0) smoke(ASH, 0.8f + R.nextFloat() * 0.5f, 0.4f, 26).setMotion(dir * Math.cos(ang) * 0.05, -0.02, 0).spawn(level, x, y, z);
        }
        double far = wall + dir * reach;
        for (int i = 0; i < n(16); i++) {
            smoke(ASH, 1.1f + R.nextFloat() * 0.6f, 0.5f, 30).setMotion(jitter(0.05), 0.03, dir * (0.04 + R.nextDouble() * 0.05))
                    .spawn(level, a.x + R.nextDouble() * w, a.y + 0.2, far - dir * R.nextDouble());
        }
    }

    /** A reshelving section sliding: dust along its shelves' feet and tops, a few letters lifting off. */
    static void reshelve(Level level, Vec3 a, Vec3 b) {
        double w = Math.max(1, b.x - a.x), d = Math.max(1, b.z - a.z);
        for (int i = 0; i < n(30); i++) {
            double x = a.x + R.nextDouble() * w, z = a.z + R.nextDouble() * d;
            smoke(ASH, 0.8f + R.nextFloat() * 0.6f, 0.4f, 28).setMotion(jitter(0.03), 0.02, jitter(0.03)).spawn(level, x, R.nextBoolean() ? a.y + 0.2 : b.y, z);
        }
        for (int i = 0; i < n(8); i++) {
            glyph(PAGE, FONT_DEEP, 0.3f, 24).setMotion(0, 0.06, 0).spawn(level, a.x + R.nextDouble() * w, b.y + 0.5, a.z + R.nextDouble() * d);
        }
    }

    /** A reading room woken: the Archivist's script rushing out in a dark ring, ink motes gathering overhead. */
    static void readingWake(Level level, Vec3 at, float r) {
        for (int k = 0; k < 18; k++) {
            if (ClientConfig.particles(1, R) == 0) continue;
            double ang = k * Math.PI * 2 / 18;
            glyph(INK, BLIGHT_DEEP, 0.4f, 20).setMotion(Math.cos(ang) * 0.25, 0.02, Math.sin(ang) * 0.25).spawn(level, at.x, at.y, at.z);
        }
        ring(BLIGHT, r, 14).setTransparencyData(fade(0.6f)).spawn(level, at.x, at.y - 0.9, at.z);
        for (int i = 0; i < n(10); i++) smoke(INK, 0.7f, 0.5f, 24).setMotion(0, 0.05, 0).spawn(level, at.x + jitter(r * 0.5), at.y + 2 + R.nextDouble() * 2, at.z + jitter(r * 0.5));
    }

    /** A margin note flashing its place in the order: as many rings rising off it as its place, gold once lit. */
    static void markHint(Level level, Vec3 at, int pulses, boolean lit) {
        int hi = lit ? FONT_GOLD : FONT, lo = lit ? FONT_DEEP : STEEL;
        for (int k = 0; k < Math.max(1, pulses); k++) {
            ring(hi, 0.9f, 10 + k * 6).setTransparencyData(fade(0.7f)).spawn(level, at.x, at.y + 0.6 + k * 0.45, at.z);
        }
        flare(hi, lo, 0.6f, 10).spawn(level, at.x, at.y + 0.2, at.z);
        for (int i = 0; i < n(3 * Math.max(1, pulses)); i++) glint(hi, lo, 0.18f, 14).setMotion(0, 0.05, 0).spawn(level, at.x + jitter(0.5), at.y + jitter(0.6), at.z + jitter(0.5));
    }

    /** A shelf pulled out across its gap: glints running along it, dust off its end. */
    static void shelfPull(Level level, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        for (int i = 0; i < n(16); i++) {
            Vec3 at = a.add(d.scale(R.nextDouble()));
            glint(FONT, FONT_GOLD, 0.2f, 14).setMotion(d.normalize().scale(0.1)).spawn(level, at.x + jitter(1.4), at.y, at.z);
        }
        for (int i = 0; i < n(8); i++) smoke(ASH, 0.6f, 0.4f, 20).setMotion(0, -0.04, 0).spawn(level, a.x + jitter(1.5), a.y - 0.6, a.z + d.z * R.nextDouble());
    }

    /** A lit index stone's way through the maze: its trail drawn turn by turn along the floors. */
    static void indexPath(Level level, Vec3 a, float[] pts, int phase) {
        Vec3 from = a;
        for (int i = 0; i + 2 < pts.length; i += 3) {
            Vec3 to = a.add(pts[i], pts[i + 1], pts[i + 2]);
            if (Math.abs(to.y - from.y) > 2) {
                // a way between floors: a column of motes
                for (int k = 0; k < n(3); k++) mote(FONT, STEEL, 0.25f, 16).setMotion(0, (to.y - from.y) * 0.01, 0).spawn(level, from.x + jitter(0.5), Math.min(from.y, to.y) + R.nextDouble() * Math.abs(to.y - from.y), from.z + jitter(0.5));
            } else {
                indexTrail(level, from, to, phase);
            }
            from = to;
        }
    }

    // ---- ring one's obstacles (the flesh ring) ----------------------------------------------------------------------

    static final int CYST_GOLD = 0xE8D07A, CYST_GREEN = 0x9FB84A, FLESH = 0xC0604A;

    /** A sphincter gate on the beat: gaping open, a pulse of the Blight's light rolls off the leaf and its breath puffs out; clenching shut, a slap of flesh. */
    static void gateBeat(Level level, Vec3 c, float width, boolean open) {
        float h = 3.5f;
        if (open) {
            for (int i = 0; i < n(10); i++) {
                Vec3 o = new Vec3(jitter(0.6), jitter(h), jitter(width * 0.5));
                mote(BLUE, BLIGHT, 0.3f, 18).setMotion(R.nextBoolean() ? 0.06 : -0.06, 0.01, 0).spawn(level, c.x + o.x, c.y + o.y, c.z + o.z);
            }
            for (int i = 0; i < n(4); i++) smoke(FLESH, 0.9f, 0.35f, 26).setMotion(R.nextBoolean() ? 0.05 : -0.05, 0.01, jitter(0.02))
                    .spawn(level, c.x, c.y + jitter(h * 0.8), c.z + jitter(width * 0.4));
            ring(BLIGHT, width * 0.6f, 14).setTransparencyData(fade(0.45f)).spawn(level, c.x, c.y - h + 0.05, c.z);
            return;
        }
        for (int i = 0; i < n(8); i++) {
            Vec3 o = new Vec3(jitter(0.4), jitter(h), jitter(width * 0.5));
            mote(BLOOD, BLIGHT_DEEP, 0.2f, 12).setGravityStrength(0.3f).setMotion(jitter(0.08), 0.03, jitter(0.04))
                    .spawn(level, c.x + o.x, c.y + o.y, c.z + o.z);
        }
        flare(BLIGHT, BLIGHT_DEEP, 0.9f, 6).spawn(level, c.x, c.y, c.z);
    }

    /** Font into a crust wall: embers and smoke where it lands; burnt through, a sheet of fire along the wall and ash falling. */
    static void crustBurn(Level level, Vec3 at, float width, boolean through) {
        if (!through) {
            for (int i = 0; i < n(3); i++) {
                spark(FONT_GOLD, EMBER, 0.5f, 0.08f, 8).setMotion(randomDir().scale(0.15)).spawn(level, at.x, at.y, at.z);
            }
            smoke(INK, 0.6f, 0.5f, 20).setMotion(jitter(0.02), 0.05, jitter(0.02)).spawn(level, at.x + jitter(0.4), at.y + 0.3, at.z + jitter(0.4));
            return;
        }
        int k = n(Math.min(60, 8 + (int) width));
        for (int i = 0; i < k; i++) {
            double z = at.z + (R.nextDouble() - 0.5) * width, y = at.y + R.nextDouble() * 5;
            sprite(ModParticles.FLAME, EMBER, EMBER_DEEP, 0.5f + R.nextFloat() * 0.3f, 18).setMotion(jitter(0.02), 0.08 + R.nextDouble() * 0.06, jitter(0.02))
                    .spawn(level, at.x + jitter(2), y, z);
            if ((i & 1) == 0) smoke(INK, 1.4f, 0.55f, 40).setMotion(jitter(0.03), 0.06, jitter(0.03)).spawn(level, at.x + jitter(2), y + 1, z);
            if ((i & 3) == 0) mote(ASH, INK, 0.14f, 50).setGravityStrength(0.1f).setMotion(jitter(0.02), 0.02, jitter(0.02)).spawn(level, at.x + jitter(2), y + 2, z);
        }
        flare(FONT, FONT_GOLD, 2.4f, 10).spawn(level, at.x, at.y + 2, at.z);
    }

    /** A cyst bursts: a gout of its yellow fluid thrown up and falling, a sickly cloud, the Blight's motes boiling out, a ring. */
    static void cystBurst(Level level, Vec3 at, float r) {
        for (int i = 0; i < n(16); i++) {
            Vec3 v = upward(1.2).scale(0.25 + R.nextDouble() * 0.2);
            mote(CYST_GOLD, CYST_GREEN, 0.28f, 22).setGravityStrength(0.6f).setMotion(v).spawn(level, at.x + jitter(r * 0.5), at.y + 0.4, at.z + jitter(r * 0.5));
        }
        for (int i = 0; i < n(8); i++) {
            smoke(CYST_GREEN, 1.3f, 0.45f, 34).setMotion(jitter(0.04), 0.03, jitter(0.04)).spawn(level, at.x + jitter(r * 0.6), at.y + 0.6, at.z + jitter(r * 0.6));
        }
        for (int i = 0; i < n(8); i++) {
            double ang = R.nextDouble() * Math.PI * 2;
            mote(BLUE, BLIGHT, 0.22f, 20).setMotion(Math.cos(ang) * 0.08, 0.06, Math.sin(ang) * 0.08).spawn(level, at.x, at.y + 0.5, at.z);
        }
        ring(CYST_GOLD, r * 1.6f + 1, 14).setTransparencyData(fade(0.6f)).spawn(level, at.x, at.y + 0.05, at.z);
    }

    /**
     * A spore drifting off a cyst's edge blister (its block's animateTick, now and then, only blocks near the player
     * tick): one small dull-gold wisp rising slowly, wandering, greening as it fades.
     */
    public static void cystSpore(Level level, net.minecraft.core.BlockPos pos, net.minecraft.util.RandomSource rand) {
        if (n(1) <= 0) return;
        mote(CYST_GOLD, CYST_GREEN, 0.1f + rand.nextFloat() * 0.06f, 70)
                .setMotion((rand.nextDouble() - 0.5) * 0.012, 0.008 + rand.nextDouble() * 0.008, (rand.nextDouble() - 0.5) * 0.012)
                .spawn(level, pos.getX() + 0.15 + rand.nextDouble() * 0.7, pos.getY() + 0.3, pos.getZ() + 0.15 + rand.nextDouble() * 0.7);
    }

    /** A canal's current streaming past someone standing in it: the Blight's light (blue with the ring, violet against) running along the bed. */
    static void canalFlow(Level level, Vec3 at, int dir) {
        int hi = dir > 0 ? BLUE : BLIGHT, lo = dir > 0 ? SKY : BLIGHT_DEEP;
        for (int i = 0; i < n(6); i++) {
            mote(hi, lo, 0.18f, 16).setMotion(dir * (0.25 + R.nextDouble() * 0.1), 0, 0)
                    .spawn(level, at.x - dir * 2 + jitter(1.5), at.y + 0.1 + R.nextDouble() * 0.3, at.z + jitter(3.5));
        }
    }

    // ---- the guardians ---------------------------------------------------------------------------------------------

    /** The guardian of a ring ({@code ring} 1-3) wakes at its battery: the Blight wells up out of the floor in a column and a shockwave runs out {@code r}. */
    static void guardWake(Level level, Vec3 at, float r, int ring) {
        int hi = ring == 3 ? INK : ring == 2 ? STEEL : BLOOD, lo = ring == 3 ? BLIGHT_DEEP : BLIGHT;
        for (int i = 0; i < n(28); i++) {
            double h = R.nextDouble() * 9;
            smoke(lo, 1.6f, 0.5f, 40).setMotion(jitter(0.03), 0.05 + R.nextDouble() * 0.05, jitter(0.03))
                    .spawn(level, at.x + jitter(1.4), at.y + h * 0.3, at.z + jitter(1.4));
        }
        for (int i = 0; i < n(24); i++) {
            Vec3 v = upward(0.6).scale(0.3 + R.nextDouble() * 0.3);
            mote(BLIGHT, hi, 0.35f, 30).setMotion(v).spawn(level, at.x + jitter(1), at.y + 0.3, at.z + jitter(1));
        }
        ring(BLIGHT, r * 2, 22).setTransparencyData(fade(0.7f)).spawn(level, at.x, at.y + 0.1, at.z);
        ring(lo, r * 1.2f, 30).setTransparencyData(fade(0.5f)).spawn(level, at.x, at.y + 0.15, at.z);
    }

    /** A guardian falls: the Font it held bursts out of it in a gold column and a wide ring, {@code size} its height. */
    static void guardFall(Level level, Vec3 at, float size, int ring) {
        for (int i = 0; i < n(40); i++) {
            Vec3 v = randomDir().scale(0.25 + R.nextDouble() * 0.45);
            mote(FONT, FONT_GOLD, 0.4f, 34).setMotion(v).spawn(level, at.x + jitter(size * 0.3), at.y + R.nextDouble() * size, at.z + jitter(size * 0.3));
        }
        for (int i = 0; i < n(12); i++) {
            flare(FONT, FONT_DEEP, 0.9f, 18).spawn(level, at.x + jitter(size * 0.4), at.y + R.nextDouble() * size, at.z + jitter(size * 0.4));
        }
        for (int i = 0; i < n(20); i++) {
            mote(FONT_GOLD, WAX, 0.3f, 50).setMotion(jitter(0.02), 0.25 + R.nextDouble() * 0.2, jitter(0.02))
                    .spawn(level, at.x + jitter(0.8), at.y, at.z + jitter(0.8));
        }
        ring(FONT_GOLD, size * 3, 26).setTransparencyData(fade(0.8f)).spawn(level, at.x, at.y + 0.1, at.z);
        ring(FONT, size * 1.5f, 18).setTransparencyData(fade(0.9f)).spawn(level, at.x, at.y + 0.12, at.z);
    }

    /** A pour into a battery a guardian holds: the Font sputters out against the Blight's grip. */
    static void guardHeld(Level level, Vec3 at) {
        for (int i = 0; i < n(8); i++) {
            Vec3 v = randomDir().scale(0.12);
            mote(FONT_GOLD, BLIGHT, 0.2f, 12).setMotion(v).spawn(level, at.x + jitter(0.5), at.y + 0.5 + jitter(0.5), at.z + jitter(0.5));
        }
        smoke(BLIGHT_DEEP, 0.9f, 0.4f, 20).spawn(level, at.x, at.y + 0.6, at.z);
    }

    // ---- builders ---------------------------------------------------------------------------------------------------

    /** How many of {@code base} to draw, by the vfx density and the Particles setting. */
    static int n(int base) {
        return ClientConfig.particles(base, R);
    }

    /** A soft glowing wisp: swells, then shrinks away. */
    static WorldParticleBuilder mote(int from, int to, float s, int life) {
        return WorldParticleBuilder.create(LodestoneParticleRegistry.WISP_PARTICLE)
                .setColorData(color(from, to))
                .setScaleData(GenericParticleData.create(s * 0.4f, s, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(0f, 0.9f, 0f).setEasing(Easing.SINE_OUT, Easing.QUAD_IN).build())
                .setLifetime(life + R.nextInt(Math.max(1, life / 3)))
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** A star-shaped flash: pops out fast and fades, turning a little. */
    static WorldParticleBuilder flare(int from, int to, float s, int life) {
        return WorldParticleBuilder.create(LodestoneParticleRegistry.STAR_PARTICLE)
                .setColorData(color(from, to))
                .setScaleData(GenericParticleData.create(s * 0.3f, s, s * 0.5f).setEasing(Easing.EXPO_OUT, Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(1f, 0.8f, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0.08f, 0f).randomSpinOffset(R).setEasing(Easing.QUAD_OUT).build())
                .setLifetime(life)
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** A small twinkle that spins as it fades. */
    static WorldParticleBuilder glint(int from, int to, float s, int life) {
        return WorldParticleBuilder.create(LodestoneParticleRegistry.TWINKLE_PARTICLE)
                .setColorData(color(from, to))
                .setScaleData(GenericParticleData.create(0f, s, 0f).setEasing(Easing.BACK_OUT, Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(1f, 0f).setEasing(Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0.25f).randomSpinOffset(R).build())
                .setLifetime(life + R.nextInt(Math.max(1, life / 3)))
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** A streak pointing along its motion, shrinking as it goes. */
    static WorldParticleBuilder spark(int from, int to, float length, float s, int life) {
        return WorldParticleBuilder.create(LodestoneParticleRegistry.SPARK_PARTICLE,
                        new SparkBehaviorComponent(GenericParticleData.create(length, 0f).setEasing(Easing.QUAD_OUT).build()))
                .setColorData(color(from, to))
                .setScaleData(GenericParticleData.create(s, 0f).setEasing(Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(1f, 0f).setEasing(Easing.QUAD_IN).build())
                .setFrictionStrength(0.9f)
                .setLifetime(life + R.nextInt(Math.max(1, life / 3)))
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** One of our own sprites (flame, droplet), glowing, its frames played out over its life. */
    static WorldParticleBuilder sprite(RegistryObject<LodestoneWorldParticleType> type, int from, int to, float s, int life) {
        return WorldParticleBuilder.create(type)
                .setColorData(color(from, to))
                .setScaleData(GenericParticleData.create(s, s * 0.7f, 0f).setEasing(Easing.SINE_OUT, Easing.QUAD_IN).build())
                .setTransparencyData(GenericParticleData.create(0.9f, 0.7f, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.WITH_AGE)
                .setLifetime(life + R.nextInt(Math.max(1, life / 3)))
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** A letter of the Archivist's script, tumbling as it fades. */
    static WorldParticleBuilder glyph(int from, int to, float s, int life) {
        return WorldParticleBuilder.create(ModParticles.GLYPH)
                .setColorData(color(from, to))
                .setScaleData(GenericParticleData.create(s * 0.6f, s, 0f).setEasing(Easing.BACK_OUT, Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(0.9f, 0f).setEasing(Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0.1f).randomSpinOffset(R).build())
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setLifetime(life)
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** Smoke or ink drawn as substance (never light), billowing out as it fades. */
    static WorldParticleBuilder smoke(int color, float s, float alpha, int life) {
        return WorldParticleBuilder.create(ModParticles.PUFF)
                .setColorData(color(color, ColorMath.mix(color, 0x000000, 0.4f)))
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setScaleData(GenericParticleData.create(s * 0.5f, s * 1.5f).setEasing(Easing.SINE_OUT).build())
                .setTransparencyData(GenericParticleData.create(alpha, 0f).setEasing(Easing.QUAD_OUT).build())
                .setSpinData(SpinParticleData.create(0.03f).randomSpinOffset(R).build())
                .setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                .setLifetime(life + R.nextInt(Math.max(1, life / 3)))
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** A ring of light lying flat, racing out to {@code size} and fading. */
    static WorldParticleBuilder ring(int color, float size, int life) {
        return WorldParticleBuilder.create(ModParticles.RIPPLE, new DirectionalBehaviorComponent(new Vec3(0, 1, 0)))
                .setColorData(color(color, color))
                .setScaleData(GenericParticleData.create(size * 0.2f, size).setEasing(Easing.EXPO_OUT).build())
                .setTransparencyData(fade(0.8f))
                .setSpinData(SpinParticleData.create(0f).randomSpinOffset(R).build())
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setLifetime(life)
                .setMotion(0, 0, 0)
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** A dark crack lying on the floor, fading slowly. */
    static WorldParticleBuilder crack(float size, int life) {
        return WorldParticleBuilder.create(ModParticles.CRACK, new DirectionalBehaviorComponent(new Vec3(0, 1, 0)))
                .setColorData(color(BLIGHT_DEEP, INK))
                .setScaleData(GenericParticleData.create(size * 0.5f, size, size).setEasing(Easing.EXPO_OUT, Easing.LINEAR).build())
                .setTransparencyData(GenericParticleData.create(0.85f, 0.7f, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0f).randomSpinOffset(R).build())
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                .setLifetime(life)
                .setMotion(0, 0, 0)
                .enableNoClip()
                .enableForcedSpawn();
    }

    /** A chip of a block (Lodestone's terrain particle), tumbling under gravity and shrinking away. */
    static WorldParticleBuilder terrain(BlockState state, float s, int life) {
        return WorldParticleBuilder.create(new LodestoneTerrainParticleOptions(LodestoneParticleRegistry.TERRAIN_PARTICLE, state))
                .setScaleData(GenericParticleData.create(s, s, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setTransparencyData(GenericParticleData.create(1f, 1f, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0.2f + R.nextFloat() * 0.2f, 0f).randomSpinOffset(R).setEasing(Easing.QUAD_OUT).build())
                .setGravityStrength(1.2f)
                .setLifetime(life)
                .enableForcedSpawn();
    }

    /** Chips of {@code state} kicked out from a ring of radius {@code r} round {@code at}. */
    static void shockChunks(Level level, Vec3 at, double r, BlockState state, int base) {
        for (int i = 0; i < n(base); i++) {
            double ang = R.nextDouble() * Math.PI * 2;
            double cx = Math.cos(ang), cz = Math.sin(ang);
            terrain(state, 0.15f + R.nextFloat() * 0.1f, 26 + R.nextInt(10)).setMotion(cx * 0.2, 0.25 + R.nextDouble() * 0.15, cz * 0.2)
                    .spawn(level, at.x + cx * r, at.y + 0.2, at.z + cz * r);
        }
    }

    static GenericParticleData fade(float peak) {
        return GenericParticleData.create(peak, peak * 0.6f, 0f).setEasing(Easing.LINEAR, Easing.QUAD_IN).build();
    }

    static ColorParticleData color(int from, int to) {
        return ColorParticleData.create(ColorMath.red(from), ColorMath.green(from), ColorMath.blue(from),
                        ColorMath.red(to), ColorMath.green(to), ColorMath.blue(to))
                .setCoefficient(1.3f).setEasing(Easing.SINE_IN_OUT).build();
    }

    static BlockState state(int id) {
        BlockState s = Block.stateById(id);
        return s.isAir() ? Blocks.STONE.defaultBlockState() : s;
    }

    /** Top of the ground at (x, z), searched down from {@code from}; {@code fallback} if none within a few blocks. */
    static double groundY(Level level, double x, double from, double z, double fallback) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z), start = Mth.floor(from);
        for (int y = start; y >= start - 8; y--) {
            pos.set(bx, y, bz);
            BlockState st = level.getBlockState(pos);
            VoxelShape shape = st.getCollisionShape(level, pos);
            if (!shape.isEmpty()) return y + shape.max(Direction.Axis.Y);
        }
        return fallback;
    }

    static Vec3 randomDir() {
        double theta = R.nextDouble() * Math.PI * 2, z = R.nextDouble() * 2 - 1, r = Math.sqrt(1 - z * z);
        return new Vec3(r * Math.cos(theta), z, r * Math.sin(theta));
    }

    /** A random direction in the upper half, biased up by {@code lift}. */
    static Vec3 upward(double lift) {
        Vec3 d = randomDir();
        return new Vec3(d.x, Math.abs(d.y) + lift, d.z).normalize();
    }

    static double jitter(double amount) {
        return (R.nextDouble() * 2 - 1) * amount;
    }
}

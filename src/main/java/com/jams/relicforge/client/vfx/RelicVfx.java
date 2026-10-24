package com.jams.relicforge.client.vfx;

import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.cast.ProjectileSpec;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.visual.BeamLook;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.ConjureMotion;
import com.jams.relicforge.core.visual.GroundMotion;
import com.jams.relicforge.core.visual.LiquidShape;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;

import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.perpendiculars;
import static com.jams.relicforge.client.vfx.Fx.randomDir;
import static com.jams.relicforge.client.vfx.Fx.upward;

/**
 * Relic visuals, client side. Every recipe is built from three layers:
 *  - substance: element sprites (flames, droplets, frost, rubble, glyphs, arcs...) from
 *    {@link ElementLook}, coloured by the relic's own {@link com.jams.relicforge.core.visual.VisualProfile};
 *  - shape: solid glowing geometry from {@link WorldFx} (beams, shockwaves, domes, crescents,
 *    pillars) that gives each delivery a silhouette you can recognise at a glance;
 *  - punch: element sounds, and for big moments camera shake and a screen flash ({@link ScreenFx}).
 * Rarity scales all three: more particles, wider shapes, louder impacts.
 *
 * Readability rule kept from before: every area effect shows its exact radius on the ground,
 * as a steady ring for lasting areas and an expanding shockwave for instant ones.
 */
public final class RelicVfx {
    private RelicVfx() {}

    /** Cones hit anything within about 41 degrees of the aim (dot product 0.75 in Targeting). */
    private static final float CONE_HALF_ANGLE = (float) Math.acos(0.75);

    public static void play(VfxPacket p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Fx f = new Fx(level, p.seed(), p.elements(), p.delivery(), p.rarity());
        Vec3 a = p.a(), b = p.b();
        float r = p.radius(), s = p.strength();
        switch (p.kind()) {
            case CAST -> cast(f, a, b, s);
            // rf476: a radius is the shot's power (core.visual.BeamLook), 0 for a line that only joins two things.
            case LINE -> line(f, a, b, false, false, r);
            case BEAM -> line(f, a, b, true, false, r);
            case BURST -> burst(f, a, (int) s, r);
            case IMPACT -> impact(f, a, b, r);
            // rf121: an Aura signature's field is only its faint edge on the ground (strength below 0), never the delivery's dome.
            case RING -> {
                if (s < 0) WorldFx.edge(f.onGround(a), r, f.highlight(), 24);
                else area(f, a, r);
            }
            case CONE -> cone(f, a, b, r, s > 1 ? (float) Math.toRadians(s) / 2 : CONE_HALF_ANGLE); // rf240: a set width
            case RAIN -> rain(f, a, r, 1.0f, true);
            case ERUPTION -> eruption(f, a, r);
            case ORBIT -> OrbitRender.state(f, a, b, r);
            case ORBIT_HIT -> OrbitRender.hit(f, a, b, (int) s);
            case ORBIT_LOOSE -> OrbitRender.loose(f, a, b, (int) r, (int) s);
            case ORBIT_END -> OrbitRender.end(f, a, b);
            case VINES -> Vines.wrap(f, a, b.x, b.y, (int) Math.round(b.z));
            case SPROUT -> Vines.sprout(f, a, r);
            case KINESIS_MASS -> KinesisFx.mass(f, a, b, r);
            case KINESIS_PULL -> KinesisFx.pull(f, a, b, (int) r, (int) s);
            case KINESIS_THROW -> KinesisFx.release(f, a, b);
            case KINESIS_WHIP -> KinesisFx.whip(f, a, b, r, (int) s);
            case KINESIS_RETURN -> KinesisFx.returned(level, a, (int) s);
            case ART_WAVE, ART_THROW, ART_SEAM, ART_CUTS, ART_ROAR, ART_MARK, ART_GUARD, ART_STEP, ART_SLAM, ART_LAUNCH -> MartialFx.play(f, p);
            case SWIRL -> {
                if (s < 1) held(f, a, r, (float) (b.y - a.y));
                else swirl(f, a);
            }
            case ZONE_RAIN -> zone(f, a, r, true);
            case ZONE_PUDDLE -> zone(f, a, r, false);
            case MARKS -> marks(f, a, r, (int) s);
            case PRISON -> prison(f, a, r, s);
            case SUNDER -> sunder(f, a, r, s);
            case RUPTURE -> rupture(f, a, r);
            case SHATTER -> shatter(f, a, r);
            case CHARGE -> charge(f, a, s);
            case HEAL -> heal(f, a, b, r, s, p.elements());
            case INFUSE -> infuse(f, a, b);
            case STRIKE -> strike(f, a, b, r);
            case DASH -> dash(f, a, b, r);
            case BLINK -> blink(f, a, b, r);
            case WALL -> wall(f, a, b, r);
            case TRAP -> trap(f, a, r, false);
            case TRAP_TRIGGER -> trap(f, a, r, true);
            case SWEEP -> sweep(f, a, b, r, s > 1 ? (float) Math.toRadians(s) : (float) Math.toRadians(140));
            case SUMMON -> {
                if (s >= 0.5f) summon(f, a, r);
                else sentinelIdle(f, a);
            }
            case CONJURE -> conjure(f, a, b);
            case DISSOLVE -> dissolve(f, a, r);
            case CHAKRAM -> chakram(f, a, b, r, s);
            case SHOCKWAVE -> shockwave(f, a, r);
            case RISE -> rise(f, a, s);
            case TETHER -> tether(f, a, b, s);
            case BOON -> BoonVfx.play(f, com.jams.relicforge.core.role.BoonCue.of((int) s), a, b, r);
            case STORM_CLOUD -> stormCloud(f, a, r);
            case STORM_STRIKE -> stormStrike(f, a, b);
            case PORTAL -> portal(f, a, b, r, s);
            case FRAME_PORTAL -> framePortal(f, a, b, r, s);
            case PORTAL_CLOSE -> portalClose(f, a, b, r, s);
            case CONJURE_RISE -> conjureRise(f, a, b, (int) r, (int) s);
            case CRUMBLE -> crumble(level, a, (int) s);
            case DOMAIN_OPEN -> DomainFx.open(level, a, (int) r, (int) s, p.elements());
            case DOMAIN_CLOSE -> DomainFx.close(level, a, (int) r, s >= 0.5f, p.elements());
            case DOMAIN_STRIKE -> DomainFx.strike(level, a, b, (int) r, p.elements());
            case NULL_ZONE -> NullStones.receive(f.level, p.seed(), a, r, (int) b.x, (int) b.y);
            case DUEL_TAKE -> DuelFx.take(f.level, a, r, s);
            case DUEL_ARENA -> DuelFx.arena(f.level, p.seed(), p.elements(), a, (int) r, (int) s);
            case DUEL_RETURN -> DuelFx.giveBack(f.level, a, r, s);
            case STILL_OPEN -> StillTimeFx.open(f, a, b, r, s);
            case STILL_CLOSE -> StillTimeFx.close(f, a, b, r);
            case STILL_HIT -> StillTimeFx.hit(f, a, b, r, s >= 0.5f);
            case STAR_MARK -> StarfallFx.mark(f, a, b, r, (int) s);
            case STAR_FALL -> StarfallFx.fall(f, a, b, r, (int) s);
            case STAR_IMPACT -> StarfallFx.impact(f, a, r);
            case ARMS_LODGE -> ArmouryFx.lodge(f, a, b, (int) r, s >= 0.5f);
            case INVERSION -> InversionFx.state(f, a, b, r, (int) s);
            case USURP -> UsurpFx.play(f, a, b, r);
            case UNBOUND -> UnboundFx.state(f, a, b, (int) s);
            case PANTHEON -> PantheonFx.play(f, a, b, r, s >= 0.5f);
            case SINGULARITY -> SingularityFx.state(f, a, b, r, (int) s);
            case SINGULARITY_TEAR -> SingularityFx.tear(f, a, b, (int) s);
            case SINGULARITY_COLLAPSE -> SingularityFx.collapse(f, a, r);
            case NULL_FIELD -> NullspaceFx.field(f, a, b, r, (int) s);
            case NULL_STOP -> NullspaceFx.stop(f, a, b, r, (int) s);
            case NULL_POINT -> NullspaceFx.point(f, a, b, r, (int) s);
            case FAULT -> FaultFx.column(f, a, b, r, Math.round(s));
            case TIDE -> TideFx.front(f, a, b, r, s);
            case PERFECT_PARRY -> ForesightFx.parry(f, a, b);
            case BLIGHT -> BlightFx.play(f, a, b, Math.round(s));
            case SECOND_SKY -> SecondSkyFx.state(f, a, b, r, (int) s);
            case DOPPELGANGER -> SummonFx.doppelganger(f, a, b, r, s >= 0.5f);
            case FAMILIAR -> SummonFx.familiar(f, a, b, r, s >= 0.5f);
            case UNDOING -> UndoingFx.play(f, a, r, (int) s);
            case POSSESSION -> RideFx.possession(f, a, b, r, s >= 0.5f);
            case BEHEMOTH -> RideFx.behemoth(f, a, b, r, (int) s);
            case SIEGE -> SiegeFx.play(f, a, b, r, (int) s);
            case TRANSMUTE -> TransmuteFx.play(f, a, b, r, (int) s);
            case SLIP -> SlipFx.play(f, a, b, r, (int) s);
            case TWIN -> TwinFx.play(f, a, b, r, (int) s);
            case SHOT -> shot(f, a, b, r, Math.round(s));
            case LOOK -> DeliveryLooks.play(f, a, b, r, Math.round(s));
            case CUE -> PowerCueVfx.play(f, p);
            case WORKS -> WorksFx.play(f, a, b, r, Math.round(s));
            case ELEMENT_HIT -> ElementHitFx.play(f, a, b.x, b.y, (int) Math.round(b.z), Math.round(s));
            case SWARM -> SwarmFx.state(f, a, b, r, Math.round(s));
            case SWARM_FX -> SwarmFx.moment(f, a, b, r, Math.round(s));
            case BLOOD_POOL -> bloodPool(f, a, r, Math.round(s));
            case HELD_BEAM -> HeldBeams.receive(f, a, b, r, Math.round(s));
        }
    }

    /**
     * A hemomancy pool (rf454): blood standing on the ground, held full while the server keeps sending it. Without
     * physical effects, a few dark drops on the ground instead.
     */
    private static void bloodPool(Fx f, Vec3 ground, float radius, int rgb) {
        if (com.jams.relicforge.client.ClientConfig.physicalVfx()) {
            Liquids.pool(f.level, ground, radius, LiquidShape.BLOOD, ColorMath.mix(LiquidShape.BLOOD.rgb(), rgb, 0.45f), 30);
            return;
        }
        int n = Math.max(1, Math.round(radius * 3));
        for (int i = 0; i < n; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
            f.level.addParticle(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(
                            ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f), 1.2f),
                    ground.x + Math.cos(ang) * rr, ground.y + 0.05, ground.z + Math.sin(ang) * rr, 0, 0, 0);
        }
    }

    // --- the tempest rite (rf63) ----------------------------------------------------------------

    /**
     * A small thundercloud hanging over the bearer: slow dark puffs tinted by the element, a flicker
     * of light inside now and then, a few drops. No sound and no ring on the ground: it's company,
     * not a cast.
     */
    private static void stormCloud(Fx f, Vec3 c, float radius) {
        int dark = ColorMath.mix(f.secondary(), 0x16161E, 0.7f);
        int puffs = Math.max(2, f.count(radius * 2.5));
        for (int i = 0; i < puffs; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
            f.smoke(dark, 4.5f + RANDOM.nextFloat() * 2f, 0.28f, 24 + RANDOM.nextInt(10))
                    .setMotion(jitter(0.006), jitter(0.003), jitter(0.006))
                    .spawn(f.level, c.x + Math.cos(ang) * rr, c.y + jitter(0.25), c.z + Math.sin(ang) * rr * 0.8);
        }
        if (RANDOM.nextFloat() < 0.12f) {
            WorldFx.flash(c.add(jitter(radius * 0.6), jitter(0.2), jitter(radius * 0.6)), 0.9f, f.highlight(), 4);
        }
        if (RANDOM.nextFloat() < 0.6f) {
            double x = c.x + jitter(radius * 0.8), z = c.z + jitter(radius * 0.8);
            f.streak(0.5f, 0.25f, 9).setMotion(0, -0.55, 0).spawn(f.level, x, c.y - 0.3, z);
        }
    }

    /**
     * A standing portal (rf67): the oval itself is {@link WorldFx#portal}, held open while the server
     * keeps repeating this; around it a few motes of the element drift in from the rim and sink into
     * the middle.
     */
    private static void portal(Fx f, Vec3 c, Vec3 facing, float halfWidth, float halfHeight) {
        Vec3 normal = facing.subtract(c);
        int deep = ColorMath.mix(f.secondary(), 0x0A0614, 0.55f);
        // Held for 20 ticks per repeat (the server repeats every 8), so a late packet never lets it start shutting.
        WorldFx.portal(c, normal, halfWidth, halfHeight, deep, f.primary(), f.highlight(), 20);
        Vec3 flat = new Vec3(normal.x, 0, normal.z);
        Vec3 n = flat.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 side = new Vec3(0, 1, 0).cross(n).normalize();
        int motes = Math.max(1, f.count(2));
        for (int i = 0; i < motes; i++) {
            double q = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 from = c.add(side.scale(Math.cos(q) * halfWidth * 1.25)).add(0, Math.sin(q) * halfHeight * 1.25, 0)
                    .add(n.scale(jitter(0.3)));
            f.accent(f.anyLook()).setMotion(c.subtract(from).scale(1 / 16.0)).spawn(f.level, from.x, from.y, from.z);
        }
    }

    /** The portal pinches shut with a flash and throws a few motes out. */
    /** A Gatehouse's membrane (rf401): the portal squared off to fill its frame, without the drifting motes. */
    private static void framePortal(Fx f, Vec3 c, Vec3 facing, float halfWidth, float halfHeight) {
        int deep = ColorMath.mix(f.secondary(), 0x0A0614, 0.55f);
        WorldFx.portal(c, facing.subtract(c), halfWidth, halfHeight, deep, f.primary(), f.highlight(), 20, true);
    }

    private static void portalClose(Fx f, Vec3 c, Vec3 facing, float halfWidth, float halfHeight) {
        WorldFx.closePortal(c);
        WorldFx.flash(c, Math.max(halfWidth, halfHeight) * 1.1f, f.highlight(), 6);
        int n = f.count(8);
        for (int i = 0; i < n; i++) {
            f.accent(f.anyLook()).setMotion(randomDir().scale(0.12)).spawn(f.level, c.x, c.y, c.z);
        }
    }

    /** A thin fork of the element from the cloud to what it strikes, a small flash and a soft crack. */
    private static void stormStrike(Fx f, Vec3 from, Vec3 to) {
        WorldFx.beam(from, to, 0.1f + 0.02f * f.rarity, f.highlight(), f.primary(), 5, true);
        WorldFx.flash(to, 0.45f, f.highlight(), 5);
        int n = f.count(4);
        for (int i = 0; i < n; i++) {
            f.debris(f.anyLook(), 0.5f, 10).setMotion(randomDir().scale(0.08)).spawn(f.level, to.x, to.y, to.z);
        }
        f.impactSound(to, 0.3f);
        strikeMark(f, to, 1.2f + 0.2f * f.rarity);
    }

    // --- conjuration ----------------------------------------------------------------------------

    /** The form condenses in the hand: the element rushes in from all sides, then a bright flash and a ring. */
    private static void conjure(Fx f, Vec3 hand, Vec3 look) {
        int n = f.count(14);
        for (int i = 0; i < n; i++) {
            Vec3 start = hand.add(randomDir().scale(1.4 + RANDOM.nextDouble() * 0.6));
            f.body(f.look(i), 0.8f, 9).setMotion(hand.subtract(start).scale(1 / 9.0)).spawn(f.level, start.x, start.y, start.z);
        }
        for (int i = 0; i < f.count(5); i++) {
            Vec3 start = hand.add(randomDir().scale(1.2));
            f.streak(0.3f, 0.4f, 7).setMotion(hand.subtract(start).scale(0.14)).spawn(f.level, start.x, start.y, start.z);
        }
        WorldFx.flash(hand, 1.1f + 0.2f * f.grandeur(), f.highlight(), 10);
        WorldFx.flash(hand, 0.5f, 0xFFFFFF, 5);
        Vec3 dir = look.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : look.normalize();
        WorldFx.crescent(hand.subtract(dir.scale(0.4)), dir, 0.8f, 6.2f, 0.12f, f.primary(), 10);
        f.castSound(hand, 0.6f);
        ScreenFx.impact(hand, f.primary(), 0.12f + 0.06f * f.grandeur(), 3);
    }

    /** A conjured item coming apart: shards scatter and fade. */
    private static void dissolve(Fx f, Vec3 at, float spread) {
        for (int i = 0; i < f.count(10); i++) {
            f.debris(f.look(i), 0.7f, 16 + RANDOM.nextInt(10)).setMotion(randomDir().scale(0.05 + RANDOM.nextDouble() * 0.08).add(0, 0.03, 0))
                    .spawn(f.level, at.x + jitter(spread), at.y + jitter(spread), at.z + jitter(spread));
        }
        for (int i = 0; i < f.count(4); i++) {
            f.accent(f.anyLook()).setMotion(jitter(0.03), 0.04, jitter(0.03)).spawn(f.level, at.x, at.y, at.z);
        }
        WorldFx.flash(at, 0.6f, f.highlight(), 6);
    }

    /** The chakram, one frame: a spinning ring of light with sparks thrown off its rim. */
    private static void chakram(Fx f, Vec3 at, Vec3 motion, float size, float tick) {
        Vec3 dir = motion.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : new Vec3(motion.x, 0, motion.z).normalize();
        if (dir.lengthSqr() < 1e-6) dir = new Vec3(1, 0, 0);
        double spin = tick * 1.3;
        Vec3 blade = new Vec3(Math.cos(spin), 0, Math.sin(spin));
        WorldFx.crescent(at, blade, size, 3.4f, 0.16f, f.primary(), 3);
        WorldFx.crescent(at, blade.scale(-1), size, 3.4f, 0.16f, f.highlight(), 3);
        WorldFx.flash(at, 0.35f, f.highlight(), 3);
        for (int i = 0; i < f.count(1.5); i++) {
            double a = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 rim = at.add(Math.cos(a) * size, 0, Math.sin(a) * size);
            f.body(f.look(i), 0.6f, 8).setMotion(new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(0.12).subtract(dir.scale(0.05)))
                    .spawn(f.level, rim.x, rim.y, rim.z);
        }
        if (((int) tick) % 4 == 0) f.sound(() -> net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, at, 0.25f, 1.8f);
    }

    /** Ground shockwave: a hard ring racing out, rubble kicked up along it, the camera jolts. */
    static void shockwave(Fx f, Vec3 at, float radius) {
        Vec3 ground = f.onGround(at);
        WorldFx.shockwave(ground, radius, f.highlight(), 12);
        WorldFx.shockwave(ground, radius * 0.6f, f.primary(), 9);
        WorldFx.flash(ground.add(0, 0.3, 0), 0.9f + 0.1f * radius, f.primary(), 6);
        int n = f.count(radius * 4);
        for (int i = 0; i < n; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            double rr = radius * (0.5 + RANDOM.nextDouble() * 0.5);
            double x = ground.x + Math.cos(ang) * rr, z = ground.z + Math.sin(ang) * rr;
            f.debris(f.look(i), 0.9f, 16 + RANDOM.nextInt(8)).setMotion(Math.cos(ang) * 0.08, 0.18 + RANDOM.nextDouble() * 0.15, Math.sin(ang) * 0.08)
                    .spawn(f.level, x, f.groundY(x, ground.y, z) + 0.1, z);
        }
        groundBreak(f, ground, radius, 0.9f, Vec3.ZERO, 0.5f);
        growths(f, ground, radius, 0.8f, true);
        f.decal(f.look(), ground, Math.min(2.5f, radius * 0.6f), 50);
        f.impactSound(at, 0.8f);
        ScreenFx.impact(ground, f.primary(), 0.3f + 0.05f * radius, radius + 8);
        bentAir(f, ground.add(0, 0.2, 0), radius * 1.15f, 0.3f, true);
    }

    /** A structure rising: a pillar of light the height of the piece and debris shoved out of the ground. */
    private static void rise(Fx f, Vec3 base, float height) {
        Vec3 ground = f.onGround(base);
        if (!com.jams.relicforge.client.ClientConfig.physicalVfx()) WorldFx.pillar(ground, height + 0.5f, 0.9f, f.primary(), 12);
        WorldFx.shockwave(ground, 1.8f, f.highlight(), 10);
        groundBreak(f, ground, 1.6f, 0.5f, Vec3.ZERO, 0);
        for (int i = 0; i < f.count(10); i++) {
            f.debris(f.look(i), 1.0f, 20).setMotion(jitter(0.12), 0.2 + RANDOM.nextDouble() * 0.2, jitter(0.12))
                    .spawn(f.level, ground.x + jitter(0.8), ground.y + 0.1, ground.z + jitter(0.8));
            if (i % 3 == 0) f.smoke(ColorMath.mix(f.secondary(), 0x6B5A48, 0.5f), 3f, 0.35f, 26).setMotion(jitter(0.02), 0.02, jitter(0.02))
                    .spawn(f.level, ground.x + jitter(1.0), ground.y + 0.2, ground.z + jitter(1.0));
        }
        ScreenFx.impact(ground, f.primary(), 0.2f, 8);
    }

    /** Binding lines: a taut, glowing cord with beads of the element running along it. */
    private static void tether(Fx f, Vec3 from, Vec3 to, float strength) {
        if (strength <= 0) { // rf258: a guard or link while it lasts, re-sent every few ticks: a faint thread, no sound
            WorldFx.beam(from, to, 0.025f, f.highlight(), f.primary(), 7, false);
            Vec3 d = to.subtract(from);
            Vec3 p = from.add(d.scale(f.level.random.nextDouble()));
            f.accent(f.anyLook()).setMotion(0, 0.01, 0).spawn(f.level, p.x, p.y, p.z);
            return;
        }
        WorldFx.beam(from, to, 0.05f, f.highlight(), f.primary(), 14, false);
        Vec3 d = to.subtract(from);
        int beads = Math.max(3, (int) (d.length() * 2));
        for (int i = 0; i <= beads; i++) {
            Vec3 p = from.add(d.scale(i / (double) beads));
            f.accent(f.anyLook()).setMotion(jitter(0.01), 0.01, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(to, 0.5f, f.primary(), 6);
        f.sound(() -> net.minecraft.sounds.SoundEvents.CHAIN_PLACE, to, 0.8f, 0.8f);
    }

    // --- casting ----------------------------------------------------------------------------

    /** Muzzle: a flash at the hand, a puff of the element thrown forward, the element's cast sound. */
    private static void cast(Fx f, Vec3 hand, Vec3 look, float intensity) {
        Vec3 dir = look.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : look.normalize();
        boolean overcharged = intensity > 1.3f;
        WorldFx.flash(hand, (0.45f + 0.15f * f.grandeur()) * (overcharged ? 2.2f : 1f), f.primary(), overcharged ? 10 : 6);
        if (overcharged) {
            WorldFx.shockwave(hand.add(dir.scale(0.5)).subtract(0, 1.2, 0), 2.5f * intensity, f.highlight(), 12);
            ScreenFx.impact(hand, f.primary(), 0.35f * intensity, 10);
        }
        Vec3[] basis = perpendiculars(dir);
        int n = f.count(4);
        for (int i = 0; i < n; i++) {
            ElementLook l = f.look(i);
            Vec3 spread = basis[0].scale(jitter(0.35)).add(basis[1].scale(jitter(0.35)));
            f.body(l, 0.8f, 8 + RANDOM.nextInt(5)).setMotion(dir.add(spread).normalize().scale(0.08 + RANDOM.nextDouble() * 0.08))
                    .spawn(f.level, hand.x, hand.y, hand.z);
        }
        f.castSound(hand, 0.55f + 0.1f * f.grandeur());
        if (f.rarity >= 3) ScreenFx.impact(hand, f.primary(), 0.15f + 0.1f * f.grandeur(), 4);
    }

    /** Overcharge and shard fusing: element stuff converges on the hand, which glows brighter as it fills. */
    private static void charge(Fx f, Vec3 hand, float fraction) {
        int n = f.count(1.5 + fraction * 4);
        for (int i = 0; i < n; i++) {
            ElementLook l = f.anyLook();
            Vec3 start = hand.add(randomDir().scale(1.0 + RANDOM.nextDouble() * 0.5));
            f.body(l, 0.5f + fraction * 0.5f, 10).setMotion(hand.subtract(start).scale(1 / 10.0)).spawn(f.level, start.x, start.y, start.z);
        }
        WorldFx.flash(hand, 0.3f + fraction * 0.6f, f.primary(), 4);
        if (fraction > 0.95f && RANDOM.nextFloat() < 0.3f) WorldFx.shockwave(hand.subtract(0, 0.5, 0), 0.9f, f.highlight(), 8);
    }

    // --- projectiles ------------------------------------------------------------------------

    /**
     * Called every client tick by a projectile in flight. The renderer draws its core and ribbon; this adds substance.
     * {@code fuse} is how much of a clinging charge's fuse is left (1 to 0), or below 0 while it flies.
     */
    public static void trail(RelicGenome genome, ProjectileSpec spec, Vec3 pos, Vec3 motion, float fuse, int age) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Fx f = new Fx(level, genome.seed(), genome.elements(), genome.delivery(), genome.rarity().ordinal());
        ProjectileSpec.Look look = spec.look();
        if (fuse >= 0) {
            if (look == ProjectileSpec.Look.MINE) mineIdle(f, spec, pos, fuse, age);
            else clinging(f, pos, fuse, age);
            return;
        }
        // Pellets fly in handfuls: each sheds less so a scattershot doesn't drown the screen.
        double density = switch (look) {
            case PELLET, ARROW -> 0.4;
            case DART, MINE -> 0.7;
            case ORB -> 1.6;
            case GLOBE -> 2.2;
            default -> 1.2;
        };
        int steps = f.count(density);
        Vec3 back = motion.lengthSqr() < 1e-6 ? Vec3.ZERO : motion.normalize().scale(-1);
        for (int i = 0; i < steps; i++) {
            ElementLook l = f.look(i);
            Vec3 at = pos.subtract(motion.scale(i / (double) steps)).add(jitter(0.08), jitter(0.08), jitter(0.08));
            Vec3 drift = back.scale(0.02).add(0, l.bodyRise(), 0).add(jitter(0.01), jitter(0.01), jitter(0.01));
            f.body(l, look == ProjectileSpec.Look.PELLET ? 0.5f : 0.85f, 10 + RANDOM.nextInt(6)).setMotion(drift).spawn(level, at.x, at.y, at.z);
        }
        LiquidShape.Liquid liquid = liquid(f);
        if (liquid != null && look != ProjectileSpec.Look.PELLET && RANDOM.nextFloat() < 0.6f - 0.3f * liquid.thickness()) {
            Liquids.drop(pos.subtract(motion.scale(0.3)).add(jitter(0.12), jitter(0.12), jitter(0.12)),
                    motion.scale(0.25).add(0, -0.02, 0), 0.04f + RANDOM.nextFloat() * 0.04f, liquid, liquidColour(liquid, f.primary()));
        }
        switch (look) {
            // Flasks drip, spears and lances shed sparks, discs throw them off their rim.
            case FLASK -> {
                if (RANDOM.nextFloat() < 0.6f) f.debris(f.anyLook(), 0.6f, 16).setMotion(jitter(0.02), -0.05, jitter(0.02)).spawn(level, pos.x, pos.y, pos.z);
            }
            case SPEAR, LANCE -> {
                if (RANDOM.nextFloat() < (look == ProjectileSpec.Look.LANCE ? 0.9f : 0.5f)) {
                    f.streak(0.4f, 0.5f, 6).setMotion(back.scale(0.15).add(jitter(0.05), jitter(0.05), jitter(0.05))).spawn(level, pos.x, pos.y, pos.z);
                }
            }
            case DISC -> {
                double size = 0.45 + spec.size() * 0.6;
                for (int i = 0; i < f.count(1.0); i++) {
                    double a = age * 1.3 + RANDOM.nextDouble() * Math.PI * 2;
                    Vec3 rim = pos.add(Math.cos(a) * size, 0, Math.sin(a) * size);
                    f.body(f.look(i), 0.55f, 8).setMotion(new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(0.12).add(back.scale(0.04)))
                            .spawn(level, rim.x, rim.y, rim.z);
                }
                if (age % 4 == 0) f.sound(() -> net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, pos, 0.22f, 1.8f);
            }
            case ORB -> {
                if (RANDOM.nextFloat() < 0.35f) f.glow(1.4f, 8).setMotion(jitter(0.01), jitter(0.01), jitter(0.01)).spawn(level, pos.x, pos.y, pos.z);
            }
            case DART -> {
                // rf257: a seeking dart weaves: sparks peel off to either side in turn, with a faint chime now and then.
                Vec3[] side = perpendiculars(motion.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : motion.normalize());
                Vec3 weave = side[0].scale(Math.sin(age * 0.9) * 0.06).add(side[1].scale(Math.cos(age * 0.9) * 0.06));
                f.accent(f.anyLook()).setMotion(weave.add(back.scale(0.03))).spawn(level, pos.x, pos.y, pos.z);
                if (age % 6 == 0) f.sound(() -> net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, pos, 0.25f, 1.6f + 0.1f * RANDOM.nextFloat());
            }
            case GLOBE -> {
                // rf257: a death orb draws the air in: motes spiral down into it from all round, and it hums as it goes.
                double reach = 1.6 + spec.size();
                for (int i = 0; i < f.count(2.5); i++) {
                    Vec3 from = pos.add(randomDir().scale(reach));
                    Vec3 in = pos.subtract(from);
                    Vec3 swirl = in.cross(new Vec3(0, 1, 0)).normalize().scale(0.04);
                    f.body(f.look(i), 0.55f, 12).setMotion(in.scale(1 / 12.0).add(swirl).add(motion.scale(0.9))).spawn(level, from.x, from.y, from.z);
                }
                if (age % 20 == 0) f.sound(() -> net.minecraft.sounds.SoundEvents.BEACON_AMBIENT, pos, 0.8f, 0.5f);
                if (age % 3 == 0) f.smoke(ColorMath.mix(f.secondary(), 0x100818, 0.6f), 2.5f, 0.3f, 24).setMotion(motion.scale(0.3)).spawn(level, pos.x, pos.y, pos.z);
            }
            case ARROW -> {
                // rf257: a falling arrow hisses as it comes.
                if (age == 3) f.sound(() -> net.minecraft.sounds.SoundEvents.ARROW_SHOOT, pos, 0.3f, 1.6f + 0.3f * RANDOM.nextFloat());
            }
            default -> { }
        }
        if (RANDOM.nextFloat() < f.v.sparkle() * (look == ProjectileSpec.Look.PELLET ? 0.2f : 0.6f)) {
            f.accent(f.anyLook()).setMotion(jitter(0.03), jitter(0.03), jitter(0.03)).spawn(level, pos.x, pos.y, pos.z);
        }
    }

    /**
     * rf257: a limpet mine stuck fast: quiet but for a soft blink and click, its eye's light on the ground round it; once
     * armed, a faint ring of its reach and a slow high ping, quickening as the fuse runs down.
     */
    private static void mineIdle(Fx f, ProjectileSpec spec, Vec3 pos, float fuse, int age) {
        int gap = 6 + Math.round(24 * fuse);
        if (age % gap == 0) {
            WorldFx.flash(pos.add(0, 0.05, 0), 0.25f + 0.2f * (1 - fuse), f.highlight(), 3);
            f.sound(() -> net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(), pos, 0.25f, 1.6f + 0.4f * (1 - fuse));
            if (spec.fuseTicks() * (1 - fuse) >= ProjectileSpec.ARMING_TICKS) WorldFx.edge(f.onGround(pos), (float) spec.trip(), f.primary(), Math.max(4, gap - 1));
        }
        if (RANDOM.nextFloat() < 0.12f) f.accent(f.anyLook()).setMotion(0, 0.01, 0).spawn(f.level, pos.x, pos.y + 0.05, pos.z);
    }

    /** A clinging charge: it spits sparks and ticks, faster and higher as its fuse runs down. */
    private static void clinging(Fx f, Vec3 pos, float fuse, int age) {
        int gap = 2 + Math.round(10 * fuse);
        if (age % gap == 0) {
            f.sound(() -> net.minecraft.sounds.SoundEvents.TRIPWIRE_CLICK_ON, pos, 0.5f, 1.2f + 0.8f * (1 - fuse));
            WorldFx.flash(pos, 0.35f + 0.25f * (1 - fuse), f.highlight(), 3);
            for (int i = 0; i < f.count(1.5); i++) {
                f.accent(f.anyLook()).setMotion(randomDir().scale(0.06 + 0.06 * (1 - fuse))).spawn(f.level, pos.x, pos.y, pos.z);
            }
        }
        if (RANDOM.nextFloat() < 0.4f) {
            f.body(f.anyLook(), 0.5f, 8).setMotion(0, 0.02 + f.anyLook().bodyRise(), 0).spawn(f.level, pos.x, pos.y, pos.z);
        }
    }

    /**
     * A shot doing something in flight besides landing (rf201, VfxPacket.Kind.SHOT): glancing off a wall or a
     * creature, clinging, turning for home, being caught, splitting into fragments, or giving out.
     */
    private static void shot(Fx f, Vec3 a, Vec3 b, float r, int what) {
        switch (what) {
            case Visuals.SHOT_BOUNCE -> {
                // A hard glancing blow: a flash on the surface, sparks thrown off it, a scuff where it struck.
                float hard = Math.min(1f, r / 1.5f);
                WorldFx.flash(a, 0.45f + 0.35f * hard, f.highlight(), 5);
                for (int i = 0; i < f.count(3 + 4 * hard); i++) {
                    Vec3 dir = b.add(randomDir().scale(0.7)).normalize();
                    f.debris(f.look(i), 0.6f, 10 + RANDOM.nextInt(6)).setMotion(dir.scale(0.08 + RANDOM.nextDouble() * 0.1))
                            .spawn(f.level, a.x, a.y, a.z);
                }
                if (b.y > 0.7) f.decal(f.look(), a, 0.45f + 0.2f * hard, 40);
                f.impactSound(a, 0.2f + 0.2f * hard);
                f.sound(() -> net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT, a, 0.4f + 0.3f * hard, 1.5f);
            }
            case Visuals.SHOT_GLANCE -> {
                WorldFx.flash(a, 0.6f, f.primary(), 5);
                Vec3 along = b.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : b.normalize();
                for (int i = 0; i < f.count(4); i++) {
                    f.streak(0.35f, 0.5f, 6).setMotion(along.add(randomDir().scale(0.4)).normalize().scale(0.18)).spawn(f.level, a.x, a.y, a.z);
                }
                f.sound(() -> net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_HIT, a, 0.5f, 1.8f);
            }
            case Visuals.SHOT_STICK -> {
                WorldFx.flash(a, 0.5f, f.highlight(), 5);
                for (int i = 0; i < f.count(5); i++) {
                    f.debris(f.look(i), 0.5f, 10).setMotion(b.add(randomDir().scale(0.8)).normalize().scale(0.07)).spawn(f.level, a.x, a.y, a.z);
                }
                f.sound(() -> net.minecraft.sounds.SoundEvents.HONEY_BLOCK_PLACE, a, 0.8f, 1.3f);
                f.sound(() -> net.minecraft.sounds.SoundEvents.TRIPWIRE_ATTACH, a, 0.6f, 1.6f);
            }
            case Visuals.SHOT_TURN -> {
                WorldFx.flash(a, 0.45f, f.highlight(), 4);
                f.sound(() -> net.minecraft.sounds.SoundEvents.TRIDENT_RETURN, a, 0.6f, 1.6f);
            }
            case Visuals.SHOT_CATCH -> {
                WorldFx.flash(a, 0.5f, f.highlight(), 5);
                for (int i = 0; i < f.count(4); i++) {
                    f.body(f.look(i), 0.6f, 8).setMotion(randomDir().scale(0.04)).spawn(f.level, a.x, a.y, a.z);
                }
                f.sound(() -> net.minecraft.sounds.SoundEvents.TRIDENT_RETURN, a, 0.45f, 1.9f);
            }
            case Visuals.SHOT_SPLIT -> {
                // The shell cracks: a ring of streaks along the way the fragments go, and a sharp report.
                Vec3 n = b.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : b.normalize();
                int shards = Math.max(3, Math.round(r));
                for (int i = 0; i < shards * 2; i++) {
                    Vec3 dir = n.add(randomDir().scale(1.1)).normalize();
                    f.streak(0.5f, 0.6f, 7).setMotion(dir.scale(0.25)).spawn(f.level, a.x, a.y, a.z);
                }
                f.sound(() -> net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_BLAST, a, 0.7f, 1.3f);
            }
            case Visuals.SHOT_LOOSE -> {
                // rf257: loosed high: streaks climbing from the hand, and the patch they'll fall on marked on the ground.
                Vec3 ground = f.onGround(b);
                for (int i = 0; i < f.count(8); i++) {
                    f.streak(0.6f, 0.5f, 8).setMotion(upward(0.25).scale(0.6 + RANDOM.nextDouble() * 0.3)).spawn(f.level, a.x, a.y, a.z);
                }
                WorldFx.flash(a, 0.5f, f.highlight(), 4);
                WorldFx.edge(ground, r, f.primary(), 22);
                WorldFx.groundGlow(ground, r * 0.7f, f.highlight(), 18);
                f.sound(() -> net.minecraft.sounds.SoundEvents.ARROW_SHOOT, a, 0.8f, 0.7f);
                f.sound(() -> net.minecraft.sounds.SoundEvents.CROSSBOW_SHOOT, a, 0.6f, 1.3f);
            }
            case Visuals.SHOT_ARM -> {
                // rf257: a mine arms: a blink, a click, and its reach drawn faintly on the ground.
                WorldFx.flash(a, 0.4f, f.highlight(), 4);
                WorldFx.edge(f.onGround(a), r, f.primary(), 16);
                f.sound(() -> net.minecraft.sounds.SoundEvents.TRIPWIRE_CLICK_ON, a, 0.7f, 0.6f);
                f.sound(() -> net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(), a, 0.5f, 1.8f);
            }
            case Visuals.SHOT_TRIP -> {
                // rf257: something stepped too close: a sharp alarm chirp and a line of light to what set it off.
                WorldFx.beam(a, b, 0.06f, f.highlight(), f.primary(), 4, false);
                WorldFx.flash(a, 0.8f, 0xFFFFFF, 3);
                f.sound(() -> net.minecraft.sounds.SoundEvents.NOTE_BLOCK_PLING.value(), a, 0.9f, 2.0f);
                f.sound(() -> net.minecraft.sounds.SoundEvents.TRIPWIRE_CLICK_OFF, a, 0.8f, 1.4f);
            }
            case Visuals.SHOT_FIZZLE -> {
                for (int i = 0; i < f.count(4); i++) {
                    f.body(f.look(i), 0.7f, 10).setMotion(randomDir().scale(0.03).add(0, f.look(i).bodyRise(), 0)).spawn(f.level, a.x, a.y, a.z);
                }
            }
            default -> { }
        }
    }

    /**
     * The ground answers a hit (rf73): chunks of the real blocks around {@code ground} are thrown out to
     * tumble, bounce and settle ({@link Rubble}), and for heavy elements the turf heaves in a ring
     * ({@link Heave}). {@code power} scales both; {@code push} tips the throw along a projectile's path;
     * {@code heaveFloor} lets a ground-breaking delivery heave whatever the element.
     */
    /**
     * Bent air (rf79): force blasts bend the view through their shell; other elements only on their
     * heaviest blasts, at {@code otherStrength} (0 for force only). See {@link AirDistortion}.
     */
    static void bentAir(Fx f, Vec3 at, float radius, float otherStrength, boolean ground) {
        float s = f.is("force") ? 1.0f : otherStrength;
        if (s > 0) AirDistortion.wave(at, radius, s * (0.8f + 0.2f * f.grandeur()), ground);
    }

    static void groundBreak(Fx f, Vec3 ground, float radius, float power, Vec3 push, float heaveFloor) {
        if (!com.jams.relicforge.client.ClientConfig.physicalVfx()) return;
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (ElementLook l : f.looks) ids.add(l.id());
        GroundMotion.Profile p = GroundMotion.of(ids);
        BlockPos hit = Rubble.groundBlock(f.level, ground);
        Vec3 along = push.lengthSqr() < 1e-6 ? Vec3.ZERO : new Vec3(push.x, 0, push.z).normalize().scale(0.08);
        int n = Math.min(40, Math.round(f.count(5 + radius * 3) * p.chunks() * power));
        for (int i = 0; i < n; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * Math.max(0.4, radius * 0.45);
            Vec3 from = ground.add(Math.cos(ang) * rr, 0, Math.sin(ang) * rr);
            boolean bone = p.bone() && i % 3 == 0;
            BlockPos src = bone ? BlockPos.containing(from) : Rubble.groundBlock(f.level, from);
            if (src == null) src = hit;
            if (src == null) continue;
            BlockState state = bone ? Blocks.BONE_BLOCK.defaultBlockState() : f.level.getBlockState(src);
            double out = 0.05 + RANDOM.nextDouble() * 0.15 * (0.6 + 0.4 * power);
            Vec3 vel = new Vec3(Math.cos(ang) * out, (0.22 + RANDOM.nextDouble() * 0.3) * Math.sqrt(power), Math.sin(ang) * out).add(along);
            float size = (0.1f + RANDOM.nextFloat() * RANDOM.nextFloat() * 0.3f) * (0.75f + 0.35f * p.chunks());
            Rubble.throwChunk(f.level, state, src, from.add(0, size * 0.5 + 0.05, 0), vel, size, 60 + RANDOM.nextInt(60));
        }
        float heave = Math.max(p.heave(), heaveFloor) * Math.min(1.2f, power);
        if (heave > 0) Heave.start(f.level, ground, radius * 1.1f, heave);
    }

    /**
     * Ice relics grow real crystals where they hit the ground (rf76): one cluster at the heart and more
     * across {@code radius} (or along its edge, for a {@code ring}), each punching up as the wave
     * reaches it, standing a moment, then shattering into shards ({@link Crystals}).
     */
    static void iceGrowth(Fx f, Vec3 ground, float radius, float size, boolean ring) {
        if (!com.jams.relicforge.client.ClientConfig.physicalVfx() || !f.is("ice")) return;
        int rgb = iceColour(f);
        int hold = 26 + RANDOM.nextInt(10);
        if (!ring) Crystals.cluster(f.level, ground, size, 0, hold, rgb);
        int n = Math.min(12, ring ? Math.round(radius * 2.5f) : Math.round(radius * 1.5f));
        for (int i = 0; i < n; i++) {
            double ang = ring ? (i + RANDOM.nextDouble() * 0.4) / n * Math.PI * 2 : RANDOM.nextDouble() * Math.PI * 2;
            double rr = ring ? radius * (0.8 + RANDOM.nextDouble() * 0.15) : radius * (0.35 + 0.6 * Math.sqrt(RANDOM.nextDouble()));
            double x = ground.x + Math.cos(ang) * rr, z = ground.z + Math.sin(ang) * rr;
            Vec3 at = new Vec3(x, f.groundY(x, ground.y, z), z);
            // Rings grow outward with the heave (GroundMotion.WAVE_TICKS_PER_BLOCK).
            int delay = Math.round((float) rr * GroundMotion.WAVE_TICKS_PER_BLOCK);
            Crystals.cluster(f.level, at, size * (0.55 + RANDOM.nextDouble() * 0.45), delay, hold + delay / 2, rgb);
        }
    }

    /**
     * What the element grows out of the ground where it lands (rf133, after rf76's ice): crystals for ice,
     * bone spurs for necrotic (a ribcage for a {@code ring}), rune tablets for psychic (a standing circle
     * for a {@code ring}). {@code size} is about how tall the biggest piece stands.
     */
    static void growths(Fx f, Vec3 ground, float radius, float size, boolean ring) {
        iceGrowth(f, ground, radius, size, ring);
        if (!com.jams.relicforge.client.ClientConfig.physicalVfx()) return;
        if (f.is("necrotic")) {
            int rot = f.primary();
            int hold = 24 + RANDOM.nextInt(10);
            if (ring) {
                BoneSpurs.ribcage(f.level, ground, radius, Math.min(2.4, 0.9 + radius * 0.3) * (0.8 + 0.2 * size), 2, hold + 10, rot);
            } else {
                BoneSpurs.cluster(f.level, ground, size, 0, hold, rot);
                int extra = Math.min(4, Math.round(radius * 0.6f) - 1);
                for (int i = 0; i < extra; i++) {
                    double ang = RANDOM.nextDouble() * Math.PI * 2, rr = radius * (0.45 + 0.45 * RANDOM.nextDouble());
                    double x = ground.x + Math.cos(ang) * rr, z = ground.z + Math.sin(ang) * rr;
                    int delay = Math.round((float) rr * GroundMotion.WAVE_TICKS_PER_BLOCK);
                    BoneSpurs.cluster(f.level, new Vec3(x, f.groundY(x, ground.y, z), z), size * (0.5 + 0.3 * RANDOM.nextDouble()), delay, hold, rot);
                }
            }
        }
        if (f.is("psychic")) {
            int glow = f.highlight();
            if (ring) RuneTablets.circle(f.level, ground, radius, Math.min(1.8, 0.9 + radius * 0.2), 70, glow);
            else RuneTablets.cluster(f.level, ground, Math.max(0.9, size * (0.85 + 0.1 * Math.min(4, radius))), 56 + RANDOM.nextInt(12), glow);
        }
    }

    /** A lightning ray or bolt grounding at {@code to} burns its figure into the ground there (rf133). */
    static void strikeMark(Fx f, Vec3 to, float radius) {
        if (!f.is("lightning") || !com.jams.relicforge.client.ClientConfig.physicalVfx()) return;
        Vec3 ground = f.onGround(to);
        if (to.y - ground.y > 0.6) return;
        Scorch.lightning(f.level, ground, radius, f.highlight());
    }

    /** The relic's liquid when physical effects are on, else null (rf77). */
    static LiquidShape.Liquid liquid(Fx f) {
        if (!com.jams.relicforge.client.ClientConfig.physicalVfx()) return null;
        List<String> ids = new ArrayList<>();
        for (ElementLook l : f.looks) ids.add(l.id());
        return LiquidShape.of(ids);
    }

    /** A liquid takes a little of the relic's own colour, but stays recognisably water, blood or acid. */
    static int liquidColour(LiquidShape.Liquid liquid, int primary) {
        return ColorMath.mix(liquid.rgb(), primary, liquid.thickness() > 0.5f ? 0.12f : 0.25f);
    }

    /** Ice takes the relic's highlight only faintly: it should still read as ice. */
    private static int iceColour(Fx f) {
        return ColorMath.mix(f.highlight(), 0xBFE9FF, 0.65f);
    }

    /** A projectile lands: flash, shockwave, debris flung off the surface, a scorch or splash, the impact sound. */
    private static void impact(Fx f, Vec3 at, Vec3 motion, float splash) {
        float size = 1.0f + 0.25f * f.grandeur() + splash * 0.25f;
        WorldFx.flash(at, size, f.primary(), 8);
        Vec3 ground = f.onGround(at);
        boolean nearGround = at.y - ground.y < 1.2;
        float ring = splash > 0 ? splash : 1.4f + f.grandeur();
        WorldFx.shockwave(nearGround ? ground : at, ring, f.highlight(), splash > 0 ? 14 : 10);
        Vec3 back = motion.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : motion.normalize().scale(-1);
        int n = f.count(9 + splash * 4);
        for (int i = 0; i < n; i++) {
            ElementLook l = f.look(i);
            Vec3 dir = back.add(upward(0.6)).add(randomDir().scale(0.6)).normalize();
            f.debris(l, 0.9f, 18 + RANDOM.nextInt(10)).setMotion(dir.scale(0.12 + RANDOM.nextDouble() * 0.18)).spawn(f.level, at.x, at.y, at.z);
        }
        for (int i = 0; i < f.count(4); i++) {
            ElementLook l = f.anyLook();
            f.body(l, 1.3f, 12).setMotion(randomDir().scale(0.05).add(0, l.bodyRise(), 0)).spawn(f.level, at.x, at.y, at.z);
        }
        if (nearGround) {
            groundBreak(f, ground, ring, 0.6f + 0.15f * f.grandeur() + splash * 0.1f, motion, 0);
            growths(f, ground, Math.max(1.0f, ring * 0.5f), 1.1f + 0.4f * f.grandeur(), false);
            LiquidShape.Liquid liquid = liquid(f);
            if (liquid != null) Liquids.splash(f.level, ground, 0.9 + 0.3 * f.grandeur() + splash * 0.2, liquid, liquidColour(liquid, f.primary()), motion);
            f.decal(f.look(), ground, 0.9f + splash * 0.35f, 60 + 20 * f.rarity);
            if (splash > 0) for (int i = 1; i < f.looks.size(); i++) f.decal(f.look(i), ground.add(jitter(0.6), 0, jitter(0.6)), 0.7f, 50);
        }
        LiquidShape.Liquid airLiquid = nearGround ? null : liquid(f);
        if (airLiquid != null) Liquids.burst(at, 14, airLiquid, liquidColour(airLiquid, f.primary()));
        f.impactSound(at, 0.7f + 0.1f * f.grandeur() + splash * 0.08f);
        ScreenFx.impact(at, f.primary(), 0.18f + 0.08f * f.grandeur() + splash * 0.05f, 9);
        bentAir(f, nearGround ? ground.add(0, 0.2, 0) : at, ring * 1.6f, 0, nearGround);
    }

    /** A hit landing on one creature (hitscan, chains, payoffs): a smaller impact without the ground mark. */
    static void burst(Fx f, Vec3 at, int base, float spread) {
        int n = Math.max(4, f.count(base * 0.6));
        for (int i = 0; i < n; i++) {
            ElementLook l = f.look(i);
            f.debris(l, 0.8f, 14 + RANDOM.nextInt(8)).setMotion(randomDir().scale(0.08 + RANDOM.nextDouble() * 0.12))
                    .spawn(f.level, at.x + jitter(spread), at.y + jitter(spread), at.z + jitter(spread));
        }
        for (int i = 0; i < f.count(2); i++) {
            f.body(f.anyLook(), 1.1f, 10).setMotion(randomDir().scale(0.03)).spawn(f.level, at.x, at.y, at.z);
        }
        WorldFx.flash(at, 0.6f + 0.15f * f.grandeur(), f.primary(), 6);
        LiquidShape.Liquid liquid = liquid(f);
        if (liquid != null) Liquids.burst(at, Math.min(10, 3 + base / 4), liquid, liquidColour(liquid, f.primary()));
    }

    // --- rays -------------------------------------------------------------------------------

    /**
     * Hitscan lines and channelled beams: a solid ribbon with a scrolling core (jagged for
     * lightning and chains), element stuff streaming along it, and a sputtering contact point.
     */
    /** A line or beam; {@code forceJagged} draws it crackling whatever the element (a chain's hops, rf256). */
    static void line(Fx f, Vec3 from, Vec3 to, boolean beam, boolean forceJagged) {
        line(f, from, to, beam, forceJagged, 0);
    }

    /**
     * As above; {@code power} above 0 is the shot's damage (rf476, core.visual.BeamLook): its width follows it, a heavy
     * one leaves a white-hot core, a bigger flash and a kick at the muzzle.
     */
    static void line(Fx f, Vec3 from, Vec3 to, boolean beam, boolean forceJagged, float power) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-3) return;
        Vec3 dir = delta.scale(1 / length);
        boolean jagged = forceJagged || f.is("lightning") || f.delivery.equals("chain");
        float width = power > 0 ? BeamLook.rayWidth(power) * (beam ? BeamLook.BEAM_RAY : 1f)
                : beam ? 0.32f + 0.06f * f.rarity : 0.16f + 0.03f * f.rarity;
        int life = beam ? 7 : 9;
        if (power > 0) {
            // A shot with its power: a white-hot core down the middle of its colour, held a little longer the harder it hit.
            life += (int) Math.min(6, BeamLook.scale(power) * 2);
            WorldFx.beam(from, to, width * 0.4f, 0xFFFFFF, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.6f), life, jagged);
            float kick = BeamLook.rayKick(power);
            if (kick > 0) {
                ScreenFx.impact(from, f.highlight(), kick, 8);
                WorldFx.flash(from, width * 4, f.highlight(), 5);
                RelicVfx.bentAir(f, from.add(dir.scale(1.2)), width * 3, 0.4f, false);
            }
        }
        WorldFx.beam(from, to, width, f.highlight(), f.primary(), life, jagged);
        if (jagged && f.looks.size() > 1) WorldFx.beam(from, to, width * 0.6f, f.secondary(), f.secondary(), life, true);

        int steps = Math.max(3, f.count(length * (beam ? 0.9 : 0.6)));
        for (int i = 0; i < steps; i++) {
            ElementLook l = f.look(i);
            double t = RANDOM.nextDouble();
            Vec3 p = from.add(delta.scale(t));
            Vec3 motion = dir.scale(beam ? 0.12 : 0.03).add(jitter(0.02), l.bodyRise() + jitter(0.02), jitter(0.02));
            f.body(l, 0.7f, beam ? 6 : 10).setMotion(motion).spawn(f.level, p.x, p.y, p.z);
        }
        // Contact: debris spat back off whatever the ray touches.
        int n = f.count(beam ? 2 : 3);
        for (int i = 0; i < n; i++) {
            Vec3 back = dir.scale(-1).add(randomDir().scale(0.8)).normalize();
            f.debris(f.anyLook(), 0.7f, 12).setMotion(back.scale(0.1 + RANDOM.nextDouble() * 0.1)).spawn(f.level, to.x, to.y, to.z);
        }
        if (beam) {
            if (RANDOM.nextFloat() < 0.5f) f.impactSound(to, 0.18f);
            if (f.rarity >= 2) ScreenFx.impact(to, f.primary(), 0.06f, 6);
        } else {
            WorldFx.flash(to, power > 0 ? 0.3f + width * 2.5f : 0.5f, f.primary(), 6);
            strikeMark(f, to, 1.0f + 0.15f * f.rarity);
        }
    }

    // --- areas ------------------------------------------------------------------------------

    /**
     * Generic area pulse. Auras and domains are anchored on the caster: a steady edge, a faint
     * dome (a solid one for domains), and the element drifting inside. Areas at a point get a
     * shockwave instead of a dome.
     */
    private static void area(Fx f, Vec3 c, float radius) {
        boolean anchored = f.delivery.equals("aura") || f.delivery.equals("domain");
        Vec3 ground = f.onGround(c);
        WorldFx.edge(ground, radius, f.highlight(), 24);
        if (f.delivery.equals("domain")) {
            WorldFx.dome(ground, radius, f.primary(), 24, 0.2f + 0.05f * f.grandeur(), false);
            WorldFx.groundGlow(ground, radius, f.secondary(), 24);
            floaters(f, ground, radius, f.count(radius * 2.2), 2.5);
        } else if (anchored) {
            WorldFx.dome(ground, radius, f.primary(), 24, 0.08f + 0.04f * f.grandeur(), false);
            floaters(f, ground, radius, f.count(radius * 1.4), 1.6);
        } else {
            WorldFx.shockwave(ground, radius, f.primary(), 14);
            WorldFx.groundGlow(ground, radius * 0.9f, f.primary(), 16);
            floaters(f, ground, radius, f.count(radius * 2), 1.2);
            f.impactSound(c, 0.5f);
        }
    }

    /** Element stuff scattered over an area, moving the way the element moves. */
    private static void floaters(Fx f, Vec3 ground, float radius, int n, double height) {
        for (int i = 0; i < n; i++) {
            ElementLook l = f.look(i);
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius * 0.95;
            double x = ground.x + Math.cos(ang) * rr, z = ground.z + Math.sin(ang) * rr;
            double y = f.groundY(x, ground.y, z) + 0.1 + RANDOM.nextDouble() * height;
            Vec3 motion;
            if (l.pull()) {
                motion = new Vec3(ground.x - x, 0, ground.z - z).scale(0.03);
            } else {
                Vec3 tangent = new Vec3(-Math.sin(ang), 0, Math.cos(ang));
                motion = tangent.scale(0.02).add(0, 0.015 + l.bodyRise(), 0);
            }
            f.body(l, 0.8f, 18 + RANDOM.nextInt(10)).setMotion(motion).spawn(f.level, x, y, z);
        }
    }

    /** A flat fan of light out to the exact reach, with the element blasting through it. */
    private static void cone(Fx f, Vec3 eye, Vec3 look, float range, float halfAngle) {
        Vec3 dir = look.normalize();
        Vec3 origin = eye.add(0, -0.3, 0).add(dir.scale(0.5));
        WorldFx.fan(origin, dir, range, halfAngle, f.primary(), 12);
        Vec3[] basis = perpendiculars(dir);
        int n = f.count(14 * Math.max(1, halfAngle / CONE_HALF_ANGLE));
        double wide = Math.tan(Math.min(1.4, halfAngle)) / Math.tan(CONE_HALF_ANGLE); // a wider fan throws wider
        for (int i = 0; i < n; i++) {
            ElementLook l = f.look(i);
            Vec3 spread = basis[0].scale(jitter(0.7 * wide)).add(basis[1].scale(jitter(0.45)));
            Vec3 motion = dir.add(spread).normalize().scale(range / 12.0 * (0.6 + RANDOM.nextDouble() * 0.5));
            f.body(l, 1.1f, 12).setMotion(motion).spawn(f.level, origin.x, origin.y, origin.z);
        }
        for (int i = 0; i < f.count(5); i++) {
            Vec3 motion = dir.add(basis[0].scale(jitter(0.6))).normalize().scale(0.6 + RANDOM.nextDouble() * 0.3);
            f.streak(0.5f, 0.5f, 8).setMotion(motion).spawn(f.level, origin.x, origin.y, origin.z);
        }
        f.castSound(origin, 0.6f);
    }

    /**
     * Rain: the element falls from a dark cloud (fire rains flames, earth rains rubble, psychic
     * rains glyphs), splashing marks on the ground inside a steady edge.
     */
    private static void rain(Fx f, Vec3 c, float radius, float amount, boolean withEdge) {
        Vec3 ground = f.onGround(c);
        double top = ground.y + 6;
        int drops = f.count(radius * 2.4 * amount);
        for (int i = 0; i < drops; i++) {
            ElementLook l = f.look(i);
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
            double x = ground.x + Math.cos(ang) * rr, z = ground.z + Math.sin(ang) * rr;
            f.debris(l, 0.8f, 22).setGravityStrength(0)
                    .setMotion(jitter(0.01), -0.3 - RANDOM.nextDouble() * 0.12, jitter(0.01))
                    .spawn(f.level, x, top + RANDOM.nextDouble() * 1.5, z);
            if (i % 2 == 0) {
                f.streak(0.9f, 0.4f, 10).setMotion(0, -0.8, 0).spawn(f.level, x + jitter(0.3), top, z + jitter(0.3));
            }
        }
        // The cloud.
        int cloud = f.count(radius * 1.2 * amount);
        int dark = ColorMath.mix(f.secondary(), 0x101018, 0.6f);
        for (int i = 0; i < cloud; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
            f.smoke(dark, 6f, 0.35f, 30).setMotion(jitter(0.01), 0, jitter(0.01))
                    .spawn(f.level, ground.x + Math.cos(ang) * rr, top + 1 + jitter(0.4), ground.z + Math.sin(ang) * rr);
        }
        // Splashes.
        int marks = Math.max(1, f.count(radius * 0.3 * amount));
        for (int i = 0; i < marks; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
            f.decal(f.anyLook(), new Vec3(ground.x + Math.cos(ang) * rr, ground.y, ground.z + Math.sin(ang) * rr), 0.5f, 14);
        }
        if (withEdge) {
            WorldFx.edge(ground, radius, f.highlight(), 26);
            WorldFx.pillar(ground, 6, radius * 0.5f, f.secondary(), 10);
            f.castSound(c, 0.6f);
        }
    }

    /** A lingering zone's once-a-second refresh: steady edge and ground glow, plus rain or bubbling. */
    private static void zone(Fx f, Vec3 c, float radius, boolean rain) {
        Vec3 ground = f.onGround(c);
        WorldFx.edge(ground, radius, f.highlight(), 26);
        WorldFx.groundGlow(ground, radius, f.primary(), 26);
        if (rain) {
            rain(f, c, radius, 0.6f, false);
        } else {
            LiquidShape.Liquid liquid = liquid(f);
            // Zones repeat every 20 ticks; 30 keeps the pool full between them.
            if (liquid != null) Liquids.pool(f.level, ground, radius, liquid, liquidColour(liquid, f.primary()), 30);
            int n = f.count(radius * radius * 0.5);
            for (int i = 0; i < n; i++) {
                ElementLook l = f.look(i);
                double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
                double x = ground.x + Math.cos(ang) * rr, z = ground.z + Math.sin(ang) * rr;
                f.accent(l).setMotion(0, 0.03 + RANDOM.nextDouble() * 0.03, 0).spawn(f.level, x, f.groundY(x, ground.y, z) + 0.1, z);
                if (i % 3 == 0) f.body(l, 0.7f, 20).setMotion(0, 0.02 + l.bodyRise(), 0).spawn(f.level, x, f.groundY(x, ground.y, z) + 0.15, z);
            }
            if (RANDOM.nextFloat() < 0.5f) f.decal(f.anyLook(), ground.add(jitter(radius * 0.6), 0, jitter(radius * 0.6)), 0.6f, 30);
        }
    }

    /** The ground breaks: a pillar of the element, a shockwave, debris hurled up, cracks and dust. */
    static void eruption(Fx f, Vec3 c, float radius) {
        Vec3 ground = f.onGround(c);
        WorldFx.shockwave(ground, radius, f.highlight(), 16);
        WorldFx.edge(ground, radius, f.primary(), 20);
        WorldFx.pillar(ground, 2.5f + f.grandeur() * 2, 0.9f + f.grandeur() * 0.6f, f.primary(), 12);
        int n = f.count(radius * 5);
        for (int i = 0; i < n; i++) {
            ElementLook l = f.look(i);
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
            double x = ground.x + Math.cos(ang) * rr, z = ground.z + Math.sin(ang) * rr;
            double y = f.groundY(x, ground.y, z);
            f.debris(l, 1.1f, 24 + RANDOM.nextInt(10)).setMotion(jitter(0.06), 0.3 + RANDOM.nextDouble() * 0.3, jitter(0.06)).spawn(f.level, x, y + 0.1, z);
            if (i % 3 == 0) f.smoke(ColorMath.mix(f.secondary(), 0x6B5A48, 0.5f), 3f, 0.4f, 30)
                    .setMotion(jitter(0.02), 0.03, jitter(0.02)).spawn(f.level, x, y + 0.3, z);
        }
        groundBreak(f, ground, radius, 1.0f + 0.3f * f.grandeur(), Vec3.ZERO, 0.6f);
        growths(f, ground, radius, 1.1f + 0.5f * f.grandeur(), false);
        f.decal(f.look(), ground, Math.min(3.5f, radius * 0.8f), 80);
        for (int i = 0; i < Math.min(5, (int) radius); i++) {
            f.decal(f.anyLook(), ground.add(jitter(radius * 0.7), 0, jitter(radius * 0.7)), 1.0f, 60);
        }
        f.impactSound(c, 1.0f);
        ScreenFx.impact(ground, f.primary(), 0.4f + 0.2f * f.grandeur(), radius + 10);
        bentAir(f, ground.add(0, 0.2, 0), radius * 1.2f, 0.35f, true);
    }

    /**
     * A blessing (or a dominion) being held, sent once a second while it lasts (rf82). It used to replay
     * the whole transformation swirl, column, ring and cast sound every second, which read as a loop.
     * Now it's quiet and continuous: a few flecks of the element shed off the body, drifting the way the
     * element moves (embers rise, drops and grit fall), with lifetimes longer than the pulse so they
     * overlap into a steady trickle instead of a beat; now and then a fleck catches the light. No sound.
     *
     * @param halfWidth the creature's half width
     * @param tall      its height (older senders send 0: a person's)
     */
    private static void held(Fx f, Vec3 feet, float halfWidth, float tall) {
        double body = Math.max(0.3, halfWidth + 0.1), height = tall > 0.2 ? tall : 1.8;
        int n = 1 + RANDOM.nextInt(Math.max(1, f.count(2.5)));
        for (int i = 0; i < n; i++) {
            ElementLook l = f.anyLook();
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            double y = feet.y + height * (0.25 + RANDOM.nextDouble() * 0.65);
            double x = feet.x + Math.cos(ang) * body, z = feet.z + Math.sin(ang) * body;
            double drift = l.bodyRise() > 0 ? 0.008 + l.bodyRise() * 0.5 : -0.012;
            f.body(l, 0.32f + RANDOM.nextFloat() * 0.12f, 26 + RANDOM.nextInt(16))
                    .setMotion(Math.cos(ang) * 0.006 + jitter(0.003), drift, Math.sin(ang) * 0.006 + jitter(0.003))
                    .spawn(f.level, x, y, z);
        }
        if (RANDOM.nextFloat() < 0.2f) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            f.accent(f.anyLook()).setMotion(0, 0.004, 0)
                    .spawn(f.level, feet.x + Math.cos(ang) * body * 0.9, feet.y + height * (0.4 + RANDOM.nextDouble() * 0.4), feet.z + Math.sin(ang) * body * 0.9);
        }
    }

    /** Self transformations: the element spirals up the body inside a column of light. */
    private static void swirl(Fx f, Vec3 feet) {
        WorldFx.pillar(feet, 2.4f, 1.2f, f.primary(), 14);
        WorldFx.shockwave(feet, 1.6f, f.highlight(), 12);
        int n = f.count(14);
        double phase = RANDOM.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double t = i / (double) n, ang = phase + t * Math.PI * 6, r = 0.75 - t * 0.3;
            f.body(f.look(i), 0.9f, 16).setMotion(-Math.sin(ang) * 0.05, 0.04, Math.cos(ang) * 0.05)
                    .spawn(f.level, feet.x + Math.cos(ang) * r, feet.y + t * 2.2, feet.z + Math.sin(ang) * r);
        }
        f.castSound(feet, 0.8f);
    }

    // --- afflictions and payoffs -------------------------------------------------------------

    /** Stack markers: one element sprite per stack circling above the head, flaring at the threshold. */
    private static void marks(Fx f, Vec3 head, float width, int stacks) {
        int shown = Math.min(8, stacks);
        double phase = (f.level.getGameTime() % 360) * 0.2;
        double r = Math.max(0.3, width * 0.6);
        for (int i = 0; i < shown; i++) {
            double ang = phase + i * Math.PI * 2 / shown;
            Vec3 mark = new Vec3(head.x + Math.cos(ang) * r, head.y, head.z + Math.sin(ang) * r);
            f.body(f.look(i), stacks >= 5 ? 0.9f : 0.6f, 12).setGravityStrength(0)
                    .setMotion(0, 0, 0).spawn(f.level, mark.x, mark.y, mark.z);
            // A solid glowing bead per stack, so stacks read clearly whatever the element's sprite.
            WorldFx.flash(mark, stacks >= 5 ? 0.2f : 0.14f, f.primary(), 11);
        }
        if (stacks >= 5) WorldFx.flash(head, 0.35f, f.highlight(), 6);
    }

    /** A frost shell: a glassy sphere and frost crystals around the prisoner. */
    private static void prison(Fx f, Vec3 feet, float width, float height) {
        Vec3 mid = feet.add(0, height / 2, 0);
        if (com.jams.relicforge.client.ClientConfig.physicalVfx()) {
            // rf76: real ice rings the prisoner; the server repeats this every 10 ticks, so 16 holds it
            // standing until the prison ends, then it shatters.
            Crystals.encase(f.level, feet, width, height, 16, iceColour(f));
        } else {
            WorldFx.dome(mid, Math.max(width, height) * 0.7f, ColorMath.mix(f.highlight(), 0xCFF4FF, 0.5f), 16, 0.3f, true);
        }
        ElementLook ice = ElementLook.of("ice");
        double r = width * 0.75 + 0.2;
        for (int i = 0; i < f.count(5); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            f.body(ice, 0.8f, 14).setMotion(0, 0, 0).spawn(f.level, feet.x + Math.cos(ang) * r, feet.y + RANDOM.nextDouble() * height, feet.z + Math.sin(ang) * r);
        }
    }

    private static void sunder(Fx f, Vec3 mid, float width, float height) {
        for (int i = 0; i < f.count(3); i++) {
            f.debris(f.anyLook(), 0.8f, 16).setMotion(randomDir().multiply(1, 0.3, 1).scale(0.12))
                    .spawn(f.level, mid.x + jitter(width * 0.5), mid.y + jitter(height * 0.4), mid.z + jitter(width * 0.5));
        }
        WorldFx.flash(mid, 0.5f, f.secondary(), 5);
    }

    /** The big one: payoffs, delayed detonations, forging. Double shockwave, a bright core, a storm of debris. */
    static void rupture(Fx f, Vec3 at, float radius) {
        WorldFx.flash(at, 1.6f + radius * 0.3f, f.primary(), 12);
        WorldFx.dome(at, radius * 0.6f, f.highlight(), 10, 0.35f, true);
        Vec3 ground = f.onGround(at);
        boolean nearGround = at.y - ground.y < 2;
        WorldFx.shockwave(nearGround ? ground : at, radius, f.highlight(), 14);
        WorldFx.shockwave(nearGround ? ground : at, radius * 1.4f, f.primary(), 22);
        int n = f.count(14);
        for (int i = 0; i < n; i++) {
            f.debris(f.look(i), 1.1f, 20 + RANDOM.nextInt(10)).setMotion(randomDir().scale(0.18 + RANDOM.nextDouble() * 0.2)).spawn(f.level, at.x, at.y, at.z);
        }
        for (int i = 0; i < f.count(6); i++) {
            f.streak(0.7f, 0.6f, 10).setMotion(randomDir().scale(0.5)).spawn(f.level, at.x, at.y, at.z);
        }
        if (nearGround) {
            groundBreak(f, ground, radius, 1.0f + 0.2f * f.grandeur(), Vec3.ZERO, 0);
            growths(f, ground, radius, 1.0f + 0.3f * f.grandeur(), true);
            f.decal(f.look(), ground, Math.min(3f, radius), 70);
        }
        f.impactSound(at, 1.1f);
        ScreenFx.impact(at, f.primary(), 0.45f + 0.15f * f.grandeur(), 14);
        bentAir(f, at, radius * 1.5f, 0.45f, nearGround);
    }

    /** Frozen targets shattering, broken constructs: glass shards and a sharp ring. */
    private static void shatter(Fx f, Vec3 at, float radius) {
        ElementLook ice = ElementLook.of("ice");
        for (int i = 0; i < f.count(10); i++) {
            f.debris(ice, 1.0f, 18).setMotion(randomDir().scale(0.2 + RANDOM.nextDouble() * 0.25)).spawn(f.level, at.x, at.y, at.z);
        }
        WorldFx.flash(at, 1.0f, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f), 8);
        WorldFx.shockwave(f.onGround(at), radius, f.highlight(), 12);
        if (com.jams.relicforge.client.ClientConfig.physicalVfx()) {
            int rgb = iceColour(f);
            for (int i = 0, n = Math.min(24, f.count(12)); i < n; i++) {
                Rubble.throwShard(at.add(jitter(0.3), jitter(0.3), jitter(0.3)),
                        randomDir().scale(0.12 + RANDOM.nextDouble() * 0.16).add(0, 0.1, 0), 0.06f + RANDOM.nextFloat() * 0.1f, rgb);
            }
        }
        f.sound(ice.impactSound(), at, 0.9f, 1.1f);
        ScreenFx.impact(at, f.highlight(), 0.25f, 8);
    }

    /**
     * Healing: chips of the relic's material knit into the body (thrown from {@code from}, the healer's
     * hand, when healing someone else); see {@link Mending}. With physical VFX off, the old motes.
     */
    private static void heal(Fx f, Vec3 feet, Vec3 from, float width, float height, List<String> elements) {
        if (com.jams.relicforge.client.ClientConfig.physicalVfx()) {
            Mending.mend(f.level, feet, from, width, height, elements.isEmpty() ? "" : elements.get(0), 6 + f.rarity * 2);
            return;
        }
        int soft = ColorMath.mix(f.highlight(), 0x9CFFB0, 0.5f);
        WorldParticleBuilder motes = f.glow(0.9f, 20).setColorData(Fx.color(soft, f.highlight()));
        for (int i = 0; i < f.count(4); i++) {
            motes.setMotion(0, 0.04 + RANDOM.nextDouble() * 0.03, 0)
                    .spawn(f.level, feet.x + jitter(width), feet.y + RANDOM.nextDouble() * height, feet.z + jitter(width));
        }
    }

    // --- touch: charged strikes ----------------------------------------------------------------

    /** Touch cast: the element pours into the hand. */
    private static void infuse(Fx f, Vec3 hand, Vec3 look) {
        WorldFx.flash(hand, 0.8f, f.primary(), 10);
        int n = f.count(8);
        for (int i = 0; i < n; i++) {
            Vec3 start = hand.add(randomDir().scale(0.9 + RANDOM.nextDouble() * 0.4));
            f.body(f.look(i), 0.7f, 10).setMotion(hand.subtract(start).scale(0.1)).spawn(f.level, start.x, start.y, start.z);
        }
        f.castSound(hand, 0.7f);
    }

    /** A charged strike lands: a crescent swipe, a burst at the contact point, a shockwave at the feet. */
    static void strike(Fx f, Vec3 at, Vec3 from, float targetWidth) {
        Vec3 dir = at.subtract(from);
        if (dir.lengthSqr() < 1e-6) dir = new Vec3(1, 0, 0);
        dir = dir.normalize();
        WorldFx.crescent(at.subtract(dir.scale(0.8)), dir, 0.9f + targetWidth * 0.5f, 2.2f, 0.35f, f.primary(), 9);
        WorldFx.flash(at, 1.1f + 0.2f * f.grandeur(), f.highlight(), 8);
        WorldFx.shockwave(f.onGround(at), 1.6f + 0.4f * f.grandeur(), f.primary(), 10);
        int n = f.count(10);
        for (int i = 0; i < n; i++) {
            Vec3 d = dir.add(randomDir().scale(0.9)).normalize();
            f.debris(f.look(i), 1.0f, 16 + RANDOM.nextInt(8)).setMotion(d.scale(0.15 + RANDOM.nextDouble() * 0.15)).spawn(f.level, at.x, at.y, at.z);
        }
        for (int i = 0; i < f.count(4); i++) {
            f.streak(0.5f, 0.5f, 7).setMotion(dir.add(randomDir().scale(0.5)).normalize().scale(0.6)).spawn(f.level, at.x, at.y, at.z);
        }
        f.impactSound(at, 0.9f);
        ScreenFx.impact(at, f.primary(), 0.3f + 0.1f * f.grandeur(), 6);
        bentAir(f, at, 2.5f + 0.5f * f.grandeur(), 0, false);
    }

    /** Called every client tick for each player whose hands are infused (see InfusionFx). */
    static void handGlow(Fx f, Vec3 hand, Vec3 velocity, boolean firstPerson) {
        int n = Math.max(1, f.count(firstPerson ? 0.5 : 0.8));
        for (int i = 0; i < n; i++) {
            ElementLook l = f.look(i);
            Vec3 p = hand.add(jitter(0.12), jitter(0.12), jitter(0.12));
            f.body(l, firstPerson ? 0.4f : 0.6f, firstPerson ? 4 + RANDOM.nextInt(3) : 8 + RANDOM.nextInt(5))
                    .setMotion(velocity.scale(0.8).add(jitter(0.01), 0.01 + l.bodyRise(), jitter(0.01)))
                    .spawn(f.level, p.x, p.y, p.z);
        }
        if (!firstPerson && RANDOM.nextFloat() < 0.25f) {
            f.debris(f.anyLook(), 0.4f, 10).setMotion(jitter(0.02), 0, jitter(0.02)).spawn(f.level, hand.x, hand.y, hand.z);
        }
    }

    // --- new deliveries -----------------------------------------------------------------------

    /** Dash strike: a streak of afterimage along the path, speed lines, a shockwave where it ends. */
    private static void dash(Fx f, Vec3 from, Vec3 to, float width) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1e-3) return;
        Vec3 dir = delta.scale(1 / length);
        WorldFx.beam(from, to, 0.9f + 0.2f * f.grandeur(), f.highlight(), f.primary(), 12, f.is("lightning"));
        WorldFx.beam(from.add(0, 0.9, 0), to.add(0, 0.9, 0), 0.5f, f.highlight(), f.secondary(), 10, false);
        int n = f.count(length * 1.5);
        for (int i = 0; i < n; i++) {
            Vec3 p = from.add(delta.scale(RANDOM.nextDouble())).add(jitter(0.3), RANDOM.nextDouble() * 1.6, jitter(0.3));
            f.body(f.look(i), 0.9f, 14).setMotion(dir.scale(-0.05).add(0, f.look(i).bodyRise(), 0)).spawn(f.level, p.x, p.y, p.z);
            if (i % 2 == 0) f.streak(0.8f, 0.5f, 8).setMotion(dir.scale(0.6)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.shockwave(f.onGround(to), 2.2f, f.primary(), 12);
        WorldFx.flash(to.add(0, 1, 0), 1.2f, f.highlight(), 8);
        f.castSound(from, 0.7f);
        f.impactSound(to, 0.8f);
        ScreenFx.impact(to, f.primary(), 0.3f, 8);
        bentAir(f, f.onGround(to).add(0, 0.2, 0), 3f, 0, true);
    }

    /** Blink: an implosion where you were, an explosion where you land, a thread of light between. */
    private static void blink(Fx f, Vec3 from, Vec3 to, float radius) {
        for (Vec3 p : new Vec3[]{from, to}) WorldFx.pillar(p, 2.4f, 1.1f, f.primary(), 12);
        int n = f.count(10);
        for (int i = 0; i < n; i++) {
            Vec3 start = from.add(0, 1, 0).add(randomDir().scale(1.4));
            f.body(f.look(i), 0.8f, 10).setMotion(from.add(0, 1, 0).subtract(start).scale(0.1)).spawn(f.level, start.x, start.y, start.z);
            f.debris(f.look(i), 0.9f, 18).setMotion(upward(0.3).scale(0.15 + RANDOM.nextDouble() * 0.15)).spawn(f.level, to.x, to.y + 0.5, to.z);
        }
        WorldFx.beam(from.add(0, 1, 0), to.add(0, 1, 0), 0.12f, f.highlight(), f.primary(), 8, f.is("lightning") || f.is("void"));
        WorldFx.flash(to.add(0, 1, 0), 1.5f, f.highlight(), 10);
        WorldFx.shockwave(f.onGround(to), radius, f.primary(), 14);
        f.decal(f.look(), f.onGround(to), Math.min(2.5f, radius * 0.7f), 60);
        f.sound(() -> net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT, from, 0.6f, 1.4f);
        f.impactSound(to, 0.9f);
        ScreenFx.impact(to, f.primary(), 0.35f, radius + 8);
    }

    /** A wall rises: dust and debris along its base, cracks in the ground. b is along the wall, r its half-length. */
    private static void wall(Fx f, Vec3 center, Vec3 along, float halfLength) {
        Vec3 dir = along.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : along.normalize();
        int n = f.count(halfLength * 4);
        for (int i = 0; i < n; i++) {
            Vec3 p = f.onGround(center.add(dir.scale(jitter(halfLength))));
            f.debris(f.look(i), 1.0f, 22).setMotion(jitter(0.05), 0.25 + RANDOM.nextDouble() * 0.2, jitter(0.05)).spawn(f.level, p.x, p.y + 0.1, p.z);
            if (i % 2 == 0) f.smoke(ColorMath.mix(f.secondary(), 0x6B5A48, 0.5f), 3f, 0.35f, 26).setMotion(jitter(0.02), 0.02, jitter(0.02)).spawn(f.level, p.x, p.y + 0.3, p.z);
        }
        // The blocks themselves rise out of the ground (rf82, conjureRise); the glowing columns are only
        // the stand-in for when physical effects are off.
        boolean physical = com.jams.relicforge.client.ClientConfig.physicalVfx();
        for (int k = -1; k <= 1; k++) {
            Vec3 p = f.onGround(center.add(dir.scale(k * halfLength * 0.7)));
            f.decal(f.look(), p, 1.2f, 80);
            if (!physical) WorldFx.pillar(p, 3f, 0.8f, f.primary(), 10);
        }
        f.impactSound(center, 1.0f);
        ScreenFx.impact(center, f.primary(), 0.3f, 12);
    }

    // --- conjured blocks (rf82) ------------------------------------------------------------------

    /**
     * A conjured block travelling into place ({@link ConjuredRise}). The bottom block of a rising column
     * (one with solid ground under it) shoves up through the turf as it starts: chunks of the ground
     * thrown aside, a puff of dust, the ground heaving round it and, now and then, a grinding thud.
     */
    private static void conjureRise(Fx f, Vec3 corner, Vec3 from, int delay, int stateId) {
        BlockState state = Block.stateById(stateId);
        BlockPos pos = BlockPos.containing(corner.x + 0.5, corner.y + 0.5, corner.z + 0.5);
        if (!com.jams.relicforge.client.ClientConfig.physicalVfx()) return; // no ghost: the block just appears
        BlockPos below = pos.below();
        boolean breaksGround = from.y < -0.5 && f.level.getBlockState(below).isFaceSturdy(f.level, below, Direction.UP);
        Runnable onMove = !breaksGround ? null : () -> {
            Vec3 foot = Vec3.atBottomCenterOf(pos);
            BlockState ground = f.level.getBlockState(below);
            for (int i = 0; i < 3; i++) {
                double ang = RANDOM.nextDouble() * Math.PI * 2;
                Vec3 vel = new Vec3(Math.cos(ang) * 0.12, 0.25 + RANDOM.nextDouble() * 0.15, Math.sin(ang) * 0.12);
                Rubble.throwChunk(f.level, ground, below, foot.add(Math.cos(ang) * 0.45, 0.1, Math.sin(ang) * 0.45), vel,
                        0.12f + RANDOM.nextFloat() * 0.12f, 40 + RANDOM.nextInt(40));
            }
            for (int i = 0; i < 2; i++) {
                f.smoke(ColorMath.mix(f.secondary(), 0x6B5A48, 0.6f), 2.6f, 0.3f, 22).setMotion(jitter(0.03), 0.03, jitter(0.03))
                        .spawn(f.level, foot.x + jitter(0.6), foot.y + 0.15, foot.z + jitter(0.6));
            }
            Heave.start(f.level, foot, 1.6f, 0.35f);
            if (RANDOM.nextFloat() < 0.35f) {
                f.sound(() -> state.getSoundType().getPlaceSound(), foot, 0.7f, 0.55f);
            }
        };
        ConjuredRise.start(f.level, pos, state, from, delay, onMove);
        if (from.lengthSqr() < 1e-6 && RANDOM.nextFloat() < 0.25f) {
            Vec3 c = Vec3.atCenterOf(pos);
            f.sound(() -> state.getSoundType().getPlaceSound(), c, 0.5f, 1.3f);
        }
    }

    /**
     * A conjured block giving way, melted or broken: masonry crumbles into lit chunks of itself that tumble
     * and settle, crystal shatters into glassy shards of its colour, both over the block's own dust.
     */
    static void crumble(ClientLevel level, Vec3 center, int stateId) {
        BlockState state = Block.stateById(stateId);
        if (state.isAir()) return;
        BlockPos pos = BlockPos.containing(center);
        level.addDestroyBlockEffect(pos, state);
        if (RANDOM.nextFloat() < 0.5f) {
            var sound = state.getSoundType();
            level.playLocalSound(center.x, center.y, center.z, sound.getBreakSound(), net.minecraft.sounds.SoundSource.BLOCKS,
                    sound.getVolume() * 0.6f, sound.getPitch() * (0.8f + RANDOM.nextFloat() * 0.3f), false);
        }
        if (!com.jams.relicforge.client.ClientConfig.physicalVfx()) return;
        boolean glass = state.getBlock() instanceof com.jams.relicforge.block.RelicWallBlock w && !w.opaque();
        if (glass) {
            int rgb = com.jams.relicforge.cast.ElementStyle.ofIndex(state.getValue(com.jams.relicforge.block.RelicSpikeBlock.ELEMENT)).color();
            for (int i = 0; i < ConjureMotion.SHATTER_SHARDS; i++) {
                Vec3 out = randomDir();
                Rubble.throwShard(center.add(out.scale(0.3)), new Vec3(out.x * 0.12, 0.08 + RANDOM.nextDouble() * 0.18, out.z * 0.12),
                        0.12f + RANDOM.nextFloat() * 0.14f, rgb);
            }
            return;
        }
        for (int i = 0; i < ConjureMotion.CRUMBLE_CHUNKS; i++) {
            Vec3 at = center.add(jitter(0.35), jitter(0.35), jitter(0.35));
            Vec3 vel = new Vec3(jitter(0.08), RANDOM.nextDouble() * 0.12, jitter(0.08));
            Rubble.throwChunk(level, state, pos, at, vel, 0.18f + RANDOM.nextFloat() * 0.16f, 40 + RANDOM.nextInt(60));
        }
    }

    /** A trap glyph: armed it pulses quietly on the ground; triggered it erupts. */
    private static void trap(Fx f, Vec3 at, float radius, boolean triggered) {
        Vec3 ground = f.onGround(at);
        if (!triggered) {
            WorldFx.edge(ground, radius, f.primary(), 22);
            WorldFx.groundGlow(ground, radius * 0.5f, f.secondary(), 22);
            for (int i = 0; i < f.count(1.5); i++) {
                double ang = RANDOM.nextDouble() * Math.PI * 2;
                f.accent(f.anyLook()).setMotion(0, 0.02, 0).spawn(f.level, ground.x + Math.cos(ang) * radius * 0.8, ground.y + 0.1, ground.z + Math.sin(ang) * radius * 0.8);
            }
            return;
        }
        eruption(f, at, radius);
        WorldFx.dome(ground, radius, f.primary(), 12, 0.3f, false);
    }

    /** A sweeping arc: twin crescents fanning out in front, the element flung along the cut. */
    private static void sweep(Fx f, Vec3 origin, Vec3 look, float radius, float arc) {
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1e-6) dir = new Vec3(1, 0, 0);
        dir = dir.normalize();
        WorldFx.crescent(origin, dir, radius, arc, 0.55f + 0.1f * f.grandeur(), f.primary(), 11);
        WorldFx.crescent(origin.add(0, 0.25, 0), dir, radius * 0.75f, arc * 0.9f, 0.3f, f.secondary(), 9);
        int n = f.count(12);
        double yaw = Math.atan2(dir.z, dir.x);
        for (int i = 0; i < n; i++) {
            double a = yaw - arc / 2 + arc * RANDOM.nextDouble();
            Vec3 p = origin.add(Math.cos(a) * radius, jitter(0.2), Math.sin(a) * radius);
            Vec3 tangent = new Vec3(-Math.sin(a), 0, Math.cos(a));
            f.body(f.look(i), 0.9f, 12).setMotion(tangent.scale(0.12).add(Math.cos(a) * 0.05, 0, Math.sin(a) * 0.05)).spawn(f.level, p.x, p.y, p.z);
        }
        if (arc < Math.toRadians(100)) {
            // rf257: a tight arc is a thrust as much as a cut: a spear of light driven along the middle, a sharper ring.
            Vec3 tip = origin.add(dir.scale(radius * 1.05));
            WorldFx.beam(origin.add(dir.scale(0.4)), tip, 0.14f + 0.03f * f.rarity, f.highlight(), f.primary(), 7, false);
            for (int i = 0; i < f.count(6); i++) {
                f.streak(0.5f, 0.5f, 6).setMotion(dir.scale(0.45 + RANDOM.nextDouble() * 0.2).add(jitter(0.05), jitter(0.05), jitter(0.05)))
                        .spawn(f.level, origin.x, origin.y, origin.z);
            }
            WorldFx.flash(tip, 0.5f, f.highlight(), 5);
            f.sound(() -> net.minecraft.sounds.SoundEvents.TRIDENT_THROW, origin, 0.6f, 1.5f);
        }
        f.castSound(origin, 0.8f);
        f.sound(() -> net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, origin, 0.8f, arc < Math.toRadians(100) ? 1.3f : 0.8f);
    }

    /**
     * A sentinel hanging in the air: a pulsing core with the element orbiting it, and a faint
     * thread of light down to the ground so you can see where it stands.
     */
    private static void sentinelIdle(Fx f, Vec3 at) {
        float t = (f.level.getGameTime() % 40) / 40f;
        WorldFx.flash(at, 0.55f + 0.1f * (float) Math.sin(t * Math.PI * 2), f.primary(), 11);
        WorldFx.flash(at, 0.25f, f.highlight(), 11);
        Vec3 ground = f.onGround(at);
        WorldFx.beam(ground, at, 0.08f, f.highlight(), f.primary(), 11, false);
        WorldFx.edge(ground, 0.6f, f.primary(), 11);
        for (int i = 0; i < f.count(1.5); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 p = at.add(Math.cos(ang) * 0.6, jitter(0.3), Math.sin(ang) * 0.6);
            f.body(f.look(i), 0.6f, 12).setMotion(-Math.sin(ang) * 0.05, 0, Math.cos(ang) * 0.05).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A construct is summoned: it condenses out of the element in a column of light. */
    private static void summon(Fx f, Vec3 at, float size) {
        WorldFx.pillar(f.onGround(at), 3f, 1.2f, f.primary(), 16);
        WorldFx.shockwave(f.onGround(at), 2.5f, f.highlight(), 14);
        WorldFx.flash(at, 1.4f, f.highlight(), 10);
        int n = f.count(12);
        for (int i = 0; i < n; i++) {
            Vec3 start = at.add(randomDir().scale(1.6));
            f.body(f.look(i), 0.9f, 12).setMotion(at.subtract(start).scale(0.08)).spawn(f.level, start.x, start.y, start.z);
        }
        f.castSound(at, 0.9f);
        f.sound(() -> net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, at, 0.6f, 1.6f);
    }
}

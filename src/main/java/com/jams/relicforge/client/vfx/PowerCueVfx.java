package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.core.visual.ProcTheme;
import com.jams.relicforge.network.VfxPacket;
import com.jams.relicforge.registry.ModParticles;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.RegistryObject;
import team.lodestar.lodestone.systems.easing.Easing;
import team.lodestar.lodestone.systems.particle.SimpleParticleOptions;
import team.lodestar.lodestone.systems.particle.builder.WorldParticleBuilder;
import team.lodestar.lodestone.systems.particle.data.GenericParticleData;
import team.lodestar.lodestone.systems.particle.data.spin.SpinParticleData;
import team.lodestar.lodestone.systems.particle.render_types.LodestoneWorldParticleRenderType;
import team.lodestar.lodestone.systems.particle.world.type.LodestoneWorldParticleType;

import java.util.function.Supplier;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * The newer powers' small moments (rf256, core.visual.PowerCue), each with its own recipe in the relic's colours:
 * taunts and calms, senses and shapes, mends broken and deaths refused, summons bound and fading, items turned, the
 * sky called, resources filling and venting, holds, kits and aim marks, and rules going off in a look of their own
 * (core.visual.ProcTheme). Built from the same layers as every other relic visual: element sprites, solid shapes
 * from {@link WorldFx}, sounds.
 */
final class PowerCueVfx {
    private PowerCueVfx() {}

    /** Theme colours, mixed into the relic's own so a holy flash is still that relic's. */
    private static final int GOLD = 0xFFE7A0, SILVER = 0xCFE0FF, INK = 0x0C0A14, EMBER = 0xFF8A2B, ICE = 0xBFEFFF, SEA = 0x4FB4E8,
            BLOOD = 0xB0122A, LEAF = 0x6FCF5A, MANA = 0x5FA8FF, STAMINA = 0xA6E36B, LIFE_GREEN = 0x9CFFB0, STORM = 0xC8D8FF,
            SOUL = 0x5FE3E8, VOID_PURPLE = 0x6A3DB8, STONE = 0x8A8070, RUNE_BLUE = 0x9FB8FF;

    static void play(Fx f, VfxPacket p) {
        int code = Math.round(p.strength());
        PowerCue cue = PowerCue.of(code & 255);
        int theme = code >> 8;
        Vec3 a = p.a(), b = p.b();
        float r = p.radius();
        int rgb = (int) p.seed() & 0xFFFFFF; // the resource cues' colour
        switch (cue) {
            case TAUNT -> taunt(f, a, b, r);
            case PACIFY -> pacify(f, a, r);
            case PACIFY_BREAK -> pacifyBreak(f, a, r);
            case TAME -> tame(f, a, r);
            case REVEAL -> reveal(f, a, r);
            case SCRY -> scry(f, a, b);
            case IMAGES -> images(f, a, Math.max(1, Math.round(r)));
            case SHAPE -> shape(f, a, r, theme > 0);
            case MEND_BREAK -> mendBreak(f, a, r);
            case UNDYING_ARM -> undyingArm(f, a, r);
            case UNDYING_SAVE -> undyingSave(f, a, r);
            case REVIVE -> revive(f, a);
            case SUMMON_BOUND -> summonBound(f, a, b, r, theme);
            case SUMMON_FADE -> summonFade(f, a, r);
            case TRANSMUTE -> transmute(f, a, r);
            case REPAIR -> repair(f, a);
            case STEAL -> steal(f, a, b);
            case GIVE -> give(f, a);
            case RESOURCE_GAIN -> resourceGain(f, a, rgb);
            case RESOURCE_SPEND -> resourceSpend(f, a, rgb, r >= 0.5f);
            case RESOURCE_FULL -> resourceFull(f, a, rgb);
            case OVERHEAT -> overheat(f, a, rgb);
            case VENTING -> venting(f, a, rgb);
            case HOLD_READY -> holdReady(f, a);
            case KIT_STEP -> kitStep(f, a, Math.round(r), theme);
            case KIT_FINISH -> kitFinish(f, a, Math.round(r));
            case AIM_MARK -> aimMark(f, a, r);
            case AIM_HELD -> aimHeld(f, a, r, theme);
            case PROC -> proc(f, ProcTheme.of(theme), a, b, 1f, true);
            case EMPOWER -> empower(f, a, ProcTheme.of(theme));
            case REFUND -> refund(f, a, r >= 0.5f);
            case BOON -> boon(f, a, r);
            case SWING -> swing(f, a, b, r, theme);
            case CATACLYSM -> cataclysm(f, a, r);
            case ARC_HOP -> arcHop(f, a, b);
            case SOUL_WAIT -> soulWait(f, a, rgb);
            case SHRUG -> shrug(f, a, b, r, rgb);
            case FIZZLE -> fizzle(f, a, rgb);
            case BREAK_FREE -> breakFree(f, a, b, r, theme, rgb);
            case STUNNED -> stunned(f, a, r, rgb);
            case DAZED -> dazed(f, a, r, rgb);
            case FALTER -> falter(f, a, b, rgb);
            case CRIT -> crit(f, a, r, rgb);
            case SIGIL_GROW -> sigilGrow(f, a, theme > 0, rgb);
            case SIGIL_SWEEP -> sigilSweep(f, a, b, r, rgb);
            case RESIST -> resist(f, a, r);
            case DEFLECT -> deflect(f, a, b);
            case LATER -> later(f, a);
            case CLOUD -> cloud(f, a, r);
            case THRALL_RISE -> thrallRise(f, a, r);
            case GRAVE_MARK -> graveMark(f, a, r);
            case THRALL_CRUMBLE -> thrallCrumble(f, a, r, theme > 0);
            case GRAFT -> graft(f, a);
            case RELEASE -> release(f, a, b, r, theme);
            case SEAL -> seal(f, a, b, r, theme);
            case RELEASE_AURA -> releaseAura(f, a, r, theme);
            case SPIRIT_CUT -> spiritCut(f, a, b);
            case FIGHT_PLATE -> FightVfx.plate(f, a, b, r, theme, rgb);
            case FIGHT_PLATE_HIT -> FightVfx.plateHit(f, a, b, r, rgb);
            case FIGHT_PLATE_BREAK -> FightVfx.plateBreak(f, a, b, r, rgb);
            case FIGHT_ADAPT -> FightVfx.adapt(f, a, b, r, theme, rgb);
            case FIGHT_RESIST -> FightVfx.resist(f, a, b, r, rgb);
            case FIGHT_LINE -> FightVfx.line(f, a, b, r, rgb);
            case FIGHT_GROUND -> FightVfx.ground(f, a, b, theme > 0, rgb);
            case FIGHT_REEL -> FightVfx.reel(f, a, b, theme > 0, rgb);
            case FIGHT_SWEEP -> FightVfx.sweep(f, a, r, theme > 0, rgb);
            case FIGHT_SHRUG -> FightVfx.shrug(f, a, b, r, rgb);
            case FIGHT_WARD -> FightVfx.ward(f, a, b, r, theme > 0, rgb);
            case FIGHT_WARD_HIT -> FightVfx.wardHit(f, a, b, r, rgb);
            case FIGHT_WARD_BREAK -> FightVfx.wardBreak(f, a, b, r, rgb);
            case FIGHT_KNOT -> FightVfx.knot(f, a, b, theme > 0, rgb);
            case PROP -> FloorPropVfx.play(f, a, b, r, theme);
            case STATION -> StationVfx.play(f, a, b, r, com.jams.relicforge.core.visual.StationMove.of(theme), rgb);
            case SCENE -> SceneVfx.play(f, a, b, r, theme, rgb);
            case CREW_COMBO -> CrewVfx.combo(f, a, b, r, theme, rgb);
            case CREW_REVIVE -> CrewVfx.revive(f, a, b, rgb);
            case WOUND_RUPTURE -> WoundVfx.rupture(f, a, r, theme);
            case WOUND_IMPACT -> WoundVfx.impact(f, a, b, r);
            case WOUND_BARBS -> WoundVfx.barbs(f, a, b, r, theme);
            case WOUND_BLEED -> WoundVfx.bleed(f, a, r, theme > 0);
            case WOUND_SHRAPNEL -> WoundVfx.shrapnel(f, a, b, r, theme);
            case WOUND_HONE -> WoundVfx.hone(f, a, b, r, theme);
            case WOUND_HAYMAKER -> WoundVfx.haymaker(f, a, theme);
            case WOUND_HEAVY -> WoundVfx.heavy(f, a, b, r, theme);
            case WOUND_CATALYST -> WoundVfx.catalyst(f, a, r, rgb);
            case WOUND_SPILL -> WoundVfx.spill(f, a, b);
            case WOUND_BREACH -> WoundVfx.breach(f, a, b, r);
            case WOUND_GRIEVOUS -> WoundVfx.grievous(f, a, r, theme > 0);
            case WOUND_AFTERSHOCK -> WoundVfx.aftershock(f, a, r, theme > 0);
        }
    }

    // --- helpers --------------------------------------------------------------------------------

    /** One of our own sprites (glyphs, shards, leaves...) in set colours. */
    static WorldParticleBuilder sprite(RegistryObject<LodestoneWorldParticleType> type, int from, int to, float scale, int life) {
        return WorldParticleBuilder.create(type)
                .setColorData(Fx.color(from, to))
                .setScaleData(GenericParticleData.create(scale * 0.6f, scale, 0f).setEasing(Easing.SINE_OUT, Easing.SINE_IN).build())
                .setTransparencyData(GenericParticleData.create(0.9f, 1f, 0f).setEasing(Easing.SINE_OUT, Easing.QUAD_IN).build())
                .setSpinData(SpinParticleData.create(0.15f).randomSpinOffset(RANDOM).build())
                .setSpritePicker(SimpleParticleOptions.ParticleSpritePicker.RANDOM_SPRITE)
                .setRenderType(LodestoneWorldParticleRenderType.TRANSPARENT)
                .setLifetime(life)
                .enableNoClip();
    }

    /** A soft glowing mote in a set colour. */
    static WorldParticleBuilder mote(Fx f, int from, int to, float scale, int life) {
        return f.glow(scale, life).setColorData(Fx.color(from, to));
    }

    private static int tint(Fx f, int theme, float t) {
        return ColorMath.mix(f.highlight(), theme, t);
    }

    private static void sound(Fx f, Supplier<SoundEvent> s, Vec3 at, float volume, float pitch) {
        f.sound(s, at, volume, pitch);
    }

    /** Points round a horizontal circle. */
    private static Vec3 around(Vec3 c, double radius, double angle) {
        return c.add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    // --- mob control --------------------------------------------------------------------------------

    /** A taunted creature: a vein of anger flares over its head and a hot thread snaps from it to whoever it now faces. */
    private static void taunt(Fx f, Vec3 head, Vec3 at, float width) {
        int hot = ColorMath.mix(f.highlight(), 0xFF3020, 0.55f);
        Vec3 top = head.add(0, 0.25, 0);
        for (int i = 0; i < 2; i++) {
            Vec3 d = new Vec3(i == 0 ? 0.28 : -0.28, 0.28, 0);
            WorldFx.beam(top.subtract(d), top.add(d), 0.07f, 0xFFFFFF, hot, 8, true);
        }
        WorldFx.flash(top, 0.6f, hot, 6);
        if (at.distanceToSqr(head) > 0.5 && at.distanceToSqr(head) < 30 * 30) {
            WorldFx.beam(head, at, 0.04f, hot, ColorMath.mix(hot, 0x000000, 0.3f), 7, true);
        }
        for (int i = 0; i < f.count(5); i++) {
            f.streak(0.4f, 0.4f, 6).setColorData(Fx.color(hot, f.primary())).setMotion(randomDir().scale(0.15)).spawn(f.level, top.x, top.y, top.z);
        }
        WorldFx.shockwave(f.onGround(head.add(0, -1, 0)), 0.8f + width, hot, 8);
    }

    /** A calmed creature: a soft halo settles over its head and motes drift down round it. */
    private static void pacify(Fx f, Vec3 head, float width) {
        int soft = ColorMath.mix(f.highlight(), 0xFFF2F8, 0.6f);
        Vec3 halo = head.add(0, 0.45, 0);
        WorldFx.edge(halo, 0.35f + width * 0.2f, soft, 30);
        WorldFx.flash(halo, 0.5f, soft, 8);
        for (int i = 0; i < f.count(8); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 p = around(halo, 0.4 + width * 0.3, ang);
            mote(f, soft, f.primary(), 0.35f, 26).setMotion(jitter(0.005), -0.025, jitter(0.005)).spawn(f.level, p.x, p.y, p.z);
        }
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, head, 0.9f, 0.7f);
    }

    /** The peace broken: the halo cracks apart. */
    private static void pacifyBreak(Fx f, Vec3 head, float width) {
        Vec3 halo = head.add(0, 0.45, 0);
        int soft = ColorMath.mix(f.highlight(), 0xFFF2F8, 0.6f);
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4;
            Vec3 p = around(halo, 0.35 + width * 0.2, ang);
            Rubble.throwShard(p, new Vec3(Math.cos(ang) * 0.08, 0.05 + RANDOM.nextDouble() * 0.06, Math.sin(ang) * 0.08), 0.06f, soft);
        }
        WorldFx.flash(halo, 0.7f, ColorMath.mix(soft, 0xFF3020, 0.4f), 5);
        sound(f, () -> SoundEvents.AMETHYST_CLUSTER_BREAK, head, 0.8f, 1.4f);
    }

    /** A creature bound to you: light spirals up it and closes into a ring at its feet. */
    private static void tame(Fx f, Vec3 middle, float width) {
        Vec3 feet = f.onGround(middle.add(0, -0.5, 0));
        int warm = ColorMath.mix(f.highlight(), GOLD, 0.4f);
        for (int i = 0; i < f.count(14); i++) {
            double ang = i * 0.9;
            Vec3 p = around(feet, width * 0.7 + 0.2, ang);
            mote(f, warm, f.primary(), 0.45f, 18).setMotion(-Math.sin(ang) * 0.04, 0.06 + i * 0.002, Math.cos(ang) * 0.04).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.edge(feet.add(0, 0.05, 0), width + 0.5f, warm, 24);
        WorldFx.flash(middle, 0.9f, warm, 7);
    }

    // --- senses and shapes --------------------------------------------------------------------------

    /** Senses opening: the eyes catch the light and a ring of sight rolls out across the ground. */
    private static void reveal(Fx f, Vec3 eyes, float radius) {
        Vec3 ground = f.onGround(eyes.add(0, -1.6, 0));
        WorldFx.flash(eyes, 0.5f, f.highlight(), 8);
        WorldFx.shockwave(ground.add(0, 0.05, 0), Math.min(16f, Math.max(4f, radius)), f.highlight(), 22);
        WorldFx.edge(ground.add(0, 0.05, 0), 1.2f, f.primary(), 18);
        for (int i = 0; i < f.count(10); i++) {
            Vec3 start = eyes.add(randomDir().scale(1.6));
            sprite(ModParticles.GLYPH, f.highlight(), f.primary(), 0.14f, 12).setMotion(eyes.subtract(start).scale(1 / 12.0)).spawn(f.level, start.x, start.y, start.z);
        }
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_RESONATE, eyes, 0.9f, 0.8f);
        sound(f, () -> SoundEvents.ENDER_EYE_LAUNCH, eyes, 0.4f, 1.4f);
    }

    /** Sight sent into another: a thread of light from eye to eye and a ring of glyphs round the creature's head. */
    private static void scry(Fx f, Vec3 eyes, Vec3 theirs) {
        WorldFx.beam(eyes, theirs, 0.04f, f.highlight(), f.primary(), 12, false);
        WorldFx.flash(theirs, 0.7f, f.highlight(), 10);
        for (int i = 0; i < f.count(10); i++) {
            double ang = i * Math.PI * 2 / 10;
            Vec3 p = around(theirs, 0.6, ang);
            sprite(ModParticles.GLYPH, f.highlight(), f.secondary(), 0.12f, 16).setMotion(-Math.sin(ang) * 0.04, 0.005, Math.cos(ang) * 0.04).spawn(f.level, p.x, p.y, p.z);
        }
        Vec3 d = theirs.subtract(eyes);
        for (int i = 0; i < f.count(6); i++) {
            Vec3 p = eyes.add(d.scale(RANDOM.nextDouble()));
            f.accent(f.anyLook()).setMotion(d.normalize().scale(0.1)).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** Mirror images spun out: a pale double rises at each place an image will stand, wrapped in ink. */
    private static void images(Fx f, Vec3 feet, int count) {
        int ink = ColorMath.mix(f.secondary(), INK, 0.7f), pale = ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f);
        for (int i = 0; i < count; i++) {
            Vec3 p = f.onGround(around(feet, 1.6, i * Math.PI * 2 / count));
            WorldFx.pillar(p, 2.1f, 0.35f, pale, 10);
            for (int k = 0; k < f.count(5); k++) {
                f.smoke(ink, 0.5f, 0.55f, 18).setMotion(jitter(0.02), 0.04, jitter(0.02)).spawn(f.level, p.x + jitter(0.3), p.y + RANDOM.nextDouble() * 1.8, p.z + jitter(0.3));
            }
        }
        WorldFx.edge(feet.add(0, 0.05, 0), 1.6f, f.primary(), 20);
        AirDistortion.wave(feet.add(0, 1, 0), 2.2f, 0.4f, false);
        sound(f, () -> SoundEvents.ILLUSIONER_PREPARE_MIRROR, feet, 0.9f, 1.0f);
    }

    /** A shape put on (ink swallows the body, the element spirals through it) or shed (the ink peels away). */
    private static void shape(Fx f, Vec3 middle, float height, boolean takes) {
        int ink = ColorMath.mix(f.secondary(), INK, 0.65f);
        Vec3 feet = middle.add(0, -height / 2, 0);
        for (int i = 0; i < f.count(20); i++) {
            Vec3 p = feet.add(jitter(0.4), RANDOM.nextDouble() * height, jitter(0.4));
            Vec3 out = new Vec3(p.x - middle.x, 0, p.z - middle.z);
            Vec3 v = takes ? out.scale(-0.08).add(0, 0.02, 0) : out.scale(0.12).add(0, 0.03, 0);
            f.smoke(ink, 0.6f, 0.6f, 18 + RANDOM.nextInt(8)).setMotion(v).spawn(f.level, p.x + (takes ? out.x * 2 : 0), p.y, p.z + (takes ? out.z * 2 : 0));
        }
        double phase = RANDOM.nextDouble() * Math.PI * 2;
        for (int i = 0; i < f.count(10); i++) {
            double ang = phase + i * 0.8;
            Vec3 p = around(feet, 0.55, ang).add(0, i * height / 10, 0);
            f.body(f.look(i), 0.6f, 12).setMotion(-Math.sin(ang) * 0.05, 0.03, Math.cos(ang) * 0.05).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.pillar(feet, height + 0.3f, 0.5f, f.primary(), takes ? 12 : 8);
        if (takes) AirDistortion.wave(middle, 1.5f, 0.4f, false);
        sound(f, () -> SoundEvents.ILLUSIONER_MIRROR_MOVE, middle, 0.8f, takes ? 0.9f : 1.2f);
    }

    // --- mend, undying, revive ------------------------------------------------------------------------

    /** A mend broken by a blow: its healing threads snap off the body and gutter out. */
    private static void mendBreak(Fx f, Vec3 middle, float width) {
        int soft = ColorMath.mix(f.highlight(), LIFE_GREEN, 0.5f);
        for (int i = 0; i < f.count(8); i++) {
            Vec3 d = randomDir().multiply(1, 0.5, 1).normalize();
            f.streak(0.5f, 0.4f, 8).setColorData(Fx.color(soft, 0x404040)).setMotion(d.scale(0.2)).spawn(f.level, middle.x + d.x * width, middle.y, middle.z + d.z * width);
        }
        for (int i = 0; i < f.count(4); i++) {
            f.smoke(0x606060, 0.6f, 0.4f, 16).setMotion(jitter(0.01), 0.03, jitter(0.01)).spawn(f.level, middle.x + jitter(width), middle.y, middle.z + jitter(width));
        }
        WorldFx.flash(middle, 0.5f, ColorMath.mix(soft, 0x303030, 0.5f), 5);
        sound(f, () -> SoundEvents.BEACON_DEACTIVATE, middle, 0.5f, 1.7f);
        sound(f, () -> SoundEvents.AMETHYST_CLUSTER_BREAK, middle, 0.4f, 0.7f);
    }

    /** Undying takes hold: a ring of light circles the chest and climbs, and stays faintly as a halo. */
    private static void undyingArm(Fx f, Vec3 feet, float height) {
        int gold = ColorMath.mix(f.highlight(), GOLD, 0.5f);
        Vec3 chest = feet.add(0, height * 0.6, 0);
        for (int i = 0; i < f.count(16); i++) {
            double ang = i * Math.PI * 2 / 16;
            Vec3 p = around(chest, 0.6, ang);
            mote(f, gold, f.primary(), 0.4f, 20).setMotion(-Math.sin(ang) * 0.05, 0.05, Math.cos(ang) * 0.05).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.edge(feet.add(0, height + 0.3, 0), 0.32f, gold, 30);
        WorldFx.pillar(feet, height + 0.5f, 0.35f, gold, 10);
        sound(f, () -> SoundEvents.BEACON_POWER_SELECT, chest, 0.6f, 1.5f);
    }

    /** Undying spent: the killing blow is thrown back in a blaze of the relic's light. */
    private static void undyingSave(Fx f, Vec3 feet, float height) {
        int gold = ColorMath.mix(f.highlight(), GOLD, 0.5f);
        Vec3 chest = feet.add(0, height * 0.6, 0);
        WorldFx.flash(chest, 2.0f, gold, 10);
        WorldFx.shockwave(f.onGround(feet).add(0, 0.05, 0), 3.5f, gold, 16);
        WorldFx.pillar(f.onGround(feet), 6f, 1.0f, gold, 16);
        for (int i = 0; i < f.count(24); i++) {
            Vec3 d = randomDir();
            mote(f, gold, f.primary(), 0.6f, 24).setMotion(d.scale(0.18).add(0, 0.05, 0)).spawn(f.level, chest.x, chest.y, chest.z);
            if (i % 3 == 0) f.body(f.look(i), 0.7f, 16).setMotion(d.scale(0.12)).spawn(f.level, chest.x, chest.y, chest.z);
        }
        ScreenFx.impact(chest, gold, 0.4f, 12);
        AirDistortion.wave(chest, 3f, 0.6f, false);
    }

    /** Someone brought back: a column of light, souls gathering up into it, and the ground ringing. */
    private static void revive(Fx f, Vec3 spot) {
        Vec3 ground = f.onGround(spot);
        int pale = ColorMath.mix(f.highlight(), SOUL, 0.35f);
        WorldFx.pillar(ground, 8f, 1.2f, pale, 20);
        WorldFx.shockwave(ground.add(0, 0.05, 0), 3f, pale, 16);
        WorldFx.edge(ground.add(0, 0.05, 0), 1.5f, f.primary(), 30);
        WorldFx.flash(spot.add(0, 1, 0), 1.8f, pale, 10);
        for (int i = 0; i < f.count(24); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = 1 + RANDOM.nextDouble() * 2;
            Vec3 p = around(ground, rr, ang).add(0, 0.2, 0);
            mote(f, pale, f.primary(), 0.5f, 22).setMotion(Math.cos(ang) * -0.05, 0.08 + RANDOM.nextDouble() * 0.05, Math.sin(ang) * -0.05).spawn(f.level, p.x, p.y, p.z);
        }
        sound(f, () -> SoundEvents.SOUL_ESCAPE, spot, 1f, 0.8f);
    }

    // --- summons -----------------------------------------------------------------------------------------

    /**
     * A summon's binding: soul-fire motes of the relic curl up round its feet and, near its owner, a faint thread
     * runs between them. In its last seconds it flickers, more the less time it has.
     */
    private static void summonBound(Fx f, Vec3 feet, Vec3 owner, float height, int left) {
        int soul = ColorMath.mix(f.highlight(), SOUL, 0.3f);
        for (int i = 0; i < 2; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 p = around(feet, 0.4 + RANDOM.nextDouble() * 0.2, ang).add(0, 0.05, 0);
            mote(f, soul, f.primary(), 0.3f, 18).setMotion(-Math.sin(ang) * 0.02, 0.035, Math.cos(ang) * 0.02).spawn(f.level, p.x, p.y, p.z);
        }
        if (RANDOM.nextFloat() < 0.35f && owner.distanceToSqr(feet) < 16 * 16) {
            Vec3 from = feet.add(0, height * 0.6, 0), d = owner.subtract(from);
            for (int i = 1; i < 4; i++) {
                Vec3 p = from.add(d.scale(i / 4.0 + jitter(0.04)));
                f.accent(f.anyLook()).setMotion(d.normalize().scale(0.02)).spawn(f.level, p.x, p.y, p.z);
            }
        }
        if (left < 60) {
            float fading = 1 - left / 60f;
            if (RANDOM.nextFloat() < 0.3f + fading * 0.6f) WorldFx.flash(feet.add(0, height * 0.5, 0), 0.4f + height * 0.3f, soul, 3);
            for (int i = 0; i < Math.round(1 + fading * 4); i++) {
                f.smoke(ColorMath.mix(f.secondary(), INK, 0.6f), 0.5f, 0.4f, 16)
                        .setMotion(jitter(0.01), 0.04, jitter(0.01)).spawn(f.level, feet.x + jitter(0.4), feet.y + RANDOM.nextDouble() * height, feet.z + jitter(0.4));
            }
        }
    }

    /** A summon going back: it comes apart into soul-light that climbs and is gone, leaving a ring on the ground. */
    private static void summonFade(Fx f, Vec3 feet, float height) {
        int soul = ColorMath.mix(f.highlight(), SOUL, 0.3f), ink = ColorMath.mix(f.secondary(), INK, 0.6f);
        for (int i = 0; i < f.count(16); i++) {
            Vec3 p = feet.add(jitter(0.4), RANDOM.nextDouble() * height, jitter(0.4));
            mote(f, soul, f.primary(), 0.45f, 20 + RANDOM.nextInt(10)).setMotion(jitter(0.02), 0.06 + RANDOM.nextDouble() * 0.04, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
            if (i % 2 == 0) f.smoke(ink, 0.6f, 0.5f, 18).setMotion(jitter(0.02), 0.03, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.edge(f.onGround(feet).add(0, 0.05, 0), 0.9f, f.primary(), 20);
        WorldFx.flash(feet.add(0, height * 0.5, 0), 0.8f, soul, 6);
        sound(f, () -> SoundEvents.SOUL_ESCAPE, feet, 0.8f, 1.1f);
        sound(f, () -> SoundEvents.ILLUSIONER_MIRROR_MOVE, feet, 0.5f, 1.3f);
    }

    // --- items -----------------------------------------------------------------------------------------

    /** Things turned: a ring of glyphs on the ground, light drawn into the middle and a gilded flash. */
    private static void transmute(Fx f, Vec3 at, float radius) {
        Vec3 ground = f.onGround(at);
        int gilt = ColorMath.mix(f.highlight(), GOLD, 0.5f);
        float rr = Math.max(1f, radius);
        WorldFx.edge(ground.add(0, 0.05, 0), rr, gilt, 24);
        for (int i = 0; i < f.count(10); i++) {
            double ang = i * Math.PI * 2 / 10;
            Vec3 p = around(ground, rr, ang).add(0, 0.1, 0);
            sprite(ModParticles.GLYPH, gilt, f.primary(), 0.16f, 18).setMotion(ground.subtract(p).scale(1 / 18.0).add(0, 0.02, 0)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(ground.add(0, 0.4, 0), 0.9f, gilt, 8);
        for (int i = 0; i < f.count(8); i++) {
            f.accent(f.anyLook()).setMotion(jitter(0.05), 0.06, jitter(0.05)).spawn(f.level, ground.x + jitter(0.4), ground.y + 0.3, ground.z + jitter(0.4));
        }
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_RESONATE, at, 0.9f, 1.6f);
        sound(f, () -> SoundEvents.BREWING_STAND_BREW, at, 0.4f, 1.6f);
    }

    /** Gear mended: hot sparks fly off, and a ring of the relic's light passes down the body. */
    private static void repair(Fx f, Vec3 middle) {
        for (int i = 0; i < f.count(10); i++) {
            Vec3 d = randomDir().add(0, 0.6, 0).normalize();
            f.streak(0.35f, 0.3f, 8).setColorData(Fx.color(0xFFF0C0, EMBER)).setMotion(d.scale(0.18)).spawn(f.level, middle.x, middle.y, middle.z);
        }
        WorldFx.edge(middle.add(0, 0.6, 0), 0.6f, f.highlight(), 10);
        WorldFx.edge(middle.add(0, -0.4, 0), 0.6f, f.primary(), 14);
        WorldFx.flash(middle, 0.6f, ColorMath.mix(f.highlight(), 0xFFF0C0, 0.5f), 6);
        sound(f, () -> SoundEvents.ANVIL_USE, middle, 0.35f, 1.6f);
    }

    /** Something taken: a grasping streak back from where it was to the thief. */
    private static void steal(Fx f, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        WorldFx.beam(from, to, 0.06f, f.highlight(), f.primary(), 6, false);
        WorldFx.flash(from, 0.6f, f.highlight(), 5);
        for (int i = 0; i < f.count(8); i++) {
            Vec3 p = from.add(jitter(0.2), jitter(0.2), jitter(0.2));
            f.body(f.look(i), 0.45f, 10).setMotion(d.scale(1 / 10.0)).spawn(f.level, p.x, p.y, p.z);
        }
        sound(f, () -> SoundEvents.ITEM_PICKUP, to, 0.8f, 0.7f);
    }

    /** Something made in your hands: the element condenses into it. */
    private static void give(Fx f, Vec3 hand) {
        WorldFx.flash(hand, 0.7f, f.highlight(), 8);
        for (int i = 0; i < f.count(10); i++) {
            Vec3 start = hand.add(randomDir().scale(1.0));
            f.body(f.look(i), 0.5f, 10).setMotion(hand.subtract(start).scale(0.1)).spawn(f.level, start.x, start.y, start.z);
        }
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_RESONATE, hand, 0.7f, 1.5f);
    }

    // --- the sky -------------------------------------------------------------------------------------

    // --- resources ----------------------------------------------------------------------------------

    /** Some gained: a few motes of the resource's colour drawn into the chest. */
    private static void resourceGain(Fx f, Vec3 chest, int rgb) {
        int light = ColorMath.mix(rgb, 0xFFFFFF, 0.4f);
        for (int i = 0; i < 4; i++) {
            Vec3 start = chest.add(randomDir().scale(0.9));
            mote(f, light, rgb, 0.3f, 10).setMotion(chest.subtract(start).scale(0.1)).spawn(f.level, start.x, start.y, start.z);
        }
    }

    /** Some spent: it bursts out of the chest; all of it at once throws a ring. */
    private static void resourceSpend(Fx f, Vec3 chest, int rgb, boolean all) {
        int light = ColorMath.mix(rgb, 0xFFFFFF, 0.4f);
        int n = all ? 18 : 8;
        for (int i = 0; i < n; i++) {
            mote(f, light, rgb, all ? 0.5f : 0.35f, 12).setMotion(randomDir().scale(all ? 0.16 : 0.09)).spawn(f.level, chest.x, chest.y, chest.z);
        }
        WorldFx.flash(chest, all ? 1.0f : 0.5f, rgb, all ? 8 : 5);
        if (all) {
            WorldFx.shockwave(f.onGround(chest.add(0, -1.1, 0)).add(0, 0.05, 0), 2.5f, rgb, 12);
            sound(f, () -> SoundEvents.BLAZE_SHOOT, chest, 0.4f, 1.4f);
        }
    }

    /** Filled to the top: a flare, a ring at the feet and a bright chime. */
    private static void resourceFull(Fx f, Vec3 chest, int rgb) {
        int light = ColorMath.mix(rgb, 0xFFFFFF, 0.5f);
        WorldFx.flash(chest, 1.1f, light, 8);
        WorldFx.edge(f.onGround(chest.add(0, -1.1, 0)).add(0, 0.05, 0), 1.0f, rgb, 16);
        for (int i = 0; i < 10; i++) {
            double ang = i * Math.PI / 5;
            Vec3 p = around(chest.add(0, -0.8, 0), 0.6, ang);
            mote(f, light, rgb, 0.35f, 16).setMotion(0, 0.08, 0).spawn(f.level, p.x, p.y, p.z);
        }
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, chest, 0.8f, 1.8f);
        sound(f, () -> SoundEvents.BEACON_POWER_SELECT, chest, 0.3f, 1.9f);
    }

    /** Overheated: a gout of steam and embers, the air shimmering, and a hiss. */
    private static void overheat(Fx f, Vec3 chest, int rgb) {
        for (int i = 0; i < 16; i++) {
            Vec3 d = randomDir().add(0, 0.8, 0).normalize();
            f.smoke(0xD8D4D0, 1.4f, 0.5f, 24 + RANDOM.nextInt(10)).setMotion(d.scale(0.08)).spawn(f.level, chest.x, chest.y, chest.z);
            if (i % 2 == 0) f.streak(0.3f, 0.3f, 10).setColorData(Fx.color(0xFFF0C0, rgb)).setMotion(d.scale(0.25)).spawn(f.level, chest.x, chest.y, chest.z);
        }
        WorldFx.flash(chest, 1.2f, rgb, 6);
        AirDistortion.wave(chest, 2.2f, 0.6f, false);
        sound(f, () -> SoundEvents.FIRE_EXTINGUISH, chest, 0.9f, 0.8f);
        sound(f, () -> SoundEvents.LAVA_EXTINGUISH, chest, 0.5f, 1.2f);
    }

    /** Still venting: a wisp of steam and the odd ember. */
    private static void venting(Fx f, Vec3 chest, int rgb) {
        f.smoke(0xD8D4D0, 0.8f, 0.35f, 20).setMotion(jitter(0.01), 0.05, jitter(0.01)).spawn(f.level, chest.x + jitter(0.25), chest.y + 0.2, chest.z + jitter(0.25));
        if (RANDOM.nextFloat() < 0.5f) {
            f.streak(0.2f, 0.2f, 8).setColorData(Fx.color(0xFFF0C0, rgb)).setMotion(jitter(0.05), 0.08, jitter(0.05)).spawn(f.level, chest.x, chest.y, chest.z);
        }
    }

    // --- presses -------------------------------------------------------------------------------------

    /** A hold gathered: light snaps into the hand with a bright ring. */
    private static void holdReady(Fx f, Vec3 hand) {
        for (int i = 0; i < 10; i++) {
            Vec3 start = hand.add(randomDir().scale(0.7));
            f.accent(f.anyLook()).setMotion(hand.subtract(start).scale(0.2)).spawn(f.level, start.x, start.y, start.z);
        }
        WorldFx.flash(hand, 0.55f, f.highlight(), 6);
        WorldFx.edge(hand, 0.4f, f.highlight(), 6);
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, hand, 0.7f, 1.9f);
        sound(f, () -> SoundEvents.RESPAWN_ANCHOR_CHARGE, hand, 0.25f, 1.9f);
    }

    /** A kit's step: as many pips as it has steps orbit the hand, those done lit, and a chime that climbs with each. */
    private static void kitStep(Fx f, Vec3 hand, int step, int steps) {
        int n = Math.max(2, Math.min(6, steps));
        double phase = RANDOM.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double ang = phase + i * Math.PI * 2 / n;
            Vec3 p = around(hand, 0.35, ang);
            boolean done = i < step;
            mote(f, done ? f.highlight() : ColorMath.mix(f.secondary(), 0x000000, 0.4f), f.primary(), done ? 0.35f : 0.2f, 14)
                    .setMotion(-Math.sin(ang) * 0.03, 0, Math.cos(ang) * 0.03).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(hand, 0.4f, f.highlight(), 4);
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_HIT, hand, 0.9f, 0.9f + 0.25f * step);
    }

    /** A kit's last step: the pips close into one flash and a crescent. */
    private static void kitFinish(Fx f, Vec3 hand, int steps) {
        WorldFx.flash(hand, 0.9f + 0.1f * steps, f.highlight(), 7);
        for (int i = 0; i < f.count(10); i++) {
            f.streak(0.4f, 0.4f, 7).setMotion(randomDir().scale(0.3)).spawn(f.level, hand.x, hand.y, hand.z);
        }
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, hand, 1f, 1.0f + 0.25f * (steps + 1));
        sound(f, () -> SoundEvents.PLAYER_ATTACK_STRONG, hand, 0.4f, 1.3f);
    }

    /** An aim mark set: a reticle of rings and ticks locks onto the ground, with a thin light standing up from it. */
    private static void aimMark(Fx f, Vec3 spot, float size) {
        Vec3 g = f.onGround(spot).add(0, 0.05, 0);
        reticle(f, g, size, 0, 14);
        WorldFx.shockwave(g, size * 1.6f, f.highlight(), 10);
        WorldFx.pillar(g, 3.5f, 0.12f, f.highlight(), 14);
        WorldFx.flash(g.add(0, 0.3, 0), 0.8f, f.highlight(), 6);
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_RESONATE, spot, 0.9f, 1.7f);
        sound(f, () -> SoundEvents.NOTE_BLOCK_CHIME.value(), spot, 0.6f, 1.5f);
    }

    /** A mark still waiting: the reticle turns and closes in as its time runs out, ticking at the end. */
    private static void aimHeld(Fx f, Vec3 spot, float size, int left) {
        Vec3 g = f.onGround(spot).add(0, 0.05, 0);
        double turn = (f.level.getGameTime() % 80) / 80.0 * Math.PI * 2;
        reticle(f, g, size, turn, 11);
        float closing = Math.max(0.15f, Math.min(1f, left / 100f));
        WorldFx.edge(g, size * 0.45f * closing + 0.2f, f.highlight(), 11);
        WorldFx.pillar(g, 2.5f, 0.08f, f.primary(), 11);
        if (left <= 40) sound(f, () -> SoundEvents.NOTE_BLOCK_HAT.value(), spot, 0.5f, 1.4f + (40 - left) / 40f);
    }

    /** Rings and four ticks pointing in. */
    private static void reticle(Fx f, Vec3 g, float size, double turn, int life) {
        WorldFx.edge(g, size, f.primary(), life);
        WorldFx.edge(g, size * 0.4f, f.highlight(), life);
        for (int i = 0; i < 4; i++) {
            double ang = turn + i * Math.PI / 2;
            WorldFx.beam(around(g, size * 1.15, ang), around(g, size * 0.65, ang), 0.06f, f.highlight(), f.primary(), life, false);
        }
    }

    // --- rules ---------------------------------------------------------------------------------------

    /**
     * A rule's moment in its theme, at {@code at} (a creature's middle, or the caster's chest), struck from
     * {@code from}. {@code scale} sizes it; {@code loud} plays its sound.
     */
    static void proc(Fx f, ProcTheme theme, Vec3 at, Vec3 from, float scale, boolean loud) {
        Vec3 dir = at.subtract(from);
        dir = dir.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : dir.normalize();
        Vec3 ground = f.onGround(at.add(0, -0.9, 0)).add(0, 0.05, 0);
        switch (theme) {
            case HOLY -> {
                int c = tint(f, GOLD, 0.6f);
                WorldFx.pillar(ground, 3.2f * scale, 0.6f * scale, c, 12);
                WorldFx.flash(at, 1.1f * scale, c, 8);
                for (int i = 0; i < f.count(10); i++) {
                    mote(f, 0xFFFFFF, c, 0.4f, 18).setMotion(jitter(0.02), -0.05, jitter(0.02)).spawn(f.level, at.x + jitter(0.6), at.y + 1.2, at.z + jitter(0.6));
                }
                if (loud) sound(f, () -> SoundEvents.BELL_BLOCK, at, 0.35f, 2.0f);
            }
            case SHADOW -> {
                int c = ColorMath.mix(f.secondary(), INK, 0.7f);
                WorldFx.crescent(at.subtract(dir.scale(0.5)), dir, 1.0f * scale, 2.4f, 0.3f, ColorMath.mix(f.highlight(), 0x6A5A90, 0.5f), 8);
                for (int i = 0; i < f.count(12); i++) {
                    f.smoke(c, 0.7f, 0.6f, 16).setMotion(randomDir().scale(0.08)).spawn(f.level, at.x, at.y, at.z);
                }
                if (loud) sound(f, () -> SoundEvents.PLAYER_ATTACK_SWEEP, at, 0.7f, 0.6f);
            }
            case GIANT -> {
                int c = tint(f, STONE, 0.4f);
                WorldFx.shockwave(ground, 2.6f * scale, c, 12);
                WorldFx.flash(at, 1.3f * scale, f.highlight(), 6);
                Rubble.blast(ground, 2.0 * scale, 0.5);
                ScreenFx.impact(at, c, 0.25f * scale, 8);
                if (loud) sound(f, () -> SoundEvents.ANVIL_LAND, at, 0.3f, 0.7f);
            }
            case FIRE, INFERNO -> {
                int c = tint(f, EMBER, 0.6f);
                WorldFx.flash(at, 1.0f * scale, c, 7);
                for (int i = 0; i < f.count(12); i++) {
                    sprite(i % 2 == 0 ? ModParticles.FLAME : ModParticles.EMBER, 0xFFF0B0, theme == ProcTheme.INFERNO ? 0x40E0E0 : c, 0.25f * scale, 16)
                            .setMotion(randomDir().scale(0.08).add(0, 0.06, 0)).spawn(f.level, at.x, at.y, at.z);
                }
                if (loud) sound(f, () -> theme == ProcTheme.INFERNO ? SoundEvents.BLAZE_SHOOT : SoundEvents.FIRECHARGE_USE, at, 0.5f, 1.3f);
            }
            case FROST -> {
                int c = tint(f, ICE, 0.6f);
                for (int i = 0; i < 8; i++) Rubble.throwShard(at, randomDir().scale(0.12).add(0, 0.08, 0), 0.07f * scale, c);
                WorldFx.flash(at, 0.9f * scale, c, 6);
                if (loud) sound(f, () -> SoundEvents.GLASS_BREAK, at, 0.5f, 1.7f);
            }
            case TIDE -> {
                int c = tint(f, SEA, 0.6f);
                WorldFx.shockwave(ground, 1.8f * scale, c, 12);
                for (int i = 0; i < f.count(12); i++) {
                    sprite(ModParticles.DROPLET, 0xE0F4FF, c, 0.2f, 18).setGravityStrength(1f)
                            .setMotion(randomDir().multiply(0.15, 0, 0.15).add(0, 0.2, 0)).spawn(f.level, at.x, at.y, at.z);
                }
                if (loud) sound(f, () -> SoundEvents.GENERIC_SPLASH, at, 0.5f, 1.3f);
            }
            case BLOOD -> {
                int c = tint(f, BLOOD, 0.7f);
                for (int i = 0; i < f.count(10); i++) {
                    sprite(ModParticles.DROPLET, c, ColorMath.mix(c, 0x000000, 0.4f), 0.18f, 18).setGravityStrength(1f)
                            .setMotion(dir.scale(0.12).add(randomDir().scale(0.08)).add(0, 0.1, 0)).spawn(f.level, at.x, at.y, at.z);
                }
                WorldFx.flash(at, 0.8f * scale, c, 6);
                if (loud) sound(f, () -> SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, at, 0.6f, 0.8f);
            }
            case HUNT -> {
                int c = tint(f, 0xFFD0A0, 0.4f);
                Vec3 side = new Vec3(-dir.z, 0, dir.x);
                for (int k = -1; k <= 1; k++) {
                    Vec3 o = side.scale(k * 0.22).add(0, k * 0.1, 0);
                    WorldFx.beam(at.add(o).add(0, 0.5, 0), at.add(o).add(0, -0.5, 0).add(dir.scale(0.2)), 0.05f, 0xFFFFFF, c, 7, false);
                }
                WorldFx.flash(at, 0.8f * scale, c, 6);
                if (loud) sound(f, () -> SoundEvents.PLAYER_ATTACK_CRIT, at, 0.9f, 1.2f);
            }
            case FARSIGHT -> {
                int c = tint(f, 0xFFFFFF, 0.3f);
                WorldFx.flash(at, 0.9f * scale, c, 7);
                for (int i = 0; i < 4; i++) {
                    double ang = i * Math.PI / 2;
                    Vec3 o = new Vec3(Math.cos(ang) * 0.7, Math.sin(ang) * 0.7, 0);
                    WorldFx.beam(at.add(o), at.add(o.scale(0.4)), 0.04f, c, f.primary(), 8, false);
                }
                f.streak(1.2f, 0.6f, 6).setMotion(dir.scale(0.6)).spawn(f.level, at.x - dir.x, at.y - dir.y, at.z - dir.z);
                if (loud) sound(f, () -> SoundEvents.CROSSBOW_HIT, at, 0.8f, 1.2f);
            }
            case POINT_BLANK -> {
                WorldFx.flash(at.subtract(dir.scale(0.4)), 1.2f * scale, f.highlight(), 5);
                for (int i = 0; i < f.count(8); i++) {
                    f.smoke(0x8A8580, 0.8f, 0.5f, 14).setMotion(dir.scale(0.1).add(randomDir().scale(0.05))).spawn(f.level, at.x, at.y, at.z);
                }
                AirDistortion.wave(at, 1.4f, 0.5f, false);
                if (loud) sound(f, () -> SoundEvents.GENERIC_EXPLODE, at, 0.25f, 1.9f);
            }
            case SKY, CRATER -> {
                int c = tint(f, 0xE8F4FF, 0.4f);
                for (int i = 0; i < f.count(6); i++) {
                    f.streak(1.0f, 0.5f, 6).setColorData(Fx.color(0xFFFFFF, c)).setMotion(0, -0.8, 0).spawn(f.level, at.x + jitter(0.5), at.y + 2, at.z + jitter(0.5));
                }
                WorldFx.shockwave(ground, (theme == ProcTheme.CRATER ? 3.2f : 1.8f) * scale, c, 12);
                if (theme == ProcTheme.CRATER) {
                    Rubble.blast(ground, 2.5 * scale, 0.7);
                    ScreenFx.impact(ground, c, 0.3f * scale, 10);
                }
                if (loud) sound(f, () -> theme == ProcTheme.CRATER ? SoundEvents.GENERIC_BIG_FALL : SoundEvents.PLAYER_ATTACK_KNOCKBACK, at, 0.7f, 0.8f);
            }
            case MOON -> {
                int c = tint(f, SILVER, 0.6f);
                WorldFx.crescent(at, new Vec3(0, 0, 1), 0.8f * scale, 3.4f, 0.25f, c, 12);
                for (int i = 0; i < f.count(8); i++) {
                    mote(f, 0xFFFFFF, c, 0.35f, 22).setMotion(jitter(0.01), 0.02, jitter(0.01)).spawn(f.level, at.x + jitter(0.7), at.y + jitter(0.6), at.z + jitter(0.7));
                }
                if (loud) sound(f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, at, 0.8f, 0.6f);
            }
            case SUN -> {
                int c = tint(f, GOLD, 0.6f);
                WorldFx.flash(at, 1.1f * scale, c, 8);
                for (int i = 0; i < 10; i++) {
                    double ang = i * Math.PI / 5;
                    f.streak(0.8f, 0.5f, 8).setColorData(Fx.color(0xFFFFFF, c)).setMotion(Math.cos(ang) * 0.3, jitter(0.05), Math.sin(ang) * 0.3).spawn(f.level, at.x, at.y, at.z);
                }
                if (loud) sound(f, () -> SoundEvents.BEACON_POWER_SELECT, at, 0.3f, 2.0f);
            }
            case STORM -> {
                int c = tint(f, STORM, 0.5f);
                WorldFx.beam(at.add(jitter(0.5), 3, jitter(0.5)), at, 0.08f, 0xFFFFFF, c, 6, true);
                WorldFx.flash(at, 1.0f * scale, c, 5);
                if (loud) sound(f, () -> SoundEvents.LIGHTNING_BOLT_IMPACT, at, 0.25f, 1.6f);
            }
            case GLOOM, VOID -> {
                int c = theme == ProcTheme.VOID ? ColorMath.mix(f.secondary(), VOID_PURPLE, 0.5f) : ColorMath.mix(f.secondary(), INK, 0.6f);
                for (int i = 0; i < f.count(12); i++) {
                    Vec3 start = at.add(randomDir().scale(1.2));
                    f.smoke(c, 0.6f, 0.6f, 12).setMotion(at.subtract(start).scale(1 / 12.0)).spawn(f.level, start.x, start.y, start.z);
                }
                WorldFx.flash(at, 0.7f * scale, ColorMath.mix(c, f.highlight(), 0.4f), 6);
                if (loud) sound(f, () -> theme == ProcTheme.VOID ? SoundEvents.ENDERMAN_TELEPORT : SoundEvents.SOUL_ESCAPE, at, 0.4f, 1.5f);
            }
            case DEEP -> {
                WorldFx.shockwave(ground, 1.6f * scale, tint(f, STONE, 0.5f), 10);
                Rubble.blast(ground, 1.5 * scale, 0.4);
                for (int i = 0; i < f.count(8); i++) {
                    f.smoke(0x7A7060, 0.8f, 0.45f, 18).setMotion(jitter(0.04), 0.03, jitter(0.04)).spawn(f.level, at.x, at.y - 0.4, at.z);
                }
                if (loud) sound(f, () -> SoundEvents.STONE_BREAK, at, 0.8f, 0.7f);
            }
            case WILDS -> {
                int c = tint(f, LEAF, 0.6f);
                for (int i = 0; i < f.count(12); i++) {
                    sprite(ModParticles.LEAF, c, ColorMath.mix(c, 0x203010, 0.4f), 0.2f, 24).setGravityStrength(0.3f)
                            .setMotion(randomDir().scale(0.12)).spawn(f.level, at.x, at.y, at.z);
                }
                if (loud) sound(f, () -> SoundEvents.AZALEA_LEAVES_BREAK, at, 0.8f, 1.2f);
            }
            case RUNE -> {
                int c = tint(f, RUNE_BLUE, 0.5f);
                for (int i = 0; i < 8; i++) {
                    double ang = i * Math.PI / 4;
                    Vec3 p = around(at, 0.7, ang);
                    sprite(ModParticles.GLYPH, c, f.primary(), 0.16f, 14).setMotion(-Math.sin(ang) * 0.05, 0.01, Math.cos(ang) * 0.05).spawn(f.level, p.x, p.y, p.z);
                }
                WorldFx.flash(at, 0.7f * scale, c, 6);
                if (loud) sound(f, () -> SoundEvents.ENCHANTMENT_TABLE_USE, at, 0.4f, 1.6f);
            }
            case STAGGER -> {
                Vec3 head = at.add(0, 0.9, 0);
                for (int i = 0; i < 5; i++) {
                    double ang = i * Math.PI * 2 / 5;
                    Vec3 p = around(head, 0.4, ang);
                    mote(f, 0xFFF6C0, f.highlight(), 0.3f, 20).setMotion(-Math.sin(ang) * 0.06, 0, Math.cos(ang) * 0.06).spawn(f.level, p.x, p.y, p.z);
                }
                WorldFx.flash(at, 0.9f * scale, f.highlight(), 5);
                if (loud) sound(f, () -> SoundEvents.PLAYER_ATTACK_KNOCKBACK, at, 0.8f, 0.8f);
            }
            case MANA, LIFE -> {
                int c = tint(f, theme == ProcTheme.MANA ? MANA : LIFE_GREEN, 0.6f);
                for (int i = 0; i < f.count(8); i++) {
                    mote(f, c, f.primary(), 0.4f, 16).setMotion(jitter(0.02), 0.05, jitter(0.02)).spawn(f.level, at.x + jitter(0.5), at.y + jitter(0.5), at.z + jitter(0.5));
                }
                WorldFx.flash(at, 0.7f * scale, c, 6);
                if (loud) sound(f, () -> SoundEvents.AMETHYST_BLOCK_CHIME, at, 0.7f, 1.4f);
            }
            case NONE -> {
                WorldFx.flash(at, 0.8f * scale, f.highlight(), 6);
                for (int i = 0; i < f.count(8); i++) {
                    f.body(f.look(i), 0.6f, 10).setMotion(randomDir().scale(0.1)).spawn(f.level, at.x, at.y, at.z);
                }
                if (loud) sound(f, () -> SoundEvents.PLAYER_ATTACK_CRIT, at, 1f, 1.2f);
            }
        }
    }

    /** A cast swelled by its hour, weather or place: the theme blooms round the caster and a ring lights at their feet. */
    private static void empower(Fx f, Vec3 feet, ProcTheme theme) {
        Vec3 chest = feet.add(0, 1.1, 0);
        proc(f, theme, chest, chest.add(0, 0, -1), 0.8f, true);
        WorldFx.edge(f.onGround(feet).add(0, 0.05, 0), 1.2f, f.highlight(), 14);
    }

    /** Mana or stamina given back: motes of it gather into the chest. */
    private static void refund(Fx f, Vec3 middle, boolean stamina) {
        int c = tint(f, stamina ? STAMINA : MANA, 0.65f);
        for (int i = 0; i < f.count(10); i++) {
            Vec3 start = middle.add(randomDir().scale(1.2));
            mote(f, c, f.primary(), 0.4f, 12).setMotion(middle.subtract(start).scale(1 / 12.0)).spawn(f.level, start.x, start.y, start.z);
        }
        WorldFx.flash(middle, 0.6f, c, 6);
        sound(f, () -> SoundEvents.EXPERIENCE_ORB_PICKUP, middle, 0.4f, 1.6f);
    }

    /** A data boon at work: two faint runes circling at the waist and a faint ring at the feet. */
    private static void boon(Fx f, Vec3 feet, float height) {
        double phase = (f.level.getGameTime() % 60) / 60.0 * Math.PI * 2;
        Vec3 waist = feet.add(0, Math.max(0.6, height * 0.5), 0);
        for (int i = 0; i < 2; i++) {
            double ang = phase + i * Math.PI;
            Vec3 p = around(waist, 0.55, ang);
            sprite(ModParticles.GLYPH, f.highlight(), f.primary(), 0.11f, 20).setMotion(-Math.sin(ang) * 0.03, 0.01, Math.cos(ang) * 0.03).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.edge(f.onGround(feet).add(0, 0.05, 0), 0.7f, f.primary(), 14);
    }

    // --- deliveries ---------------------------------------------------------------------------------

    /** A heavy weapon swing: a thick sweep with a steel edge, a follow-through, and sparks off the end of the arc. */
    private static void swing(Fx f, Vec3 shoulder, Vec3 look, float reach, int angle) {
        Vec3 dir = new Vec3(look.x, 0, look.z);
        dir = dir.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : dir.normalize();
        float arc = (float) Math.toRadians(angle > 1 ? angle : 140);
        int steel = ColorMath.mix(f.highlight(), 0xF4F8FF, 0.6f);
        WorldFx.crescent(shoulder, dir, reach, arc, 0.9f + 0.1f * f.grandeur(), f.primary(), 12);
        WorldFx.crescent(shoulder.add(0, 0.1, 0), dir, reach * 1.05f, arc * 0.95f, 0.18f, steel, 9);
        final Vec3 d = dir;
        MartialFx.start(age -> {
            if (age == 3) WorldFx.crescent(shoulder.add(0, -0.35, 0), d, reach * 0.8f, arc * 0.85f, 0.4f, f.secondary(), 9);
            return age < 3;
        });
        double yaw = Math.atan2(dir.z, dir.x), end = yaw + arc / 2;
        Vec3 tip = shoulder.add(Math.cos(end) * reach, -0.2, Math.sin(end) * reach);
        for (int i = 0; i < f.count(8); i++) {
            f.streak(0.4f, 0.35f, 8).setColorData(Fx.color(0xFFFFFF, steel)).setMotion(new Vec3(-Math.sin(end), 0.3, Math.cos(end)).add(randomDir().scale(0.4)).scale(0.25))
                    .spawn(f.level, tip.x, tip.y, tip.z);
        }
        for (int i = 0; i < f.count(10); i++) {
            double ang = yaw - arc / 2 + arc * RANDOM.nextDouble();
            Vec3 p = shoulder.add(Math.cos(ang) * reach * 0.9, jitter(0.2), Math.sin(ang) * reach * 0.9);
            f.body(f.look(i), 0.9f, 12).setMotion(-Math.sin(ang) * 0.12, 0, Math.cos(ang) * 0.12).spawn(f.level, p.x, p.y, p.z);
        }
        ScreenFx.impact(shoulder, f.primary(), 0.15f, reach + 4);
        f.castSound(shoulder, 0.6f);
        sound(f, () -> SoundEvents.PLAYER_ATTACK_SWEEP, shoulder, 1f, 0.6f);
        sound(f, () -> SoundEvents.PLAYER_ATTACK_STRONG, shoulder, 0.7f, 0.8f);
    }

    /** The ground breaking open far and wide: the eruption at the centre, then the land splitting in a ring of after-bursts. */
    private static void cataclysm(Fx f, Vec3 centre, float radius) {
        RelicVfx.eruption(f, centre, radius);
        ScreenFx.shake(0.5f + 0.3f * f.grandeur(), 18);
        int bursts = 4 + Math.round(f.grandeur() * 3);
        double phase = RANDOM.nextDouble() * Math.PI * 2;
        Vec3 ground = f.onGround(centre);
        MartialFx.start(age -> {
            if (age > 0 && age % 3 == 0 && age / 3 <= bursts) {
                int k = age / 3 - 1;
                Vec3 p = f.onGround(around(ground, radius * (0.55 + 0.1 * (k % 2)), phase + k * Math.PI * 2 / bursts));
                WorldFx.pillar(p, 2f + f.grandeur() * 1.5f, 0.7f, f.primary(), 10);
                WorldFx.shockwave(p.add(0, 0.05, 0), radius * 0.35f, f.highlight(), 10);
                RelicVfx.groundBreak(f, p, radius * 0.3f, 0.7f, Vec3.ZERO, 0.5f);
                f.decal(f.anyLook(), p, 1.4f, 70);
                f.impactSound(p, 0.7f);
            }
            return age < bursts * 3 + 1;
        });
        for (int i = 0; i < 8; i++) {
            double ang = phase + i * Math.PI / 4;
            for (int s = 1; s <= Math.min(6, (int) radius); s++) {
                f.decal(f.look(0), around(ground, s * radius / 6.0, ang), 0.7f, 70);
            }
        }
        sound(f, () -> SoundEvents.GENERIC_EXPLODE, centre, 0.8f, 0.6f);
    }

    /** One jump of a chain: always jagged, whatever the element, with a snap where it lands. */
    private static void arcHop(Fx f, Vec3 from, Vec3 to) {
        RelicVfx.line(f, from, to, false, true);
        WorldFx.flash(to, 0.6f, f.highlight(), 5);
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_HIT, to, 0.6f, 1.8f);
    }

    // --- older powers (polish package 23) ----------------------------------------------------------
    // The "colour" cues draw in rgb (their seed) and the theme colours alone: f's own palette is noise for them.

    /** Someone waiting to be brought back: a faint ring where they lie and a few souls rising off it. */
    private static void soulWait(Fx f, Vec3 spot, int rgb) {
        Vec3 ground = f.onGround(spot).add(0, 0.05, 0);
        int pale = ColorMath.mix(rgb, 0xFFFFFF, 0.35f);
        WorldFx.edge(ground, 0.7f, rgb, 22);
        for (int i = 0; i < f.count(3); i++) {
            Vec3 p = ground.add(jitter(0.35), 0.1, jitter(0.35));
            mote(f, pale, rgb, 0.35f, 30).setMotion(jitter(0.006), 0.03 + RANDOM.nextDouble() * 0.02, jitter(0.006)).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A blow that can't hurt: a pane of light flashes up between the creature and the blow, and chips off it. */
    private static void shrug(Fx f, Vec3 middle, Vec3 from, float width, int rgb) {
        Vec3 d = from.subtract(middle);
        d = d.lengthSqr() < 1e-4 ? randomDir() : d.normalize();
        Vec3 face = middle.add(d.scale(width * 0.5 + 0.25));
        int pale = ColorMath.mix(rgb, 0xFFFFFF, 0.5f);
        WorldFx.flash(face, 0.5f + width * 0.3f, pale, 5);
        WorldFx.edge(middle.add(0, -0.1, 0), width * 0.6f + 0.3f, rgb, 8);
        for (int i = 0; i < 5; i++) {
            Rubble.throwShard(face.add(jitter(0.2), jitter(0.2), jitter(0.2)), d.scale(0.06).add(jitter(0.05), 0.05, jitter(0.05)), 0.04f, pale);
        }
    }

    /** A cast come to nothing: the glyphs gathered at the hand go grey and drift apart as dust. */
    private static void fizzle(Fx f, Vec3 hand, int rgb) {
        int grey = ColorMath.mix(rgb, 0x808080, 0.5f);
        for (int i = 0; i < f.count(6); i++) {
            Vec3 p = hand.add(randomDir().scale(0.25));
            sprite(ModParticles.GLYPH, grey, ColorMath.mix(grey, INK, 0.6f), 0.1f, 14).setMotion(jitter(0.02), -0.02, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
        }
        for (int i = 0; i < f.count(5); i++) {
            f.smoke(grey, 0.35f, 0.5f, 18).setMotion(jitter(0.02), 0.015, jitter(0.02)).spawn(f.level, hand.x + jitter(0.15), hand.y, hand.z + jitter(0.15));
        }
    }

    /** A control broken, each its own way: roots torn up, dread blown off, glyphs scattered, sparks off the skull. */
    private static void breakFree(Fx f, Vec3 feet, Vec3 head, float width, int control, int rgb) {
        switch (control) {
            case 0 -> {
                net.minecraft.core.BlockPos below = Rubble.groundBlock(f.level, feet);
                net.minecraft.world.level.block.state.BlockState ground = f.level.getBlockState(below);
                if (ground.isAir()) ground = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
                for (int i = 0; i < f.count(8); i++) {
                    double ang = RANDOM.nextDouble() * Math.PI * 2;
                    Vec3 p = around(feet, width * 0.5, ang).add(0, 0.15, 0);
                    Rubble.throwChunk(f.level, ground, below, p, new Vec3(Math.cos(ang) * 0.12, 0.25 + RANDOM.nextDouble() * 0.15, Math.sin(ang) * 0.12), 0.12f, 20);
                }
                WorldFx.shockwave(f.onGround(feet).add(0, 0.05, 0), width + 0.8f, rgb, 10);
            }
            case 1 -> {
                int ash = ColorMath.mix(rgb, 0xE8E4F0, 0.6f);
                for (int i = 0; i < f.count(14); i++) {
                    Vec3 p = feet.add(jitter(width * 0.6), RANDOM.nextDouble() * (head.y - feet.y), jitter(width * 0.6));
                    f.smoke(ash, 0.4f, 0.55f, 22).setMotion(jitter(0.05), 0.04, jitter(0.05)).spawn(f.level, p.x, p.y, p.z);
                }
                WorldFx.flash(head, 0.6f, ash, 6);
            }
            case 2 -> {
                for (int i = 0; i < f.count(12); i++) {
                    Vec3 d = randomDir();
                    sprite(ModParticles.GLYPH, ColorMath.mix(rgb, 0xFFFFFF, 0.4f), rgb, 0.12f, 14).setMotion(d.scale(0.12)).spawn(f.level, head.x, head.y + 0.2, head.z);
                }
                WorldFx.edge(head.add(0, 0.25, 0), 0.5f + width * 0.2f, rgb, 8);
            }
            default -> {
                for (int i = 0; i < f.count(10); i++) {
                    f.streak(0.3f, 0.3f, 7).setColorData(Fx.color(0xFFFFFF, ColorMath.mix(rgb, GOLD, 0.5f))).setMotion(randomDir().add(0, 0.5, 0).scale(0.2))
                            .spawn(f.level, head.x, head.y + 0.1, head.z);
                }
                WorldFx.flash(head.add(0, 0.1, 0), 0.6f, ColorMath.mix(rgb, GOLD, 0.5f), 4);
            }
        }
    }

    /** Freshly stunned: a burst of stars off the head and a ring rocking out from it. */
    private static void stunned(Fx f, Vec3 head, float width, int rgb) {
        int star = ColorMath.mix(rgb, GOLD, 0.5f);
        Vec3 top = head.add(0, 0.3, 0);
        WorldFx.flash(top, 0.7f, star, 5);
        WorldFx.edge(top, 0.4f + width * 0.3f, star, 10);
        for (int i = 0; i < f.count(10); i++) {
            Vec3 d = randomDir();
            f.streak(0.35f, 0.35f, 7).setColorData(Fx.color(0xFFFFFF, star)).setMotion(new Vec3(d.x, Math.abs(d.y) * 0.6, d.z).scale(0.2)).spawn(f.level, top.x, top.y, top.z);
        }
    }

    /** Still reeling: three little stars wheel round its head. */
    private static void dazed(Fx f, Vec3 head, float width, int rgb) {
        int star = ColorMath.mix(rgb, GOLD, 0.5f);
        Vec3 top = head.add(0, 0.35, 0);
        double phase = RANDOM.nextDouble() * Math.PI * 2, rr = 0.3 + width * 0.25;
        for (int i = 0; i < 3; i++) {
            double ang = phase + i * Math.PI * 2 / 3;
            Vec3 p = around(top, rr, ang);
            mote(f, 0xFFFFFF, star, 0.3f, 10).setMotion(-Math.sin(ang) * rr * 0.3, 0, Math.cos(ang) * rr * 0.3).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A blow gone astray: the swing smears off sideways into a puff. */
    private static void falter(Fx f, Vec3 head, Vec3 at, int rgb) {
        Vec3 d = at.subtract(head);
        d = d.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : d.normalize();
        Vec3 side = new Vec3(-d.z, 0, d.x);
        Vec3 mid = head.add(d.scale(0.6));
        int grey = ColorMath.mix(rgb, 0x9A9AA0, 0.5f);
        for (int i = 0; i < f.count(4); i++) {
            f.streak(0.4f, 0.25f, 6).setColorData(Fx.color(0xFFFFFF, grey)).setMotion(side.scale(0.15 + i * 0.03).add(0, -0.03, 0)).spawn(f.level, mid.x, mid.y, mid.z);
        }
        for (int i = 0; i < f.count(4); i++) {
            f.smoke(grey, 0.4f, 0.5f, 16).setMotion(side.scale(0.04).add(jitter(0.02), 0.02, jitter(0.02))).spawn(f.level, mid.x, mid.y, mid.z);
        }
    }

    /** A critical blow: a hard white star where it lands, sparks thrown wide. */
    private static void crit(Fx f, Vec3 middle, float width, int rgb) {
        int hot = ColorMath.mix(rgb, 0xFFFFFF, 0.4f);
        WorldFx.flash(middle, 0.6f + width * 0.3f, hot, 4);
        for (int i = 0; i < f.count(10); i++) {
            f.streak(0.45f, 0.3f, 6).setColorData(Fx.color(0xFFFFFF, rgb)).setMotion(randomDir().scale(0.3)).spawn(f.level, middle.x, middle.y, middle.z);
        }
    }

    /** A sigil weapon grown (steel blooming out of the hand) or shrunk back (it folds in with a puff). */
    private static void sigilGrow(Fx f, Vec3 hand, boolean grown, int rgb) {
        int steel = ColorMath.mix(rgb, 0xF4F8FF, 0.55f);
        if (grown) {
            WorldFx.flash(hand, 0.8f, steel, 6);
            WorldFx.edge(hand, 0.5f, rgb, 10);
            for (int i = 0; i < f.count(10); i++) {
                f.streak(0.4f, 0.3f, 8).setColorData(Fx.color(0xFFFFFF, steel)).setMotion(randomDir().scale(0.2)).spawn(f.level, hand.x, hand.y, hand.z);
            }
        } else {
            for (int i = 0; i < f.count(8); i++) {
                Vec3 start = hand.add(randomDir().scale(0.6));
                mote(f, steel, rgb, 0.3f, 8).setMotion(hand.subtract(start).scale(0.12)).spawn(f.level, start.x, start.y, start.z);
            }
            f.smoke(ColorMath.mix(rgb, 0x707070, 0.6f), 0.4f, 0.5f, 14).spawn(f.level, hand.x, hand.y, hand.z);
        }
    }

    /** A grown weapon's sweep: a wide pale crescent round what it hit, turning the way the swing went. */
    private static void sigilSweep(Fx f, Vec3 middle, Vec3 attacker, float radius, int rgb) {
        Vec3 d = middle.subtract(attacker);
        d = new Vec3(d.x, 0, d.z);
        d = d.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : d.normalize();
        int steel = ColorMath.mix(rgb, 0xF4F8FF, 0.55f);
        WorldFx.crescent(middle, d, radius, (float) Math.toRadians(200), 0.5f, steel, 9);
        WorldFx.crescent(middle.add(0, 0.1, 0), d, radius * 1.05f, (float) Math.toRadians(180), 0.12f, 0xFFFFFF, 7);
    }

    /** A control shrugged off: the relic's light shatters off its head like a ward taking the hit. */
    private static void resist(Fx f, Vec3 head, float width) {
        Vec3 top = head.add(0, 0.2, 0);
        WorldFx.flash(top, 0.6f, f.highlight(), 5);
        for (int i = 0; i < 6; i++) {
            double ang = i * Math.PI / 3;
            Vec3 p = around(top, 0.3 + width * 0.2, ang);
            Rubble.throwShard(p, new Vec3(Math.cos(ang) * 0.07, 0.06, Math.sin(ang) * 0.07), 0.05f, f.highlight());
        }
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_HIT, head, 0.6f, 1.7f);
    }

    /** A projectile turned aside: a ripple where it met the still air, and a trail as it goes back. */
    private static void deflect(Fx f, Vec3 at, Vec3 motion) {
        WorldFx.flash(at, 0.6f, f.highlight(), 5);
        Vec3 d = motion.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : motion.normalize();
        WorldFx.crescent(at, d, 0.6f, (float) Math.PI, 0.15f, f.primary(), 7);
        for (int i = 0; i < f.count(5); i++) {
            f.streak(0.35f, 0.3f, 7).setMotion(d.scale(0.2).add(randomDir().scale(0.06))).spawn(f.level, at.x, at.y, at.z);
        }
    }

    /** A delayed effect landing: the relic's mark snaps shut on the spot. */
    private static void later(Fx f, Vec3 at) {
        Vec3 ground = f.onGround(at).add(0, 0.05, 0);
        WorldFx.shockwave(ground, 1.6f, f.highlight(), 8);
        WorldFx.flash(at.add(0, 1, 0), 0.8f, f.highlight(), 5);
        for (int i = 0; i < f.count(6); i++) {
            Vec3 start = at.add(0, 1, 0).add(randomDir().scale(1.2));
            f.body(f.look(i), 0.5f, 6).setMotion(at.add(0, 1, 0).subtract(start).scale(1 / 6.0)).spawn(f.level, start.x, start.y, start.z);
        }
    }

    /** A haze breathing: low smoke in the relic's colours rolling over the ground, motes of its element in it. */
    private static void cloud(Fx f, Vec3 centre, float radius) {
        Vec3 ground = f.onGround(centre);
        int haze = ColorMath.mix(f.secondary(), 0x5A5A5A, 0.45f);
        for (int i = 0; i < f.count(6 + radius * 2); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, rr = Math.sqrt(RANDOM.nextDouble()) * radius;
            Vec3 p = around(ground, rr, ang).add(0, 0.2 + RANDOM.nextDouble() * 0.8, 0);
            f.smoke(haze, 1.0f, 0.45f, 26).setMotion(jitter(0.015), 0.006, jitter(0.015)).spawn(f.level, p.x, p.y, p.z);
            if (i % 4 == 0) f.accent(f.anyLook()).setMotion(jitter(0.01), 0.01, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A thrall rising: the ground cracks, soul-light wells up through it and a ring of the relic closes at its feet. */
    private static void thrallRise(Fx f, Vec3 feet, float height) {
        Vec3 ground = f.onGround(feet).add(0, 0.05, 0);
        int soul = ColorMath.mix(f.highlight(), SOUL, 0.4f), ink = ColorMath.mix(f.secondary(), INK, 0.6f);
        f.decal(f.look(0), ground, 1.4f, 60);
        WorldFx.edge(ground, 1.1f, f.primary(), 24);
        WorldFx.pillar(ground, Math.max(1.5f, height), 0.5f, soul, 12);
        for (int i = 0; i < f.count(14); i++) {
            Vec3 p = ground.add(jitter(0.5), 0.1, jitter(0.5));
            mote(f, soul, f.primary(), 0.4f, 22).setMotion(jitter(0.02), 0.05 + RANDOM.nextDouble() * 0.05, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
            if (i % 2 == 0) f.smoke(ink, 0.6f, 0.5f, 20).setMotion(jitter(0.03), 0.03, jitter(0.03)).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A grave-mark: a small sigil of the relic hangs over its head and a soul curls round it. */
    private static void graveMark(Fx f, Vec3 head, float width) {
        Vec3 top = head.add(0, 0.4, 0);
        int soul = ColorMath.mix(f.highlight(), SOUL, 0.4f);
        WorldFx.edge(top, 0.3f + width * 0.15f, soul, 30);
        for (int i = 0; i < f.count(4); i++) {
            double ang = i * Math.PI / 2;
            Vec3 p = around(top, 0.3, ang);
            sprite(ModParticles.GLYPH, soul, f.primary(), 0.12f, 24).setMotion(-Math.sin(ang) * 0.02, -0.005, Math.cos(ang) * 0.02).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** A thrall falling to dust; sacrificed, it burns up in the relic's soul-fire first. */
    private static void thrallCrumble(Fx f, Vec3 feet, float height, boolean sacrificed) {
        int ash = ColorMath.mix(f.secondary(), 0x6A6460, 0.6f), soul = ColorMath.mix(f.highlight(), SOUL, 0.4f);
        for (int i = 0; i < f.count(18); i++) {
            Vec3 p = feet.add(jitter(0.35), RANDOM.nextDouble() * height, jitter(0.35));
            f.smoke(ash, 0.5f, 0.6f, 24).setMotion(jitter(0.02), -0.02, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
            if (i % 3 == 0) mote(f, soul, f.primary(), 0.35f, 20).setMotion(jitter(0.01), 0.05, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.edge(f.onGround(feet).add(0, 0.05, 0), 0.8f, f.primary(), 18);
        if (sacrificed) {
            WorldFx.pillar(f.onGround(feet), height + 1, 0.7f, soul, 12);
            WorldFx.flash(feet.add(0, height * 0.5, 0), 1.0f, soul, 7);
            for (int i = 0; i < f.count(12); i++) {
                Vec3 p = feet.add(jitter(0.3), RANDOM.nextDouble() * height, jitter(0.3));
                f.body(f.look(i), 0.6f, 14).setMotion(jitter(0.03), 0.08, jitter(0.03)).spawn(f.level, p.x, p.y, p.z);
            }
        }
    }

    // --- release (the sealed blade) -----------------------------------------------------------------

    /**
     * A blade released: the seal's glyphs burst off the hand and a column of its light goes up round the bearer, bigger
     * per stage (a Full Release shakes the ground; Union rings twice). Theme 0 is a spirit stepping out of the blade.
     */
    private static void release(Fx f, Vec3 feet, Vec3 hand, float height, int stage) {
        Vec3 ground = f.onGround(feet).add(0, 0.05, 0);
        int light = f.highlight(), core = ColorMath.mix(light, 0xFFFFFF, 0.5f);
        float size = 1f + 0.45f * Math.max(0, stage);
        WorldFx.pillar(ground, height * (1.2f + 0.4f * stage), 0.5f * size, light, 10 + 3 * stage);
        WorldFx.flash(hand, 0.6f * size, core, 6);
        WorldFx.edge(ground, 1.0f * size, f.primary(), 22);
        for (int i = 0; i < f.count(8 + 4 * stage); i++) {
            Vec3 d = randomDir();
            sprite(ModParticles.GLYPH, core, f.primary(), 0.14f, 22).setMotion(d.x * 0.18, Math.abs(d.y) * 0.12, d.z * 0.18).spawn(f.level, hand.x, hand.y, hand.z);
        }
        for (int i = 0; i < f.count(10 + 6 * stage); i++) {
            Vec3 p = ground.add(jitter(0.6 * size), RANDOM.nextDouble() * height, jitter(0.6 * size));
            mote(f, light, f.primary(), 0.35f, 24).setMotion(jitter(0.02), 0.06 + RANDOM.nextDouble() * 0.06, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
        }
        if (stage >= 2) {
            WorldFx.shockwave(ground, 2.5f + stage, light, 12);
            WorldFx.groundGlow(ground, 1.6f + 0.4f * stage, f.primary(), 30);
        }
        if (stage >= 3) WorldFx.shockwave(ground, 4.5f, core, 18);
        if (stage == 0) sound(f, () -> SoundEvents.ILLUSIONER_PREPARE_MIRROR, feet, 0.8f, 1.2f);
    }

    /** A blade sealed: its light draws back down into the hand, and the glyphs settle round the hilt. */
    private static void seal(Fx f, Vec3 feet, Vec3 hand, float height, int stage) {
        int light = f.highlight(), dim = ColorMath.mix(f.secondary(), INK, 0.4f);
        for (int i = 0; i < f.count(10 + 4 * stage); i++) {
            Vec3 p = feet.add(jitter(0.8), RANDOM.nextDouble() * height, jitter(0.8));
            Vec3 in = hand.subtract(p).scale(0.08);
            mote(f, light, dim, 0.3f, 14).setMotion(in.x, in.y, in.z).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.edge(hand, 0.35f, light, 16);
        for (int i = 0; i < f.count(4); i++) {
            Vec3 p = around(hand, 0.3, i * Math.PI / 2);
            sprite(ModParticles.GLYPH, light, dim, 0.1f, 18).setMotion(0, -0.01, 0).spawn(f.level, p.x, p.y, p.z);
        }
        if (stage >= 2) f.smoke(dim, 0.7f, 0.6f, 24).spawn(f.level, feet.x, feet.y + 0.2, feet.z);
    }

    /** A Full Release or Union burning: embers of its light lift off the bearer and a faint ring holds at their feet. */
    private static void releaseAura(Fx f, Vec3 feet, float height, int stage) {
        int light = f.highlight();
        for (int i = 0; i < f.count(2 + stage); i++) {
            Vec3 p = feet.add(jitter(0.45), RANDOM.nextDouble() * height, jitter(0.45));
            mote(f, light, f.primary(), 0.25f, 18).setMotion(jitter(0.01), 0.05, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
        }
        if (stage >= 3 && RANDOM.nextInt(2) == 0) WorldFx.edge(f.onGround(feet).add(0, 0.05, 0), 0.9f, light, 12);
    }

    /** A spirit cut: a pale slash opens across the creature and stays a moment, a thread of light back to the cutter. */
    private static void spiritCut(Fx f, Vec3 mid, Vec3 from) {
        int light = f.highlight(), core = ColorMath.mix(light, 0xFFFFFF, 0.6f);
        Vec3 dir = mid.subtract(from);
        if (dir.lengthSqr() < 1.0E-4) dir = new Vec3(1, 0, 0);
        WorldFx.crescent(mid, dir.normalize(), 0.7f, 2.4f, 0.12f, core, 10);
        WorldFx.flash(mid, 0.5f, core, 5);
        for (int i = 0; i < f.count(6); i++) {
            f.streak(0.3f, 0.3f, 8).setColorData(Fx.color(core, light)).setMotion(randomDir().scale(0.12)).spawn(f.level, mid.x, mid.y, mid.z);
        }
        sound(f, () -> SoundEvents.AMETHYST_BLOCK_RESONATE, mid, 0.6f, 1.6f);
    }

    /** A Blight-touched relic going off: cold cyan flakes peel off the hand, edged in the relic's own light. */
    private static void graft(Fx f, Vec3 hand) {
        int cyan = 0x40D0FF, edge = ColorMath.mix(f.highlight(), cyan, 0.5f);
        for (int i = 0; i < f.count(7); i++) {
            Vec3 p = hand.add(jitter(0.2), jitter(0.15), jitter(0.2));
            sprite(ModParticles.SHARD, edge, cyan, 0.09f, 18).setMotion(jitter(0.03), 0.03 + RANDOM.nextDouble() * 0.02, jitter(0.03)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(hand, 0.35f, edge, 4);
    }
}

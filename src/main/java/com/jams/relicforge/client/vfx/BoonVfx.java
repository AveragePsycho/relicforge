package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.role.BoonCue;
import com.jams.relicforge.core.role.Triggers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

import java.util.function.Supplier;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;
import static com.jams.relicforge.client.vfx.Fx.randomDir;

/**
 * Boon and trigger visuals (phase 3 of the role axis), in the colours of the relic they come from.
 * The user asked for bursts when a boon is used and only a faint, occasional shimmer while it's
 * simply on; everything is seen by everyone nearby. A reactive relic going off flashes on its bearer
 * with a chime of its own, then its power's usual visuals take over.
 *
 * @see BoonCue
 */
public final class BoonVfx {
    private BoonVfx() {}

    /** The wearer's own client, straight away (movement cues; the server sends them to everyone else). */
    public static void local(RelicGenome genome, BoonCue cue, Vec3 a, Vec3 b, float r) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || genome == null) return;
        play(new Fx(level, genome.seed(), genome.elements(), genome.delivery(), genome.rarity().ordinal()), cue, a, b, r);
    }

    /**
     * @param a  where (feet, or the struck spot)
     * @param b  a direction (dash, kick, glide) or a second point (thorns: the attacker; magnet: the pulled item)
     * @param r  the boon's magnitude, or for TRIGGER the trigger's index
     */
    static void play(Fx f, BoonCue cue, Vec3 a, Vec3 b, float r) {
        switch (cue) {
            case DOUBLE_JUMP -> doubleJump(f, a);
            case DASH -> dash(f, a, b);
            case GLIDE -> glide(f, a, b);
            case CLING -> cling(f, a, b);
            case KICK -> kick(f, a, b);
            case EVADE -> evade(f, a);
            case THORNS -> thorns(f, a, b);
            case BLOODTHIRST -> bloodthirst(f, a, b);
            case MAGNET -> magnet(f, a, b);
            case EMBERS -> embers(f, a);
            case FROST -> frost(f, a);
            case LANTERN -> lantern(f, a);
            case TRIGGER -> trigger(f, a, (int) r, com.jams.relicforge.core.visual.ProcTheme.of((int) Math.round(b.x)));
        }
    }

    // --- on use -----------------------------------------------------------------------------

    /** A ring kicked off the air under your feet, and a puff of the element. */
    private static void doubleJump(Fx f, Vec3 feet) {
        WorldFx.shockwave(feet, 1.1f, f.highlight(), 8);
        int n = f.count(6);
        for (int i = 0; i < n; i++) {
            double ang = i * Math.PI * 2 / n;
            Vec3 out = new Vec3(Math.cos(ang), -0.15, Math.sin(ang));
            f.body(f.look(i), 0.6f, 10).setMotion(out.scale(0.09)).spawn(f.level, feet.x, feet.y, feet.z);
        }
        f.sound(() -> SoundEvents.PHANTOM_FLAP, feet, 0.45f, 1.5f);
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_STEP, feet, 0.5f, 1.3f);
    }

    /** Speed lines streaming back off your body, and a burst where you push off. */
    private static void dash(Fx f, Vec3 feet, Vec3 dir) {
        Vec3 d = dir.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : dir.normalize();
        WorldFx.flash(feet.add(0, 0.9, 0), 0.7f, f.highlight(), 5);
        int n = f.count(8);
        for (int i = 0; i < n; i++) {
            Vec3 p = feet.add(jitter(0.4), 0.2 + RANDOM.nextDouble() * 1.5, jitter(0.4));
            f.streak(0.7f, 0.5f, 7).setMotion(d.scale(-0.35)).spawn(f.level, p.x, p.y, p.z);
            if (i % 2 == 0) f.body(f.look(i), 0.6f, 10).setMotion(d.scale(-0.05)).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.PLAYER_ATTACK_SWEEP, feet, 0.5f, 1.7f);
    }

    /** Wisps peeling off behind you while you glide. */
    private static void glide(Fx f, Vec3 feet, Vec3 motion) {
        Vec3 back = motion.lengthSqr() < 1e-6 ? Vec3.ZERO : motion.normalize().scale(-0.04);
        for (int side = -1; side <= 1; side += 2) {
            Vec3 across = new Vec3(-motion.z, 0, motion.x);
            across = across.lengthSqr() < 1e-6 ? new Vec3(side * 0.6, 0, 0) : across.normalize().scale(side * 0.6);
            Vec3 p = feet.add(0, 1.2, 0).add(across);
            f.body(f.anyLook(), 0.4f, 14).setMotion(back.add(0, 0.01, 0)).spawn(f.level, p.x, p.y, p.z);
        }
        // rf80: the wind sample is several seconds long; once per 80 ticks, never stacked.
        f.soundFollow(() -> SoundEvents.ELYTRA_FLYING, feet, 0.05f, 1.6f, 80);
    }

    /** Grit scraping off the wall where your hands are. */
    private static void cling(Fx f, Vec3 feet, Vec3 wallNormal) {
        Vec3 n = wallNormal.lengthSqr() < 1e-6 ? Vec3.ZERO : wallNormal.normalize();
        Vec3 hands = feet.add(0, 1.4, 0).subtract(n.scale(0.35));
        f.debris(f.anyLook(), 0.45f, 12).setMotion(n.scale(0.03).add(jitter(0.02), -0.04, jitter(0.02))).spawn(f.level, hands.x, hands.y, hands.z);
        f.soundFollow(() -> SoundEvents.GRAVEL_STEP, hands, 0.2f, 1.5f, 7);
    }

    /** A burst off the wall as you kick away. */
    private static void kick(Fx f, Vec3 feet, Vec3 out) {
        Vec3 d = out.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : out.normalize();
        Vec3 wall = feet.add(0, 1.0, 0).subtract(d.scale(0.4));
        WorldFx.flash(wall, 0.6f, f.highlight(), 5);
        for (int i = 0; i < f.count(6); i++) {
            f.debris(f.look(i), 0.6f, 12).setMotion(d.scale(0.12).add(randomDir().scale(0.06))).spawn(f.level, wall.x, wall.y, wall.z);
        }
        f.sound(() -> SoundEvents.WOOL_STEP, wall, 0.6f, 1.4f);
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_STEP, wall, 0.4f, 1.6f);
    }

    /** A blur where the blow would have landed. */
    private static void evade(Fx f, Vec3 at) {
        for (int i = 0; i < f.count(6); i++) {
            Vec3 p = at.add(jitter(0.4), jitter(0.6), jitter(0.4));
            f.streak(0.5f, 0.4f, 6).setMotion(randomDir().multiply(1, 0.2, 1).scale(0.25)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(at, 0.5f, f.highlight(), 4);
        f.sound(() -> SoundEvents.PLAYER_ATTACK_NODAMAGE, at, 0.8f, 1.6f);
    }

    /** Barbs of the element lashing back at whoever struck you. */
    private static void thorns(Fx f, Vec3 from, Vec3 attacker) {
        Vec3 d = attacker.subtract(from);
        if (d.lengthSqr() < 1e-6) d = randomDir();
        WorldFx.beam(from, attacker, 0.08f, f.highlight(), f.primary(), 5, true);
        for (int i = 0; i < f.count(4); i++) {
            f.debris(f.look(i), 0.5f, 8).setMotion(d.normalize().scale(0.25).add(randomDir().scale(0.05))).spawn(f.level, from.x, from.y, from.z);
        }
        f.sound(() -> SoundEvents.THORNS_HIT, attacker, 0.6f, 1.2f);
    }

    /** A thread of the element drawn from the wound back to you. */
    private static void bloodthirst(Fx f, Vec3 wound, Vec3 you) {
        Vec3 d = you.subtract(wound);
        for (int i = 0; i < f.count(5); i++) {
            Vec3 p = wound.add(jitter(0.2), jitter(0.2), jitter(0.2));
            f.body(f.look(i), 0.45f, 12).setMotion(d.scale(1 / 12.0)).spawn(f.level, p.x, p.y, p.z);
        }
        f.sound(() -> SoundEvents.HONEY_DRINK, you, 0.25f, 1.6f);
    }

    // --- idle (faint) -----------------------------------------------------------------------

    /** A faint line of shimmer between you and what you're pulling in. */
    private static void magnet(Fx f, Vec3 you, Vec3 item) {
        Vec3 d = you.subtract(item);
        int n = Math.max(2, (int) Math.min(6, d.length()));
        for (int i = 0; i < n; i++) {
            Vec3 p = item.add(d.scale(i / (double) n));
            f.accent(f.anyLook()).setMotion(d.normalize().scale(0.05)).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** Fire rider: embers left where you walk. */
    private static void embers(Fx f, Vec3 feet) {
        for (int i = 0; i < 2; i++) {
            Vec3 p = feet.add(jitter(0.3), 0.05, jitter(0.3));
            f.body(f.anyLook(), 0.35f, 20 + RANDOM.nextInt(10)).setMotion(jitter(0.01), 0.015, jitter(0.01)).spawn(f.level, p.x, p.y, p.z);
        }
    }

    /** Ice rider: frost creeping out where you stand. */
    private static void frost(Fx f, Vec3 feet) {
        Vec3 g = f.onGround(feet);
        f.accent(f.anyLook()).setMotion(jitter(0.02), 0.005, jitter(0.02)).spawn(f.level, g.x + jitter(0.4), g.y + 0.05, g.z + jitter(0.4));
    }

    /** The lantern: a soft mote of light bobbing above your shoulder. */
    private static void lantern(Fx f, Vec3 feet) {
        Vec3 p = feet.add(jitter(0.3), 2.0 + jitter(0.1), jitter(0.3));
        f.glow(0.5f, 14).setMotion(0, 0.005, 0).spawn(f.level, p.x, p.y, p.z);
    }

    // --- triggers ---------------------------------------------------------------------------

    /**
     * A reactive relic answering: a flash and ring on its bearer in the relic's colours, and a chime
     * whose layer tells you which trigger it was.
     */
    private static void trigger(Fx f, Vec3 feet, int triggerIndex, com.jams.relicforge.core.visual.ProcTheme theme) {
        Vec3 chest = feet.add(0, 1.1, 0);
        // rf252: a trigger with conditions of its own (nocturnal, a big landing...) adds their look over the flash.
        if (theme != com.jams.relicforge.core.visual.ProcTheme.NONE) PowerCueVfx.proc(f, theme, chest, chest.add(0, 0, -1), 0.9f, true);
        WorldFx.flash(chest, 0.9f + 0.2f * f.grandeur(), f.highlight(), 6);
        WorldFx.shockwave(feet.add(0, 0.05, 0), 1.6f, f.primary(), 9);
        for (int i = 0; i < f.count(6); i++) {
            f.body(f.look(i), 0.6f, 10).setMotion(randomDir().scale(0.08)).spawn(f.level, chest.x, chest.y, chest.z);
        }
        String trigger = triggerIndex >= 0 && triggerIndex < Triggers.ids().size() ? Triggers.ids().get(triggerIndex) : "";
        f.sound(() -> SoundEvents.AMETHYST_BLOCK_CHIME, chest, 0.9f, chimePitch(trigger));
        Supplier<SoundEvent> layer = switch (trigger) {
            case "struck" -> () -> SoundEvents.ANVIL_LAND;
            case "low_health" -> () -> SoundEvents.BEACON_POWER_SELECT;
            case "kill" -> () -> SoundEvents.SOUL_ESCAPE;
            case "block" -> () -> SoundEvents.SHIELD_BLOCK;
            case "landing" -> () -> SoundEvents.GENERIC_BIG_FALL;
            case "sprint_start" -> () -> SoundEvents.FIRECHARGE_USE;
            case "element_hit" -> () -> SoundEvents.ILLUSIONER_MIRROR_MOVE;
            case "hit" -> () -> SoundEvents.PLAYER_ATTACK_SWEEP;
            case "interval" -> () -> SoundEvents.BEACON_AMBIENT;
            default -> () -> SoundEvents.EVOKER_CAST_SPELL;
        };
        f.sound(layer, chest, trigger.equals("struck") ? 0.15f : 0.45f, trigger.equals("low_health") ? 0.7f : 1.3f);
    }

    private static float chimePitch(String trigger) {
        return switch (trigger) {
            case "struck" -> 0.8f;
            case "low_health" -> 0.55f;
            case "kill" -> 1.25f;
            case "block" -> 1.0f;
            case "landing" -> 0.65f;
            case "sprint_start" -> 1.5f;
            case "element_hit" -> 0.9f;
            case "hit" -> 1.4f;
            case "interval" -> 0.7f;
            default -> 1.0f;
        };
    }
}

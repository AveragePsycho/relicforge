package com.jams.relicforge.core.exo;

import com.jams.relicforge.core.relic.Rarity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The Exosuit's numbers (a cornerstone rite: core.rite.ExosuitRite, in play exo.Exosuits). The suit folds out of the
 * relic on a cast; while it's on, what its fitted modules add is worked out here, pure, so tests can hold every number.
 *
 * <p>Heat is the shared {@code heat} resource (data/relicforge/relicforge/resource/heat.json, 100 at most, locks for 4 s
 * when it tops out). Weapons, thrusters, the shield and the drone all warm it; sinks and the frame itself shed it. While
 * it's locked the suit is offline: plates still hold, nothing else works.
 */
public final class ExoRules {
    private ExoRules() {}

    public static final String HEAT = "heat";

    /** Armour the bare frame gives, by suit rank (Rare, Fabled, Mythic). */
    static final double[] FRAME_ARMOUR = {2, 3, 4};
    public static final double PLATE_ARMOUR = 3, PLATE_TOUGHNESS = 1;
    public static final double SERVO_SPEED = 0.12, LIGHT_SPEED = 0.08;
    /** A shield turns aside this share of a blow from the front (times its grade, at most {@link #SHIELD_MAX}), at heat per point turned. */
    public static final double SHIELD_SHARE = 0.3, SHIELD_MAX = 0.6, SHIELD_HEAT = 2, SHIELD_ARC_DEGREES = 75;
    public static final double SINK_VENT = 4;
    public static final double BLADE_DAMAGE = 3, BLADE_HEAT = 2;
    /** A drone heals this much each {@link #DRONE_TICKS}, for heat. */
    public static final double DRONE_HEAL = 1, DRONE_HEAT = 5;
    public static final int DRONE_TICKS = 60;
    /** Thrusters: heat each second in the air, and flying speed (vanilla's creative flight is 0.05). */
    public static final double FLIGHT_HEAT = 7, FLIGHT_SPEED = 0.045, FLIGHT_SPEED_PER_GRADE = 0.012;
    public static final double BEAM_SHARE = 1.5, BEAM_HEAT = 24, BEAM_RANGE = 28;
    public static final double MISSILE_SHARE = 0.55, LAUNCHER_HEAT = 18;
    public static final int MISSILES = 3;
    /** Ticks between volleys. */
    public static final int VOLLEY_TICKS = 12;
    /** Light frame: armour times this, venting and flight heat times these. */
    public static final double LIGHT_ARMOUR = 0.5, LIGHT_VENT = 1.3, LIGHT_FLIGHT_HEAT = 0.6;
    /** Siege mode: weapons hit harder for less heat, plates hold more, and the suit can't move. */
    public static final double SIEGE_SHARE = 1.5, SIEGE_HEAT = 0.5, SIEGE_ARMOUR = 1.5;
    /** Phantom mode: cloaked, warming steadily; the first volley out of the cloak hits this much harder. */
    public static final double PHANTOM_HEAT = 5, PHANTOM_AMBUSH = 2;
    /** Sneaking still this long plants the suit (siege) or cloaks it (phantom). */
    public static final int MODE_TICKS = 20;

    /** One weapon the next press fires. */
    public record Weapon(ExoModule kind, ExoSlot slot, double share, double heat) {}

    /**
     * What the worn modules add up to.
     *
     * @param armour      armour points (frame and plates)
     * @param toughness   armour toughness
     * @param speed       added movement speed, as a share (multiplied in)
     * @param safeFall    falls don't hurt (servos)
     * @param jump        jump boost level (0 for none)
     * @param shield      share of a frontal blow turned aside (0 for no shield)
     * @param vent        heat shed each second by the suit
     * @param blade       added damage on a punch or melee blow
     * @param droneHeal   health a drone restores each {@link #DRONE_TICKS} (0 for no drone)
     * @param flight      thrusters let it fly
     * @param flightHeat  heat each second spent flying
     * @param flightSpeed flying speed
     * @param weapons     what a press fires
     */
    public record Loadout(double armour, double toughness, double speed, boolean safeFall, int jump, double shield, double vent,
                          double blade, double droneHeal, boolean flight, double flightHeat, double flightSpeed, List<Weapon> weapons) {
        public Loadout {
            weapons = List.copyOf(weapons);
        }

        /** Heat one volley costs. */
        public double volleyHeat() {
            double h = 0;
            for (Weapon w : weapons) h += w.heat();
            return h;
        }
    }

    public static Loadout of(ExoSpec spec, Map<ExoSlot, ModuleStack> worn) {
        double armourScale = spec.light() ? LIGHT_ARMOUR : 1;
        double armour = FRAME_ARMOUR[Math.max(0, Math.min(2, spec.suit().ordinal() - Rarity.RARE.ordinal()))] * armourScale;
        double toughness = 0, speed = spec.light() ? LIGHT_SPEED : 0, shield = 0, vent = spec.vent(), blade = 0, drone = 0;
        double flightHeat = 0, flightSpeed = 0;
        boolean safeFall = false, flight = false;
        int jump = 0;
        List<Weapon> weapons = new ArrayList<>();
        for (Map.Entry<ExoSlot, ModuleStack> e : worn.entrySet()) {
            ModuleStack m = e.getValue();
            double g = m.grade();
            switch (m.kind()) {
                case PLATING -> {
                    armour += PLATE_ARMOUR * g * armourScale;
                    toughness += PLATE_TOUGHNESS * g * armourScale;
                }
                case SERVOS -> {
                    speed += SERVO_SPEED * g;
                    safeFall = true;
                    jump = Math.max(jump, 1);
                }
                case SHIELD -> shield = Math.max(shield, Math.min(SHIELD_MAX, SHIELD_SHARE * g));
                case HEAT_SINK -> vent += SINK_VENT * g;
                case BLADE -> blade += BLADE_DAMAGE * g;
                case DRONE -> drone += DRONE_HEAL * g;
                case THRUSTERS -> {
                    flight = true;
                    flightHeat = FLIGHT_HEAT * (spec.light() ? LIGHT_FLIGHT_HEAT : 1) / Math.max(0.5, g);
                    flightSpeed = Math.max(flightSpeed, FLIGHT_SPEED + FLIGHT_SPEED_PER_GRADE * g);
                }
                case BEAM -> weapons.add(new Weapon(m.kind(), e.getKey(), round(BEAM_SHARE * g * spec.power()), BEAM_HEAT));
                case LAUNCHER -> weapons.add(new Weapon(m.kind(), e.getKey(), round(MISSILE_SHARE * g * spec.power()), LAUNCHER_HEAT));
            }
        }
        if (spec.light()) vent *= LIGHT_VENT;
        return new Loadout(round(armour), round(toughness), round(speed), safeFall, jump, round(shield), round(vent), round(blade),
                round(drone), flight, round(flightHeat), round(flightSpeed), weapons);
    }

    /** A volley's share and heat for one weapon, in a mode ("" for none) and whether it leaves a phantom's cloak. */
    public static double share(Weapon w, String mode, boolean ambush) {
        double s = w.share();
        if (ExoSpec.SIEGE.equals(mode)) s *= SIEGE_SHARE;
        if (ambush) s *= PHANTOM_AMBUSH;
        return round(s);
    }

    public static double heat(Weapon w, String mode) {
        return round(w.heat() * (ExoSpec.SIEGE.equals(mode) ? SIEGE_HEAT : 1));
    }

    /** Whether a blow from {@code degreesOff} the way the suit faces is in front of it (a shield's arc). */
    public static boolean inFront(double degreesOff) {
        return Math.abs(degreesOff) <= SHIELD_ARC_DEGREES;
    }

    /** Heat a shield takes for turning aside {@code amount} of a blow. */
    public static double shieldHeat(double turned) {
        return round(turned * SHIELD_HEAT);
    }

    static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}

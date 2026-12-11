package com.jams.relicforge.core.assembly;

import com.jams.relicforge.core.relic.Rarity;

import java.util.List;

/**
 * Assemblies: compiles a frame and its parts into a {@link Profile}. Three passes:
 * <ol>
 *   <li>the parts' own shapes (a long barrel's range, an auto lock's rate, a drum's capacity, a stock's recoil);</li>
 *   <li>the runes, walked along the family's {@link Family#path} frame side first (conduction, Q5 A): a rune acts on
 *       its own part and everything further out, so order is the build's skill. A Fork in the chamber doubles the shot
 *       and everything after lengthens both; a Fork at the muzzle splits what leaves it into short pieces, whatever
 *       was lengthened before. A sight's runes act at the exit;</li>
 *   <li>how it's held, heat, strain, and what the bench reads it as.</li>
 * </ol>
 * The damage budget is a forged weapon's of the same rank spent differently: rate and range cost damage per hit.
 */
public final class AssemblyCompiler {
    private AssemblyCompiler() {}

    /** A shot's damage at each rank before parts lean it, about a forged sword's hit of that rank. */
    public static double baseDamage(Rarity r) {
        return switch (r) {
            case COMMON -> 5;
            case UNCOMMON -> 6;
            case RARE -> 7;
            case FABLED -> 8.5;
            case MYTHIC -> 10;
        };
    }

    /**
     * Base cooling per tick (heat runs 0..1; at 1 the lock jams): a hot barrel takes about 12 s to cool, so a held auto
     * lock seizes after some fifty rounds and a rotary after about ninety, while a magazine's worth never does.
     */
    public static final double COOL = 0.004;

    public static Profile compile(Assembly a) {
        Profile p = new Profile(a.family());
        switch (a.family()) {
            case LOCKWORK -> lockwork(a, p);
            case BELLOWS -> bellows(a, p);
            case DRIVE -> drive(a, p);
            case TOOL -> tool(a, p);
        }
        runes(a, p);
        finish(a, p);
        return p;
    }

    // ---- pass 1: the parts' shapes -------------------------------------------------------------------------------

    private static void lockwork(Assembly a, Profile p) {
        for (String need : List.of("chamber", "barrel", "lock", "feed")) if (!a.has(need)) p.missing.add(need);
        Part lock = a.part("lock"), barrel = a.part("barrel"), feed = a.part("feed"), stock = a.part("stock");
        Part grip = a.part("grip"), sight = a.part("sight"), muzzle = a.part("muzzle"), under = a.part("under");
        Part chamber = a.part("chamber");
        double dmg = baseDamage(a.rank()) * (0.9 + 0.2 * a.quality());
        FireMode mode = lock == null ? FireMode.SEMI : FireMode.values()[(int) lock.num("mode", 0)];
        p.mode = mode;
        p.set("rate", lock == null ? 4 : lock.num("rate", 4));
        dmg *= lock == null ? 1 : lock.num("dmg", 1);
        if (lock != null) {
            if (lock.num("burst", 0) > 0) p.set("burst", lock.num("burst", 0));
            if (lock.num("rack", 0) > 0) p.set("rack", lock.num("rack", 0));
            if (lock.num("spin", 0) > 0) p.set("spin", lock.num("spin", 0));
        }
        p.set("heat", lock == null ? 0.05 : lock.num("heat", 0.05));
        p.set("range", barrel == null ? 0 : barrel.num("range", 40));
        p.set("spread", barrel == null ? 3 : barrel.num("spread", 1.5));
        p.set("speed", barrel == null ? 2 : barrel.num("speed", 3));
        p.set("handling", barrel == null ? 0 : barrel.num("handling", 0));
        dmg *= barrel == null ? 1 : barrel.num("dmg", 1);
        int pellets = barrel == null ? 1 : (int) barrel.num("pellets", 1);
        p.set("pellets", pellets);
        p.set("shots", 1);
        // made well, a chamber and barrel hit a little harder
        double q = (chamber == null ? 0.5 : chamber.quality()) * 0.5 + (barrel == null ? 0.5 : barrel.quality()) * 0.5;
        p.set("damage", dmg * (0.95 + 0.1 * q));
        p.set("capacity", feed == null ? 0 : feed.num("capacity", 20));
        p.set("reload", feed == null ? 40 : feed.num("reload", 40));
        if (feed != null && feed.num("coil", 0) > 0) p.flags.add("coil");
        if (feed != null && feed.num("singles", 0) > 0) p.flags.add("singles");
        p.set("recoil", stock == null ? 1 : stock.num("recoil", 1));
        p.set("sway", stock == null ? 1 : stock.num("sway", 1));
        if (stock != null) p.add("handling", stock.num("handling", 0));
        if (grip != null) {
            p.add("handling", grip.num("handling", 0));
            p.mul("sway", grip.num("sway", 1));
        } else p.mul("sway", 1.2);
        p.set("zoom", sight == null ? 1 : sight.num("zoom", 1));
        if (sight != null) p.mul("sway", sight.num("sway", 1));
        if (muzzle != null) {
            p.mul("recoil", muzzle.num("recoil", 1));
            p.mul("range", muzzle.num("range", 1));
            p.mul("spread", muzzle.num("spread", 1));
            if (muzzle.num("muffle", 0) > 0) p.flags.add("muffle");
            if (muzzle.num("hider", 0) > 0) p.flags.add("hider");
        }
        if (under != null) {
            p.mul("recoil", under.num("recoil", 1));
            p.mul("sway", under.num("sway", 1));
            if (under.num("braced", 0) > 0) p.flags.add("braced");
            if (under.num("stab", 0) > 0) p.set("stab", under.num("stab", 0) * (0.8 + 0.4 * under.quality()));
        }
        p.delivery = pellets > 1 ? "scattershot" : "bolt";
        cool(a, p, (barrel == null ? 0 : barrel.num("cool", 0)) + (under == null ? 0 : under.num("cool", 0)));
    }

    private static void bellows(Assembly a, Profile p) {
        for (String need : List.of("tank", "pump", "nozzle")) if (!a.has(need)) p.missing.add(need);
        Part tank = a.part("tank"), pump = a.part("pump"), hose = a.part("hose"), nozzle = a.part("nozzle");
        Part grip = a.part("grip"), sight = a.part("sight");
        p.mode = FireMode.HELD;
        p.set("rate", 20);
        p.set("damage", baseDamage(a.rank()) * 0.2 * (0.9 + 0.2 * a.quality()));
        p.set("tank", tank == null ? 0 : tank.num("capacity", 2000));
        double pressure = pump == null ? 0.6 : pump.num("pressure", 1);
        p.set("flow", pump == null ? 40 : pump.num("flow", 50));
        p.set("cone", nozzle == null ? 30 : nozzle.num("cone", 30));
        p.set("aim_cone", p.get("cone") * 0.4);
        p.set("range", (nozzle == null ? 5 : nozzle.num("range", 6)) * pressure + (hose == null ? 0 : hose.num("reach", 0)));
        p.set("potency", nozzle == null ? 1 : nozzle.num("potency", 1));
        if (nozzle != null && nozzle.num("lob", 0) > 0) p.flags.add("lob");
        p.set("handling", (tank == null ? 0 : tank.num("handling", 0)) + (hose == null ? 0 : hose.num("handling", 0))
                + (grip == null ? 0 : grip.num("handling", 0)));
        p.set("sway", grip == null ? 1.2 : grip.num("sway", 1));
        p.set("zoom", sight == null ? 1 : Math.min(1.25, sight.num("zoom", 1)));
        p.set("recoil", 0.2);
        p.set("heat", 0.01);
        p.delivery = nozzle != null && "jet".equals(nozzle.variant()) ? "beam" : "cone";
        cool(a, p, 0);
    }

    private static void drive(Assembly a, Profile p) {
        for (String need : List.of("head", "drive")) if (!a.has(need)) p.missing.add(need);
        Part drive = a.part("drive"), res = a.part("reservoir");
        p.mode = FireMode.SEMI;
        p.delivery = "touch";
        if (drive != null) {
            switch (drive.variant()) {
                case "chain" -> {
                    p.flags.add("grind");
                    p.set("rate", 4);
                }
                case "piston" -> {
                    p.set("charge", drive.num("charge", 30));
                    p.set("blow", drive.num("blow", 2) * (0.9 + 0.2 * drive.quality()));
                }
                case "flywheel" -> {
                    p.set("combo", drive.num("combo", 4));
                    p.set("blow", drive.num("blow", 2));
                }
                case "arc_coil" -> p.set("arc", 1);
                default -> {
                }
            }
        }
        p.set("reservoir", res == null ? 0 : res.num("charge", 20) * (0.8 + 0.4 * res.quality()));
        if (res != null && res.num("mana", 0) > 0) p.flags.add("mana");
    }

    private static void tool(Assembly a, Profile p) {
        if (!a.has("head")) p.missing.add("head");
        Part seat = a.part("seat"), res = a.part("reservoir");
        EnchantSeat.Held h = EnchantSeat.held(seat);
        if (h != null) {
            p.enchant = h.enchantment();
            p.set("level", h.level());
            p.set("cap", EnchantSeat.cap(h));
        }
        p.set("reservoir", res == null ? 0 : res.num("charge", 20) * (0.8 + 0.4 * res.quality()));
        if (res != null && res.num("mana", 0) > 0) p.flags.add("mana");
        p.delivery = "touch";
    }

    private static void cool(Assembly a, Profile p, double extra) {
        double c = 1 + extra;
        for (Part x : a.parts().values()) if (x.material().contains("copper")) c += 0.2;
        p.set("cool", COOL * c);
    }

    // ---- pass 2: the runes, along the path ------------------------------------------------------------------------

    private static void runes(Assembly a, Profile p) {
        for (String slot : a.family().path()) {
            Part part = a.part(slot);
            if (part != null) apply(a, p, part, part.kind() == PartKind.SEAT ? Role.SEAT : part.kind().role);
        }
        Part sight = a.part("sight");
        if (sight != null) apply(a, p, sight, Role.EXIT);
        Part res = a.part("reservoir");
        if (res != null && res.has("mend")) p.set("mend", p.get("mend") + 0.5 * res.strength("mend"));
        // Chill anywhere sheds heat (a quirk, like kiln stones)
        double chill = 0;
        for (Part x : a.parts().values()) chill += x.strength("chill");
        if (chill > 0) p.mul("cool", 1 + 0.3 * chill);
    }

    private static void apply(Assembly a, Profile p, Part part, Role role) {
        if (role == null) return;
        for (Cut c : part.runes()) {
            double s = c.strength();
            switch (c.rune()) {
                case "kindle" -> {
                    switch (role) {
                        case SOURCE -> element(p, "fire");
                        case CHANNEL -> p.trail = "fire";
                        case EXIT -> hit(p, "ignite");
                        case SEAT -> p.flags.add("autosmelt");
                    }
                    p.mul("heat", 1 + 0.2 * s);
                }
                case "chill" -> {
                    switch (role) {
                        case SOURCE -> element(p, "ice");
                        case CHANNEL -> {
                            p.mul("speed", 0.8);
                            p.mul("damage", 1 + 0.1 * s);
                        }
                        case EXIT -> hit(p, "frost");
                        case SEAT -> p.flags.add("chilled");
                    }
                }
                case "surge" -> {
                    switch (role) {
                        case SOURCE -> element(p, "lightning");
                        case CHANNEL -> p.add("chain", 1);
                        case EXIT -> {
                            hit(p, "arc");
                            p.add("chain", 1);
                        }
                        case SEAT -> p.flags.add("redstone");
                    }
                }
                case "bolt" -> {
                    switch (role) {
                        case SOURCE -> {
                            p.mul("speed", 1 + 0.3 * s);
                            p.mul("damage", 1 + 0.15 * s);
                        }
                        case CHANNEL -> p.flags.add("flat");
                        case EXIT -> {
                            p.add("pierce", 1);
                            if (p.get("pellets", 1) <= 1 && a.family() == Family.LOCKWORK) p.delivery = "railshot";
                        }
                        case SEAT -> p.add("level_bonus", 1);
                    }
                }
                case "extend" -> {
                    if (role == Role.SEAT) p.add("reach", 1);
                    else p.mul("range", 1 + 0.4 * s);
                }
                case "widen" -> {
                    switch (role) {
                        case SOURCE -> {
                            if (a.family() == Family.LOCKWORK && p.get("pellets", 1) <= 1) p.delivery = "cluster_shot";
                            p.mul("cone", 1 + 0.4 * s);
                            p.add("size", 1);
                        }
                        case EXIT -> {
                            p.mul("spread", 1 + 0.6 * s);
                            p.mul("cone", 1 + 0.4 * s);
                        }
                        case SEAT -> p.set("area", Math.min(2, p.get("area") + 1));
                        default -> {
                        }
                    }
                }
                case "fork" -> {
                    if (role == Role.SOURCE) p.set("shots", p.get("shots", 1) * 2);
                    else if (role == Role.EXIT) {
                        // the split pieces are new and short: what lengthened the shot before is spent
                        p.set("shots", p.get("shots", 1) * 2);
                        p.mul("range", 0.5);
                        p.flags.add("split");
                    }
                }
                case "repeat" -> {
                    if (role == Role.SOURCE) p.set("burst", Math.max(3, p.get("burst")));
                    else if (role == Role.SEAT) p.flags.add("vein");
                }
                case "sustain" -> {
                    if (role == Role.SOURCE) {
                        p.mode = FireMode.HELD;
                        if (a.family() == Family.LOCKWORK) p.delivery = "beam";
                    }
                }
                case "delay" -> {
                    if (role == Role.SOURCE) p.flags.add("fuse");
                }
                case "latch" -> {
                    if (role == Role.SOURCE) p.flags.add("latch");
                    else if (role == Role.EXIT) p.flags.add("hook");
                }
                case "pull" -> {
                    if (role == Role.SOURCE) p.add("push", -s);
                    else if (role == Role.SEAT) p.flags.add("magnet");
                }
                case "push" -> {
                    if (role == Role.SOURCE) p.add("push", s);
                }
                case "nearest" -> {
                    if (role == Role.CHANNEL || (role == Role.EXIT && a.family() == Family.BELLOWS)) p.flags.add("homing");
                }
                case "muffle" -> {
                    if (role == Role.EXIT) p.flags.add("muffle");
                }
                case "sight" -> {
                    if (role == Role.EXIT) p.flags.add("mark");
                    else if (role == Role.SEAT) p.flags.add("ore_sense");
                }
                case "mend" -> {
                    if (role == Role.SOURCE) p.add("mend", 0.5 * s);
                    else if (role == Role.SEAT) p.flags.add("mending");
                }
                case "sift" -> {
                    if (role == Role.SEAT) p.add("fortune", 1);
                }
                case "enemies", "monsters", "undead", "players" -> {
                    if (role == Role.SOURCE) p.targets.add(c.rune());
                }
                default -> {
                }
            }
        }
    }

    private static void element(Profile p, String e) {
        if (!p.elements.contains(e)) p.elements.add(e);
    }

    private static void hit(Profile p, String e) {
        if (!p.onHit.contains(e)) p.onHit.add(e);
    }

    // ---- pass 3: hands, strain, reading ---------------------------------------------------------------------------

    private static void finish(Assembly a, Profile p) {
        // seats: a loose part sways
        double sway = 1;
        for (Part x : a.parts().values()) if (x.seat() != null) sway *= x.seat().sway;
        if (p.n.containsKey("sway")) p.mul("sway", Math.min(2, sway));
        if (a.family() == Family.LOCKWORK) {
            Part under = a.part("under");
            boolean held = under != null && under.num("hold", 0) > 0;
            if (a.size() == FrameSize.HEAVY) {
                p.hands = Hands.HIP;
                p.set("slow", 0.25);
                p.flags.add("no_sprint");
                p.flags.add("kick");
            } else if (a.size() == FrameSize.COMPACT && !a.has("stock") && !held) p.hands = Hands.ONE;
            else p.hands = Hands.TWO;
        } else if (a.family() == Family.TOOL) p.hands = Hands.ONE;
        else p.hands = Hands.TWO;
        Strain st = Strain.of(a);
        p.set("strain", st.total());
        p.set("budget", st.budget());
        p.set("misfire", st.misfire());
        p.set("crack", st.crack());
        if (p.missing.isEmpty()) p.flags.add("ready");
        p.reads = Reading.of(a, p);
    }
}

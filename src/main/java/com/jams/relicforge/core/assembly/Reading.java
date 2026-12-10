package com.jams.relicforge.core.assembly;

/**
 * Assemblies Q23 A: what the bench reads a build as ("Reads as: marksman rifle"), the way the Tarkov bench names a
 * build. Only a label: there are no gun classes in the code, so an odd mix is allowed and simply plays oddly (and reads
 * as plain "lockwork"). A coil-fed build reads with "Mana" in front, from the profile's coil flag. Returns a lang key tail under {@code relicforge.assembly.reads.}; "" while unfinished.
 */
public final class Reading {
    private Reading() {}

    public static String of(Assembly a, Profile p) {
        if (!p.missing.isEmpty()) return "";
        return switch (a.family()) {
            case LOCKWORK -> gun(a, p);
            case BELLOWS -> switch (a.part("nozzle").variant()) {
                case "jet" -> "jet_lance";
                case "mist" -> "mister";
                case "glob" -> "glob_thrower";
                default -> "sprayer";
            };
            case DRIVE -> switch (a.part("drive").variant()) {
                case "chain" -> "chain_weapon";
                case "piston" -> "piston_weapon";
                case "flywheel" -> "flywheel_weapon";
                default -> "arc_weapon";
            };
            case TOOL -> "rune_tool";
        };
    }

    private static String gun(Assembly a, Profile p) {
        String lock = a.part("lock").variant(), barrel = a.part("barrel").variant(), feed = a.part("feed").variant();
        Part sight = a.part("sight");
        boolean stock = a.has("stock");
        boolean scoped = sight != null && sight.variant().startsWith("scope");
        boolean auto = lock.equals("auto") || lock.equals("burst");
        String base;
        if (a.size() == FrameSize.HEAVY) {
            if (lock.equals("rotary")) base = "chaingun";
            else if (auto && (feed.equals("belt") || feed.equals("drum"))) base = "machine_gun";
            else if (barrel.equals("wide")) base = "heavy_shotgun";
            else if (lock.equals("bolt") || (lock.equals("semi") && scoped)) base = "anti_materiel_rifle";
            else base = "lockwork";
        } else if (barrel.equals("wide")) base = lock.equals("pump") ? "shotgun" : auto ? "auto_shotgun" : "scattergun";
        else if (a.size() == FrameSize.COMPACT) {
            if (!stock) base = auto ? "machine_pistol" : (barrel.equals("snub") || barrel.equals("short")) ? "pistol" : "lockwork";
            else base = auto ? "submachine_gun" : "carbine";
        } else {
            if (lock.equals("bolt")) base = scoped || barrel.equals("long") || barrel.equals("bull") ? "bolt_rifle" : "rifle";
            else if (lock.equals("semi")) base = (barrel.equals("long") || barrel.equals("bull")) && scoped ? "marksman_rifle"
                    : barrel.equals("short") ? "carbine" : "rifle";
            else if (auto) base = barrel.equals("short") ? "carbine" : barrel.equals("long") || barrel.equals("bull") ? "battle_rifle" : "assault_rifle";
            else if (lock.equals("pump")) base = "pump_rifle";
            else base = "lockwork";
        }
        return base;
    }
}

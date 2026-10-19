package com.jams.relicforge.core.swarm;

import com.jams.relicforge.core.rite.Rite;

import java.util.ArrayList;
import java.util.List;

/**
 * A swarm rite's numbers, read from its {@link Rite} (core.rite.SwarmRite composes them).
 *
 * @param species    the creatures it keeps
 * @param cap        the most motes the colony holds
 * @param start      what it starts with, and recovers to on its own
 * @param sting      a sting's share of a relic hit, per second of stinging, at a full colony
 * @param radius     the cloud's size, in blocks
 * @param range      how far it can be sent
 * @param squads     how many squads it can be split into
 * @param queens     queen slots (0 below Fabled)
 * @param traits     traits a queen can carry
 * @param shapes     whether it takes shapes (shield, spear, wings: Fabled up)
 * @param scatter    whether you can scatter into it (Mythic)
 * @param hive       the hive_mind motif: every sting carries the relic's payloads and stacks, not just the first
 * @param brood      the brood modifier (already in the cap; read for the panel)
 * @param chance     a hit rite's chance to send it after what the relic hit
 * @param sortie     how long a sortie set off by a hit lasts, in seconds
 */
public record SwarmSpec(SwarmSpecies species, int cap, int start, double sting, double radius, double range, int squads,
                        int queens, int traits, boolean shapes, boolean scatter, boolean hive, boolean brood, double chance,
                        int sortie) {
    public static final String SHIELD = "shield", SPEAR = "spear", WINGS = "wings", SCATTER = "scatter";

    public static SwarmSpec of(Rite rite) {
        int cap = Math.max(4, rite.integer("motes", 24));
        return new SwarmSpec(SwarmSpecies.byId(rite.str("species", "motes")), cap,
                Math.max(1, Math.min(cap, rite.integer("start", cap / 3))), Math.max(0, rite.num("sting", 0.4)),
                Math.max(1, rite.num("radius", 2.5)), Math.max(4, rite.num("range", 20)), Math.max(1, rite.integer("squads", 1)),
                Math.max(0, rite.integer("queens", 0)), Math.max(0, rite.integer("traits", 0)), rite.flag("shapes"),
                rite.flag("scatter"), rite.flag("hive"), rite.flag("brood"), rite.num("chance", Rite.DEFAULT_HIT_CHANCE),
                Math.max(2, rite.integer("sortie", 8)));
    }

    /** The shapes it can take, in the order the panel lists them. */
    public List<String> shapeList() {
        List<String> out = new ArrayList<>();
        if (shapes) {
            out.add(SHIELD);
            out.add(SPEAR);
            out.add(WINGS);
        }
        if (scatter) out.add(SCATTER);
        return out;
    }
}

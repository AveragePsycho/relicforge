package com.jams.relicforge.core.axis;

import com.jams.relicforge.core.cast.DeliverySpec;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.conjure.FormSpec;
import com.jams.relicforge.core.martial.MartialArt;
import com.jams.relicforge.core.relic.Rarity;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Bloom's relic versions (zombie outbreak thread E, design doc "The Bloom: strain moves and relic versions"; Jams's
 * E1-E8). Each strain's moves come out of its bodies as entries with the origin "relicforge:bloom/&lt;strain&gt;", the shared
 * kit's with "relicforge:bloom" ({@link Provenance#bloomOf}). None rolls anywhere else: a Rooted Bloomed drops one now and
 * then, a Fruiting one more often (bloom.relic.BloomDrops), and forging carries them on. A Turned move's version is
 * Uncommon, a Rooted move's Rare, a Fruiting move's Fabled (so those come only by forging up, E3). The Mythic Host Rising
 * is the shared kit's one fusion.
 * <p>
 * The spore entries share one rule (E5 A): their spores infect a player only inside a Bloom city where that player may be
 * hurt by you; anything else is Spored (healing cut for a while, the "grievous" wound). Added last to the built-in pool,
 * so every earlier entry keeps its roll order. The moves themselves are bloom.moves; the relic side is bloom.relic.
 */
public final class BloomEntries {
    private BloomEntries() {}

    /** The strains' keys as their origins carry them. */
    public static final List<String> STRAINS = List.of("dweller", "ward", "stack", "bulwark", "quillgunner", "blind");

    private static final Set<String> LANDING = Set.of("area", "zone", "projectile", "missile", "ground");
    private static final Set<String> NOT_LANDING = Set.of("self_only", "centered", "toggle", "channel");
    private static final Set<String> ON_TARGET = Set.of("self_only", "toggle", "channel");
    private static final Set<String> NO_PULSE = Set.of("toggle", "channel");

    /** Spored: what the spores do to a creature (healing cut, as the grievous wound), or the Bloom to a player in a city. */
    static EffectSpec spored() {
        return fx("bloom", "move", "spore");
    }

    public static void add(AxisPool pool) {
        shared(pool, Provenance.BLOOM);
        dweller(pool, Provenance.bloomOf("dweller"));
        ward(pool, Provenance.bloomOf("ward"));
        stack(pool, Provenance.bloomOf("stack"));
        bulwark(pool, Provenance.bloomOf("bulwark"));
        quillgunner(pool, Provenance.bloomOf("quillgunner"));
        blind(pool, Provenance.bloomOf("blind"));
    }

    // --- the shared kit: Lurch, Grab and Bite, the Fruiting Call ------------------------------------------------

    private static void shared(AxisPool p, String o) {
        martial(p, o, MartialArt.LURCH);
        p.add(new AxisEntry("bloom_bite", AxisType.PAYLOAD, 4, Rarity.UNCOMMON, Set.of("damage", "debuff"), Set.of(), ON_TARGET,
                List.of("Biting", "Bloom-Bitten"), List.of(fx("damage", "share", 0.4), spored(), fx("bloom", "move", "bite")),
                List.of(), "").withOrigin(o));
        p.add(new AxisEntry("answering_call", AxisType.PAYLOAD, 3, Rarity.RARE, Set.of("control"), Set.of(), ON_TARGET,
                List.of("Calling", "Answered"), List.of(fx("bloom", "move", "call", "radius", 16, "seconds", 6)),
                List.of(), "").withOrigin(o));
        // Host Rising (E5): what dies Spored to you rises as a Bloomed of your own for a while.
        p.add(new AxisEntry("host_rising", AxisType.MOTIF, 2, Rarity.MYTHIC, Set.of(), Set.of(), Set.of(),
                List.of("of the Risen Host", "of the Rising"), List.of(),
                List.of(MotifRule.of("kill", Map.of(), fx("bloom", "move", "host_rising", "seconds", 30)),
                        MotifRule.of("hit", Map.of(), spored())), "").withOrigin(o));
    }

    // --- Dweller: Corner Wait, Strand Curtain, Cap Breath -------------------------------------------------------

    private static void dweller(AxisPool p, String o) {
        p.add(new AxisEntry("unseen", AxisType.MOTIF, 4, Rarity.UNCOMMON, Set.of(), Set.of("damage"), Set.of(),
                List.of("Unseen", "of the Corner"), List.of(),
                List.of(MotifRule.of("hit", Map.of("target", "unlooking"), fx("hit_power", "multiplier", 1.35))), "").withOrigin(o));
        p.add(new AxisEntry("fibre_curtain", AxisType.FORM, 3, Rarity.RARE, Set.of("bulwark"), Set.of("placeable"), Set.of(),
                List.of("Fibre Curtain", "Strand Curtain", "Veil")).withConjure(FormSpec.of("barricade", "")
                .raising("relicforge:bloom_curtain")).withOrigin(o));
        p.add(new AxisEntry("cap_breath", AxisType.DELIVERY, 2, Rarity.FABLED, Set.of("area", "angled", "zone"), Set.of(), Set.of(),
                List.of("Cap Breath", "Spore Breath", "Gill Cloud")).withSettings(DeliverySpec.of("cone", "spores", "range", 6,
                "angle", 70, "cooldown", 10)).withOrigin(o));
    }

    // --- Ward: Retch, Sac Toss, Mend Bloom, Last Breath ---------------------------------------------------------

    private static void ward(AxisPool p, String o) {
        p.add(new AxisEntry("retch", AxisType.PAYLOAD, 4, Rarity.UNCOMMON, Set.of("debuff", "zone"), LANDING, NOT_LANDING,
                List.of("Retching", "Bilious"), List.of(fx("damage", "share", 0.25), fx("bloom", "move", "puddle", "radius", 2.5,
                "seconds", 6)), List.of(), "").withOrigin(o));
        p.add(new AxisEntry("spore_sac", AxisType.FORM, 3, Rarity.RARE, Set.of("missile", "volatile"), Set.of("lobbed"), Set.of(),
                List.of("Spore Sac", "Sac", "Bladder")).withConjure(FormSpec.of("grenade", "", "share", 0.8)).withOrigin(o));
        p.add(new AxisEntry("mend_bloom", AxisType.PAYLOAD, 2, Rarity.FABLED, Set.of("support"), Set.of(), NO_PULSE,
                List.of("Mending", "Rebloomed"), List.of(fx("heal", "share", 0.1, "target", "self"),
                fx("bloom", "move", "mend", "target", "self", "seconds", 10)), List.of(), "").withOrigin(o));
        p.add(new AxisEntry("last_breath", AxisType.MOTIF, 3, Rarity.RARE, Set.of(), Set.of(), Set.of(),
                List.of("of the Last Breath", "of the Burst Sac"), List.of(),
                List.of(MotifRule.of("struck", ordered("health_below", 0.15, "cooldown", 60),
                        fx("bloom", "move", "last_breath", "radius", 4, "seconds", 8))), "").withOrigin(o));
    }

    // --- Stack: Hiss, Smokestack, Pod Volley --------------------------------------------------------------------

    private static void stack(AxisPool p, String o) {
        p.add(new AxisEntry("vented", AxisType.MOTIF, 4, Rarity.UNCOMMON, Set.of(), Set.of(), Set.of(),
                List.of("Vented", "of the Hiss"), List.of(),
                List.of(MotifRule.of("struck", Map.of("cooldown", 3), fx("bloom", "move", "vent", "radius", 3, "seconds", 4))), "")
                .withOrigin(o));
        p.add(new AxisEntry("smokestack", AxisType.DELIVERY, 3, Rarity.RARE, Set.of("area", "centered", "zone"), Set.of(), Set.of(),
                List.of("Smokestack", "Chimney", "Plume")).withSettings(DeliverySpec.of("around", "smokestack", "radius", 5,
                "cooldown", 20)).withOrigin(o));
        p.add(new AxisEntry("pod_volley", AxisType.DELIVERY, 2, Rarity.FABLED, Set.of("area", "missile"), Set.of(), Set.of(),
                List.of("Pod Volley", "Seed Pods", "Barrage")).withSettings(DeliverySpec.of("area", "pods", "range", 32, "radius", 3,
                "cooldown", 12)).withOrigin(o));
    }

    // --- Bulwark: Shoulder Shove, Charge (Shell Turn and Club Slam are its Metamorph shapes) ------------------

    private static void bulwark(AxisPool p, String o) {
        martial(p, o, MartialArt.SHOULDER_SHOVE);
        p.add(new AxisEntry("bulwark_charge", AxisType.DELIVERY, 3, Rarity.RARE, Set.of("mobility", "heavy"), Set.of(), Set.of(),
                List.of("Charge", "Bull Rush", "Battering"))
                .withSettings(DeliverySpec.of("dash", "shell", "range", 12, "cooldown", 8)).withOrigin(o));
    }

    // --- Quillgunner: Quill Flick, Pinning Shot (Barrel Burst is its Metamorph arms) ---------------------------

    private static void quillgunner(AxisPool p, String o) {
        p.add(new AxisEntry("quill", AxisType.FORM, 4, Rarity.UNCOMMON, Set.of("missile", "reach"), Set.of("hurled"), Set.of(),
                List.of("Quill", "Spine", "Barb")).withConjure(FormSpec.of("javelin", "", "share", 0.5, "charges", 4)).withOrigin(o));
        p.add(new AxisEntry("pinning_quill", AxisType.PAYLOAD, 2, Rarity.FABLED, Set.of("control", "damage"), Set.of(), ON_TARGET,
                List.of("Pinning", "Pinned"), List.of(fx("damage", "share", 0.4), fx("root", "seconds", 1.5), spored()),
                List.of(), "").withOrigin(o));
    }

    // --- Blind: Listen and Rush, Lockjaw, Knock -----------------------------------------------------------------

    private static void blind(AxisPool p, String o) {
        p.add(new AxisEntry("keen_ear", AxisType.MOTIF, 4, Rarity.UNCOMMON, Set.of(), Set.of("damage"), Set.of(),
                List.of("of the Keen Ear", "Listening"), List.of(),
                List.of(MotifRule.of("hit", Map.of("target", "heard"), fx("hit_power", "multiplier", 1.25))), "").withOrigin(o));
        p.add(new AxisEntry("lockjaw", AxisType.PAYLOAD, 3, Rarity.RARE, Set.of("control", "damage"), Set.of(), ON_TARGET,
                List.of("Lockjawed", "Clamping"), List.of(fx("damage", "share", 0.3), fx("bloom", "move", "lockjaw", "seconds", 3,
                "boss_seconds", 1)), List.of(), "").withOrigin(o));
        p.add(new AxisEntry("knock", AxisType.PAYLOAD, 2, Rarity.FABLED, Set.of("exotic", "support"), Set.of(), NO_PULSE,
                List.of("Knocking", "Echoing"), List.of(fx("bloom", "move", "knock", "target", "self", "radius", 32, "seconds", 5)),
                List.of(), "").withOrigin(o));
    }

    // --- builders ------------------------------------------------------------------------------------------------

    private static void martial(AxisPool p, String o, MartialArt a) {
        p.add(new AxisEntry(a.id, AxisType.DELIVERY, a.weight, a.minRarity, a.tags(), Set.of(), Set.of(), a.nouns).withOrigin(o));
    }

    private static Map<String, Object> ordered(Object... kv) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) out.put((String) kv[i], kv[i + 1]);
        return out;
    }

    private static EffectSpec fx(String type, Object... params) {
        return EffectSpec.of(type, params);
    }
}

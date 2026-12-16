package com.jams.relicforge.core.martial;

import com.jams.relicforge.core.relic.Rarity;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.jams.relicforge.core.martial.WeaponClass.*;

/**
 * The martial arts (Jams, 2026-10-07): deliveries that swing what you hold instead of casting a spell. Every art is
 * tagged {@code physical} and {@code martial}, so it costs Stamina and Physical Power (Might) scales its relic part.
 * A strike deals two things: the held weapon's own damage times the art's multiplier, and the relic's payloads at a
 * share of a full hit (so the element still lands). An art favours a few weapon classes: +{@link
 * MartialRules#AFFINITY_BONUS} and the flourish its explanation names. Sweeping Arc was a spell and is now an art
 * (Jams); it keeps its place in the pool.
 *
 * @param weapon   multiplier on the held weapon's damage for a whole cast (split over its hits as {@link MartialRules} says)
 * @param relic    share of a full relic hit for a whole cast
 * @param cooldown least cooldown in ticks, whatever the relic's cost says
 */
public enum MartialArt {
    SWEEPING_ARC("sweeping_arc", 7, Rarity.COMMON, Mode.INSTANT, 1.0, 1.0, 0, set(GREATSWORD, SCYTHE, BATTLEAXE, POLEARM),
            List.of("area", "arc"), "Sweep", "Crescent", "Scythe"),
    HEAVY_BLOW("heavy_blow", 6, Rarity.COMMON, Mode.CHARGED, 1.6, 1.0, 40, set(HAMMER, GREATSWORD, MACE, BATTLEAXE),
            List.of("heavy"), "Blow", "Crusher", "Haymaker"),
    FLURRY("flurry", 6, Rarity.COMMON, Mode.INSTANT, 2.0, 1.0, 50, set(DAGGER, CLAWS, RAPIER, KATANA),
            List.of("combo"), "Flurry", "Barrage", "Hailstorm"),
    CRESCENT_WAVE("crescent_wave", 6, Rarity.COMMON, Mode.INSTANT, 0.8, 1.0, 40, set(KATANA, BLADE, GREATSWORD, SCYTHE),
            List.of("area", "wave"), "Wave", "Windcut", "Gale"),
    SHOVE("shove", 5, Rarity.COMMON, Mode.INSTANT, 0.5, 0.7, 40, set(FISTS),
            List.of("control"), "Kick", "Shove", "Repulse"),
    WHIRLWIND("whirlwind", 4, Rarity.UNCOMMON, Mode.CHANNEL, 0.35, 0.6, 30, set(GREATSWORD, BATTLEAXE, POLEARM, SCYTHE),
            List.of("area", "centered"), "Whirlwind", "Spin", "Vortex"),
    LAUNCHER("launcher", 4, Rarity.UNCOMMON, Mode.INSTANT, 1.0, 0.8, 80, set(GREATSWORD, STAFF, CLAWS),
            List.of("control"), "Uppercut", "Launcher", "Upheave"),
    REND("rend", 4, Rarity.UNCOMMON, Mode.INSTANT, 0.6, 0.3, 100, set(DAGGER, SCYTHE, CLAWS, KATANA),
            List.of("mark"), "Rend", "Lacerations", "Flaying"),
    WEAPON_THROW("weapon_throw", 4, Rarity.UNCOMMON, Mode.INSTANT, 1.0, 0.6, 60, set(SPEAR, HATCHET, DAGGER, HAMMER),
            List.of("thrown"), "Throw", "Toss", "Boomerang"),
    IMPALE("impale", 4, Rarity.UNCOMMON, Mode.INSTANT, 1.2, 0.8, 80, set(SPEAR, POLEARM, RAPIER),
            List.of("lunge"), "Impaler", "Skewer", "Pin"),
    LEAP_SLAM("leap_slam", 4, Rarity.UNCOMMON, Mode.INSTANT, 1.0, 1.0, 100, set(HAMMER, MACE, GREATSWORD),
            List.of("area", "ground", "heavy"), "Leap", "Meteor", "Slam"),
    GRAB("grab", 4, Rarity.UNCOMMON, Mode.CHANNEL, 0.8, 0.6, 60, set(CLAWS, FISTS),
            List.of("grab", "control"), "Seize", "Clutch", "Hurl"),
    WARCRY("warcry", 3, Rarity.UNCOMMON, Mode.INSTANT, 0.0, 0.4, 300, EnumSet.noneOf(WeaponClass.class),
            List.of("area", "centered"), "Warcry", "Roar", "Bellow"),
    EXECUTE("execute", 3, Rarity.RARE, Mode.INSTANT, 1.5, 1.0, 120, set(BATTLEAXE, SCYTHE, GREATSWORD),
            List.of("heavy"), "Execution", "Guillotine", "Coup"),
    RIPOSTE("riposte", 3, Rarity.RARE, Mode.INSTANT, 1.5, 1.0, 100, set(RAPIER, KATANA, BLADE, STAFF),
            List.of("parry"), "Riposte", "Counter", "Parry"),
    BLADE_DANCE("blade_dance", 3, Rarity.RARE, Mode.INSTANT, 0.9, 0.5, 200, set(KATANA, DAGGER, RAPIER, BLADE),
            List.of("multi"), "Dance", "Waltz", "Thousand Steps"),
    SEVERANCE("severance", 2, Rarity.MYTHIC, Mode.CHARGED, 3.0, 2.0, 400, set(KATANA, GREATSWORD, SCYTHE, BLADE),
            List.of("area", "heavy"), "Severance", "Worldcut", "Sundering"),
    THOUSAND_CUTS("thousand_cuts", 2, Rarity.MYTHIC, Mode.INSTANT, 3.0, 1.9, 400, set(KATANA, DAGGER, RAPIER, CLAWS),
            List.of("area", "centered"), "Thousand Cuts", "Shatterpoint", "Stillness"),
    // The Bloom's two (zombie outbreak thread E; core.axis.BloomEntries adds them with their origins, after everything).
    /** Lurch: the Bloomed's sudden lunge, ending in a grab and a bite on whatever it reaches. */
    LURCH("lurch", 4, Rarity.UNCOMMON, Mode.INSTANT, 0.8, 0.8, 80, set(FISTS, CLAWS, DAGGER),
            List.of("lunge", "control"), "Lurch", "Lunge", "Stagger"),
    /** Shoulder Shove: the Bulwark's shoulder into you, knocking you back and off your feet a moment. */
    SHOULDER_SHOVE("shoulder_shove", 4, Rarity.UNCOMMON, Mode.INSTANT, 0.7, 0.8, 60, set(FISTS, HAMMER, MACE),
            List.of("control"), "Shoulder", "Shove", "Barge");

    /** How the cast key works: a plain press, press-to-draw and release-to-strike, or held for as long as you hold it. */
    public enum Mode { INSTANT, CHARGED, CHANNEL }

    public final String id;
    public final int weight;
    public final Rarity minRarity;
    public final Mode mode;
    public final double weapon, relic;
    public final int cooldown;
    public final Set<WeaponClass> affinity;
    public final List<String> extraTags;
    public final List<String> nouns;

    MartialArt(String id, int weight, Rarity minRarity, Mode mode, double weapon, double relic, int cooldown,
               Set<WeaponClass> affinity, List<String> extraTags, String... nouns) {
        this.id = id;
        this.weight = weight;
        this.minRarity = minRarity;
        this.mode = mode;
        this.weapon = weapon;
        this.relic = relic;
        this.cooldown = cooldown;
        this.affinity = affinity;
        this.extraTags = extraTags;
        this.nouns = List.of(nouns);
    }

    /** The delivery's tags: physical and martial, then the art's own (which decide the payloads it can roll). */
    public Set<String> tags() {
        Set<String> out = new LinkedHashSet<>(List.of("physical", "martial"));
        out.addAll(extraTags);
        return out;
    }

    public boolean favours(WeaponClass w) {
        return affinity.contains(w);
    }

    /** Arts added in the martial set (every one but Sweeping Arc, which was already in the pool). */
    public boolean added() {
        return this != SWEEPING_ARC && !bloom();
    }

    /** The Bloom's arts: added with their origins by core.axis.BloomEntries, not in the martial set. */
    public boolean bloom() {
        return this == LURCH || this == SHOULDER_SHOVE;
    }

    public String lowerName() {
        return name().toLowerCase(Locale.ROOT);
    }

    @Nullable
    public static MartialArt byId(String delivery) {
        for (MartialArt a : values()) if (a.id.equals(delivery)) return a;
        return null;
    }

    public static boolean is(String delivery) {
        return byId(delivery) != null;
    }

    public static MartialArt byOrdinal(int i) {
        MartialArt[] all = values();
        return i >= 0 && i < all.length ? all[i] : HEAVY_BLOW;
    }

    private static Set<WeaponClass> set(WeaponClass... w) {
        return EnumSet.copyOf(List.of(w));
    }
}

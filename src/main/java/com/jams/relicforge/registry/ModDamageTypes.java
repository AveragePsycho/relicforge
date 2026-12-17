package com.jams.relicforge.registry;

import com.jams.relicforge.RelicForge;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import javax.annotation.Nullable;

import java.util.List;

/**
 * The book's damage types. The types themselves are data (data/relicforge/damage_type/*.json);
 * these are the keys to look them up.
 */
public final class ModDamageTypes {
    private ModDamageTypes() {}

    public static final ResourceKey<DamageType> SLASHING = key("slashing");
    public static final ResourceKey<DamageType> PIERCING = key("piercing");
    public static final ResourceKey<DamageType> SCALDING = key("scalding");
    public static final ResourceKey<DamageType> COLD = key("cold");
    public static final ResourceKey<DamageType> CORROSIVE = key("corrosive");
    public static final ResourceKey<DamageType> CHEMICAL_BURN = key("chemical_burn");
    public static final ResourceKey<DamageType> PSYCHIC = key("psychic");
    public static final ResourceKey<DamageType> KINETIC = key("kinetic");
    public static final ResourceKey<DamageType> SHOCK = key("shock");
    public static final ResourceKey<DamageType> VOID = key("void");
    public static final ResourceKey<DamageType> HEMORRHAGE = key("hemorrhage");
    /** rf58: space folded through what it hits. */
    public static final ResourceKey<DamageType> SPATIAL = key("spatial");
    /** rf58: rot. */
    public static final ResourceKey<DamageType> NECROTIC = key("necrotic");
    /** rf96: thorns and strangling vines. */
    public static final ResourceKey<DamageType> VERDANT = key("verdant");
    /** rf255: the data elements' own: wind's gale, sound's sonic blast, metal's rending shrapnel, radiance's light, shadow's dark. */
    public static final ResourceKey<DamageType> GALE = key("gale");
    public static final ResourceKey<DamageType> SONIC = key("sonic");
    public static final ResourceKey<DamageType> RENDING = key("rending");
    public static final ResourceKey<DamageType> RADIANT = key("radiant");
    public static final ResourceKey<DamageType> UMBRAL = key("umbral");
    /** rf282: the Boiler Rooms' steam (a payload's own damage type, and the Foreman's; not fire, so fire resistance doesn't stop it). */
    public static final ResourceKey<DamageType> STEAM = key("steam");
    /** rf161: the Boiler Rooms' machine shops (not a relic's damage: not in {@link #ALL}). */
    public static final ResourceKey<DamageType> MACHINERY = key("machinery");
    /** The Archivist's insides: a district's fever, and the dark under its rifts (not a relic's damage: not in {@link #ALL}). */
    public static final ResourceKey<DamageType> FEVER = key("fever");
    public static final ResourceKey<DamageType> DIGESTED = key("digested");
    /** Ring two's Page-turn wiping whoever it passes over. */
    public static final ResourceKey<DamageType> PAGE_TURN = key("page_turn");
    public static final ResourceKey<DamageType> GAZE = key("gaze");
    /** A blow from a crowd body of the Bloom (horde rework W5: no entity behind it, so it is its own type; not in {@link #ALL}). */
    public static final ResourceKey<DamageType> BLOOMED = key("bloomed");

    public static final List<ResourceKey<DamageType>> ALL =
            List.of(SLASHING, PIERCING, SCALDING, COLD, CORROSIVE, CHEMICAL_BURN, PSYCHIC, KINETIC, SHOCK, VOID, HEMORRHAGE,
                    SPATIAL, NECROTIC, VERDANT, GALE, SONIC, RENDING, RADIANT, UMBRAL, STEAM);

    /** Marks damage dealt by the relic system. Used for resistances, popups and death messages. */
    public static final TagKey<DamageType> VARIANT = TagKey.create(Registries.DAMAGE_TYPE, RelicForge.id("variant"));

    public static DamageSource source(Level level, ResourceKey<DamageType> type,
                                      @Nullable Entity direct, @Nullable Entity causing) {
        Holder<DamageType> holder = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type);
        return new DamageSource(holder, direct, causing);
    }

    public static DamageSource source(Level level, ResourceKey<DamageType> type, @Nullable Entity attacker) {
        return source(level, type, attacker, attacker);
    }

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, RelicForge.id(name));
    }
}

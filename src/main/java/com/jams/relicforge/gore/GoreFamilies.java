package com.jams.relicforge.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.gore.WoundFamily;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Which {@link WoundFamily} a blow belongs to. A damage type joins a family by the tag
 * {@code relicforge:wound/<family>}; then vanilla's tags (fire, explosion, freezing, lightning, falling, projectiles);
 * then a guess from its id. A melee blow takes the weapon in hand into account: a blade cuts, a trident pierces,
 * anything else crushes. Worked out once per damage type (forgotten when tags reload).
 */
public final class GoreFamilies {
    private GoreFamilies() {}

    private static final WoundFamily[] FAMILIES = WoundFamily.values();
    @SuppressWarnings("unchecked")
    private static final TagKey<DamageType>[] TAGS = new TagKey[FAMILIES.length];

    static {
        for (WoundFamily f : FAMILIES) {
            if (f != WoundFamily.NONE) TAGS[f.ordinal()] = TagKey.create(Registries.DAMAGE_TYPE, RelicForge.id("wound/" + f.key()));
        }
    }

    /** Per damage type: its family, or NONE for one that finds no limb. */
    private static final Map<DamageType, WoundFamily> CACHE = new IdentityHashMap<>();

    public static void forget() {
        synchronized (CACHE) {
            CACHE.clear();
        }
    }

    /** The family of {@code source}, or null if it finds no limb (drowning, starving, magic ticks, the void). */
    public static WoundFamily of(DamageSource source) {
        WoundFamily f;
        synchronized (CACHE) {
            f = CACHE.get(source.type());
        }
        if (f == null) {
            f = byType(source);
            synchronized (CACHE) {
                CACHE.put(source.type(), f);
            }
        }
        if (f == WoundFamily.NONE) return null;
        if (melee(source) && source.getDirectEntity() instanceof LivingEntity attacker) {
            ItemStack held = attacker.getMainHandItem();
            if (held.getItem() instanceof SwordItem || held.getItem() instanceof AxeItem) return WoundFamily.CUT;
            if (held.getItem() instanceof TridentItem) return WoundFamily.PIERCE;
        }
        return f;
    }

    static boolean melee(DamageSource s) {
        String p = s.typeHolder().unwrapKey().map(k -> k.location().getPath()).orElse("");
        return p.equals("player_attack") || p.equals("mob_attack") || p.equals("mob_attack_no_aggro");
    }

    private static WoundFamily byType(DamageSource s) {
        if (s.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || s.is(DamageTypeTags.IS_DROWNING)) return WoundFamily.NONE;
        for (WoundFamily f : FAMILIES) {
            if (f != WoundFamily.NONE && s.is(TAGS[f.ordinal()])) return f;
        }
        if (s.is(DamageTypeTags.IS_EXPLOSION)) return WoundFamily.BLAST;
        if (s.is(DamageTypeTags.IS_FIRE)) return WoundFamily.BURN;
        if (s.is(DamageTypeTags.IS_FREEZING)) return WoundFamily.FREEZE;
        if (s.is(DamageTypeTags.IS_LIGHTNING)) return WoundFamily.SHOCK;
        if (s.is(DamageTypeTags.IS_FALL)) return WoundFamily.CRUSH;
        String path = s.typeHolder().unwrapKey().map(k -> k.location().getPath()).orElse("");
        WoundFamily g = WoundFamily.guess(path);
        if (g != null) return g;
        if (s.is(DamageTypeTags.IS_PROJECTILE)) return WoundFamily.PIERCE;
        return WoundFamily.NONE;
    }
}

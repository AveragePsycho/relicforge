package com.jams.relicforge.variant;

import com.jams.relicforge.registry.ModAttributes;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;

/**
 * The variant health layer. Vanilla health stays the only stored value, so healing items,
 * regeneration, health bars and other mods all keep working. The variant pool is derived:
 *
 *   variant max     = vanilla max health * density
 *   variant current = vanilla health     * density
 *
 * Relic damage is written in the book's numbers (variant units) and converted here, before
 * {@code hurt} is called. Converting before the call, rather than inside LivingHurtEvent,
 * keeps vanilla's invulnerability-frame bookkeeping in a single unit, and means armour,
 * enchantments and other mods' damage handlers all see a normal vanilla-scale number.
 */
public final class VariantHealth {
    private VariantHealth() {}

    public static double density(LivingEntity entity) {
        AttributeInstance inst = entity.getAttribute(ModAttributes.VARIANT_DENSITY.get());
        return inst == null ? ModAttributes.DEFAULT_VARIANT_DENSITY : Math.max(1.0, inst.getValue());
    }

    public static double current(LivingEntity entity) {
        return entity.getHealth() * density(entity);
    }

    public static double max(LivingEntity entity) {
        return entity.getMaxHealth() * density(entity);
    }

    public static float toVanilla(LivingEntity entity, double variantAmount) {
        return (float) (variantAmount / density(entity));
    }

    /**
     * Deals {@code variantAmount} (book-scale) damage. Use a source from
     * {@link com.jams.relicforge.registry.ModDamageTypes} so it's tagged as variant damage.
     */
    public static boolean hurt(LivingEntity target, DamageSource source, double variantAmount) {
        if (variantAmount <= 0) return false;
        return target.hurt(source, toVanilla(target, variantAmount));
    }

    /** Heals {@code variantAmount} (book-scale) health. */
    public static void heal(LivingEntity target, double variantAmount) {
        if (variantAmount > 0) target.heal(toVanilla(target, variantAmount));
    }
}

package com.jams.relicforge.client.juice;

import com.jams.relicforge.core.juice.PainRules;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/**
 * Pain (2026-12-06): while a creature flashes from relic damage, its model is drawn multiplied by the element's colour
 * (core.juice.PainRules.tint) and vanilla's red overlay is left off. mixin.client.HurtTintMixin calls in here: the
 * overlay for each creature is asked for just before its model is drawn, so what {@link #overlay} decides is what the
 * colour hooks use for that model. Onlookers' flashes are already throttled by PainClient.
 */
public final class HurtTint {
    private HurtTint() {}

    /** Whether the colour hooks have run at least once: until they have, the red overlay is never taken away. */
    private static boolean hooked;
    /** The multiplier for the model about to be drawn, or null for none (asked afresh for every creature drawn). */
    @Nullable
    private static float[] pending;

    /** The overlay to use for {@code entity} instead of vanilla's, or null to leave vanilla's. */
    @Nullable
    public static Integer overlay(LivingEntity entity, float whiteness) {
        pending = null;
        if (!hooked || entity.hurtTime <= 0 || entity.deathTime > 0) return null;
        DamageSource last = entity.getLastDamageSource();
        if (last == null || !last.is(ModDamageTypes.VARIANT)) return null;
        String type = last.typeHolder().unwrapKey().map(k -> k.location().getPath()).orElse("");
        pending = PainRules.tint(PainRules.colour(type));
        return OverlayTexture.pack(OverlayTexture.u(whiteness), OverlayTexture.v(false));
    }

    public static float red(float r) {
        hooked = true;
        return pending == null ? r : r * pending[0];
    }

    public static float green(float g) {
        return pending == null ? g : g * pending[1];
    }

    public static float blue(float b) {
        return pending == null ? b : b * pending[2];
    }
}

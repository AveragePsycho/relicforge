package com.jams.relicforge.gore;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.HitParts;
import com.jams.relicforge.core.gore.BodyPlan;
import com.jams.relicforge.core.gore.GoreFluid;
import com.jams.relicforge.entity.Facsimile;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.monster.AbstractSkeleton;

import javax.annotation.Nullable;

/**
 * Which body plan a creature has (design: "body plans"; first slice, Jams 2026-12-10: Facsimiles and vanilla
 * humanoids). A Facsimile's plan is its own hit pieces (slot i is limb i); a creature in {@link #HUMANOID} has the
 * vanilla humanoid plan, arms held out if it's also in {@link #ARMS_FORWARD}. Bosses (they get breakable parts later),
 * creatures in {@link #NONE} and anything else have none yet: their limbs aren't tracked.
 */
public final class GorePlans {
    private GorePlans() {}

    public static final TagKey<EntityType<?>> HUMANOID = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("gore/humanoid"));
    public static final TagKey<EntityType<?>> ARMS_FORWARD = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("gore/arms_forward"));
    public static final TagKey<EntityType<?>> NONE = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("gore/none"));

    private static final BodyPlan HUMAN = BodyPlan.humanoid("humanoid", false, true);
    private static final BodyPlan HUMAN_ARMS_OUT = BodyPlan.humanoid("humanoid_arms_out", true, true);

    /** The creature's limbs with its plan worked out (or refreshed, for a Facsimile whose body changed); null if it has none. */
    @Nullable
    public static Limbs resolve(LivingEntity e) {
        Limbs l = Limbs.get(e);
        if (l == null) return null;
        if (e instanceof Facsimile f) {
            BodyAssembly.Assembled body = f.body();
            if (!l.planResolved || l.planKey != body) {
                l.setPlan(body == null || boss(e) ? null : BodyPlan.fromHitParts("facsimile", HitParts.of(body), true), body);
                if (!e.level().isClientSide()) l.fluid = fluid(e);
            }
        } else if (!l.planResolved) {
            l.setPlan(plan(e), null);
            if (!e.level().isClientSide()) l.fluid = fluid(e);
        }
        return l.plan == null ? null : l;
    }

    @Nullable
    static BodyPlan plan(LivingEntity e) {
        if (boss(e) || e.getType().is(NONE)) return null;
        if (e.getType().is(HUMANOID)) return e.getType().is(ARMS_FORWARD) ? HUMAN_ARMS_OUT : HUMAN;
        return null;
    }

    static boolean boss(LivingEntity e) {
        return com.jams.relicforge.cast.EffectPrimitives.boss(e) || e.getType().is(com.jams.relicforge.blight.Blight.INERT);
    }

    static GoreFluid fluid(LivingEntity e) {
        if (e instanceof Facsimile) return GoreFluid.FACSIMILE;
        if (e instanceof AbstractSkeleton) return GoreFluid.DUST;
        if (e.getMobType() == MobType.UNDEAD) return GoreFluid.ROT;
        if (!e.level().isClientSide()) {
            com.jams.relicforge.core.hemo.BloodType b = com.jams.relicforge.hemo.Hemomancy.bloodOf(e);
            if (b == null) return GoreFluid.NONE;
            return switch (b) {
                case RED -> GoreFluid.RED;
                case BLIGHT -> GoreFluid.BLIGHT;
                case FACSIMILE -> GoreFluid.FACSIMILE;
                case ENDER -> GoreFluid.ENDER;
                case NETHER -> GoreFluid.NETHER;
                case BRINE -> GoreFluid.BRINE;
            };
        }
        return GoreFluid.RED;
    }
}

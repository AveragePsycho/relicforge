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
    public static final TagKey<EntityType<?>> QUADRUPED = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("gore/quadruped"));
    public static final TagKey<EntityType<?>> MANY_LEGGED = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("gore/many_legged"));
    /** Creatures outside vanilla that still take the plain banded plan (vanilla's own take it unless tagged otherwise). */
    public static final TagKey<EntityType<?>> BANDED = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("gore/banded"));

    private static final BodyPlan HUMAN = BodyPlan.humanoid("humanoid", false, true);
    private static final BodyPlan HUMAN_ARMS_OUT = BodyPlan.humanoid("humanoid_arms_out", true, true);
    /** Villager-shaped bodies whose arms are one folded piece across the front (VillagerModel). */
    public static final TagKey<EntityType<?>> ARMS_CROSSED = TagKey.create(Registries.ENTITY_TYPE, RelicForge.id("gore/arms_crossed"));
    private static final BodyPlan ARMS_FOLDED = BodyPlan.armsCrossed("arms_crossed");
    private static final BodyPlan CREEPER = BodyPlan.creeper("creeper");

    /** The creature's limbs with its plan worked out (or refreshed, for a Facsimile whose body changed); null if it has none. */
    @Nullable
    public static Limbs resolve(LivingEntity e) {
        Limbs l = Limbs.get(e);
        if (l == null) return null;
        if (e instanceof Facsimile f) {
            BodyAssembly.Assembled body = f.body();
            if (!l.planResolved || l.planKey != body) {
                l.setPlan(body == null || (boss(e) && !breakableBoss(e)) ? null : BodyPlan.fromHitParts("facsimile", HitParts.of(body), true), body);
                if (!e.level().isClientSide()) l.fluid = fluid(e);
                l.boss = breakableBoss(e);
                l.arena = arenaBoss(e);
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
        if (e instanceof net.minecraft.world.entity.monster.Creeper) return CREEPER;
        if (e.getType().is(ARMS_CROSSED)) return ARMS_FOLDED;
        if (e.getType().is(HUMANOID)) return e.getType().is(ARMS_FORWARD) ? HUMAN_ARMS_OUT : HUMAN;
        // (Sized by the creature's box as it is now: a baby's plan is a small one. Worked out once per creature.)
        double w = e.getDimensions(net.minecraft.world.entity.Pose.STANDING).width * 16, h = GoreEvents.standingHeight(e) * 16;
        if (e.getType().is(QUADRUPED)) return BodyPlan.quadruped("quadruped", w, h);
        if (e.getType().is(MANY_LEGGED)) return BodyPlan.manyLegged("many_legged", w, h);
        boolean vanilla = "minecraft".equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace());
        if ((vanilla || e.getType().is(BANDED)) && h >= 10) return BodyPlan.bands("banded", w, h);
        return null;
    }

    /** Bosses with breakable parts (Jams Q12, approach 6): their limbs break and come off, but never the last one or the head. */
    public static boolean breakableBoss(LivingEntity e) {
        return e instanceof com.jams.relicforge.entity.MutantFacsimile;
    }

    /** Arena bosses (Jams Q12, approach 3 + 4): breakable parts that only take wounds while it's opened up, breaks tied to its phases. */
    public static boolean arenaBoss(LivingEntity e) {
        return e instanceof com.jams.relicforge.entity.DepartmentHead;
    }

    static boolean boss(LivingEntity e) {
        return com.jams.relicforge.cast.EffectPrimitives.boss(e) || e.getType().is(com.jams.relicforge.blight.Blight.INERT);
    }

    static GoreFluid fluid(LivingEntity e) {
        // The Bloomed, a player's risen copy and anything the Bloom has turned bleed spore sap (Jams 2026-12-16: not pink).
        if (e instanceof com.jams.relicforge.entity.BloomedFacsimile || e instanceof com.jams.relicforge.entity.RisenCopy
                || e.getTags().contains("relicforge_bloom_turned")) return GoreFluid.SPORE;
        if (e instanceof Facsimile) return GoreFluid.FACSIMILE;
        if (e instanceof AbstractSkeleton) return GoreFluid.DUST;
        if (e instanceof net.minecraft.world.entity.monster.Creeper) return GoreFluid.POWDER;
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

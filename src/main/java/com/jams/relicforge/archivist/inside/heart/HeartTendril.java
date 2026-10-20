package com.jams.relicforge.archivist.inside.heart;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * One of the Heart's six tendrils in Form 1 (H4 again): rooted at the cage's foot, it rears, slams and sweeps the floor
 * by rib {@link #rib}; after a slam its Blight bloom opens (its only weak point) and enough hurt there severs it
 * ({@code HeartFight.tendrilCut}). A slam on its rib's ledge drains the ledge's battery ({@code HeartFight.ledgeStruck}).
 */
public class HeartTendril extends Monster {
    public HeartTendril(EntityType<? extends HeartTendril> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 80).add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.ATTACK_DAMAGE, 8).add(Attributes.FOLLOW_RANGE, 96);
    }

    /** A tendril for rib {@code rib}, its root at {@code base}. */
    public static HeartTendril spawn(ServerLevel level, int rib, Vec3 base) {
        HeartTendril t = HeartContent.TENDRIL.get().create(level);
        if (t == null) return null;
        t.moveTo(base.x, base.y, base.z, 0, 0);
        level.addFreshEntity(t);
        return t;
    }

    public int rib() {
        return 0;
    }
}

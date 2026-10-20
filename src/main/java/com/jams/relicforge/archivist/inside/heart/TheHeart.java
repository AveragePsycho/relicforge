package com.jams.relicforge.archivist.inside.heart;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The Heart (H4 again): Form 1 hangs {@link #caged} in the root's cage over the chamber, hurt only by Font lances
 * ({@link #lance}); {@link #fall} drops it onto the iris as the Fallen (Form 2), a hulk that charges, slams and grabs;
 * {@link #lastStand} is Form 3 after a weak Recall. The fight around it is {@code archivist.inside.HeartFight}, which it
 * tells when it dies ({@code HeartFight.heartDied}).
 */
public class TheHeart extends Monster {
    public static final int CAGED = 0, FALLEN = 1, LAST = 2;

    public TheHeart(EntityType<? extends TheHeart> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 1200).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 10).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 96);
    }

    /** A new Heart caged at (x, y, z) with {@code health}. */
    public static TheHeart spawnCaged(ServerLevel level, double x, double y, double z, float health) {
        TheHeart h = HeartContent.HEART.get().create(level);
        if (h == null) return null;
        h.moveTo(x, y, z, 0, 0);
        level.addFreshEntity(h);
        return h;
    }

    /** CAGED, FALLEN or LAST. */
    public int form() {
        return CAGED;
    }

    public boolean caged() {
        return form() == CAGED;
    }

    /** A Font lance fired from {@code from} strikes it for {@code damage} (the one thing that hurts it caged). */
    public void lance(float damage, Vec3 from) {}

    /** Out of its cage onto the iris: Form 2. */
    public void fall() {}

    /** The Recall wasn't enough: Form 3. */
    public void lastStand() {}
}

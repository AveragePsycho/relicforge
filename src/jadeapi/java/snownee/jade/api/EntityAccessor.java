package snownee.jade.api;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;

public interface EntityAccessor extends Accessor<EntityHitResult> {
    /** The entity looked at, a part entity's parent in its place. */
    Entity getEntity();
}

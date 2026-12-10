package com.simibubi.create.content.contraptions;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Compile-only stand-in for Create's contraption entity (Create 6.0.8 for 1.20.1); never shipped. */
public abstract class AbstractContraptionEntity extends Entity {
    protected AbstractContraptionEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    public Vec3 toGlobalVector(Vec3 local, float partialTicks) {
        return local;
    }

    public abstract Vec3 applyRotation(Vec3 localPos, float partialTicks);
}

package com.simibubi.create.content.processing.burner;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** Stand-in for the offline compile check only (see README.md): Create's heat levels and the property that carries them. */
public abstract class BlazeBurnerBlock {
    public static final EnumProperty<HeatLevel> HEAT_LEVEL = EnumProperty.create("blaze", HeatLevel.class);

    public enum HeatLevel implements StringRepresentable {
        NONE, SMOULDERING, FADING, KINDLED, SEETHING;

        public boolean isAtLeast(HeatLevel heatLevel) {
            return this.ordinal() >= heatLevel.ordinal();
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }
}

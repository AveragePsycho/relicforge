package com.simibubi.create.content.processing.burner;

/** Stand-in for the offline compile check only (see README.md): Create's heat levels. */
public abstract class BlazeBurnerBlock {
    public enum HeatLevel {
        NONE, SMOULDERING, FADING, KINDLED, SEETHING;

        public boolean isAtLeast(HeatLevel heatLevel) {
            return this.ordinal() >= heatLevel.ordinal();
        }
    }
}

package com.jams.relicforge.block;

import com.jams.relicforge.core.workshop.WorkshopTier;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** A workshop block's tier, as a block state property ({@code tier=crude|tempered|resonant}). */
public enum StationTier implements StringRepresentable {
    CRUDE(WorkshopTier.CRUDE), TEMPERED(WorkshopTier.TEMPERED), RESONANT(WorkshopTier.RESONANT);

    public static final EnumProperty<StationTier> PROPERTY = EnumProperty.create("tier", StationTier.class);

    public final WorkshopTier tier;

    StationTier(WorkshopTier tier) {
        this.tier = tier;
    }

    @Override
    public String getSerializedName() {
        return tier.id();
    }

    public static StationTier of(WorkshopTier t) {
        return values()[t.ordinal()];
    }

    /** The trim colour each tier tints its metal with: iron, diamond, netherite shot with amethyst. */
    public int color() {
        return switch (this) {
            case CRUDE -> 0xA8A8A8;
            case TEMPERED -> 0x5FD4E0;
            case RESONANT -> 0x7A5A9E;
        };
    }
}

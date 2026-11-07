package com.jams.relicforge.block.forge;

/**
 * rf765: a station part's own block (the Anvil Horn, the Draw Plate...; registry.StationPartBlocks). It counts as its part
 * at every station that takes that part (workshop.Stations.part); the vanilla stand-ins placed before still count too.
 */
public class StationPartBlock extends ForgePartBlock {
    private final String part;

    public StationPartBlock(Properties properties, double[][] boxes, String part) {
        super(properties, boxes);
        this.part = part;
    }

    /** The part id it counts as (core.workshop.StationBody). */
    public String part() {
        return part;
    }
}

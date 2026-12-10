package com.jams.relicforge.core.assembly;

/**
 * Assemblies: what a rune means depends on where along the path it sits (design doc, rune table): the first part is
 * the {@link #SOURCE} (chamber, tank, drive), the middle ones {@link #CHANNEL} (barrel), the last the {@link #EXIT}
 * (muzzle, nozzle, head; a sight counts as one too), and a tool's Enchant Seat is its own {@link #SEAT}.
 */
public enum Role { SOURCE, CHANNEL, EXIT, SEAT }

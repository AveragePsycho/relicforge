package com.jams.relicforge.item;

import net.minecraft.world.inventory.tooltip.TooltipComponent;

import java.util.List;

/**
 * Workshop guidance T3 (Jams 2026-12-17): the Traveller, the route card wired to every cast. Its stations in order (block
 * ids), which are done (punched), and the one the work goes to next (-1 when it's finished). Drawn wordless by
 * client/workshop/TravellerCard; whether each station already stands near the reader is the client's to see.
 */
public record TravellerTooltip(List<String> stations, List<Boolean> done, int next) implements TooltipComponent {}

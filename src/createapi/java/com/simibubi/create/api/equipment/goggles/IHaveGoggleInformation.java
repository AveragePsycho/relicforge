package com.simibubi.create.api.equipment.goggles;

import net.minecraft.network.chat.Component;

import java.util.List;

/** Stand-in for the offline compile check only (see README.md). */
public interface IHaveGoggleInformation {
    default boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        return false;
    }
}

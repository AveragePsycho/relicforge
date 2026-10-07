package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.network.LabOpenPacket;
import net.minecraft.client.Minecraft;

/** Opens the screen for an alchemy stage the server started (rf113). */
public final class ClientLab {
    private ClientLab() {}

    public static void open(LabOpenPacket p) {
        LabScreen screen = switch (p.stage()) {
            case GRIND -> new GrindScreen(p);
            case STEEP -> new SteepScreen(p);
            case DISTIL -> new DistilScreen(p);
            case SEAL -> new SealScreen(p);
            default -> null;
        };
        if (screen != null) Minecraft.getInstance().setScreen(screen);
    }
}

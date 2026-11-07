package com.jams.relicforge.client.workshop;

import com.jams.relicforge.network.StageOpenPacket;
import net.minecraft.client.Minecraft;

/** Opens the screen for a workshop stage the server started. */
public final class ClientWorkshop {
    private ClientWorkshop() {}

    public static void open(StageOpenPacket p) {
        WorkshopScreen screen = switch (p.stage()) {
            case HEAT -> new HeatScreen(p);
            case SHAPE -> !p.options().isEmpty() && p.options().get(0).equals("@shape") ? new ShapeScreen(p) : new AnvilScreen(p);
            case CAST -> new CastScreen(p);
            case SOUL -> new SoulScreen(p);
            case RESONANCE -> new ResonanceScreen(p);
            case INSCRIBE -> new InscriptionScreen(p);
            case QUENCH -> new QuenchScreen(p);
            case FACET -> new FacetScreen(p);
            case DRAW -> new WireScreen(p);
            case FINISH -> switch (p.options().size() > 1 ? p.options().get(1) : "") {
                case "armor" -> new PlanishScreen(p);
                case "blunt" -> new BalanceScreen(p);
                default -> new GrindScreen(p);
            };
            case FIT -> p.options().size() > 1 && p.options().get(1).equals("lathe") ? new LatheScreen(p) : new StitchScreen(p);
        };
        Minecraft.getInstance().setScreen(screen);
    }
}

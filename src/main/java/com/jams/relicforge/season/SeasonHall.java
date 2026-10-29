package com.jams.relicforge.season;

import com.jams.relicforge.core.blight.ledger.LedgerView;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;

/** The Ledger's Hall of Records page (design: "Last season stays on the wall"): every closed season, history only. */
public final class SeasonHall {
    private SeasonHall() {}

    public static List<LedgerView.Hall> rows(MinecraftServer server) {
        List<LedgerView.Hall> out = new ArrayList<>();
        for (SeasonData.Hall h : SeasonData.of(server).halls()) out.add(new LedgerView.Hall(h.name(), h.season(), h.lines()));
        return out;
    }
}
